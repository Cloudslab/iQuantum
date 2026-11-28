/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.gui;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/**
 * A scripted walk through every screen of Studio, without a window. Each step does what a user would do, checks the
 * outcome (and fails when it is wrong) and saves a screenshot with numbered callouts on the controls the user guide
 * refers to. It runs the scenario, the report, an example, a circuit on a QPUTwin twin, every experiment of the lab,
 * the settings and the dark theme.
 * <p>
 * {@code java -Dstudio.tour=docs/assets/studio -cp iquantum2-2.0.0.jar org.iquantum.gui.Studio scenarios/full-stack.yaml}
 */
final class Tour {

    private final Studio s;
    private final File dir;
    private final File scenario;
    private final List<String> log = new ArrayList<>();
    private int shot;

    private Tour(Studio s, File dir, File scenario) {
        this.s = s;
        this.dir = dir;
        this.scenario = scenario;
    }

    /**
     * @param dir      where the screenshots go
     * @param scenario a scenario with every part (the tour expects scenarios/full-stack.yaml or similar)
     * @return one line per check that passed, per screenshot, and per step that was skipped (with the reason)
     * @throws Exception if a check fails
     */
    static List<String> run(File dir, File scenario) throws Exception {
        System.setProperty("studio.readonlyPrefs", "true");
        Files.createDirectories(dir.toPath());
        if (System.getProperty("studio.output") == null) {
            System.setProperty("studio.output", Files.createTempDirectory("studio-tour").toString());
        }
        Studio s = Studio.headless(false);
        Tour t = new Tour(s, dir, scenario.getAbsoluteFile());
        t.walk();
        return t.log;
    }

