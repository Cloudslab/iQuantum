/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qec;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;

/**
 * A Calderbank-Shor-Steane (CSS) stabilizer code encoding one logical qubit into {@code n} data qubits.
 * <p>
 * X-type checks ({@code hx}) detect Z errors and Z-type checks ({@code hz}) detect X errors, so the two error
 * types are decoded independently. {@code lx} and {@code lz} are representatives of the logical X and Z
 * operators. A residual X error (error plus correction) with a trivial syndrome is a logical error exactly
 * when it anticommutes with {@code lz}, and likewise for Z errors and {@code lx}.
 */
public final class CssCode {

    private final String name;
    private final int n;
    private final int distance;
    private final List<BitSet> hx;
    private final List<BitSet> hz;
    private final BitSet lx;
    private final BitSet lz;

    /**
     * @param name     a short name, for example {@code "surface-d5"}
     * @param n        the number of data qubits
     * @param distance the code distance
     * @param hx       X-type stabilizer generators (each a row of length {@code n})
     * @param hz       Z-type stabilizer generators
     * @param lx       a logical X operator (support of its X part)
     * @param lz       a logical Z operator (support of its Z part)
     * @throws IllegalArgumentException if the operators do not form a valid [[n,1,d]] CSS code
     */
    public CssCode(String name, int n, int distance, List<BitSet> hx, List<BitSet> hz, BitSet lx, BitSet lz) {
        if (n <= 0 || distance <= 0) {
            throw new IllegalArgumentException("n and distance must be positive");
        }
        this.name = name;
        this.n = n;
        this.distance = distance;
        this.hx = Collections.unmodifiableList(copy(hx));
        this.hz = Collections.unmodifiableList(copy(hz));
        this.lx = (BitSet) lx.clone();
        this.lz = (BitSet) lz.clone();
        validate();
    }

    private static List<BitSet> copy(List<BitSet> rows) {
        List<BitSet> out = new ArrayList<>();
        for (BitSet r : rows) {
            out.add((BitSet) r.clone());
        }
        return out;
    }

    private void validate() {
        for (BitSet x : hx) {
            for (BitSet z : hz) {
                if (GF2.dot(x, z)) {
                    throw new IllegalArgumentException(name + ": X and Z stabilizers do not commute");
                }
            }
            if (GF2.dot(x, lz)) {
                throw new IllegalArgumentException(name + ": logical Z does not commute with an X stabilizer");
            }
        }
        for (BitSet z : hz) {
            if (GF2.dot(z, lx)) {
                throw new IllegalArgumentException(name + ": logical X does not commute with a Z stabilizer");
            }
        }
        if (!GF2.dot(lx, lz)) {
            throw new IllegalArgumentException(name + ": logical X and Z must anticommute");
        }
        int k = n - GF2.rank(hx, n) - GF2.rank(hz, n);
        if (k != 1) {
            throw new IllegalArgumentException(name + ": encodes " + k + " logical qubits, expected 1");
        }
    }

    /** @return the code name */
    public String name() {
        return name;
    }

    /** @return the number of data qubits */
    public int dataQubits() {
        return n;
    }

    /** @return the number of stabilizer measurements per round (one ancilla each) */
    public int ancillaQubits() {
        return hx.size() + hz.size();
    }

    /** @return data plus ancilla qubits: the physical footprint of one logical qubit */
    public int physicalQubits() {
        return dataQubits() + ancillaQubits();
    }

    /** @return the code distance */
    public int distance() {
        return distance;
    }

    /** @return the X-type stabilizer generators */
    public List<BitSet> hx() {
        return hx;
    }

    /** @return the Z-type stabilizer generators */
    public List<BitSet> hz() {
        return hz;
    }

    /** @return the logical X operator */
    public BitSet lx() {
        return (BitSet) lx.clone();
    }

    /** @return the logical Z operator */
    public BitSet lz() {
        return (BitSet) lz.clone();
    }

    /**
     * @param xError the support of an X error
     * @return its syndrome (one bit per Z-type check)
     */
    public BitSet syndromeOfX(BitSet xError) {
        return GF2.multiply(hz, xError);
    }

    /**
     * @param zError the support of a Z error
     * @return its syndrome (one bit per X-type check)
     */
    public BitSet syndromeOfZ(BitSet zError) {
        return GF2.multiply(hx, zError);
    }

    /**
     * @param residualX error plus correction (X part)
     * @return whether it flips the logical state: a nonzero syndrome or an anticommutation with logical Z
     */
    public boolean isLogicalXFailure(BitSet residualX) {
        return !syndromeOfX(residualX).isEmpty() || GF2.dot(residualX, lz);
    }

    /**
     * @param residualZ error plus correction (Z part)
     * @return whether it flips the logical phase
     */
    public boolean isLogicalZFailure(BitSet residualZ) {
        return !syndromeOfZ(residualZ).isEmpty() || GF2.dot(residualZ, lx);
    }

    @Override
    public String toString() {
        return name + " [[" + n + ",1," + distance + "]]";
    }
}
