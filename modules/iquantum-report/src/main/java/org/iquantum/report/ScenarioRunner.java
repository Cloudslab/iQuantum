/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.report;

import org.iquantum.faulttolerance.FailureModel;
import org.iquantum.faulttolerance.FaultInjector;
import org.iquantum.faulttolerance.FaultTolerance;
import org.iquantum.faulttolerance.FaultTolerantQBroker;
import org.iquantum.faulttolerance.LogicalQTask;
import org.iquantum.faulttolerance.RecoveryPolicy;
import org.iquantum.qec.FaultTolerantPlanner;
import org.iquantum.qputwin.QPUTwinClient;
import org.iquantum.qputwin.QPUTwinDevice;
import org.iquantum.qputwin.QPUTwinExecutionScheduler;
import org.iquantum.qputwin.QPUTwinQNodeFactory;
import org.iquantum.qputwin.QPUTwinService;
import org.cloudbus.cloudsim.Cloudlet;
import org.cloudbus.cloudsim.Datacenter;
import org.cloudbus.cloudsim.Vm;
import org.iquantum.backends.quantum.QNode;
import org.iquantum.datacenters.QCloudDatacenter;
import org.iquantum.hybrid.HybridSimulation;
import org.iquantum.qcomm.BB84;
import org.iquantum.qcomm.Eavesdropper;
import org.iquantum.qcomm.OpticalChannel;
import org.iquantum.qcomm.QkdLinkEntity;
import org.iquantum.qnet.EntanglementRequest;
import org.iquantum.tasks.QTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Runs a {@link Scenario} as one {@link HybridSimulation} and records what happened for the report.
 * <p>
 * With the {@code pipeline} workflow the stages depend on each other on the simulation clock: the entanglement
 * requests start when the last cloudlet finishes, and the QTasks when the last request finishes (or directly after
 * the cloudlets when there is no network).
 */
public final class ScenarioRunner {

    private ScenarioRunner() {
    }

    /**
     * @param s the scenario
     * @return the record of the run
     */
    public static RunRecord run(Scenario s) {
        State st = new State(s);
        if (!s.twins().isEmpty()) {
            st.twinClient = QPUTwinService.ensure(s.twins());
        }
        if (s.classical() == null && s.quantum() == null && s.network() == null && (s.qkd() == null
                || s.qkd().isEmpty())) {
            return st.record(null);         // experiments only
        }
        HybridSimulation.Builder b = HybridSimulation.builder(s.name()).quiet(true).minTimeBetweenEvents(1e-6);
        boolean anySide = false;
        if (s.classical() != null || (s.quantum() == null && s.network() == null)) {
            b.classical(c -> st.classical(c));
            anySide = true;
        }
        if (s.quantum() != null) {
            b.quantum(q -> st.quantum(q));
            anySide = true;
        }
        if (s.network() != null) {
            b.network(n -> st.network(n));
            anySide = true;
        }
        if (!anySide) {
            throw new IllegalStateException("nothing to simulate");
        }
        b.onCloudletFinished((cl, session) -> st.cloudletFinished(cl, session));
        b.onEntanglementFinished((req, session) -> st.requestFinished(session));
        HybridSimulation.Result r = b.run();
        return st.record(r);
    }

    /** Builds the environment and follows the run. */
    private static final class State {
        final Scenario s;
        final List<Datacenter> dcs = new ArrayList<>();
        final List<Scenario.Datacenter> dcSpecs = new ArrayList<>();
        final List<Vm> vms = new ArrayList<>();
        final Map<Integer, int[]> vmPlacement = new HashMap<>();      // vm id -> {datacenter id, host index}
        final List<QCloudDatacenter> qdcs = new ArrayList<>();
        final List<RunRecord.QNodeRun> qnodes = new ArrayList<>();
        final List<QNode> allNodes = new ArrayList<>();
        final List<QkdLinkEntity> links = new ArrayList<>();
        final List<EntanglementRequest> requests = new ArrayList<>();
        final Map<Integer, Scenario.QNodeSpec> specById = new HashMap<>();
        final Map<String, QNode> nodeByName = new LinkedHashMap<>();
        QPUTwinClient twinClient;
        FaultInjector injector;
        FaultTolerantQBroker ftBroker;
        boolean qkdCreated;
        int cloudletsTotal;
        int cloudletsDone;
        int requestsDone;
        boolean networkStarted;
        boolean quantumStarted;

