/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qcomm;

import java.util.Random;

/**
 * Qubit-level emulation of what distributed entanglement is used for: quantum teleportation, superdense coding and
 * entanglement swapping, with imperfect (Werner) pairs. The emulated averages can be compared with the closed forms
 * that the quantum-network simulator uses ({@link org.iquantum.qnet.EntanglementPhysics}).
 */
public final class EntanglementApplications {

    /**
     * A Monte-Carlo estimate.
     *
     * @param mean          the mean
     * @param standardError its standard error
     * @param trials        the number of trials
     */
    public record Estimate(double mean, double standardError, int trials) {
    }

    private EntanglementApplications() {
    }

    /**
     * @param fidelity the fidelity to |Φ+⟩, in [1/4, 1]
     * @return a Werner pair on qubits 0 and 1
     */
    public static QState wernerPair(double fidelity) {
        if (fidelity < 0.25 || fidelity > 1) {
            throw new IllegalArgumentException("Werner fidelity must be in [1/4, 1]");
        }
        return QState.bellPair().depolarize(1, (4 * fidelity - 1) / 3);
    }

    /**
     * Teleports Haar-random qubit states with a Werner pair and measures how well they arrive.
     *
     * @param pairFidelity the pair's fidelity
     * @param trials       the number of teleported states
     * @param seed         random seed
     * @return the average fidelity of the teleported state (theory: {@code (2F + 1)/3})
     */
    public static Estimate teleportation(double pairFidelity, int trials, long seed) {
        Random rng = new Random(seed);
        double sum = 0;
        double sq = 0;
        for (int t = 0; t < trials; t++) {
            QState.Gate u = QState.Gate.random(rng);
            double[] psiRe = {u.re()[0], u.re()[2]};                 // ψ = U|0⟩: first column
            double[] psiIm = {u.im()[0], u.im()[2]};
            QState s = QState.zero(1).apply(u, 0).tensor(wernerPair(pairFidelity));   // 0 = ψ, 1 = Alice, 2 = Bob
            s.cnot(0, 1).apply(QState.Gate.H, 0);
            int m0 = s.measure(0, 0, rng);
            int m1 = s.measure(1, 0, rng);
            if (m1 == 1) {
                s.apply(QState.Gate.X, 2);
            }
            if (m0 == 1) {
                s.apply(QState.Gate.Z, 2);
            }
            double f = s.fidelity(2, psiRe, psiIm);
            sum += f;
            sq += f * f;
        }
        return estimate(sum, sq, trials);
    }

    /**
     * Sends two classical bits per qubit with superdense coding: Alice encodes on her half of a Werner pair, sends it
     * to Bob over a channel, and Bob decodes with a Bell measurement.
     *
     * @param pairFidelity the pair's fidelity
     * @param channel      the channel carrying Alice's qubit (its intrinsic error applies)
     * @param trials       the number of two-bit messages
     * @param seed         random seed
     * @return the probability that both bits arrive correctly (theory with a noiseless channel: F)
     */
    public static Estimate superdenseCoding(double pairFidelity, OpticalChannel channel, int trials, long seed) {
        Random rng = new Random(seed);
        int ok = 0;
        for (int t = 0; t < trials; t++) {
            boolean zBit = rng.nextBoolean();
            boolean xBit = rng.nextBoolean();
            QState s = wernerPair(pairFidelity);
            if (xBit) {
                s.apply(QState.Gate.X, 0);
            }
            if (zBit) {
                s.apply(QState.Gate.Z, 0);
            }
            channel.applyNoise(s, 0);
            s.cnot(0, 1).apply(QState.Gate.H, 0);
            boolean gotZ = s.measure(0, 0, rng) == 1;
            boolean gotX = s.measure(1, 0, rng) == 1;
            ok += gotZ == zBit && gotX == xBit ? 1 : 0;
        }
        double p = (double) ok / trials;
        return new Estimate(p, Math.sqrt(p * (1 - p) / trials), trials);
    }

    /**
     * Swaps two Werner pairs with a Bell measurement in the middle and measures the fidelity of the resulting pair.
     *
     * @param f1     fidelity of the first pair
     * @param f2     fidelity of the second pair
     * @param trials the number of swaps
     * @param seed   random seed
     * @return the average fidelity of the swapped pair (theory: {@code F1F2 + (1−F1)(1−F2)/3})
     */
    public static Estimate entanglementSwapping(double f1, double f2, int trials, long seed) {
        Random rng = new Random(seed);
        double sum = 0;
        double sq = 0;
        for (int t = 0; t < trials; t++) {
            QState s = wernerPair(f1).tensor(wernerPair(f2));          // pairs (0,1) and (2,3)
            s.cnot(1, 2).apply(QState.Gate.H, 1);
            int m1 = s.measure(1, 0, rng);
            int m2 = s.measure(2, 0, rng);
            if (m2 == 1) {
                s.apply(QState.Gate.X, 3);
            }
            if (m1 == 1) {
                s.apply(QState.Gate.Z, 3);
            }
            double f = s.bellFidelity(0, 3);
            sum += f;
            sq += f * f;
        }
        return estimate(sum, sq, trials);
    }

    private static Estimate estimate(double sum, double sq, int n) {
        double mean = sum / n;
        double var = Math.max(0, sq / n - mean * mean);
        return new Estimate(mean, Math.sqrt(var / n), n);
    }
}
