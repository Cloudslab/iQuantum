/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.report;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/**
 * The graphics engine: from a run to a report. It writes into one folder
 * <ul>
 *   <li>{@code report.pdf}: cover with provenance, the environment's architecture, a timeline of every job,
 *       utilisation, entanglement distribution and QKD pages (only those that apply), as vector graphics;</li>
 *   <li>{@code figures/*.svg}: every page as SVG;</li>
 *   <li>{@code results.csv}: every cloudlet, QTask, delivered pair and QKD block;</li>
 *   <li>{@code summary.json}: the headline numbers.</li>
 * </ul>
 */
public final class ReportEngine {

    private ReportEngine() {
    }

    /** What was written. */
    public record Output(Path folder, Path pdf, List<Path> figures, Path csv, Path json) { }

    /**
     * @param r     the run
     * @param p     provenance
     * @param dir   output folder (created)
     * @param pdf   whether to write the PDF (the SVG figures, CSV and JSON are always written)
     * @return the files written
     * @throws IOException if writing fails
     */
    public static Output write(RunRecord r, ReportPages.Provenance p, Path dir, boolean pdf) throws IOException {
        record Page(String slug, Function<int[], String> render) { }
        List<Page> plan = new ArrayList<>();
        plan.add(new Page("cover", n -> ReportPages.cover(r, p, n[0], n[1]).done()));
        if (!r.datacenters().isEmpty() || !r.qnodes().isEmpty() || !r.requests().isEmpty() || !r.qkd().isEmpty()) {
            plan.add(new Page("architecture", n -> ReportPages.architecture(r, p, n[0], n[1]).done()));
            if (ReportPages.splitArchitecture(r)) {
                plan.add(new Page("architecture-details", n -> ReportPages.architectureDetails(r, p, n[0], n[1]).done()));
            }
        }
        if (!r.cloudlets().isEmpty() || !r.qtasks().isEmpty() || !r.requests().isEmpty() || !r.qkd().isEmpty()) {
            plan.add(new Page("timeline", n -> ReportPages.timeline(r, p, n[0], n[1]).done()));
        }
        if (!r.cloudlets().isEmpty() || !r.qtasks().isEmpty()) {
            plan.add(new Page("utilisation", n -> ReportPages.utilisation(r, p, n[0], n[1]).done()));
        }
        if (!r.requests().isEmpty()) {
            plan.add(new Page("entanglement", n -> ReportPages.network(r, p, n[0], n[1]).done()));
        }
        if (!r.qkd().isEmpty()) {
            plan.add(new Page("qkd", n -> ReportPages.qkd(r, p, n[0], n[1]).done()));
        }
        if (ExtraPages.hasReliability(r)) {
            plan.add(new Page("reliability", n -> ExtraPages.reliability(r, p, n[0], n[1]).done()));
        }
        for (int from = 0; from < r.experiments().size(); from += ExtraPages.EXPERIMENTS_PER_PAGE) {
            int f0 = from;
            plan.add(new Page("experiments" + (r.experiments().size() > ExtraPages.EXPERIMENTS_PER_PAGE
                    ? "-" + (from / ExtraPages.EXPERIMENTS_PER_PAGE + 1) : ""),
                    n -> ExtraPages.experiments(r, p, f0, n[0], n[1]).done()));
        }
        Path figs = dir.resolve("figures");
        Files.createDirectories(figs);
        List<String> svgs = new ArrayList<>();
        List<Path> written = new ArrayList<>();
        for (int i = 0; i < plan.size(); i++) {
            String svg = plan.get(i).render().apply(new int[]{i + 1, plan.size()});
            svgs.add(svg);
            Path f = figs.resolve(String.format(Locale.ROOT, "%02d-%s.svg", i + 1, plan.get(i).slug()));
            Files.writeString(f, svg);
            written.add(f);
        }
        Path pdfPath = null;
        if (pdf) {
            pdfPath = dir.resolve("report.pdf");
            PdfRenderer.write(svgs, pdfPath, "iQuantum2 report: " + r.scenario().name(), r.scenario().description());
        }
        Path csv = dir.resolve("results.csv");
        Files.writeString(csv, csv(r));
        Path json = dir.resolve("summary.json");
        Files.writeString(json, json(r, p));
        return new Output(dir, pdfPath, written, csv, json);
    }

