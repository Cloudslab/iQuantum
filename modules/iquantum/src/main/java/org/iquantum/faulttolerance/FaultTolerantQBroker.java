/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.faulttolerance;

import org.cloudbus.cloudsim.Log;
import org.cloudbus.cloudsim.core.CloudSim;
import org.cloudbus.cloudsim.core.CloudSimTags;
import org.cloudbus.cloudsim.core.SimEvent;
import org.iquantum.backends.quantum.QNode;
import org.iquantum.brokers.QBroker;
import org.iquantum.core.QuantumTags;
import org.iquantum.datacenters.QDatacenterCharacteristics;
import org.iquantum.policies.qtasks.QTaskSchedulerDurationBased;
import org.iquantum.qec.FaultTolerantPlanner;
import org.iquantum.tasks.QTask;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * A quantum broker that keeps QTasks running through QNode failures and places error-corrected
 * ({@link LogicalQTask}) workloads.
 * <p>
 * It waits for the characteristics of every quantum datacenter, then places each QTask on a capable, operational
 * QNode chosen by its {@link Selection} policy. When a QNode failure interrupts a QTask, the broker applies its
 * {@link RecoveryPolicy}: it resubmits after a backoff (preferring another QNode), optionally keeping the shots
 * already completed, and waits for repairs when no capable QNode is up. Every QTask the user submitted is
 * returned exactly once, with its final status and the attributes {@code ft.attempts}, {@code ft.failures},
 * {@code ft.completedShots} and {@code ft.wastedSeconds}.
 */
public class FaultTolerantQBroker extends QBroker {

    /** How a QNode is chosen among the capable, operational ones. */
    public enum Selection {
        /** The first one, in datacenter order. */
        FIRST_FIT,
        /** The one with the fewest QTasks dispatched to it and not yet returned (running or queued). */
        LEAST_LOADED,
        /** The one with the lowest physical error rate (from its calibration data). */
        LOWEST_ERROR,
        /** The one that would finish the QTask soonest (highest CLOPS, or shortest fault-tolerant plan). */
        FASTEST
    }

    /** The broker's own event tags. */
    public enum Tag implements CloudSimTags {
        /** Try to place a QTask again (data: the QTask). */
        RETRY_DISPATCH
    }

    /** The recovery history of one submitted QTask. */
    public static final class JobRecord {
        private final QTask original;
        private final List<Integer> nodesTried = new ArrayList<>();
        private int attempts;
        private int failures;
        private int completedShots;
        private double wastedSeconds;
        private double firstDispatch = -1;
        private double finishTime = -1;
        private double waitingSince = -1;
        private int lastFailedNode = -1;
        private int retriesUsed;
        private int outcome = QTask.CREATED;
        private QTask lastAttempt;

        private JobRecord(QTask original) {
            this.original = original;
        }

        /** @return the last attempt that was dispatched (the original QTask or its last continuation), or null */
        public QTask getLastAttempt() {
            return lastAttempt;
        }

        /** @return the QTask the user submitted */
        public QTask getQTask() {
            return original;
        }

        /** @return how many times it was sent to a QNode */
        public int getAttempts() {
            return attempts;
        }

        /** @return how many attempts a QNode failure interrupted */
        public int getFailures() {
            return failures;
        }

        /** @return the shots completed */
        public int getCompletedShots() {
            return completedShots;
        }

        /** @return QNode time lost to interrupted attempts */
        public double getWastedSeconds() {
            return wastedSeconds;
        }

        /** @return the ids of the QNodes it was sent to, in order */
        public List<Integer> getNodesTried() {
            return Collections.unmodifiableList(nodesTried);
        }

        /** @return when it was first sent to a QNode */
        public double getFirstDispatch() {
            return firstDispatch;
        }

        /** @return when it finished, successfully or not ({@code -1} while running) */
        public double getFinishTime() {
            return finishTime;
        }

        /** @return the final status ({@link QTask#SUCCESS} or a failure status) */
        public int getOutcome() {
            return outcome;
        }

