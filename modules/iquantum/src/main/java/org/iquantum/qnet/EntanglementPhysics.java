/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qnet;

/**
 * The physics of entanglement distribution with Werner states.
 * <p>
 * A Werner state of fidelity {@code F} to the Bell state Φ+ is {@code w·|Φ+⟩⟨Φ+| + (1-w)·I/4} with the Werner
 * parameter {@code w = (4F - 1) / 3}. Werner states stay Werner states under the operations below, which makes
 * them the standard analytical model for repeater chains.
 */
public final class EntanglementPhysics {

    /** Speed of light in optical fibre, km/s (refractive index ≈ 1.5). */
    public static final double FIBRE_LIGHT_SPEED_KM_PER_S = 200_000.0;

    private EntanglementPhysics() {
    }

    /**
     * @param fidelity a fidelity in [1/4, 1]
     * @return the Werner parameter
     */
    public static double werner(double fidelity) {
        return (4 * fidelity - 1) / 3;
    }

    /**
     * @param werner a Werner parameter in [0, 1]
     * @return the fidelity
     */
    public static double fidelity(double werner) {
        return (3 * werner + 1) / 4;
    }

    /**
     * Probability that one entanglement-generation attempt on a fibre link succeeds, with a midpoint heralding
     * station: both photons cross half the fibre, so the link transmits {@code 10^(-αL/10)} overall.
     *
     * @param lengthKm           the link length
     * @param attenuationDbPerKm the fibre loss α (0.2 dB/km at telecom wavelengths)
     * @param detectorEfficiency the probability that a photon reaching a detector is detected
     * @return the per-attempt success probability
     */
    public static double linkSuccessProbability(double lengthKm, double attenuationDbPerKm, double detectorEfficiency) {
        double transmissivity = Math.pow(10, -attenuationDbPerKm * lengthKm / 10);
        return Math.min(1.0, transmissivity * detectorEfficiency * detectorEfficiency);
    }

    /**
     * Time of one generation attempt: the source repetition period or the heralding round trip
     * ({@code L / c}, photons to the midpoint and the herald back), whichever is longer.
     *
     * @param lengthKm      the link length
     * @param attemptRateHz the source repetition rate
     * @return the attempt time in seconds
     */
    public static double attemptTime(double lengthKm, double attemptRateHz) {
        return Math.max(1.0 / attemptRateHz, lengthKm / FIBRE_LIGHT_SPEED_KM_PER_S);
    }

    /**
     * Fidelity after an entanglement swap of two Werner pairs: {@code w = w1·w2·η}, where η is the
     * depolarizing factor of the Bell-state measurement (1 for a perfect one).
     *
     * @param f1         fidelity of the first pair
     * @param f2         fidelity of the second pair
     * @param swapFactor the Werner factor of the Bell-state measurement, in [0, 1]
     * @return the fidelity of the swapped pair
     */
    public static double swap(double f1, double f2, double swapFactor) {
        return fidelity(werner(f1) * werner(f2) * swapFactor);
    }

    /**
     * Memory decoherence as depolarization: each stored qubit multiplies the Werner parameter by
     * {@code exp(-t / T)}.
     *
     * @param fidelity the fidelity at storage time
     * @param seconds  the storage time
     * @param tA       coherence time of the memory at one end (seconds; infinite for a perfect memory)
     * @param tB       coherence time of the memory at the other end
     * @return the fidelity after the storage time
     */
    public static double decohere(double fidelity, double seconds, double tA, double tB) {
        if (seconds <= 0) {
            return fidelity;
        }
        double decay = Math.exp(-seconds / tA) * Math.exp(-seconds / tB);
        return fidelity(werner(fidelity) * decay);
    }

    /**
     * Success probability of one BBPSSW purification round on two Werner pairs (Bennett et al.,
     * Phys. Rev. Lett. 76, 722, 1996).
     *
     * @param f1 fidelity of the first pair
     * @param f2 fidelity of the second pair
     * @return the probability that both parity measurements agree
     */
    public static double purificationSuccess(double f1, double f2) {
        double e1 = (1 - f1) / 3;
        double e2 = (1 - f2) / 3;
        // F1·F2 + F1(1-F2)/3 + (1-F1)F2/3 + 5(1-F1)(1-F2)/9
        return f1 * f2 + f1 * e2 + e1 * f2 + 5 * e1 * e2;
    }

    /**
     * Fidelity of the pair kept after a successful BBPSSW round.
     *
     * @param f1 fidelity of the first pair
     * @param f2 fidelity of the second pair
     * @return the purified fidelity
     */
    public static double purify(double f1, double f2) {
        double e1 = (1 - f1) / 3;
        double e2 = (1 - f2) / 3;
        return (f1 * f2 + e1 * e2) / purificationSuccess(f1, f2);
    }

    /**
     * Average fidelity of teleporting one qubit with a Werner pair of fidelity {@code F}: {@code (2F + 1) / 3}.
     *
     * @param pairFidelity the fidelity of the consumed pair
     * @return the average teleportation fidelity
     */
    public static double teleportationFidelity(double pairFidelity) {
        return (2 * pairFidelity + 1) / 3;
    }

    /**
     * Quantum bit error rate of a Werner pair measured in matching bases: {@code 2(1 - F)/3}.
     *
     * @param pairFidelity the pair fidelity
     * @return the QBER
     */
    public static double qber(double pairFidelity) {
        return 2 * (1 - pairFidelity) / 3;
    }

    /**
     * Asymptotic secret-key fraction of entanglement-based QKD (BBM92) with one-way error correction,
     * {@code max(0, 1 - 2h(QBER))}, where h is the binary entropy.
     *
     * @param pairFidelity the pair fidelity
     * @return secret bits per sifted pair
     */
    public static double secretKeyFraction(double pairFidelity) {
        double e = qber(pairFidelity);
        if (e <= 0) {
            return 1.0;
        }
        if (e >= 0.5) {
            return 0.0;
        }
        double h = -e * Math.log(e) / Math.log(2) - (1 - e) * Math.log(1 - e) / Math.log(2);
        return Math.max(0, 1 - 2 * h);
    }
}
