/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.report;

import org.iquantum.report.svg.Axis;
import org.iquantum.report.svg.Svg;
import org.iquantum.report.svg.Theme;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.iquantum.report.ReportPages.BOTTOM;
import static org.iquantum.report.ReportPages.L;
import static org.iquantum.report.ReportPages.R;
import static org.iquantum.report.ReportPages.SERIES;
import static org.iquantum.report.ReportPages.TOP;
import static org.iquantum.report.ReportPages.clip;
import static org.iquantum.report.ReportPages.fmtTime;
import static org.iquantum.report.ReportPages.frame;
import static org.iquantum.report.ReportPages.wrap;

/** Report pages for fault tolerance, digital twins and stand-alone experiments. */
final class ExtraPages {

    /** Experiments shown per page. */
    static final int EXPERIMENTS_PER_PAGE = 4;

    private ExtraPages() {
    }

    /** @return whether the run has outages, retried or logical QTasks, or QTasks run on twins */
    static boolean hasReliability(RunRecord r) {
        return !r.outages().isEmpty() || r.qtasks().stream().anyMatch(j -> j.attempts() > 1 || j.failures() > 0
                || j.plan() != null || !Double.isNaN(j.hardwareSeconds()) || j.note() != null)
                || r.qnodes().stream().anyMatch(RunRecord.QNodeRun::twin)
                || r.scenario().quantum() != null && r.scenario().quantum().faults() != null;
    }