        /** @return whether it completed */
        public boolean succeeded() {
            return outcome == QTask.SUCCESS;
        }

        /** @return the time from first dispatch to finish */
        public double getMakespan() {
            return finishTime < 0 || firstDispatch < 0 ? Double.NaN : finishTime - firstDispatch;
        }
    }

    private final RecoveryPolicy policy;
    private final Selection selection;
    private final FaultTolerantPlanner planner = new FaultTolerantPlanner();
    private final Map<QTask, JobRecord> byAttempt = new IdentityHashMap<>();
    private final Map<Integer, JobRecord> jobs = new LinkedHashMap<>();
    private final Map<QNode, FaultTolerantPlanner.PhysicalProfile> profiles = new HashMap<>();
    private final List<Consumer<JobRecord>> listeners = new ArrayList<>();
    /** QTasks dispatched to each QNode and not yet returned (queued or running). */
    private final Map<Integer, Integer> outstanding = new HashMap<>();
    private FaultInjector injector;
    private int pendingRetries;

    /**
     * @param name      the entity name
     * @param policy    the recovery policy
     * @param selection the QNode selection policy
     * @throws Exception if the entity cannot be created
     */
    public FaultTolerantQBroker(String name, RecoveryPolicy policy, Selection selection) throws Exception {
        super(name);
        if (policy == null || selection == null) {
            throw new IllegalArgumentException("policy and selection must not be null");
        }
        this.policy = policy;
        this.selection = selection;
    }

    /**
     * Stops this injector as soon as all QTasks are done, so that the simulation can end.
     *
     * @param injector the fault injector
     */
    public void setFaultInjector(FaultInjector injector) {
        this.injector = injector;
    }

    /**
     * @param listener called whenever a submitted QTask finishes, successfully or not
     */
    public void onFinished(Consumer<JobRecord> listener) {
        listeners.add(listener);
    }

    /** @return the recovery policy */
    public RecoveryPolicy getPolicy() {
        return policy;
    }

    /** @return the recovery history of every submitted QTask, in submission order */
    public List<JobRecord> getJobs() {
        return List.copyOf(jobs.values());
    }

    /** @return whether nothing is pending, running or waiting for a retry */
    public boolean isIdle() {
        return getQTaskList().isEmpty() && numQTaskSubmitted == 0 && pendingRetries == 0;
    }

    @Override
    public void processEvent(SimEvent ev) {
        if (ev.getTag() == QuantumTags.QTASK_RETURN) {
            handleReturn((QTask) ev.getData());
        } else if (ev.getTag() == Tag.RETRY_DISPATCH) {
            pendingRetries--;
            dispatch((QTask) ev.getData());
            finishIfIdle();
        } else {
            super.processEvent(ev);
        }
    }

    @Override
    protected void processQTaskSubmit(SimEvent ev) {
        if (getDatacenterIdsList() == null
                || getQDatacenterCharacteristicsList().size() < getDatacenterIdsList().size()) {
            return;     // wait until every quantum datacenter has described itself
        }
        List<QTask> pending = new ArrayList<>(getQTaskList());
        getQTaskList().clear();
        for (QTask task : pending) {
            task.setBrokerId(getId());
            JobRecord job = jobs.computeIfAbsent(task.getQTaskId(), id -> new JobRecord(task));
            byAttempt.put(task, job);
            dispatch(task);
        }
        finishIfIdle();
    }

    @Override
    protected void processQTaskOffload(SimEvent ev) {
        // edge offloading is not used by this broker
    }

    private List<QNode> allNodes() {
        List<QNode> nodes = new ArrayList<>();
        for (QDatacenterCharacteristics c : getQDatacenterCharacteristicsList().values()) {
            nodes.addAll(c.getQNodeList());
        }
        return nodes;
    }

