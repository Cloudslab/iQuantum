package org.iquantum.examples;

import org.iquantum.examples.faulttolerance.FaultToleranceExample1;
import org.iquantum.examples.faulttolerance.FaultToleranceExample2;
import org.iquantum.examples.network.DistributedQuantumComputingExample;
import org.iquantum.examples.network.QuantumNetworkExample1;
import org.iquantum.examples.network.QuantumNetworkExample2;
import org.iquantum.examples.qec.QecExample1;
import org.iquantum.examples.qputwin.QPUTwinExample1;
import org.iquantum.examples.qputwin.QPUTwinExample2;
import org.iquantum.examples.qputwin.QPUTwinExample3;
import org.iquantum.examples.qputwin.QPUTwinHybridExample;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Smoke tests of the iQuantum2 examples: each runs to completion and prints its report. */
class NewExamplesTest {

    private final PrintStream original = System.out;

    @AfterEach
    void restore() {
        System.setOut(original);
        System.clearProperty("qputwin.url");
    }

    private String capture(ThrowingRunnable body) throws Exception {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        System.setOut(new PrintStream(buffer, true, StandardCharsets.UTF_8));
        try {
            body.run();
        } finally {
            System.setOut(original);
        }
        return buffer.toString(StandardCharsets.UTF_8);
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    @Test
    void repeaterChains() throws Exception {
        String out = capture(() -> QuantumNetworkExample1.main(new String[]{"3"}));
        assertTrue(out.contains("repeaters"));
        assertTrue(out.lines().filter(l -> l.matches("\\s+\\d+\\s+\\d+\\s+.*")).count() >= 12, out);
    }

    @Test
    void metropolitanNetwork() throws Exception {
        String out = capture(() -> QuantumNetworkExample2.main(new String[0]));
        assertTrue(out.contains("Alice-R1-R2-Dave"), out);
        assertTrue(out.contains("COMPLETED"), out);
    }

    @Test
    void distributedQuantumComputing() throws Exception {
        String out = capture(() -> DistributedQuantumComputingExample.main(new String[0]));
        assertTrue(out.contains("everything succeeded: true"), out);
        assertTrue(out.contains("results merged"), out);
    }

    @Test
    void recoveryPolicies() throws Exception {
        String out = capture(() -> FaultToleranceExample1.main(new String[0]));
        assertTrue(out.contains("retry x5 + checkpoints") && out.contains("100.0%"), out);
    }

    @Test
    void surfaceCodePlans() throws Exception {
        String out = capture(() -> FaultToleranceExample2.main(new String[0]));
        assertTrue(out.contains("Bell-2   -> FT-10k"), out);
        assertTrue(out.contains("threshold"), out);
    }

    @Test
    void errorCorrectionCodes() throws Exception {
        String out = capture(() -> QecExample1.main(new String[]{"2000"}));
        assertTrue(out.contains("surface-d7") && out.contains("estimated threshold"), out);
    }

    @Test
    void qputwinExamplesSkipCleanlyWhenQPUTwinCannotStart() throws Exception {
        // QPUTwin normally starts by itself; with starting turned off and no QPUTwin at the address, the examples
        // say why and stop instead of failing. A QPUTwin that an earlier test in this JVM started would be reused, so it
        // is stopped first
        org.iquantum.qputwin.QPUTwinService.stop();
        System.setProperty("qputwin.url", "http://127.0.0.1:1");
        System.setProperty("qputwin.autostart", "false");
        try {
            for (ThrowingRunnable example : new ThrowingRunnable[]{
                    () -> QPUTwinExample1.main(new String[0]), () -> QPUTwinExample2.main(new String[0]),
                    () -> QPUTwinExample3.main(new String[0]), () -> QPUTwinHybridExample.main(new String[0]),
                    () -> org.iquantum.examples.qputwin.QPUTwinChshExample.main(new String[0])}) {
                String out = capture(example);
                assertTrue(out.contains("QPUTwin could not be started") && out.contains("Skipping"), out);
            }
        } finally {
            System.clearProperty("qputwin.url");
            System.clearProperty("qputwin.autostart");
        }
    }

    @Test
    void qkdExamples() throws Exception {
        String distance = capture(() -> org.iquantum.examples.communication.QkdDistanceExample.main(new String[]{"200000"}));
        assertTrue(distance.contains("keys match"), distance);
        String attacks = capture(() -> org.iquantum.examples.communication.QkdAttackExample.main(new String[]{"300000"}));
        assertTrue(attacks.contains("LEAKED") && attacks.contains("SECURE") && attacks.contains("abort"), attacks);
        String e91 = capture(() -> org.iquantum.examples.communication.EntanglementQkdExample.main(new String[]{"150000"}));
        assertTrue(e91.contains("key accepted") && e91.contains("no Bell violation"), e91);
    }

    @Test
    void quantumCommunicationAndSecurityExamples() throws Exception {
        String comm = capture(() -> org.iquantum.examples.communication.QuantumCommunicationExample.main(new String[0]));
        assertTrue(comm.contains("Entanglement swapping"), comm);
        String auth = capture(() -> org.iquantum.examples.security.QuantumAuthenticationExample.main(new String[]{"2000"}));
        assertTrue(auth.contains("Wiesner") && auth.contains("optimal cloning"), auth);
        String cloud = capture(() -> org.iquantum.examples.security.QuantumSecuredCloudExample.main(new String[0]));
        assertTrue(cloud.contains("All jobs done securely: true") && cloud.contains("aborted while Eve"), cloud);
    }
}