    private void walk() throws Exception {
        // home
        on(() -> s.show(Studio.HOME));
        capture("home", "home.templates", "home.recent", "home.steps", "home.install", "rail.build");

        // build: open, every section, YAML, an error
        on(() -> s.scenario.open(scenario));
        check("the scenario opens and is ready to run", () -> s.scenario.statusText().contains("Ready to run"));
        capture("build-general", "build.new", "build.open", "build.modes", "build.sections", "build.check",
                "build.run", "build.status");
        on(() -> s.scenario.showSection(1));
        capture("build-classical", "table.classical.datacenters", "table.classical.vms", "table.classical.cloudlets");
        on(() -> s.scenario.showSection(2));
        capture("build-quantum", "table.quantum.nodes", "table.quantum.qtasks");
        on(() -> {
            Component f = find(s.root, "build.faults");
            if (f instanceof JComponent j) {
                j.scrollRectToVisible(new Rectangle(0, 0, j.getWidth(), j.getHeight()));
            }
        });
        capture("build-faults", "build.faults");
        on(() -> s.scenario.showSection(3));
        capture("build-network", "table.network.nodes", "table.network.links", "table.network.requests");
        on(() -> s.scenario.showSection(4));
        capture("build-qkd", "table.qkd");
        on(() -> s.scenario.showSection(5));
        capture("build-experiments", "table.experiments");
        on(() -> s.scenario.showMode(true));
        capture("build-yaml", "build.modes", "build.yaml");
        String good = call(() -> s.scenario.text());
        on(() -> {
            s.scenario.typeYaml(good.replace("pes_per_host", "pes_per_hots"));
            s.scenario.check();
        });
        check("a typo is reported with its path", () -> s.scenario.statusText().contains("pes_per_hots: unknown key"));
        capture("build-error", "build.status", "build.yaml");
        on(() -> {
            s.scenario.typeYaml(good);
            s.scenario.check();
            s.scenario.showMode(false);
        });
        check("the corrected scenario is ready again", () -> s.scenario.statusText().contains("Ready to run"));

        // run
        on(() -> s.runScenario(scenario));
        waitFor("the run starts", () -> s.run.running(), 20);
        Thread.sleep(2500);
        on(() -> s.show(Studio.RUN));
        capture("run-progress", "run.status", "run.stop", "run.console");
        waitFor("the run finishes", () -> !s.run.running(), 300);
        check("the run succeeds", () -> s.run.statusText().startsWith("Finished"));
        on(() -> s.show(Studio.RUN));
        capture("run-finished", "run.status", "run.report", "run.console");

        // report
        on(() -> s.show(Studio.REPORT));
        waitFor("the report pages render", () -> s.report.pageCount() > 0 && s.report.pageShown(), 60);
        check("the report has every page (" + call(() -> s.report.pageCount()) + ")",
                () -> s.report.pageCount() >= 8);
        capture("report-pages", "report.thumbs", "report.page", "report.zoom", "report.pdf", "report.files",
                "report.tabs");
        on(() -> {
            s.report.showTab(1);
            s.report.filter("qtask");
        });
        check("filtering the results keeps the QTask rows (" + call(() -> s.report.visibleRows()) + ")",
                () -> s.report.visibleRows() > 0);
        capture("report-results", "report.filter", "report.table");
        on(() -> s.report.showTab(2));
        capture("report-summary", "report.summary");
        on(() -> {
            s.report.filter("");
            s.report.showTab(0);
        });

        // examples
        if (call(() -> s.examples.count()) == 0) {
            log.add("SKIPPED examples: the launcher is not on the class path (run the tour from the iQuantum2 jar)");
        } else {
            on(() -> s.show(Studio.EXAMPLES));
            check("an example is found and started", () -> s.examples.runFirst("iQuantumExample1"));
            waitFor("the example finishes", () -> !s.examples.busy(), 120);
            check("the example ends with code 0", () -> s.examples.consoleText().contains("[finished with code 0]"));
            capture("examples", "examples.search", "examples.tree", "examples.run", "examples.console");
        }

        // QPUTwin
        on(() -> {
            s.show(Studio.QPUTWIN);
            s.qputwin.runNow("ionq_forte");
        });
        waitFor("the circuit on the twin ends", () -> !s.qputwin.busy(), 240);
        boolean twins = call(() -> s.qputwin.hasCounts());
        if (twins) {
            on(() -> s.qputwin.refresh());
            waitFor("the twins are listed", () -> s.qputwin.twinRows() > 0, 30);
            check("the twin returns measurement counts", () -> s.qputwin.hasCounts());
            capture("qputwin", "qputwin.status", "qputwin.table", "qputwin.start", "qputwin.twin", "qputwin.qasm",
                    "qputwin.runcircuit", "qputwin.chart");
        } else {
            log.add("SKIPPED QPUTwin: " + call(() -> s.qputwin.resultText()));
        }

        // lab: every experiment runs, three are pictured
        on(() -> s.show(Studio.LAB));
        for (String type : LabPanel.TITLES.keySet()) {
            if (type.equals("twin_chsh") && !twins) {
                log.add("SKIPPED lab " + type + ": QPUTwin is not available");
                continue;
            }
            on(() -> {
                s.lab.select(type, false);
                if (type.equals("bb84")) {
                    s.lab.setParameter("eavesdropper", "intercept_resend");
                    s.lab.setParameter("fraction", "0.5");
                }
                s.lab.runNow();
            });
            waitFor("lab " + type + " finishes", () -> !s.lab.busy(), 240);
            check("lab " + type + ": " + call(() -> s.lab.verdictText()),
                    () -> s.lab.metricRows() > 0 && !s.lab.failed());
            if (type.equals("bb84")) {
                capture("lab-bb84", "lab.types", "lab.form", "lab.run", "lab.verdict", "lab.metrics");
            } else if (type.equals("qec")) {
                capture("lab-qec", "lab.form", "lab.chart");
            } else if (type.equals("plan")) {
                on(() -> s.lab.addToScenarioNow());
                capture("lab-plan", "lab.add", "lab.metrics");
            }
        }
        check("Add to scenario puts the plan into Build",
                () -> s.scenario.text().contains("Surface-code resource plan"));
        on(() -> {
            s.show(Studio.BUILD);
            s.scenario.showSection(5);
        });
        capture("build-experiment-added", "table.experiments");

        // settings and the dark theme
        on(() -> s.show(Studio.SETTINGS));
        capture("settings", "settings.light", "settings.url", "settings.autostart", "settings.heap",
                "settings.output", "settings.save");
        on(() -> {
            Ui.switchTheme(true, null);
            SwingUtilities.updateComponentTreeUI(s.root);
            s.show(Studio.BUILD);
            s.scenario.showSection(2);
        });
        capture("dark-build");
        on(() -> s.show(Studio.REPORT));
        capture("dark-report");
        on(() -> {
            Ui.switchTheme(false, null);
            SwingUtilities.updateComponentTreeUI(s.root);
        });
    }

