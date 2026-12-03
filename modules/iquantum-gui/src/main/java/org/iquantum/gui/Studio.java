/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.gui;

import com.formdev.flatlaf.extras.FlatSVGIcon;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * iQuantum2 Studio, the desktop application of iQuantum2: build a scenario, run it, read its report, run the
 * examples, use the QPUTwin digital twins and run single experiments in the lab.
 * <p>
 * Start it with {@code bin/iquantum2 gui}, or by opening the iQuantum2 jar on a desktop.
 */
public final class Studio {

    static final String HOME = "home";
    static final String BUILD = "build";
    static final String RUN = "run";
    static final String REPORT = "report";
    static final String EXAMPLES = "examples";
    static final String QPUTWIN = "qputwin";
    static final String LAB = "lab";
    static final String SETTINGS = "settings";

    private final JFrame frame = GraphicsEnvironment.isHeadless() ? null : new JFrame("iQuantum2 Studio");
    private final CardLayout cards = new CardLayout();
    private final JPanel center = new JPanel(cards);
    private final Map<String, JToggleButton> rail = new LinkedHashMap<>();
    private final JLabel message = new JLabel(" ");
    private final JLabel twinStatus = new JLabel(" ");
    HomePanel home;
    ScenarioPanel scenario;
    RunPanel run;
    ReportPanel report;
    QPUTwinPanel qputwin;
    LabPanel lab;
    ExamplesPanel examples;
    JPanel root;
    private Timer clearMessage;

    private Studio() {
    }

    /**
     * @param args an optional scenario file to open
     */
    public static void main(String[] args) {
        String tour = System.getProperty("studio.tour", System.getProperty("studio.snapshots"));
        if (tour != null) {
            System.setProperty("java.awt.headless", "true");
            try {
                for (String line : Tour.run(new File(tour), args.length > 0 ? new File(args[0])
                        : new File("scenarios/full-stack.yaml"))) {
                    System.out.println(line);
                }
                System.exit(0);
            } catch (Exception e) {
                e.printStackTrace();
                System.exit(1);
            }
            return;
        }
        if (GraphicsEnvironment.isHeadless()) {
            System.err.println("iQuantum2 Studio needs a desktop (no display found). Use '"
                    + System.getProperty("iquantum.command", "bin/iquantum2") + " simulate "
                    + "<scenario.yaml>' on servers.");
            System.exit(2);
        }
        defaults();
        Prefs.applyQPUTwin();
        SwingUtilities.invokeLater(() -> {
            Ui.install(Prefs.dark());
            Studio s = new Studio();
            s.frame.add(s.buildRoot());
            s.showFrame();
            if (args.length > 0 && new File(args[0]).isFile()) {
                s.scenario.open(new File(args[0]));
            }
        });
    }

    private static void defaults() {
        if (System.getProperty("iquantum.home") == null) {
            System.setProperty("iquantum.home", System.getProperty("user.dir"));
        }
        if (System.getProperty("iquantum.dataset.dir") == null) {
            File ds = new File(System.getProperty("iquantum.home"), "dataset/iquantum");
            if (ds.isDirectory()) {
                System.setProperty("iquantum.dataset.dir", ds.getAbsolutePath());
            }
        }
    }

    /**
     * Builds Studio without a window, for the tour and the tests.
     *
     * @param dark the dark theme
     * @return Studio, with every screen built
     */
    static Studio headless(boolean dark) throws Exception {
        defaults();
        Studio[] holder = new Studio[1];
        SwingUtilities.invokeAndWait(() -> {
            Ui.install(dark);
            holder[0] = new Studio();
            holder[0].root = holder[0].buildRoot();
            holder[0].root.setSize(1360, 860);
        });
        return holder[0];
    }

    static void layout(Component c) {
        if (c instanceof java.awt.Container k) {
            k.doLayout();
            for (Component child : k.getComponents()) {
                layout(child);
            }
        }
    }

