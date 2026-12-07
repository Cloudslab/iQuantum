/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.gui;

import org.iquantum.report.RunRecord;
import org.iquantum.report.ScenarioLoader;
import org.iquantum.report.ScenarioRunner;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The lab: one experiment at a time (BB84, E91, teleportation, superdense coding, swapping, authentication, PUF,
 * quantum money, error-correction rates, surface-code plans, Bell tests on twins), with every parameter as a field.
 */
final class LabPanel extends JPanel {

    static final Map<String, String> TITLES = new LinkedHashMap<>();

    static {
        TITLES.put("bb84", "BB84 key distribution");
        TITLES.put("e91", "E91 with a Bell test");
        TITLES.put("teleportation", "Teleportation");
        TITLES.put("superdense", "Superdense coding");
        TITLES.put("swapping", "Entanglement swapping");
        TITLES.put("authentication", "Entity authentication");
        TITLES.put("puf", "Quantum-readout PUF");
        TITLES.put("money", "Wiesner quantum money");
        TITLES.put("qec", "Error-correction rates");
        TITLES.put("plan", "Surface-code resource plan");
        TITLES.put("twin_chsh", "Bell test on a QPUTwin twin");
    }

    private final Studio studio;
    private final Map<String, List<ScenarioLoader.Param>> spec = ScenarioLoader.experimentParameters();
    private final JList<String> types = new JList<>(TITLES.keySet().stream().filter(spec::containsKey)
            .toArray(String[]::new));
    private final JPanel form = new JPanel(new GridBagLayout());
    private final Map<String, JComponent> fields = new LinkedHashMap<>();
    private final JTextField seed = new JTextField("42", 8);
    private final DefaultTableModel metrics = new DefaultTableModel(new String[]{"Quantity", "Value", "Note"}, 0) {
        @Override
        public boolean isCellEditable(int r, int c) {
            return false;
        }
    };
    private final JLabel verdict = new JLabel(" ");
    private final Charts.Lines chart = new Charts.Lines();
    private final JButton run = Ui.primary("Run experiment", "play-filled-alt");

