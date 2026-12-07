package org.iquantum.sim;

import org.cloudbus.cloudsim.core.CloudSim;
import org.iquantum.brokers.QBroker;
import org.iquantum.brokers.QCloudBroker;
import org.iquantum.core.QuantumSim;
import org.iquantum.datacenters.QCloudDatacenter;
import org.iquantum.tasks.QTask;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.iquantum.sim.QuantumTestSupport.GATES;
import static org.iquantum.sim.QuantumTestSupport.line;

/**
 * End-to-end quantum simulations on the CloudSim engine. The expected times are the ones the
 * original iQuantum toolkit produces for the same inputs (iQuantum Example 3).
 */
class QuantumSimulationTest {

    private static final double DELTA = 0.005;

    private static QTask task(int id, int qubits, int layers, int shots, QBroker broker, QCloudDatacenter dc) {
        QTask t = new QTask(id, qubits, layers, shots, GATES, line(Math.min(qubits, 3)));
        t.setBrokerId(broker.getId());
        t.setQNodeId(dc.getCharacteristics().getQNodeList().get(0).getId());
        return t;
    }

    private static List<QTask> run(List<QTask> tasks, QBroker broker) {
        broker.submitQTaskList(tasks);
        CloudSim.startSimulation();
        CloudSim.stopSimulation();
        return broker.getQTaskReceivedList();
    }

    @Test
    void aQTaskRunsToCompletionOnTheCloudSimClock() throws Exception {
        QuantumSim.init(1, Calendar.getInstance(), false);
        QCloudDatacenter dc = QuantumTestSupport.osloDatacenter("QDatacenter_0");
        QBroker broker = new QCloudBroker("QBroker");
        List<QTask> tasks = new ArrayList<>();
        tasks.add(task(0, 4, 52, 3000, broker, dc));

        List<QTask> received = run(tasks, broker);

        assertEquals(1, received.size());
        QTask done = received.get(0);
        assertEquals(QTask.SUCCESS, done.getQTaskStatus());
        // 52 layers * 3000 shots / 2600 CLOPS = 60 s, starting after the 0.01 s event gap
        assertEquals(60.0, done.getActualQPUTime(), DELTA);
        assertEquals(0.01, done.getExecStartTime(), DELTA);
        assertEquals(60.01, done.getFinishTime(), DELTA);
        assertEquals(dc.getId(), done.getResourceId());
    }

    @Test
    void aQTaskNeedingMoreQubitsThanTheNodeFails() throws Exception {
        QuantumSim.init(1, Calendar.getInstance(), false);
        QCloudDatacenter dc = QuantumTestSupport.osloDatacenter("QDatacenter_0");
        QBroker broker = new QCloudBroker("QBroker");
        List<QTask> tasks = new ArrayList<>();
        tasks.add(task(0, 10, 58, 1000, broker, dc)); // the node has 7 qubits

        List<QTask> received = run(tasks, broker);

        assertEquals(1, received.size());
        assertEquals(QTask.FAILED_QUBITS_INSUFFICIENT, received.get(0).getQTaskStatus());
    }

    @Test
    void tasksOnOneNodeRunOneAfterTheOther() throws Exception {
        QuantumSim.init(1, Calendar.getInstance(), false);
        QCloudDatacenter dc = QuantumTestSupport.osloDatacenter("QDatacenter_0");
        QBroker broker = new QCloudBroker("QBroker");
        List<QTask> tasks = new ArrayList<>();
        tasks.add(task(0, 4, 52, 3000, broker, dc)); // 60 s
        tasks.add(task(1, 3, 58, 4000, broker, dc)); // 89.23 s

        List<QTask> received = run(tasks, broker);

        assertEquals(2, received.size());
        QTask first = received.stream().filter(t -> t.getQTaskId() == 0).findFirst().orElseThrow();
        QTask second = received.stream().filter(t -> t.getQTaskId() == 1).findFirst().orElseThrow();
        assertEquals(QTask.SUCCESS, first.getQTaskStatus());
        assertEquals(QTask.SUCCESS, second.getQTaskStatus());
        assertEquals(first.getFinishTime(), second.getExecStartTime(), DELTA, "space-shared node");
        // 58 * 4000 / 2600 = 89.23 s, which the scheduler rounds up to the 0.01 s event granularity (as iQuantum did)
        assertEquals(89.24, second.getActualQPUTime(), DELTA);
    }

    @Test
    void consecutiveSimulationsInOneJvmAreIndependent() throws Exception {
        for (int run = 0; run < 2; run++) {
            QuantumSim.init(1, Calendar.getInstance(), false);
            QCloudDatacenter dc = QuantumTestSupport.osloDatacenter("QDatacenter_0");
            QBroker broker = new QCloudBroker("QBroker");
            List<QTask> tasks = new ArrayList<>();
            tasks.add(task(0, 4, 52, 3000, broker, dc));

            List<QTask> received = run(tasks, broker);

            assertEquals(1, received.size(), "run " + run);
            assertEquals(60.01, received.get(0).getFinishTime(), DELTA, "run " + run);
        }
    }

    @Test
    void quantumInformationServiceIsClearedAtShutdown() throws Exception {
        QuantumSim.init(1, Calendar.getInstance(), false);
        assertTrue(QuantumSim.getQuantumInformationServiceEntityId() >= 0);
        QCloudDatacenter dc = QuantumTestSupport.osloDatacenter("QDatacenter_0");
        QBroker broker = new QCloudBroker("QBroker");
        List<QTask> tasks = new ArrayList<>();
        tasks.add(task(0, 4, 52, 3000, broker, dc));

        run(tasks, broker);

        // the information service hands its list back to the entities on shutdown
        assertTrue(QuantumSim.getQuantumResourceList().isEmpty());
    }
}
