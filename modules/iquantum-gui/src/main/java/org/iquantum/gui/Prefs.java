/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.gui;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.prefs.Preferences;

/** Settings of iQuantum2 Studio, kept between sessions (java.util.prefs, node {@code org/iquantum/gui}). */
final class Prefs {

    private static final Preferences P = Preferences.userNodeForPackage(Prefs.class);

    private Prefs() {
    }

    static boolean dark() {
        return P.getBoolean("dark", false);
    }

    static void dark(boolean v) {
        P.putBoolean("dark", v);
    }

    /** @return the maximum heap of each run (for example {@code 4g}), or empty for the JVM's default */
    static String heap() {
        return P.get("heap", "");
    }

    static void heap(String v) {
        P.put("heap", v == null ? "" : v.trim());
    }

    /** @return the QPUTwin address set in Studio, or empty to use QPUTWIN_URL or start the bundled one */
    static String qputwinUrl() {
        return P.get("qputwinUrl", "");
    }

    static void qputwinUrl(String v) {
        P.put("qputwinUrl", v == null ? "" : v.trim());
    }

    static boolean autostart() {
        return P.getBoolean("autostart", true);
    }

    static void autostart(boolean v) {
        P.putBoolean("autostart", v);
    }

    /** @return where reports are written (default {@code output/} in the iQuantum2 folder) */
    static File outputDir() {
        String o = System.getProperty("studio.output");
        if (o != null) {
            return new File(o);
        }
        String v = P.get("outputDir", "");
        return v.isBlank() ? new File(ChildProcess.home(), "output") : new File(v);
    }

    static void outputDir(String v) {
        P.put("outputDir", v == null ? "" : v.trim());
    }

    /** @return recently opened scenario files, most recent first */
    static List<File> recent() {
        List<File> out = new ArrayList<>();
        for (String s : P.get("recent", "").split("\n")) {
            if (!s.isBlank() && new File(s).isFile()) {
                out.add(new File(s));
            }
        }
        return out;
    }

    static void remember(File f) {
        if (Boolean.getBoolean("studio.readonlyPrefs")) {
            return;              // the tour and the tests leave the user's recent files alone
        }
        List<String> list = new ArrayList<>();
        list.add(f.getAbsolutePath());
        for (File r : recent()) {
            if (!r.getAbsolutePath().equals(f.getAbsolutePath()) && list.size() < 8) {
                list.add(r.getAbsolutePath());
            }
        }
        P.put("recent", String.join("\n", list));
    }

    /** Applies the QPUTwin settings to this JVM (and so to every run started from it). */
    static void applyQPUTwin() {
        if (!qputwinUrl().isBlank()) {
            System.setProperty("qputwin.url", qputwinUrl());
        }
        System.setProperty("qputwin.autostart", Boolean.toString(autostart()));
    }
}