    // ------------------------------------------------------------------------------------------- reliability
    static Svg reliability(RunRecord r, ReportPages.Provenance p, int page, int pages) {
        Svg s = frame("Reliability and digital twins", "QNode availability under failures, how every QTask recovered, "
                + "QTasks executed on QPUTwin twins and surface-code plans of logical QTasks", r, p, page, pages);
        double span = Math.max(r.makespan(), 1e-9);
        double colW = (R - L - 24) / 2;
        double y = TOP;
        // left: availability bars
        s.eyebrow(L, y, "QNode availability during the run", Theme.MUTED);
        Map<Integer, double[]> down = new HashMap<>();          // id -> {downtime, count}
        for (RunRecord.Outage o : r.outages()) {
            double to = Double.isNaN(o.to()) ? span : Math.min(o.to(), span);
            double[] d = down.computeIfAbsent(o.qnodeId(), k -> new double[2]);
            d[0] += Math.max(0, to - Math.min(o.from(), span));
            d[1]++;
        }
        double by = y + 14;
        int shown = 0;
        for (RunRecord.QNodeRun n : r.qnodes()) {
            if (by > TOP + 190) {
                s.text(L, by + 6, (r.qnodes().size() - shown) + " more QNodes in results.csv", 6.5, Theme.SOFT,
                        "start", 400);
                break;
            }
            double[] d = down.getOrDefault(n.id(), new double[2]);
            double avail = Math.max(0, 1 - d[0] / span);
            double bx = L + 96;
            double bw = colW - 96 - 70;
            s.text(L, by + 8, clip(n.name(), 18), 7.2, Theme.INK, "start", 400);
            s.rect(bx, by, bw, 10, 2, Theme.tint(Theme.ACCENT, 0.18), null, 0);
            s.rect(bx, by, bw * avail, 10, 2, Theme.tint(Theme.QUANTUM, 0.75), null, 0);
            s.text(bx + bw + 6, by + 8, String.format(Locale.ROOT, "%.1f %%", 100 * avail)
                    + (d[1] > 0 ? " · " + (int) d[1] + "×" : ""), 6.8, d[1] > 0 ? Theme.ACCENT : Theme.MUTED,
                    "start", 400);
            by += 17;
            shown++;
        }
        Scenario.Faults f = r.scenario().quantum() == null ? null : r.scenario().quantum().faults();
        List<String[]> cfg = new ArrayList<>();
        if (f != null) {
            cfg.add(new String[]{"Failure model", f.model().equals("none") ? "scheduled outages only"
                    : f.model() + ", MTBF " + fmtTime(f.mtbfSeconds()) + ", MTTR " + fmtTime(f.mttrSeconds())});
            cfg.add(new String[]{"Recovery", f.recovery() + (f.recovery().equals("none") ? ""
                    : ", up to " + f.retries() + " retries") + ", selection " + f.selection().replace('_', ' ')});
            cfg.add(new String[]{"Outages", r.outages().size() + " (" + f.outages().size() + " scheduled)"});
        } else if (r.qtasks().stream().anyMatch(j -> j.plan() != null)) {
            cfg.add(new String[]{"Broker", "fault-tolerant broker placing logical QTasks by their plan"});
        }
        if (!cfg.isEmpty()) {
            ReportPages.table(s, L, Math.max(by + 12, TOP + 150), colW, "Fault model", cfg);
        }
        // right: recovery per QTask
        double rx = L + colW + 24;
        s.eyebrow(rx, y, "QTasks: recovery, twins and plans", Theme.MUTED);
        String[] head = {"QTask", "QNode", "Tries", "Fails", "Lost", "Run time", "Result"};
        double[] cx = {0, 36, 104, 132, 158, 196, 248};
        double ty = y + 16;
        for (int i = 0; i < head.length; i++) {
            s.text(rx + cx[i], ty, head[i], 6.6, Theme.MUTED, "start", 600);
        }
        Map<Integer, String> nodeName = new HashMap<>();
        r.qnodes().forEach(n -> nodeName.put(n.id(), n.name()));
        ty += 4;
        int rows = 0;
        for (RunRecord.Job j : r.qtasks()) {
            if (ty > TOP + 236) {
                s.text(rx, ty + 9, (r.qtasks().size() - rows) + " more QTasks in results.csv", 6.5, Theme.SOFT,
                        "start", 400);
                break;
            }
            s.line(rx, ty, rx + colW, ty, Theme.RULE, 0.5, null);
            ty += 10;
            String result = !j.success() ? "failed" + (j.note() != null ? ": " + j.note() : "")
                    : j.plan() != null ? j.plan()
                    : !Double.isNaN(j.fidelity()) ? String.format(Locale.ROOT, "Hellinger F %.3f", j.fidelity())
                    : j.note() != null ? j.note() : "ok";
            String[] v = {"#" + j.id(), clip(nodeName.getOrDefault(j.resource(), "–"), 12), Integer.toString(j.attempts()),
                    Integer.toString(j.failures()), j.wasted() > 0 ? fmtTime(j.wasted()) : "–",
                    !Double.isNaN(j.hardwareSeconds()) ? fmtTime(j.hardwareSeconds()) + " hw" : fmtTime(j.duration()),
                    clip(result, 30)};
            for (int i = 0; i < v.length; i++) {
                String c = i == 6 && !j.success() ? Theme.ACCENT : i == 3 && j.failures() > 0 ? Theme.ACCENT
                        : Theme.INK;
                s.text(rx + cx[i], ty, v[i], 6.6, c, "start", 400);
            }
            rows++;
        }
        // bottom: twins summary and logical plans
        double y2 = TOP + 262;
        List<String[]> twins = new ArrayList<>();
        for (RunRecord.QNodeRun n : r.qnodes()) {
            if (!n.twin()) {
                continue;
            }
            List<RunRecord.Job> js = r.qtasks().stream().filter(j -> j.resource() == n.id()).toList();
            double hw = js.stream().filter(j -> !Double.isNaN(j.hardwareSeconds()))
                    .mapToDouble(RunRecord.Job::hardwareSeconds).sum();
            double[] fids = js.stream().mapToDouble(RunRecord.Job::fidelity).filter(d -> !Double.isNaN(d)).toArray();
            double mean = java.util.Arrays.stream(fids).average().orElse(Double.NaN);
            double min = java.util.Arrays.stream(fids).min().orElse(Double.NaN);
            twins.add(new String[]{n.name() + " (" + n.backend() + ")", js.size() + " QTasks · " + fmtTime(hw)
                    + " on the twin" + (Double.isNaN(mean) ? "" : String.format(Locale.ROOT, " · F %.3f (min %.3f)",
                    mean, min))});
        }
        if (!twins.isEmpty()) {
            ReportPages.table(s, L, y2, colW, "QPUTwin digital twins (QTasks executed on the twin)", twins);
        }
        List<String[]> plans = new ArrayList<>();
        for (RunRecord.Job j : r.qtasks()) {
            if (j.plan() != null && plans.size() < 8) {
                plans.add(new String[]{"QTask #" + j.id(), j.plan() + " · " + nodeName.getOrDefault(j.resource(), "–")
                        + " · " + fmtTime(j.duration())});
            }
        }
        if (!plans.isEmpty()) {
            ReportPages.table(s, twins.isEmpty() ? L : L + colW + 24, y2, colW, "Logical QTasks (surface-code plan)",
                    plans);
        }
        if (twins.isEmpty() && plans.isEmpty() && r.outages().isEmpty()) {
            s.text(L, y2 + 10, "No failures occurred during this run.", 8, Theme.MUTED, "start", 400);
        }
        return s;
    }

