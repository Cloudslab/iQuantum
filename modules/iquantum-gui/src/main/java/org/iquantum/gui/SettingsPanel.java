/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.gui;

import javax.swing.Box;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JTextField;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;

/** Settings kept between sessions: theme, QPUTwin, memory of each run and where reports go. */
final class SettingsPanel extends JPanel {

    SettingsPanel(Studio studio) {
        super(new BorderLayout());
        JRadioButton light = new JRadioButton("Light", !Prefs.dark());
        JRadioButton dark = new JRadioButton("Dark", Prefs.dark());
        ButtonGroup g = new ButtonGroup();
        g.add(light);
        g.add(dark);
        JTextField url = new JTextField(Prefs.qputwinUrl(), 28);
        url.putClientProperty("JTextField.placeholderText", "empty: QPUTWIN_URL or the bundled QPUTwin");
        JCheckBox auto = new JCheckBox("Start the bundled QPUTwin when a run needs it", Prefs.autostart());
        JTextField heap = new JTextField(Prefs.heap(), 8);
        heap.putClientProperty("JTextField.placeholderText", "for example 8g");
        JTextField out = new JTextField(Prefs.outputDir().getAbsolutePath(), 28);
        JButton browse = Ui.button("Choose…", "folder-open");
        browse.addActionListener(e -> {
            JFileChooser fc = new JFileChooser(Prefs.outputDir());
            fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
                out.setText(fc.getSelectedFile().getAbsolutePath());
            }
        });
        JPanel form = new JPanel(new GridBagLayout());
        int[] row = {0};
        add(form, row, "Theme", flow(light, dark), "Applies at once.");
        add(form, row, "QPUTwin address", url, "Leave empty to use QPUTWIN_URL, or the QPUTwin bundled with iQuantum2.");
        add(form, row, "QPUTwin start", auto, "Off: runs that need twins fail unless a QPUTwin is already running.");
        add(form, row, "Memory per run", heap, "Maximum Java heap of each run (empty: the default).");
        add(form, row, "Reports folder", flow(out, browse), "Each run writes report.pdf, figures, results.csv and "
                + "summary.json to a folder named after the scenario.");
        JButton save = Ui.primary("Save settings", "save");
        save.setName("settings.save");
        light.setName("settings.light");
        dark.setName("settings.dark");
        url.setName("settings.url");
        auto.setName("settings.autostart");
        heap.setName("settings.heap");
        out.setName("settings.output");
        save.addActionListener(e -> {
            boolean d = dark.isSelected();
            boolean themeChanged = d != Prefs.dark();
            Prefs.dark(d);
            Prefs.qputwinUrl(url.getText());
            Prefs.autostart(auto.isSelected());
            Prefs.heap(heap.getText());
            Prefs.outputDir(out.getText());
            if (url.getText().isBlank() && !org.iquantum.qputwin.QPUTwinService.isManaged()) {
                System.clearProperty("qputwin.url");
            }
            Prefs.applyQPUTwin();
            if (themeChanged) {
                studio.retheme(d);
            }
            studio.toast("Settings saved.");
        });
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = row[0]++;
        c.gridx = 1;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets(18, 0, 0, 0);
        form.add(save, c);
        c = new GridBagConstraints();
        c.gridy = row[0];
        c.weighty = 1;
        form.add(Box.createGlue(), c);
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.add(form, BorderLayout.NORTH);
        add(Ui.screen("Settings", "Kept between sessions on this computer.", null, wrap), BorderLayout.CENTER);
    }

    private static JPanel flow(JComponent... cs) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        p.setOpaque(false);
        for (JComponent c : cs) {
            p.add(c);
        }
        return p;
    }

    private static void add(JPanel form, int[] row, String label, JComponent field, String help) {
        GridBagConstraints c = new GridBagConstraints();
        c.gridy = row[0]++;
        c.insets = new Insets(8, 0, 8, 16);
        c.anchor = GridBagConstraints.WEST;
        JLabel l = new JLabel(label);
        l.setFont(Ui.font(13, true));
        form.add(l, c);
        c.gridx = 1;
        form.add(field, c);
        c.gridx = 2;
        c.weightx = 1;
        form.add(Ui.note(help, 420), c);
    }
}
