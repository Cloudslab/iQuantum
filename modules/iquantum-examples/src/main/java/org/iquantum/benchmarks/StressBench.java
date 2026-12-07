/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.benchmarks;

import org.iquantum.examples.IQuantumLauncher;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * Soak test: runs every example (except those that need QPUTwin or wait for input) again and again inside one
 * JVM. Each run prints {@code pass,example,status,wall_s,bytes,sha256}; after every pass a full GC is requested
 * and {@code pass,#heap,used_mb,...} is printed. Leaks show up as a growing heap, state carried from one
 * simulation to the next as changing output of deterministic examples, and engine faults as failed runs.
 *
 * <pre>
 *   soak &lt;passes&gt; [filter]
 *   list-separate                  the examples that must run in their own JVM
 * </pre>
 */
public final class StressBench {

    private StressBench() {
    }

    /**
     * CloudSim's container and power examples end with {@code System.exit}, which cannot be intercepted inside a
     * JVM since JDK 24 removed the security manager; they are soaked in separate JVMs instead (stress_test.py).
     */
    static final List<String> SEPARATE_JVM = List.of("org.cloudbus.cloudsim.examples.container.",
            "org.cloudbus.cloudsim.examples.power.");

    static boolean exitsTheJvm(String cls) {
        return SEPARATE_JVM.stream().anyMatch(cls::startsWith);
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("list-separate")) {
            IQuantumLauncher.examples().stream().filter(StressBench::exitsTheJvm).forEach(System.out::println);
            return;
        }
        int passes = args.length > 1 ? Integer.parseInt(args[1]) : 3;
        String filter = args.length > 2 ? args[2] : "";
        List<String> examples = IQuantumLauncher.examples().stream()
                .filter(c -> c.contains(filter))
                .filter(c -> !c.contains(".qputwin.") && !c.endsWith("P4J"))
                .filter(c -> !exitsTheJvm(c))
                .toList();
        PrintStream out = System.out;
        PrintStream err = System.err;
        MemoryMXBean memory = ManagementFactory.getMemoryMXBean();
        out.println("pass,example,status,wall_s,bytes,sha256");
        for (int pass = 1; pass <= passes; pass++) {
            for (String cls : examples) {
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                PrintStream capture = new PrintStream(buffer, true, StandardCharsets.UTF_8);
                String status = "ok";
                long t0 = System.nanoTime();
                try {
                    System.setOut(capture);
                    System.setErr(capture);
                    // CloudSim's Log keeps the stream it first saw; give it this run's buffer, then let it go
                    org.cloudbus.cloudsim.Log.setOutput(capture);
                    IQuantumLauncher.run(cls, new String[0]);
                } catch (Throwable t) {
                    status = "FAILED:" + t.getClass().getSimpleName();
                } finally {
                    org.cloudbus.cloudsim.Log.setOutput(null);
                    System.setOut(out);
                    System.setErr(err);
                }
                double wall = (System.nanoTime() - t0) / 1e9;
                byte[] bytes = buffer.toByteArray();
                String text = new String(bytes, StandardCharsets.UTF_8);
                if (status.equals("ok") && text.matches("(?s).*(Exception in thread|java\\.lang\\.\\w+(Exception|Error)\\b).*")) {
                    status = "FAILED:error-in-output";
                }
                // lines that report real (wall-clock) time can never repeat, so they are left out of the hash
                String stable = text.replaceAll("(?m)^.*(Execution time|elapsed|wall-clock|Wall time).*$\\R?", "");
                String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                        .digest(stable.getBytes(StandardCharsets.UTF_8)));
                out.printf(Locale.ROOT, "%d,%s,%s,%.4f,%d,%s%n", pass, cls, status, wall, bytes.length, hash);
            }
            for (int i = 0; i < 3; i++) {
                System.gc();
                Thread.sleep(200);
            }
            out.printf(Locale.ROOT, "%d,#heap,%.2f,0,0,-%n", pass, memory.getHeapMemoryUsage().getUsed() / 1048576.0);
        }
    }
}
