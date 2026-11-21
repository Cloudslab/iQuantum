/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.report.svg;

/** Colours and type of the reports, based on the Okabe-Ito palette. */
public final class Theme {

    private Theme() {
    }

    public static final String INK = "#2d3142";
    public static final String MUTED = "#4f5d75";
    public static final String SOFT = "#7a8499";
    public static final String RULE = "#d9dce3";
    public static final String PAPER = "#ffffff";
    public static final String PANEL = "#f6f7f9";
    public static final String ACCENT = "#bf4520";

    /** Okabe-Ito: classical, quantum, network, QKD, highlights. */
    public static final String CLASSICAL = "#0072B2";
    public static final String QUANTUM = "#D55E00";
    public static final String NETWORK = "#009E73";
    public static final String QKD = "#CC79A7";
    public static final String SKY = "#56B4E9";
    public static final String ORANGE = "#E69F00";
    public static final String FAIL = "#999999";

    public static final String SANS = "Inter, DejaVu Sans, sans-serif";

    /** @return a colour with an alpha, as an rgba() string */
    public static String alpha(String hex, double a) {
        int r = Integer.parseInt(hex.substring(1, 3), 16);
        int g = Integer.parseInt(hex.substring(3, 5), 16);
        int b = Integer.parseInt(hex.substring(5, 7), 16);
        return "rgba(" + r + "," + g + "," + b + "," + a + ")";
    }

    /** @return a lighter tint of a colour (mixed with white), as hex, for fills that PDF renders without alpha */
    public static String tint(String hex, double amount) {
        int r = Integer.parseInt(hex.substring(1, 3), 16);
        int g = Integer.parseInt(hex.substring(3, 5), 16);
        int b = Integer.parseInt(hex.substring(5, 7), 16);
        r = (int) Math.round(r + (255 - r) * (1 - amount));
        g = (int) Math.round(g + (255 - g) * (1 - amount));
        b = (int) Math.round(b + (255 - b) * (1 - amount));
        return String.format("#%02x%02x%02x", r, g, b);
    }

    /** Approximate advance width of Inter text, for layout. */
    public static double textWidth(String s, double size, boolean bold) {
        return s.length() * size * (bold ? 0.6 : 0.56);
    }
}
