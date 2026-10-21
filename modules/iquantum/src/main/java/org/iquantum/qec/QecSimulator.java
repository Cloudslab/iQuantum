/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qec;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.IntFunction;

/**
 * Monte-Carlo simulation of quantum error correction under independent (code-capacity) Pauli noise: sample an
 * error on every data qubit, measure the syndrome, decode, and check whether the residual flips the logical
 * qubit. Runs are reproducible for a given seed, and the same on any number of threads.
 */
public final class QecSimulator {

    /** Independent single-qubit Pauli noise on every data qubit. */
    public enum PauliChannel {
        /** X with probability p. */
        BIT_FLIP,
        /** Z with probability p. */
        PHASE_FLIP,
        /** X, Y or Z, each with probability p/3. */
        DEPOLARIZING
    }

    /**
     * The outcome of a Monte-Carlo run.
     *
     * @param code          the code name
     * @param distance      the code distance
     * @param channel       the noise channel
     * @param physicalError the physical error probability p
     * @param trials        the number of samples
     * @param failures      the number of logical failures
     * @param decoder       the decoder names
     */
    public record Result(String code, int distance, PauliChannel channel, double physicalError, long trials,
                         long failures, String decoder) {

        /** @return the estimated logical error rate */
        public double logicalErrorRate() {
            return trials == 0 ? 0.0 : (double) failures / trials;
        }

        /** @return the binomial standard error of the estimate */
        public double standardError() {
            double p = logicalErrorRate();
            return trials == 0 ? 0.0 : Math.sqrt(p * (1 - p) / trials);
        }

        /** @return the 95% Wilson score interval {low, high} */
        public double[] wilson95() {
            double z = 1.959963984540054;
            double n = trials;
            if (n == 0) {
                return new double[]{0, 1};
            }
            double p = logicalErrorRate();
            double centre = (p + z * z / (2 * n)) / (1 + z * z / n);
            double half = z * Math.sqrt(p * (1 - p) / n + z * z / (4 * n * n)) / (1 + z * z / n);
            return new double[]{Math.max(0, centre - half), Math.min(1, centre + half)};
        }

        /** @return whether encoding helped: the logical error rate is below the physical one */
        public boolean belowBreakEven() {
            return logicalErrorRate() < physicalError;
        }
    }

    /**
     * A threshold estimate from the crossing of two distances' logical-error curves.
     *
     * @param smallDistance the smaller distance
     * @param largeDistance the larger distance
     * @param threshold     the interpolated crossing, or {@code NaN} if the curves do not cross in the sweep
     * @param small         the results for the smaller distance
     * @param large         the results for the larger distance
     */
    public record Threshold(int smallDistance, int largeDistance, double threshold, List<Result> small,
                            List<Result> large) {
    }

    private QecSimulator() {
    }

    /**
     * Runs a Monte-Carlo experiment with the default decoders ({@link Decoder#forXErrors},
     * {@link Decoder#forZErrors}).
     *
     * @param code    the code
     * @param channel the noise channel
     * @param p       the physical error probability
     * @param trials  the number of samples
     * @param seed    the random seed
     * @return the result
     */
    public static Result run(CssCode code, PauliChannel channel, double p, long trials, long seed) {
        return run(code, channel, p, trials, seed, Decoder.forXErrors(code), Decoder.forZErrors(code));
    }

    /**
     * Runs a Monte-Carlo experiment with the given decoders.
     *
     * @param code     the code
     * @param channel  the noise channel
     * @param p        the physical error probability
     * @param trials   the number of samples
     * @param seed     the random seed
     * @param xDecoder decoder for X errors (reads the Z-type checks)
     * @param zDecoder decoder for Z errors (reads the X-type checks)
     * @return the result
     */
    public static Result run(CssCode code, PauliChannel channel, double p, long trials, long seed,
                             Decoder xDecoder, Decoder zDecoder) {
        return run(code, channel, p, trials, seed, xDecoder, zDecoder, 1);
    }