    private void dispatch(QTask attempt) {
        JobRecord job = byAttempt.get(attempt);
        List<QNode> capable = new ArrayList<>();
        for (QNode node : allNodes()) {
            if (canRun(node, attempt)) {
                capable.add(node);
            }
        }
        if (capable.isEmpty()) {
            Log.printlnConcat(CloudSim.clock(), ": ", getName(), ": no QNode can ever run QTask #",
                    attempt.getQTaskId());
            complete(job, QTask.FAILED_QUBITS_INSUFFICIENT);
            return;
        }
        List<QNode> up = new ArrayList<>(capable.stream().filter(QNode::isOperational).toList());
        if (policy.avoidFailedNode() && up.size() > 1) {
            up.removeIf(n -> n.getId() == job.lastFailedNode);
        }
        if (up.isEmpty()) {
            if (job.waitingSince < 0) {
                job.waitingSince = CloudSim.clock();
            }
            if (CloudSim.clock() - job.waitingSince > policy.maxWaitForRepair() || policy.maxRetries() == 0) {
                complete(job, QTask.FAILED_RESOURCE_UNAVAILABLE);
                return;
            }
            pendingRetries++;
            schedule(getId(), Math.max(1.0, policy.backoffSeconds()), Tag.RETRY_DISPATCH, attempt);
            return;
        }
        job.waitingSince = -1;
        QNode node = select(up, attempt);
        if (attempt instanceof LogicalQTask logical) {
            FaultTolerantPlanner.Plan plan = planner.plan(logical.getWorkload(), profile(node));
            logical.setAttribute(LogicalQTask.PLAN_ATTRIBUTE, plan);
            logical.setAttribute(FaultTolerance.DURATION_ATTRIBUTE, plan.runtimeSeconds() * logical.getNumShots());
        }
        attempt.setQNodeId(node.getId());
        outstanding.merge(node.getId(), 1, Integer::sum);
        job.lastAttempt = attempt;
        job.attempts++;
        job.nodesTried.add(node.getId());
        if (job.firstDispatch < 0) {
            job.firstDispatch = CloudSim.clock();
        }
        Log.printlnConcat(CloudSim.clock(), ": ", getName(), ": sending QTask #", attempt.getQTaskId(),
                " (attempt ", job.attempts, ", ", attempt.getNumShots(), " shots) to QNode #", node.getId());
        sendNow(node.getQDatacenter().getId(), QuantumTags.QTASK_SUBMIT, attempt);
        numQTaskSubmitted++;
    }

    private boolean canRun(QNode node, QTask task) {
        if (task instanceof LogicalQTask logical) {
            return node.getQTaskScheduler() instanceof QTaskSchedulerDurationBased
                    && planner.plan(logical.getWorkload(), profile(node)).feasible();
        }
        return node.getNumQubits() >= task.getNumQubits()
                && node.getGateSets().containsAll(task.getGateSet())
                && node.getQTaskScheduler().qtaskMapping(task, node) != null;
    }

    private FaultTolerantPlanner.PhysicalProfile profile(QNode node) {
        return profiles.computeIfAbsent(node, FaultTolerantPlanner.PhysicalProfile::of);
    }

    private QNode select(List<QNode> up, QTask task) {
        QNode best = up.get(0);
        for (QNode n : up) {
            if (score(n, task) < score(best, task)) {
                best = n;
            }
        }
        return best;
    }

    private double score(QNode n, QTask task) {
        return switch (selection) {
            case FIRST_FIT -> 0;
            // counted at dispatch: the scheduler's own lists only change once the datacenter has received the QTask,
            // so QTasks dispatched at the same instant would otherwise all see an empty QNode
            case LEAST_LOADED -> outstanding.getOrDefault(n.getId(), 0);
            case LOWEST_ERROR -> profile(n).physicalError();
            case FASTEST -> task instanceof LogicalQTask l
                    ? planner.plan(l.getWorkload(), profile(n)).runtimeSeconds()
                    : 1.0 / n.getCLOPS();
        };
    }

