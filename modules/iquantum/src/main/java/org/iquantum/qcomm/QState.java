/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qcomm;

import java.util.Random;

/**
 * The exact state of a few qubits as a density matrix, for emulating quantum-communication protocols qubit by
 * qubit: gates, noise channels and projective measurements with sampled outcomes.
 * <p>
 * Qubit {@code q} is bit {@code q} of a basis-state index. The state is meant for protocol emulation, so it is
 * limited to {@value #MAX_QUBITS} qubits.
 */
public final class QState {

    /** Widest state supported. */
    public static final int MAX_QUBITS = 6;

    /** A single-qubit operator, as a 2×2 complex matrix (row-major real and imaginary parts). */
    public record Gate(double[] re, double[] im) {

        private static final double R = Math.sqrt(0.5);

        /** Identity. */
        public static final Gate I = of(1, 0, 0, 0, 0, 0, 1, 0);
        /** Pauli X. */
        public static final Gate X = of(0, 0, 1, 0, 1, 0, 0, 0);
        /** Pauli Y. */
        public static final Gate Y = of(0, 0, 0, -1, 0, 1, 0, 0);
        /** Pauli Z. */
        public static final Gate Z = of(1, 0, 0, 0, 0, 0, -1, 0);
        /** Hadamard. */
        public static final Gate H = of(R, 0, R, 0, R, 0, -R, 0);
        /** Phase gate S. */
        public static final Gate S = of(1, 0, 0, 0, 0, 0, 0, 1);

        /**
         * @return the gate with entries (re00 + i·im00, re01 + i·im01; re10 + i·im10, re11 + i·im11)
         */
        public static Gate of(double re00, double im00, double re01, double im01,
                              double re10, double im10, double re11, double im11) {
            return new Gate(new double[]{re00, re01, re10, re11}, new double[]{im00, im01, im10, im11});
        }

        /**
         * @param theta rotation angle
         * @return the Y rotation {@code exp(-iθY/2)}, which turns |0⟩ into the state measured along angle θ
         */
        public static Gate ry(double theta) {
            double c = Math.cos(theta / 2);
            double s = Math.sin(theta / 2);
            return of(c, 0, -s, 0, s, 0, c, 0);
        }

        /**
         * @param rng the random source
         * @return a Haar-random unitary from SU(2)
         */
        public static Gate random(Random rng) {
            double a = rng.nextGaussian();
            double b = rng.nextGaussian();
            double c = rng.nextGaussian();
            double d = rng.nextGaussian();
            double n = Math.sqrt(a * a + b * b + c * c + d * d);
            a /= n;
            b /= n;
            c /= n;
            d /= n;
            return of(a, b, c, d, -c, d, a, -b);
        }

        /** @return the conjugate transpose */
        public Gate dagger() {
            return of(re[0], -im[0], re[2], -im[2], re[1], -im[1], re[3], -im[3]);
        }

        /**
         * @param other another gate
         * @return the product {@code this · other}
         */
        public Gate times(Gate other) {
            double[] r = new double[4];
            double[] i = new double[4];
            for (int row = 0; row < 2; row++) {
                for (int col = 0; col < 2; col++) {
                    for (int k = 0; k < 2; k++) {
                        double ar = re[row * 2 + k];
                        double ai = im[row * 2 + k];
                        double br = other.re[k * 2 + col];
                        double bi = other.im[k * 2 + col];
                        r[row * 2 + col] += ar * br - ai * bi;
                        i[row * 2 + col] += ar * bi + ai * br;
                    }
                }
            }
            return new Gate(r, i);
        }
    }

    private final int n;
    private final int dim;
    private double[] re;
    private double[] im;

    private QState(int n) {
        if (n < 1 || n > MAX_QUBITS) {
            throw new IllegalArgumentException("a state holds 1 to " + MAX_QUBITS + " qubits");
        }
        this.n = n;
        this.dim = 1 << n;
        this.re = new double[dim * dim];
        this.im = new double[dim * dim];
    }

    /**
     * @param qubits the number of qubits
     * @return |0…0⟩
     */
    public static QState zero(int qubits) {
        QState s = new QState(qubits);
        s.re[0] = 1;
        return s;
    }

