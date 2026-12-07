/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.examples.faulttolerance;

import org.cloudbus.cloudsim.Log;
import org.cloudbus.cloudsim.core.CloudSim;
import org.iquantum.backends.quantum.QNode;
import org.iquantum.core.QuantumSim;
import org.iquantum.datacenters.QCloudDatacenter;
import org.iquantum.datacenters.QDatacenterCharacteristics;
import org.iquantum.faulttolerance.FailureModel;
import org.iquantum.faulttolerance.FaultInjector;
import org.iquantum.faulttolerance.FaultTolerantQBroker;
import org.iquantum.faulttolerance.RecoveryPolicy;
import org.iquantum.hybrid.HybridSimulation;
import org.iquantum.policies.qtasks.QTaskSchedulerSpaceShared;
import org.iquantum.tasks.QTask;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Fault tolerance example 1: keeping a quantum cloud's workload running while its QPUs fail.
 * <p>
 * A quantum datacenter with four QPUs runs 40 QTasks of about 15 minutes each. QPUs fail with a mean time between
 * failures of two hours and take ten minutes to repair. The same workload and failure seeds are run with three
 * recovery policies: none (an interrupted QTask fails), retry (resubmit from scratch on another QPU) and retry
 * with shot-level checkpoints (only the missing shots are resubmitted).
 */
public class FaultToleranceExample1 {

    private static final int TASKS = 40;
    private static final int SEEDS = 5;

    public static void main(String[] args) throws Exception {
        Log.setDisabled(true);
        System.out.println("Fault tolerance example 1: QPU failures and recovery policies");
        System.out.printf("Workload: %d QTasks x ~900 s on 4 QPUs, failures %s, %d seeds%n%n", TASKS,
                FailureModel.exponential(7200, 600), SEEDS);
        System.out.printf("%-26s %10s %12s %14s %12s %10s%n", "policy", "succeeded", "makespan (s)",
                "wasted QPU (s)", "attempts", "failures");
        for (RecoveryPolicy policy : List.of(RecoveryPolicy.none(), RecoveryPolicy.retry(5),
                RecoveryPolicy.retryWithCheckpoints(5))) {
            double succeeded = 0;
            double makespan = 0;
            double wasted = 0;
            double attempts = 0;
            double failures = 0;
            for (int seed = 1; seed <= SEEDS; seed++) {
                Outcome o = run(policy, seed);
                succeeded += o.succeeded;
                makespan += o.makespan;
                wasted += o.wasted;
                attempts += o.attempts;
                failures += o.failures;
            }
            System.out.printf("%-26s %9.1f%% %12.0f %14.0f %12.1f %10.1f%n", describe(policy),
                    100.0 * succeeded / (TASKS * SEEDS), makespan / SEEDS, wasted / SEEDS, attempts / SEEDS,
                    failures / SEEDS);
        }
        Log.setDisabled(false);
    }

    private record Outcome(int succeeded, double makespan, double wasted, int attempts, long failures) {
    }

    private static Outcome run(RecoveryPolicy policy, long seed) throws Exception {
        QuantumSim.init(1, Calendar.getInstance(), false);
        List<QNode> qpus = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            qpus.add(new QNode(i, 27, 64, 2_000, new ArrayList<>(HybridSimulation.QuantumSide.IBM_GATES),
                    HybridSimulation.line(27), new QTaskSchedulerSpaceShared()));
        }
        QCloudDatacenter dc = new QCloudDatacenter("QuantumCloud", new QDatacenterCharacteristics(qpus, 0.0, 3.0));
        FaultTolerantQBroker broker = new FaultTolerantQBroker("FTBroker", policy,
                FaultTolerantQBroker.Selection.LEAST_LOADED);
        FaultInjector faults = new FaultInjector("Faults", List.of(dc), FailureModel.exponential(7200, 600), seed,
                1e7);
        broker.setFaultInjector(faults);
        List<QTask> tasks = new ArrayList<>();
        for (int i = 0; i < TASKS; i++) {
            int shots = 3_000 + 50 * (i % 13);                     // 750-900 layers x shots / 2000 CLOPS
            tasks.add(new QTask(i, 5, 600, shots, new ArrayList<>(HybridSimulation.QuantumSide.IBM_GATES),
                    HybridSimulation.line(5)));
        }
        broker.submitQTaskList(tasks);
        CloudSim.startSimulation();
        CloudSim.stopSimulation();
        int ok = 0;
        double last = 0;
        double wasted = 0;
        int attempts = 0;
        for (FaultTolerantQBroker.JobRecord job : broker.getJobs()) {
            ok += job.succeeded() ? 1 : 0;
            last = Math.max(last, job.getFinishTime());
            wasted += job.getWastedSeconds();
            attempts += job.getAttempts();
        }
        return new Outcome(ok, last, wasted, attempts, faults.getFailureCount());
    }

    private static String describe(RecoveryPolicy p) {
        if (p.maxRetries() == 0) {
            return "none";
        }
        return "retry x" + p.maxRetries()
                + (p.checkpointing() == RecoveryPolicy.Checkpointing.SHOT_LEVEL ? " + checkpoints" : "");
    }
}
