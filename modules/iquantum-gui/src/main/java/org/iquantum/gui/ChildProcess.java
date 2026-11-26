/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.gui;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * Runs a simulation or an example in a JVM of its own, so that every run starts from a clean CloudSim state and can be
 * stopped at any time. Its output is streamed line by line.
 */
final class ChildProcess {

    private final Process process;

    private ChildProcess(Process process) {
        this.process = process;
    }

    /**
     * @param mainClass the class whose {@code main} runs
     * @param args      its arguments
     * @return the full command: this JVM's java, class path and iQuantum2 / QPUTwin settings
     */
    static List<String> command(String mainClass, List<String> args) {
        List<String> cmd = new ArrayList<>();
        cmd.add(Path.of(System.getProperty("java.home"), "bin", windows() ? "java.exe" : "java").toString());
        String heap = Prefs.heap();
        if (!heap.isBlank()) {
            cmd.add("-Xmx" + heap);
        }
        cmd.add("-Dfile.encoding=UTF-8");
        for (String p : List.of("iquantum.home", "iquantum.dataset.dir", "qputwin.url", "qputwin.apiKey",
                "qputwin.autostart", "qputwin.home", "qputwin.twins", "iquantum.legacyLottery")) {
            String v = System.getProperty(p);
            if (v != null && !v.isBlank()) {
                cmd.add("-D" + p + "=" + v);
            }
        }
        cmd.add("-cp");
        cmd.add(System.getProperty("java.class.path"));
        cmd.add(mainClass);
        cmd.addAll(args);
        return cmd;
    }

    /**
     * @param cmd    the command
     * @param dir    the working directory
     * @param lines  receives every output line (stdout and stderr), on a background thread
     * @param onExit receives the exit code, on a background thread
     * @return the running process
     * @throws IOException if it cannot start
     */
    static ChildProcess start(List<String> cmd, File dir, Consumer<String> lines, IntConsumer onExit) throws IOException {
        Process p = new ProcessBuilder(cmd).directory(dir).redirectErrorStream(true).start();
        Thread t = new Thread(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(),
                    StandardCharsets.UTF_8))) {
                for (String line; (line = r.readLine()) != null; ) {
                    lines.accept(line);
                }
            } catch (IOException ignored) {
                // the process was stopped
            }
            try {
                onExit.accept(p.waitFor());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, "studio-child");
        t.setDaemon(true);
        t.start();
        return new ChildProcess(p);
    }

    boolean alive() {
        return process.isAlive();
    }

    /** Stops the run and everything it started (for example a QPUTwin it launched). */
    void stop() {
        process.descendants().forEach(ProcessHandle::destroy);
        process.destroy();
    }

    /** @return the folder the launcher scripts call the iQuantum2 home, or the working directory */
    static File home() {
        String h = System.getProperty("iquantum.home");
        return h != null ? new File(h) : new File(System.getProperty("user.dir"));
    }

    private static boolean windows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }
}