    /**
     * A single-qubit BB84 state: |0⟩, |1⟩ in the Z basis or |+⟩, |−⟩ in the X basis.
     *
     * @param bit    the encoded bit
     * @param xBasis {@code true} for the X basis
     * @return the state
     */
    public static QState bb84(int bit, boolean xBasis) {
        QState s = zero(1);
        if (bit == 1) {
            s.apply(Gate.X, 0);
        }
        if (xBasis) {
            s.apply(Gate.H, 0);
        }
        return s;
    }

    /** @return the Bell state |Φ+⟩ = (|00⟩ + |11⟩)/√2 on qubits 0 and 1 */
    public static QState bellPair() {
        return zero(2).apply(Gate.H, 0).cnot(0, 1);
    }

    /** @return the number of qubits */
    public int qubits() {
        return n;
    }

    /** @return an independent copy */
    public QState copy() {
        QState c = new QState(n);
        c.re = re.clone();
        c.im = im.clone();
        return c;
    }

    /**
     * @param other another state
     * @return the tensor product, with {@code other}'s qubits numbered after this state's qubits
     */
    public QState tensor(QState other) {
        QState t = new QState(n + other.n);
        for (int a = 0; a < dim; a++) {
            for (int b = 0; b < dim; b++) {
                double ar = re[a * dim + b];
                double ai = im[a * dim + b];
                if (ar == 0 && ai == 0) {
                    continue;
                }
                for (int c = 0; c < other.dim; c++) {
                    for (int d = 0; d < other.dim; d++) {
                        double br = other.re[c * other.dim + d];
                        double bi = other.im[c * other.dim + d];
                        int row = a | (c << n);
                        int col = b | (d << n);
                        t.re[row * t.dim + col] = ar * br - ai * bi;
                        t.im[row * t.dim + col] = ar * bi + ai * br;
                    }
                }
            }
        }
        return t;
    }

    /**
     * Applies {@code ρ → G ρ G†} on one qubit. {@code G} need not be unitary (Kraus operators use this too).
     *
     * @param g the operator
     * @param q the qubit
     * @return this state
     */
    public QState apply(Gate g, int q) {
        check(q);
        int bit = 1 << q;
        for (int col = 0; col < dim; col++) {
            for (int i0 = 0; i0 < dim; i0++) {
                if ((i0 & bit) != 0) {
                    continue;
                }
                int i1 = i0 | bit;
                double r0 = re[i0 * dim + col], m0 = im[i0 * dim + col];
                double r1 = re[i1 * dim + col], m1 = im[i1 * dim + col];
                re[i0 * dim + col] = g.re[0] * r0 - g.im[0] * m0 + g.re[1] * r1 - g.im[1] * m1;
                im[i0 * dim + col] = g.re[0] * m0 + g.im[0] * r0 + g.re[1] * m1 + g.im[1] * r1;
                re[i1 * dim + col] = g.re[2] * r0 - g.im[2] * m0 + g.re[3] * r1 - g.im[3] * m1;
                im[i1 * dim + col] = g.re[2] * m0 + g.im[2] * r0 + g.re[3] * m1 + g.im[3] * r1;
            }
        }
        // right multiplication by G†: (ρG†)_{r,j} = Σ_k ρ_{r,k} conj(G_{j,k})
        for (int row = 0; row < dim; row++) {
            for (int j0 = 0; j0 < dim; j0++) {
                if ((j0 & bit) != 0) {
                    continue;
                }
                int j1 = j0 | bit;
                double r0 = re[row * dim + j0], m0 = im[row * dim + j0];
                double r1 = re[row * dim + j1], m1 = im[row * dim + j1];
                re[row * dim + j0] = r0 * g.re[0] + m0 * g.im[0] + r1 * g.re[1] + m1 * g.im[1];
                im[row * dim + j0] = m0 * g.re[0] - r0 * g.im[0] + m1 * g.re[1] - r1 * g.im[1];
                re[row * dim + j1] = r0 * g.re[2] + m0 * g.im[2] + r1 * g.re[3] + m1 * g.im[3];
                im[row * dim + j1] = m0 * g.re[2] - r0 * g.im[2] + m1 * g.re[3] - r1 * g.im[3];
            }
        }
        return this;
    }

