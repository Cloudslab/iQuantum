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
 * Ready-made quantum error-correcting codes.
 */
public final class CodeLibrary {

    private CodeLibrary() {
    }

    /**
     * The distance-{@code d} bit-flip repetition code: {@code d} data qubits and {@code d - 1} Z-parity checks.
     * It corrects up to {@code (d - 1) / 2} bit flips and offers no protection against phase flips.
     *
     * @param d the distance (at least 2)
     * @return the code
     */
    public static CssCode repetition(int d) {
        if (d < 2) {
            throw new IllegalArgumentException("repetition code distance must be at least 2");
        }
        List<BitSet> hz = new ArrayList<>();
        for (int i = 0; i + 1 < d; i++) {
            hz.add(GF2.row(d, i, i + 1));
        }
        return new CssCode("repetition-d" + d, d, d, List.of(), hz, GF2.ones(d), GF2.row(d, 0));
    }

    /**
     * The [[7,1,3]] Steane code, built from the [7,4] Hamming code.
     *
     * @return the code
     */
    public static CssCode steane() {
        List<BitSet> h = List.of(
                GF2.row(7, 3, 4, 5, 6),
                GF2.row(7, 1, 2, 5, 6),
                GF2.row(7, 0, 2, 4, 6));
        return new CssCode("steane", 7, 3, h, h, GF2.ones(7), GF2.ones(7));
    }

    /**
     * Shor's [[9,1,3]] code: three bit-flip repetition blocks inside a phase-flip repetition code.
     *
     * @return the code
     */
    public static CssCode shor() {
        List<BitSet> hz = List.of(
                GF2.row(9, 0, 1), GF2.row(9, 1, 2),
                GF2.row(9, 3, 4), GF2.row(9, 4, 5),
                GF2.row(9, 6, 7), GF2.row(9, 7, 8));
        List<BitSet> hx = List.of(
                GF2.row(9, 0, 1, 2, 3, 4, 5),
                GF2.row(9, 3, 4, 5, 6, 7, 8));
        return new CssCode("shor", 9, 3, hx, hz, GF2.ones(9), GF2.ones(9));
    }

    /**
     * The rotated surface code of odd distance {@code d}: {@code d²} data qubits on a square grid,
     * {@code d² - 1} weight-4 and weight-2 checks, {@code 2d² - 1} physical qubits in total.
     * <p>
     * Data qubit {@code (row, col)} has index {@code row·d + col}. Checks sit on the corners of the grid
     * cells; X-type weight-2 checks lie on the top and bottom edges and Z-type ones on the left and right
     * edges. Logical Z runs along the top row and logical X down the left column.
     *
     * @param d the distance (odd, at least 3)
     * @return the code
     */
    public static CssCode rotatedSurface(int d) {
        if (d < 3 || d % 2 == 0) {
            throw new IllegalArgumentException("rotated surface code distance must be odd and at least 3");
        }
        int n = d * d;
        List<BitSet> hx = new ArrayList<>();
        List<BitSet> hz = new ArrayList<>();
        for (int i = 0; i <= d; i++) {
            for (int j = 0; j <= d; j++) {
                boolean xType = (i + j) % 2 == 0;
                boolean bulk = i >= 1 && i <= d - 1 && j >= 1 && j <= d - 1;
                boolean topBottom = (i == 0 || i == d) && j >= 1 && j <= d - 1;
                boolean leftRight = (j == 0 || j == d) && i >= 1 && i <= d - 1;
                if (!(bulk || (topBottom && xType) || (leftRight && !xType))) {
                    continue;
                }
                BitSet check = new BitSet(n);
                for (int[] q : new int[][]{{i - 1, j - 1}, {i - 1, j}, {i, j - 1}, {i, j}}) {
                    if (q[0] >= 0 && q[0] < d && q[1] >= 0 && q[1] < d) {
                        check.set(q[0] * d + q[1]);
                    }
                }
                (xType ? hx : hz).add(check);
            }
        }
        BitSet lz = new BitSet(n);
        BitSet lx = new BitSet(n);
        for (int k = 0; k < d; k++) {
            lz.set(k);          // top row
            lx.set(k * d);      // left column
        }
        return new CssCode("surface-d" + d, n, d, hx, hz, lx, lz);
    }

    /**
     * @param name {@code repetition-d<k>}, {@code surface-d<k>}, {@code steane} or {@code shor}
     * @return the code with that name
     */
    public static CssCode byName(String name) {
        String s = name.trim().toLowerCase();
        if (s.equals("steane")) {
            return steane();
        }
        if (s.equals("shor")) {
            return shor();
        }
        if (s.startsWith("repetition-d")) {
            return repetition(Integer.parseInt(s.substring("repetition-d".length())));
        }
        if (s.startsWith("surface-d")) {
            return rotatedSurface(Integer.parseInt(s.substring("surface-d".length())));
        }
        throw new IllegalArgumentException("unknown code: " + name);
    }
}
