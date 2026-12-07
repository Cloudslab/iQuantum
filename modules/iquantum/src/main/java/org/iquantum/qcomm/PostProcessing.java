/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qcomm;

import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.Deque;
import java.util.Random;

/**
 * Classical post-processing of quantum key distribution: the Cascade error-correction protocol, key
 * verification and privacy amplification with Toeplitz hashing (a 2-universal hash family, so the leftover hash
 * lemma applies).
 */
public final class PostProcessing {

    private PostProcessing() {
    }

    /**
     * @param p a probability
     * @return the binary entropy h(p) in bits
     */
    public static double h(double p) {
        if (p <= 0 || p >= 1) {
            return 0;
        }
        return -p * Math.log(p) / Math.log(2) - (1 - p) * Math.log(1 - p) / Math.log(2);
    }

    /**
     * @param a one string
     * @param b another string
     * @param n their length
     * @return the number of positions where they differ
     */
    public static int mismatches(BitSet a, BitSet b, int n) {
        BitSet x = (BitSet) a.clone();
        x.xor(b);
        return x.get(0, n).cardinality();
    }

    /**
     * The outcome of error correction.
     *
     * @param corrected  Bob's corrected key
     * @param leakedBits parity bits disclosed on the public channel
     */
    public record Reconciliation(BitSet corrected, long leakedBits) {
    }

    /**
     * Cascade (Brassard and Salvail, 1993) with four passes: the key is cut into blocks whose parities Alice
     * discloses; a block with the wrong parity is bisected to find and flip an error, and every block of an
     * earlier pass that contains the flipped bit is checked again. Only Bob's copy changes. Every disclosed parity
     * is counted as leaked.
     *
     * @param alice Alice's key
     * @param bob   Bob's key
     * @param n     the key length
     * @param qber  the estimated error rate (sets the first block size, 0.73 / QBER)
     * @param rng   the random source of the shuffles (shared by both parties)
     * @return Bob's corrected key and the leakage
     */
    public static Reconciliation cascade(BitSet alice, BitSet bob, int n, double qber, Random rng) {
        BitSet b = (BitSet) bob.clone();
        if (n == 0) {
            return new Reconciliation(b, 0);
        }
        int passes = 4;
        int[][] perm = new int[passes][];
        int[][] pos = new int[passes][];
        int[] k = new int[passes];
        boolean[][] aliceParity = new boolean[passes][];
        long[] leak = {0};
        k[0] = Math.max(4, (int) Math.ceil(0.73 / Math.max(qber, 1e-4)));
        for (int p = 0; p < passes; p++) {
            if (p > 0) {
                k[p] = (int) Math.min(n, 2L * k[p - 1]);
            }
            k[p] = Math.min(k[p], n);
            perm[p] = new int[n];
            pos[p] = new int[n];
            for (int i = 0; i < n; i++) {
                perm[p][i] = i;
            }
            if (p > 0) {
                for (int i = n - 1; i > 0; i--) {
                    int j = rng.nextInt(i + 1);
                    int t = perm[p][i];
                    perm[p][i] = perm[p][j];
                    perm[p][j] = t;
                }
            }
            for (int i = 0; i < n; i++) {
                pos[p][perm[p][i]] = i;
            }
            int blocks = (n + k[p] - 1) / k[p];
            aliceParity[p] = new boolean[blocks];
            for (int blk = 0; blk < blocks; blk++) {
                aliceParity[p][blk] = parity(alice, perm[p], blk * k[p], Math.min(n, (blk + 1) * k[p]));
                leak[0]++;
            }
            for (int blk = 0; blk < blocks; blk++) {
                Deque<int[]> queue = new ArrayDeque<>();
                queue.add(new int[]{p, blk});
                while (!queue.isEmpty()) {
                    int[] item = queue.poll();
                    int q = item[0];
                    int bl = item[1];
                    int start = bl * k[q];
                    int end = Math.min(n, start + k[q]);
                    if (parity(b, perm[q], start, end) == aliceParity[q][bl]) {
                        continue;
                    }
                    while (end - start > 1) {               // bisection: one disclosed parity per step
                        int mid = (start + end) >>> 1;
                        leak[0]++;
                        if (parity(alice, perm[q], start, mid) != parity(b, perm[q], start, mid)) {
                            end = mid;
                        } else {
                            start = mid;
                        }
                    }
                    int flipped = perm[q][start];
                    b.flip(flipped);
                    for (int r = 0; r <= p; r++) {         // the cascade: recheck blocks holding that bit
                        if (r != q) {
                            queue.add(new int[]{r, pos[r][flipped] / k[r]});
                        }
                    }
                }
            }
        }
        return new Reconciliation(b, leak[0]);
    }

    private static boolean parity(BitSet bits, int[] perm, int from, int to) {
        boolean par = false;
        for (int i = from; i < to; i++) {
            if (bits.get(perm[i])) {
                par = !par;
            }
        }
        return par;
    }

    /**
     * Toeplitz hashing: multiplies the input by a random {@code outLen × n} Toeplitz matrix over GF(2).
     *
     * @param in     the input
     * @param n      the input length
     * @param outLen the output length
     * @param seed   the public seed defining the matrix
     * @return the hash
     */
    public static BitSet toeplitz(BitSet in, int n, int outLen, long seed) {
        if (outLen <= 0) {
            return new BitSet();
        }
        Random rng = new Random(seed);
        int len = n + outLen - 1;
        BitSet t = new BitSet(len);
        for (int i = 0; i < len; i++) {
            if (rng.nextBoolean()) {
                t.set(i);
            }
        }
        BitSet out = new BitSet(outLen);
        for (int j = in.nextSetBit(0); j >= 0 && j < n; j = in.nextSetBit(j + 1)) {
            out.xor(t.get(n - 1 - j, n - 1 - j + outLen));       // column j: T[i][j] = t[i - j + n - 1]
        }
        return out;
    }

    /**
     * @param in   the key
     * @param n    its length
     * @param seed public seed
     * @return a 64-bit universal-hash fingerprint, compared to verify that error correction succeeded
     */
    public static long fingerprint(BitSet in, int n, long seed) {
        long[] words = toeplitz(in, n, 64, seed).toLongArray();
        return words.length == 0 ? 0 : words[0];
    }
}
