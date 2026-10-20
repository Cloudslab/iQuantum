/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qec;

import java.util.BitSet;
import java.util.List;

/**
 * Decodes one error type of a CSS code: given the syndrome of the checks that detect it, returns the
 * qubits to flip.
 */
public interface Decoder {

    /**
     * @param syndrome one bit per check, set where the check fired
     * @return the support of the correction
     */
    BitSet decode(BitSet syndrome);

    /** @return a short name, for reports */
    String name();

    /**
     * Picks a decoder for a check matrix: union-find when every qubit touches at most two checks (a matching
     * graph, as in repetition and surface codes), and a minimum-weight lookup table otherwise.
     *
     * @param checks   the check rows
     * @param n        the number of qubits
     * @param distance the code distance
     * @return the decoder
     */
    static Decoder forChecks(List<BitSet> checks, int n, int distance) {
        if (UnionFindDecoder.isMatchingGraph(checks, n)) {
            return new UnionFindDecoder(checks, n);
        }
        return new LookupTableDecoder(checks, n, Math.max(1, (distance - 1) / 2));
    }

    /**
     * @param code the code
     * @return a decoder for X errors (it reads the Z-type checks)
     */
    static Decoder forXErrors(CssCode code) {
        return forChecks(code.hz(), code.dataQubits(), code.distance());
    }

    /**
     * @param code the code
     * @return a decoder for Z errors (it reads the X-type checks)
     */
    static Decoder forZErrors(CssCode code) {
        return forChecks(code.hx(), code.dataQubits(), code.distance());
    }
}
