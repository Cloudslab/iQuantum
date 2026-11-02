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
 * Pulse-by-pulse emulation of the BB84 quantum key distribution protocol (Bennett and Brassard, 1984), from
 * photons to a final secret key.
 * <p>
 * Alice sends single photons, or weak coherent pulses with optional decoy intensities, each encoding a random bit
 * in a random basis. Every photon that reaches Bob's detector is a real qubit: it goes through the channel's noise
 * and is measured by Bob in a random basis. An eavesdropper can intercept and resend photons or split multi-photon
 * pulses. Then come the classical steps: sifting, QBER estimation on a sample, decoy-state estimation of the
 * single-photon yield and error (Lo, Ma and Chen, PRL 94, 230504, 2005) with finite-size fluctuation bounds (Ma, Qi,
 * Zhao and Lo, PRA 72, 012326, 2005), Cascade error correction, verification by
 * universal hashing, and privacy amplification by Toeplitz hashing to the GLLP secret length.
 * <p>
 * Because the emulator knows exactly which raw-key bits Eve learned, every run is also audited against the ground
 * truth: {@link Result#secure()} tells whether the final key is shorter than what Eve leaves secret. A naive
 * analysis without decoy states passes the photon-number-splitting attack and produces an insecure key; the audit
 * shows it.
 */
public final class BB84 {

    /** The photon source. */
    public enum Source {
        /** An ideal single-photon source. */
        SINGLE_PHOTON,
        /** An attenuated laser: Poisson-distributed photon numbers. */
        WEAK_COHERENT
    }

    /**
     * An experiment.
     *
     * @param pulses           pulses Alice sends
     * @param source           the photon source
     * @param mu               mean photon number of signal pulses (weak coherent source)
     * @param decoyStates      whether Alice mixes in decoy and vacuum pulses and analyses them
     * @param decoyMu          mean photon number of decoy pulses
     * @param decoyProbability fraction of decoy pulses
     * @param vacuumProbability fraction of vacuum pulses
     * @param channel          the quantum channel and Bob's detector
     * @param eve              the eavesdropper
     * @param sampleFraction   fraction of the sifted signal bits disclosed to estimate the QBER
     * @param qberAbort        abort when the (single-photon) error rate exceeds this
     * @param securityBits     privacy-amplification security parameter, in bits
     * @param seed             random seed
     */
    public record Config(long pulses, Source source, double mu, boolean decoyStates, double decoyMu,
                         double decoyProbability, double vacuumProbability, OpticalChannel channel, Eavesdropper eve,
                         double sampleFraction, double qberAbort, int securityBits, long seed) {
        public Config {
            if (pulses <= 0 || mu <= 0 || sampleFraction <= 0 || sampleFraction >= 1 || qberAbort <= 0) {
                throw new IllegalArgumentException("pulses and mu must be positive, sample fraction in (0, 1)");
            }
            if (decoyStates && (decoyMu <= 0 || decoyMu >= mu || decoyProbability <= 0 || vacuumProbability <= 0
                    || decoyProbability + vacuumProbability >= 1)) {
                throw new IllegalArgumentException("decoy intensity must be in (0, mu) and probabilities positive");
            }
            if (channel == null || eve == null) {
                throw new IllegalArgumentException("channel and eavesdropper must be set");
            }
        }

        /**
         * @param pulses  pulses sent
         * @param channel the channel
         * @param seed    random seed
         * @return a single-photon BB84 experiment without eavesdropper
         */
        public static Config singlePhoton(long pulses, OpticalChannel channel, long seed) {
            return new Config(pulses, Source.SINGLE_PHOTON, 1, false, 0, 0, 0, channel, Eavesdropper.none(),
                    0.1, 0.11, 40, seed);
        }

        /**
         * @param pulses  pulses sent
         * @param mu      signal mean photon number
         * @param decoy   whether to use vacuum + weak decoy states (decoy intensity 0.1)
         * @param channel the channel
         * @param seed    random seed
         * @return a weak-coherent-pulse BB84 experiment without eavesdropper
         */
        public static Config weakCoherent(long pulses, double mu, boolean decoy, OpticalChannel channel, long seed) {
            return new Config(pulses, Source.WEAK_COHERENT, mu, decoy, decoy ? 0.1 : 0, decoy ? 0.15 : 0,
                    decoy ? 0.05 : 0, channel, Eavesdropper.none(), 0.1, 0.11, 40, seed);
        }

        /**
         * @param e the eavesdropper
         * @return this experiment with that eavesdropper
         */
        public Config withEve(Eavesdropper e) {
            return new Config(pulses, source, mu, decoyStates, decoyMu, decoyProbability, vacuumProbability, channel, e,
                    sampleFraction, qberAbort, securityBits, seed);
        }

        /**
         * @param s the seed
         * @return this experiment with another seed
         */
        public Config withSeed(long s) {
            return new Config(pulses, source, mu, decoyStates, decoyMu, decoyProbability, vacuumProbability, channel,
                    eve, sampleFraction, qberAbort, securityBits, s);
        }
    }

    /**
     * The outcome of an experiment.
     *
     * @param pulses               pulses sent
     * @param detections           pulses Bob detected
     * @param siftedSignal         signal detections with matching bases
     * @param qber                 error rate measured on the disclosed sample
     * @param singlePhotonFraction estimated fraction of signal detections that came from single photons
     * @param singlePhotonError    estimated error rate of single-photon detections
     * @param rawKeyBits           sifted signal bits kept for the key
     * @param leakedBits           bits disclosed by error correction and verification
     * @param finalKeyBits         length of the final secret key (0 if aborted)
     * @param aborted              whether Alice and Bob aborted
     * @param abortReason          why, or {@code ""}
     * @param keysMatch            whether Alice's and Bob's final keys are identical
     * @param eveKnownRawBits      raw-key bits Eve actually knows (ground truth)
     * @param secure               whether the final key is shorter than the bits Eve does not know (ground truth)
     * @param gains                detection probability per pulse class: {signal, decoy, vacuum}
     * @param finalKey             Alice's final key
     */
    public record Result(long pulses, long detections, int siftedSignal, double qber, double singlePhotonFraction,
                         double singlePhotonError, int rawKeyBits, long leakedBits, int finalKeyBits, boolean aborted,
                         String abortReason, boolean keysMatch, int eveKnownRawBits, boolean secure, double[] gains,
                         BitSet finalKey) {

        /** @return secret key bits per pulse sent */
        public double keyRatePerPulse() {
            return (double) finalKeyBits / pulses;
        }

        /** @return the fraction of the raw key Eve knows */
        public double eveRawKnowledge() {
            return rawKeyBits == 0 ? 0 : (double) eveKnownRawBits / rawKeyBits;
        }
    }

    private record Detection(int cls, boolean aliceX, boolean aliceBit, boolean bobX, boolean bobBit,
                             boolean eveKnows) {
    }

    private BB84() {
    }

    /**
     * Runs an experiment.
     *
     * @param c the experiment
     * @return the result
     */
    public static Result run(Config c) {
        Random rng = new Random(c.seed());
        OpticalChannel ch = c.channel();
        double darkCount = ch.detector().darkCount();
        double[] intensities = {c.mu(), c.decoyMu(), 0};
        double[] pnsForward = pnsStrategy(c);
        long[] sent = new long[3];
        long[] detected = new long[3];
        List<Detection> dets = new ArrayList<>();

        for (long pulse = 0; pulse < c.pulses(); pulse++) {
            int cls = 0;
            if (c.decoyStates()) {
                double r = rng.nextDouble();
                cls = r < c.vacuumProbability() ? 2 : r < c.vacuumProbability() + c.decoyProbability() ? 1 : 0;
            }
            sent[cls]++;
            int photons = c.source() == Source.SINGLE_PHOTON ? 1 : poisson(intensities[cls], rng);
            boolean aliceBit = rng.nextBoolean();
            boolean aliceX = rng.nextBoolean();
            boolean sendBit = aliceBit;
            boolean sendX = aliceX;
            boolean eveKnows = false;
            boolean lossless = false;

            switch (c.eve().strategy()) {
                case INTERCEPT_RESEND -> {
                    if (photons > 0 && rng.nextDouble() < c.eve().fraction()) {
                        boolean eveX = rng.nextBoolean();
                        int measured = QState.bb84(aliceBit ? 1 : 0, aliceX).measureBB84(0, eveX, rng);
                        sendBit = measured == 1;
                        sendX = eveX;
                        photons = 1;
                        eveKnows = eveX == aliceX;          // she learns the basis at sifting
                    }
                }
                case PHOTON_NUMBER_SPLITTING -> {
                    if (photons >= 2) {
                        if (rng.nextDouble() < pnsForward[1]) {
                            photons -= 1;                     // Eve keeps one photon
                            lossless = true;
                            eveKnows = true;
                        } else {
                            photons = 0;
                        }
                    } else if (photons == 1) {
                        if (rng.nextDouble() < pnsForward[0]) {
                            lossless = true;
                        } else {
                            photons = 0;
                        }
                    }
                }
                case NONE -> {
                }
            }

            boolean click = ch.detects(photons, lossless, rng);
            boolean dark = false;
            if (!click && darkCount > 0 && rng.nextDouble() < darkCount) {
                click = true;
                dark = true;
            }
            if (!click) {
                continue;
            }
            detected[cls]++;
            boolean bobX = rng.nextBoolean();
            boolean bobBit;
            if (dark) {
                bobBit = rng.nextBoolean();
                eveKnows = false;
            } else {
                QState photon = QState.bb84(sendBit ? 1 : 0, sendX);
                ch.applyNoise(photon, 0);
                bobBit = photon.measureBB84(0, bobX, rng) == 1;
            }
            dets.add(new Detection(cls, aliceX, aliceBit, bobX, bobBit, eveKnows));
        }

        // --- sifting
        List<Detection> signal = new ArrayList<>();
        long decoyMatched = 0;
        long decoyErrors = 0;
        for (Detection d : dets) {
            if (d.aliceX() != d.bobX()) {
                continue;
            }
            if (d.cls() == 0) {
                signal.add(d);
            } else if (d.cls() == 1) {
                decoyMatched++;
                decoyErrors += d.aliceBit() != d.bobBit() ? 1 : 0;
            }
        }
        double[] gains = new double[3];
        for (int k = 0; k < 3; k++) {
            gains[k] = sent[k] == 0 ? 0 : (double) detected[k] / sent[k];
        }
        long totalDetections = detected[0] + detected[1] + detected[2];
        Collections.shuffle(signal, rng);
        int sample = (int) Math.round(signal.size() * c.sampleFraction());
        int sampleErrors = 0;
        for (int i = 0; i < sample; i++) {
            sampleErrors += signal.get(i).aliceBit() != signal.get(i).bobBit() ? 1 : 0;
        }
        double qber = sample == 0 ? 0 : (double) sampleErrors / sample;
        int raw = signal.size() - sample;
        if (raw < 64 || sample == 0) {
            return aborted(c, totalDetections, signal.size(), qber, raw, gains, "too few sifted bits");
        }

        // --- parameter estimation
        double fraction = 1.0;
        double e1 = qber;
        if (c.source() == Source.WEAK_COHERENT && c.decoyStates()) {
            double mu = c.mu();
            double nu = c.decoyMu();
            double y0 = gains[2];
            double qMu = gains[0];
            double qNu = gains[1];
            double eNu = decoyMatched == 0 ? 0.5 : (double) decoyErrors / decoyMatched;
            // finite-size statistical fluctuations (Ma, Qi, Zhao, Lo, PRA 72, 012326, 2005): every measured gain
            // and error gain is replaced by its worst case u standard deviations away
            double u = FLUCTUATION_SIGMAS;
            double qNuLow = fluctuate(qNu, sent[1], -u);
            double qMuHigh = fluctuate(qMu, sent[0], u);
            double y0High = fluctuate(y0, sent[2], u);
            double y0Low = fluctuate(y0, sent[2], -u);
            double eqNuHigh = fluctuate(eNu * qNu, sent[1], u);
            double y1 = mu / (mu * nu - nu * nu) * (qNuLow * Math.exp(nu) - qMuHigh * Math.exp(mu) * nu * nu / (mu * mu)
                    - (mu * mu - nu * nu) / (mu * mu) * y0High);
            if (y1 <= 0) {
                return aborted(c, totalDetections, signal.size(), qber, raw, gains,
                        "decoy states show no single-photon contribution (photon-number splitting?)");
            }
            double q1 = y1 * mu * Math.exp(-mu);
            fraction = Math.min(1.0, q1 / qMu);
            e1 = Math.min(0.5, Math.max(0, (eqNuHigh * Math.exp(nu) - 0.5 * y0Low) / (y1 * nu)));
        }
        if (qber > c.qberAbort() || e1 > c.qberAbort()) {
            return aborted(c, totalDetections, signal.size(), qber, raw, gains,
                    String.format("error rate %.3f above the %.2f threshold", Math.max(qber, e1), c.qberAbort()));
        }

        // --- error correction and verification
        BitSet alice = new BitSet(raw);
        BitSet bob = new BitSet(raw);
        int eveKnown = 0;
        for (int i = 0; i < raw; i++) {
            Detection d = signal.get(sample + i);
            alice.set(i, d.aliceBit());
            bob.set(i, d.bobBit());
            eveKnown += d.eveKnows() ? 1 : 0;
        }
        PostProcessing.Reconciliation rec = PostProcessing.cascade(alice, bob, raw, Math.max(qber, 0.005), rng);
        long leak = rec.leakedBits() + 64;
        long verifySeed = rng.nextLong();
        if (PostProcessing.fingerprint(alice, raw, verifySeed) != PostProcessing.fingerprint(rec.corrected(), raw, verifySeed)) {
            return aborted(c, totalDetections, signal.size(), qber, raw, gains, "key verification failed");
        }

        // --- privacy amplification
        int length = (int) Math.floor(raw * fraction * (1 - PostProcessing.h(e1)) - leak - 2.0 * c.securityBits());
        if (length <= 0) {
            return aborted(c, totalDetections, signal.size(), qber, raw, gains, "no secret key left after leakage");
        }
        long paSeed = rng.nextLong();
        BitSet aliceKey = PostProcessing.toeplitz(alice, raw, length, paSeed);
        BitSet bobKey = PostProcessing.toeplitz(rec.corrected(), raw, length, paSeed);
        boolean secure = length <= raw - eveKnown - leak;
        return new Result(c.pulses(), totalDetections, signal.size(), qber, fraction, e1, raw, leak, length, false, "",
                aliceKey.equals(bobKey), eveKnown, secure, gains, aliceKey);
    }

    /**
     * Standard deviations by which the decoy-state analysis moves every measured gain against Alice and Bob
     * (finite-size fluctuations; 5 gives a failure probability of about 6e-7 per bound).
     */
    public static final double FLUCTUATION_SIGMAS = 5.0;

    /** @return {@code rate} moved by {@code sigmas} standard deviations of a binomial rate over {@code n} trials */
    static double fluctuate(double rate, long n, double sigmas) {
        if (n <= 0 || rate <= 0) {
            return sigmas > 0 && n > 0 ? sigmas * sigmas / n : 0.0;   // nothing seen: allow a few counts
        }
        return Math.max(0.0, rate * (1 + sigmas / Math.sqrt(n * rate)));
    }

    private static Result aborted(Config c, long detections, int sifted, double qber, int raw, double[] gains,
                                  String reason) {
        return new Result(c.pulses(), detections, sifted, qber, Double.NaN, Double.NaN, Math.max(raw, 0), 0, 0, true,
                reason, false, 0, true, gains, new BitSet());
    }

    /**
     * Eve's photon-number-splitting tuning against the signal intensity: {probability of forwarding a
     * single-photon pulse, probability of forwarding a multi-photon pulse} over her lossless line, so that Bob's
     * signal detection rate matches the honest channel's.
     */
    private static double[] pnsStrategy(Config c) {
        if (c.eve().strategy() != Eavesdropper.Strategy.PHOTON_NUMBER_SPLITTING || c.source() != Source.WEAK_COHERENT) {
            return new double[]{1, 1};
        }
        double mu = c.mu();
        double etaD = c.channel().detector().efficiency();
        double expected = 1 - Math.exp(-c.channel().photonDetectionProbability() * mu);
        double multi = 0;
        double pn = Math.exp(-mu);
        for (int n = 1; n < 40; n++) {
            pn *= mu / n;
            if (n >= 2) {
                multi += pn * (1 - Math.pow(1 - etaD, n - 1));
            }
        }
        double single = mu * Math.exp(-mu) * etaD;
        if (multi >= expected) {
            return new double[]{0, expected / multi};
        }
        return new double[]{Math.min(1, (expected - multi) / single), 1};
    }

    private static int poisson(double mean, Random rng) {
        if (mean <= 0) {
            return 0;
        }
        double limit = Math.exp(-mean);
        double p = rng.nextDouble();
        int k = 0;
        while (p > limit) {
            p *= rng.nextDouble();
            k++;
        }
        return k;
    }
}
