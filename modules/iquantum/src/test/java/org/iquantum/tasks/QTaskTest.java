package org.iquantum.tasks;

import org.iquantum.backends.quantum.qubittopologies.QubitTopology;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class QTaskTest {

    private static final List<String> GATES = Arrays.asList("CX", "RZ");
    private static final QubitTopology TOPOLOGY = new QubitTopology(2, new ArrayList<>());

    @Test
    void newQTaskIsCreatedAndUnassigned() {
        QTask task = new QTask(7, 2, 10, 100, GATES, TOPOLOGY);

        assertEquals(7, task.getQTaskId());
        assertEquals(QTask.CREATED, task.getQTaskStatus());
        assertEquals(-1, task.getBrokerId());
        assertEquals(-1, task.getQNodeId());
        assertEquals(2, task.getNumQubits());
    }

    @Test
    void keepsLayersAndShots() {
        QTask task = new QTask(0, 2, 52, 3000, GATES, TOPOLOGY);

        assertEquals(52, task.getNumLayers());
        assertEquals(3000, task.getNumShots());
    }

    @Test
    void extendedConstructorKeepsBackendAndApplication() {
        QTask task = new QTask(0, 2, 10, 100, GATES, TOPOLOGY, "ibm_hanoi", "qft");

        assertEquals("ibm_hanoi", task.getPreferredBackend());
        assertEquals("qft", task.getApplicationName());
    }

    @Test
    void rejectsNonPositiveSizes() {
        assertThrows(IllegalArgumentException.class, () -> new QTask(0, 0, 10, 100, GATES, TOPOLOGY));
        assertThrows(IllegalArgumentException.class, () -> new QTask(0, 2, 0, 100, GATES, TOPOLOGY));
        assertThrows(IllegalArgumentException.class, () -> new QTask(0, 2, 10, 0, GATES, TOPOLOGY));
    }

    @Test
    void rejectsMissingGatesOrTopology() {
        assertThrows(IllegalArgumentException.class, () -> new QTask(0, 2, 10, 100, null, TOPOLOGY));
        assertThrows(IllegalArgumentException.class, () -> new QTask(0, 2, 10, 100, new ArrayList<>(), TOPOLOGY));
        assertThrows(IllegalArgumentException.class, () -> new QTask(0, 2, 10, 100, GATES, null));
    }
}
