package io.github.connerkward.canaltowns;

import static org.junit.jupiter.api.Assertions.*;

import io.github.connerkward.tradewindlib.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class WallLayoutTest {
    static final int W = TownWallPiece.WALL, G = TownWallPiece.GATE, T = TownWallPiece.TOWER;

    /** The ring TownWallPiece.of lays out: sides at uL/uR from v=0 to vB, the back row, a gate in the middle of the back and of each side. */
    static int[] ring(int uL, int uR, int vB) {
        List<Integer> o = new ArrayList<>();
        for (int v = 0; v <= vB; v++) { boolean g = Math.abs(v - vB / 2) <= 1; add(o, uL, v, g ? G : W); add(o, uR, v, g ? G : W); }
        for (int u = uL + 1; u <= uR - 1; u++) add(o, u, vB, Math.abs(u - (uL + uR) / 2) <= 1 ? G : W);
        add(o, uL, 0, T); add(o, uR, 0, T); add(o, uL, vB, T); add(o, uR, vB, T);
        return o.stream().mapToInt(i -> i).toArray();
    }
    static void add(List<Integer> o, int u, int v, int t) { o.add(u); o.add(v); o.add(t); }

    @Test void ringIsOnePathStartToEnd() {
        WallLayout l = new WallLayout(ring(-30, 30, 80));
        assertEquals(2 * 81 + 59, l.n, "every ring cell once: two sides of 81, back row of 59 between the corners");
        for (int i = 1; i < l.n; i++) assertEquals(1, Math.abs(l.u[i] - l.u[i - 1]) + Math.abs(l.v[i] - l.v[i - 1]), "consecutive cells touch at " + i);
    }

    @Test void flightsAreDisjointAndAccessIsFrequent() {
        WallLayout l = new WallLayout(ring(-30, 30, 80));
        l.plan(3, (a, b) -> true);
        boolean[] used = new boolean[l.n];
        List<Integer> tops = new ArrayList<>();
        for (int[] f : l.flights) {
            for (int k = 0; k < f[2]; k++) { int i = f[0] + f[1] * k; assertFalse(used[i], "flight cells overlap at " + i); used[i] = true; assertFalse(l.covered[i]); }
            if (f[3] != WallLayout.TOWER_FLIGHT) tops.add(f[0] + f[1] * (f[2] - 1));
        }
        tops.add(-1); tops.add(l.n); java.util.Collections.sort(tops);
        for (int k = 0; k + 1 < tops.size(); k++) assertTrue(tops.get(k + 1) - tops.get(k) <= WallLayout.SPACING, "ground access gap " + (tops.get(k + 1) - tops.get(k)) + " after cell " + tops.get(k));
        assertTrue(l.flights.stream().filter(f -> f[3] == WallLayout.TOWER_FLIGHT).count() >= 6, "towers get flights");
        assertTrue(l.flights.stream().anyMatch(f -> f[3] == WallLayout.GATE_FLIGHT), "gates get flights");
    }

    @Test void heightsStepByAtMostOneAndFlightsStayFlat() {
        WallLayout l = new WallLayout(ring(-30, 30, 80));
        l.plan(3, (a, b) -> true);
        int[] target = new int[l.n], lowest = new int[l.n];
        for (int i = 0; i < l.n; i++) { target[i] = 68 + (i * 7 % 23 > 11 ? 6 : 0) + (i / 40); lowest[i] = 68; }   // a ragged, rising profile
        int[] t = l.heights(target, lowest);
        for (int i = 1; i < l.n; i++) assertTrue(Math.abs(t[i] - t[i - 1]) <= 1, "step > 1 at " + i);
        for (int[] f : l.flights) for (int k = 1; k < f[2]; k++) assertEquals(t[f[0]], t[f[0] + f[1] * k], "flight window not flat");
        for (int i = 0; i < l.n; i++) assertTrue(t[i] >= lowest[i]);
    }
}
