package io.github.connerkward.canaltowns;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class SpikePlanTest {
    static final SpikePlan.Cfg CFG = SpikePlan.cfgOf(SpikePlan.MILITARY_DEFAULT, List.of(1, 2, 4, 6), 0.35);

    static SpikePlan.Piece piece(int x0, int z0, int x1, int z1, String path) {
        return new SpikePlan.Piece(new SpikePlan.Box(x0, z0, x1, z1), "Single[Left[ctov:village/plains_fortified/" + path + "]]");
    }

    /** A village: centre at the origin, an E-W street x=-40..40 (3 wide), houses either side; extra pieces appended. */
    static List<SpikePlan.Piece> village(int houses, SpikePlan.Piece... extra) {
        List<SpikePlan.Piece> p = new ArrayList<>();
        p.add(piece(-6, -6, 6, 6, "town_center"));
        p.add(piece(-40, 8, -7, 10, "roads/straight"));
        p.add(piece(7, 8, 40, 10, "roads/straight"));
        for (int i = 0; i < houses; i++) {
            int x = -36 + (i % 10) * 7;
            p.add(piece(x, i / 10 == 0 ? 12 : 1, x + 5, i / 10 == 0 ? 17 : 6, "house/small_" + i));
        }
        for (SpikePlan.Piece e : extra) p.add(e);
        return p;
    }

    static List<SpikePlan.Tile> allTiles(List<SpikePlan.Group> plan) {
        List<SpikePlan.Tile> t = new ArrayList<>();
        for (SpikePlan.Group g : plan) t.addAll(g.tiles());
        return t;
    }

    @Test void baseNameIsTheTemplateLeaf() {
        assertEquals("barracks", SpikePlan.base("Single[Left[ctov:village/plains_fortified/jobsite/barracks]]"));
        assertEquals("plains_weaponsmith_1", SpikePlan.base("LegacySingle[Left[tradewind_epic:village/plains/houses/plains_weaponsmith_1]]"));
        assertTrue(SpikePlan.military("x[ctov:village/taiga/jobsite/armoursmith]", CFG));
        assertTrue(SpikePlan.military("x[minecraft:village/plains/houses/plains_armorer_house_1]", CFG));
        assertFalse(SpikePlan.military("x[ctov:village/plains_fortified/deco/beekeeper]", CFG));     // "keep" would have matched
        assertFalse(SpikePlan.military("x[ctov:village/plains_fortified/jobsite/wizard_tower]", CFG));
        assertFalse(SpikePlan.military("x[ctov:village/plains_fortified/house/small_1]", CFG));      // "fortified" folder is not military
    }

    @Test void noMilitaryNoMainRoadMeansNothing() {
        List<SpikePlan.Piece> p = new ArrayList<>();
        p.add(piece(0, 0, 10, 10, "town_center"));
        for (int i = 0; i < 30; i++) p.add(piece(12 + i * 7, 0, 17 + i * 7, 5, "house/small_" + i));
        for (long seed = 0; seed < 200; seed++) assertTrue(SpikePlan.plan(p, List.of(), seed, CFG).isEmpty());
    }

    @Test void groupCountScalesWithSize() {
        int hamletMax = 0, cityMin = Integer.MAX_VALUE;
        for (long seed = 0; seed < 200; seed++) {
            SpikePlan.Piece b = piece(30, 20, 38, 28, "jobsite/barracks");
            int hamlet = groups(SpikePlan.plan(village(4, b), List.of(), seed, CFG));
            hamletMax = Math.max(hamletMax, hamlet);
            List<SpikePlan.Piece> big = village(20, b, piece(-38, -20, -30, -12, "jobsite/weaponsmith"), piece(-20, 30, -12, 38, "jobsite/archery_range"));
            for (int i = 0; i < 100; i++) big.add(piece(200 + i, 200, 200 + i, 200, "deco/lamp_" + i));   // a city's worth of pieces
            cityMin = Math.min(cityMin, groups(SpikePlan.plan(big, List.of(), seed, CFG)));
        }
        assertTrue(hamletMax <= 1, "hamlet " + hamletMax);
        assertTrue(cityMin >= 3, "city " + cityMin);
    }

    /** Groups as the budget counts them: an entrance's two rows are one. */
    static int groups(List<SpikePlan.Group> plan) {
        int n = 0;
        for (int i = 0; i < plan.size(); i++) {
            n++;
            if (plan.get(i).kind() == SpikePlan.Kind.FLANK && i + 1 < plan.size() && plan.get(i + 1).kind() == SpikePlan.Kind.FLANK
                    && plan.get(i + 1).source().equals(plan.get(i).source())) i++;
        }
        return n;
    }

    @Test void barracksClusterSitsOnItsOpenSideFacingOut() {
        SpikePlan.Piece b = piece(30, 20, 38, 28, "jobsite/barracks");   // south of the houses: open to the south and east
        int found = 0;
        for (long seed = 0; seed < 100; seed++) {
            List<SpikePlan.Piece> v = village(20, b);
            for (SpikePlan.Group g : SpikePlan.plan(v, List.of(), seed, CFG)) {
                if (!g.source().equals("barracks")) continue;
                found++;
                assertTrue(g.fz() == 1 || g.fx() == 1, "faces out of the village: " + g.fx() + "," + g.fz());
                for (SpikePlan.Tile t : g.tiles()) {
                    int gap = b.b().gap(t.x(), t.z());
                    assertTrue(gap >= 1 && gap <= 4, "at the foot: gap " + gap);   // planned; slides add up to 2
                    if (!t.log() && g.kind() == SpikePlan.Kind.BASE) assertEquals(g.fx() * 10 + g.fz(), t.dx() * 10 + t.dz());
                }
            }
        }
        assertTrue(found > 50, "barracks dressed in " + found + " of 100");
    }

    @Test void flankRowsNeverOnTheRoad() {
        for (long seed = 0; seed < 300; seed++) {
            List<SpikePlan.Piece> v = village(20);
            for (SpikePlan.Group g : SpikePlan.plan(v, List.of(), seed, CFG)) {
                if (g.kind() != SpikePlan.Kind.FLANK) continue;
                for (int[] sl : SpikePlan.slides(g))
                    for (SpikePlan.Tile t : g.shifted(sl[0], sl[1])) {
                        // the road line runs along z 8..10 out to x +-40 and beyond: a stake is never within 2 of the road's band
                        if (Math.abs(t.x()) > 40) assertTrue(t.z() <= 6 || t.z() >= 12, "on the road at " + t);
                        assertTrue(Math.abs(t.x()) > 40, "beyond the end " + t);
                    }
            }
        }
    }

    @Test void candidatesKeepClearOfOtherPiecesAndTheCentre() {
        int cands = 0;
        for (long seed = 0; seed < 300; seed++) {
            List<SpikePlan.Piece> v = village(20, piece(30, 20, 38, 28, "jobsite/barracks"));
            for (SpikePlan.Group g : SpikePlan.plan(v, List.of(), seed, CFG))
                for (int[] sl : SpikePlan.slides(g)) {
                    List<SpikePlan.Tile> t = SpikePlan.candidate(v, g, sl[0], sl[1], 2);
                    if (t == null) continue;
                    cands++;
                    for (SpikePlan.Tile s : t)
                        for (int i = 0; i < v.size(); i++) {
                            int gap = v.get(i).b().gap(s.x(), s.z());
                            assertTrue(gap >= (i == g.own() ? 1 : 2), "too close to " + v.get(i).name());
                            if (i == 0) assertTrue(gap >= 8, "centre");
                        }
                }
        }
        assertTrue(cands > 0);
    }

    @Test void deterministicPerVillage() {
        List<SpikePlan.Piece> v = village(20, piece(30, 20, 38, 28, "jobsite/barracks"));
        assertEquals(allTiles(SpikePlan.plan(v, List.of(), 42, CFG)), allTiles(SpikePlan.plan(v, List.of(), 42, CFG)));
    }

    @Test void wallGatesAndTowersAreUsed() {
        List<SpikePlan.Anchor> wall = List.of(
                new SpikePlan.Anchor(SpikePlan.Kind.BASE, "town_wall_tower", 0, 0, -1, 0, 1),
                new SpikePlan.Anchor(SpikePlan.Kind.FLANK, "town_wall_gate", 0, 20, -1, 0, 1));
        boolean gate = false, tower = false;
        for (long seed = 0; seed < 50; seed++)
            for (SpikePlan.Group g : SpikePlan.plan(List.of(), wall, seed, CFG)) {
                for (SpikePlan.Tile t : g.tiles()) assertTrue(t.x() <= -1, "outside the wall: " + t);
                if (g.source().equals("town_wall_gate")) {
                    gate = true;
                    for (SpikePlan.Tile t : g.tiles()) assertTrue(Math.abs(t.z() - 20) >= 4, "off the gate's road: " + t);
                }
                if (g.source().equals("town_wall_tower")) tower = true;
            }
        assertTrue(gate && tower);
    }
}