        State(Scenario s) {
            this.s = s;
        }

        void qkdOnce() {
            if (qkdCreated || s.qkd() == null) {
                return;
            }
            qkdCreated = true;
            for (Scenario.QkdLink l : s.qkd()) {
                BB84.Config block = BB84.Config.weakCoherent(l.pulses(), 0.5, true, OpticalChannel.fibre(l.km()),
                        s.seed() + links.size());
                QkdLinkEntity e = new QkdLinkEntity(l.name(), block, l.blockSeconds(), 128, l.horizonSeconds());
                Scenario.Attack a = l.attack();
                if (a != null) {
                    Eavesdropper eve = a.strategy().equals("photon_number_splitting")
                            ? Eavesdropper.photonNumberSplitting() : Eavesdropper.interceptResend(a.fraction());
                    e.setEavesdropperAt(a.from(), eve);
                    if (Double.isFinite(a.until())) {
                        e.setEavesdropperAt(a.until(), Eavesdropper.none());
                    }
                }
                links.add(e);
            }
        }

        void classical(HybridSimulation.ClassicalSide c) {
            qkdOnce();
            Scenario.Classical cs = s.classical();
            if (cs == null) {
                return;
            }
            for (Scenario.Datacenter d : cs.datacenters()) {
                dcs.add(c.addDatacenter(d.name(), d.hosts(), d.pesPerHost(), d.mipsPerPe(), d.ramMb()));
                dcSpecs.add(d);
            }
            for (Scenario.VmGroup g : cs.vms()) {
                for (int i = 0; i < g.count(); i++) {
                    vms.add(c.addVm(g.mips(), g.pes(), g.ramMb()));
                }
            }
            for (Scenario.CloudletGroup g : cs.cloudlets()) {
                for (int i = 0; i < g.count(); i++) {
                    c.addCloudlet(g.lengthMi(), g.pes());
                    cloudletsTotal++;
                }
            }
        }

        void quantum(HybridSimulation.QuantumSide q) {
            qkdOnce();
            Scenario.Quantum qs = s.quantum();
            boolean ft = qs.faultTolerant();
            for (Scenario.QDatacenter d : qs.datacenters()) {
                List<QNode> nodes = new ArrayList<>();
                for (Scenario.QNodeSpec n : d.nodes()) {
                    QNode node = newNode(q, n, ft);
                    nodes.add(node);
                    allNodes.add(node);
                    specById.put(node.getId(), n);
                    nodeByName.put(n.name(), node);
                    qnodes.add(new RunRecord.QNodeRun(node.getId(), n.name(), -1, node.getNumQubits(),
                            node.getQuantumVolume(), node.getCLOPS(), n.isIbm(), couplings(node), n.kind(),
                            n.isIbm() ? n.ibm() : n.twin()));
                }
                QCloudDatacenter dc = q.addDatacenter(d.name(), nodes);
                qdcs.add(dc);
                for (int i = qnodes.size() - nodes.size(); i < qnodes.size(); i++) {
                    qnodes.set(i, qnodes.get(i).inDatacenter(dc.getId()));
                }
            }
            if (ft) {
                Scenario.Faults f = qs.faults();
                RecoveryPolicy policy = f == null ? RecoveryPolicy.none() : switch (f.recovery()) {
                    case "none" -> RecoveryPolicy.none();
                    case "retry" -> RecoveryPolicy.retry(f.retries());
                    default -> RecoveryPolicy.retryWithCheckpoints(f.retries());
                };
                FaultTolerantQBroker.Selection selection = f == null ? FaultTolerantQBroker.Selection.FASTEST
                        : FaultTolerantQBroker.Selection.valueOf(f.selection().toUpperCase(java.util.Locale.ROOT));
                ftBroker = q.useFaultTolerance(policy, selection);
                if (f != null) {
                    FailureModel model = switch (f.model()) {
                        case "none" -> FailureModel.none();
                        case "weibull" -> FailureModel.weibull(f.weibullShape(), f.mtbfSeconds(), f.mttrSeconds());
                        default -> FailureModel.exponential(f.mtbfSeconds(), f.mttrSeconds());
                    };
                    injector = q.injectFaults(model, s.seed() + 101, f.horizonSeconds());
                    for (Scenario.Outage o : f.outages()) {
                        injector.scheduleFailure(nodeByName.get(o.node()), o.at(), o.duration());
                    }
                }
            } else {
                q.broker().setPlacementSeed(s.seed());
            }
            if (s.workflow() == Scenario.Workflow.INDEPENDENT || (cloudletsPlanned() == 0 && requestsPlanned() == 0)) {
                submitQTasks(q);
            }
        }