    private JPanel buildRoot() {
        org.iquantum.qputwin.QPUTwinService.setLog(this::toast);
        home = new HomePanel(this);
        scenario = new ScenarioPanel(this);
        run = new RunPanel(this);
        report = new ReportPanel();
        qputwin = new QPUTwinPanel(this);
        center.add(home, HOME);
        center.add(scenario, BUILD);
        center.add(run, RUN);
        center.add(report, REPORT);
        examples = new ExamplesPanel();
        center.add(examples, EXAMPLES);
        center.add(qputwin, QPUTWIN);
        lab = new LabPanel(this);
        center.add(lab, LAB);
        center.add(new SettingsPanel(this), SETTINGS);

        JPanel side = new JPanel();
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));
        side.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Ui.RULE),
                Ui.pad(16, 10)));
        side.setPreferredSize(new Dimension(196, 10));
        JLabel brand = new JLabel("iQuantum2", Ui.icon("quantum-computer", 22, Ui.QUANTUM), SwingConstants.LEFT);
        brand.setFont(Ui.font(17, true));
        brand.setForeground(Ui.fg());
        brand.setBorder(Ui.pad(4, 8));
        side.add(brand);
        side.add(Box.createVerticalStrut(18));
        ButtonGroup group = new ButtonGroup();
        addRail(side, group, HOME, "Home", "home");
        side.add(Box.createVerticalStrut(12));
        side.add(railLabel("Workflow"));
        addRail(side, group, BUILD, "1  Build", "list-boxes");
        addRail(side, group, RUN, "2  Run", "play-filled-alt");
        addRail(side, group, REPORT, "3  Report", "document-pdf");
        side.add(Box.createVerticalStrut(12));
        side.add(railLabel("Tools"));
        addRail(side, group, EXAMPLES, "Examples", "application");
        addRail(side, group, QPUTWIN, "QPUTwin", "cloud-satellite");
        addRail(side, group, LAB, "Lab", "chemistry");
        side.add(Box.createVerticalGlue());
        addRail(side, group, SETTINGS, "Settings", "settings");

        JPanel status = new JPanel(new BorderLayout(12, 0));
        status.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Ui.RULE),
                Ui.pad(6, 14)));
        message.setFont(Ui.font(12, false));
        twinStatus.setFont(Ui.font(12, false));
        twinStatus.setForeground(Ui.muted());
        twinStatus.setIcon(Ui.icon("cloud-satellite", 14, Ui.muted()));
        status.add(message, BorderLayout.CENTER);
        status.add(twinStatus, BorderLayout.EAST);

        JPanel root = new JPanel(new BorderLayout());
        message.setName("status.message");
        twinStatus.setName("status.qputwin");
        root.add(side, BorderLayout.WEST);
        root.add(center, BorderLayout.CENTER);
        root.add(status, BorderLayout.SOUTH);
        show(HOME);
        return root;
    }

    private void showFrame() {
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setIconImages(List.of(icon(16), icon(32), icon(64), icon(128)));
        frame.setMinimumSize(new Dimension(1100, 720));
        frame.setSize(1360, 860);
        frame.setLocationRelativeTo(null);
        frame.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent e) {
                run.stop();
            }
        });
        frame.setVisible(true);
        qputwin.refresh();
        new Timer(20_000, e -> qputwin.refresh()).start();
    }

    private static java.awt.Image icon(int size) {
        FlatSVGIcon i = new FlatSVGIcon("org/iquantum/report/icons/quantum-computer.svg", size, size,
                Studio.class.getClassLoader());
        i.setColorFilter(new FlatSVGIcon.ColorFilter(c -> Ui.QUANTUM));
        return i.getImage();
    }

    private static JComponent railLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(Ui.font(11.5f, false));
        l.setForeground(Ui.muted());
        l.setBorder(Ui.pad(6, 10));
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private void addRail(JPanel side, ButtonGroup group, String card, String label, String icon) {
        JToggleButton b = new JToggleButton(label, Ui.icon(icon, 18, Ui.fg()));
        b.setHorizontalAlignment(SwingConstants.LEFT);
        b.setIconTextGap(10);
        b.setFont(Ui.font(13.5f, false));
        b.putClientProperty("JButton.buttonType", "borderless");
        b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        b.setAlignmentX(Component.LEFT_ALIGNMENT);
        b.setName("rail." + card);
        b.addActionListener(e -> show(card));
        group.add(b);
        rail.put(card, b);
        side.add(b);
        side.add(Box.createVerticalStrut(2));
    }

    /** Shows one screen. */
    void show(String card) {
        cards.show(center, card);
        JToggleButton b = rail.get(card);
        if (b != null) {
            b.setSelected(true);
        }
        if (card.equals(HOME)) {
            home.refresh();
        }
        if (card.equals(QPUTWIN)) {
            qputwin.refresh();
        }
    }

    ScenarioPanel scenario() {
        return scenario;
    }

    void runScenario(File file) {
        show(RUN);
        run.run(file);
    }

    void openReport(File folder) {
        report.open(folder);
        show(REPORT);
    }

    /** Shows a short message in the status bar for a few seconds. */
    void toast(String msg) {
        SwingUtilities.invokeLater(() -> {
            message.setText(msg == null ? " " : msg);
            if (clearMessage != null) {
                clearMessage.stop();
            }
            clearMessage = new Timer(9000, e -> message.setText(" "));
            clearMessage.setRepeats(false);
            clearMessage.start();
        });
    }

    void qputwinStatus(String text) {
        twinStatus.setText(text);
    }

    void retheme(boolean dark) {
        Ui.switchTheme(dark, frame);
    }
}
