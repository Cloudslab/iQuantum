/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qec;

import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A minimum-weight lookup-table decoder: every error of weight up to {@code maxWeight} is enumerated once and
 * the lightest error for each syndrome is stored. Exact for small codes such as Steane and Shor; syndromes not
 * in the table get no correction.
 */
public final class LookupTableDecoder implements Decoder {

    private final Map<BitSet, BitSet> table = new HashMap<>();
    private final int maxWeight;

    /**
     * @param checks    the check rows
     * @param n         the number of qubits
     * @param maxWeight the largest error weight to tabulate
     */
    public LookupTableDecoder(List<BitSet> checks, int n, int maxWeight) {
        if (maxWeight < 0 || maxWeight > n) {
            throw new IllegalArgumentException("maxWeight must be in [0, n]");
        }
        this.maxWeight = maxWeight;
        table.put(new BitSet(), new BitSet());
        for (int w = 1; w <= maxWeight; w++) {
            enumerate(checks, n, w, 0, new BitSet());
        }
    }

    private void enumerate(List<BitSet> checks, int n, int remaining, int from, BitSet error) {
        if (remaining == 0) {
            table.putIfAbsent(GF2.multiply(checks, error), (BitSet) error.clone());
            return;
        }
        for (int q = from; q <= n - remaining; q++) {
            error.set(q);
            enumerate(checks, n, remaining - 1, q + 1, error);
            error.clear(q);
        }
    }

    @Override
    public BitSet decode(BitSet syndrome) {
        BitSet c = table.get(syndrome);
        return c == null ? new BitSet() : (BitSet) c.clone();
    }

    /** @return the number of distinct syndromes in the table */
    public int size() {
        return table.size();
    }

    @Override
    public String name() {
        return "lookup(w<=" + maxWeight + ")";
    }
}
