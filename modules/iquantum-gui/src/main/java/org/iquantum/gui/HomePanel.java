/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.gui;

import org.iquantum.qputwin.QPUTwinService;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Where Studio opens: the three steps, the ready-made scenarios, recent files and what is installed. */
final class HomePanel extends JPanel {

    private final Studio studio;
    private final JPanel recent = new JPanel();
    private final JLabel checks = new JLabel();

    HomePanel(Studio studio) {
        super(new BorderLayout());
        this.studio = studio;
        JPanel col = new JPanel();
        col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
        col.setBorder(Ui.pad(28, 32));

        JLabel title = new JLabel("iQuantum2 Studio");
        title.setFont(Ui.font(30, true));
        title.setForeground(Ui.fg());
        JLabel intro = Ui.paragraph("Simulate quantum clouds, networks and secure links on one clock: classical "
                + "datacenters, calibrated QPUs and QPUTwin digital twins that fail and recover, repeater networks, "
                + "QKD links under attack, and protocol, security and error-correction experiments. Every run "
                + "gives you a vector PDF report and the raw data.", 760);
        col.add(left(title));
        col.add(Box.createVerticalStrut(8));
        col.add(left(intro));
        col.add(Box.createVerticalStrut(26));

        JPanel steps = new JPanel(new GridLayout(1, 3, 16, 0));
        steps.setOpaque(false);
        steps.setName("home.steps");
        steps.add(step(1, "Build", "Describe datacenters, QPUs, twins, links and experiments in tables or YAML.",
                "New scenario", () -> studio.show(Studio.BUILD)));
        steps.add(step(2, "Run", "The simulation runs in its own process; QPUTwin starts when twins are used.",
                "Open the run console", () -> studio.show(Studio.RUN)));
        steps.add(step(3, "Read the report", "Architecture, timeline, reliability, experiments and every number.",
                "Open a report", () -> studio.show(Studio.REPORT)));
        steps.setMaximumSize(new Dimension(1100, 170));
        col.add(left(steps));
        col.add(Box.createVerticalStrut(30));

        JPanel lower = new JPanel(new GridLayout(1, 2, 28, 0));
        lower.setOpaque(false);
        JPanel ready = Ui.group("Ready-made scenarios", templates());
        ready.setName("home.templates");
        lower.add(ready);
        recent.setLayout(new BoxLayout(recent, BoxLayout.Y_AXIS));
        recent.setOpaque(false);
        JPanel right = new JPanel(new BorderLayout(0, 20));
        right.setOpaque(false);
        JPanel recentGroup = Ui.group("Recent scenarios", recent);
        recentGroup.setName("home.recent");
        right.add(recentGroup, BorderLayout.NORTH);
        checks.setFont(Ui.font(12.5f, false));
        checks.setVerticalAlignment(JLabel.TOP);
        JPanel install = Ui.group("This installation", checks);
        install.setName("home.install");
        right.add(install, BorderLayout.CENTER);
        lower.add(right);
        lower.setMaximumSize(new Dimension(1100, 520));
        col.add(left(lower));
        col.add(Box.createVerticalGlue());
        JScrollPane sp = new JScrollPane(col);
        sp.setBorder(BorderFactory.createEmptyBorder());
        sp.getVerticalScrollBar().setUnitIncrement(16);
        sp.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        add(sp, BorderLayout.CENTER);
        refresh();
    }

    private static JComponent left(JComponent c) {
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        return c;
    }

    /** A step of the workflow: the steps are a real sequence, so they carry their number. */
    private JComponent step(int n, String title, String text, String action, Runnable go) {
        JPanel p = new JPanel(new BorderLayout(0, 8));
        p.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(3, 0, 0, 0,
                n == 1 ? Ui.ACCENT : Ui.RULE), Ui.pad(14, 2)));
        p.setOpaque(false);
        JLabel h = new JLabel(n + "  " + title);
        h.setFont(Ui.font(17, true));
        h.setForeground(Ui.fg());
        p.add(h, BorderLayout.NORTH);
        p.add(Ui.paragraph(text, 250), BorderLayout.CENTER);
        JButton b = Ui.button(action, null);
        b.addActionListener(e -> go.run());
        JPanel bp = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        bp.setOpaque(false);
        bp.add(b);
        p.add(bp, BorderLayout.SOUTH);
        return p;
    }

    private JComponent templates() {
        JPanel list = new JPanel();
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        list.setOpaque(false);
        File[] files = new File(ChildProcess.home(), "scenarios").listFiles((d, n) -> n.endsWith(".yaml"));
        if (files == null || files.length == 0) {
            list.add(Ui.note("No scenarios/ folder next to Studio. Use New in Build to start one."));
            return list;
        }
        Arrays.sort(files);
        Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
        for (File f : files) {
            String name = f.getName();
            String desc = "";
            try {
                Object o = yaml.load(Files.readString(f.toPath()));
                if (o instanceof Map<?, ?> m) {
                    name = String.valueOf(m.get("name") == null ? name : m.get("name"));
                    desc = m.get("description") == null ? "" : String.valueOf(m.get("description"));
                }
            } catch (Exception ignored) {
                // show the file name only
            }
            list.add(link(name, desc.length() > 150 ? desc.substring(0, 147) + "…" : desc, f));
            list.add(Box.createVerticalStrut(10));
        }
        return list;
    }

    private JComponent link(String name, String desc, File f) {
        JPanel p = new JPanel(new BorderLayout(0, 2));
        p.setOpaque(false);
        JLabel t = new JLabel(name, Ui.icon("document-add", 16, Ui.QUANTUM), JLabel.LEFT);
        t.setFont(Ui.font(13.5f, true));
        t.setForeground(Ui.fg());
        p.add(t, BorderLayout.NORTH);
        if (!desc.isBlank()) {
            JLabel d = Ui.note(desc, 400);
            p.add(d, BorderLayout.CENTER);
        }
        p.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        p.setToolTipText("Open " + f.getName() + " in Build");
        MouseAdapter open = new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                studio.scenario().open(f);
            }

            @Override
            public void mouseEntered(MouseEvent e) {
                t.setForeground(Ui.ACCENT);
            }

            @Override
            public void mouseExited(MouseEvent e) {
                t.setForeground(Ui.fg());
            }
        };
        p.addMouseListener(open);
        for (Component c : p.getComponents()) {
            c.addMouseListener(open);
        }
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        return p;
    }

    /** Updates recent files and the installation checks. */
    void refresh() {
        recent.removeAll();
        List<File> files = Prefs.recent();
        if (files.isEmpty()) {
            recent.add(Ui.note("Scenarios you open or run appear here."));
        }
        for (File f : files) {
            JLabel l = new JLabel(f.getName() + "   " + f.getParent());
            l.setFont(Ui.font(12.5f, false));
            l.setForeground(Ui.fg());
            l.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            l.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    studio.scenario().open(f);
                }
            });
            recent.add(l);
            recent.add(Box.createVerticalStrut(6));
        }
        String qputwin;
        try {
            qputwin = "bundled in " + QPUTwinService.home();
        } catch (RuntimeException e) {
            qputwin = "not found (run ./setup.sh, or setup.cmd on Windows)";
        }
        checks.setText("<html>Java " + Runtime.version() + "<br>iQuantum2 2.0.0 in " + ChildProcess.home()
                + "<br>QPUTwin " + qputwin + "<br>Reports go to " + Prefs.outputDir() + "</html>");
        checks.setForeground(Ui.muted());
        revalidate();
        repaint();
    }
}