        void network(HybridSimulation.NetworkSide n) {
            qkdOnce();
            Scenario.Network ns = s.network();
            n.seed(s.seed());
            for (Scenario.NetNode v : ns.nodes()) {
                n.addNode(v.name(), v.coherenceSeconds());
            }
            for (Scenario.Link l : ns.links()) {
                n.connect(l.a(), l.b(), l.km());
            }
            if (s.workflow() == Scenario.Workflow.INDEPENDENT || cloudletsPlanned() == 0) {
                submitRequests(n);
            }
        }

        QNode newNode(HybridSimulation.QuantumSide q, Scenario.QNodeSpec n, boolean ft) {
            if (n.isTwin()) {
                QPUTwinDevice device = twinClient.device(n.twin());
                QPUTwinExecutionScheduler sched = new QPUTwinExecutionScheduler(twinClient, n.twin(),
                        QPUTwinExecutionScheduler.Options.defaults().compareWithIdeal(true).seed(s.seed()));
                return QPUTwinQNodeFactory.create(q.nextNodeId(), device, sched);
            }
            if (n.isIbm()) {
                return ft ? q.newIbmNode(n.ibm(), FaultTolerance.scheduler()) : q.newIbmNode(n.ibm());
            }
            return ft ? q.newNode(n.qubits(), n.quantumVolume(), n.clops(), GENERIC_GATES,
                    HybridSimulation.line(n.qubits()), FaultTolerance.scheduler())
                    : q.newNode(n.qubits(), n.quantumVolume(), n.clops(), GENERIC_GATES, HybridSimulation.line(n.qubits()));
        }

        /** Generic QNodes accept iQuantum's gate names in both spellings, like calibrated devices and twins. */
        static final List<String> GENERIC_GATES = java.util.stream.Stream.concat(
                HybridSimulation.QuantumSide.GATES.stream(), HybridSimulation.QuantumSide.IBM_GATES.stream()).toList();

        static List<int[]> couplings(QNode node) {
            List<int[]> edges = new ArrayList<>();
            if (node.getQubitTopology() == null) {
                return edges;
            }
            for (org.iquantum.backends.quantum.qubittopologies.QubitTopology.Node q : node.getQubitTopology().getQubits()) {
                for (org.iquantum.backends.quantum.qubittopologies.QubitTopology.Node nb : q.getNeighbors()) {
                    if (nb.getQubitIndex() > q.getQubitIndex()) {
                        edges.add(new int[]{q.getQubitIndex(), nb.getQubitIndex()});
                    }
                }
            }
            return edges;
        }

        int cloudletsPlanned() {
            return s.classical() == null ? 0 : s.classical().cloudlets().stream().mapToInt(Scenario.CloudletGroup::count).sum();
        }

        int requestsPlanned() {
            return s.network() == null ? 0 : s.network().requests().size();
        }

        void submitRequests(HybridSimulation.NetworkSide n) {
            if (networkStarted) {
                return;
            }
            networkStarted = true;
            for (Scenario.Request r : s.network().requests()) {
                EntanglementRequest.Builder rb = EntanglementRequest.between(r.from(), r.to()).pairs(r.pairs())
                        .minFidelity(r.minFidelity());
                if (r.cutoffSeconds() > 0) {
                    rb.cutoff(r.cutoffSeconds());
                }
                if (r.purification() > 0) {
                    rb.purification(r.purification());
                }
                requests.add(n.request(rb.build()));
            }
        }

