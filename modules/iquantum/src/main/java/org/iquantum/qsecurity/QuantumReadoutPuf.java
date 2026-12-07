/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qsecurity;

import org.iquantum.qcomm.QState;

import java.util.Random;

/**
 * Authentication of a physical object with a quantum-readout PUF (Škorić, IJQI 10, 1250001, 2012): the object
 * transforms an incoming quantum state by a unitary that depends on the challenge and on its unclonable physical
 * structure. During enrollment the verifier characterizes these unitaries. To authenticate, the verifier sends a
 * random BB84 state with a random challenge and checks that the response is that unitary applied to the state.
 * <p>
 * An attacker who knows every unitary (the PUF's full classical description) but lacks the object still has to
 * learn the unknown input state. Measuring and re-preparing succeeds with probability 3/4 per round; an optimal
 * universal cloner reaches 5/6. Both fall exponentially with the number of rounds, unlike classical challenge
 * response, where a known table can be replayed.
 */
public final class QuantumReadoutPuf {

    /** How the response is produced. */
    public enum Responder {
        /** The genuine object. */
        GENUINE,
        /** An attacker who measures the challenge state in a random BB84 basis and re-prepares it. */
        MEASURE_RESEND,
        /** An attacker who feeds the challenge into an optimal universal quantum cloner (fidelity 5/6). */
        OPTIMAL_CLONING
    }

    /**
     * The outcome of many authentication sessions.
     *
     * @param sessions          sessions run
     * @param accepted          sessions accepted
     * @param perRoundSuccess   measured fraction of correct rounds
     * @param analyticPerRound  theoretical per-round success
     */
    public record Result(int sessions, int accepted, double perRoundSuccess, double analyticPerRound) {

        /** @return the measured acceptance rate */
        public double acceptanceRate() {
            return (double) accepted / sessions;
        }
    }

    private final QState.Gate[] responses;
    private final double deviceNoise;

    /**
     * Manufactures and enrolls a PUF.
     *
     * @param challenges  the number of challenges (one random unitary each)
     * @param deviceNoise probability that the genuine object's response is flipped (imperfect readout)
     * @param seed        the seed of the physical randomness
     */
    public QuantumReadoutPuf(int challenges, double deviceNoise, long seed) {
        if (challenges <= 0 || deviceNoise < 0 || deviceNoise > 0.5) {
            throw new IllegalArgumentException("challenges must be positive and noise in [0, 0.5]");
        }
        Random rng = new Random(seed);
        responses = new QState.Gate[challenges];
        for (int c = 0; c < challenges; c++) {
            responses[c] = QState.Gate.random(rng);
        }
        this.deviceNoise = deviceNoise;
    }

    /**
     * @param responder who answers
     * @return the theoretical probability that one round passes
     */
    public double analyticPerRound(Responder responder) {
        return switch (responder) {
            case GENUINE -> 1 - deviceNoise;
            case MEASURE_RESEND -> 0.75;
            case OPTIMAL_CLONING -> 5.0 / 6.0;
        };
    }

    /**
     * Runs authentication sessions.
     *
     * @param rounds    rounds per session
     * @param threshold maximum accepted fraction of failed rounds
     * @param responder who answers
     * @param sessions  how many sessions
     * @param seed      random seed
     * @return the result
     */
    public Result authenticate(int rounds, double threshold, Responder responder, int sessions, long seed) {
        Random rng = new Random(seed);
        int allowed = (int) Math.floor(threshold * rounds);
        int accepted = 0;
        long good = 0;
        for (int s = 0; s < sessions; s++) {
            int failures = 0;
            for (int r = 0; r < rounds; r++) {
                int challenge = rng.nextInt(responses.length);
                QState.Gate u = responses[challenge];
                int bit = rng.nextInt(2);
                boolean xBasis = rng.nextBoolean();
                QState q = QState.bb84(bit, xBasis);
                switch (responder) {
                    case GENUINE -> {
                        q.apply(u, 0);
                        if (deviceNoise > 0) {
                            q.depolarize(0, 1 - 2 * deviceNoise);
                        }
                    }
                    case MEASURE_RESEND -> {
                        boolean guessX = rng.nextBoolean();
                        int guess = q.measureBB84(0, guessX, rng);
                        q = QState.bb84(guess, guessX).apply(u, 0);
                    }
                    case OPTIMAL_CLONING -> q.depolarize(0, 2.0 / 3.0).apply(u, 0);   // cloner output, shrink 2/3
                }
                q.apply(u.dagger(), 0);                     // verifier undoes the expected response
                boolean ok = q.measureBB84(0, xBasis, rng) == bit;
                good += ok ? 1 : 0;
                failures += ok ? 0 : 1;
            }
            accepted += failures <= allowed ? 1 : 0;
        }
        return new Result(sessions, accepted, (double) good / ((long) sessions * rounds), analyticPerRound(responder));
    }
}
