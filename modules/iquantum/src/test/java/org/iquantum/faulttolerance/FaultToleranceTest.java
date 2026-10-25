package org.iquantum.faulttolerance;

import org.cloudbus.cloudsim.Log;
import org.cloudbus.cloudsim.core.CloudSim;
import org.iquantum.backends.quantum.QNode;
import org.iquantum.backends.quantum.qubittopologies.QubitTopology;
import org.iquantum.core.QuantumSim;
import org.iquantum.datacenters.QCloudDatacenter;
import org.iquantum.datacenters.QDatacenterCharacteristics;
import org.iquantum.policies.qtasks.QTaskSchedulerSpaceShared;
import org.iquantum.qec.FaultTolerantPlanner;
import org.iquantum.tasks.QTask;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FaultToleranceTest {

    private static final List<String> GATES = List.of("cx", "rz", "sx", "x");

    @BeforeAll
    static void quiet() {
        Log.setDisabled(true);
    }

    @AfterAll
    static void loud() {
        Log.setDisabled(false);
    }

    private static QubitTopology line(int n) {
        List<int[]> edges = new ArrayList<>();
        for (int i = 0; i + 1 < n; i++) {
            edges.add(new int[]{i, i + 1});
            edges.add(new int[]{i + 1, i});
        }
        return new QubitTopology(n, edges);
    }

    /** A 7-qubit QNode at 1000 CLOPS: a 100-layer, 1000-shot QTask takes 100 s. */
    private static QNode node(int id) {
        return new QNode(id, 7, 32, 1000, new ArrayList<>(GATES), line(7), new QTaskSchedulerSpaceShared());
    }

    private static QTask task(int id) {
        return new QTask(id, 3, 100, 1000, new ArrayList<>(GATES), line(3));
    }

    private record Run(FaultTolerantQBroker broker, FaultInjector injector, double end) {
        FaultTolerantQBroker.JobRecord job(int i) {
            return broker.getJobs().get(i);
        }
    }

    /** One quantum datacenter with the given QNodes; QNode 0 fails at {@code failAt} for {@code downtime}. */
    private static Run simulate(int nodes, RecoveryPolicy policy, double failAt, double downtime, List<QTask> tasks)
            throws Exception {
        QuantumSim.init(1, Calendar.getInstance(), false);
        List<QNode> list = new ArrayList<>();
        for (int i = 0; i < nodes; i++) {
            list.add(node(i));
        }
        QCloudDatacenter dc = new QCloudDatacenter("QDC", new QDatacenterCharacteristics(list, 0.0, 3.0));
        FaultTolerantQBroker broker = new FaultTolerantQBroker("FTBroker", policy,
                FaultTolerantQBroker.Selection.FIRST_FIT);
        FaultInjector injector = new FaultInjector("Faults", List.of(dc), FailureModel.none(), 1, 1e6);
        if (failAt >= 0) {
            injector.scheduleFailure(list.get(0), failAt, downtime);
        }
        broker.setFaultInjector(injector);
        broker.submitQTaskList(tasks);
        double end = CloudSim.startSimulation();
        CloudSim.stopSimulation();
        return new Run(broker, injector, end);
    }

    @Test
    void withoutFailuresEveryQTaskRunsOnce() throws Exception {
        Run r = simulate(2, RecoveryPolicy.retry(3), -1, 0, List.of(task(0)));
        FaultTolerantQBroker.JobRecord job = r.job(0);
        assertTrue(job.succeeded());
        assertEquals(1, job.getAttempts());
        assertEquals(0, job.getFailures());
        assertEquals(100, job.getMakespan(), 0.5);
        assertEquals(1, r.broker().getQTaskReceivedList().size());
    }

    @Test
    void anInterruptedQTaskIsRetriedOnAnotherQNode() throws Exception {
        Run r = simulate(2, RecoveryPolicy.retry(3), 50, 30, List.of(task(0)));
        FaultTolerantQBroker.JobRecord job = r.job(0);
        assertTrue(job.succeeded());
        assertEquals(2, job.getAttempts());
        assertEquals(1, job.getFailures());
        assertEquals(List.of(0, 1), job.getNodesTried());
        assertEquals(151, job.getFinishTime(), 1.0);       // 50 s lost, 1 s backoff, full 100 s rerun
        assertEquals(50, job.getWastedSeconds(), 1.0);
        assertEquals(1000, job.getCompletedShots());
        assertEquals(QTask.SUCCESS, job.getQTask().getQTaskStatus());
        assertEquals(2, job.getQTask().getAttribute("ft.attempts"));
        assertEquals(1, r.injector().getFailureCount());
    }

    @Test
    void checkpointingKeepsTheCompletedShots() throws Exception {
        Run r = simulate(2, RecoveryPolicy.retryWithCheckpoints(3), 50, 30, List.of(task(0)));
        FaultTolerantQBroker.JobRecord job = r.job(0);
        assertTrue(job.succeeded());
        assertEquals(101, job.getFinishTime(), 1.0);       // only the remaining ~500 shots are rerun
        assertTrue(job.getWastedSeconds() < 1.0, "wasted " + job.getWastedSeconds());
        assertEquals(1000, job.getCompletedShots());
    }

    @Test
    void withoutRecoveryAnInterruptedQTaskFails() throws Exception {
        Run r = simulate(2, RecoveryPolicy.none(), 50, 30, List.of(task(0)));
        FaultTolerantQBroker.JobRecord job = r.job(0);
        assertFalse(job.succeeded());
        assertEquals(QTask.FAILED_RESOURCE_UNAVAILABLE, job.getOutcome());
        assertEquals(50, job.getFinishTime(), 1.0);
        assertEquals(1, r.broker().getQTaskReceivedList().size());
    }

    @Test
    void aQTaskWaitsForTheRepairWhenNoOtherQNodeCanRunIt() throws Exception {
        Run r = simulate(1, RecoveryPolicy.retry(3), 50, 30, List.of(task(0)));
        FaultTolerantQBroker.JobRecord job = r.job(0);
        assertTrue(job.succeeded());
        assertEquals(List.of(0, 0), job.getNodesTried());
        assertTrue(job.getFinishTime() >= 180 && job.getFinishTime() < 183, "finish " + job.getFinishTime());
    }

    @Test
    void queuedQTasksAreRecoveredToo() throws Exception {
        List<QTask> tasks = List.of(task(0), task(1), task(2));
        Run r = simulate(2, RecoveryPolicy.retry(3), 50, 30, tasks);
        assertEquals(3, r.broker().getJobs().size());
        for (FaultTolerantQBroker.JobRecord job : r.broker().getJobs()) {
            assertTrue(job.succeeded(), "QTask #" + job.getQTask().getQTaskId());
        }
        assertEquals(3, r.broker().getQTaskReceivedList().size());
        assertTrue(r.broker().isIdle());
    }

    @Test
    void logicalQTasksGoToAQNodeLargeEnoughForTheirPlan() throws Exception {
        QuantumSim.init(1, Calendar.getInstance(), false);
        QNode small = new QNode(0, 127, 64, 5000, new ArrayList<>(GATES), line(127), FaultTolerance.scheduler());
        QNode large = new QNode(1, 2000, 1024, 5000, new ArrayList<>(GATES), line(2000), FaultTolerance.scheduler());
        QCloudDatacenter dc = new QCloudDatacenter("QDC",
                new QDatacenterCharacteristics(new ArrayList<>(List.of(small, large)), 0.0, 3.0));
        FaultTolerantQBroker broker = new FaultTolerantQBroker("FTBroker", RecoveryPolicy.retry(1),
                FaultTolerantQBroker.Selection.FIRST_FIT);
        LogicalQTask logical = new LogicalQTask(0, new FaultTolerantPlanner.Workload(2, 10, 0, 1e-3), 100);
        LogicalQTask huge = new LogicalQTask(1, new FaultTolerantPlanner.Workload(500, 10_000, 1_000_000, 1e-6), 1);
        broker.submitQTaskList(List.of(logical, huge));
        CloudSim.startSimulation();
        CloudSim.stopSimulation();

        FaultTolerantPlanner.Plan plan = logical.getPlan();
        assertNotNull(plan);
        assertTrue(plan.feasible());
        assertEquals(9, plan.distance());
        assertEquals(1458, plan.physicalQubits());
        assertEquals(QTask.SUCCESS, logical.getQTaskStatus());
        assertEquals(1, logical.getQNodeId());
        assertEquals(QTask.FAILED_QUBITS_INSUFFICIENT, huge.getQTaskStatus());
    }

    @Test
    void randomFailuresAreReproducibleAndTheSimulationEnds() throws Exception {
        double[] first = randomRun(42);
        double[] second = randomRun(42);
        assertEquals(first.length, second.length);
        for (int i = 0; i < first.length; i++) {
            assertEquals(first[i], second[i], 1e-9);
        }
    }

    @Test
    void leastLoadedSpreadsQTasksSubmittedTogether() throws Exception {
        QuantumSim.init(1, Calendar.getInstance(), false);
        List<QNode> list = new ArrayList<>(List.of(node(0), node(1), node(2)));
        new QCloudDatacenter("QDC", new QDatacenterCharacteristics(list, 0.0, 3.0));
        FaultTolerantQBroker broker = new FaultTolerantQBroker("FTBroker", RecoveryPolicy.none(),
                FaultTolerantQBroker.Selection.LEAST_LOADED);
        List<QTask> tasks = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            tasks.add(task(i));
        }
        broker.submitQTaskList(tasks);
        double end = CloudSim.startSimulation();
        CloudSim.stopSimulation();
        int[] perNode = new int[3];
        for (FaultTolerantQBroker.JobRecord job : broker.getJobs()) {
            assertTrue(job.succeeded());
            perNode[job.getNodesTried().get(0)]++;
            assertSame(job.getQTask(), job.getLastAttempt(), "no retry: the last attempt is the QTask itself");
        }
        // dispatched at the same instant, the nine QTasks are spread three per QNode, so they finish in 300 s
        // (100 s each, one after another on every QNode) instead of 900 s on one QNode
        assertArrayEquals(new int[]{3, 3, 3}, perNode);
        assertEquals(300, end, 1);
    }

    private static double[] randomRun(long seed) throws Exception {
        QuantumSim.init(1, Calendar.getInstance(), false);
        List<QNode> list = new ArrayList<>(List.of(node(0), node(1), node(2)));
        QCloudDatacenter dc = new QCloudDatacenter("QDC", new QDatacenterCharacteristics(list, 0.0, 3.0));
        FaultTolerantQBroker broker = new FaultTolerantQBroker("FTBroker", RecoveryPolicy.retryWithCheckpoints(10),
                FaultTolerantQBroker.Selection.LEAST_LOADED);
        FaultInjector injector = new FaultInjector("Faults", List.of(dc), FailureModel.exponential(150, 20), seed, 1e5);
        broker.setFaultInjector(injector);
        List<QTask> tasks = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            tasks.add(task(i));
        }
        broker.submitQTaskList(tasks);
        double end = CloudSim.startSimulation();
        CloudSim.stopSimulation();
        assertTrue(injector.isStopped());
        assertTrue(injector.getFailureCount() > 0, "expected at least one failure");
        assertTrue(end < 1e5, "simulation should end once the work is done, not at the horizon");
        double[] out = new double[tasks.size() + 1];
        for (int i = 0; i < tasks.size(); i++) {
            FaultTolerantQBroker.JobRecord job = broker.getJobs().get(i);
            assertTrue(job.succeeded(), "QTask #" + i);
            out[i] = job.getFinishTime();
        }
        out[tasks.size()] = injector.getFailureCount();
        return out;
    }

    @Test
    void aPreviousSimulationsNetworkTopologyDoesNotLeakIntoTheNext() throws Exception {
        // a CloudSim simulation that declares a network link between its entities 2 and 3, like NetworkExample4
        org.cloudbus.cloudsim.core.CloudSim.init(1, Calendar.getInstance(), false);
        org.cloudbus.cloudsim.NetworkTopology.addLink(2, 3, 10.0, 10);
        assertTrue(org.cloudbus.cloudsim.NetworkTopology.isNetworkEnabled());
        // the next quantum simulation reuses those ids for its own entities and must not inherit the latency
        Run r = simulate(2, RecoveryPolicy.retry(3), -1, 0, List.of(task(0)));
        assertTrue(r.job(0).succeeded());
        assertEquals(100, r.job(0).getMakespan(), 0.5);
    }

    @Test
    void policiesValidateTheirArguments() {
        assertEquals(1.0, RecoveryPolicy.retry(2).backoffBefore(2));
        assertEquals(2.0, RecoveryPolicy.retry(2).backoffBefore(3));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> new RecoveryPolicy(-1, 0, 1, RecoveryPolicy.Checkpointing.NONE, 0, false));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> FailureModel.exponential(0, 1));
    }
}