    /**
     * @param control the control qubit
     * @param target  the target qubit
     * @return this state, after a controlled-NOT
     */
    public QState cnot(int control, int target) {
        check(control);
        check(target);
        if (control == target) {
            throw new IllegalArgumentException("control and target must differ");
        }
        int[] perm = new int[dim];
        for (int i = 0; i < dim; i++) {
            perm[i] = (i & (1 << control)) != 0 ? i ^ (1 << target) : i;
        }
        double[] nr = new double[dim * dim];
        double[] ni = new double[dim * dim];
        for (int r = 0; r < dim; r++) {
            for (int c = 0; c < dim; c++) {
                nr[perm[r] * dim + perm[c]] = re[r * dim + c];
                ni[perm[r] * dim + perm[c]] = im[r * dim + c];
            }
        }
        re = nr;
        im = ni;
        return this;
    }

    /**
     * Applies the Pauli channel {@code ρ → (1-px-py-pz)ρ + px XρX + py YρY + pz ZρZ} on one qubit.
     *
     * @param q  the qubit
     * @param px probability of X
     * @param py probability of Y
     * @param pz probability of Z
     * @return this state
     */
    public QState pauliChannel(int q, double px, double py, double pz) {
        double pi = 1 - px - py - pz;
        if (px < 0 || py < 0 || pz < 0 || pi < -1e-12) {
            throw new IllegalArgumentException("Pauli probabilities must be non-negative and sum to at most 1");
        }
        double[] r = scaled(re, pi);
        double[] i = scaled(im, pi);
        addConjugated(Gate.X, q, px, r, i);
        addConjugated(Gate.Y, q, py, r, i);
        addConjugated(Gate.Z, q, pz, r, i);
        re = r;
        im = i;
        return this;
    }

    /**
     * Depolarizes one qubit: {@code ρ → λρ + (1-λ) I/2 ⊗ Tr_q ρ}. A pair's Werner parameter is multiplied by λ,
     * and a measurement in any basis errs with probability {@code (1-λ)/2}.
     *
     * @param q      the qubit
     * @param lambda the shrinking factor, in [0, 1]
     * @return this state
     */
    public QState depolarize(int q, double lambda) {
        if (lambda < 0 || lambda > 1) {
            throw new IllegalArgumentException("lambda must be in [0, 1]");
        }
        double p = (1 - lambda) / 4;
        return pauliChannel(q, p, p, p);
    }

    /**
     * @param q     the qubit
     * @param gamma the decay probability (energy relaxation, T1)
     * @return this state, after amplitude damping
     */
    public QState amplitudeDamp(int q, double gamma) {
        if (gamma < 0 || gamma > 1) {
            throw new IllegalArgumentException("gamma must be in [0, 1]");
        }
        QState k0 = copy().apply(Gate.of(1, 0, 0, 0, 0, 0, Math.sqrt(1 - gamma), 0), q);
        QState k1 = copy().apply(Gate.of(0, 0, Math.sqrt(gamma), 0, 0, 0, 0, 0), q);
        for (int k = 0; k < re.length; k++) {
            re[k] = k0.re[k] + k1.re[k];
            im[k] = k0.im[k] + k1.im[k];
        }
        return this;
    }

    private void addConjugated(Gate g, int q, double weight, double[] r, double[] i) {
        if (weight == 0) {
            return;
        }
        QState t = copy().apply(g, q);
        for (int k = 0; k < r.length; k++) {
            r[k] += weight * t.re[k];
            i[k] += weight * t.im[k];
        }
    }

    private static double[] scaled(double[] a, double s) {
        double[] out = new double[a.length];
        for (int k = 0; k < a.length; k++) {
            out[k] = a[k] * s;
        }
        return out;
    }

    /**
     * @param q     the qubit
     * @param theta the angle in the X-Z plane (observable cos θ Z + sin θ X; 0 = Z basis, π/2 = X basis)
     * @return the probability that measuring {@code q} along θ gives 1
     */
    public double probabilityOne(int q, double theta) {
        QState t = copy().apply(Gate.ry(-theta), q);
        double p = 0;
        for (int i = 0; i < dim; i++) {
            if ((i & (1 << q)) != 0) {
                p += t.re[i * dim + i];
            }
        }
        return Math.min(1, Math.max(0, p));
    }

