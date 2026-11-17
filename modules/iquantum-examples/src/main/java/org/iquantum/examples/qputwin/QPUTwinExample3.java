/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.examples.qputwin;

import org.iquantum.qputwin.QPUTwinClient;
import org.iquantum.qputwin.QPUTwinDevice;
import org.iquantum.qputwin.RepetitionCodeExperiment;

import java.util.List;

/**
 * QPUTwin example 3: quantum error correction on digital twins.
 * <p>
 * A repetition-code memory experiment runs on the two trapped-ion twins, with their calibrated noise scaled up
 * twentyfold so that errors are frequent: logical |1⟩ is stored in 3, 5 and 7 qubits through five idle rounds,
 * read out, and decoded with iQuantum's union-find decoder. The logical error rate falls with the distance and
 * stays below that of an unprotected qubit.
 */
public class QPUTwinExample3 {

    public static void main(String[] args) {
        QPUTwinClient client = QPUTwinSupport.client();
        if (client == null) {
            return;
        }
        System.out.println("QPUTwin example 3: repetition-code memory on digital twins (noise x20, 5 rounds)\n");
        List<String> running = QPUTwinSupport.onlineTwins(client).stream().map(QPUTwinDevice.Summary::id).toList();
        List<String> twins = List.of("ionq_forte", "quantinuum_helios").stream().filter(running::contains).toList();
        if (twins.isEmpty()) {
            System.out.println("Start the ionq_forte or quantinuum_helios twin to run this example.");
            return;
        }
        System.out.printf("%-18s %4s %16s %18s %10s%n", "twin", "d", "unprotected", "logical (decoded)", "protects");
        for (String twin : twins) {
            for (int d : new int[]{3, 5, 7}) {
                RepetitionCodeExperiment.Result r = RepetitionCodeExperiment.run(client, twin, d, 5, 20, 8000, 17);
                System.out.printf("%-18s %4d %16.4f %18.4f %10s%n", twin, d, r.physicalErrorRate(),
                        r.logicalErrorRate(), r.protects() ? "yes" : "no");
            }
        }
    }
}
