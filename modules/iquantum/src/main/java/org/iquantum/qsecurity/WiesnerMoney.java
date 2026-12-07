/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qsecurity;

import org.iquantum.qcomm.QState;

import java.util.Random;

/**
 * Wiesner's quantum money (1983), the first quantum security scheme: a bank note carries n qubits in secret random
 * BB84 states, and the bank, which remembers them, verifies a note by measuring each qubit in its basis. The
 * no-cloning theorem stops a counterfeiter from turning one note into two valid ones.
 * <p>
 * The emulation counterfeits with the measure-and-copy attack (two passing notes with probability (5/8)^n) and
 * reports the optimal-attack bound (3/4)^n (Molina, Vidick and Watrous, 2013).
 */
public final class WiesnerMoney {

    /**
     * The outcome of an experiment.
     *
     * @param trials              notes minted
     * @param genuineAccepted     genuine notes the bank accepted
     * @param counterfeitSuccesses times both counterfeit notes passed
     * @param analyticCounterfeit theoretical success of the measure-and-copy attack (with zero tolerance)
     * @param optimalBound        the optimal attack's success, (3/4)^n
     */
    public record Result(int trials, int genuineAccepted, int counterfeitSuccesses, double analyticCounterfeit,
                         double optimalBound) {

        /** @return the bank's acceptance rate of genuine notes */
        public double genuineAcceptance() {
            return (double) genuineAccepted / trials;
        }

        /** @return the measured counterfeiting success rate */
        public double counterfeitRate() {
            return (double) counterfeitSuccesses / trials;
        }
    }

    private WiesnerMoney() {
    }

    /**
     * @param qubits    qubits per note
     * @param noise     probability that storage flips a qubit (verification error of a genuine note)
     * @param tolerance number of wrong qubits the bank tolerates
     * @param trials    notes minted
     * @param seed      random seed
     * @return the result
     */
    public static Result run(int qubits, double noise, int tolerance, int trials, long seed) {
        if (qubits <= 0 || noise < 0 || noise > 0.5 || tolerance < 0 || trials <= 0) {
            throw new IllegalArgumentException("invalid quantum-money experiment");
        }
        Random rng = new Random(seed);
        int genuine = 0;
        int counterfeit = 0;
        for (int t = 0; t < trials; t++) {
            int[] bits = new int[qubits];
            boolean[] bases = new boolean[qubits];
            int genuineErrors = 0;
            int copyAErrors = 0;
            int copyBErrors = 0;
            for (int i = 0; i < qubits; i++) {
                bits[i] = rng.nextInt(2);
                bases[i] = rng.nextBoolean();
                QState note = QState.bb84(bits[i], bases[i]);
                if (noise > 0) {
                    note.depolarize(0, 1 - 2 * noise);
                }
                // the bank verifies a genuine note
                genuineErrors += note.copy().measureBB84(0, bases[i], rng) != bits[i] ? 1 : 0;
                // the counterfeiter measures the note in a guessed basis and prepares two copies of the outcome
                boolean guessX = rng.nextBoolean();
                int seen = note.measureBB84(0, guessX, rng);
                copyAErrors += QState.bb84(seen, guessX).measureBB84(0, bases[i], rng) != bits[i] ? 1 : 0;
                copyBErrors += QState.bb84(seen, guessX).measureBB84(0, bases[i], rng) != bits[i] ? 1 : 0;
            }
            genuine += genuineErrors <= tolerance ? 1 : 0;
            counterfeit += copyAErrors <= tolerance && copyBErrors <= tolerance ? 1 : 0;
        }
        return new Result(trials, genuine, counterfeit, Math.pow(5.0 / 8.0, qubits), Math.pow(0.75, qubits));
    }
}
