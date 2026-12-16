package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.*;

import io.github.connerkward.tradewindlib.BridgeGen;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The gorge bridge must be walkable rim to rim with 2 blocks of headroom, and must never stand anything on the gorge
 * floor (docs/research/2026-12-09-realistic-spans.md: spring the arch from the walls, never legs from the floor).
 */
class GorgeGenTest {

    /** {@code pad} approach rows at the rim, {@code width} gorge rows {@code depth} below it. */
    static int[] gorge(int pad, int width, int depth) {
        int[] t = new int[pad * 2 + width];
        for (int i = 0; i < t.length; i++) t[i] = (i < pad || i >= pad + width) ? 0 : -depth + (i % 3 == 0 ? 1 : 0);
        return t;
    }

    static boolean solid(BridgeGen.Cell c) {
        return c != null && !c.air() && !c.id().contains("carpet") && !c.id().contains("fence")
                && !c.id().contains("scaffolding") && !c.id().contains("lantern") && !c.id().startsWith("$spawn");
    }

    @Test void walkableAcrossTheGorge() {
        for (String kind : new String[]{GorgeGen.ANCIENT, GorgeGen.ILLAGER})
            for (int width : new int[]{10, 16, 24, 32, 44})
                for (long seed = 1; seed <= 5; seed++) {
                    int[] top = gorge(6, width, 22);
                    BridgeGen.Wood w = new BridgeGen.Wood("spruce", kind.equals(GorgeGen.ILLAGER));
                    BridgeGen.Grid g = GorgeGen.bridge(new GorgeGen.Bridge(top, 0, seed, kind, w,
                            kind.equals(GorgeGen.ILLAGER) ? 0.85 : 0.7));
                    int prev = Integer.MIN_VALUE;
                    for (int s = 0; s < top.length; s++) {
                        int deck = Integer.MIN_VALUE;
                        for (int y = 8; y >= -40; y--) if (solid(g.get(0, s, y))) { deck = y; break; }
                        assertTrue(deck != Integer.MIN_VALUE, kind + " w" + width + " s" + seed + ": no deck at row " + s);
                        assertTrue(prev == Integer.MIN_VALUE || Math.abs(deck - prev) <= 1,
                                kind + " w" + width + " s" + seed + ": step " + prev + "->" + deck + " at row " + s);
                        for (int a = 1; a <= 2; a++) {
                            BridgeGen.Cell c = g.get(0, s, deck + a);
                            assertTrue(c == null || c.air(), kind + " w" + width + " s" + seed + ": blocked at row " + s + " +" + a);
                        }
                        prev = deck;
                    }
                }
    }

    /** Nothing builder-made sits near the gorge floor: the ring springs from the walls, it is not a pier to the bed. */
    @Test void nothingStandsOnTheGorgeFloor() {
        int depth = 22;
        for (String kind : new String[]{GorgeGen.ANCIENT, GorgeGen.ILLAGER}) for (long seed = 1; seed <= 5; seed++) {
            int[] top = gorge(6, 28, depth);
            BridgeGen.Wood w = new BridgeGen.Wood("spruce", kind.equals(GorgeGen.ILLAGER));
            BridgeGen.Grid g = GorgeGen.bridge(new GorgeGen.Bridge(top, 0, seed, kind, w, 0.8));
            int floor = -depth + 1;
            for (int x = -6; x <= 6; x++) for (int z = -2; z <= top.length + 2; z++) {
                for (int y = floor + 1; y < floor + 4; y++) {
                    BridgeGen.Cell c = g.get(x, z, y);
                    assertFalse(solid(c), kind + " seed " + seed + ": block at y " + y + " near the floor (" + x + "," + z + ")");
                }
            }
        }
    }

    /** Half-block floor height (in half-blocks relative to y=0), matching walk.py's stair/full-block model. */
    static int halfTop(BridgeGen.Cell c, int y) {
        return y * 2 + 2;
    }

