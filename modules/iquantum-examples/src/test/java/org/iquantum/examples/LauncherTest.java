package org.iquantum.examples;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Every CloudSim and iQuantum example is reachable, and runnable, through the iQuantum launcher. */
class LauncherTest {

    @Test
    void everyCloudSimAndIQuantumExampleIsDiscovered() {
        List<String> all = IQuantumLauncher.examples();
        long cloudsim = all.stream().filter(c -> c.startsWith("org.cloudbus.cloudsim.examples")).count();
        long iquantum = all.stream().filter(c -> c.startsWith("org.iquantum.examples")).count();
        assertEquals(83, cloudsim, "CloudSim 7 ships 83 runnable examples");
        assertTrue(iquantum >= 24, "iQuantum examples: " + iquantum);
        for (String expected : List.of(
                "org.cloudbus.cloudsim.examples.CloudSimExample1",
                "org.cloudbus.cloudsim.examples.network.datacenter.TandemAppExample5",
                "org.cloudbus.cloudsim.examples.power.planetlab.Dvfs",
                "org.cloudbus.cloudsim.examples.container.ContainerCloudSimExample1",
                "org.cloudbus.cloudsim.examples.web.CloudSimWebExample",
                "org.iquantum.examples.quantum.iQuantumExample1",
                "org.iquantum.examples.network.QuantumNetworkExample1",
                "org.iquantum.examples.faulttolerance.FaultToleranceExample1",
                "org.iquantum.examples.qec.QecExample1",
                "org.iquantum.examples.qputwin.QPUTwinExample1")) {
            assertTrue(all.contains(expected), expected);
        }
        assertFalse(all.contains(IQuantumLauncher.class.getName()));
        assertFalse(all.contains(Installed.class.getName()));
    }

    @Test
    void namesResolveBySuffix() {
        assertEquals("org.cloudbus.cloudsim.examples.CloudSimExample3", IQuantumLauncher.resolve("CloudSimExample3"));
        assertEquals("org.cloudbus.cloudsim.examples.power.random.Dvfs", IQuantumLauncher.resolve("random.Dvfs"));
        assertEquals("org.iquantum.examples.qec.QecExample1", IQuantumLauncher.resolve("qecexample1"));
        IllegalArgumentException ambiguous = assertThrows(IllegalArgumentException.class,
                () -> IQuantumLauncher.resolve("Dvfs"));
        assertTrue(ambiguous.getMessage().contains("ambiguous"));
        assertThrows(IllegalArgumentException.class, () -> IQuantumLauncher.resolve("NoSuchExample"));
    }

    /** CloudSim's own examples, run through the iQuantum launcher on the shared engine. */
    @ParameterizedTest
    @ValueSource(strings = {"CloudSimExample1", "CloudSimExample2", "CloudSimExample3", "CloudSimExample4",
            "CloudSimExample5", "CloudSimExample6", "CloudSimExample7", "CloudSimExample8", "CloudSimExample9",
            "network.NetworkExample1", "network.NetworkExample2", "network.NetworkExample3",
            "network.NetworkExample4", "EX.DelayExample1", "EX.CloudSimDisksExample", "datacenter.TandemAppExample1",
            "datacenter.BagOfTaskAppExample", "CloudSimMultiExtensionExample1"})
    void cloudSimExamplesRunThroughTheLauncher(String name) {
        assertDoesNotThrow(() -> IQuantumLauncher.run(name, new String[0]));
    }

    @Test
    void iQuantumExamplesRunThroughTheLauncherToo() {
        assertDoesNotThrow(() -> IQuantumLauncher.run("iQuantumExample1", new String[0]));
        assertDoesNotThrow(() -> IQuantumLauncher.run("HybridSimulationDemo", new String[]{"hybrid"}));
    }
}
