/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qcomm;

/**
 * An eavesdropper (Eve) on a quantum channel.
 *
 * @param strategy what Eve does
 * @param fraction for intercept-resend, the fraction of pulses she attacks
 */
public record Eavesdropper(Strategy strategy, double fraction) {

    /** Eve's attack. */
    public enum Strategy {
        /** No eavesdropping. */
        NONE,
        /** Measure the photon in a random basis and resend what was measured (25% error on attacked bits). */
        INTERCEPT_RESEND,
        /**
         * Photon-number splitting: keep one photon of every multi-photon pulse, forward the rest over a lossless
         * line and suppress single-photon pulses so that the receiver sees the expected detection rate.
         * Undetectable without decoy states.
         */
        PHOTON_NUMBER_SPLITTING
    }

    public Eavesdropper {
        if (strategy == null || fraction < 0 || fraction > 1) {
            throw new IllegalArgumentException("strategy must be set and fraction in [0, 1]");
        }
    }

    /** @return no eavesdropper */
    public static Eavesdropper none() {
        return new Eavesdropper(Strategy.NONE, 0);
    }

    /**
     * @param fraction the fraction of pulses attacked
     * @return an intercept-resend eavesdropper
     */
    public static Eavesdropper interceptResend(double fraction) {
        return new Eavesdropper(Strategy.INTERCEPT_RESEND, fraction);
    }

    /** @return a photon-number-splitting eavesdropper */
    public static Eavesdropper photonNumberSplitting() {
        return new Eavesdropper(Strategy.PHOTON_NUMBER_SPLITTING, 1);
    }

    /** @return whether Eve is present */
    public boolean active() {
        return strategy != Strategy.NONE && fraction > 0;
    }
}
