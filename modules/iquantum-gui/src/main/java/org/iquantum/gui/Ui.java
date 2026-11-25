/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.gui;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;
import com.formdev.flatlaf.extras.FlatSVGIcon;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.Border;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.io.InputStream;
import java.util.Map;

/** Colours, type, icons and small building blocks shared by every screen of iQuantum2 Studio. */
final class Ui {

    static final Color INK = new Color(0x2d3142);
    static final Color MUTED = new Color(0x4f5d75);
    static final Color SOFT = new Color(0x7a8499);
    static final Color RULE = new Color(0xd9dce3);
    static final Color ACCENT = new Color(0xbf4520);
    static final Color OK = new Color(0x009E73);
    static final Color CLASSICAL = new Color(0x0072B2);
    static final Color QUANTUM = new Color(0xD55E00);
    static final Color NETWORK = new Color(0x009E73);
    static final Color QKD = new Color(0xCC79A7);
    static final Color[] SERIES = {CLASSICAL, QUANTUM, NETWORK, QKD, new Color(0xE69F00), new Color(0x56B4E9), INK};

    private static final String ICONS = "org/iquantum/report/icons/";
    private static String family = Font.SANS_SERIF;
    private static boolean dark;

    private Ui() {
    }

    /** Registers Inter (bundled with the report engine) and installs the light or dark look. */
    static void install(boolean darkTheme) {
        dark = darkTheme;
        registerFonts();
        FlatLaf.setGlobalExtraDefaults(Map.of("@accentColor", "#4f5d75"));
        if (darkTheme) {
            FlatDarkLaf.setup();
        } else {
            FlatLightLaf.setup();
        }
        UIManager.put("defaultFont", font(13, false));
        UIManager.put("Component.arc", 6);
        UIManager.put("Button.arc", 6);
        UIManager.put("TextComponent.arc", 6);
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("ScrollBar.width", 10);
        UIManager.put("TabbedPane.tabHeight", 34);
        UIManager.put("TabbedPane.showTabSeparators", false);
        UIManager.put("Table.rowHeight", 26);
        UIManager.put("Table.showHorizontalLines", true);
        UIManager.put("Tree.rowHeight", 24);
        UIManager.put("List.cellHeight", 24);
        if (!darkTheme) {
            UIManager.put("Panel.background", new Color(0xf7f8fa));
            UIManager.put("Table.gridColor", RULE);
        }
    }

    /** Switches the theme of a running window. */
    static void switchTheme(boolean darkTheme, java.awt.Window w) {
        install(darkTheme);
        FlatLaf.updateUI();
        if (w != null) {
            SwingUtilities.updateComponentTreeUI(w);
        }
    }

    static boolean isDark() {
        return dark;
    }

    private static void registerFonts() {
        GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
        boolean ok = true;
        for (String f : new String[]{"Inter-Regular.otf", "Inter-SemiBold.otf"}) {
            try (InputStream in = Ui.class.getClassLoader().getResourceAsStream("org/iquantum/report/fonts/" + f)) {
                if (in == null) {
                    ok = false;
                    continue;
                }
                ge.registerFont(Font.createFont(Font.TRUETYPE_FONT, in));
            } catch (Exception e) {
                ok = false;
            }
        }
        family = ok ? "Inter" : Font.SANS_SERIF;
    }

    static Font font(float size, boolean bold) {
        return new Font(family, bold ? Font.BOLD : Font.PLAIN, Math.round(size)).deriveFont(size);
    }

    static Font mono(float size) {
        return new Font(Font.MONOSPACED, Font.PLAIN, Math.round(size)).deriveFont(size);
    }

    static Color fg() {
        return dark ? new Color(0xe6e8ee) : INK;
    }

    static Color muted() {
        return dark ? new Color(0xa9b0c0) : MUTED;
    }

    /**
     * @param name  a Carbon icon of the report engine (for example {@code quantum-qpu})
     * @param size  pixels
     * @param color its colour
     * @return the icon
     */
    static Icon icon(String name, int size, Color color) {
        FlatSVGIcon i = new FlatSVGIcon(ICONS + name + ".svg", size, size, Ui.class.getClassLoader());
        i.setColorFilter(new FlatSVGIcon.ColorFilter(c -> color));
        return i;
    }

