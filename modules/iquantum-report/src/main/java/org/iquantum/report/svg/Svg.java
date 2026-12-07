/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.report.svg;

import java.util.Locale;

/** A minimal SVG writer: shapes, text, icons and groups, in page coordinates (points). */
public final class Svg {

    private final StringBuilder b = new StringBuilder();
    private final double w;
    private final double h;

    /**
     * @param w     width in points
     * @param h     height in points
     * @param title accessible title
     */
    public Svg(double w, double h, String title) {
        this.w = w;
        this.h = h;
        b.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"").append(f(w)).append("\" height=\"")
                .append(f(h)).append("\" viewBox=\"0 0 ").append(f(w)).append(' ').append(f(h))
                .append("\" font-family=\"").append(Theme.SANS).append("\"><title>").append(esc(title))
                .append("</title>");
    }

    public double width() {
        return w;
    }

    public double height() {
        return h;
    }

    /** Raw SVG. */
    public Svg raw(String s) {
        b.append(s);
        return this;
    }

    public Svg rect(double x, double y, double rw, double rh, double rx, String fill, String stroke, double sw) {
        b.append("<rect x=\"").append(f(x)).append("\" y=\"").append(f(y)).append("\" width=\"").append(f(rw))
                .append("\" height=\"").append(f(rh)).append("\" rx=\"").append(f(rx)).append("\" fill=\"")
                .append(fill).append('"');
        if (stroke != null) {
            b.append(" stroke=\"").append(stroke).append("\" stroke-width=\"").append(f(sw)).append('"');
        }
        b.append("/>");
        return this;
    }

    public Svg dashedRect(double x, double y, double rw, double rh, double rx, String fill, String stroke, String dash) {
        b.append("<rect x=\"").append(f(x)).append("\" y=\"").append(f(y)).append("\" width=\"").append(f(rw))
                .append("\" height=\"").append(f(rh)).append("\" rx=\"").append(f(rx)).append("\" fill=\"")
                .append(fill).append("\" stroke=\"").append(stroke).append("\" stroke-width=\"1\" stroke-dasharray=\"")
                .append(dash).append("\"/>");
        return this;
    }

    public Svg line(double x1, double y1, double x2, double y2, String stroke, double sw, String dash) {
        b.append("<line x1=\"").append(f(x1)).append("\" y1=\"").append(f(y1)).append("\" x2=\"").append(f(x2))
                .append("\" y2=\"").append(f(y2)).append("\" stroke=\"").append(stroke).append("\" stroke-width=\"")
                .append(f(sw)).append('"');
        if (dash != null) {
            b.append(" stroke-dasharray=\"").append(dash).append('"');
        }
        b.append("/>");
        return this;
    }

    public Svg path(String d, String fill, String stroke, double sw, String dash) {
        b.append("<path d=\"").append(d).append("\" fill=\"").append(fill).append('"');
        if (stroke != null) {
            b.append(" stroke=\"").append(stroke).append("\" stroke-width=\"").append(f(sw))
                    .append("\" stroke-linejoin=\"round\" stroke-linecap=\"round\"");
        }
        if (dash != null) {
            b.append(" stroke-dasharray=\"").append(dash).append('"');
        }
        b.append("/>");
        return this;
    }

    public Svg circle(double cx, double cy, double r, String fill, String stroke, double sw) {
        b.append("<circle cx=\"").append(f(cx)).append("\" cy=\"").append(f(cy)).append("\" r=\"").append(f(r))
                .append("\" fill=\"").append(fill).append('"');
        if (stroke != null) {
            b.append(" stroke=\"").append(stroke).append("\" stroke-width=\"").append(f(sw)).append('"');
        }
        b.append("/>");
        return this;
    }

    /** Text: anchor is start, middle or end; weight 400 or 600. */
    public Svg text(double x, double y, String s, double size, String color, String anchor, int weight) {
        b.append("<text x=\"").append(f(x)).append("\" y=\"").append(f(y)).append("\" font-size=\"").append(f(size))
                .append("\" fill=\"").append(color).append("\" text-anchor=\"").append(anchor).append('"');
        if (weight >= 600) {
            b.append(" font-weight=\"bold\"");
        }
        b.append('>').append(esc(s)).append("</text>");
        return this;
    }

    /** Small-caps eyebrow text with letter spacing. */
    public Svg eyebrow(double x, double y, String s, String color) {
        b.append("<text x=\"").append(f(x)).append("\" y=\"").append(f(y)).append("\" font-size=\"6.5\" fill=\"")
                .append(color).append("\" letter-spacing=\"1.2\">").append(esc(s.toUpperCase(Locale.ROOT)))
                .append("</text>");
        return this;
    }

    public Svg icon(String name, double x, double y, double size, String color) {
        b.append(Icons.draw(name, x, y, size, color));
        return this;
    }

    /** An icon centred in a rounded tile. */
    public Svg iconTile(String name, double x, double y, double size, String color) {
        rect(x, y, size, size, size * 0.22, Theme.tint(color, 0.14), Theme.tint(color, 0.55), 0.8);
        return icon(name, x + size * 0.18, y + size * 0.18, size * 0.64, color);
    }

    public Svg open(String transform) {
        b.append("<g transform=\"").append(transform).append("\">");
        return this;
    }

    public Svg close() {
        b.append("</g>");
        return this;
    }

    /** @return the document */
    public String done() {
        return b + "</svg>";
    }

    public static String f(double v) {
        if (v == Math.rint(v) && Math.abs(v) < 1e9) {
            return Long.toString((long) v);
        }
        return String.format(Locale.ROOT, "%.2f", v);
    }

    public static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
