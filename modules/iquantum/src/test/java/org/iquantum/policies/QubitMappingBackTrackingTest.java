package org.iquantum.policies.qubitMapping;

import org.iquantum.backends.quantum.qubittopologies.QubitTopology;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class QubitMappingBackTrackingTest {

    private static QubitTopology topology(int n, int[][] undirectedEdges) {
        List<int[]> edges = new ArrayList<>();
        for (int[] e : undirectedEdges) {
            edges.add(new int[]{e[0], e[1]});
            edges.add(new int[]{e[1], e[0]});
        }
        return new QubitTopology(n, edges);
    }

    /** 0-1-2-3 plus a branch 1-4. */
    private final QubitTopology node = topology(5, new int[][]{{0, 1}, {1, 2}, {2, 3}, {1, 4}});

    @Test
    void mapsAPathOntoALargerNode() {
        QubitTopology circuit = topology(3, new int[][]{{0, 1}, {1, 2}});

        Map<Integer, Integer> mapping = QubitMappingBackTracking.findMappingIndex(node, circuit);

        assertNotNull(mapping);
        assertEquals(3, mapping.size());
        assertEquals(3, mapping.values().stream().distinct().count(), "each node qubit is used once");
    }

    @Test
    void mappingRespectsCircuitConnectivity() {
        QubitTopology circuit = topology(3, new int[][]{{0, 1}, {1, 2}});

        Map<Integer, Integer> mapping = QubitMappingBackTracking.findMappingIndex(node, circuit);

        assertNotNull(mapping);
        for (int[] edge : new int[][]{{0, 1}, {1, 2}}) {
            int a = mapping.get(edge[0]);
            int b = mapping.get(edge[1]);
            boolean adjacent = node.getQubits().get(a).getNeighbors().stream()
                    .anyMatch(n -> n.getQubitIndex() == b);
            assertTrue(adjacent, "circuit edge " + edge[0] + "-" + edge[1] + " must map onto a node edge");
        }
    }

    @Test
    void namedMappingUsesQTaskAndQNodePrefixes() {
        QubitTopology circuit = topology(2, new int[][]{{0, 1}});

        Map<String, String> mapping = QubitMappingBackTracking.findMapping(node, circuit);

        assertNotNull(mapping);
        assertTrue(mapping.keySet().stream().allMatch(k -> k.startsWith("QTask q")));
        assertTrue(mapping.values().stream().allMatch(v -> v.startsWith("QNode q")));
    }

    @Test
    void returnsNullWhenTheCircuitCannotBePlaced() {
        // a star with three leaves needs a qubit of degree 3 with free neighbours; use a node that is a plain line
        QubitTopology line = topology(4, new int[][]{{0, 1}, {1, 2}, {2, 3}});
        QubitTopology star = topology(4, new int[][]{{0, 1}, {0, 2}, {0, 3}});

        assertNull(QubitMappingBackTracking.findMappingIndex(line, star));
    }

    @Test
    void returnsNullWhenTheCircuitIsLargerThanTheNode() {
        QubitTopology big = topology(6, new int[][]{{0, 1}, {1, 2}, {2, 3}, {3, 4}, {4, 5}});

        assertNull(QubitMappingBackTracking.findMappingIndex(node, big));
    }
}
