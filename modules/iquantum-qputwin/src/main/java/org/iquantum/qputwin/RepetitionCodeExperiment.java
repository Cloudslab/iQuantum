/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qputwin;

import org.iquantum.qec.CodeLibrary;
import org.iquantum.qec.CssCode;
import org.iquantum.qec.Decoder;

import java.util.BitSet;
import java.util.Map;

/**
 * A repetition-code memory experiment on a QPUTwin digital twin: error correction measured on the twin's
 * calibrated noise, decoded with iQuantum's own decoder.
 * <p>
 * A distance-{@code d} code stores logical |1⟩ as {@code d} data qubits in |1⟩; every round applies
 * {@code X·X} (the identity) to each data qubit, separated by barriers so the compiler keeps the gates and
 * their noise. All qubits are then measured, the parity checks are computed from the readout and decoded with
 * {@link Decoder#forXErrors}. An unencoded qubit put through the same rounds gives the physical error rate to
 * compare with. Encoding helps when the logical error rate is below the physical one.
 */
public final class RepetitionCodeExperiment {

    /**
     * The outcome of an experiment.
     *
     * @param backend           the twin
     * @param distance          the code distance
     * @param rounds            the idle rounds
     * @param noiseScale        the noise scale used
     * @param shots             shots per circuit
     * @param logicalErrorRate  failure rate of the decoded logical qubit
     * @param physicalErrorRate failure rate of the unencoded qubit
     * @param encodedCounts     raw counts of the encoded circuit
     */
    public record Result(String backend, int distance, int rounds, double noiseScale, int shots,
                         double logicalErrorRate, double physicalErrorRate, Map<String, Long> encodedCounts) {

        /** @return whether the code beat the unencoded qubit */
        public boolean protects() {
            return logicalErrorRate < physicalErrorRate;
        }
    }

    private RepetitionCodeExperiment() {
    }

    /**
     * @param distance the code distance
     * @param rounds   the idle rounds
     * @return the encoded memory circuit
     */
    public static String encodedCircuit(int distance, int rounds) {
        return circuit(distance, rounds);
    }

    /**
     * Runs the experiment.
     *
     * @param client     the QPUTwin client
     * @param backend    the twin, for example {@code "ionq_forte"}
     * @param distance   the code distance (odd, at least 3)
     * @param rounds     the idle rounds
     * @param noiseScale multiplies every calibrated error rate
     * @param shots      shots per circuit
     * @param seed       the sampling seed
     * @return the result
     */
    public static Result run(QPUTwinClient client, String backend, int distance, int rounds, double noiseScale,
                             int shots, long seed) {
        if (distance < 3 || distance % 2 == 0) {
            throw new IllegalArgumentException("distance must be odd and at least 3");
        }
        if (rounds < 0) {
            throw new IllegalArgumentException("rounds must be non-negative");
        }
        CssCode code = CodeLibrary.repetition(distance);
        Decoder decoder = Decoder.forXErrors(code);
        QPUTwinResult encoded = client.run(QPUTwinJob.of(backend, circuit(distance, rounds))
                .shots(shots).seed(seed).noise(noiseScale));
        QPUTwinResult bare = client.run(QPUTwinJob.of(backend, circuit(1, rounds))
                .shots(shots).seed(seed + 1).noise(noiseScale));

        long logicalFailures = 0;
        for (Map.Entry<String, Long> e : encoded.counts().entrySet()) {
            if (decodesToZero(e.getKey(), code, decoder)) {
                logicalFailures += e.getValue();
            }
        }
        long physicalFailures = bare.counts().getOrDefault("0", 0L);
        return new Result(backend, distance, rounds, noiseScale, shots, (double) logicalFailures / shots,
                (double) physicalFailures / shots, encoded.counts());
    }

    /**
     * Decodes one readout. Logical |1⟩ was stored, so the shot fails when the corrected data read |0⟩.
     *
     * @param bitstring the readout, clbit 0 rightmost
     * @param code      the repetition code
     * @param decoder   the decoder
     * @return whether the decoded logical value is 0
     */
    static boolean decodesToZero(String bitstring, CssCode code, Decoder decoder) {
        String bits = bitstring.replace(" ", "");
        int d = code.dataQubits();
        BitSet flipped = new BitSet(d);                 // data qubits that read 0 instead of the stored 1
        for (int i = 0; i < d; i++) {
            if (bits.charAt(bits.length() - 1 - i) == '0') {
                flipped.set(i);
            }
        }
        BitSet residual = (BitSet) flipped.clone();
        residual.xor(decoder.decode(code.syndromeOfX(flipped)));
        return code.isLogicalXFailure(residual);
    }

    private static String circuit(int qubits, int rounds) {
        StringBuilder q = new StringBuilder("OPENQASM 2.0;\ninclude \"qelib1.inc\";\n");
        q.append("qreg q[").append(qubits).append("];\ncreg c[").append(qubits).append("];\n");
        for (int i = 0; i < qubits; i++) {
            q.append("x q[").append(i).append("];\n");
        }
        for (int r = 0; r < rounds; r++) {
            for (int rep = 0; rep < 2; rep++) {
                q.append("barrier q;\n");
                for (int i = 0; i < qubits; i++) {
                    q.append("x q[").append(i).append("];\n");
                }
            }
        }
        q.append("barrier q;\nmeasure q -> c;\n");
        return q.toString();
    }
}
