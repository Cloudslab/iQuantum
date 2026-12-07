/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.report.svg;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A linear axis from data to page coordinates with "nice" ticks (1, 2, 2.5, 5 x 10^k). */
public final class Axis {

    public final double lo;
    public final double hi;
    public final double p0;
    public final double p1;
    public final List<Double> ticks = new ArrayList<>();

    /**
     * @param min   smallest data value
     * @param max   largest data value
     * @param p0    page coordinate of the low end
     * @param p1    page coordinate of the high end
     * @param count about how many ticks
     */
    public Axis(double min, double max, double p0, double p1, int count) {
        if (!(max > min)) {
            max = min + (min == 0 ? 1 : Math.abs(min) * 0.1);
        }
        double step = nice((max - min) / Math.max(1, count));
        this.lo = Math.floor(min / step) * step;
        this.hi = Math.ceil(max / step) * step;
        this.p0 = p0;
        this.p1 = p1;
        for (double t = lo; t <= hi + step * 1e-9; t += step) {
            ticks.add(Math.abs(t) < step * 1e-9 ? 0 : t);
        }
    }

    public double map(double v) {
        return p0 + (v - lo) / (hi - lo) * (p1 - p0);
    }

    private static double nice(double raw) {
        double e = Math.pow(10, Math.floor(Math.log10(raw)));
        double m = raw / e;
        double n = m <= 1 ? 1 : m <= 2 ? 2 : m <= 2.5 ? 2.5 : m <= 5 ? 5 : 10;
        return n * e;
    }

    /** @return a compact label: 0, 12, 1.5, 2.5k, 3M, 1e-3 */
    public static String label(double v) {
        double a = Math.abs(v);
        if (a == 0) {
            return "0";
        }
        if (a >= 1e6) {
            return trim(v / 1e6) + "M";
        }
        if (a >= 1e4) {
            return trim(v / 1e3) + "k";
        }
        if (a < 1e-3) {
            return String.format(Locale.ROOT, "%.0e", v);
        }
        return trim(v);
    }

    private static String trim(double v) {
        String s = String.format(Locale.ROOT, "%.3f", v);
        s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        return s;
    }
}
