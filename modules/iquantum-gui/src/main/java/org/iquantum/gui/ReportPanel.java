/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.gui;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.RowFilter;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.FlowLayout;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Step 3: the report of a run — its vector pages, every result row and the summary. */
final class ReportPanel extends JPanel {

    private final JLabel heading = new JLabel("No report open. Run a scenario, or open a report folder.");
    private final DefaultListModel<Integer> pages = new DefaultListModel<>();
    private final JList<Integer> pageList = new JList<>(pages);
    private final List<ImageIcon> thumbs = new ArrayList<>();
    private final JLabel page = new JLabel("", SwingConstants.CENTER);
    private final JComboBox<String> zoom = new JComboBox<>(new String[]{"Fit width", "100 %", "150 %", "200 %"});
    private final DefaultTableModel rows = new DefaultTableModel() {
        @Override
        public boolean isCellEditable(int r, int c) {
            return false;
        }
    };
    private final JTable table = new JTable(rows);
    private final TableRowSorter<DefaultTableModel> sorter = new TableRowSorter<>(rows);
    private final JTextField filter = new JTextField(26);
    private final JTextArea summary = Ui.console();
    private final JScrollPane pageScroll = new JScrollPane(page);
    private final Object renderLock = new Object();
    private File folder;
    private File pdf;
    private PDDocument doc;
    private PDFRenderer renderer;
    private JTabbedPane tabs;

