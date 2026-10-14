package org.iquantum.backends.quantum;

import org.iquantum.backends.quantum.qubittopologies.QubitTopology;
import org.iquantum.policies.qtasks.QTaskSchedulerSpaceShared;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class QNodeTest {

    private static final List<String> GATES = Arrays.asList("CX", "X");
    private static final QubitTopology TOPOLOGY = new QubitTopology(3, new ArrayList<>());

    private static QNode node(int qubits, int qv, double clops) {
        return new QNode(1, qubits, qv, clops, GATES, TOPOLOGY, new QTaskSchedulerSpaceShared());
    }

    @Test
    void exposesItsConfiguration() {
        QNode node = node(3, 8, 1500);

        assertEquals(1, node.getId());
        assertEquals(3, node.getNumQubits());
        assertEquals(8, node.getQuantumVolume());
        assertEquals(1500, node.getCLOPS());
        assertEquals(GATES, node.getGateSets());
    }

    @Test
    void quantumVolumeCannotExceedTwoToTheQubits() {
        assertDoesNotThrow(() -> node(3, 8, 100));
        assertThrows(IllegalArgumentException.class, () -> node(3, 9, 100));
    }

    @Test
    void rejectsNonPositiveParameters() {
        assertThrows(IllegalArgumentException.class, () -> node(0, 1, 100));
        assertThrows(IllegalArgumentException.class, () -> node(3, 0, 100));
        assertThrows(IllegalArgumentException.class, () -> node(3, 8, 0));
    }

    @Test
    void rejectsMissingCollaborators() {
        assertThrows(IllegalArgumentException.class,
                () -> new QNode(1, 3, 8, 100, null, TOPOLOGY, new QTaskSchedulerSpaceShared()));
        assertThrows(IllegalArgumentException.class,
                () -> new QNode(1, 3, 8, 100, GATES, null, new QTaskSchedulerSpaceShared()));
        assertThrows(IllegalArgumentException.class,
                () -> new QNode(1, 3, 8, 100, GATES, TOPOLOGY, null));
    }
}