        void submitQTasks(HybridSimulation.QuantumSide q) {
            if (quantumStarted || s.quantum() == null) {
                return;
            }
            quantumStarted = true;
            // every kind of QNode (calibrated device, twin, generic) accepts IBM's lower-case gate names
            List<String> gates = HybridSimulation.QuantumSide.IBM_GATES;
            boolean ft = s.quantum().faultTolerant();
            boolean spread = !ft && s.quantum().placement() == Scenario.Placement.ALL_DATACENTERS;
            org.iquantum.policies.qtasks.QNodeSelectionLottery lottery =
                    new org.iquantum.policies.qtasks.QNodeSelectionLottery(0.5, 0.5, s.seed());
            for (Scenario.QTaskGroup g : s.quantum().qtasks()) {
                if (g.isLogical()) {
                    Scenario.Logical l = g.logical();
                    FaultTolerantPlanner.Workload w = new FaultTolerantPlanner.Workload(l.qubits(), l.depth(),
                            l.tGates(), l.targetError());
                    for (int i = 0; i < g.count(); i++) {
                        q.submit(List.of(new LogicalQTask(q.nextTaskId(), w, g.shots())));
                    }
                    continue;
                }
                List<QNode> eligible = allNodes.stream().filter(n -> n.getNumQubits() >= g.qubits()).toList();
                for (int i = 0; i < g.count(); i++) {
                    QNode pinned = spread && !eligible.isEmpty() ? lottery.selectQNode(eligible) : null;
                    QTask t = q.addQTask(g.qubits(), g.layers(), g.shots(), gates, HybridSimulation.line(g.qubits()),
                            pinned);
                    if (g.qasm() != null) {
                        t.setAttribute(QPUTwinExecutionScheduler.QASM, g.qasm());
                    }
                }
            }
        }

        void cloudletFinished(Cloudlet cl, HybridSimulation.Session session) {
            cloudletsDone++;
            for (Vm vm : vms) {
                if (vm.getId() == cl.getGuestId() && vm.getHost() != null) {
                    int hostIndex = vm.getHost().getId();
                    vmPlacement.putIfAbsent(vm.getId(), new int[]{cl.getResourceId(), hostIndex});
                }
            }
            if (s.workflow() == Scenario.Workflow.PIPELINE && cloudletsDone == cloudletsTotal) {
                if (requestsPlanned() > 0) {
                    submitRequests(session.network());
                } else if (s.quantum() != null) {
                    submitQTasks(session.quantum());
                }
            }
        }

        void requestFinished(HybridSimulation.Session session) {
            requestsDone++;
            if (s.workflow() == Scenario.Workflow.PIPELINE && requestsDone == requestsPlanned() && s.quantum() != null) {
                submitQTasks(session.quantum());
            }
        }

        RunRecord record(HybridSimulation.Result r) {
            List<RunRecord.ExperimentResult> experiments = Experiments.run(s, nodeByName);
            if (r == null) {
                return new RunRecord(s, 0, 0, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                        List.of(), List.of(), List.of(), experiments);
            }
            List<RunRecord.Dc> outDcs = new ArrayList<>();
            for (int i = 0; i < dcs.size(); i++) {
                Scenario.Datacenter d = dcSpecs.get(i);
                outDcs.add(new RunRecord.Dc(dcs.get(i).getId(), d.name(), d.hosts(), d.pesPerHost(), d.mipsPerPe()));
            }
            List<RunRecord.VmRun> outVms = new ArrayList<>();
            for (Vm vm : vms) {
                int[] p = vmPlacement.getOrDefault(vm.getId(), new int[]{-1, -1});
                outVms.add(new RunRecord.VmRun(vm.getId(), (int) vm.getMips(), vm.getNumberOfPes(), p[0], p[1]));
            }
            List<RunRecord.Job> cls = new ArrayList<>();
            for (Cloudlet c : r.cloudlets()) {
                cls.add(new RunRecord.Job(c.getCloudletId(), c.getGuestId(), c.getExecStartTime(), c.getFinishTime(),
                        c.getCloudletLength(), 0, c.getStatus() == Cloudlet.CloudletStatus.SUCCESS));
            }
            List<RunRecord.QDc> outQdcs = new ArrayList<>();
            for (QCloudDatacenter d : qdcs) {
                outQdcs.add(new RunRecord.QDc(d.getId(), d.getName()));
            }
            List<RunRecord.Job> qts = new ArrayList<>();
            Map<QTask, QTask> lastAttempt = new java.util.IdentityHashMap<>();
            if (ftBroker != null) {
                for (FaultTolerantQBroker.JobRecord jr : ftBroker.getJobs()) {
                    if (jr.getLastAttempt() != null) {
                        lastAttempt.put(jr.getQTask(), jr.getLastAttempt());
                    }
                }
            }
            for (QTask t : r.qtasks()) {
                qts.add(job(t, lastAttempt.getOrDefault(t, t)));
            }
            List<RunRecord.RequestRun> reqs = new ArrayList<>();
            List<EntanglementRequest> all = r.entanglementRequests().isEmpty() ? requests : r.entanglementRequests();
            for (EntanglementRequest e : all) {
                List<RunRecord.Pair> pairs = new ArrayList<>();
                for (EntanglementRequest.DeliveredPair p : e.getDelivered()) {
                    pairs.add(new RunRecord.Pair(p.time(), p.fidelity()));
                }
                reqs.add(new RunRecord.RequestRun(e.getSource(), e.getDestination(), e.getPairs(),
                        e.getRoute() == null ? List.of() : List.copyOf(e.getRoute()), pairs,
                        String.valueOf(e.getStatus()), e.getMinFidelity()));
            }
            List<RunRecord.QkdRun> outQkd = new ArrayList<>();
            for (int i = 0; i < links.size(); i++) {
                QkdLinkEntity e = links.get(i);
                Scenario.QkdLink spec = s.qkd().get(i);
                List<RunRecord.Block> blocks = new ArrayList<>();
                for (QkdLinkEntity.Block bk : e.getBlocks()) {
                    blocks.add(new RunRecord.Block(bk.time(), bk.keyBits(), bk.aborted(), bk.qber()));
                }
                outQkd.add(new RunRecord.QkdRun(spec.name(), spec.km(), spec.attack(), blocks, e.getProducedBits()));
            }
            return new RunRecord(s, r.simulatedTime(), r.wallClockMillis(), outDcs, outVms, cls, outQdcs, qnodes, qts,
                    reqs, outQkd, outages(), experiments);
        }