    @Test void walkableWithSlopedRimsAndHalfBlockSteps() {
        int[][] rims = {
                {0, 0, 0, 0, 0, 0},
                {3, 2, 1, 0, -1, -2},
                {-2, -2, -1, -1, 0, 0},
                {2, 2, 1, 0, 1, 2},
        };
        for (String kind : new String[]{GorgeGen.ANCIENT, GorgeGen.ILLAGER}) {
            for (int[] rim : rims) {
                int[] top = new int[rim.length * 2 + 16];
                for (int i = 0; i < rim.length; i++) {
                    top[i] = rim[i];
                    top[top.length - 1 - i] = rim[rim.length - 1 - i];
                }
                for (int i = rim.length; i < top.length - rim.length; i++) top[i] = -18;
                BridgeGen.Wood w = new BridgeGen.Wood("spruce", kind.equals(GorgeGen.ILLAGER));
                BridgeGen.Grid g = GorgeGen.bridge(new GorgeGen.Bridge(top, 0, 42L, kind, w, 0.85));
                for (int s = 1; s < top.length; s++) {
                    int yA = -99, yB = -99;
                    BridgeGen.Cell cA = null, cB = null;
                    for (int y = 8; y >= -40; y--) { BridgeGen.Cell c = g.get(0, s - 1, y); if (solid(c)) { yA = y; cA = c; break; } }
                    for (int y = 8; y >= -40; y--) { BridgeGen.Cell c = g.get(0, s, y); if (solid(c)) { yB = y; cB = c; break; } }
                    assertTrue(yA != -99 && yB != -99, kind + " missing deck at row " + s);
                    if (yA != yB) {
                        // A height difference of 1 full block must have a stair at the higher row facing toward it (step <= 1 half-block).
                        assertTrue(Math.abs(yB - yA) == 1, kind + " step > 1 at row " + s + ": " + yA + "->" + yB);
                        BridgeGen.Cell hi = yB > yA ? cB : cA;
                        assertTrue(hi.id().contains("_stairs"), kind + " 1-block jump without stair at row " + s + ": " + hi.id());
                    }
                }
            }
        }
    }

    @Test void noFloatingFencesAndNoForbiddenMaterials() {
        for (String kind : new String[]{GorgeGen.ANCIENT, GorgeGen.ILLAGER}) {
            for (long seed = 1; seed <= 5; seed++) {
                final long fseed = seed;
                int[] top = gorge(6, 20, 18);
                BridgeGen.Wood w = new BridgeGen.Wood("spruce", kind.equals(GorgeGen.ILLAGER));
                BridgeGen.Grid g = GorgeGen.bridge(new GorgeGen.Bridge(top, 0, seed, kind, w, 0.85));
                g.each((x, z, y, c) -> {
                    if (c.air()) return;
                    String id = c.id();
                    assertFalse(id.contains("glass") || id.contains("deepslate") || id.contains("blackstone")
                            || id.contains("nether_brick") || id.contains("white_") || id.contains("birch"),
                            "forbidden material in gorge bridge: " + id);
                    if (id.contains("_fence")) {
                        assertTrue(g.solid(x, z, y - 1), kind + " seed " + fseed + " floating fence at " + x + "," + z + "," + y);
                    }
                });
            }
        }
    }

    @Test void roadGuardDetectsCrossingAndClearance() {
        java.util.List<int[]> boxes = java.util.List.of(new int[]{100, 200, 120, 240});
        // Direct crossing
        assertTrue(RoadGuard.crossesAny(boxes, java.util.List.of(new double[]{80, 220, 140, 220}), RoadGuard.ROAD_PAD));
        // Diagonal within pad (6 blocks)
        assertTrue(RoadGuard.crossesAny(boxes, java.util.List.of(new double[]{90, 195, 130, 195}), RoadGuard.ROAD_PAD));
        // Clear 20 blocks away
        assertFalse(RoadGuard.crossesAny(boxes, java.util.List.of(new double[]{80, 170, 140, 170}), RoadGuard.ROAD_PAD));
    }

    /** The intrados is deepest at the springing and shallowest at the crown, i.e. an arch rather than a hanging belly. */
    @Test void archIsAnArc() {
        int rise = 10, n = 21;
        assertTrue(GorgeGen.soffit(0, n, rise) < GorgeGen.soffit(n / 2, n, rise));
        assertTrue(GorgeGen.soffit(n - 1, n, rise) < GorgeGen.soffit(n / 2, n, rise));
        assertEquals(-2, GorgeGen.soffit(n / 2, n, rise));
        assertTrue(GorgeGen.soffit(0, n, rise) <= -(2 + rise - 2));
    }
}
