/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.examples.qputwin;

import org.iquantum.qcomm.E91;
import org.iquantum.qputwin.ChshExperiment;
import org.iquantum.qputwin.QPUTwinClient;
import org.iquantum.qputwin.QPUTwinDevice;

import java.util.List;

/**
 * QPUTwin example: a CHSH Bell test on every running digital twin, at the calibrated noise and at five times that
 * noise. The CHSH value certifies entanglement and, through the device-independent bound, how much secret key the
 * twin's Bell pairs could give.
 */
public class QPUTwinChshExample {

    public static void main(String[] args) {
        QPUTwinClient client = QPUTwinSupport.client();
        if (client == null) {
            return;
        }
        System.out.println("QPUTwin example: CHSH Bell test on digital twins (4 x 4000 shots per twin)\n");
        List<QPUTwinDevice.Summary> twins = QPUTwinSupport.onlineTwins(client);
        System.out.printf("%-18s %8s %16s %10s %10s%n", "twin", "noise", "S", "violates", "DI frac");
        for (QPUTwinDevice.Summary twin : twins) {
            for (double scale : new double[]{1, 5}) {
                ChshExperiment.Result r = ChshExperiment.run(client, twin.id(), 4000, scale, 13);
                System.out.printf("%-18s %7.0fx %9.3f ± %.3f %10s %10.3f%n", twin.id(), scale, r.s(), r.standardError(),
                        r.violatesClassicalBound() ? "yes" : "no", E91.deviceIndependentFraction(r.s()));
            }
        }
        System.out.println("\nIdeal: S = 2.828; classical bound: S = 2.");
    }
}
