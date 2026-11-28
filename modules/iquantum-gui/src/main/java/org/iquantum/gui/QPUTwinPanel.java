/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.gui;

import org.iquantum.qputwin.QPUTwinClient;
import org.iquantum.qputwin.QPUTwinJob;
import org.iquantum.qputwin.QPUTwinResult;
import org.iquantum.qputwin.QPUTwinService;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.util.List;
import java.util.Locale;

/** QPUTwin, the digital twins that come with iQuantum2: status, start and stop, and a circuit runner. */
final class QPUTwinPanel extends JPanel {

    static final String GHZ = """
            OPENQASM 2.0;
            include "qelib1.inc";
            qreg q[3];
            creg c[3];
            h q[0];
            cx q[0],q[1];
            cx q[1],q[2];
            measure q -> c;
            """;

    private final Studio studio;
    private final JLabel status = new JLabel("Checking QPUTwin…");
    private final DefaultTableModel twins = new DefaultTableModel(new String[]{"Twin", "Vendor", "Device",
            "Technology", "Qubits", "Connectivity", "Status"}, 0) {
        @Override
        public boolean isCellEditable(int r, int c) {
            return false;
        }
    };
    private final JComboBox<String> twin = new JComboBox<>(QPUTwinService.TWINS.toArray(String[]::new));
    private final JSpinner shots = new JSpinner(new SpinnerNumberModel(2000, 1, 1_000_000, 100));
    private final JCheckBox ideal = new JCheckBox("Ideal (no noise)");
    private final JTextArea qasm = new JTextArea(GHZ);
    private final Charts.Bars bars = new Charts.Bars();
    private final JLabel resultInfo = new JLabel(" ");
    private final JButton stopB = Ui.button("Stop", "stop-filled-alt");
    private final JButton runB = Ui.primary("Run circuit", "play-filled-alt");

