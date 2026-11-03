/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qcomm;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Pair-by-pair emulation of entanglement-based quantum key distribution with a Bell test (Ekert, PRL 67, 661,
 * 1991).
 * <p>
 * A source between Alice and Bob emits |Φ+⟩ pairs; each photon crosses its own lossy, noisy channel. Alice measures
 * along 0, π/2 or π/4 and Bob along π/4, −π/4 or 0 (angles in the X-Z plane). The settings {0, π/2} × {π/4, −π/4}
 * estimate the CHSH value S (2√2 for perfect pairs, at most 2 for any local-realistic or intercepted source);
 * matching settings give key bits. The key length uses the device-independent bound of Acín et al.
 * (PRL 98, 230501, 2007), {@code 1 − h((1 + √((S/2)² − 1))/2)} per bit, minus the error-correction leakage.
 */
public final class E91 {

    private static final double[] ALICE = {0, Math.PI / 2, Math.PI / 4};
    private static final double[] BOB = {Math.PI / 4, -Math.PI / 4, 0};

    /**
     * An experiment.
     *
     * @param pairs          pairs emitted
     * @param aliceChannel   the channel from the source to Alice
     * @param bobChannel     the channel from the source to Bob
     * @param eve            an intercept-resend eavesdropper on Bob's arm (or none)
     * @param sampleFraction fraction of key bits disclosed to estimate the QBER
     * @param securityBits   privacy-amplification security parameter
     * @param seed           random seed
     */
    public record Config(long pairs, OpticalChannel aliceChannel, OpticalChannel bobChannel, Eavesdropper eve,
                         double sampleFraction, int securityBits, long seed) {
        public Config {
            if (pairs <= 0 || aliceChannel == null || bobChannel == null || eve == null
                    || sampleFraction <= 0 || sampleFraction >= 1) {
                throw new IllegalArgumentException("invalid E91 configuration");
            }
        }

        /**
         * @param pairs   pairs emitted
         * @param totalKm Alice-Bob distance, with the source in the middle
         * @param seed    random seed
         * @return a symmetric fibre experiment without eavesdropper
         */
        public static Config symmetric(long pairs, double totalKm, long seed) {
            return new Config(pairs, OpticalChannel.fibre(totalKm / 2), OpticalChannel.fibre(totalKm / 2),
                    Eavesdropper.none(), 0.1, 40, seed);
        }

        /**
         * @param e the eavesdropper
         * @return this experiment with that eavesdropper
         */
        public Config withEve(Eavesdropper e) {
            return new Config(pairs, aliceChannel, bobChannel, e, sampleFraction, securityBits, seed);
        }
    }

    /**
     * The outcome of an experiment.
     *
     * @param pairs         pairs emitted
     * @param coincidences  pairs detected on both sides
     * @param chsh          the measured CHSH value S
     * @param chshError     its standard error
     * @param qber          error rate of the key bits (sample)
     * @param rawKeyBits    key bits kept after sampling
     * @param leakedBits    bits disclosed by error correction and verification
     * @param finalKeyBits  final secret key length (0 if aborted)
     * @param aborted       whether the run aborted
     * @param abortReason   why, or {@code ""}
     * @param keysMatch     whether the final keys are identical
     */
    public record Result(long pairs, long coincidences, double chsh, double chshError, double qber, int rawKeyBits,
                         long leakedBits, int finalKeyBits, boolean aborted, String abortReason, boolean keysMatch) {

        /** @return whether the Bell inequality is violated by more than three standard errors */
        public boolean bellViolation() {
            return chsh - 3 * chshError > 2;
        }
    }

    private E91() {
    }

    /**
     * @param s a CHSH value
     * @return the device-independent secret fraction before error correction, {@code 1 − h((1+√((S/2)²−1))/2)}
     */
    public static double deviceIndependentFraction(double s) {
        if (s <= 2) {
            return 0;
        }
        double x = Math.min(1, Math.sqrt((s / 2) * (s / 2) - 1));
        return 1 - PostProcessing.h((1 + x) / 2);
    }

