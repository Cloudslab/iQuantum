/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.gui;

import javax.swing.BorderFactory;
import javax.swing.DefaultCellEditor;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Edits one list of a scenario (datacenters, QNodes, links, experiments, ...) as a table. */
final class TableEditor extends JPanel {

    private final ScenarioModel.Table table;
    private final Model model;
    private final JTable grid;
    private List<Map<String, String>> rows;
    private Runnable onChange = () -> { };

    TableEditor(ScenarioModel.Table table, List<Map<String, String>> rows, Map<String, List<String>> suggestions) {
        super(new BorderLayout(0, 6));
        this.table = table;
        this.rows = rows;
        setName("table." + table.id());
        this.model = new Model();
        this.grid = new JTable(model);
        setOpaque(false);
        JPanel head = new JPanel(new BorderLayout(10, 4));
        head.setOpaque(false);
        JPanel titleRow = new JPanel(new BorderLayout(10, 0));
        titleRow.setOpaque(false);
        titleRow.add(Ui.heading(table.title()), BorderLayout.WEST);
        head.add(titleRow, BorderLayout.NORTH);
        head.add(Ui.note(table.help(), 560), BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        actions.setOpaque(false);
        JButton add = Ui.button("Add", "add");
        JButton dup = Ui.button("Duplicate", "copy");
        JButton del = Ui.button("Remove", "trash-can");
        actions.add(add);
        actions.add(dup);
        actions.add(del);
        titleRow.add(actions, BorderLayout.EAST);
        add(head, BorderLayout.NORTH);
        grid.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        grid.setFillsViewportHeight(true);
        grid.putClientProperty("terminateEditOnFocusLost", Boolean.TRUE);
        for (int c = 0; c < table.columns().size(); c++) {
            ScenarioModel.Column col = table.columns().get(c);
            List<String> options = col.choices().isEmpty() ? suggestions.get(col.key()) : col.choices();
            if (options != null && !options.isEmpty()) {
                JComboBox<String> box = new JComboBox<>(options.toArray(String[]::new));
                box.setEditable(col.choices().isEmpty());
                grid.getColumnModel().getColumn(c).setCellEditor(new DefaultCellEditor(box));
            }
            if (col.key().equals("qasm") || col.key().equals("parameters")) {
                grid.getColumnModel().getColumn(c).setPreferredWidth(320);
            }
        }
        JScrollPane sp = Ui.tableScroll(grid);
        sp.setPreferredSize(new Dimension(600, 150));
        sp.setBorder(BorderFactory.createLineBorder(Ui.RULE));
        add(sp, BorderLayout.CENTER);
        add.addActionListener(e -> {
            this.rows.add(ScenarioModel.newRow(table));
            model.fireTableDataChanged();
            select(this.rows.size() - 1);
            onChange.run();
        });
        dup.addActionListener(e -> {
            int r = grid.getSelectedRow();
            if (r >= 0) {
                commit();
                this.rows.add(r + 1, new LinkedHashMap<>(this.rows.get(r)));
                model.fireTableDataChanged();
                select(r + 1);
                onChange.run();
            }
        });
        del.addActionListener(e -> {
            int r = grid.getSelectedRow();
            if (r >= 0) {
                if (grid.isEditing()) {
                    grid.getCellEditor().cancelCellEditing();
                }
                this.rows.remove(r);
                model.fireTableDataChanged();
                onChange.run();
            }
        });
    }

    private void select(int r) {
        grid.getSelectionModel().setSelectionInterval(r, r);
        grid.scrollRectToVisible(grid.getCellRect(r, 0, true));
    }

    /** @return the grid (for tests) */
    JTable grid() {
        return grid;
    }

    void onChange(Runnable r) {
        onChange = r;
    }

    /** Shows other rows (after the builder was reloaded from YAML). */
    void setRows(List<Map<String, String>> rows) {
        if (grid.isEditing()) {
            grid.getCellEditor().cancelCellEditing();
        }
        this.rows = rows;
        model.fireTableDataChanged();
    }

    /** Commits a cell that is being edited. */
    void commit() {
        if (grid.isEditing()) {
            grid.getCellEditor().stopCellEditing();
        }
    }

    private final class Model extends AbstractTableModel {
        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return table.columns().size();
        }

        @Override
        public String getColumnName(int c) {
            return table.columns().get(c).label();
        }

        @Override
        public Object getValueAt(int r, int c) {
            String v = rows.get(r).getOrDefault(table.columns().get(c).key(), "");
            return v.contains("\n") ? v.replace('\n', '⏎') : v;
        }

        @Override
        public boolean isCellEditable(int r, int c) {
            return true;
        }

        @Override
        public void setValueAt(Object v, int r, int c) {
            String text = v == null ? "" : v.toString().replace('⏎', '\n');
            rows.get(r).put(table.columns().get(c).key(), text);
            fireTableCellUpdated(r, c);
            onChange.run();
        }
    }
}
