/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.examples.faulttolerance;

import org.cloudbus.cloudsim.Log;
import org.cloudbus.cloudsim.core.CloudSim;
import org.iquantum.backends.quantum.IBMQNode;
import org.iquantum.backends.quantum.QNode;
import org.iquantum.backends.quantum.qubittopologies.QubitTopology;
import org.iquantum.core.QuantumSim;
import org.iquantum.datacenters.QCloudDatacenter;
import org.iquantum.datacenters.QDatacenterCharacteristics;
import org.iquantum.faulttolerance.FaultTolerance;
import org.iquantum.faulttolerance.FaultTolerantQBroker;
import org.iquantum.faulttolerance.LogicalQTask;
import org.iquantum.faulttolerance.RecoveryPolicy;
import org.iquantum.qec.FaultTolerantPlanner;
import org.iquantum.tasks.QTask;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Fault tolerance example 2: error-corrected (logical) workloads on today's and tomorrow's QPUs.
 * <p>
 * Three logical workloads are planned with the surface code on IBM machines built from their published
 * calibration data and on two hypothetical fault-tolerant machines (10 000 and 100 000 physical qubits at a
 * 0.1% error rate). The planner picks the code distance, physical qubits, magic-state distillation and run time
 * for each pair; a {@link FaultTolerantQBroker} then places every workload on the fastest QPU that can hold it.
 */
public class FaultToleranceExample2 {

    public static void main(String[] args) throws Exception {
        Log.setDisabled(true);
        QuantumSim.init(1, Calendar.getInstance(), false);
        List<QNode> nodes = new ArrayList<>();
        nodes.add(IBMQNode.createNode(0, "ibm_washington", FaultTolerance.scheduler()));
        nodes.add(IBMQNode.createNode(1, "ibm_hanoi", FaultTolerance.scheduler()));
        nodes.add(new QNode(2, 10_000, 1 << 20, 50_000, List.of("cx", "rz", "sx", "x"), line(10_000),
                FaultTolerance.scheduler()));
        nodes.add(new QNode(3, 100_000, 1 << 30, 50_000, List.of("cx", "rz", "sx", "x"), line(100_000),
                FaultTolerance.scheduler()));
        String[] names = {"ibm_washington", "ibm_hanoi", "FT-10k", "FT-100k"};

        List<FaultTolerantPlanner.Workload> workloads = List.of(
                new FaultTolerantPlanner.Workload(2, 100, 0, 1e-3),               // logical Bell experiment
                new FaultTolerantPlanner.Workload(20, 400, 2_000, 1e-2),          // small QFT-like circuit
                new FaultTolerantPlanner.Workload(60, 5_000, 200_000, 1e-2));     // chemistry-scale kernel
        String[] labels = {"Bell-2", "QFT-20", "Chem-60"};

        System.out.println("Fault tolerance example 2: surface-code plans\n");
        System.out.printf("%-9s %-15s %-9s %4s %9s %4s %12s %12s  %s%n", "workload", "QPU", "p_phys", "d",
                "qubits", "lvl", "runtime (s)", "P(logical)", "verdict");
        FaultTolerantPlanner planner = new FaultTolerantPlanner();
        for (int w = 0; w < workloads.size(); w++) {
            for (int n = 0; n < nodes.size(); n++) {
                FaultTolerantPlanner.PhysicalProfile prof = FaultTolerantPlanner.PhysicalProfile.of(nodes.get(n));
                FaultTolerantPlanner.Plan plan = planner.plan(workloads.get(w), prof);
                System.out.printf("%-9s %-15s %-9.2e %4s %9s %4s %12s %12s  %s%n", labels[w], names[n],
                        prof.physicalError(), plan.distance() == 0 ? "-" : plan.distance(),
                        plan.physicalQubits() == 0 ? "-" : plan.physicalQubits(),
                        plan.distance() == 0 ? "-" : plan.distillationLevels(),
                        Double.isNaN(plan.runtimeSeconds()) ? "-" : String.format("%.3g", plan.runtimeSeconds()),
                        Double.isNaN(plan.totalLogicalError()) ? "-" : String.format("%.2e", plan.totalLogicalError()),
                        plan.feasible() ? "fits" : plan.reason());
            }
        }

        QCloudDatacenter dc = new QCloudDatacenter("QuantumCloud", new QDatacenterCharacteristics(nodes, 0.0, 3.0));
        FaultTolerantQBroker broker = new FaultTolerantQBroker("FTBroker", RecoveryPolicy.retry(2),
                FaultTolerantQBroker.Selection.FASTEST);
        List<QTask> tasks = new ArrayList<>();
        for (int w = 0; w < workloads.size(); w++) {
            tasks.add(new LogicalQTask(w, workloads.get(w), 100));
        }
        broker.submitQTaskList(tasks);
        CloudSim.startSimulation();
        CloudSim.stopSimulation();

        System.out.println("\nPlacement by the fault-tolerant broker (100 shots each):");
        for (QTask t : tasks) {
            LogicalQTask l = (LogicalQTask) t;
            FaultTolerantPlanner.Plan plan = l.getPlan();
            System.out.printf("  %-8s -> %-8s %s%n", labels[t.getQTaskId()],
                    t.getQTaskStatus() == QTask.SUCCESS ? names[t.getQNodeId()] : "-",
                    t.getQTaskStatus() == QTask.SUCCESS
                            ? String.format("d=%d, %d physical qubits, finished at %.3f s", plan.distance(),
                            plan.physicalQubits(), t.getFinishTime())
                            : t.getQTaskStatusString());
        }
        Log.setDisabled(false);
    }

    private static QubitTopology line(int n) {
        List<int[]> edges = new ArrayList<>();
        for (int i = 0; i + 1 < n; i++) {
            edges.add(new int[]{i, i + 1});
        }
        return new QubitTopology(n, edges);
    }
}
