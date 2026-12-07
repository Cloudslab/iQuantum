package org.iquantum.examples;

import org.iquantum.examples.hybrid.iQuantumHybridExample1;
import org.iquantum.examples.hybrid.iQuantumHybridExample3;
import org.iquantum.examples.quantum.iQuantumExample1;
import org.iquantum.examples.quantum.iQuantumExample2;
import org.iquantum.examples.quantum.iQuantumExample3;
import org.iquantum.examples.quantum.iQuantumExample4;
import org.iquantum.examples.quantum.iQuantumExample6;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

/**
 * Smoke tests: the deterministic examples must run to completion on the CloudSim engine.
 * (Examples 5, 7, 8 and hybrid 2, 4 pick QNodes with a random lottery and are covered by
 * the library tests instead.) Result values are asserted in the iquantum module tests.
 */
class QuantumExamplesTest {

    private static final String[] NO_ARGS = new String[0];

    @Test
    void quantumExample1() {
        assertDoesNotThrow(() -> iQuantumExample1.main(NO_ARGS));
    }

    @Test
    void quantumExample2() {
        assertDoesNotThrow(() -> iQuantumExample2.main(NO_ARGS));
    }

    @Test
    void quantumExample3() {
        assertDoesNotThrow(() -> iQuantumExample3.main(NO_ARGS));
    }

    @Test
    void quantumExample4UsesTheIbmTopologyDataset() {
        assertDoesNotThrow(() -> iQuantumExample4.main(NO_ARGS));
    }

    @Test
    void quantumExample6ImportsTheMqtDataset() {
        assertDoesNotThrow(() -> iQuantumExample6.main(NO_ARGS));
    }

    @Test
    void hybridExample1() {
        assertDoesNotThrow(() -> iQuantumHybridExample1.main(NO_ARGS));
    }

    @Test
    void hybridExample3() {
        assertDoesNotThrow(() -> iQuantumHybridExample3.main(NO_ARGS));
    }
}
