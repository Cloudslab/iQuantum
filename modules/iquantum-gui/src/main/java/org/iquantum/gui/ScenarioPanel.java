/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.gui;

import org.iquantum.qputwin.QPUTwinService;
import org.iquantum.report.Scenario;
import org.iquantum.report.ScenarioLoader;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.text.JTextComponent;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Step 1: build a scenario in tables or write its YAML, check it, save it and run it. */
final class ScenarioPanel extends JPanel {

    private final Studio studio;
    private ScenarioModel model = new ScenarioModel();
    private File file;
    private final JTextArea yaml = new JTextArea();
    private final JTabbedPane modes = new JTabbedPane();
    private JTabbedPane sections;
    private final JLabel status = new JLabel(" ");
    private final JLabel fileLabel = new JLabel();
    private final List<TableEditor> editors = new ArrayList<>();
    private final List<Runnable> refreshers = new ArrayList<>();
    private boolean yamlEdited;
    private boolean builderEdited;
    private boolean loading;

    ScenarioPanel(Studio studio) {
        super(new BorderLayout());
        this.studio = studio;
        yaml.setFont(Ui.mono(13));
        yaml.setTabSize(2);
        yaml.setBorder(Ui.pad(10, 12));
        onEdit(yaml, () -> yamlEdited = true);
        modes.addTab("Builder", Ui.icon("list-boxes", 16, Ui.fg()), builder());
        modes.addTab("YAML", Ui.icon("code", 16, Ui.fg()), new JScrollPane(yaml));
        modes.addChangeListener(e -> switchedMode());

        JPanel bar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton newB = Ui.button("New", "document-add");
        JButton open = Ui.button("Open…", "folder-open");
        JButton save = Ui.button("Save", "save");
        JButton saveAs = Ui.button("Save as…", null);
        JButton check = Ui.button("Check", "checkmark-outline");
        JButton run = Ui.primary("Run", "play-filled-alt");
        for (JComponent c : new JComponent[]{newB, open, save, saveAs, check, run}) {
            bar.add(c);
        }
        newB.setName("build.new");
        open.setName("build.open");
        save.setName("build.save");
        check.setName("build.check");
        run.setName("build.run");
        modes.setName("build.modes");
        yaml.setName("build.yaml");
        status.setName("build.status");
        newB.addActionListener(e -> newMenu(newB));
        open.addActionListener(e -> chooseAndOpen());
        save.addActionListener(e -> save(false));
        saveAs.addActionListener(e -> save(true));
        check.addActionListener(e -> check());
        run.addActionListener(e -> run());

        JPanel south = new JPanel(new BorderLayout(12, 0));
        south.setOpaque(false);
        status.setFont(Ui.font(12.5f, false));
        fileLabel.setFont(Ui.font(12, false));
        fileLabel.setForeground(Ui.muted());
        south.add(status, BorderLayout.CENTER);
        south.add(fileLabel, BorderLayout.EAST);
        JPanel body = new JPanel(new BorderLayout(0, 10));
        body.setOpaque(false);
        body.add(modes, BorderLayout.CENTER);
        body.add(south, BorderLayout.SOUTH);
        add(Ui.screen("Build a scenario", "Describe the environment in the tables or as YAML. Check it, then run it: "
                + "every run writes a vector PDF report with its data.", bar, body), BorderLayout.CENTER);
        setYaml(model.toYaml());
        updateFileLabel();
    }

    private void onEdit(JTextComponent t, Runnable r) {
        t.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) {
                fire();
            }

            public void removeUpdate(DocumentEvent e) {
                fire();
            }

            public void changedUpdate(DocumentEvent e) {
                fire();
            }