    // ------------------------------------------------------------------------------------------- experiments
    static Svg experiments(RunRecord r, ReportPages.Provenance p, int from, int page, int pages) {
        List<RunRecord.ExperimentResult> all = r.experiments();
        int to = Math.min(all.size(), from + EXPERIMENTS_PER_PAGE);
        Svg s = frame("Experiments" + (all.size() > EXPERIMENTS_PER_PAGE ? " (" + (from + 1) + "–" + to + " of "
                        + all.size() + ")" : ""),
                "Stand-alone protocol, security and error-correction experiments run with the scenario's seed", r, p,
                page, pages);
        double gap = 16;
        double cw = (R - L - gap) / 2;
        double ch = (BOTTOM - TOP - gap) / 2;
        for (int i = from; i < to; i++) {
            int k = i - from;
            double x = L + (k % 2) * (cw + gap);
            double y = TOP + (k / 2) * (ch + gap);
            card(s, all.get(i), x, y, cw, ch);
        }
        return s;
    }

    private static String icon(String type) {
        return switch (type) {
            case "bb84", "e91" -> "password";
            case "teleportation", "superdense", "swapping" -> "network-3";
            case "authentication" -> "fingerprint-recognition";
            case "puf" -> "security";
            case "money" -> "locked";
            case "qec" -> "circuit-composer";
            case "plan" -> "meter";
            case "twin_chsh" -> "cloud-satellite";
            default -> "microscope";
        };
    }

    private static String color(String type) {
        return switch (type) {
            case "bb84", "e91" -> Theme.QKD;
            case "teleportation", "superdense", "swapping" -> Theme.NETWORK;
            case "authentication", "puf", "money" -> Theme.ACCENT;
            default -> Theme.QUANTUM;
        };
    }

    static void card(Svg s, RunRecord.ExperimentResult e, double x, double y, double w, double h) {
        String c = color(e.type());
        s.rect(x, y, w, h, 8, Theme.PAPER, Theme.tint(c, 0.45), 0.9);
        s.iconTile(icon(e.type()), x + 10, y + 10, 24, c);
        s.text(x + 42, y + 21, clip(e.name(), 48), 9, Theme.INK, "start", 600);
        s.text(x + 42, y + 31, e.type().replace('_', ' ').toUpperCase(Locale.ROOT), 6, c, "start", 600);
        double ty = y + 46;
        boolean chart = !e.series().isEmpty();
        double tableW = chart ? w * 0.48 : w - 20;
        for (String[] m : e.metrics()) {
            if (ty > y + h - 34) {
                break;
            }
            s.line(x + 10, ty, x + 10 + tableW, ty, Theme.RULE, 0.5, null);
            s.text(x + 10, ty + 10, clip(m[0], chart ? 22 : 34), 6.8, Theme.MUTED, "start", 400);
            s.text(x + 10 + (chart ? tableW * 0.48 : tableW * 0.42), ty + 10, clip(m[1], chart ? 24 : 30), 6.8,
                    Theme.INK, "start", 600);
            if (!chart && !m[2].isEmpty()) {
                s.text(x + 10 + tableW * 0.72, ty + 10, clip(m[2], 30), 6, Theme.SOFT, "start", 400);
            }
            ty += 14;
        }
        if (chart) {
            plot(s, e, x + 10 + tableW + 34, y + 44, w - tableW - 54, h - 84);
        }
        double vy = y + h - 22;
        for (String line : wrap(e.verdict(), (int) (w / 4.2))) {
            s.text(x + 10, vy, line, 7.2, Theme.INK, "start", 400);
            vy += 10;
            if (vy > y + h - 4) {
                break;
            }
        }
    }