    /**
     * Runs a Monte-Carlo experiment with the given decoders on several threads. The trials are cut into fixed
     * chunks, each with its own random stream split from the seed in order, so the result is the same for any
     * number of threads. The decoders must be safe to call concurrently, as the toolkit's decoders are.
     *
     * @param code     the code
     * @param channel  the noise channel
     * @param p        the physical error probability
     * @param trials   the number of samples
     * @param seed     the random seed
     * @param xDecoder decoder for X errors (reads the Z-type checks)
     * @param zDecoder decoder for Z errors (reads the X-type checks)
     * @param threads  the number of threads (1 runs on the calling thread)
     * @return the result
     */
    public static Result run(CssCode code, PauliChannel channel, double p, long trials, long seed,
                             Decoder xDecoder, Decoder zDecoder, int threads) {
        if (p < 0 || p > 1) {
            throw new IllegalArgumentException("p must be in [0, 1]");
        }
        if (trials <= 0) {
            throw new IllegalArgumentException("trials must be positive");
        }
        if (threads < 1) {
            throw new IllegalArgumentException("threads must be at least 1");
        }
        Sampler sampler = new Sampler(code, channel, p, xDecoder, zDecoder);
        int chunks = (int) ((trials + CHUNK - 1) / CHUNK);
        SplittableRandom root = new SplittableRandom(seed);
        SplittableRandom[] streams = new SplittableRandom[chunks];
        for (int i = 0; i < chunks; i++) {
            streams[i] = root.split();
        }
        long failures;
        if (threads == 1 || chunks == 1) {
            failures = 0;
            for (int i = 0; i < chunks; i++) {
                failures += sampler.chunk(streams[i], chunkSize(trials, i));
            }
        } else {
            AtomicInteger next = new AtomicInteger();
            AtomicLong total = new AtomicLong();
            Thread[] workers = new Thread[Math.min(threads, chunks)];
            for (int w = 0; w < workers.length; w++) {
                workers[w] = new Thread(() -> {
                    for (int i = next.getAndIncrement(); i < chunks; i = next.getAndIncrement()) {
                        total.addAndGet(sampler.chunk(streams[i], chunkSize(trials, i)));
                    }
                }, "qec-sampler-" + w);
                workers[w].start();
            }
            for (Thread t : workers) {
                try {
                    t.join();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("interrupted while sampling", e);
                }
            }
            failures = total.get();
        }
        return new Result(code.name(), code.distance(), channel, p, trials, failures,
                xDecoder.name() + "/" + zDecoder.name());
    }

    private static final int CHUNK = 1 << 14;

    private static int chunkSize(long trials, int i) {
        return (int) Math.min(CHUNK, trials - (long) i * CHUNK);
    }

    /**
     * Decodes one sampled error.
     *
     * @param code     the code
     * @param x        the X part of the error
     * @param z        the Z part of the error
     * @param xDecoder decoder for X errors
     * @param zDecoder decoder for Z errors
     * @return whether the corrected state carries a logical error
     */
    public static boolean decodeFails(CssCode code, BitSet x, BitSet z, Decoder xDecoder, Decoder zDecoder) {
        BitSet rx = (BitSet) x.clone();
        if (!x.isEmpty()) {
            rx.xor(xDecoder.decode(code.syndromeOfX(x)));
        }
        BitSet rz = (BitSet) z.clone();
        if (!z.isEmpty()) {
            rz.xor(zDecoder.decode(code.syndromeOfZ(z)));
        }
        return code.isLogicalXFailure(rx) || code.isLogicalZFailure(rz);
    }

    /**
     * The sampling engine: errors are drawn by geometric skipping (one random number per error rather than per
     * qubit), and syndromes and logical parities are accumulated from per-qubit check lists, so the cost of a
     * trial grows with the error weight instead of the code size.
     */
    private static final class Sampler {
        private final int n;
        private final PauliChannel channel;
        private final double p;
        private final double logKeep;
        private final Decoder xDecoder;
        private final Decoder zDecoder;
        private final int zChecks;
        private final int xChecks;
        private final int[][] zChecksOf;
        private final int[][] xChecksOf;
        private final boolean[] lz;
        private final boolean[] lx;

        Sampler(CssCode code, PauliChannel channel, double p, Decoder xDecoder, Decoder zDecoder) {
            this.n = code.dataQubits();
            this.channel = channel;
            this.p = p;
            this.logKeep = Math.log1p(-p);
            this.xDecoder = xDecoder;
            this.zDecoder = zDecoder;
            this.zChecks = code.hz().size();
            this.xChecks = code.hx().size();
            this.zChecksOf = checksOf(code.hz(), n);
            this.xChecksOf = checksOf(code.hx(), n);
            this.lz = mask(code.lz(), n);
            this.lx = mask(code.lx(), n);
        }

        private static int[][] checksOf(List<BitSet> rows, int n) {
            int[][] out = new int[n][];
            for (int q = 0; q < n; q++) {
                int count = 0;
                for (BitSet r : rows) {
                    if (r.get(q)) {
                        count++;
                    }
                }
                out[q] = new int[count];
                int k = 0;
                for (int c = 0; c < rows.size(); c++) {
                    if (rows.get(c).get(q)) {
                        out[q][k++] = c;
                    }
                }
            }
            return out;
        }

