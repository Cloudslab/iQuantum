/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.faulttolerance;

import org.iquantum.backends.quantum.QNode;

import java.util.Random;

/**
 * When QNodes fail and how long their repairs take. Times are in simulated seconds.
 */
public interface FailureModel {

    /**
     * @param node the QNode, just started or just repaired
     * @param rng  the random source
     * @return the time until its next failure
     */
    double timeToFailure(QNode node, Random rng);

    /**
     * @param node the QNode that just failed
     * @param rng  the random source
     * @return how long it stays down
     */
    double timeToRepair(QNode node, Random rng);

    /**
     * Memoryless failures and repairs: exponential times with the given means.
     *
     * @param mtbf mean time between failures (seconds)
     * @param mttr mean time to repair (seconds)
     * @return the model
     */
    static FailureModel exponential(double mtbf, double mttr) {
        requirePositive(mtbf, "mtbf");
        requirePositive(mttr, "mttr");
        return new FailureModel() {
            @Override
            public double timeToFailure(QNode node, Random rng) {
                return -mtbf * Math.log(1 - rng.nextDouble());
            }

            @Override
            public double timeToRepair(QNode node, Random rng) {
                return -mttr * Math.log(1 - rng.nextDouble());
            }

            @Override
            public String toString() {
                return String.format("exponential(MTBF=%.1fs, MTTR=%.1fs)", mtbf, mttr);
            }
        };
    }

    /**
     * Weibull-distributed time to failure (shape {@code k}: below 1 for infant mortality, above 1 for wear-out),
     * exponential repairs. With {@code k = 1} it is the exponential model.
     *
     * @param shape the Weibull shape k
     * @param scale the Weibull scale λ (seconds)
     * @param mttr  mean time to repair (seconds)
     * @return the model
     */
    static FailureModel weibull(double shape, double scale, double mttr) {
        requirePositive(shape, "shape");
        requirePositive(scale, "scale");
        requirePositive(mttr, "mttr");
        return new FailureModel() {
            @Override
            public double timeToFailure(QNode node, Random rng) {
                return scale * Math.pow(-Math.log(1 - rng.nextDouble()), 1.0 / shape);
            }

            @Override
            public double timeToRepair(QNode node, Random rng) {
                return -mttr * Math.log(1 - rng.nextDouble());
            }

            @Override
            public String toString() {
                return String.format("weibull(k=%.2f, λ=%.1fs, MTTR=%.1fs)", shape, scale, mttr);
            }
        };
    }

    /**
     * A QNode that never fails (useful as a baseline).
     *
     * @return the model
     */
    static FailureModel none() {
        return new FailureModel() {
            @Override
            public double timeToFailure(QNode node, Random rng) {
                return Double.POSITIVE_INFINITY;
            }

            @Override
            public double timeToRepair(QNode node, Random rng) {
                return 0;
            }

            @Override
            public String toString() {
                return "none";
            }
        };
    }

    private static void requirePositive(double v, String name) {
        if (!(v > 0) || Double.isInfinite(v)) {
            throw new IllegalArgumentException(name + " must be positive and finite");
        }
    }
}
