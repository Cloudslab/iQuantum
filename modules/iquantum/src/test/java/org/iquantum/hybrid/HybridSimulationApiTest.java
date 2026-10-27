package org.iquantum.hybrid;

import org.cloudbus.cloudsim.*;
import org.cloudbus.cloudsim.core.CloudSim;
import org.cloudbus.cloudsim.provisioners.BwProvisionerSimple;
import org.cloudbus.cloudsim.provisioners.PeProvisionerSimple;
import org.cloudbus.cloudsim.provisioners.RamProvisionerSimple;
import org.iquantum.backends.quantum.QNode;
import org.iquantum.brokers.QBroker;
import org.iquantum.brokers.QCloudBroker;
import org.iquantum.datacenters.QCloudDatacenter;
import org.iquantum.hybrid.HybridSimulation.*;
import org.iquantum.tasks.QTask;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class HybridSimulationApiTest {

    private static final double DELTA = 0.05;

    @Test
    void classicalOnlyRunsCloudletsOneAfterTheOther() {
        Result r = HybridSimulation.builder("classical").quiet(true).classical(c -> {
            c.addDatacenter("dc", 1, 1, 1000, 4096);
            c.addVm(1000, 1, 512);
            c.addCloudlets(3, 10_000, 1);
        }).run();

        assertEquals(Mode.CLASSICAL, r.mode());
        assertEquals(3, r.cloudlets().size());
        assertTrue(r.qtasks().isEmpty());
        assertTrue(r.allSucceeded());
        // one single-core VM: 10 s each, back to back
        assertEquals(30.0, r.cloudlets().stream().mapToDouble(Cloudlet::getFinishTime).max().orElseThrow(), DELTA);
    }

    @Test
    void quantumOnlyRunsAPinnedTaskDeterministically() {
        Result r = HybridSimulation.builder("quantum").quiet(true).quantum(q -> {
            QNode node = q.newNode(7, 128, 2600);
            q.addDatacenter("qdc", node);
            q.addQTask(4, 52, 3000, HybridSimulation.QuantumSide.GATES, HybridSimulation.line(4), node);
        }).run();

        assertEquals(Mode.QUANTUM, r.mode());
        assertEquals(1, r.qtasks().size());
        QTask t = r.qtasks().get(0);
        assertEquals(QTask.SUCCESS, t.getQTaskStatus());
        assertEquals(52.0 * 3000 / 2600, t.getActualQPUTime(), DELTA); // 60 s
        assertTrue(r.cloudlets().isEmpty());
    }

    @Test
    void aTaskTooBigForTheNodeFailsAndIsStillReported() {
        Result r = HybridSimulation.runQuantum(q -> {
            QNode node = q.newNode(7, 128, 2600);
            q.addDatacenter("qdc", node);
            q.addQTask(12, 10, 100, HybridSimulation.QuantumSide.GATES, HybridSimulation.line(12), node);
        });

        assertEquals(1, r.qtasks().size());
        assertEquals(QTask.FAILED_QUBITS_INSUFFICIENT, r.qtasks().get(0).getQTaskStatus());
        assertFalse(r.allSucceeded());
    }

    @Test
    void classicalResultsTriggerQuantumWorkAndBack() {
        AtomicReference<QNode> node = new AtomicReference<>();
        Result r = HybridSimulation.builder("pipeline").quiet(true)
                .classical(c -> {
                    c.addDatacenter("dc", 1, 1, 1000, 4096);
                    c.addVm(1000, 1, 512);
                    c.addCloudlets(3, 20_000, 1);                              // pre-processing: 20 s each
                })
                .quantum(q -> {
                    node.set(q.newNode(7, 128, 2600));
                    q.addDatacenter("qdc", node.get());
                })
                .onCloudletFinished((cloudlet, s) -> {
                    s.exchange().put("prep-" + cloudlet.getCloudletId(), cloudlet.getFinishTime());
                    if (cloudlet.getCloudletId() < 3 && s.classical().finished().size() == 3) {
                        s.exchange().put("features", 4);
                        int qubits = s.exchange().get("features", Integer.class);
                        s.quantum().addQTask(qubits, 52, 3000, HybridSimulation.QuantumSide.GATES,
                                HybridSimulation.line(qubits), node.get());     // classical -> quantum
                    }
                })
                .onQTaskFinished((qtask, s) -> {
                    s.exchange().put("counts", qtask.getActualQPUTime());
                    s.classical().addCloudlet(10_000, 1);                       // quantum -> classical
                })
                .run();

        assertEquals(Mode.HYBRID, r.mode());
        assertTrue(r.allSucceeded(), r.summary());
        assertEquals(4, r.cloudlets().size(), "3 pre-processing + 1 post-processing");
        assertEquals(1, r.qtasks().size());

        double lastPrepFinish = r.cloudlets().stream().filter(c -> c.getCloudletId() < 3)
                .mapToDouble(Cloudlet::getFinishTime).max().orElseThrow();
        QTask q = r.qtasks().get(0);
        Cloudlet post = r.cloudlets().stream().filter(c -> c.getCloudletId() == 3).findFirst().orElseThrow();

        assertTrue(q.getExecStartTime() >= lastPrepFinish, "quantum starts after all classical pre-processing");
        assertTrue(post.getExecStartTime() >= q.getFinishTime(), "post-processing starts after the quantum result");
        assertEquals(60.0, lastPrepFinish, DELTA);

        // data went both ways through the exchange, in time order
        assertEquals(4, r.exchange().get("features", Integer.class));
        assertNotNull(r.exchange().get("counts", Double.class));
        assertTrue(r.exchange().contains("prep-0"));
        List<Double> times = r.exchange().history().stream().map(Exchange.Entry::time).toList();
        assertEquals(times.stream().sorted().toList(), times);
    }

    @Test
    void callbackCanSubmitMoreCloudletsWhileTheSimulationRuns() {
        Result r = HybridSimulation.builder("chain").quiet(true)
                .classical(c -> {
                    c.addDatacenter("dc", 1, 1, 1000, 4096);
                    c.addVm(1000, 1, 512);
                    c.addCloudlet(5_000, 1);
                })
                .onCloudletFinished((cl, s) -> {
                    if (s.classical().finished().size() < 3) {
                        s.classical().addCloudlet(5_000, 1);
                    }
                })
                .run();

        assertEquals(3, r.cloudlets().size());
        assertTrue(r.allSucceeded());
        assertEquals(15.0, r.cloudlets().stream().mapToDouble(Cloudlet::getFinishTime).max().orElseThrow(), DELTA);
    }

    @Test
    void rawCloudSimCodeGetsTheLifecycleForFree() {
        AtomicReference<DatacenterBroker> broker = new AtomicReference<>();
        Result r = HybridSimulation.runCloudSim(() -> {
            try {
                List<Pe> pes = new ArrayList<>();
                pes.add(new Pe(0, new PeProvisionerSimple(1000)));
                List<Host> hosts = new ArrayList<>();
                hosts.add(new Host(0, new RamProvisionerSimple(2048), new BwProvisionerSimple(10000), 1_000_000,
                        pes, new VmSchedulerTimeShared(pes)));
                new Datacenter("dc", new DatacenterCharacteristics("x86", "Linux", "Xen", hosts, 10, 3, 0.05, 0.001, 0),
                        new VmAllocationPolicySimple(hosts), new LinkedList<>(), 0);
                DatacenterBroker b = new DatacenterBroker("b");
                broker.set(b);
                List<Vm> vms = new ArrayList<>();
                vms.add(new Vm(0, b.getId(), 1000, 1, 512, 1000, 10_000, "Xen", new CloudletSchedulerSpaceShared()));
                b.submitGuestList(vms);
                UtilizationModel u = new UtilizationModelFull();
                Cloudlet c = new Cloudlet(0, 10_000, 1, 300, 300, u, u, u);
                c.setUserId(b.getId());
                List<Cloudlet> cl = new ArrayList<>();
                cl.add(c);
                b.submitCloudletList(cl);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });

        assertEquals(Mode.CLASSICAL, r.mode());
        assertEquals(10.0, r.simulatedTime(), 0.5);
        assertEquals(1, broker.get().getCloudletReceivedList().size());
    }

    @Test
    void rawIQuantumCodeGetsTheLifecycleForFree() {
        AtomicReference<QBroker> broker = new AtomicReference<>();
        Result r = HybridSimulation.runIQuantum(() -> {
            try {
                QNode node = new QNode(0, 7, 128, 2600, List.of("CX", "RZ", "X"), HybridSimulation.line(7),
                        new org.iquantum.policies.qtasks.QTaskSchedulerSpaceShared());
                List<QNode> nodes = new ArrayList<>();
                nodes.add(node);
                new QCloudDatacenter("qdc", new org.iquantum.datacenters.QDatacenterCharacteristics(nodes, 0.0, 3.0));
                QBroker b = new QCloudBroker("qb");
                broker.set(b);
                QTask t = new QTask(0, 4, 52, 3000, List.of("CX", "RZ"), HybridSimulation.line(4));
                t.setBrokerId(b.getId());
                t.setQNodeId(node.getId());
                List<QTask> tasks = new ArrayList<>();
                tasks.add(t);
                b.submitQTaskList(tasks);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });

        assertEquals(Mode.QUANTUM, r.mode());
        assertEquals(60.0, r.simulatedTime(), 0.5);
        assertEquals(1, broker.get().getQTaskReceivedList().size());
    }

    @Test
    void aBuiltSimulationCanBeRunRepeatedlyWithTheSameOutcome() {
        HybridSimulation sim = HybridSimulation.builder("repeat").quiet(true).classical(c -> {
            c.addDatacenter("dc", 1, 1, 1000, 4096);
            c.addVm(1000, 1, 512);
            c.addCloudlets(2, 10_000, 1);
        }).build();

        Result first = sim.run();
        Result second = sim.run();

        assertEquals(first.simulatedTime(), second.simulatedTime(), 1e-9);
        assertEquals(2, second.cloudlets().size());
    }

    @Test
    void quietIsRestoredAfterTheRun() {
        boolean before = Log.isDisabled();
        HybridSimulation.builder("q").quiet(true).classical(c -> {
            c.addDatacenter("dc", 1, 1, 1000, 4096);
            c.addVm(1000, 1, 512);
            c.addCloudlet(1_000, 1);
        }).run();

        assertEquals(before, Log.isDisabled());
    }

    @Test
    void rejectsASimulationWithoutAnySide() {
        assertThrows(IllegalStateException.class, () -> HybridSimulation.builder("empty").run());
    }

    @Test
    void touchingAnUndeclaredSideFromACallbackIsReportedClearly() {
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> HybridSimulation.builder("x").quiet(true).classical(c -> {
                    c.addDatacenter("dc", 1, 1, 1000, 4096);
                    c.addVm(1000, 1, 512);
                    c.addCloudlet(1_000, 1);
                }).onCloudletFinished((cl, s) -> s.quantum()).run());

        assertTrue(e.getMessage().contains("quantum side"), e.getMessage());
    }

    @Test
    void vmsCannotBeAddedWhileTheSimulationRuns() {
        assertThrows(IllegalStateException.class, () -> HybridSimulation.builder("x").quiet(true).classical(c -> {
            c.addDatacenter("dc", 1, 1, 1000, 4096);
            c.addVm(1000, 1, 512);
            c.addCloudlet(1_000, 1);
        }).onCloudletFinished((cl, s) -> s.classical().addVm(1000, 1, 512)).run());
    }

    @Test
    void exchangeKeepsLatestValuesHistoryAndNotifiesSubscribers() {
        Exchange x = new Exchange();
        List<Object> seen = new ArrayList<>();
        x.subscribe("k", seen::add);

        x.put("k", 1).put("k", 2).put("other", "v");

        assertEquals(2, x.get("k", Integer.class));
        assertEquals("fallback", x.getOrDefault("missing", "fallback"));
        assertNull(x.get("missing", String.class));
        assertEquals(List.of(1, 2), seen);
        assertEquals(3, x.history().size());
        assertEquals(2, x.snapshot().size());
        assertThrows(ClassCastException.class, () -> x.get("other", Integer.class));
    }

    @Test
    void topologyHelpersBuildTheExpectedGraphs() {
        assertEquals(2, HybridSimulation.line(4).getQubits().get(1).getNeighbors().size());
        assertEquals(1, HybridSimulation.line(4).getQubits().get(0).getNeighbors().size());
        assertEquals(2, HybridSimulation.ring(4).getQubits().get(0).getNeighbors().size());
        assertEquals(3, HybridSimulation.fullyConnected(4).getQubits().get(2).getNeighbors().size());
    }
}
