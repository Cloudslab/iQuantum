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
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Every CloudSim 7, iQuantum and iQuantum2 example, grouped by package, run in a JVM of its own. */
final class ExamplesPanel extends JPanel {

    private static final String LAUNCHER = "org.iquantum.examples.IQuantumLauncher";
    private final List<String> all = examples();
    private final DefaultTreeModel model = new DefaultTreeModel(new DefaultMutableTreeNode("Examples"));
    private final JTree tree = new JTree(model);
    private final JTextField search = new JTextField(18);
    private final JTextField args = new JTextField(18);
    private final JLabel selected = new JLabel("Choose an example on the left.");
    private final JTextArea console = Ui.console();
    private final JButton run = Ui.primary("Run example", "play-filled-alt");
    private final JButton stop = Ui.button("Stop", "stop-filled-alt");
    private ChildProcess child;

    ExamplesPanel() {
        super(new BorderLayout());
        search.putClientProperty("JTextField.placeholderText", "Search, for example qkd or network");
        args.putClientProperty("JTextField.placeholderText", "Arguments (optional)");
        search.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) {
                fill();
            }

            public void removeUpdate(DocumentEvent e) {
                fill();
            }

            public void changedUpdate(DocumentEvent e) {
                fill();
            }
        });
        search.setName("examples.search");
        args.setName("examples.args");
        tree.setName("examples.tree");
        run.setName("examples.run");
        stop.setName("examples.stop");
        console.setName("examples.console");
        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        tree.addTreeSelectionListener(e -> {
            String c = selectedClass();
            selected.setText(c == null ? "Choose an example on the left." : c);
            run.setEnabled(c != null && (child == null || !child.alive()));
        });
        fill();
        JPanel left = new JPanel(new BorderLayout(0, 8));
        left.add(search, BorderLayout.NORTH);
        JScrollPane ts = new JScrollPane(tree);
        ts.setBorder(BorderFactory.createLineBorder(Ui.RULE));
        left.add(ts, BorderLayout.CENTER);
        left.add(Ui.note(all.isEmpty() ? "Examples are available when Studio runs from the iQuantum2 jar."
                : all.size() + " examples. QPUTwin examples start the bundled QPUTwin by themselves.", 290),
                BorderLayout.SOUTH);

        JPanel right = new JPanel(new BorderLayout(0, 8));
        JPanel top = new JPanel(new BorderLayout(8, 0));
        selected.setFont(Ui.font(13.5f, true));
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.add(args);
        actions.add(stop);
        actions.add(run);
        top.add(selected, BorderLayout.CENTER);
        top.add(actions, BorderLayout.EAST);
        right.add(top, BorderLayout.NORTH);
        JScrollPane cs = new JScrollPane(console);
        cs.setBorder(BorderFactory.createLineBorder(Ui.RULE));
        right.add(cs, BorderLayout.CENTER);
        run.setEnabled(false);
        stop.setEnabled(false);
        run.addActionListener(e -> start());
        stop.addActionListener(e -> {
            if (child != null) {
                child.stop();
            }
        });
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        split.setDividerLocation(320);
        split.setBorder(BorderFactory.createEmptyBorder());
        add(Ui.screen("Examples", "Run any example of CloudSim 7, iQuantum and iQuantum2 and read its output.", null,
                split), BorderLayout.CENTER);
    }

    /** Searches for an example, selects the first match and runs it (used by the tour and tests). */
    boolean runFirst(String query) {
        search.setText(query);
        for (int i = 0; i < tree.getRowCount(); i++) {
            tree.setSelectionRow(i);
            if (selectedClass() != null) {
                start();
                return true;
            }
        }
        return false;
    }

    /** @return whether an example is running */
    boolean busy() {
        return child != null && child.alive();
    }

    /** @return the example's output */
    String consoleText() {
        return console.getText();
    }

    /** @return how many examples are listed */
    int count() {
        return all.size();
    }

    @SuppressWarnings("unchecked")
    static List<String> examples() {
        try {
            return (List<String>) Class.forName(LAUNCHER).getMethod("examples").invoke(null);
        } catch (ReflectiveOperationException | LinkageError e) {
            return List.of();
        }
    }

    private void fill() {
        String q = search.getText().trim().toLowerCase(Locale.ROOT);
        DefaultMutableTreeNode root = new DefaultMutableTreeNode("Examples");
        Map<String, DefaultMutableTreeNode> groups = new LinkedHashMap<>();
        for (String c : all) {
            if (!q.isEmpty() && !c.toLowerCase(Locale.ROOT).contains(q)) {
                continue;
            }
            String pkg = c.substring(0, c.lastIndexOf('.'));
            String group = pkg.replace("org.cloudbus.cloudsim.examples", "CloudSim")
                    .replace("org.iquantum.examples", "iQuantum2");
            groups.computeIfAbsent(group, g -> {
                DefaultMutableTreeNode n = new DefaultMutableTreeNode(g);
                root.add(n);
                return n;
            }).add(new DefaultMutableTreeNode(new Entry(c)));
        }
        model.setRoot(root);
        if (!q.isEmpty()) {
            for (int i = 0; i < tree.getRowCount(); i++) {
                tree.expandRow(i);
            }
        }
    }

    private record Entry(String className) {
        @Override
        public String toString() {
            return className.substring(className.lastIndexOf('.') + 1);
        }
    }

    private String selectedClass() {
        TreePath p = tree.getSelectionPath();
        if (p == null) {
            return null;
        }
        Object u = ((DefaultMutableTreeNode) p.getLastPathComponent()).getUserObject();
        return u instanceof Entry e ? e.className() : null;
    }

    private void start() {
        String c = selectedClass();
        if (c == null || child != null && child.alive()) {
            return;
        }
        List<String> a = new ArrayList<>(List.of("run", c));
        if (!args.getText().isBlank()) {
            a.addAll(Arrays.asList(args.getText().trim().split("\\s+")));
        }
        console.setText("");
        Ui.append(console, "$ run " + c + (args.getText().isBlank() ? "" : " " + args.getText().trim()));
        try {
            child = ChildProcess.start(ChildProcess.command(LAUNCHER, a), ChildProcess.home(),
                    line -> Ui.append(console, line), code -> SwingUtilities.invokeLater(() -> {
                        Ui.append(console, "[finished with code " + code + "]");
                        stop.setEnabled(false);
                        run.setEnabled(true);
                    }));
            stop.setEnabled(true);
            run.setEnabled(false);
        } catch (IOException e) {
            Ui.append(console, "Cannot start: " + e.getMessage());
        }
    }
}
