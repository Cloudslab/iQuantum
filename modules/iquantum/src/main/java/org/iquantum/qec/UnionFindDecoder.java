/*
 * Title:        iQuantum2 Toolkit
 * Description:  Simulation Toolkit for Modeling and Simulation of Quantum Computing Environments
 * Licence:      Apache License 2.0
 */

package org.iquantum.qec;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/**
 * The union-find decoder of Delfosse and Nickerson ("Almost-linear time decoding algorithm for topological
 * codes", Quantum 5, 595, 2021) for codes whose checks form a matching graph: every qubit is an edge between
 * the (at most two) checks it touches, and a qubit touching a single check is an edge to a shared boundary
 * vertex.
 * <p>
 * Clusters grow around the fired checks by half-edges until each one holds an even number of defects or
 * touches the boundary; the peeling decoder then finds a correction inside the grown region. It corrects every
 * error of weight up to {@code (d - 1) / 2} on surface and repetition codes.
 * <p>
 * By default clusters grow by <em>weighted growth</em>: in each round only the smallest odd clusters grow, as
 * Delfosse and Nickerson propose, which raises the code-capacity threshold of the surface code from about 9.2 %
 * to about 9.9 %. Plain growth, where every odd cluster grows each round, is available through the
 * three-argument constructor. The graph is stored in compressed adjacency arrays and decoding allocates only
 * primitive arrays.
 */
public final class UnionFindDecoder implements Decoder {

    private final int checks;
    private final int boundary;
    private final int[] edgeU;
    private final int[] edgeV;
    private final int[] edgeQubit;
    private final int[] incidentStart;
    private final int[] incidentEdges;
    private final boolean weightedGrowth;

    /**
     * A decoder with weighted growth.
     *
     * @param checkRows the check rows
     * @param n         the number of qubits
     * @throws IllegalArgumentException if a qubit touches more than two checks
     */
    public UnionFindDecoder(List<BitSet> checkRows, int n) {
        this(checkRows, n, true);
    }

    /**
     * @param checkRows      the check rows
     * @param n              the number of qubits
     * @param weightedGrowth grow only the smallest odd clusters in each round (true), or every odd cluster
     * @throws IllegalArgumentException if a qubit touches more than two checks
     */
    public UnionFindDecoder(List<BitSet> checkRows, int n, boolean weightedGrowth) {
        if (!isMatchingGraph(checkRows, n)) {
            throw new IllegalArgumentException("not a matching graph: some qubit touches more than two checks");
        }
        this.weightedGrowth = weightedGrowth;
        this.checks = checkRows.size();
        this.boundary = checks;
        List<int[]> edges = new ArrayList<>();
        for (int q = 0; q < n; q++) {
            List<Integer> touched = checksOf(checkRows, q);
            if (touched.size() == 2) {
                edges.add(new int[]{touched.get(0), touched.get(1), q});
            } else if (touched.size() == 1) {
                edges.add(new int[]{touched.get(0), boundary, q});
            }
        }
        int m = edges.size();
        edgeU = new int[m];
        edgeV = new int[m];
        edgeQubit = new int[m];
        int[] degree = new int[checks + 1];
        for (int e = 0; e < m; e++) {
            edgeU[e] = edges.get(e)[0];
            edgeV[e] = edges.get(e)[1];
            edgeQubit[e] = edges.get(e)[2];
            degree[edgeU[e]]++;
            degree[edgeV[e]]++;
        }
        incidentStart = new int[checks + 2];
        for (int v = 0; v <= checks; v++) {
            incidentStart[v + 1] = incidentStart[v] + degree[v];
        }
        incidentEdges = new int[incidentStart[checks + 1]];
        int[] fill = incidentStart.clone();
        for (int e = 0; e < m; e++) {
            incidentEdges[fill[edgeU[e]]++] = e;
            incidentEdges[fill[edgeV[e]]++] = e;
        }
    }

    /**
     * @param checkRows the check rows
     * @param n         the number of qubits
     * @return whether every qubit touches at most two checks
     */
    public static boolean isMatchingGraph(List<BitSet> checkRows, int n) {
        for (int q = 0; q < n; q++) {
            if (checksOf(checkRows, q).size() > 2) {
                return false;
            }
        }
        return true;
    }

    private static List<Integer> checksOf(List<BitSet> checkRows, int q) {
        List<Integer> out = new ArrayList<>(2);
        for (int c = 0; c < checkRows.size(); c++) {
            if (checkRows.get(c).get(q)) {
                out.add(c);
            }
        }
        return out;
    }

    /** @return whether this decoder grows only the smallest odd clusters in each round */
    public boolean isWeightedGrowth() {
        return weightedGrowth;
    }

