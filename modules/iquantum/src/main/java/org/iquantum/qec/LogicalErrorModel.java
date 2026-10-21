/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qec;

/**
 * Closed-form logical error rates, for planning at scales where Monte-Carlo sampling is too slow.
 */
public final class LogicalErrorModel {

    /** Circuit-level threshold of the surface code under depolarizing noise (about 1%). */
    public static final double SURFACE_CODE_THRESHOLD = 0.01;

    /** Prefactor of the surface-code scaling law. */
    public static final double SURFACE_CODE_PREFACTOR = 0.1;

    private LogicalErrorModel() {
    }

    /**
     * The standard surface-code scaling law, {@code p_L ≈ A (p / p_th)^((d+1)/2)} per syndrome-extraction
     * round, with {@code A = 0.1} and {@code p_th = 1%} (Fowler et al., Phys. Rev. A 86, 032324, 2012).
     *
     * @param p the physical error rate per operation
     * @param d the code distance
     * @return the logical error rate per round, capped at 0.5
     */
    public static double surfaceCodePerRound(double p, int d) {
        check(p, d);
        return Math.min(0.5, SURFACE_CODE_PREFACTOR
                * Math.pow(p / SURFACE_CODE_THRESHOLD, (d + 1) / 2.0));
    }

    /**
     * Exact logical error of a distance-{@code d} repetition code with majority decoding under independent bit
     * flips: the probability that more than half of the qubits flip (ties count as failures for even d).
     *
     * @param p the bit-flip probability
     * @param d the distance
     * @return the logical error rate
     */
    public static double repetition(double p, int d) {
        check(p, d);
        double total = 0;
        for (int k = (d + 1) / 2; k <= d; k++) {
            if (2 * k == d) {
                total += 0.5 * binomial(d, k, p);   // a tie is decided by a fair guess
            } else {
                total += binomial(d, k, p);
            }
        }
        return total;
    }

    /**
     * Leading-order logical error of a distance-3 code on {@code n} qubits under independent errors: the
     * probability of two or more errors.
     *
     * @param n the number of qubits
     * @param p the error probability per qubit
     * @return the logical error rate
     */
    public static double distanceThree(int n, double p) {
        check(p, 3);
        return 1 - Math.pow(1 - p, n) - n * p * Math.pow(1 - p, n - 1);
    }

    /**
     * Logical error of a code concatenated {@code levels} times, {@code p_th (p / p_th)^(2^levels)}
     * (Aharonov–Ben-Or / Knill–Laflamme–Zurek threshold theorem).
     *
     * @param p         the physical error rate
     * @param threshold the threshold of the base code
     * @param levels    the number of concatenation levels
     * @return the logical error rate
     */
    public static double concatenated(double p, double threshold, int levels) {
        if (levels < 0) {
            throw new IllegalArgumentException("levels must be non-negative");
        }
        return Math.min(1.0, threshold * Math.pow(p / threshold, Math.pow(2, levels)));
    }

    /**
     * Output error of one round of 15-to-1 magic-state distillation, {@code 35 p³} (Bravyi and Kitaev,
     * Phys. Rev. A 71, 022316, 2005).
     *
     * @param pIn the input magic-state error
     * @return the output error
     */
    public static double distill15to1(double pIn) {
        return Math.min(1.0, 35 * pIn * pIn * pIn);
    }

    private static double binomial(int n, int k, double p) {
        if (p == 0.0 || p == 1.0) {
            return (p == 0.0 ? k == 0 : k == n) ? 1.0 : 0.0;
        }
        double logC = 0;
        for (int i = 0; i < k; i++) {
            logC += Math.log(n - i) - Math.log(i + 1);
        }
        return Math.exp(logC + k * Math.log(p) + (n - k) * Math.log1p(-p));
    }

    private static void check(double p, int d) {
        if (p < 0 || p > 1) {
            throw new IllegalArgumentException("p must be in [0, 1]");
        }
        if (d < 1) {
            throw new IllegalArgumentException("distance must be positive");
        }
    }
}