    LabPanel(Studio studio) {
        super(new BorderLayout());
        this.studio = studio;
        types.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        types.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object v, int i, boolean s, boolean f) {
                JLabel l = (JLabel) super.getListCellRendererComponent(list, TITLES.get((String) v), i, s, f);
                l.setBorder(Ui.pad(6, 10));
                return l;
            }
        });
        types.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                buildForm();
            }
        });
        JButton add = Ui.button("Add to scenario", "add");
        add.setName("lab.add");
        run.setName("lab.run");
        types.setName("lab.types");
        form.setName("lab.form");
        verdict.setName("lab.verdict");
        chart.setName("lab.chart");
        seed.setName("lab.seed");
        add.addActionListener(e -> addToScenario());
        run.addActionListener(e -> runExperiment());
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        bar.add(new JLabel("Seed"));
        bar.add(seed);
        bar.add(add);
        bar.add(run);

        JScrollPane ls = new JScrollPane(types);
        ls.setBorder(BorderFactory.createLineBorder(Ui.RULE));
        form.setBorder(Ui.pad(4, 4));
        JPanel formWrap = new JPanel(new BorderLayout());
        formWrap.add(form, BorderLayout.NORTH);
        JScrollPane fs = new JScrollPane(formWrap);
        fs.setBorder(BorderFactory.createEmptyBorder());
        JTable table = new JTable(metrics);
        table.setName("lab.metrics");
        table.getColumnModel().getColumn(0).setPreferredWidth(200);
        table.getColumnModel().getColumn(1).setPreferredWidth(160);
        JPanel result = new JPanel(new BorderLayout(0, 8));
        verdict.setFont(Ui.font(14, true));
        result.add(verdict, BorderLayout.NORTH);
        JSplitPane rs = new JSplitPane(JSplitPane.VERTICAL_SPLIT, Ui.tableScroll(table), chart);
        rs.setDividerLocation(260);
        rs.setBorder(BorderFactory.createEmptyBorder());
        result.add(rs, BorderLayout.CENTER);
        JSplitPane right = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, Ui.group("Parameters", fs),
                Ui.group("Result", result));
        right.setDividerLocation(400);
        right.setBorder(BorderFactory.createEmptyBorder());
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, ls, right);
        split.setDividerLocation(230);
        split.setBorder(BorderFactory.createEmptyBorder());
        add(Ui.screen("Lab", "Run one protocol, security or error-correction experiment with the same engines as a "
                + "scenario, then add it to the scenario you are building.", bar, split), BorderLayout.CENTER);
        types.setSelectedIndex(0);
    }

    private void buildForm() {
        form.removeAll();
        fields.clear();
        String type = types.getSelectedValue();
        if (type == null) {
            return;
        }
        int row = 0;
        for (ScenarioLoader.Param p : spec.get(type)) {
            GridBagConstraints c = new GridBagConstraints();
            c.gridy = row++;
            c.insets = new Insets(5, 0, 5, 12);
            c.anchor = GridBagConstraints.WEST;
            JLabel l = new JLabel(p.key().replace('_', ' '));
            l.setFont(Ui.font(13, true));
            form.add(l, c);
            JComponent f;
            if (!p.choices().isEmpty()) {
                JComboBox<String> box = new JComboBox<>(p.choices().toArray(String[]::new));
                box.setSelectedItem(String.valueOf(p.defaultValue()));
                f = box;
            } else if (p.kind().equals("bool")) {
                JCheckBox b = new JCheckBox();
                b.setSelected(Boolean.TRUE.equals(p.defaultValue()));
                f = b;
            } else {
                f = new JTextField(text(p.defaultValue()), 16);
            }
            fields.put(p.key(), f);
            c.gridx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            c.weightx = 1;
            form.add(f, c);
            c.gridx = 2;
            c.weightx = 0;
            JLabel hint = new JLabel(hint(p.kind()));
            hint.setForeground(Ui.muted());
            form.add(hint, c);
        }
        form.revalidate();
        form.repaint();
    }

    private static String text(Object v) {
        if (v == null) {
            return "";
        }
        if (v instanceof List<?> list) {
            List<String> out = new ArrayList<>();
            list.forEach(x -> out.add(text(x)));
            return "[" + String.join(", ", out) + "]";
        }
        if (v instanceof Double d && d == Math.rint(d) && Math.abs(d) < 1e15) {
            return Long.toString(d.longValue());
        }
        return String.valueOf(v);
    }

    private static String hint(String kind) {
        return switch (kind) {
            case "unit" -> "0 to 1";
            case "int" -> "whole number";
            case "pos" -> "> 0";
            case "num" -> "≥ 0";
            case "list" -> "[a, b, …]";
            case "text" -> "text";
            default -> "";
        };
    }

    /** @return the experiment's parameters as key=value text (only those that differ from the defaults) */
    private String parameters() {
        List<String> out = new ArrayList<>();
        for (ScenarioLoader.Param p : spec.get(types.getSelectedValue())) {
            String v = value(fields.get(p.key()));
            if (!v.isBlank() && !v.equals(text(p.defaultValue()))) {
                out.add(p.key() + "=" + v);
            }
        }
        return String.join(", ", out);
    }

    private static String value(JComponent c) {
        if (c instanceof JComboBox<?> b) {
            return String.valueOf(b.getSelectedItem());
        }
        if (c instanceof JCheckBox b) {
            return Boolean.toString(b.isSelected());
        }
        return ((JTextField) c).getText().trim();
    }

    private void runExperiment() {
        String type = types.getSelectedValue();
        Map<String, String> row = new LinkedHashMap<>();
        row.put("type", type);
        row.put("name", TITLES.get(type));
        row.put("parameters", parameters());
        ScenarioModel m = new ScenarioModel();
        m.name = "Lab";
        m.seed = seed.getText();
        m.rows(ScenarioModel.EXPERIMENTS).add(row);
        String yaml = m.toYaml();
        run.setEnabled(false);
        verdict.setForeground(Ui.fg());
        verdict.setText("Running…");
        metrics.setRowCount(0);
        chart.set(List.of(), false, "", "");
        new SwingWorker<RunRecord.ExperimentResult, Void>() {
            @Override
            protected RunRecord.ExperimentResult doInBackground() {
                return ScenarioRunner.run(ScenarioLoader.parse(yaml)).experiments().get(0);
            }

            @Override
            protected void done() {
                run.setEnabled(true);
                try {
                    RunRecord.ExperimentResult r = get();
                    for (String[] mtr : r.metrics()) {
                        metrics.addRow(mtr);
                    }
                    verdict.setText(r.verdict());
                    List<Charts.Lines.Series> s = new ArrayList<>();
                    for (RunRecord.Series x : r.series()) {
                        s.add(new Charts.Lines.Series(x.label(), x.x(), x.y()));
                    }
                    chart.set(s, r.logY(), r.xLabel(), r.yLabel());
                } catch (Exception e) {
                    Throwable c = e.getCause() != null ? e.getCause() : e;
                    verdict.setForeground(Ui.ACCENT);
                    verdict.setText(c.getMessage());
                }
            }
        }.execute();
    }

    /** @return whether an experiment is running */
    boolean busy() {
        return !run.isEnabled();
    }

    /** @return the conclusion line */
    String verdictText() {
        return verdict.getText();
    }

    /** @return rows of the result table */
    int metricRows() {
        return metrics.getRowCount();
    }

    /** Sets one parameter field (used by the tour and tests). */
    void setParameter(String key, String value) {
        JComponent c = fields.get(key);
        if (c instanceof JTextField t) {
            t.setText(value);
        } else if (c instanceof JComboBox<?> b) {
            b.setSelectedItem(value);
        } else if (c instanceof JCheckBox b) {
            b.setSelected(Boolean.parseBoolean(value));
        }
    }

    /** Presses Run experiment. */
    void runNow() {
        runExperiment();
    }

    /** @return whether the last run ended in an error */
    boolean failed() {
        return Ui.ACCENT.equals(verdict.getForeground());
    }

    /** Presses Add to scenario. */
    void addToScenarioNow() {
        addToScenario();
    }

    /** Selects an experiment and runs it (used by the snapshot mode). */
    void select(String type, boolean go) {
        types.setSelectedValue(type, true);
        if (go) {
            runExperiment();
        }
    }

    private void addToScenario() {
        String type = types.getSelectedValue();
        studio.scenario().addExperiment(type, TITLES.get(type), parameters());
        studio.toast("Added \"" + TITLES.get(type) + "\" to the scenario's experiments.");
    }
}