    /** A small chart of an experiment's curves (logarithmic y when the experiment asks for it). */
    static void plot(Svg s, RunRecord.ExperimentResult e, double x, double y, double w, double h) {
        double xmin = Double.MAX_VALUE;
        double xmax = -Double.MAX_VALUE;
        double ymin = Double.MAX_VALUE;
        double ymax = -Double.MAX_VALUE;
        for (RunRecord.Series se : e.series()) {
            for (int i = 0; i < se.x().length; i++) {
                xmin = Math.min(xmin, se.x()[i]);
                xmax = Math.max(xmax, se.x()[i]);
                double v = e.logY() ? Math.log10(se.y()[i]) : se.y()[i];
                ymin = Math.min(ymin, v);
                ymax = Math.max(ymax, v);
            }
        }
        if (!(xmax > xmin)) {
            xmax = xmin + 1;
        }
        if (e.logY()) {
            ymin = Math.floor(ymin);
            ymax = Math.max(ymin + 1, Math.ceil(ymax));
        } else if (!(ymax > ymin)) {
            ymax = ymin + 1;
        }
        Axis xa = new Axis(xmin, xmax, x, x + w, 4);
        Axis ya = new Axis(ymin, ymax, y + h, y, 4);
        for (double t : ya.ticks) {
            s.line(xa.p0, ya.map(t), xa.p1, ya.map(t), Theme.RULE, 0.5, null);
            s.text(xa.p0 - 4, ya.map(t) + 2.2, e.logY() ? "1e" + (int) Math.round(t) : Axis.label(t), 5.8,
                    Theme.MUTED, "end", 400);
        }
        for (double t : xa.ticks) {
            s.text(xa.map(t), ya.p0 + 9, Axis.label(t), 5.8, Theme.MUTED, "middle", 400);
        }
        s.line(xa.p0, ya.p0, xa.p1, ya.p0, Theme.MUTED, 0.7, null);
        s.text((xa.p0 + xa.p1) / 2, ya.p0 + 19, e.xLabel(), 6.2, Theme.INK, "middle", 400);
        s.raw("<text x=\"" + Svg.f(xa.p0 - 24) + "\" y=\"" + Svg.f((ya.p0 + ya.p1) / 2) + "\" font-size=\"6.2\" fill=\""
                + Theme.INK + "\" text-anchor=\"middle\" transform=\"rotate(-90 " + Svg.f(xa.p0 - 24) + " "
                + Svg.f((ya.p0 + ya.p1) / 2) + ")\">" + Svg.esc(e.yLabel()) + "</text>");
        String[] marks = {"circle", "square", "diamond", "triangle"};
        for (int k = 0; k < e.series().size(); k++) {
            RunRecord.Series se = e.series().get(k);
            String c = SERIES[k % SERIES.length];
            StringBuilder d = new StringBuilder();
            for (int i = 0; i < se.x().length; i++) {
                double px = xa.map(se.x()[i]);
                double py = ya.map(e.logY() ? Math.log10(se.y()[i]) : se.y()[i]);
                d.append(i == 0 ? "M" : " L").append(Svg.f(px)).append(',').append(Svg.f(py));
            }
            s.path(d.toString(), "none", c, 1.2, k % 2 == 1 ? "3,2" : null);
            for (int i = 0; i < se.x().length; i++) {
                double px = xa.map(se.x()[i]);
                double py = ya.map(e.logY() ? Math.log10(se.y()[i]) : se.y()[i]);
                marker(s, marks[k % marks.length], px, py, c);
            }
            double lx = xa.p0 + 4 + (k % 2) * 46;
            double ly = ya.p1 + 4 + (k / 2) * 9;
            marker(s, marks[k % marks.length], lx, ly, c);
            s.text(lx + 5, ly + 2.2, se.label(), 5.8, Theme.INK, "start", 400);
        }
    }

    private static void marker(Svg s, String kind, double x, double y, String c) {
        switch (kind) {
            case "square" -> s.rect(x - 2, y - 2, 4, 4, 0, c, null, 0);
            case "diamond" -> s.path("M" + Svg.f(x) + "," + Svg.f(y - 2.6) + " L" + Svg.f(x + 2.6) + "," + Svg.f(y)
                    + " L" + Svg.f(x) + "," + Svg.f(y + 2.6) + " L" + Svg.f(x - 2.6) + "," + Svg.f(y) + " Z", c, null,
                    0, null);
            case "triangle" -> s.path("M" + Svg.f(x) + "," + Svg.f(y - 2.6) + " L" + Svg.f(x + 2.4) + ","
                    + Svg.f(y + 2) + " L" + Svg.f(x - 2.4) + "," + Svg.f(y + 2) + " Z", c, null, 0, null);
            default -> s.circle(x, y, 2.1, c, null, 0);
        }
    }
}