    /**
     * Measures {@code q} along angle θ of the X-Z plane, samples the outcome and collapses the state.
     *
     * @param q     the qubit
     * @param theta the measurement angle (0 = Z, π/2 = X)
     * @param rng   the random source
     * @return the outcome, 0 or 1
     */
    public int measure(int q, double theta, Random rng) {
        apply(Gate.ry(-theta), q);
        int bit = 1 << q;
        double p1 = 0;
        for (int i = 0; i < dim; i++) {
            if ((i & bit) != 0) {
                p1 += re[i * dim + i];
            }
        }
        p1 = Math.min(1, Math.max(0, p1));
        int outcome = rng.nextDouble() < p1 ? 1 : 0;
        double norm = outcome == 1 ? p1 : 1 - p1;
        for (int r = 0; r < dim; r++) {
            for (int c = 0; c < dim; c++) {
                boolean keep = ((r & bit) != 0) == (outcome == 1) && ((c & bit) != 0) == (outcome == 1);
                if (!keep) {
                    re[r * dim + c] = 0;
                    im[r * dim + c] = 0;
                } else if (norm > 0) {
                    re[r * dim + c] /= norm;
                    im[r * dim + c] /= norm;
                }
            }
        }
        apply(Gate.ry(theta), q);
        return outcome;
    }

    /**
     * @param q      the qubit
     * @param xBasis {@code true} for the X basis, {@code false} for Z
     * @param rng    the random source
     * @return the outcome
     */
    public int measureBB84(int q, boolean xBasis, Random rng) {
        return measure(q, xBasis ? Math.PI / 2 : 0, rng);
    }

    /**
     * @param q     the qubit
     * @param psiRe real parts of ψ's two amplitudes
     * @param psiIm imaginary parts of ψ's two amplitudes
     * @return the fidelity ⟨ψ|ρ_q|ψ⟩ of the qubit's reduced state with ψ
     */
    public double fidelity(int q, double[] psiRe, double[] psiIm) {
        double[][] r = reduced(q);
        double f = 0;
        for (int a = 0; a < 2; a++) {
            for (int b = 0; b < 2; b++) {
                double cr = psiRe[a] * psiRe[b] + psiIm[a] * psiIm[b];
                double ci = psiRe[a] * psiIm[b] - psiIm[a] * psiRe[b];
                f += cr * r[0][a * 2 + b] - ci * r[1][a * 2 + b];
            }
        }
        return f;
    }

    /**
     * @param q the qubit
     * @return its reduced 2×2 density matrix as {real parts, imaginary parts}, row-major
     */
    public double[][] reduced(int q) {
        check(q);
        double[] r = new double[4];
        double[] i = new double[4];
        int bit = 1 << q;
        for (int other = 0; other < dim; other++) {
            if ((other & bit) != 0) {
                continue;
            }
            for (int a = 0; a < 2; a++) {
                for (int b = 0; b < 2; b++) {
                    int row = other | (a == 1 ? bit : 0);
                    int col = other | (b == 1 ? bit : 0);
                    r[a * 2 + b] += re[row * dim + col];
                    i[a * 2 + b] += im[row * dim + col];
                }
            }
        }
        return new double[][]{r, i};
    }

    /**
     * @param a one qubit
     * @param b the other qubit
     * @return the fidelity ⟨Φ+|ρ_ab|Φ+⟩ of the two qubits' reduced state with the Bell state
     */
    public double bellFidelity(int a, int b) {
        int ba = 1 << a;
        int bb = 1 << b;
        double f = 0;
        for (int other = 0; other < dim; other++) {
            if ((other & (ba | bb)) != 0) {
                continue;
            }
            int s00 = other;
            int s11 = other | ba | bb;
            f += re[s00 * dim + s00] + re[s11 * dim + s11] + re[s00 * dim + s11] + re[s11 * dim + s00];
        }
        return f / 2;
    }

    /** @return the trace (1 for a normalized state) */
    public double trace() {
        double t = 0;
        for (int i = 0; i < dim; i++) {
            t += re[i * dim + i];
        }
        return t;
    }

    private void check(int q) {
        if (q < 0 || q >= n) {
            throw new IllegalArgumentException("qubit " + q + " outside [0, " + n + ")");
        }
    }
}
