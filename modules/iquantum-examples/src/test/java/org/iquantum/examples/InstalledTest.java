/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.examples;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The per-user home of an installed iQuantum2. */
class InstalledTest {

    @Test
    void preparesTheHomeAndKeepsTheUsersFiles(@TempDir Path tmp) throws Exception {
        Path dist = tmp.resolve("app");
        Path home = tmp.resolve("home");
        write(dist.resolve("dataset/iquantum/devices.csv"), "a");
        write(dist.resolve("qputwin/pyproject.toml"), "[project]");
        write(dist.resolve("qputwin/src/twin.py"), "v1");
        write(dist.resolve("scenarios/demo.yaml"), "name: demo");
        write(dist.resolve("custom_log.properties"), "level=INFO");

        Installed.prepare(dist, home);
        assertTrue(Files.isDirectory(home.resolve("output")));
        assertEquals("a", Files.readString(home.resolve("dataset/iquantum/devices.csv")));
        assertEquals("v1", Files.readString(home.resolve("qputwin/src/twin.py")));
        assertEquals("name: demo", Files.readString(home.resolve("scenarios/demo.yaml")));
        assertEquals("level=INFO", Files.readString(home.resolve("custom_log.properties")));

        // the user edits a scenario and QPUTwin gets its environment; a second launch keeps both
        write(home.resolve("scenarios/demo.yaml"), "name: mine");
        write(home.resolve("qputwin/.venv/marker"), "env");
        Installed.prepare(dist, home);
        assertEquals("name: mine", Files.readString(home.resolve("scenarios/demo.yaml")));

        // a new installation refreshes the copies, drops removed files and keeps QPUTwin's environment
        write(dist.resolve("qputwin/src/twin.py"), "version 2");
        Files.setLastModifiedTime(dist.resolve("qputwin/src/twin.py"), FileTime.fromMillis(1_000_000L));
        Files.delete(dist.resolve("qputwin/pyproject.toml"));
        Installed.prepare(dist, home);
        assertEquals("version 2", Files.readString(home.resolve("qputwin/src/twin.py")));
        assertFalse(Files.exists(home.resolve("qputwin/pyproject.toml")));
        assertEquals("env", Files.readString(home.resolve("qputwin/.venv/marker")));
        assertEquals("name: mine", Files.readString(home.resolve("scenarios/demo.yaml")));
    }

    private static void write(Path file, String text) throws Exception {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }
}
