/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qcomm;

/**
 * Information-theoretically secure message authentication (Wegman and Carter, 1981): a polynomial universal hash
 * over GF(2^61 − 1) keyed with a secret, encrypted with a fresh one-time pad per tag. QKD needs it to authenticate
 * its public discussion; the pads are paid for with key bits, which is why authenticated QKD only "grows" a key.
 */
public final class WegmanCarterMac {

    /** The Mersenne prime 2^61 − 1. */
    public static final long PRIME = (1L << 61) - 1;

    /** Key bits consumed by one tag's one-time pad. */
    public static final int PAD_BITS = 61;

    private final long hashKey;

    /**
     * @param hashKey the secret hash key (reduced modulo the prime; reused across messages)
     */
    public WegmanCarterMac(long hashKey) {
        this.hashKey = Math.floorMod(hashKey, PRIME);
    }

    /**
     * @param message the message
     * @param pad     a fresh secret one-time pad
     * @return the tag
     */
    public long tag(byte[] message, long pad) {
        return addMod(hash(hashKey, message), Math.floorMod(pad, PRIME));
    }

    /**
     * @param message the received message
     * @param tag     the received tag
     * @param pad     the one-time pad shared for this tag
     * @return whether the tag is valid
     */
    public boolean verify(byte[] message, long tag, long pad) {
        return tag(message, pad) == tag;
    }

    /**
     * Evaluates the message, cut into 7-byte coefficients, as a polynomial at the key, so two different messages
     * collide with probability at most (number of coefficients + 1)/p.
     *
     * @param key     the hash key
     * @param message the message
     * @return the hash, below 2^61 − 1
     */
    public static long hash(long key, byte[] message) {
        long k = Math.floorMod(key, PRIME);
        long h = 0;
        for (int i = 0; i < message.length; i += 7) {
            long coefficient = 0;
            for (int j = i; j < Math.min(message.length, i + 7); j++) {
                coefficient = (coefficient << 8) | (message[j] & 0xFF);
            }
            h = addMod(mulMod(h, k), coefficient + 1);
        }
        return addMod(mulMod(h, k), message.length);
    }

    /**
     * @param messageBytes the message length
     * @return the probability that an adversary who does not know the key forges a valid tag
     */
    public static double forgeryProbability(int messageBytes) {
        return ((messageBytes + 6) / 7 + 1) / (double) PRIME;
    }

    static long mulMod(long a, long b) {
        long hi = Math.multiplyHigh(a, b);
        long lo = a * b;
        long x = (hi << 3) + (lo >>> 61) + (lo & PRIME);       // 2^64 ≡ 8 (mod 2^61 − 1)
        x = (x & PRIME) + (x >>> 61);
        return x >= PRIME ? x - PRIME : x;
    }

    private static long addMod(long a, long b) {
        long s = a + b;
        s = (s & PRIME) + (s >>> 61);
        return s >= PRIME ? s - PRIME : s;
    }
}