        /**
         * @param t    the QTask the scenario submitted (carries the status and the recovery counters)
         * @param last the attempt that ran last (carries the start time and the twin's results)
         */
        static RunRecord.Job job(QTask t, QTask last) {
            boolean ok = t.getQTaskStatus() == QTask.SUCCESS;
            int attempts = intAttr(t, "ft.attempts", 1);
            int failures = intAttr(t, "ft.failures", 0);
            double wasted = numAttr(t, "ft.wastedSeconds", 0);
            double hw = numAttr(last, QPUTwinExecutionScheduler.HARDWARE_SECONDS, Double.NaN);
            double fid = numAttr(last, QPUTwinExecutionScheduler.FIDELITY, Double.NaN);
            String plan = null;
            if (t instanceof LogicalQTask l && l.getPlan() != null && l.getPlan().feasible()) {
                plan = String.format(java.util.Locale.ROOT, "d=%d, %,d qubits", l.getPlan().distance(),
                        l.getPlan().physicalQubits());
            }
            String note = null;
            for (String k : List.of(QPUTwinExecutionScheduler.ERROR, QPUTwinExecutionScheduler.SKIPPED)) {
                if (last.hasAttribute(k)) {
                    note = String.valueOf(last.getAttribute(k));
                }
            }
            if (!ok && note == null) {
                note = t.getQTaskStatusString();
            }
            return new RunRecord.Job(t.getQTaskId(), last.getQNodeId(), last.getExecStartTime(), t.getFinishTime(),
                    t.getNumShots(), t.getNumQubits(), ok, attempts, failures, wasted, hw, fid, plan, note);
        }

        static int intAttr(QTask t, String k, int def) {
            Object v = t.getAttribute(k);
            return v instanceof Number n ? n.intValue() : def;
        }

        static double numAttr(QTask t, String k, double def) {
            Object v = t.getAttribute(k);
            return v instanceof Number n ? n.doubleValue() : def;
        }

        List<RunRecord.Outage> outages() {
            List<RunRecord.Outage> out = new ArrayList<>();
            if (injector == null) {
                return out;
            }
            Map<Integer, Double> down = new HashMap<>();
            for (FaultInjector.Event e : injector.getEvents()) {
                if (e.failure()) {
                    down.putIfAbsent(e.qNodeId(), e.time());
                } else if (down.containsKey(e.qNodeId())) {
                    out.add(new RunRecord.Outage(e.qNodeId(), down.remove(e.qNodeId()), e.time()));
                }
            }
            down.forEach((id, t) -> out.add(new RunRecord.Outage(id, t, Double.NaN)));
            out.sort(java.util.Comparator.comparingDouble(RunRecord.Outage::from));
            return out;
        }
    }
}