    ReportPanel() {
        super(new BorderLayout());
        JPanel bar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton open = Ui.button("Open report folder…", "folder-open");
        JButton ext = Ui.button("Open PDF", "launch");
        JButton dir = Ui.button("Show files", "folder");
        bar.add(open);
        bar.add(ext);
        bar.add(dir);
        open.setName("report.open");
        ext.setName("report.pdf");
        dir.setName("report.files");
        pageList.setName("report.thumbs");
        page.setName("report.page");
        zoom.setName("report.zoom");
        filter.setName("report.filter");
        table.setName("report.table");
        summary.setName("report.summary");
        open.addActionListener(e -> choose());
        ext.addActionListener(e -> desktop(pdf));
        dir.addActionListener(e -> desktop(folder));

        pageList.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index, boolean sel,
                                                          boolean focus) {
                JLabel l = (JLabel) super.getListCellRendererComponent(list, "Page " + (index + 1), index, sel, focus);
                l.setIcon(index < thumbs.size() ? thumbs.get(index) : null);
                l.setVerticalTextPosition(SwingConstants.BOTTOM);
                l.setHorizontalTextPosition(SwingConstants.CENTER);
                l.setHorizontalAlignment(SwingConstants.CENTER);
                l.setBorder(Ui.pad(8, 6));
                return l;
            }
        });
        pageList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                renderPage();
            }
        });
        zoom.addActionListener(e -> renderPage());
        JScrollPane thumbsScroll = new JScrollPane(pageList);
        thumbsScroll.setBorder(BorderFactory.createEmptyBorder());
        pageScroll.setBorder(BorderFactory.createEmptyBorder());
        pageScroll.getVerticalScrollBar().setUnitIncrement(24);
        JPanel viewer = new JPanel(new BorderLayout(0, 6));
        JPanel zoomBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        zoomBar.add(new JLabel("Zoom"));
        zoomBar.add(zoom);
        viewer.add(zoomBar, BorderLayout.NORTH);
        viewer.add(pageScroll, BorderLayout.CENTER);
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, thumbsScroll, viewer);
        split.setDividerLocation(200);
        pageScroll.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                if (zoom.getSelectedIndex() == 0) {
                    renderPage();
                }
            }
        });
        split.setBorder(BorderFactory.createEmptyBorder());

        table.setRowSorter(sorter);
        filter.putClientProperty("JTextField.placeholderText", "Filter rows, for example qtask or Forte");
        filter.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) {
                apply();
            }

            public void removeUpdate(DocumentEvent e) {
                apply();
            }

            public void changedUpdate(DocumentEvent e) {
                apply();
            }

            void apply() {
                String t = filter.getText().trim();
                sorter.setRowFilter(t.isEmpty() ? null
                        : RowFilter.regexFilter("(?i)" + java.util.regex.Pattern.quote(t)));
            }
        });
        JPanel data = new JPanel(new BorderLayout(0, 8));
        JPanel fb = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        fb.add(filter);
        data.add(fb, BorderLayout.NORTH);
        data.add(Ui.tableScroll(table), BorderLayout.CENTER);

        tabs = new JTabbedPane();
        tabs.setName("report.tabs");
        tabs.addTab("Pages", Ui.icon("document-pdf", 16, Ui.fg()), split);
        tabs.addTab("Results", Ui.icon("data-base", 16, Ui.fg()), data);
        tabs.addTab("Summary", Ui.icon("data-structured", 16, Ui.fg()), new JScrollPane(summary));
        heading.setFont(Ui.font(13.5f, true));
        JPanel body = new JPanel(new BorderLayout(0, 10));
        body.setOpaque(false);
        body.add(heading, BorderLayout.NORTH);
        body.add(tabs, BorderLayout.CENTER);
        add(Ui.screen("Report", "The vector PDF of a run, every cloudlet, QTask, pair, key block, outage and "
                + "experiment result, and the run's summary with its provenance.", bar, body), BorderLayout.CENTER);
    }

    /** Shows a tab: 0 pages, 1 results, 2 summary. */
    void showTab(int i) {
        tabs.setSelectedIndex(i);
    }

    /** Types a filter for the result rows. */
    void filter(String text) {
        filter.setText(text);
    }

    /** @return pages rendered as thumbnails */
    int pageCount() {
        return pages.size();
    }

    /** @return result rows shown (after the filter) */
    int visibleRows() {
        return table.getRowCount();
    }

    /** @return whether the selected page is on screen */
    boolean pageShown() {
        return page.getIcon() != null;
    }

    private void choose() {
        JFileChooser fc = new JFileChooser(folder != null ? folder.getParentFile() : Prefs.outputDir());
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            open(fc.getSelectedFile());
        }
    }

    /** Shows the report in a folder written by a run. */
    void open(File dir) {
        folder = dir;
        pdf = new File(dir, "report.pdf");
        heading.setText(dir.getAbsolutePath());
        loadCsv(new File(dir, "results.csv"));
        try {
            summary.setText(Files.readString(new File(dir, "summary.json").toPath()));
            summary.setCaretPosition(0);
        } catch (IOException e) {
            summary.setText("No summary.json in this folder.");
        }
        closeDoc();
        pages.clear();
        thumbs.clear();
        page.setIcon(null);
        if (!pdf.isFile()) {
            page.setText("This run was made without a PDF: the pages are in figures/ as SVG.");
            return;
        }
        page.setText("Rendering pages…");
        new SwingWorker<List<ImageIcon>, Void>() {
            @Override
            protected List<ImageIcon> doInBackground() throws Exception {
                synchronized (renderLock) {
                    doc = PDDocument.load(pdf);
                    renderer = new PDFRenderer(doc);
                    List<ImageIcon> out = new ArrayList<>();
                    for (int i = 0; i < doc.getNumberOfPages(); i++) {
                        out.add(new ImageIcon(renderer.renderImageWithDPI(i, 15, ImageType.RGB)));
                    }
                    return out;
                }
            }

            @Override
            protected void done() {
                try {
                    thumbs.addAll(get());
                    for (int i = 0; i < thumbs.size(); i++) {
                        pages.addElement(i);
                    }
                    page.setText("");
                    pageList.setSelectedIndex(0);
                } catch (Exception e) {
                    page.setText("Cannot read report.pdf: " + e.getMessage());
                }
            }
        }.execute();
    }

    private void renderPage() {
        int i = pageList.getSelectedIndex();
        if (renderer == null || i < 0) {
            return;
        }
        double scale = switch (zoom.getSelectedIndex()) {
            case 1 -> 1.0;
            case 2 -> 1.5;
            case 3 -> 2.0;
            default -> Math.max(0.5, (pageScroll.getViewport().getWidth() - 30) / 842.0);
        };
        double screen = getGraphicsConfiguration() == null ? 1
                : getGraphicsConfiguration().getDefaultTransform().getScaleX();
        new SwingWorker<Image, Void>() {
            @Override
            protected Image doInBackground() throws Exception {
                synchronized (renderLock) {
                    BufferedImage img = renderer.renderImageWithDPI(i, (float) (72 * scale * screen), ImageType.RGB);
                    return screen == 1 ? img : img.getScaledInstance((int) (img.getWidth() / screen),
                            (int) (img.getHeight() / screen), Image.SCALE_SMOOTH);
                }
            }

            @Override
            protected void done() {
                try {
                    page.setIcon(new ImageIcon(get()));
                } catch (Exception e) {
                    page.setText("Cannot render page " + (i + 1) + ": " + e.getMessage());
                }
            }
        }.execute();
    }

    private void loadCsv(File f) {
        rows.setRowCount(0);
        rows.setColumnCount(0);
        if (!f.isFile()) {
            return;
        }
        try {
            List<String> lines = Files.readAllLines(f.toPath());
            if (lines.isEmpty()) {
                return;
            }
            for (String h : csv(lines.get(0))) {
                rows.addColumn(h);
            }
            for (int i = 1; i < lines.size(); i++) {
                rows.addRow(csv(lines.get(i)).toArray());
            }
        } catch (IOException ignored) {
            // shown as an empty table
        }
    }

    /** Splits one CSV line (fields may be quoted, with "" for a quote). */
    static List<String> csv(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    cur.append('"');
                    i++;
                } else if (c == '"') {
                    quoted = false;
                } else {
                    cur.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                out.add(cur.toString());
                cur.setLength(0);
            } else {
                cur.append(c);
            }
        }
        out.add(cur.toString());
        return out;
    }

    private void closeDoc() {
        synchronized (renderLock) {
            if (doc != null) {
                try {
                    doc.close();
                } catch (IOException ignored) {
                    // already closed
                }
                doc = null;
                renderer = null;
            }
        }
    }

    private void desktop(File f) {
        if (f == null || !f.exists()) {
            return;
        }
        try {
            Desktop.getDesktop().open(f);
        } catch (Exception e) {
            heading.setText("Cannot open " + f + " here: " + e.getMessage());
        }
    }
}
