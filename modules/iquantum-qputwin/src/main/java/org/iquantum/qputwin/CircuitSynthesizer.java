/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qputwin;

import java.util.Locale;
import java.util.Random;

/**
 * Turns an abstract iQuantum QTask (qubits × layers) into a concrete OpenQASM 2.0 circuit a digital twin can
 * run: each layer applies a random Z rotation and a √X to every qubit, then CNOTs on alternating neighbouring
 * pairs (a brickwork pattern), and every qubit is measured at the end. Circuits are reproducible for a seed.
 */
public final class CircuitSynthesizer {

    private CircuitSynthesizer() {
    }

    /**
     * @param qubits the circuit width
     * @param layers the number of layers
     * @param seed   the seed of the rotation angles
     * @return OpenQASM 2.0 source
     */
    public static String layered(int qubits, int layers, long seed) {
        if (qubits <= 0 || layers <= 0) {
            throw new IllegalArgumentException("qubits and layers must be positive");
        }
        Random rng = new Random(seed);
        StringBuilder q = new StringBuilder(64 + qubits * layers * 40);
        q.append("OPENQASM 2.0;\ninclude \"qelib1.inc\";\n");
        q.append("qreg q[").append(qubits).append("];\ncreg c[").append(qubits).append("];\n");
        for (int l = 0; l < layers; l++) {
            for (int i = 0; i < qubits; i++) {
                q.append(String.format(Locale.ROOT, "rz(%.6f) q[%d];%nsx q[%d];%n",
                        (rng.nextDouble() * 2 - 1) * Math.PI, i, i));
            }
            for (int i = l % 2; i + 1 < qubits; i += 2) {
                q.append("cx q[").append(i).append("],q[").append(i + 1).append("];\n");
            }
        }
        q.append("measure q -> c;\n");
        return q.toString();
    }

    /**
     * A GHZ-state preparation: H on qubit 0, then a chain of CNOTs, then measurement. On an ideal device it
     * yields only the all-zeros and all-ones outcomes, which makes it a handy fidelity probe.
     *
     * @param qubits the number of qubits
     * @return OpenQASM 2.0 source
     */
    public static String ghz(int qubits) {
        if (qubits < 2) {
            throw new IllegalArgumentException("a GHZ state needs at least two qubits");
        }
        StringBuilder q = new StringBuilder("OPENQASM 2.0;\ninclude \"qelib1.inc\";\n");
        q.append("qreg q[").append(qubits).append("];\ncreg c[").append(qubits).append("];\nh q[0];\n");
        for (int i = 0; i + 1 < qubits; i++) {
            q.append("cx q[").append(i).append("],q[").append(i + 1).append("];\n");
        }
        q.append("measure q -> c;\n");
        return q.toString();
    }
}
