/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qec;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/**
 * Linear algebra over GF(2) on {@link BitSet} rows: what stabilizer-code checks, syndromes and logical
 * operators need.
 */
public final class GF2 {

    private GF2() {
    }

    /**
     * @param a a row
     * @param b a row
     * @return the parity of the overlap of {@code a} and {@code b} (their GF(2) inner product)
     */
    public static boolean dot(BitSet a, BitSet b) {
        BitSet t = (BitSet) a.clone();
        t.and(b);
        return (t.cardinality() & 1) == 1;
    }

    /**
     * @param rows   the rows of a matrix
     * @param vector a vector
     * @return the vector {@code rows · vector} (bit {@code i} is the parity of row {@code i} with the vector)
     */
    public static BitSet multiply(List<BitSet> rows, BitSet vector) {
        BitSet out = new BitSet(rows.size());
        for (int i = 0; i < rows.size(); i++) {
            if (dot(rows.get(i), vector)) {
                out.set(i);
            }
        }
        return out;
    }

    /**
     * @param rows    the rows of a matrix with {@code columns} columns
     * @param columns the number of columns
     * @return the rank of the matrix over GF(2)
     */
    public static int rank(List<BitSet> rows, int columns) {
        List<BitSet> m = new ArrayList<>();
        for (BitSet r : rows) {
            m.add((BitSet) r.clone());
        }
        int rank = 0;
        for (int col = 0; col < columns && rank < m.size(); col++) {
            int pivot = -1;
            for (int r = rank; r < m.size(); r++) {
                if (m.get(r).get(col)) {
                    pivot = r;
                    break;
                }
            }
            if (pivot < 0) {
                continue;
            }
            BitSet p = m.get(pivot);
            m.set(pivot, m.get(rank));
            m.set(rank, p);
            for (int r = 0; r < m.size(); r++) {
                if (r != rank && m.get(r).get(col)) {
                    m.get(r).xor(p);
                }
            }
            rank++;
        }
        return rank;
    }

    /**
     * @param n    the length
     * @param ones the positions set to one
     * @return a row with ones at the given positions
     */
    public static BitSet row(int n, int... ones) {
        BitSet b = new BitSet(n);
        for (int i : ones) {
            if (i < 0 || i >= n) {
                throw new IllegalArgumentException("position " + i + " outside [0, " + n + ")");
            }
            b.set(i);
        }
        return b;
    }

    /**
     * @param n the length
     * @return the all-ones row of length {@code n}
     */
    public static BitSet ones(int n) {
        BitSet b = new BitSet(n);
        b.set(0, n);
        return b;
    }
}
