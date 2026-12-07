/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.benchmarks;

import org.iquantum.qec.CodeLibrary;
import org.iquantum.qec.CssCode;
import org.iquantum.qec.Decoder;
import org.iquantum.qec.QecSimulator;
import org.iquantum.qec.UnionFindDecoder;

import java.util.BitSet;
import java.util.Locale;

/**
 * Benchmark harness for the error-correction comparison (iQuantum2 union-find against Stim and PyMatching).
 *
 * <pre>
 *   export &lt;d&gt;                                  Z-type check matrix of the distance-d rotated surface code
 *   rates &lt;d,..&gt; &lt;p,..&gt; &lt;trials&gt; &lt;seed&gt; [plain] [threads=N]  CSV d,p,trials,failures,seconds (code capacity, bit flips);
 *                                               plain = union-find without weighted growth
 * </pre>
 */
public final class QecBench {

    private QecBench() {
    }

    public static void main(String[] args) {
        if (args.length >= 2 && args[0].equals("export")) {
            CssCode code = CodeLibrary.rotatedSurface(Integer.parseInt(args[1]));
            System.out.println("n=" + code.dataQubits());
            for (BitSet row : code.hz()) {
                System.out.println(row.toString().replaceAll("[{} ]", ""));
            }
            System.out.println("lz=" + code.lz().toString().replaceAll("[{} ]", ""));
            return;
        }
        if (args.length >= 5 && args[0].equals("rates")) {
            long trials = Long.parseLong(args[3]);
            long seed = Long.parseLong(args[4]);
            System.out.println("d,p,trials,failures,seconds");
            for (String ds : args[1].split(",")) {
                CssCode code = CodeLibrary.rotatedSurface(Integer.parseInt(ds));
                boolean weighted = true;
                int threads = 1;
                for (int i = 5; i < args.length; i++) {
                    if (args[i].equals("plain")) {
                        weighted = false;
                    } else if (args[i].startsWith("threads=")) {
                        threads = Integer.parseInt(args[i].substring(8));
                    }
                }
                Decoder dx = new UnionFindDecoder(code.hz(), code.dataQubits(), weighted);
                Decoder dz = new UnionFindDecoder(code.hx(), code.dataQubits(), weighted);
                QecSimulator.run(code, QecSimulator.PauliChannel.BIT_FLIP, 0.05, 50_000, seed, dx, dz, threads);  // warm-up
                for (String ps : args[2].split(",")) {
                    double p = Double.parseDouble(ps);
                    long t0 = System.nanoTime();
                    QecSimulator.Result r = QecSimulator.run(code, QecSimulator.PauliChannel.BIT_FLIP, p, trials,
                            seed, dx, dz, threads);
                    double sec = (System.nanoTime() - t0) / 1e9;
                    System.out.printf(Locale.ROOT, "%s,%s,%d,%d,%.6f%n", ds, ps, trials, r.failures(), sec);
                }
            }
            return;
        }
        System.err.println("usage: export <d> | rates <d,..> <p,..> <trials> <seed> [plain] [threads=N]");
        System.exit(2);
    }
}