    static JLabel title(String text) {
        JLabel l = new JLabel(text);
        l.setFont(font(22, true));
        l.setForeground(fg());
        return l;
    }

    static JLabel heading(String text) {
        JLabel l = new JLabel(text);
        l.setFont(font(15, true));
        l.setForeground(fg());
        return l;
    }

    static JLabel note(String text) {
        return note(text, 0);
    }

    /**
     * @param text  the text
     * @param width wrap at this many pixels (0: no wrapping)
     * @return a muted note
     */
    static JLabel note(String text, int width) {
        String body = text.replace("&", "&amp;").replace("<", "&lt;");
        JLabel l = new JLabel(width > 0 ? "<html><div style='width:" + width + "px'>" + body + "</div></html>"
                : "<html>" + body + "</html>");
        l.setFont(font(12.5f, false));
        l.setForeground(muted());
        return l;
    }

    /** A paragraph that wraps at the given width. */
    static JLabel paragraph(String text, int width) {
        JLabel l = note(text, width);
        l.setFont(font(13.5f, false));
        return l;
    }

    /** The one emphasised action of a screen (accent colour). */
    static JButton primary(String text, String icon) {
        JButton b = new JButton(text, icon == null ? null : icon(icon, 16, Color.WHITE));
        b.putClientProperty("JButton.buttonType", "default");
        b.setBackground(ACCENT);
        b.setForeground(Color.WHITE);
        b.setFont(font(13, true));
        return b;
    }

    static JButton button(String text, String icon) {
        JButton b = new JButton(text, icon == null ? null : icon(icon, 16, fg()));
        b.setFont(font(13, false));
        return b;
    }

    static Border pad(int v, int h) {
        return BorderFactory.createEmptyBorder(v, h, v, h);
    }

    /** A screen with a title, one line of explanation, an optional toolbar and a body. */
    static JPanel screen(String title, String explanation, JComponent toolbar, JComponent body) {
        JPanel head = new JPanel(new BorderLayout(16, 4));
        head.setOpaque(false);
        JPanel words = new JPanel(new BorderLayout(0, 4));
        words.setOpaque(false);
        words.add(title(title), BorderLayout.NORTH);
        words.add(note(explanation, 470), BorderLayout.CENTER);
        head.add(words, BorderLayout.CENTER);
        if (toolbar != null) {
            toolbar.setOpaque(false);
            head.add(toolbar, BorderLayout.EAST);
        }
        head.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, RULE),
                BorderFactory.createEmptyBorder(0, 0, 14, 0)));
        JPanel p = new JPanel(new BorderLayout(0, 14));
        p.setBorder(pad(20, 24));
        p.add(head, BorderLayout.NORTH);
        p.add(body, BorderLayout.CENTER);
        return p;
    }

    /** A titled group inside a screen. */
    static JPanel group(String title, JComponent body) {
        JPanel p = new JPanel(new BorderLayout(0, 8));
        p.setOpaque(false);
        p.add(heading(title), BorderLayout.NORTH);
        p.add(body, BorderLayout.CENTER);
        return p;
    }

    /**
     * A table in a scroll pane with its column titles. Swing adds the titles only when the table joins a window;
     * setting them here also shows them when Studio is drawn without one (tour, tests).
     */
    static javax.swing.JScrollPane tableScroll(javax.swing.JTable table) {
        javax.swing.JScrollPane sp = new javax.swing.JScrollPane(table);
        sp.setColumnHeaderView(table.getTableHeader());
        return sp;
    }

    /** A console for process output. */
    static JTextArea console() {
        JTextArea t = new JTextArea();
        t.setEditable(false);
        t.setFont(mono(12.5f));
        t.setLineWrap(false);
        t.setBorder(pad(8, 10));
        return t;
    }

    static void append(JTextArea console, String line) {
        SwingUtilities.invokeLater(() -> {
            console.append(line + "\n");
            if (console.getDocument().getLength() > 2_000_000) {
                console.replaceRange("", 0, console.getDocument().getLength() / 2);
            }
            console.setCaretPosition(console.getDocument().getLength());
        });
    }
}
