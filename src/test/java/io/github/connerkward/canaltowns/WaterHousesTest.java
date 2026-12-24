package io.github.connerkward.canaltowns;

import static org.junit.jupiter.api.Assertions.*;

import io.github.connerkward.tradewindlib.*;
import java.util.*;
import org.junit.jupiter.api.Test;

/** MM-595: the waterside houses take their cells from the plan without cutting a street, narrowing a road or reaching into the canal. */
class WaterHousesTest {
    static final int[] RIVERS = {6, 14, 24, 40}, BANKS = {-10, 0, 7, 20};

    static Plan plan(int river, int bankV) {
        int[] bank = new int[Plan.NU / 16]; Arrays.fill(bank, bankV);
        return Plan.layout(bank, river);
    }

    static boolean walk(Plan p, int u, int v) { byte t = p.get(u, v); return Plan.isWalk(t) || t == Plan.PATH || t == Plan.LANDING || t == Plan.STAIR; }

    /** Walkable cells reachable from the centre street, canal bridges counted as crossings. */
    static Set<Long> reach(Plan p, List<WaterHouses.Spot> spots) {
        Set<Long> solid = new HashSet<>();
        for (var s : spots) for (int a = 0; a < WaterHouses.width(s.kind()); a++) for (int d = s.kind() == WaterHouses.ARCADE ? 5 : 0; d < WaterHouses.depth(s.kind()); d++) solid.add(key(s.u(a, d), s.v(a, d)));
        Set<Long> seen = new HashSet<>();
        Deque<int[]> open = new ArrayDeque<>(List.of(new int[]{0, p.q + 21}));
        while (!open.isEmpty()) {
            int[] c = open.pop();
            if (solid.contains(key(c[0], c[1])) || !(walk(p, c[0], c[1]) || p.get(c[0], c[1]) == Plan.BRIDGE || onBridge(p, c[0], c[1])) || !seen.add(key(c[0], c[1]))) continue;
            for (int[] s : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) open.push(new int[]{c[0] + s[0], c[1] + s[1]});
        }
        return seen;
    }
    static boolean onBridge(Plan p, int u, int v) {
        for (Plan.BridgeSpot b : p.bridges) if (Math.abs(b.alongU() ? v - b.v() : u - b.u()) <= 1 && Math.abs(b.alongU() ? u - b.u() : v - b.v()) <= 6) return true;
        return false;
    }
    static long key(int u, int v) { return (long) u << 32 | (v & 0xffffffffL); }

    @Test void sixHousesOnTheCanalsEdgeAndNoneInIt() {
        for (int r : RIVERS) for (int b : BANKS) {
            Plan before = plan(r, b), p = plan(r, b);
            List<WaterHouses.Spot> spots = WaterHouses.lay(p);
            assertEquals(6, spots.size(), "river " + r + " bank " + b);
            Set<Long> taken = new HashSet<>();
            for (var s : spots) for (int a = 0; a < WaterHouses.width(s.kind()); a++) {
                assertEquals(Plan.CANAL, before.get(s.u(a, -1), s.v(a, -1)), "water in front of " + s + " at a " + a);
                for (int d = 0; d < WaterHouses.depth(s.kind()); d++) {
                    int u = s.u(a, d), v = s.v(a, d);
                    byte t = before.get(u, v);
                    assertTrue(t != Plan.CANAL && t != Plan.RIVER && t != Plan.NONE && t != Plan.BRIDGE && t != Plan.MARKET, s + " stands on " + t + " at " + u + "," + v);
                    assertFalse(onBridge(before, u, v), s + " stands in a bridge's way");
                    assertTrue(taken.add(key(u, v)), "two houses share " + u + "," + v);
                }
            }
        }
    }

    @Test void everyStreetIsStillReachedOnFoot() {
        for (int r : RIVERS) for (int b : BANKS) {
            Plan p = plan(r, b);
            List<WaterHouses.Spot> spots = WaterHouses.lay(p);
            Set<Long> seen = reach(p, spots);
            for (int u = Plan.U0; u < Plan.U1; u++) for (int v = p.q; v <= p.vEnd; v++)
                if (p.get(u, v) == Plan.STREET) assertTrue(seen.contains(key(u, v)), "river " + r + " bank " + b + ": street cut off at " + u + "," + v);
            for (var s : spots) {
                int a = s.kind() == WaterHouses.WATER_DOOR ? 8 : 4, d = s.kind() == WaterHouses.WATER_DOOR ? 11 : 4;
                assertTrue(seen.contains(key(s.u(a, d), s.v(a, d))), "no street at the door of " + s);
            }
        }
    }

    @Test void everyRoadEntryStillPassesAWagon() {
        for (int r : RIVERS) for (int b : BANKS) {
            Plan p = plan(r, b);
            WaterHouses.lay(p);
            for (EntryInventoryTest.Entry e : EntryInventoryTest.entries(p)) assertTrue(e.ok(), "river " + r + " bank " + b + ": " + e);
        }
    }

    @Test void aPlanWithoutCanalsGetsNone() {
        Plan p = RiverCrossing.farPlan();
        assertTrue(WaterHouses.lay(p).isEmpty());
        for (byte t : new byte[]{Plan.BRIDGE}) for (int u = -24; u < 24; u++) for (int v = 0; v <= 22; v++) assertNotEquals(t, p.get(u, v));
    }

    @Test void theFarBankGetsTheSameHousesAtItsOwnRows() {
        Plan p = plan(24, 0);
        List<WaterHouses.Spot> spots = WaterHouses.lay(p);
        Plan far = RiverCrossing.mirror(p, 24, p.vEnd - p.q);
        for (var s : WaterHouses.shift(spots, p.q)) {
            assertEquals(Plan.CANAL, far.get(s.u(4, -1), s.v(4, -1)), "water in front of " + s);
            assertEquals(Plan.BRIDGE, far.get(s.u(4, 7), s.v(4, 7)), "cells kept free for " + s);
        }
    }
}
