/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.gui;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Drives every screen of iQuantum2 Studio without a window, as a user would: opens the full-stack scenario, walks
 * every builder section, makes and corrects a mistake, runs the scenario in a separate JVM, reads every report tab,
 * runs an example, runs a circuit on a QPUTwin twin, runs every lab experiment, adds one to the scenario, shows the
 * settings and switches to the dark theme. Each step checks its outcome; screenshots go to target/studio-tour.
 */
class StudioTourTest {

    @Test
    void everyScreenWorks() throws Exception {
        File dir = new File("modules/iquantum-examples/target/studio-tour");
        List<String> log = Tour.run(dir, new File("scenarios/full-stack.yaml"));
        log.forEach(System.out::println);
        long shots = log.stream().filter(l -> l.startsWith("SHOT")).count();
        long skipped = log.stream().filter(l -> l.startsWith("SKIPPED")).count();
        assertTrue(log.contains("OK the run succeeds"), "the scenario ran from Studio");
        assertTrue(log.contains("OK the example ends with code 0"), "an example ran from Studio");
        assertTrue(log.stream().filter(l -> l.startsWith("OK lab ") && l.contains(":")).count() >= 10,
                "every lab experiment ran");
        // without QPUTwin (no uv), the twin steps are skipped and say why; everything else must run
        assertTrue(shots >= 23 - skipped, "screenshots: " + shots + ", skipped: " + skipped);
    }
}
