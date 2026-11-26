/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.gui;

import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Two small charts drawn with Java2D: measurement counts as bars, and curves on a linear or logarithmic axis. */
final class Charts {

    private Charts() {
    }

    /** Measurement counts per bitstring, sorted by bitstring, the largest 32 shown. */
    static final class Bars extends JPanel {
        private Map<String, Long> counts = new LinkedHashMap<>();
        private String caption = "";

        Bars() {
            setPreferredSize(new Dimension(420, 240));
            setOpaque(false);
        }

        boolean hasData() {
            return !counts.isEmpty();
        }

        void set(Map<String, Long> c, String caption) {
            List<Map.Entry<String, Long>> e = new ArrayList<>(c.entrySet());
            e.sort(Map.Entry.<String, Long>comparingByValue().reversed());
            if (e.size() > 32) {
                e = new ArrayList<>(e.subList(0, 32));
            }
            e.sort(Map.Entry.comparingByKey());
            Map<String, Long> m = new LinkedHashMap<>();
            e.forEach(x -> m.put(x.getKey(), x.getValue()));
            this.counts = m;
            this.caption = caption;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g0) {
            super.paintComponent(g0);
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            int left = 46;
            int bottom = h - 44;
            int top = 22;
            g.setFont(Ui.font(11, false));
            g.setColor(Ui.muted());
            g.drawString(caption, left, 14);
            if (counts.isEmpty()) {
                g.drawString("Run a circuit to see its measurement counts.", left, h / 2);
                g.dispose();
                return;
            }
            long max = counts.values().stream().mapToLong(Long::longValue).max().orElse(1);
            long total = counts.values().stream().mapToLong(Long::longValue).sum();
            for (int i = 0; i <= 4; i++) {
                int y = bottom - (bottom - top) * i / 4;
                g.setColor(Ui.RULE);
                g.drawLine(left, y, w - 10, y);
                g.setColor(Ui.muted());
                g.drawString(String.format(Locale.ROOT, "%.2f", (double) max / total * i / 4), 6, y + 4);
            }
            int n = counts.size();
            double slot = (w - left - 14) / (double) n;
            int i = 0;
            FontMetrics fm = g.getFontMetrics();
            for (Map.Entry<String, Long> e : counts.entrySet()) {
                int bh = (int) Math.round((bottom - top) * e.getValue() / (double) max);
                int x = (int) Math.round(left + i * slot + slot * 0.15);
                int bw = (int) Math.max(2, slot * 0.7);
                g.setColor(Ui.QUANTUM);
                g.fillRoundRect(x, bottom - bh, bw, bh, 3, 3);
                if (slot > fm.stringWidth(e.getKey()) * 0.6 || n <= 16) {
                    Graphics2D r = (Graphics2D) g.create();
                    r.translate(x + bw / 2.0 + 4, bottom + 6);
                    r.rotate(Math.PI / 2.5);
                    r.setColor(Ui.muted());
                    r.drawString(e.getKey(), 0, 0);
                    r.dispose();
                }
                i++;
            }
            g.dispose();
        }
    }

    /** Curves y(x), optionally with a logarithmic y axis. */
    static final class Lines extends JPanel {
        record Series(String label, double[] x, double[] y) { }

        private List<Series> series = List.of();
        private boolean logY;
        private String xLabel = "";
        private String yLabel = "";

        Lines() {
            setPreferredSize(new Dimension(420, 260));
            setOpaque(false);
        }

        void set(List<Series> s, boolean log, String xl, String yl) {
            this.series = s;
            this.logY = log;
            this.xLabel = xl;
            this.yLabel = yl;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g0) {
            super.paintComponent(g0);
            if (series.isEmpty()) {
                return;
            }
            Graphics2D g = (Graphics2D) g0.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            int left = 58;
            int right = w - 16;
            int top = 30;
            int bottom = h - 42;
            double x0 = Double.MAX_VALUE;
            double x1 = -Double.MAX_VALUE;
            double y0 = Double.MAX_VALUE;
            double y1 = -Double.MAX_VALUE;
            for (Series s : series) {
                for (int i = 0; i < s.x().length; i++) {
                    x0 = Math.min(x0, s.x()[i]);
                    x1 = Math.max(x1, s.x()[i]);
                    double v = logY ? Math.log10(s.y()[i]) : s.y()[i];
                    y0 = Math.min(y0, v);
                    y1 = Math.max(y1, v);
                }
            }
            if (logY) {
                y0 = Math.floor(y0);
                y1 = Math.max(y0 + 1, Math.ceil(y1));
            }
            if (!(x1 > x0)) {
                x1 = x0 + 1;
            }
            if (!(y1 > y0)) {
                y1 = y0 + 1;
            }
            g.setFont(Ui.font(11, false));
            int ticks = 4;
            // y grid: whole decades on a logarithmic axis, quarters otherwise
            int decades = (int) Math.round(y1 - y0);
            int step = logY ? Math.max(1, (int) Math.ceil(decades / 5.0)) : 1;
            int lines = logY ? decades / step : ticks;
            for (int i = 0; i <= lines; i++) {
                double v = logY ? y0 + i * step : y0 + (y1 - y0) * i / ticks;
                int y = (int) (bottom - (bottom - top) * (v - y0) / (y1 - y0));
                g.setColor(Ui.RULE);
                g.drawLine(left, y, right, y);
                g.setColor(Ui.muted());
                String lab = logY ? "1e" + (int) Math.round(v) : String.format(Locale.ROOT, "%.3g", v);
                g.drawString(lab, 6, y + 4);
            }
            for (int i = 0; i <= ticks; i++) {
                double xv = x0 + (x1 - x0) * i / ticks;
                int x = (int) (left + (right - left) * (double) i / ticks);
                g.drawString(String.format(Locale.ROOT, "%.3g", xv), x - 10, bottom + 16);
            }
            g.setColor(Ui.fg());
            g.drawString(xLabel, (left + right) / 2 - g.getFontMetrics().stringWidth(xLabel) / 2, bottom + 34);
            g.drawString(yLabel, left, 14);
            for (int k = 0; k < series.size(); k++) {
                Series s = series.get(k);
                Color c = Ui.SERIES[k % Ui.SERIES.length];
                Path2D p = new Path2D.Double();
                g.setColor(c);
                for (int i = 0; i < s.x().length; i++) {
                    double px = left + (right - left) * (s.x()[i] - x0) / (x1 - x0);
                    double v = logY ? Math.log10(s.y()[i]) : s.y()[i];
                    double py = bottom - (bottom - top) * (v - y0) / (y1 - y0);
                    if (i == 0) {
                        p.moveTo(px, py);
                    } else {
                        p.lineTo(px, py);
                    }
                    g.fillOval((int) px - 3, (int) py - 3, 6, 6);
                }
                g.setStroke(k % 2 == 1 ? new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1,
                        new float[]{5, 4}, 0) : new BasicStroke(1.6f));
                g.draw(p);
                g.setStroke(new BasicStroke(1));
                int lx = right - 90;
                int ly = top + 4 + k * 15;
                g.fillOval(lx, ly - 4, 7, 7);
                g.setColor(Ui.fg());
                g.drawString(s.label(), lx + 12, ly + 3);
            }
            g.dispose();
        }
    }
}
