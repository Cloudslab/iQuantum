package org.iquantum.qec;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.BitSet;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QecTest {

    @ParameterizedTest
    @ValueSource(ints = {3, 5, 7, 9})
    void rotatedSurfaceCodeHasTheExpectedLayout(int d) {
        CssCode code = CodeLibrary.rotatedSurface(d);
        assertEquals(d * d, code.dataQubits());
        assertEquals(d * d - 1, code.ancillaQubits());
        assertEquals(2 * d * d - 1, code.physicalQubits());
        assertEquals((d * d - 1) / 2, code.hx().size());
        assertEquals((d * d - 1) / 2, code.hz().size());
        assertInstanceOf(UnionFindDecoder.class, Decoder.forXErrors(code));
        assertInstanceOf(UnionFindDecoder.class, Decoder.forZErrors(code));
    }

    @Test
    void smallCodesAreValidAndUseLookupTables() {
        assertEquals("steane [[7,1,3]]", CodeLibrary.steane().toString());
        assertEquals(13, CodeLibrary.steane().physicalQubits());
        assertEquals(17, CodeLibrary.shor().physicalQubits());
        assertInstanceOf(LookupTableDecoder.class, Decoder.forXErrors(CodeLibrary.steane()));
        assertEquals(CodeLibrary.rotatedSurface(5).name(), CodeLibrary.byName("surface-d5").name());
        assertEquals(CodeLibrary.repetition(7).name(), CodeLibrary.byName("repetition-d7").name());
    }

    @Test
    void invalidCodesAreRejected() {
        // X and Z checks that overlap on a single qubit anticommute
        assertThrows(IllegalArgumentException.class, () -> new CssCode("bad", 2, 1,
                List.of(GF2.row(2, 0)), List.of(GF2.row(2, 0)), GF2.row(2, 1), GF2.row(2, 1)));
        assertThrows(IllegalArgumentException.class, () -> CodeLibrary.rotatedSurface(4));
        assertThrows(IllegalArgumentException.class, () -> CodeLibrary.repetition(1));
        assertThrows(IllegalArgumentException.class, () -> CodeLibrary.byName("toric"));
    }

    /** Every error of weight up to (d-1)/2 must be corrected, for X, Z and Y errors alike. */
    @ParameterizedTest
    @ValueSource(strings = {"surface-d3", "surface-d5", "surface-d7", "steane", "shor", "repetition-d5"})
    void correctsEveryErrorUpToHalfTheDistance(String name) {
        CssCode code = CodeLibrary.byName(name);
        Decoder dx = Decoder.forXErrors(code);
        Decoder dz = Decoder.forZErrors(code);
        int n = code.dataQubits();
        int t = (code.distance() - 1) / 2;
        boolean phaseProtected = !code.hx().isEmpty();
        int[] idx = new int[t];
        checkAll(code, dx, dz, n, t, 0, 0, idx, phaseProtected);
    }

    /** Plain growth keeps the same guarantee. */
    @ParameterizedTest
    @ValueSource(ints = {3, 5, 7})
    void plainGrowthAlsoCorrectsEveryErrorUpToHalfTheDistance(int d) {
        CssCode code = CodeLibrary.rotatedSurface(d);
        int n = code.dataQubits();
        Decoder dx = new UnionFindDecoder(code.hz(), n, false);
        Decoder dz = new UnionFindDecoder(code.hx(), n, false);
        assertFalse(((UnionFindDecoder) dx).isWeightedGrowth());
        checkAll(code, dx, dz, n, (d - 1) / 2, 0, 0, new int[(d - 1) / 2], true);
    }

    private static void checkAll(CssCode code, Decoder dx, Decoder dz, int n, int t, int depth, int from,
                                 int[] idx, boolean phaseProtected) {
        if (depth > 0) {
            BitSet support = new BitSet(n);
            for (int i = 0; i < depth; i++) {
                support.set(idx[i]);
            }
            BitSet none = new BitSet(n);
            assertFalse(QecSimulator.decodeFails(code, support, none, dx, dz), code + " X error " + support);
            if (phaseProtected) {
                assertFalse(QecSimulator.decodeFails(code, none, support, dx, dz), code + " Z error " + support);
                assertFalse(QecSimulator.decodeFails(code, support, support, dx, dz), code + " Y error " + support);
            }
        }
        if (depth == t) {
            return;
        }
        for (int q = from; q < n; q++) {
            idx[depth] = q;
            checkAll(code, dx, dz, n, t, depth + 1, q + 1, idx, phaseProtected);
        }
    }

    @Test
    void aLogicalOperatorIsALogicalFailureAndAStabilizerIsNot() {
        CssCode code = CodeLibrary.rotatedSurface(3);
        assertTrue(code.syndromeOfX(code.lx()).isEmpty());
        assertTrue(code.isLogicalXFailure(code.lx()));
        assertTrue(code.isLogicalZFailure(code.lz()));
        // a Z error shaped like a Z-type stabilizer (and an X error shaped like an X-type one) is harmless
        assertFalse(code.isLogicalZFailure(code.hz().get(0)));
        assertFalse(code.isLogicalXFailure(code.hx().get(0)));
    }

    @Test
    void repetitionMonteCarloMatchesTheExactFormula() {
        CssCode code = CodeLibrary.repetition(5);
        QecSimulator.Result r = QecSimulator.run(code, QecSimulator.PauliChannel.BIT_FLIP, 0.1, 200_000, 7);
        double exact = LogicalErrorModel.repetition(0.1, 5);
        assertEquals(0.00856, exact, 1e-5);
        assertEquals(exact, r.logicalErrorRate(), 5 * r.standardError() + 1e-4);
        double[] ci = r.wilson95();
        assertTrue(ci[0] <= r.logicalErrorRate() && r.logicalErrorRate() <= ci[1]);
    }

    @Test
    void resultsAreTheSameOnAnyNumberOfThreads() {
        CssCode code = CodeLibrary.rotatedSurface(5);
        Decoder dx = Decoder.forXErrors(code);
        Decoder dz = Decoder.forZErrors(code);
        QecSimulator.PauliChannel dep = QecSimulator.PauliChannel.DEPOLARIZING;
        long one = QecSimulator.run(code, dep, 0.08, 100_000, 5, dx, dz, 1).failures();
        assertEquals(one, QecSimulator.run(code, dep, 0.08, 100_000, 5, dx, dz, 4).failures());
        assertEquals(one, QecSimulator.run(code, dep, 0.08, 100_000, 5, dx, dz, 7).failures());
        assertTrue(one > 0);
    }

    /** The fast sampling engine agrees with sampling every qubit and decoding through {@code decodeFails}. */
    @Test
    void fastEngineAgreesWithTheReferencePath() {
        CssCode code = CodeLibrary.rotatedSurface(5);
        Decoder dx = Decoder.forXErrors(code);
        Decoder dz = Decoder.forZErrors(code);
        double p = 0.06;
        int trials = 120_000;
        Random rng = new Random(3);
        long reference = 0;
        for (int t = 0; t < trials; t++) {
            BitSet x = new BitSet();
            BitSet z = new BitSet();
            for (int q = 0; q < code.dataQubits(); q++) {
                if (rng.nextDouble() < p) {
                    int pauli = rng.nextInt(3);
                    if (pauli != 2) {
                        x.set(q);
                    }
                    if (pauli != 0) {
                        z.set(q);
                    }
                }
            }
            if (QecSimulator.decodeFails(code, x, z, dx, dz)) {
                reference++;
            }
        }
        long fast = QecSimulator.run(code, QecSimulator.PauliChannel.DEPOLARIZING, p, trials, 4, dx, dz, 2)
                .failures();
        double a = (double) reference / trials;
        double b = (double) fast / trials;
        double pooled = (reference + fast) / (2.0 * trials);
        double se = Math.sqrt(2 * pooled * (1 - pooled) / trials);
        assertTrue(Math.abs(a - b) < 4.5 * se, "reference " + a + " vs fast " + b);
    }

    @Test
    void largerSurfaceCodesWinBelowThresholdAndLoseAboveIt() {
        QecSimulator.PauliChannel bf = QecSimulator.PauliChannel.BIT_FLIP;
        CssCode d3 = CodeLibrary.rotatedSurface(3);
        CssCode d5 = CodeLibrary.rotatedSurface(5);
        QecSimulator.Result low3 = QecSimulator.run(d3, bf, 0.03, 40_000, 1);
        QecSimulator.Result low5 = QecSimulator.run(d5, bf, 0.03, 40_000, 2);
        assertTrue(low5.logicalErrorRate() < low3.logicalErrorRate(), low3 + " vs " + low5);
        assertTrue(low3.belowBreakEven());
        QecSimulator.Result high3 = QecSimulator.run(d3, bf, 0.25, 20_000, 3);
        QecSimulator.Result high5 = QecSimulator.run(d5, bf, 0.25, 20_000, 4);
        assertTrue(high5.logicalErrorRate() > high3.logicalErrorRate(), high3 + " vs " + high5);
    }

    @Test
    void depolarizingNoiseIsHandledOnBothSectors() {
        QecSimulator.Result r = QecSimulator.run(CodeLibrary.steane(), QecSimulator.PauliChannel.DEPOLARIZING,
                0.01, 50_000, 11);
        // leading order: two errors among 7 qubits, most of which are uncorrectable
        assertTrue(r.logicalErrorRate() < LogicalErrorModel.distanceThree(7, 0.01) * 1.2, r.toString());
        assertTrue(r.logicalErrorRate() > 0);
        assertTrue(r.belowBreakEven());
    }

    @Test
    void thresholdEstimateIsNearTheKnownUnionFindValue() {
        double[] ps = {0.05, 0.07, 0.09, 0.11, 0.13, 0.15};
        QecSimulator.Threshold th = QecSimulator.threshold(CodeLibrary::rotatedSurface, 3, 7,
                QecSimulator.PauliChannel.BIT_FLIP, ps, 6_000, 99);
        // union-find on the code-capacity bit-flip model has a threshold of about 9.9%
        assertTrue(th.threshold() > 0.06 && th.threshold() < 0.14, "threshold " + th.threshold());
    }

    @Test
    void analyticModelsBehave() {
        assertEquals(0.1 * Math.pow(0.1, 2), LogicalErrorModel.surfaceCodePerRound(1e-3, 3), 1e-12);
        assertTrue(LogicalErrorModel.surfaceCodePerRound(1e-3, 7) < LogicalErrorModel.surfaceCodePerRound(1e-3, 5));
        assertEquals(0.5, LogicalErrorModel.surfaceCodePerRound(0.5, 3));
        assertEquals(35e-9, LogicalErrorModel.distill15to1(1e-3), 1e-15);
        assertEquals(1e-4, LogicalErrorModel.concatenated(1e-3, 1e-2, 1), 1e-15);
        assertEquals(0.0, LogicalErrorModel.repetition(0.0, 3));
        assertEquals(1.0, LogicalErrorModel.repetition(1.0, 3));
    }

    @Test
    void plannerSizesAFaultTolerantWorkload() {
        FaultTolerantPlanner planner = new FaultTolerantPlanner();
        FaultTolerantPlanner.Workload w = new FaultTolerantPlanner.Workload(100, 1_000, 10_000, 0.01);
        FaultTolerantPlanner.PhysicalProfile big = new FaultTolerantPlanner.PhysicalProfile(1e-3, 1e-6, 10_000_000);
        FaultTolerantPlanner.Plan plan = planner.plan(w, big);
        assertTrue(plan.feasible(), plan.reason());
        assertTrue(plan.distance() >= 11 && plan.distance() <= 31 && plan.distance() % 2 == 1, "d=" + plan.distance());
        assertTrue(plan.totalLogicalError() <= 0.01);
        assertTrue(plan.distillationLevels() >= 1);
        assertEquals((long) (plan.dataTiles() + plan.factoryTiles()) * 2L * plan.distance() * plan.distance(),
                plan.physicalQubits());

        FaultTolerantPlanner.Plan strict = planner.plan(new FaultTolerantPlanner.Workload(100, 1_000, 10_000, 1e-6), big);
        assertTrue(strict.distance() > plan.distance());
        assertTrue(strict.physicalQubits() > plan.physicalQubits());

        FaultTolerantPlanner.Plan small = planner.plan(w, new FaultTolerantPlanner.PhysicalProfile(1e-3, 1e-6, 156));
        assertFalse(small.feasible());
        assertTrue(small.reason().startsWith("needs"));

        FaultTolerantPlanner.Plan noisy = planner.plan(w, new FaultTolerantPlanner.PhysicalProfile(0.02, 1e-6, 10_000_000));
        assertFalse(noisy.feasible());
        assertTrue(noisy.reason().contains("threshold"));
    }
}
