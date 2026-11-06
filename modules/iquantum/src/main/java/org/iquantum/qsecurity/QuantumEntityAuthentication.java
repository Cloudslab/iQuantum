/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qsecurity;

import org.iquantum.qcomm.OpticalChannel;
import org.iquantum.qcomm.QState;

import java.util.Random;

/**
 * Quantum entity authentication with a pre-shared secret: the verifier sends n qubits, each a random bit encoded in
 * the basis given by the shared secret; the prover, who knows the bases, measures them correctly and returns the
 * bits; the verifier accepts when the error fraction stays below a threshold. An impersonator without the secret
 * must guess each basis and gets a quarter of the bits wrong, so the chance of impersonation falls exponentially
 * with n, while channel noise sets the honest prover's rejection rate.
 * <p>
 * The emulation measures real qubits through the channel; the binomial formulas give the exact acceptance
 * probabilities to compare with.
 */
public final class QuantumEntityAuthentication {

    /** Who answers the verifier's challenge. */
    public enum Prover {
        /** The legitimate prover, who knows every basis. */
        HONEST,
        /** An impersonator who knows no basis and guesses. */
        IMPERSONATOR,
        /** An impersonator who learned part of the secret ({@link Config#knownFraction()}). */
        PARTIAL_KNOWLEDGE
    }

    /**
     * An authentication setup.
     *
     * @param rounds        qubits per authentication session
     * @param threshold     the maximum error fraction accepted
     * @param channel       the channel from verifier to prover (only its error rate matters here)
     * @param prover        who answers
     * @param knownFraction for {@link Prover#PARTIAL_KNOWLEDGE}, the fraction of bases the attacker knows
     */
    public record Config(int rounds, double threshold, OpticalChannel channel, Prover prover, double knownFraction) {
        public Config {
            if (rounds <= 0 || threshold < 0 || threshold > 0.5 || channel == null || prover == null
                    || knownFraction < 0 || knownFraction > 1) {
                throw new IllegalArgumentException("invalid authentication configuration");
            }
        }

        /**
         * @param p the prover
         * @return this setup with another prover
         */
        public Config with(Prover p) {
            return new Config(rounds, threshold, channel, p, knownFraction);
        }
    }

    /**
     * The outcome of many sessions.
     *
     * @param sessions            sessions run
     * @param accepted            sessions accepted
     * @param perRoundError       per-round error probability the prover suffers (theory)
     * @param analyticAcceptance  exact acceptance probability from the binomial distribution
     */
    public record Result(int sessions, int accepted, double perRoundError, double analyticAcceptance) {

        /** @return the measured acceptance rate */
        public double acceptanceRate() {
            return (double) accepted / sessions;
        }
    }

    private QuantumEntityAuthentication() {
    }

    /**
     * @param c one session's setup
     * @param rng the random source
     * @return whether the verifier accepts
     */
    public static boolean session(Config c, Random rng) {
        int errors = 0;
        int allowed = (int) Math.floor(c.threshold() * c.rounds());
        for (int i = 0; i < c.rounds(); i++) {
            boolean secretX = rng.nextBoolean();             // from the shared secret
            int bit = rng.nextInt(2);
            QState q = QState.bb84(bit, secretX);
            c.channel().applyNoise(q, 0);
            boolean proverX = switch (c.prover()) {
                case HONEST -> secretX;
                case IMPERSONATOR -> rng.nextBoolean();
                case PARTIAL_KNOWLEDGE -> rng.nextDouble() < c.knownFraction() ? secretX : rng.nextBoolean();
            };
            if (q.measureBB84(0, proverX, rng) != bit) {
                errors++;
                if (errors > allowed) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Runs many sessions.
     *
     * @param c        the setup
     * @param sessions how many
     * @param seed     random seed
     * @return the result
     */
    public static Result experiment(Config c, int sessions, long seed) {
        Random rng = new Random(seed);
        int accepted = 0;
        for (int s = 0; s < sessions; s++) {
            accepted += session(c, rng) ? 1 : 0;
        }
        double eps = perRoundError(c);
        return new Result(sessions, accepted, eps, acceptanceProbability(c.rounds(), eps, c.threshold()));
    }

    /**
     * @param c the setup
     * @return the probability that one round gives the wrong bit: a wrong basis gives a random bit, a right one
     * errs at the channel's error rate
     */
    public static double perRoundError(Config c) {
        double e = c.channel().errorRate();
        double wrongBasis = switch (c.prover()) {
            case HONEST -> 0;
            case IMPERSONATOR -> 0.5;
            case PARTIAL_KNOWLEDGE -> 0.5 * (1 - c.knownFraction());
        };
        return wrongBasis * 0.5 + (1 - wrongBasis) * e;
    }

    /**
     * @param n         rounds
     * @param eps       per-round error probability
     * @param threshold maximum accepted error fraction
     * @return P(Binomial(n, eps) ≤ ⌊threshold·n⌋)
     */
    public static double acceptanceProbability(int n, double eps, double threshold) {
        int k = (int) Math.floor(threshold * n);
        if (eps <= 0) {
            return 1;
        }
        if (eps >= 1) {
            return k >= n ? 1 : 0;
        }
        double total = 0;
        double logTerm = n * Math.log1p(-eps);                       // P(0)
        for (int i = 0; i <= k; i++) {
            total += Math.exp(logTerm);
            logTerm += Math.log(n - i) - Math.log(i + 1) + Math.log(eps) - Math.log1p(-eps);
        }
        return Math.min(1, total);
    }
}
