package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.Plan;

import java.util.ArrayList;
import java.util.List;

/** Where the waterside houses (MM-595, {@link WaterHouse}) stand in a town's plan, and the plan cells they take. Pure. */
final class WaterHouses {
    private WaterHouses() {}

    /** Venetian: the front door is a water gate a boat rows into; dock hall below, rooms above, a terrace on the roof. */
    static final int WATER_DOOR = 0;
    /** Old Paris: arches on the quay with the street running under the upper floor, shop behind it, dormers above. */
    static final int ARCADE = 1;

    static int width(int kind) { return kind == WATER_DOOR ? 11 : 9; }
    static int depth(int kind) { return kind == WATER_DOOR ? 11 : 10; }

    /** The house's (a 0, d 0) cell; one step inward is (du, dv), one step along +a is (au, av). */
    record Spot(int kind, int u, int v, int du, int dv, int au, int av) {
        int u(int a, int d) { return u + a * au + d * du; }
        int v(int a, int d) { return v + a * av + d * dv; }
    }

    /** The canal legs' outer edges in {@link Plan#layout}; the towpath there moves behind the houses. */
    private static final int LEG = 28, ALLEY = LEG + 11;

    /**
     * Four water-door houses, two on the outer bank of each canal leg, with a 4-wide alley behind them in place of the towpath; two arcade
     * houses on the inner bank of the cross canal, over a towpath that moves one row inland to stay 4 wide behind the pillars.
     * Their cells become {@link Plan#BRIDGE} (paved, no village house). Empty when the plan has no canals.
     */
    static List<Spot> lay(Plan p) {
        List<Spot> out = new ArrayList<>();
        if (p.get(-LEG + 1, p.q + 30) != Plan.CANAL || p.get(0, p.vC) == Plan.NONE || p.vEnd < p.vC + 12) return out;
        int v0 = p.q + 25;
        for (int side : new int[]{-1, 1}) {
            for (int i = 0; i < 2; i++) out.add(new Spot(WATER_DOOR, side * LEG, v0 + 11 * i, side, 0, 0, 1));
            int a = side * ALLEY, b = side * (ALLEY + 3), c = side * (LEG + 4);
            p.fill(Math.min(a, b), Math.max(a, b), p.q + 24, p.vC + 10, Plan.STREET);
            p.fill(Math.min(a, c), Math.max(a, c), p.vC + 7, p.vC + 10, Plan.STREET);
            out.add(new Spot(ARCADE, side * 5, p.vC - 1, 0, -1, side, 0));
            p.fillIf(Math.min(side * 5, side * 13), Math.max(side * 5, side * 13), p.vC - 5, p.vC - 5, Plan.STREET, Plan.LOT);
        }
        for (Spot s : out) for (int a = 0; a < width(s.kind); a++) for (int d = s.kind == ARCADE ? 5 : 0; d < depth(s.kind); d++)
            p.set(s.u(a, d), s.v(a, d), Plan.BRIDGE);
        return out;
    }

    /** The same houses on the mirrored far bank, whose plan starts at its own row 0. */
    static List<Spot> shift(List<Spot> near, int q) {
        return near.stream().map(s -> new Spot(s.kind, s.u, s.v - q, s.du, s.dv, s.au, s.av)).toList();
    }
}