    // ----------------------------------------------------------------------------------------- driving
    private void on(Runnable r) throws Exception {
        SwingUtilities.invokeAndWait(r);
        Thread.sleep(150);
    }

    private <T> T call(Callable<T> c) throws Exception {
        AtomicReference<T> out = new AtomicReference<>();
        AtomicReference<Exception> err = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                out.set(c.call());
            } catch (Exception e) {
                err.set(e);
            }
        });
        if (err.get() != null) {
            throw err.get();
        }
        return out.get();
    }

    private void check(String what, BooleanSupplier ok) throws Exception {
        if (!call(ok::getAsBoolean)) {
            throw new IllegalStateException("check failed: " + what);
        }
        log.add("OK " + what);
    }

    private void waitFor(String what, BooleanSupplier ok, int seconds) throws Exception {
        long end = System.nanoTime() + seconds * 1_000_000_000L;
        while (System.nanoTime() < end) {
            if (call(ok::getAsBoolean)) {
                log.add("OK " + what);
                return;
            }
            Thread.sleep(250);
        }
        throw new IllegalStateException("timed out after " + seconds + " s: " + what);
    }

    // ----------------------------------------------------------------------------------------- screenshots
    /** Saves the window as {@code NN-name.png}, with a numbered callout on each named control. */
    private void capture(String name, String... callouts) throws Exception {
        Thread.sleep(300);
        File f = new File(dir, String.format("%02d-%s.png", ++shot, name));
        SwingUtilities.invokeAndWait(() -> {
            JPanel root = s.root;
            Studio.layout(root);
            BufferedImage img = new BufferedImage(root.getWidth(), root.getHeight(), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            root.printAll(g);
            for (int i = 0; i < callouts.length; i++) {
                Rectangle r = visibleBounds(root, callouts[i]);
                if (r != null) {
                    mark(g, r, i + 1, img.getWidth(), img.getHeight());
                }
            }
            g.dispose();
            try {
                javax.imageio.ImageIO.write(img, "png", f);
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
        log.add("SHOT " + f.getName());
    }

    static Component find(Container c, String name) {
        for (Component k : c.getComponents()) {
            if (name.equals(k.getName()) && visible(k)) {
                return k;
            }
            if (k instanceof Container kc) {
                Component f = find(kc, name);
                if (f != null) {
                    return f;
                }
            }
        }
        return null;
    }

    private static boolean visible(Component c) {
        for (Component p = c; p != null; p = p.getParent()) {
            if (!p.isVisible()) {
                return false;
            }
        }
        return true;
    }

    /** @return the part of the control that is on screen, in window coordinates, or null */
    private static Rectangle visibleBounds(JPanel root, String name) {
        Component c = find(root, name);
        if (c == null || c.getWidth() == 0) {
            return null;
        }
        Rectangle r = SwingUtilities.convertRectangle(c.getParent(), c.getBounds(), root);
        for (Component p = c.getParent(); p != null && p != root; p = p.getParent()) {
            if (p instanceof JViewport v) {
                Rectangle view = SwingUtilities.convertRectangle(v.getParent(), v.getBounds(), root);
                r = r.intersection(view);
            }
        }
        r = r.intersection(new Rectangle(0, 0, root.getWidth(), root.getHeight()));
        return r.isEmpty() ? null : r;
    }

    private static void mark(Graphics2D g, Rectangle r, int n, int w, int h) {
        g.setColor(Ui.ACCENT);
        g.setStroke(new BasicStroke(2.2f));
        g.drawRoundRect(r.x - 3, r.y - 3, r.width + 6, r.height + 6, 8, 8);
        int d = 22;
        int x = Math.max(2, Math.min(w - d - 2, r.x - 3 - d / 2));
        int y = Math.max(2, Math.min(h - d - 2, r.y - 3 - d / 2));
        g.fillOval(x, y, d, d);
        g.setColor(Color.WHITE);
        g.setFont(Ui.font(12.5f, true).deriveFont(Font.BOLD));
        String t = Integer.toString(n);
        int tw = g.getFontMetrics().stringWidth(t);
        g.drawString(t, x + (d - tw) / 2, y + d / 2 + 5);
    }
}
