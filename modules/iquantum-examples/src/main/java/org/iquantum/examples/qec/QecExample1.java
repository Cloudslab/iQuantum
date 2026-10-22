/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.examples.qec;

import org.iquantum.qec.CodeLibrary;
import org.iquantum.qec.CssCode;
import org.iquantum.qec.Decoder;
import org.iquantum.qec.LogicalErrorModel;
import org.iquantum.qec.QecSimulator;

import java.util.List;

/**
 * Error correction example 1: how much do quantum error-correcting codes help?
 * <p>
 * Monte-Carlo logical error rates of the repetition, Steane, Shor and rotated surface codes under depolarizing
 * noise, decoded with minimum-weight lookup tables (small codes) and the union-find decoder (surface codes); then
 * the threshold of the surface code under bit-flip noise, from the crossing of the distance-3 and distance-7
 * curves.
 * <p>
 * Argument: Monte-Carlo samples per point (default 20000).
 */
public class QecExample1 {

    public static void main(String[] args) {
        long trials = args.length > 0 ? Long.parseLong(args[0]) : 20_000;
        double[] ps = {0.001, 0.005, 0.01, 0.03, 0.05};
        List<CssCode> codes = List.of(CodeLibrary.repetition(3), CodeLibrary.steane(), CodeLibrary.shor(),
                CodeLibrary.rotatedSurface(3), CodeLibrary.rotatedSurface(5), CodeLibrary.rotatedSurface(7));

        System.out.println("Error correction example 1: logical error rates under depolarizing noise");
        System.out.printf("%n%-14s %6s %8s %-12s", "code", "data", "physical", "decoder");
        for (double p : ps) {
            System.out.printf(" %10s", "p=" + p);
        }
        System.out.println();
        long seed = 1;
        for (CssCode code : codes) {
            Decoder dx = Decoder.forXErrors(code);
            System.out.printf("%-14s %6d %8d %-12s", code.name(), code.dataQubits(), code.physicalQubits(), dx.name());
            for (double p : ps) {
                QecSimulator.Result r = QecSimulator.run(code, QecSimulator.PauliChannel.DEPOLARIZING, p, trials,
                        seed++);
                System.out.printf(" %9.2e%s", r.logicalErrorRate(), r.belowBreakEven() ? "*" : " ");
            }
            System.out.println();
        }
        System.out.println("(* = below break-even: the logical qubit beats an unprotected one;"
                + " the repetition code has no phase protection)");

        System.out.println("\nRepetition code, bit-flip noise: Monte Carlo vs exact formula (p = 0.05)");
        for (int d : new int[]{3, 5, 7, 9}) {
            QecSimulator.Result r = QecSimulator.run(CodeLibrary.repetition(d), QecSimulator.PauliChannel.BIT_FLIP,
                    0.05, trials * 5, 100 + d);
            System.out.printf("  d=%d  simulated %.3e +- %.1e   exact %.3e%n", d, r.logicalErrorRate(),
                    r.standardError(), LogicalErrorModel.repetition(0.05, d));
        }

        double[] sweep = {0.05, 0.07, 0.08, 0.09, 0.10, 0.11, 0.12, 0.14};
        QecSimulator.Threshold th = QecSimulator.threshold(CodeLibrary::rotatedSurface, 3, 7,
                QecSimulator.PauliChannel.BIT_FLIP, sweep, trials / 2, 7);
        System.out.println("\nSurface code under bit-flip noise (union-find decoder)");
        System.out.printf("  %-8s %12s %12s%n", "p", "d=3", "d=7");
        for (int i = 0; i < sweep.length; i++) {
            System.out.printf("  %-8.3f %12.4f %12.4f%n", sweep[i], th.small().get(i).logicalErrorRate(),
                    th.large().get(i).logicalErrorRate());
        }
        System.out.printf("  estimated threshold: %.3f (union-find on this model: about 0.099)%n", th.threshold());
    }
}
