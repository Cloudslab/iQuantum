/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.gui;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

/** Step 2: runs a scenario in a JVM of its own and follows its progress. */
final class RunPanel extends JPanel {

    private final Studio studio;
    private final JTextArea console = Ui.console();
    private final JLabel what = new JLabel("No run yet. Build a scenario and press Run, or open one from Home.");
    private final JLabel clock = new JLabel(" ");
    private final JProgressBar progress = new JProgressBar();
    private final JButton stop = Ui.button("Stop", "stop-filled-alt");
    private final JButton report = Ui.primary("Open report", "document-pdf");
    private ChildProcess child;
    private File out;
    private long started;
    private boolean stopped;
    private final Timer ticker;

    RunPanel(Studio studio) {
        super(new BorderLayout());
        this.studio = studio;
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        bar.add(stop);
        bar.add(report);
        stop.setEnabled(false);
        report.setEnabled(false);
        stop.setName("run.stop");
        report.setName("run.report");
        what.setName("run.status");
        console.setName("run.console");
        progress.setName("run.progress");
        stop.addActionListener(e -> stop());
        report.addActionListener(e -> studio.openReport(out));
        what.setFont(Ui.font(13.5f, true));
        clock.setFont(Ui.font(12.5f, false));
        clock.setForeground(Ui.muted());
        JPanel head = new JPanel(new BorderLayout(12, 6));
        head.setOpaque(false);
        head.add(what, BorderLayout.CENTER);
        head.add(clock, BorderLayout.EAST);
        head.add(progress, BorderLayout.SOUTH);
        progress.setVisible(false);
        JScrollPane sp = new JScrollPane(console);
        sp.setBorder(BorderFactory.createLineBorder(Ui.RULE));
        JPanel body = new JPanel(new BorderLayout(0, 12));
        body.setOpaque(false);
        body.add(head, BorderLayout.NORTH);
        body.add(sp, BorderLayout.CENTER);
        add(Ui.screen("Run", "Each run starts a fresh simulation in its own process, so you can stop it at any time. "
                + "QPUTwin starts by itself when the scenario uses twins.", bar, body), BorderLayout.CENTER);
        ticker = new Timer(500, e -> clock.setText(String.format(Locale.ROOT, "%.1f s",
                (System.nanoTime() - started) / 1e9)));
    }

    boolean running() {
        return child != null && child.alive();
    }

    /** Runs a scenario file and writes its report to the output folder. */
    void run(File scenario) {
        if (running()) {
            studio.toast("A run is still going. Stop it first.");
            return;
        }
        String stem = scenario.getName().replaceFirst("\\.(ya?ml|json)$", "");
        out = new File(Prefs.outputDir(), stem);
        console.setText("");
        report.setEnabled(false);
        stopped = false;
        what.setForeground(Ui.fg());
        what.setIcon(Ui.icon("play-filled-alt", 16, Ui.fg()));
        what.setText("Running " + scenario.getName() + " into " + out.getAbsolutePath());
        List<String> cmd = ChildProcess.command("org.iquantum.report.Simulate",
                List.of(scenario.getAbsolutePath(), "--out", out.getAbsolutePath()));
        Ui.append(console, "$ simulate " + scenario.getAbsolutePath() + " --out " + out.getAbsolutePath());
        try {
            started = System.nanoTime();
            child = ChildProcess.start(cmd, ChildProcess.home(), line -> Ui.append(console, line),
                    code -> SwingUtilities.invokeLater(() -> finished(code)));
            stop.setEnabled(true);
            progress.setIndeterminate(true);
            progress.setVisible(true);
            ticker.start();
        } catch (IOException e) {
            failed("Could not start the run: " + e.getMessage());
        }
    }

    private void finished(int code) {
        ticker.stop();
        progress.setVisible(false);
        stop.setEnabled(false);
        clock.setText(String.format(Locale.ROOT, "%.1f s", (System.nanoTime() - started) / 1e9));
        if (code == 0 && new File(out, "summary.json").isFile()) {
            what.setForeground(Ui.OK);
            what.setIcon(Ui.icon("checkmark-filled", 16, Ui.OK));
            what.setText("Finished. The report is in " + out.getAbsolutePath());
            report.setEnabled(true);
            studio.openReport(out);
        } else {
            failed(stopped ? "Stopped." : "The run ended with code " + code + ". The console shows why.");
        }
    }

    private void failed(String msg) {
        what.setForeground(Ui.ACCENT);
        what.setIcon(Ui.icon("error-filled", 16, Ui.ACCENT));
        what.setText(msg);
    }

    /** @return the status line of the run */
    String statusText() {
        return what.getText();
    }

    /** @return everything the run printed */
    String consoleText() {
        return console.getText();
    }

    void stop() {
        if (child != null) {
            stopped = true;
            child.stop();
        }
    }
}
