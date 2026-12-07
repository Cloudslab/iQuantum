/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qputwin;

import java.util.Locale;
import java.util.Map;

/**
 * A CHSH Bell test on a QPUTwin digital twin: a Bell pair is prepared on the twin and measured in the four CHSH
 * setting pairs, each as its own job. The twin's calibrated noise lowers S from 2√2; S above 2 certifies
 * entanglement (the basis of device-independent quantum security).
 */
public final class ChshExperiment {

    private static final double[] A = {0, Math.PI / 2};
    private static final double[] B = {Math.PI / 4, -Math.PI / 4};

    /**
     * The outcome.
     *
     * @param backend       the twin
     * @param s             the CHSH value
     * @param standardError its standard error
     * @param correlations  E(a, b) for the setting pairs (0,π/4), (0,−π/4), (π/2,π/4), (π/2,−π/4)
     */
    public record Result(String backend, double s, double standardError, double[] correlations) {

        /** @return whether S exceeds the classical bound 2 by more than three standard errors */
        public boolean violatesClassicalBound() {
            return s - 3 * standardError > 2;
        }
    }

    private ChshExperiment() {
    }

    /**
     * @param thetaA Alice's measurement angle in the X-Z plane
     * @param thetaB Bob's measurement angle
     * @return the OpenQASM 2.0 circuit: Bell pair, rotation to each measurement basis, measurement
     */
    public static String circuit(double thetaA, double thetaB) {
        return String.format(Locale.ROOT, "OPENQASM 2.0;\ninclude \"qelib1.inc\";\nqreg q[2];\ncreg c[2];\n"
                + "h q[0];\ncx q[0],q[1];\nry(%.10f) q[0];\nry(%.10f) q[1];\nmeasure q -> c;\n", -thetaA, -thetaB);
    }

    /**
     * @param counts two-bit outcome counts
     * @return the correlation E = P(equal) − P(different)
     */
    public static double correlation(Map<String, Long> counts) {
        long same = 0;
        long total = 0;
        for (Map.Entry<String, Long> e : counts.entrySet()) {
            String k = e.getKey().replace(" ", "");
            total += e.getValue();
            if (k.length() >= 2 && k.charAt(k.length() - 1) == k.charAt(k.length() - 2)) {
                same += e.getValue();
            }
        }
        return total == 0 ? 0 : (2.0 * same - total) / total;
    }

    /**
     * @param correlations E for the four setting pairs, in {@link Result#correlations()} order
     * @return S = E(0,π/4) + E(0,−π/4) + E(π/2,π/4) − E(π/2,−π/4)
     */
    public static double chsh(double[] correlations) {
        return correlations[0] + correlations[1] + correlations[2] - correlations[3];
    }

    /**
     * Runs the four jobs on a twin.
     *
     * @param client     the QPUTwin client
     * @param backend    the twin
     * @param shots      shots per setting pair
     * @param noiseScale noise scale (1 = as calibrated)
     * @param seed       sampling seed
     * @return the result
     */
    public static Result run(QPUTwinClient client, String backend, int shots, double noiseScale, long seed) {
        double[] e = new double[4];
        double variance = 0;
        int k = 0;
        for (double a : A) {
            for (double b : B) {
                QPUTwinResult r = client.run(QPUTwinJob.of(backend, circuit(a, b)).shots(shots).seed(seed + k)
                        .noise(noiseScale));
                e[k] = correlation(r.counts());
                variance += (1 - e[k] * e[k]) / shots;
                k++;
            }
        }
        return new Result(backend, chsh(e), Math.sqrt(variance), e);
    }
}