    QPUTwinPanel(Studio studio) {
        super(new BorderLayout());
        this.studio = studio;
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton refresh = Ui.button("Refresh", "renew");
        JButton install = Ui.button("Install", "document-add");
        JButton start = Ui.button("Start bundled QPUTwin", "play-filled-alt");
        bar.add(refresh);
        bar.add(install);
        bar.add(start);
        bar.add(stopB);
        refresh.setName("qputwin.refresh");
        install.setName("qputwin.install");
        start.setName("qputwin.start");
        stopB.setName("qputwin.stop");
        status.setName("qputwin.status");
        twin.setName("qputwin.twin");
        shots.setName("qputwin.shots");
        ideal.setName("qputwin.ideal");
        qasm.setName("qputwin.qasm");
        bars.setName("qputwin.chart");
        runB.setName("qputwin.runcircuit");
        resultInfo.setName("qputwin.result");
        refresh.addActionListener(e -> refresh());
        install.addActionListener(e -> background("Installing QPUTwin's Python environment…", () -> {
            QPUTwinService.install();
            return "QPUTwin is installed in " + QPUTwinService.home() + ".";
        }));
        start.addActionListener(e -> background("Starting QPUTwin (one worker per twin)…", () -> {
            QPUTwinClient c = QPUTwinService.ensure();
            return "QPUTwin runs at " + c.baseUrl() + (QPUTwinService.isManaged() ? ", started by Studio." : ".");
        }));
        stopB.addActionListener(e -> background("Stopping QPUTwin…", () -> {
            QPUTwinService.stop();
            Prefs.applyQPUTwin();
            return "Stopped the QPUTwin that Studio started.";
        }));
        status.setFont(Ui.font(13.5f, true));

        JTable table = new JTable(twins);
        table.setName("qputwin.table");
        JScrollPane ts = Ui.tableScroll(table);
        ts.setBorder(BorderFactory.createLineBorder(Ui.RULE));
        JPanel top = new JPanel(new BorderLayout(0, 8));
        top.add(status, BorderLayout.NORTH);
        top.add(ts, BorderLayout.CENTER);

        qasm.setFont(Ui.mono(12.5f));
        qasm.setBorder(Ui.pad(8, 10));
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        controls.add(new JLabel("Twin"));
        controls.add(twin);
        controls.add(new JLabel("Shots"));
        controls.add(shots);
        controls.add(ideal);
        runB.addActionListener(e -> runCircuit());
        JPanel editor = new JPanel(new BorderLayout(0, 8));
        editor.add(controls, BorderLayout.NORTH);
        JScrollPane qs = new JScrollPane(qasm);
        qs.setBorder(BorderFactory.createLineBorder(Ui.RULE));
        editor.add(qs, BorderLayout.CENTER);
        JPanel go = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        go.add(runB);
        editor.add(go, BorderLayout.SOUTH);
        JPanel chart = new JPanel(new BorderLayout(0, 6));
        chart.add(bars, BorderLayout.CENTER);
        resultInfo.setFont(Ui.font(12.5f, false));
        resultInfo.setForeground(Ui.muted());
        chart.add(resultInfo, BorderLayout.SOUTH);
        JPanel circuit = new JPanel(new GridLayout(1, 2, 16, 0));
        circuit.add(editor);
        circuit.add(chart);
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, top,
                Ui.group("Run an OpenQASM circuit on a twin", circuit));
        split.setDividerLocation(270);
        split.setBorder(BorderFactory.createEmptyBorder());
        add(Ui.screen("QPUTwin digital twins", "Seven calibrated twins of real QPUs come with iQuantum2. They start "
                + "by themselves when a run needs them; here you can start, inspect and try them.", bar, split),
                BorderLayout.CENTER);
        stopB.setEnabled(false);
    }

    interface Job {
        String call() throws Exception;
    }

    private void background(String busy, Job job) {
        status.setForeground(Ui.fg());
        status.setIcon(Ui.icon("time", 16, Ui.fg()));
        status.setText(busy);
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws Exception {
                return job.call();
            }

            @Override
            protected void done() {
                try {
                    studio.toast(get());
                } catch (Exception e) {
                    Throwable c = e.getCause() != null ? e.getCause() : e;
                    studio.toast(c.getMessage());
                }
                refresh();
            }
        }.execute();
    }

    /** Reads the state of the QPUTwin in use (QPUTWIN_URL, or the one Studio started). */
    void refresh() {
        new SwingWorker<List<Object[]>, Void>() {
            private String url;
            private boolean up;

            @Override
            protected List<Object[]> doInBackground() {
                QPUTwinClient c = QPUTwinClient.fromEnvironment();
                url = c.baseUrl();
                up = c.isAvailable();
                if (!up) {
                    return List.of();
                }
                return c.listBackends().stream().map(b -> new Object[]{b.id(), b.vendor(), b.name(), b.technology(),
                        b.numQubits(), b.connectivity(), b.online() ? "online" : "offline"}).toList();
            }

            @Override
            protected void done() {
                try {
                    List<Object[]> rows = get();
                    twins.setRowCount(0);
                    rows.forEach(twins::addRow);
                    long online = rows.stream().filter(r -> "online".equals(r[6])).count();
                    if (up) {
                        status.setForeground(Ui.OK);
                        status.setIcon(Ui.icon("checkmark-filled", 16, Ui.OK));
                        status.setText("QPUTwin at " + url + ": " + online + " of " + rows.size() + " twins online"
                                + (QPUTwinService.isManaged() ? " (started by Studio)" : ""));
                    } else {
                        status.setForeground(Ui.muted());
                        status.setIcon(Ui.icon("information", 16, Ui.muted()));
                        status.setText("No QPUTwin at " + url + ". It starts by itself when a run needs it, or "
                                + "press Start.");
                    }
                    stopB.setEnabled(QPUTwinService.isManaged());
                    studio.qputwinStatus(up ? "QPUTwin: " + online + " twins online" : "QPUTwin starts on demand");
                } catch (Exception ignored) {
                    // keep the last state
                }
            }
        }.execute();
    }

    /** @return twins listed in the table */
    int twinRows() {
        return twins.getRowCount();
    }

    /** @return whether a circuit is running */
    boolean busy() {
        return !runB.isEnabled();
    }

    /** @return the line under the chart */
    String resultText() {
        return resultInfo.getText();
    }

    /** @return whether the chart shows counts */
    boolean hasCounts() {
        return bars.hasData();
    }

    /** Runs the circuit in the editor (used by the snapshot mode). */
    void runNow(String id) {
        twin.setSelectedItem(id);
        runCircuit();
    }

    private void runCircuit() {
        String id = (String) twin.getSelectedItem();
        int n = (Integer) shots.getValue();
        String program = qasm.getText();
        boolean noiseless = ideal.isSelected();
        runB.setEnabled(false);
        resultInfo.setText("Running on " + id + "…");
        new SwingWorker<QPUTwinResult, Void>() {
            @Override
            protected QPUTwinResult doInBackground() {
                QPUTwinClient c = QPUTwinService.ensure(List.of(id));
                QPUTwinJob job = QPUTwinJob.of(id, program).shots(n).seed(7);
                return c.run(noiseless ? job.ideal() : job);
            }

            @Override
            protected void done() {
                runB.setEnabled(true);
                try {
                    QPUTwinResult r = get();
                    bars.set(r.counts(), "Measured probabilities on " + id + " (" + r.shots() + " shots)");
                    resultInfo.setText(String.format(Locale.ROOT, "Most frequent %s · native depth %d · %d two-qubit "
                                    + "gates · estimated hardware time %.3g s · round trip %.0f ms", r.mostFrequent(),
                            r.nativeDepth(), r.nativeTwoQubitGates(), r.estimatedJobSeconds(), r.roundtripMillis()));
                    refresh();
                } catch (Exception e) {
                    Throwable c = e.getCause() != null ? e.getCause() : e;
                    resultInfo.setText("The twin did not run the circuit: " + c.getMessage());
                }
            }
        }.execute();
    }
}
