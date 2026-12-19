/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.report;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.Locale;

/**
 * {@code bin/iquantum2 simulate <scenario.yaml|json> [--out DIR] [--no-pdf]}: runs an environment described in a
 * scenario file and writes its report (default folder {@code output/<file name>/}).
 */
public final class Simulate {

    private Simulate() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 0 || args[0].equals("-h") || args[0].equals("--help")) {
            System.out.println("usage: simulate <scenario.yaml|json> [--out DIR] [--no-pdf]");
            System.out.println("  Runs the environment described in the file and writes report.pdf, figures/*.svg,");
            System.out.println("  results.csv and summary.json (default folder: output/<file name>/).");
            return;
        }
        Path file = resolve(args[0]);
        Path out = null;
        boolean pdf = true;
        for (int i = 1; i < args.length; i++) {
            switch (args[i]) {
                case "--out" -> {
                    if (i + 1 >= args.length) {
                        throw new IllegalArgumentException("--out needs a folder");
                    }
                    out = resolve(args[++i]);
                }
                case "--no-pdf" -> pdf = false;
                default -> throw new IllegalArgumentException("unknown option " + args[i]);
            }
        }
        if (!Files.isRegularFile(file)) {
            System.err.println("Scenario file not found: " + file);
            System.exit(2);
            return;
        }
        String text = Files.readString(file);
        Scenario s;
        try {
            s = ScenarioLoader.parse(text, file.toAbsolutePath().getParent());     // .qasm files next to the scenario
        } catch (IllegalArgumentException e) {
            System.err.println("Invalid scenario " + file + ": " + e.getMessage());
            System.exit(2);
            return;
        }
        if (out == null) {
            String stem = file.getFileName().toString().replaceFirst("\\.(ya?ml|json)$", "");
            out = resolve(Path.of("output", stem).toString());
        }
        System.out.println("Simulating '" + s.name() + "' from " + file + " ...");
        RunRecord r = ScenarioRunner.run(s);
        ReportPages.Provenance p = provenance(file.toString(), text);
        ReportEngine.Output o = ReportEngine.write(r, p, out, pdf);
        System.out.printf(Locale.ROOT, "Done: makespan %s, %d cloudlets, %d QTasks, %d pairs, %d key bits%n",
                ReportPages.fmtTime(r.makespan()), r.cloudlets().size(), r.qtasks().size(),
                r.requests().stream().mapToInt(q -> q.delivered().size()).sum(),
                r.qkd().stream().mapToLong(RunRecord.QkdRun::producedBits).sum());
        if (o.pdf() != null) {
            System.out.println("Report:  " + o.pdf());
        }
        System.out.println("Figures: " + out.resolve("figures") + " (" + o.figures().size() + " SVG pages)");
        System.out.println("Data:    " + o.csv() + ", " + o.json());
    }

    /** @return provenance of a scenario text: its hash, the time, the toolkit and Java versions */
    /**
     * Resolves a path given on the command line against the folder the user started the launcher from (the launcher
     * scripts change to the repository root and pass the original folder as {@code -Diquantum.cwd}).
     */
    static Path resolve(String arg) {
        Path p = Path.of(arg);
        String cwd = System.getProperty("iquantum.cwd");
        return p.isAbsolute() || cwd == null || cwd.isBlank() ? p : Path.of(cwd).resolve(p).normalize();
    }

    public static ReportPages.Provenance provenance(String source, String text) throws Exception {
        String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(text.getBytes(StandardCharsets.UTF_8)));
        String when = ZonedDateTime.now(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'"));
        String version = Simulate.class.getPackage().getImplementationVersion();
        return new ReportPages.Provenance(source, sha, when, version == null ? "2.0.0" : version,
                "Java " + System.getProperty("java.version"));
    }
}