        private static boolean[] mask(BitSet b, int n) {
            boolean[] m = new boolean[n];
            for (int q = b.nextSetBit(0); q >= 0 && q < n; q = b.nextSetBit(q + 1)) {
                m[q] = true;
            }
            return m;
        }

        /** @return the number of logical failures in {@code count} trials */
        long chunk(SplittableRandom rng, int count) {
            int[] xs = new int[n];
            int[] zs = new int[n];
            long failures = 0;
            for (int t = 0; t < count; t++) {
                int nx = 0;
                int nz = 0;
                for (int q = nextError(rng, -1); q < n; q = nextError(rng, q)) {
                    switch (channel) {
                        case BIT_FLIP -> xs[nx++] = q;
                        case PHASE_FLIP -> zs[nz++] = q;
                        case DEPOLARIZING -> {
                            int pauli = rng.nextInt(3);      // 0 = X, 1 = Y, 2 = Z
                            if (pauli != 2) {
                                xs[nx++] = q;
                            }
                            if (pauli != 0) {
                                zs[nz++] = q;
                            }
                        }
                    }
                }
                if (fails(xs, nx, zChecksOf, zChecks, xDecoder, lz) || fails(zs, nz, xChecksOf, xChecks, zDecoder, lx)) {
                    failures++;
                }
            }
            return failures;
        }

        /** @return the next qubit after {@code q} that carries an error, or a value of at least n */
        private int nextError(SplittableRandom rng, int q) {
            if (p <= 0) {
                return n;
            }
            if (p >= 1) {
                return q + 1;
            }
            double skip = Math.floor(Math.log(1.0 - rng.nextDouble()) / logKeep);
            return skip >= n ? n : q + 1 + (int) skip;
        }

        private static boolean fails(int[] errors, int count, int[][] checksOf, int checks, Decoder decoder,
                                     boolean[] logical) {
            if (count == 0) {
                return false;
            }
            BitSet syndrome = new BitSet(checks);
            boolean parity = false;
            for (int i = 0; i < count; i++) {
                int q = errors[i];
                for (int c : checksOf[q]) {
                    syndrome.flip(c);
                }
                parity ^= logical[q];
            }
            if (syndrome.isEmpty()) {
                return parity;                 // undetected: a failure exactly when the error is a logical operator
            }
            BitSet correction = decoder.decode(syndrome);
            BitSet residual = (BitSet) syndrome.clone();
            for (int q = correction.nextSetBit(0); q >= 0; q = correction.nextSetBit(q + 1)) {
                for (int c : checksOf[q]) {
                    residual.flip(c);
                }
                parity ^= logical[q];
            }
            return !residual.isEmpty() || parity;
        }
    }

    /**
     * Sweeps the physical error rate for two distances of a code family and estimates the threshold where
     * their logical-error curves cross (below it the larger distance is better).
     *
     * @param family  builds the code of a given distance
     * @param small   the smaller distance
     * @param large   the larger distance
     * @param channel the noise channel
     * @param ps      the physical error rates to sweep, increasing
     * @param trials  samples per point
     * @param seed    the random seed
     * @return the threshold estimate
     */
    public static Threshold threshold(IntFunction<CssCode> family, int small, int large, PauliChannel channel,
                                      double[] ps, long trials, long seed) {
        if (small >= large) {
            throw new IllegalArgumentException("small distance must be below large distance");
        }
        CssCode cs = family.apply(small);
        CssCode cl = family.apply(large);
        List<Result> rs = new ArrayList<>();
        List<Result> rl = new ArrayList<>();
        for (int i = 0; i < ps.length; i++) {
            rs.add(run(cs, channel, ps[i], trials, seed + 2L * i));
            rl.add(run(cl, channel, ps[i], trials, seed + 2L * i + 1));
        }
        double crossing = Double.NaN;
        for (int i = 0; i + 1 < ps.length; i++) {
            double d0 = rl.get(i).logicalErrorRate() - rs.get(i).logicalErrorRate();
            double d1 = rl.get(i + 1).logicalErrorRate() - rs.get(i + 1).logicalErrorRate();
            if (d0 < 0 && d1 >= 0) {
                crossing = ps[i] + (ps[i + 1] - ps[i]) * (-d0) / (d1 - d0);
                break;
            }
        }
        return new Threshold(small, large, crossing, rs, rl);
    }
}