    @Override
    public BitSet decode(BitSet syndrome) {
        int vertices = checks + 1;
        int[] parent = new int[vertices];
        int[] size = new int[vertices];
        boolean[] odd = new boolean[vertices];
        boolean[] touchesBoundary = new boolean[vertices];
        for (int v = 0; v < vertices; v++) {
            parent[v] = v;
            size[v] = 1;
            odd[v] = v < checks && syndrome.get(v);
        }
        touchesBoundary[boundary] = true;
        int[] support = new int[edgeU.length];
        int[] fused = new int[edgeU.length];
        boolean[] grow = new boolean[vertices];

        // 1. growth: grow odd clusters that do not touch the boundary by half an edge per round
        while (true) {
            int smallest = Integer.MAX_VALUE;
            for (int v = 0; v < vertices; v++) {
                if (parent[v] == v && odd[v] && !touchesBoundary[v]) {
                    smallest = Math.min(smallest, size[v]);
                }
            }
            if (smallest == Integer.MAX_VALUE) {
                break;
            }
            for (int v = 0; v < vertices; v++) {
                grow[v] = parent[v] == v && odd[v] && !touchesBoundary[v] && (!weightedGrowth || size[v] == smallest);
            }
            int nf = growRound(parent, grow, support, fused);
            if (nf < 0 && weightedGrowth) {
                // the smallest clusters are saturated: let every odd cluster grow this round
                for (int v = 0; v < vertices; v++) {
                    grow[v] = parent[v] == v && odd[v] && !touchesBoundary[v];
                }
                nf = growRound(parent, grow, support, fused);
            }
            if (nf < 0) {
                break;   // nothing left to grow into (isolated check): give up on that cluster
            }
            for (int i = 0; i < nf; i++) {
                union(parent, size, odd, touchesBoundary, edgeU[fused[i]], edgeV[fused[i]]);
            }
        }

        // 2. peeling: spanning forest of the grown region, then remove leaves while pushing defects to the root
        BitSet correction = new BitSet();
        boolean[] defect = new boolean[vertices];
        for (int v = 0; v < checks; v++) {
            defect[v] = syndrome.get(v);
        }
        boolean[] seen = new boolean[vertices];
        int[] parentEdge = new int[vertices];
        int[] order = new int[vertices];
        int count = 0;
        for (int i = 0; i < vertices; i++) {
            int root = i == 0 ? boundary : i - 1;        // root the boundary's tree at the boundary
            if (seen[root]) {
                continue;
            }
            seen[root] = true;
            parentEdge[root] = -1;
            int head = count;
            order[count++] = root;
            while (head < count) {
                int v = order[head++];
                for (int k = incidentStart[v]; k < incidentStart[v + 1]; k++) {
                    int e = incidentEdges[k];
                    if (support[e] < 2) {
                        continue;
                    }
                    int w = edgeU[e] == v ? edgeV[e] : edgeU[e];
                    if (!seen[w]) {
                        seen[w] = true;
                        parentEdge[w] = e;
                        order[count++] = w;
                    }
                }
            }
        }
        for (int i = count - 1; i >= 0; i--) {
            int v = order[i];
            int e = parentEdge[v];
            if (e < 0 || !defect[v]) {
                continue;
            }
            int p = edgeU[e] == v ? edgeV[e] : edgeU[e];
            correction.flip(edgeQubit[e]);
            defect[v] = false;
            defect[p] = !defect[p];
        }
        return correction;
    }

    /**
     * Grows every cluster whose root is marked by half an edge along each of its unsaturated edges.
     *
     * @return the number of edges that became fully grown, or -1 if nothing grew
     */
    private int growRound(int[] parent, boolean[] grow, int[] support, int[] fused) {
        int nf = 0;
        boolean grew = false;
        for (int v = 0; v <= checks; v++) {
            if (!grow[find(parent, v)]) {
                continue;
            }
            for (int k = incidentStart[v]; k < incidentStart[v + 1]; k++) {
                int e = incidentEdges[k];
                if (support[e] >= 2) {
                    continue;
                }
                support[e]++;
                grew = true;
                if (support[e] == 2) {
                    fused[nf++] = e;
                }
            }
        }
        return grew ? nf : -1;
    }

    private static int find(int[] parent, int v) {
        while (parent[v] != v) {
            parent[v] = parent[parent[v]];
            v = parent[v];
        }
        return v;
    }

    private static void union(int[] parent, int[] size, boolean[] odd, boolean[] touchesBoundary, int a, int b) {
        int ra = find(parent, a);
        int rb = find(parent, b);
        if (ra == rb) {
            return;
        }
        if (size[ra] < size[rb]) {
            int t = ra;
            ra = rb;
            rb = t;
        }
        parent[rb] = ra;
        size[ra] += size[rb];
        odd[ra] ^= odd[rb];
        touchesBoundary[ra] |= touchesBoundary[rb];
    }

    @Override
    public String name() {
        return weightedGrowth ? "union-find" : "union-find (plain growth)";
    }
}