    /**
     * Runs an experiment.
     *
     * @param c the experiment
     * @return the result
     */
    public static Result run(Config c) {
        Random rng = new Random(c.seed());
        double[][] sum = new double[2][2];
        long[][] count = new long[2][2];
        List<boolean[]> key = new ArrayList<>();
        long coincidences = 0;
        for (long i = 0; i < c.pairs(); i++) {
            if (!c.aliceChannel().detects(1, false, rng) || !c.bobChannel().detects(1, false, rng)) {
                continue;
            }
            coincidences++;
            QState pair = QState.bellPair();
            c.aliceChannel().applyNoise(pair, 0);
            c.bobChannel().applyNoise(pair, 1);
            if (c.eve().strategy() == Eavesdropper.Strategy.INTERCEPT_RESEND && rng.nextDouble() < c.eve().fraction()) {
                pair.measure(1, rng.nextBoolean() ? Math.PI / 2 : 0, rng);
            }
            int a = rng.nextInt(3);
            int b = rng.nextInt(3);
            int oa = pair.measure(0, ALICE[a], rng);
            int ob = pair.measure(1, BOB[b], rng);
            if (a < 2 && b < 2) {
                sum[a][b] += oa == ob ? 1 : -1;
                count[a][b]++;
            } else if ((a == 0 && b == 2) || (a == 2 && b == 0)) {
                key.add(new boolean[]{oa == 1, ob == 1});
            }
        }
        double s = 0;
        double variance = 0;
        int[][] sign = {{1, 1}, {1, -1}};
        for (int a = 0; a < 2; a++) {
            for (int b = 0; b < 2; b++) {
                double e = count[a][b] == 0 ? 0 : sum[a][b] / count[a][b];
                s += sign[a][b] * e;
                variance += count[a][b] == 0 ? 1 : (1 - e * e) / count[a][b];
            }
        }
        double sErr = Math.sqrt(variance);
        Collections.shuffle(key, rng);
        int sample = (int) Math.round(key.size() * c.sampleFraction());
        int errors = 0;
        for (int i = 0; i < sample; i++) {
            errors += key.get(i)[0] != key.get(i)[1] ? 1 : 0;
        }
        double qber = sample == 0 ? 0 : (double) errors / sample;
        int raw = key.size() - sample;
        if (raw < 64 || sample == 0) {
            return new Result(c.pairs(), coincidences, s, sErr, qber, Math.max(raw, 0), 0, 0, true,
                    "too few key bits", false);
        }
        if (s <= 2) {
            return new Result(c.pairs(), coincidences, s, sErr, qber, raw, 0, 0, true,
                    String.format("no Bell violation (S = %.3f)", s), false);
        }
        BitSet alice = new BitSet(raw);
        BitSet bob = new BitSet(raw);
        for (int i = 0; i < raw; i++) {
            alice.set(i, key.get(sample + i)[0]);
            bob.set(i, key.get(sample + i)[1]);
        }
        PostProcessing.Reconciliation rec = PostProcessing.cascade(alice, bob, raw, Math.max(qber, 0.005), rng);
        long leak = rec.leakedBits() + 64;
        long verifySeed = rng.nextLong();
        if (PostProcessing.fingerprint(alice, raw, verifySeed) != PostProcessing.fingerprint(rec.corrected(), raw, verifySeed)) {
            return new Result(c.pairs(), coincidences, s, sErr, qber, raw, leak, 0, true, "key verification failed",
                    false);
        }
        int length = (int) Math.floor(raw * deviceIndependentFraction(s - sErr) - leak - 2.0 * c.securityBits());
        if (length <= 0) {
            return new Result(c.pairs(), coincidences, s, sErr, qber, raw, leak, 0, true,
                    "no secret key left after leakage", false);
        }
        long seed = rng.nextLong();
        boolean match = PostProcessing.toeplitz(alice, raw, length, seed)
                .equals(PostProcessing.toeplitz(rec.corrected(), raw, length, seed));
        return new Result(c.pairs(), coincidences, s, sErr, qber, raw, leak, length, false, "", match);
    }
}