    private void handleReturn(QTask task) {
        numQTaskSubmitted--;
        outstanding.computeIfPresent(task.getQNodeId(), (k, v) -> v > 1 ? v - 1 : null);
        JobRecord job = byAttempt.remove(task);
        if (job == null) {
            getQTaskReceivedList().add(task);
            return;
        }
        int status = task.getQTaskStatus();
        if (status == QTask.SUCCESS) {
            job.completedShots += task.getNumShots();
            complete(job, QTask.SUCCESS);
        } else if (status == QTask.FAILED_RESOURCE_UNAVAILABLE) {
            recover(job, task);
        } else {
            complete(job, status);
        }
        finishIfIdle();
    }

    private void recover(JobRecord job, QTask interrupted) {
        job.failures++;
        job.lastFailedNode = interrupted.getQNodeId();
        double progress = interrupted.getAttribute("progress") instanceof Number p ? p.doubleValue() : 0.0;
        double ran = progress > 0 ? Math.max(0.0, CloudSim.clock() - interrupted.getExecStartTime()) : 0.0;
        int kept = 0;
        if (policy.checkpointing() == RecoveryPolicy.Checkpointing.SHOT_LEVEL) {
            kept = (int) Math.floor(progress * interrupted.getNumShots());
            job.completedShots += kept;
        }
        job.wastedSeconds += progress > 0 ? ran * (1.0 - (double) kept / (progress * interrupted.getNumShots())) : 0;
        int remaining = job.original.getNumShots() - job.completedShots;
        if (remaining <= 0) {
            complete(job, QTask.SUCCESS);
            return;
        }
        // a QTask bounced from a QNode's queue never started: moving it costs no retry
        if (progress > 0 && ++job.retriesUsed > policy.maxRetries()) {
            complete(job, QTask.FAILED_RESOURCE_UNAVAILABLE);
            return;
        }
        QTask next = continuation(job, remaining);
        byAttempt.put(next, job);
        pendingRetries++;
        double wait = policy.backoffBefore(job.attempts + 1);
        Log.printlnConcat(CloudSim.clock(), ": ", getName(), ": QTask #", job.original.getQTaskId(),
                " interrupted on QNode #", interrupted.getQNodeId(), "; retrying ", remaining, " shots in ", wait, " s");
        schedule(getId(), wait, Tag.RETRY_DISPATCH, next);
    }

    private QTask continuation(JobRecord job, int shots) {
        QTask o = job.original;
        QTask next = o instanceof LogicalQTask l
                ? new LogicalQTask(o.getQTaskId(), l.getWorkload(), shots)
                : new QTask(o.getQTaskId(), o.getNumQubits(), o.getNumLayers(), shots,
                new ArrayList<>(o.getGateSet()), o.getQubitTopology());
        o.getAttributes().forEach((k, v) -> {
            if (!k.equals("progress") && !k.startsWith("duration") && !k.startsWith("ft.")) {
                next.setAttribute(k, v);
            }
        });
        next.setAttribute("ft.continuationOf", o.getQTaskId());
        next.setBrokerId(getId());
        return next;
    }

    private void complete(JobRecord job, int status) {
        job.outcome = status;
        job.finishTime = CloudSim.clock();
        QTask o = job.original;
        try {
            o.setQTaskStatus(status);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        o.setAttribute("ft.attempts", job.attempts);
        o.setAttribute("ft.failures", job.failures);
        o.setAttribute("ft.completedShots", job.completedShots);
        o.setAttribute("ft.wastedSeconds", job.wastedSeconds);
        getQTaskReceivedList().add(o);
        Log.printlnConcat(CloudSim.clock(), ": ", getName(), ": QTask #", o.getQTaskId(), " ",
                job.succeeded() ? "completed" : "failed", " after ", job.attempts, " attempt(s)");
        for (Consumer<JobRecord> l : listeners) {
            l.accept(job);
        }
    }

    private void finishIfIdle() {
        if (isIdle() && injector != null && !injector.isStopped()) {
            injector.stop();
        }
    }
}
