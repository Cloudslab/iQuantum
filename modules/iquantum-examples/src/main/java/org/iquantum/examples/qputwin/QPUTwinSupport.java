/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.examples.qputwin;

import org.iquantum.qputwin.QPUTwinClient;
import org.iquantum.qputwin.QPUTwinException;
import org.iquantum.qputwin.QPUTwinService;
import org.iquantum.qputwin.QPUTwinDevice;

import java.util.List;

/** Shared by the QPUTwin examples. */
final class QPUTwinSupport {

    private QPUTwinSupport() {
    }

    /**
     * The QPUTwin that comes with iQuantum2: the one at {@code QPUTWIN_URL} if it runs, otherwise the bundled one,
     * installed and started automatically (see {@link QPUTwinService}).
     *
     * @return a client, or {@code null} (with the reason printed) if QPUTwin cannot be started
     */
    static QPUTwinClient client() {
        try {
            return QPUTwinService.ensure();
        } catch (QPUTwinException e) {
            System.out.println("QPUTwin could not be started: " + e.getMessage());
            System.out.println("Run '" + System.getProperty("iquantum.command", "bin/iquantum2") + " setup' (installs the bundled QPUTwin), or start QPUTwin yourself and");
            System.out.println("set QPUTWIN_URL (README section \"QPUTwin\"). Skipping.");
            return null;
        }
    }

    /**
     * The twins that are running. QPUTwin lists every twin it knows, also those whose worker is not started.
     *
     * @param client the client
     * @return the online twins, in QPUTwin's order; prints the ones that are offline
     */
    static List<QPUTwinDevice.Summary> onlineTwins(QPUTwinClient client) {
        List<QPUTwinDevice.Summary> all = client.listBackends();
        List<QPUTwinDevice.Summary> online = all.stream().filter(QPUTwinDevice.Summary::online).toList();
        List<String> offline = all.stream().filter(b -> !b.online()).map(QPUTwinDevice.Summary::id).toList();
        if (!offline.isEmpty()) {
            System.out.println("Not running (skipped): " + String.join(", ", offline));
        }
        if (online.isEmpty()) {
            System.out.println("No QPUTwin twin is running: start at least one worker.");
        }
        return online;
    }
}