            void fire() {
                if (!loading) {
                    r.run();
                }
            }
        });
    }

    // ----------------------------------------------------------------------------------------- builder
    private JComponent builder() {
        Map<String, List<String>> suggest = new LinkedHashMap<>();
        List<String> devices = new ArrayList<>(ibmDevices());
        devices.addAll(QPUTwinService.TWINS);
        suggest.put("device", devices);
        sections = new JTabbedPane(JTabbedPane.LEFT);
        sections.setName("build.sections");
        sections.addTab("General", Ui.icon("settings", 16, Ui.fg()), scroll(general()));
        sections.addTab("Classical cloud", Ui.icon("data-center", 16, Ui.CLASSICAL),
                scroll(stack(editor(ScenarioModel.DATACENTERS, suggest), editor(ScenarioModel.VMS, suggest),
                        editor(ScenarioModel.CLOUDLETS, suggest))));
        sections.addTab("Quantum cloud", Ui.icon("quantum-qpu", 16, Ui.QUANTUM),
                scroll(stack(editor(ScenarioModel.QNODES, suggest), editor(ScenarioModel.QTASKS, suggest),
                        faults(suggest))));
        sections.addTab("Network", Ui.icon("network-3", 16, Ui.NETWORK),
                scroll(stack(editor(ScenarioModel.NET_NODES, suggest), editor(ScenarioModel.NET_LINKS, suggest),
                        editor(ScenarioModel.NET_REQUESTS, suggest))));
        sections.addTab("QKD links", Ui.icon("password", 16, Ui.QKD), scroll(stack(editor(ScenarioModel.QKD, suggest))));
        sections.addTab("Experiments", Ui.icon("chemistry", 16, Ui.fg()),
                scroll(stack(editor(ScenarioModel.EXPERIMENTS, suggest))));
        return sections;
    }

    private static JScrollPane scroll(JComponent c) {
        JScrollPane sp = new JScrollPane(c);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.getVerticalScrollBar().setUnitIncrement(16);
        return sp;
    }

    private static JPanel stack(JComponent... parts) {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(Ui.pad(14, 18));
        for (int i = 0; i < parts.length; i++) {
            parts[i].setAlignmentX(Component.LEFT_ALIGNMENT);
            p.add(parts[i]);
            if (i + 1 < parts.length) {
                p.add(Box.createVerticalStrut(22));
            }
        }
        p.add(Box.createVerticalGlue());
        return p;
    }

    private TableEditor editor(ScenarioModel.Table t, Map<String, List<String>> suggest) {
        TableEditor e = new TableEditor(t, model.rows(t), suggest);
        e.onChange(() -> builderEdited = true);
        editors.add(e);
        refreshers.add(() -> e.setRows(model.rows(t)));
        return e;
    }

    private JComponent general() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setBorder(Ui.pad(14, 18));
        Form f = new Form(p);
        JTextField name = f.text("Name", "The title of the report.");
        JTextArea desc = new JTextArea(4, 40);
        desc.setLineWrap(true);
        desc.setWrapStyleWord(true);
        f.row("Description", new JScrollPane(desc), "What the scenario studies, shown on the cover.");
        JTextField seed = f.text("Seed", "Every random choice follows from it: the same seed gives the same report.");
        JComboBox<String> workflow = f.choice("Workflow", new String[]{"independent", "pipeline"},
                "Independent: every job starts at time 0. Pipeline: cloudlets, then entanglement, then QTasks.");
        JComboBox<String> placement = f.choice("QTask placement", new String[]{"all_datacenters", "first_datacenter"},
                "Without failures: a seeded lottery over every QNode, or iQuantum's broker (first datacenter only).");
        f.end();
        bindText(name, v -> model.name = v, () -> model.name);
        bindText(desc, v -> model.description = v, () -> model.description);
        bindText(seed, v -> model.seed = v, () -> model.seed);
        bindChoice(workflow, v -> model.workflow = v, () -> model.workflow);
        bindChoice(placement, v -> model.placement = v, () -> model.placement);
        return p;
    }

    private JComponent faults(Map<String, List<String>> suggest) {
        JPanel box = new JPanel(new BorderLayout(0, 8));
        box.setOpaque(false);
        JCheckBox on = new JCheckBox("QNodes fail and recover (QTasks go through the fault-tolerant broker)");
        on.setFont(Ui.font(13, true));
        on.setOpaque(false);
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        Form f = new Form(form);
        Map<String, JComponent> fields = new LinkedHashMap<>();
        fields.put("model", f.choice("Failure model", new String[]{"exponential", "weibull", "none"},
                "None: only the scheduled outages below."));
        fields.put("mtbf_s", f.text("MTBF (s)", "Mean time between failures (Weibull: its scale)."));
        fields.put("mttr_s", f.text("MTTR (s)", "Mean time to repair."));
        fields.put("weibull_shape", f.text("Weibull shape", "Only for the Weibull model."));
        fields.put("horizon_s", f.text("Horizon (s)", "No random failure after this time."));
        fields.put("recovery", f.choice("Recovery", new String[]{"checkpoint", "retry", "none"},
                "Checkpoint keeps finished shots; retry starts over; none fails the QTask."));
        fields.put("retries", f.text("Retries", "Resubmissions allowed per QTask."));
        fields.put("selection", f.choice("QNode selection", new String[]{"least_loaded", "first_fit", "lowest_error",
                "fastest"}, "How the broker picks among the QNodes that are up."));
        f.end();
        fields.forEach((k, c) -> {
            if (c instanceof JTextField t) {
                bindText(t, v -> model.fault.put(k, v), () -> model.fault.get(k));
            } else {
                @SuppressWarnings("unchecked") JComboBox<String> cb = (JComboBox<String>) c;
                bindChoice(cb, v -> model.fault.put(k, v), () -> model.fault.get(k));
            }
        });
        on.addActionListener(e -> {
            model.faults = on.isSelected();
            builderEdited = true;
        });
        refreshers.add(() -> on.setSelected(model.faults));
        box.add(on, BorderLayout.NORTH);
        box.add(form, BorderLayout.CENTER);
        box.add(editor(ScenarioModel.OUTAGES, suggest), BorderLayout.SOUTH);
        JPanel g = Ui.group("Failures and recovery", box);
        g.setName("build.faults");
        return g;
    }

    private void bindText(JTextComponent t, Consumer<String> set, Supplier<String> get) {
        onEdit(t, () -> {
            set.accept(t.getText());
            builderEdited = true;
        });
        refreshers.add(() -> t.setText(get.get()));
        refreshers.get(refreshers.size() - 1).run();
    }

    private void bindChoice(JComboBox<String> c, Consumer<String> set, Supplier<String> get) {
        c.addActionListener(e -> {
            if (!loading && c.getSelectedItem() != null) {
                set.accept(c.getSelectedItem().toString());
                builderEdited = true;
            }
        });
        refreshers.add(() -> c.setSelectedItem(get.get()));
        refreshers.get(refreshers.size() - 1).run();
    }

    /** Label, field and one line of help per row. */
    private static final class Form {
        private final JPanel p;
        private int row;

        Form(JPanel p) {
            this.p = p;
        }

        void row(String label, JComponent field, String help) {
            GridBagConstraints c = new GridBagConstraints();
            c.gridy = row++;
            c.insets = new Insets(5, 0, 5, 14);
            c.anchor = GridBagConstraints.NORTHWEST;
            JLabel l = new JLabel(label);
            l.setFont(Ui.font(13, true));
            p.add(l, c);
            c.gridx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            field.setPreferredSize(new Dimension(320, field.getPreferredSize().height));
            p.add(field, c);
            c.gridx = 2;
            c.weightx = 1;
            p.add(Ui.note(help, 380), c);
        }

        JTextField text(String label, String help) {
            JTextField t = new JTextField(24);
            row(label, t, help);
            return t;
        }

        JComboBox<String> choice(String label, String[] options, String help) {
            JComboBox<String> c = new JComboBox<>(options);
            row(label, c, help);
            return c;
        }

        void end() {
            GridBagConstraints c = new GridBagConstraints();
            c.gridy = row;
            c.weighty = 1;
            p.add(Box.createGlue(), c);
        }
    }

    // ----------------------------------------------------------------------------------------- modes
    private void switchedMode() {
        if (modes.getSelectedIndex() == 1) {
            editors.forEach(TableEditor::commit);
            if (builderEdited) {
                setYaml(model.toYaml());
                builderEdited = false;
            }
        } else if (yamlEdited) {
            try {
                showModel(ScenarioModel.fromYaml(yaml.getText()));
                yamlEdited = false;
            } catch (RuntimeException e) {
                modes.setSelectedIndex(1);
                fail("The YAML cannot be read, so the builder keeps its tables: " + e.getMessage());
            }
        }
    }

    private void setYaml(String text) {
        loading = true;
        yaml.setText(text);
        yaml.setCaretPosition(0);
        loading = false;
        yamlEdited = false;
    }

    private void showModel(ScenarioModel m) {
        loading = true;
        model = m;
        refreshers.forEach(Runnable::run);
        loading = false;
        builderEdited = false;
    }

    /** Shows the builder (false) or the YAML text (true). */
    void showMode(boolean yamlView) {
        modes.setSelectedIndex(yamlView ? 1 : 0);
    }

    /** Shows one section of the builder (0 General, 1 Classical, 2 Quantum, 3 Network, 4 QKD, 5 Experiments). */
    void showSection(int i) {
        showMode(false);
        sections.setSelectedIndex(i);
    }

    /** Replaces the YAML text as if typed (used by the tour and tests). */
    void typeYaml(String text) {
        showMode(true);
        yaml.setText(text);
    }

    /** @return the status line under the editor */
    String statusText() {
        return status.getText();
    }

    /** Adds an experiment from the Lab to this scenario. */
    void addExperiment(String type, String name, String parameters) {
        if (yamlEdited) {
            try {
                showModel(ScenarioModel.fromYaml(yaml.getText()));
            } catch (RuntimeException ignored) {
                // keep the tables as they are
            }
        }
        Map<String, String> row = new LinkedHashMap<>();
        row.put("type", type);
        row.put("name", name);
        row.put("parameters", parameters);
        model.rows(ScenarioModel.EXPERIMENTS).add(row);
        showModel(model);
        builderEdited = true;
        setYaml(model.toYaml());
        builderEdited = false;
    }

    /** @return the scenario as YAML, from whichever view was edited last */
    String text() {
        editors.forEach(TableEditor::commit);
        if (builderEdited) {
            setYaml(model.toYaml());
            builderEdited = false;
        }
        return yaml.getText();
    }

    // ----------------------------------------------------------------------------------------- actions
    private void newMenu(JButton anchor) {
        JPopupMenu m = new JPopupMenu();
        JMenuItem empty = new JMenuItem("Empty scenario");
        empty.addActionListener(e -> {
            file = null;
            showModel(new ScenarioModel());
            setYaml(model.toYaml());
            updateFileLabel();
            ok("A new, empty scenario. Add datacenters, QNodes, links or experiments.");
        });
        m.add(empty);
        File[] templates = new File(ChildProcess.home(), "scenarios").listFiles((d, n) -> n.endsWith(".yaml"));
        if (templates != null) {
            java.util.Arrays.sort(templates);
            m.addSeparator();
            for (File t : templates) {
                JMenuItem it = new JMenuItem("Start from " + t.getName());
                it.addActionListener(e -> {
                    open(t);
                    file = null;
                    updateFileLabel();
                });
                m.add(it);
            }
        }
        m.show(anchor, 0, anchor.getHeight());
    }

    private void chooseAndOpen() {
        JFileChooser fc = new JFileChooser(file != null ? file.getParentFile()
                : new File(ChildProcess.home(), "scenarios"));
        fc.setFileFilter(new FileNameExtensionFilter("Scenario files (YAML, JSON)", "yaml", "yml", "json"));
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            open(fc.getSelectedFile());
        }
    }

    /** Opens a scenario file in both views. */
    void open(File f) {
        try {
            String text = Files.readString(f.toPath());
            file = f;
            setYaml(text);
            try {
                showModel(ScenarioModel.fromYaml(text));
            } catch (RuntimeException e) {
                modes.setSelectedIndex(1);
            }
            Prefs.remember(f);
            updateFileLabel();
            check();
            studio.show(Studio.BUILD);
        } catch (IOException e) {
            fail("Cannot read " + f + ": " + e.getMessage());
        }
    }

    private void save(boolean as) {
        String text = text();
        File target = file;
        if (as || target == null) {
            JFileChooser fc = new JFileChooser(file != null ? file.getParentFile()
                    : new File(ChildProcess.home(), "scenarios"));
            fc.setSelectedFile(new File(slug(model.name) + ".yaml"));
            if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
                return;
            }
            target = fc.getSelectedFile();
            if (!target.getName().contains(".")) {
                target = new File(target.getPath() + ".yaml");
            }
        }
        try {
            Files.writeString(target.toPath(), text);
            file = target;
            Prefs.remember(target);
            updateFileLabel();
            ok("Saved " + target.getName() + ".");
        } catch (IOException e) {
            fail("Cannot save " + target + ": " + e.getMessage());
        }
    }

    /** Checks the scenario with the same loader the simulator uses. */
    Scenario check() {
        try {
            Scenario s = ScenarioLoader.parse(text(), file == null ? null : file.getAbsoluteFile().getParentFile()
                    .toPath());
            ok("Ready to run: " + summary(s) + ".");
            return s;
        } catch (RuntimeException e) {
            fail(e.getMessage());
            return null;
        }
    }

    private void run() {
        Scenario s = check();
        if (s == null) {
            return;
        }
        File target = file;
        try {
            if (target == null) {
                File dir = new File(Prefs.outputDir(), "studio");
                Files.createDirectories(dir.toPath());
                target = new File(dir, slug(s.name()) + ".yaml");
            }
            Files.writeString(target.toPath(), text());
            file = target;
            updateFileLabel();
            Prefs.remember(target);
        } catch (IOException e) {
            fail("Cannot write the scenario before running it: " + e.getMessage());
            return;
        }
        studio.runScenario(target);
    }

    static String summary(Scenario s) {
        List<String> parts = new ArrayList<>();
        if (s.classical() != null) {
            parts.add(s.classical().datacenters().size() + " datacenter(s), "
                    + s.classical().cloudlets().stream().mapToInt(Scenario.CloudletGroup::count).sum() + " cloudlets");
        }
        if (s.quantum() != null) {
            long nodes = s.quantum().datacenters().stream().mapToLong(d -> d.nodes().size()).sum();
            parts.add(nodes + " QNode(s), " + s.quantum().qtasks().stream().mapToInt(Scenario.QTaskGroup::count).sum()
                    + " QTasks" + (s.quantum().faults() != null ? " with failures" : ""));
        }
        if (s.network() != null) {
            parts.add(s.network().nodes().size() + " network nodes");
        }
        if (s.qkd() != null && !s.qkd().isEmpty()) {
            parts.add(s.qkd().size() + " QKD link(s)");
        }
        if (!s.experiments().isEmpty()) {
            parts.add(s.experiments().size() + " experiment(s)");
        }
        if (!s.twins().isEmpty()) {
            parts.add("twins " + String.join(", ", s.twins()));
        }
        return String.join("; ", parts);
    }

    static String slug(String name) {
        String s = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
        return s.isEmpty() ? "scenario" : s;
    }

    private static List<String> ibmDevices() {
        List<String> out = new ArrayList<>();
        File dir = new File(ChildProcess.home(), "dataset/iquantum/IBMQTopologies");
        File[] files = dir.listFiles((d, n) -> n.endsWith(".csv") && n.contains("_calibrations"));
        if (files != null) {
            for (File f : files) {
                String n = f.getName().substring(0, f.getName().indexOf("_calibrations"));
                if (!out.contains(n)) {
                    out.add(n);
                }
            }
        }
        out.sort(null);
        return out;
    }

    private void updateFileLabel() {
        fileLabel.setText(file == null ? "Not saved yet" : file.getAbsolutePath());
    }

    private void ok(String msg) {
        status.setForeground(Ui.OK);
        status.setIcon(Ui.icon("checkmark-filled", 16, Ui.OK));
        status.setText(msg);
    }

    private void fail(String msg) {
        status.setForeground(Ui.ACCENT);
        status.setIcon(Ui.icon("error-filled", 16, Ui.ACCENT));
        status.setText("<html>" + msg.replace("&", "&amp;").replace("<", "&lt;") + "</html>");
    }
}
