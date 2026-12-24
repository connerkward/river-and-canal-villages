// Conner Ward via Opus 5.6 2026
package io.github.connerkward.canaltowns;

import static org.junit.jupiter.api.Assertions.*;

import io.github.connerkward.tradewindlib.Plan;
import io.github.connerkward.tradewindlib.TownWallPiece;
import io.github.connerkward.tradewindlib.WallRing;
import java.util.ArrayDeque;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/**
 * MM-270: the widths of a canal town's streets, measured on the plan by street and not on every paved cell of a scene. A wagon needs a 4-wide corridor: a cell counts
 * when a 4 x 4 square of street fits over it, and the wagon's way is what such a square reaches by sliding. Bridges count with their 5-wide deck, without the parapets.
 */
class StreetWidthTest {
    private static final int WAGON = 4;
    private static final int[] RIVERS = {6, 14, 24, 40}, BANKS = {-10, 0, 7, 20};

    private static boolean[][] street(Plan p) {
        boolean[][] s = new boolean[Plan.NU][Plan.NV];
        for (int u = Plan.U0; u < Plan.U1; u++) for (int v = Plan.V0; v < Plan.V1; v++) {
            byte t = p.get(u, v);
            s[u - Plan.U0][v - Plan.V0] = t == Plan.STREET || t == Plan.MARKET || t == Plan.BRIDGE;
        }
        for (Plan.BridgeSpot b : p.bridges) for (int a = -14; a <= 14; a++) for (int w = -3; w <= 3; w++) {
            int u = b.alongU() ? b.u() + a : b.u() + w, v = b.alongU() ? b.v() + w : b.v() + a;
            if (!Plan.in(u, v)) continue;
            if (Math.abs(w) < 3) s[u - Plan.U0][v - Plan.V0] = true;
            else if (p.get(u, v) == Plan.BRIDGE) s[u - Plan.U0][v - Plan.V0] = false;
        }
        return s;
    }

    /** Cells a WAGON x WAGON square covers while it slides over street from the square that starts at (u, v). */
    private static boolean[][] reach(boolean[][] s, int u, int v) {
        boolean[][] seen = new boolean[Plan.NU][Plan.NV], out = new boolean[Plan.NU][Plan.NV];
        ArrayDeque<int[]> q = new ArrayDeque<>();
        q.add(new int[] {u - Plan.U0, v - Plan.V0});
        while (!q.isEmpty()) {
            int[] c = q.poll();
            if (c[0] < 0 || c[1] < 0 || c[0] + WAGON > Plan.NU || c[1] + WAGON > Plan.NV || seen[c[0]][c[1]]) continue;
            seen[c[0]][c[1]] = true;
            boolean fits = true;
            for (int x = 0; x < WAGON; x++) for (int y = 0; y < WAGON; y++) fits &= s[c[0] + x][c[1] + y];
            if (!fits) continue;
            for (int x = 0; x < WAGON; x++) for (int y = 0; y < WAGON; y++) out[c[0] + x][c[1] + y] = true;
            q.add(new int[] {c[0] + 1, c[1]}); q.add(new int[] {c[0] - 1, c[1]}); q.add(new int[] {c[0], c[1] + 1}); q.add(new int[] {c[0], c[1] - 1});
        }
        return out;
    }

    private static boolean at(boolean[][] r, int u, int v) { return r[u - Plan.U0][v - Plan.V0]; }

    @Test void aWagonGetsFromTheRoadGateToTheMarketTheQuayAndBothSideGates() {
        for (int river : RIVERS) for (int bankV : BANKS) {
            int[] bank = new int[10]; Arrays.fill(bank, bankV);
            Plan p = Plan.layout(bank, river);
            String town = "river " + river + ", bank " + bankV;
            boolean[][] r = reach(street(p), -2, p.vEnd - WAGON + 1);
            assertTrue(at(r, 0, p.vEnd), "road gate, " + town);
            assertTrue(at(r, 0, (p.marketV0 + p.marketV1) / 2), "market, " + town);
            assertTrue(at(r, 0, p.q + 2), "waterfront, " + town);
            for (int v = p.q + 20; v <= p.q + 23; v++) {
                assertTrue(at(r, -Plan.HALF, v), "left end of the cross street, " + town);
                assertTrue(at(r, Plan.HALF - 1, v), "right end of the cross street, " + town);
            }
        }
    }

    /** The narrow opening beside a corner tower (-3115, -1744 in bridge-town-b) is the waterfront street's end: a gate for people, the wagons' is the cross street's. */
    @Test void theWaterfrontEndIsAFootGateAndTheCrossStreetEndAWagonGate() {
        int[] bank = new int[10];
        bank[0] = bank[1] = -6;   // the bank path outside lies lower than the quay: where it is level with it the opening is wider
        Plan p = Plan.layout(bank, 24);
        int[] cells = WallRing.ringCells(p);
        int uL = -Plan.HALF - 1, foot = 0, wagon = 0;
        java.util.Map<Integer, Integer> type = new java.util.HashMap<>();
        for (int i = 0; i < cells.length; i += 3) if (cells[i] == uL) type.put(cells[i + 1], cells[i + 2]);   // the tower is added last
        for (var e : type.entrySet()) if (e.getValue() == TownWallPiece.GATE) { if (e.getKey() < p.q + 10) foot++; else wagon++; }
        assertEquals(TownWallPiece.TOWER, type.get(p.q));
        assertEquals(3, foot);    // the 4-wide street less the row the tower stands on; the tower's own bulk takes one more
        assertEquals(WAGON, wagon);
    }
}
