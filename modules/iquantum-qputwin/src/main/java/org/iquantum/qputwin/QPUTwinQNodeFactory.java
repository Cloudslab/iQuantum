/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qputwin;

import org.iquantum.backends.quantum.QNode;
import org.iquantum.backends.quantum.qubittopologies.QubitTopologyExtended;
import org.iquantum.policies.qtasks.QTaskScheduler;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Builds iQuantum {@link QNode}s from QPUTwin digital twins, so iQuantum brokers and policies see each twin's
 * real qubit count, coupling map and calibration.
 * <p>
 * The QNode's topology is a {@link QubitTopologyExtended} carrying the twin's T1/T2, readout errors, single-qubit
 * errors, and two-qubit error and duration on every coupler. Its gate set holds the twin's native gates plus the
 * standard OpenQASM gates that QPUTwin compiles to them. QPUTwin does not publish a quantum volume or CLOPS, so
 * both are estimated from the calibration: the quantum volume is {@code 2^m} for the widest square circuit
 * that keeps a two-in-three chance of no two-qubit error, and CLOPS counts circuit layers per second with the
 * per-shot overhead spread over a circuit of that depth.
 */
public final class QPUTwinQNodeFactory {

    /** Standard OpenQASM gates QPUTwin compiles to every device's native gates. */
    public static final List<String> STANDARD_GATES = List.of(
            "id", "x", "y", "z", "h", "s", "sdg", "t", "tdg", "sx", "sxdg", "rx", "ry", "rz", "p",
            "u", "u1", "u2", "u3", "cx", "cy", "cz", "ch", "swap", "crz", "rxx", "ryy", "rzz", "ccx",
            "measure", "reset", "barrier");

    /** Upper-case gate names used by iQuantum's {@code HybridSimulation} defaults. */
    public static final List<String> IQUANTUM_GATES = List.of("CX", "ID", "RZ", "SX", "X");

    private QPUTwinQNodeFactory() {
    }

    /**
     * @param id        the QNode id
     * @param device    the twin's profile
     * @param scheduler the QTask scheduler (typically a {@link QPUTwinExecutionScheduler})
     * @return the QNode
     */
    public static QNode create(int id, QPUTwinDevice device, QTaskScheduler scheduler) {
        return new QNode(id, device.numQubits(), estimateQuantumVolume(device), estimateClops(device),
                gateSet(device), topology(device), scheduler);
    }

    /**
     * @param device the twin's profile
     * @return the gates a QTask may use on it
     */
    public static List<String> gateSet(QPUTwinDevice device) {
        Set<String> gates = new LinkedHashSet<>();
        gates.addAll(device.oneQubitGates());
        gates.addAll(device.twoQubitGates());
        gates.addAll(device.virtualGates());
        gates.addAll(STANDARD_GATES);
        gates.addAll(IQUANTUM_GATES);
        return new ArrayList<>(gates);
    }

    /**
     * @param device the twin's profile
     * @return its coupling map with calibration data
     */
    public static QubitTopologyExtended topology(QPUTwinDevice device) {
        int n = device.numQubits();
        double t1 = Double.isNaN(device.t1Us()) ? 0 : device.t1Us();
        double t2 = Double.isNaN(device.t2Us()) ? 0 : device.t2Us();
        double e1 = Double.isNaN(device.oneQubitError()) ? 0 : device.oneQubitError();
        double readoutNs = Double.isNaN(device.readoutNs()) ? 0 : device.readoutNs();
        Map<Integer, QubitTopologyExtended.QubitProperties> qubits = new HashMap<>();
        for (int q = 0; q < n; q++) {
            qubits.put(q, new QubitTopologyExtended.QubitProperties(t1, t2, 0, 0, device.readoutError(),
                    device.readoutP10(), device.readoutP01(), readoutNs, 0, e1, e1));
        }
        double e2 = Double.isNaN(device.twoQubitError()) ? 0.01 : device.twoQubitError();
        double t2qNs = Double.isNaN(device.twoQubitDurationNs()) ? 0 : device.twoQubitDurationNs();
        Map<Integer, Map<Integer, QubitTopologyExtended.QubitEdge>> couplers = new HashMap<>();
        List<int[]> directed = new ArrayList<>();
        for (int[] e : device.edges()) {
            if (device.disabledQubits().contains(e[0]) || device.disabledQubits().contains(e[1])) {
                continue;
            }
            directed.add(new int[]{e[0], e[1]});
            directed.add(new int[]{e[1], e[0]});
            couplers.computeIfAbsent(e[0], k -> new HashMap<>()).put(e[1], new QubitTopologyExtended.QubitEdge(e[1], e2, t2qNs));
            couplers.computeIfAbsent(e[1], k -> new HashMap<>()).put(e[0], new QubitTopologyExtended.QubitEdge(e[0], e2, t2qNs));
        }
        return new QubitTopologyExtended(n, directed, qubits, couplers);
    }

    /**
     * @param device the twin's profile
     * @return the estimated quantum volume, {@code 2^m}
     */
    public static int estimateQuantumVolume(QPUTwinDevice device) {
        double eps = device.twoQubitError();
        if (Double.isNaN(eps) || eps <= 0) {
            eps = 1e-3;
        }
        // square circuit of width m: about 1.5 m² two-qubit gates (m/2 per layer, m layers, 3 CNOTs per SU(4))
        int m = (int) Math.floor(Math.sqrt(Math.log(1.5) / (1.5 * eps)));
        m = Math.max(1, Math.min(m, Math.min(device.numQubits(), 30)));
        return 1 << m;
    }

    /**
     * @param device the twin's profile
     * @return the estimated circuit layer operations per second
     */
    public static double estimateClops(QPUTwinDevice device) {
        double layerNs = nanOr(device.twoQubitDurationNs(), 100) + nanOr(device.oneQubitDurationNs(), 50);
        double perShotNs = nanOr(device.readoutNs(), 1000) + nanOr(device.shotOverheadUs(), 0) * 1000;
        int depth = Integer.numberOfTrailingZeros(estimateQuantumVolume(device));
        double seconds = (depth * layerNs + perShotNs) * 1e-9;
        return Math.max(1.0, depth / seconds);
    }

    private static double nanOr(double v, double fallback) {
        return Double.isNaN(v) ? fallback : v;
    }
}
