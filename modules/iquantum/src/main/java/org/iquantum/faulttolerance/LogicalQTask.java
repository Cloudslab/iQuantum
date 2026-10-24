/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.faulttolerance;

import org.iquantum.backends.quantum.qubittopologies.QubitTopology;
import org.iquantum.qec.FaultTolerantPlanner;
import org.iquantum.tasks.QTask;

import java.util.ArrayList;
import java.util.List;

/**
 * A QTask described at the logical (error-corrected) level: logical qubits, logical depth, T-count and an error
 * budget instead of physical qubits and layers.
 * <p>
 * Only a {@link FaultTolerantQBroker} can place it: for every candidate QNode the broker plans a surface-code
 * execution with {@link FaultTolerantPlanner} and keeps the QNodes with enough physical qubits. The chosen plan
 * is attached as the attribute {@value #PLAN_ATTRIBUTE} and drives the execution time.
 */
public class LogicalQTask extends QTask {

    /** Attribute holding the {@link FaultTolerantPlanner.Plan} chosen for the QNode that runs the QTask. */
    public static final String PLAN_ATTRIBUTE = "ft.plan";

    /** Gate-set marker: a logical QTask runs only on QNodes that are planned for it, not by gate matching. */
    public static final String LOGICAL_GATE = "logical";

    private final FaultTolerantPlanner.Workload workload;

    /**
     * @param id       the QTask id
     * @param workload the logical workload
     * @param shots    the number of shots
     */
    public LogicalQTask(int id, FaultTolerantPlanner.Workload workload, int shots) {
        super(id, workload.logicalQubits(), workload.logicalDepth(), shots,
                new ArrayList<>(List.of(LOGICAL_GATE)), line(workload.logicalQubits()));
        this.workload = workload;
    }

    /** @return the logical workload */
    public FaultTolerantPlanner.Workload getWorkload() {
        return workload;
    }

    /** @return the plan chosen for this QTask, or {@code null} before it is placed */
    public FaultTolerantPlanner.Plan getPlan() {
        return getAttribute(PLAN_ATTRIBUTE, FaultTolerantPlanner.Plan.class);
    }

    private static QubitTopology line(int n) {
        List<int[]> edges = new ArrayList<>();
        for (int i = 0; i + 1 < n; i++) {
            edges.add(new int[]{i, i + 1});
        }
        return new QubitTopology(n, edges);
    }
}
