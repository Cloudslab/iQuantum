/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.report.svg;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * IBM Carbon icons (Apache-2.0, see {@code icons/NOTICE.txt}) inlined as vector paths, so they stay sharp in SVG and
 * PDF and need no font.
 */
public final class Icons {

    private static final Map<String, String[]> CACHE = new ConcurrentHashMap<>();
    private static final Pattern VIEWBOX = Pattern.compile("viewBox=\"([^\"]+)\"");

    private Icons() {
    }

    /**
     * @param name   the icon file name without {@code .svg}, e.g. {@code quantum-qpu}
     * @param x      left edge
     * @param y      top edge
     * @param size   width and height
     * @param color  fill colour
     * @return an SVG group drawing the icon
     */
    public static String draw(String name, double x, double y, double size, String color) {
        String[] icon = CACHE.computeIfAbsent(name, Icons::load);
        double vb = Double.parseDouble(icon[0]);
        return "<g transform=\"translate(" + Svg.f(x) + "," + Svg.f(y) + ") scale(" + Svg.f(size / vb)
                + ")\" fill=\"" + color + "\">" + icon[1].replace("currentColor", color) + "</g>";
    }

    /** @return whether an icon exists */
    public static boolean exists(String name) {
        return Icons.class.getResource("/org/iquantum/report/icons/" + name + ".svg") != null;
    }

    private static String[] load(String name) {
        try (InputStream in = Icons.class.getResourceAsStream("/org/iquantum/report/icons/" + name + ".svg")) {
            if (in == null) {
                throw new IllegalArgumentException("no icon " + name);
            }
            String svg = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            Matcher m = VIEWBOX.matcher(svg);
            String size = "32";
            if (m.find()) {
                String[] parts = m.group(1).trim().split("\\s+");
                size = parts[2];
            }
            int open = svg.indexOf('>', svg.indexOf("<svg")) + 1;
            int close = svg.lastIndexOf("</svg>");
            return new String[]{size, svg.substring(open, close)};
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
