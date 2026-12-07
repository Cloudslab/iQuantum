package org.iquantum.sim;

import org.iquantum.backends.quantum.QNode;
import org.iquantum.backends.quantum.qubittopologies.QubitTopology;
import org.iquantum.datacenters.QCloudDatacenter;
import org.iquantum.datacenters.QDatacenterCharacteristics;
import org.iquantum.policies.qtasks.QTaskSchedulerSpaceShared;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Builders shared by the quantum simulation tests. */
final class QuantumTestSupport {

    static final List<String> GATES = Arrays.asList("CX", "RZ", "X");

    private QuantumTestSupport() {
    }

    /** The 7-qubit "IBM Oslo" coupling map used by the iQuantum examples. */
    static QubitTopology osloTopology() {
        List<int[]> edges = new ArrayList<>();
        for (int[] e : new int[][]{{0, 1}, {1, 0}, {1, 2}, {1, 3}, {2, 1}, {3, 1}, {3, 5},
                {4, 5}, {5, 3}, {5, 4}, {5, 6}, {6, 5}}) {
            edges.add(e);
        }
        return new QubitTopology(7, edges);
    }

    /** A linear topology of the given size, e.g. 0-1-2 for size 3. */
    static QubitTopology line(int numQubits) {
        List<int[]> edges = new ArrayList<>();
        for (int i = 0; i + 1 < numQubits; i++) {
            edges.add(new int[]{i, i + 1});
            edges.add(new int[]{i + 1, i});
        }
        return new QubitTopology(numQubits, edges);
    }

    /** A quantum datacenter with one 7-qubit node (QV 128, 2600 CLOPS), like Example 1. */
    static QCloudDatacenter osloDatacenter(String name) throws Exception {
        QNode node = new QNode(0, 7, 128, 2600, Arrays.asList("CX", "ID", "RZ", "SX", "X"),
                osloTopology(), new QTaskSchedulerSpaceShared());
        List<QNode> nodes = new ArrayList<>();
        nodes.add(node);
        return new QCloudDatacenter(name, new QDatacenterCharacteristics(nodes, 0.0, 3.0));
    }
}
