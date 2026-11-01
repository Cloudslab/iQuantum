/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qcomm;

import java.util.Random;

/**
 * A quantum optical channel between two parties: photon loss and an intrinsic error (misalignment and
 * depolarization), plus the receiver's single-photon detector.
 *
 * @param transmissivity probability that a photon reaches the receiver
 * @param errorRate      probability that a photon measured in its preparation basis gives the wrong bit
 * @param detector       the receiver's detector
 */
public record OpticalChannel(double transmissivity, double errorRate, Detector detector) {

    /**
     * A single-photon detector.
     *
     * @param efficiency probability that an arriving photon clicks
     * @param darkCount  probability of a click without a photon, per detection window
     */
    public record Detector(double efficiency, double darkCount) {
        public Detector {
            if (efficiency <= 0 || efficiency > 1 || darkCount < 0 || darkCount >= 1) {
                throw new IllegalArgumentException("efficiency must be in (0, 1] and dark count in [0, 1)");
            }
        }

        /** @return an ideal detector */
        public static Detector ideal() {
            return new Detector(1.0, 0.0);
        }

        /** @return an InGaAs avalanche photodiode: 10% efficiency, 1e-6 dark counts per window */
        public static Detector inGaAs() {
            return new Detector(0.1, 1e-6);
        }

        /** @return a superconducting nanowire detector: 90% efficiency, 1e-7 dark counts per window */
        public static Detector snspd() {
            return new Detector(0.9, 1e-7);
        }
    }

    public OpticalChannel {
        if (transmissivity < 0 || transmissivity > 1 || errorRate < 0 || errorRate > 0.5) {
            throw new IllegalArgumentException("transmissivity must be in [0, 1] and error rate in [0, 0.5]");
        }
        if (detector == null) {
            throw new IllegalArgumentException("detector must not be null");
        }
    }

    /**
     * A fibre link: {@code 10^(-α L / 10)} transmission.
     *
     * @param lengthKm           fibre length
     * @param attenuationDbPerKm fibre loss α (0.2 dB/km at 1550 nm)
     * @param errorRate          intrinsic error (misalignment)
     * @param detector           the receiver's detector
     * @return the channel
     */
    public static OpticalChannel fibre(double lengthKm, double attenuationDbPerKm, double errorRate, Detector detector) {
        if (lengthKm < 0 || attenuationDbPerKm < 0) {
            throw new IllegalArgumentException("length and attenuation must be non-negative");
        }
        return new OpticalChannel(Math.pow(10, -attenuationDbPerKm * lengthKm / 10), errorRate, detector);
    }

    /**
     * @param lengthKm fibre length
     * @return a telecom fibre (0.2 dB/km) with 1% misalignment and superconducting detectors
     */
    public static OpticalChannel fibre(double lengthKm) {
        return fibre(lengthKm, 0.2, 0.01, Detector.snspd());
    }

    /** @return a lossless, noiseless channel with an ideal detector */
    public static OpticalChannel ideal() {
        return new OpticalChannel(1.0, 0.0, Detector.ideal());
    }

    /** @return the probability that one photon is transmitted and detected */
    public double photonDetectionProbability() {
        return transmissivity * detector.efficiency();
    }

    /**
     * @param photons  number of photons in the pulse
     * @param lossless whether the photons bypass the channel loss (an eavesdropper's lossless line)
     * @param rng      the random source
     * @return whether at least one photon is detected
     */
    public boolean detects(int photons, boolean lossless, Random rng) {
        if (photons <= 0) {
            return false;
        }
        double p = lossless ? detector.efficiency() : photonDetectionProbability();
        return rng.nextDouble() < 1 - Math.pow(1 - p, photons);
    }

    /**
     * Applies the channel's intrinsic error to one qubit (as depolarization, so the error is the same in every
     * basis).
     *
     * @param state the state
     * @param qubit the transmitted qubit
     */
    public void applyNoise(QState state, int qubit) {
        if (errorRate > 0) {
            state.depolarize(qubit, 1 - 2 * errorRate);
        }
    }
}