    static String csv(RunRecord r) {
        StringBuilder b = new StringBuilder("kind,id,resource,start_s,finish_s,size,qubits,success,fidelity,key_bits,"
                + "attempts,failures,lost_s,hardware_s,plan,note\n");
        for (RunRecord.Job j : r.cloudlets()) {
            b.append(String.format(Locale.ROOT, "cloudlet,%d,VM%d,%.9g,%.9g,%d,,%b,,,,,,,,%n", j.id(), j.resource(),
                    j.start(), j.finish(), j.size(), j.success()));
        }
        for (RunRecord.Job j : r.qtasks()) {
            String node = r.qnodes().stream().filter(n -> n.id() == j.resource()).map(RunRecord.QNodeRun::name)
                    .findFirst().orElse("QNode" + j.resource());
            b.append(String.format(Locale.ROOT, "qtask,%d,%s,%.9g,%.9g,%d,%d,%b,%s,,%d,%d,%s,%s,%s,%s%n", j.id(), node,
                    j.start(), j.finish(), j.size(), j.qubits(), j.success(), opt(j.fidelity()), j.attempts(),
                    j.failures(), j.wasted() > 0 ? String.format(Locale.ROOT, "%.6g", j.wasted()) : "",
                    opt(j.hardwareSeconds()), cell(j.plan()), cell(j.note())));
        }
        for (RunRecord.RequestRun q : r.requests()) {
            int k = 0;
            for (RunRecord.Pair pr : q.delivered()) {
                b.append(String.format(Locale.ROOT, "pair,%d,%s->%s,,%.9g,,,true,%.6f,,,,,,,%n", k++, q.from(), q.to(),
                        pr.time(), pr.fidelity()));
            }
        }
        for (RunRecord.QkdRun q : r.qkd()) {
            int k = 0;
            for (RunRecord.Block bl : q.blocks()) {
                b.append(String.format(Locale.ROOT, "qkd_block,%d,%s,,%.9g,,,%b,,%d,,,,,,%n", k++, q.name(), bl.time(),
                        !bl.aborted(), bl.keyBits()));
            }
        }
        for (RunRecord.Outage o : r.outages()) {
            String node = r.qnodes().stream().filter(n -> n.id() == o.qnodeId()).map(RunRecord.QNodeRun::name)
                    .findFirst().orElse("QNode" + o.qnodeId());
            b.append(String.format(Locale.ROOT, "outage,%d,%s,%.9g,%s,,,false,,,,,,,,%n", o.qnodeId(), node, o.from(),
                    Double.isNaN(o.to()) ? "" : String.format(Locale.ROOT, "%.9g", o.to())));
        }
        for (RunRecord.ExperimentResult e : r.experiments()) {
            for (String[] m : e.metrics()) {
                b.append("experiment,,").append(cell(e.name())).append(",,,,,,,,,,,,").append(cell(m[0] + " = " + m[1]))
                        .append(',').append(cell(m[2])).append('\n');
            }
        }
        return b.toString();
    }

    private static String opt(double v) {
        return Double.isNaN(v) ? "" : String.format(Locale.ROOT, "%.6g", v);
    }

    private static String cell(String v) {
        if (v == null) {
            return "";
        }
        return v.contains(",") || v.contains("\"") || v.contains("\n") ? "\"" + v.replace("\"", "\"\"") + "\"" : v;
    }

    static String json(RunRecord r, ReportPages.Provenance p) {
        long okC = r.cloudlets().stream().filter(RunRecord.Job::success).count();
        long okQ = r.qtasks().stream().filter(RunRecord.Job::success).count();
        int pairs = r.requests().stream().mapToInt(q -> q.delivered().size()).sum();
        long key = r.qkd().stream().mapToLong(RunRecord.QkdRun::producedBits).sum();
        return String.format(Locale.ROOT, """
                {
                  "scenario": "%s",
                  "seed": %d,
                  "workflow": "%s",
                  "makespan_s": %.9g,
                  "wall_ms": %d,
                  "cloudlets": {"total": %d, "succeeded": %d},
                  "qtasks": {"total": %d, "succeeded": %d},
                  "entangled_pairs": {"requested": %d, "delivered": %d},
                  "qkd_key_bits": %d,
                  "qnode_outages": %d,
                  "qtask_retries": %d,
                  "experiments": [%s],
                  "provenance": {"source": "%s", "sha256": "%s", "generated_utc": "%s", "iquantum2": "%s", "java": "%s"}
                }
                """, esc(r.scenario().name()), r.scenario().seed(), r.scenario().workflow().name().toLowerCase(Locale.ROOT),
                r.makespan(), r.wallMillis(), r.cloudlets().size(), okC, r.qtasks().size(), okQ,
                r.requests().stream().mapToInt(RunRecord.RequestRun::pairsRequested).sum(), pairs, key,
                r.outages().size(), r.qtasks().stream().mapToInt(j -> j.attempts() - 1).sum(),
                String.join(", ", r.experiments().stream().map(e -> "{\"type\": \"" + e.type() + "\", \"name\": \""
                        + esc(e.name()) + "\", \"verdict\": \"" + esc(e.verdict()) + "\"}").toList()),
                esc(p.source()), p.sha256(), p.generatedUtc(), p.version(), esc(p.java()));
    }

    private static String esc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
