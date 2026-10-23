/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.faulttolerance;

/**
 * How a {@link FaultTolerantQBroker} recovers a QTask that a QNode failure interrupted.
 *
 * @param maxRetries         resubmissions allowed after the first attempt (0 disables recovery)
 * @param backoffSeconds     wait before the first resubmission
 * @param backoffMultiplier  factor applied to the wait after every further attempt (1 = constant)
 * @param checkpointing      whether completed shots survive an interruption
 * @param maxWaitForRepair   how long a QTask may wait for a capable QNode to come back before it is failed
 * @param avoidFailedNode    prefer a different QNode than the one that just failed
 */
public record RecoveryPolicy(int maxRetries, double backoffSeconds, double backoffMultiplier,
                             Checkpointing checkpointing, double maxWaitForRepair, boolean avoidFailedNode) {

    /** What an interrupted QTask keeps. */
    public enum Checkpointing {
        /** Nothing: a resubmitted QTask starts over. */
        NONE,
        /** Completed shots are kept: only the remaining shots are resubmitted. */
        SHOT_LEVEL
    }

    public RecoveryPolicy {
        if (maxRetries < 0) {
            throw new IllegalArgumentException("maxRetries must be non-negative");
        }
        if (backoffSeconds < 0 || backoffMultiplier < 1) {
            throw new IllegalArgumentException("backoff must be non-negative and the multiplier at least 1");
        }
        if (checkpointing == null) {
            throw new IllegalArgumentException("checkpointing must not be null");
        }
        if (maxWaitForRepair < 0) {
            throw new IllegalArgumentException("maxWaitForRepair must be non-negative");
        }
    }

    /**
     * @return no recovery: an interrupted QTask fails
     */
    public static RecoveryPolicy none() {
        return new RecoveryPolicy(0, 0, 1, Checkpointing.NONE, 0, false);
    }

    /**
     * Restart from scratch on another QNode, up to {@code maxRetries} times, with exponential backoff.
     *
     * @param maxRetries the resubmissions allowed
     * @return the policy
     */
    public static RecoveryPolicy retry(int maxRetries) {
        return new RecoveryPolicy(maxRetries, 1.0, 2.0, Checkpointing.NONE, 3_600, true);
    }

    /**
     * Like {@link #retry(int)} but completed shots are kept.
     *
     * @param maxRetries the resubmissions allowed
     * @return the policy
     */
    public static RecoveryPolicy retryWithCheckpoints(int maxRetries) {
        return new RecoveryPolicy(maxRetries, 1.0, 2.0, Checkpointing.SHOT_LEVEL, 3_600, true);
    }

    /**
     * @param attempt the attempt number about to start (2 for the first resubmission)
     * @return the wait before it
     */
    public double backoffBefore(int attempt) {
        return backoffSeconds * Math.pow(backoffMultiplier, Math.max(0, attempt - 2));
    }
}
