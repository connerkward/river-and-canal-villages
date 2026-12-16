package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.Plan;

import io.github.connerkward.tradewindlib.WagonGate;

import java.util.ArrayList;
import java.util.List;

/** The wall ring of a plan as pure data (no Minecraft classes, so tests can run it): cells, gate runs, gate clear heights. */
final class WallRing {
    static final int WALL = TownWallPiece.WALL, GATE = TownWallPiece.GATE, QUAY = TownWallPiece.QUAY, TOWER = TownWallPiece.TOWER;
    private WallRing() {}

    /** The ring's (u, v, type) triples round a plan: the part of {@link #of} that needs no site. */
    static int[] ringCells(Plan p) {
        int uMin = Integer.MAX_VALUE, uMax = Integer.MIN_VALUE;
        for (int u = Plan.U0; u < Plan.U1; u++) for (int v = p.q; v <= p.vEnd; v++) {
            byte t = p.get(u, v);
            if (t == Plan.LOT || t == Plan.STREET || t == Plan.MARKET || t == Plan.CANAL || t == Plan.BRIDGE) { uMin = Math.min(uMin, u); uMax = Math.max(uMax, u); }
        }
        List<Integer> out = new ArrayList<>();
        int uL = uMin - 1, uR = uMax + 1, vB = p.vEnd + 1;
        for (int v = p.q; v <= vB; v++) {
            add(out, uL, v, opening(p, uL + 1, v, uL - 1, v) ? GATE : WALL);
            add(out, uR, v, opening(p, uR - 1, v, uR + 1, v) ? GATE : WALL);
        }
        boolean mainRoad = p.get(0, vB - 1) == Plan.STREET;               // the centre street leaves by the back wall: its gate is the main road gate (MM-D497)
        for (int u = uL + 1; u <= uR - 1; u++) add(out, u, vB, opening(p, u, vB - 1, u, vB + 1) || mainRoad && Math.abs(u) <= WagonGate.MAIN_W / 2 ? GATE : WALL);
        for (int u = uMin; u <= uMax; u++) {
            if (Math.abs(u) <= 3) continue;                              // the bridge's own crenellated ramp walls meet it here
            if (p.get(u, p.q) == Plan.STREET && p.get(u, p.q + 1) != Plan.STAIR && p.get(u, p.q - 1) != Plan.LANDING && !dockAt(p, u)) add(out, u, p.q, QUAY);
        }
        add(out, uL, p.q, TOWER); add(out, uR, p.q, TOWER); add(out, uL, vB, TOWER); add(out, uR, vB, TOWER);
        int[] c = new int[out.size()];
        for (int i = 0; i < c.length; i++) c[i] = out.get(i);
        return c;
    }

    /** Clear height (air blocks above the passage floor) per ring cell: a gate run at least {@link WagonGate#MAIN_W} wide is a main gate and takes the wagon height, other gates stay 3. */
    static int[] clearHeights(byte[] type) {
        int n = type.length; int[] h = new int[n];
        for (int i = 0; i < n; i++) {
            if (type[i] != GATE) continue;
            int a = i, b = i;
            while (a > 0 && type[a - 1] == GATE) a--;
            while (b + 1 < n && type[b + 1] == GATE) b++;
            h[i] = b - a + 1 >= WagonGate.MAIN_W ? WagonGate.MAIN_H : 3;
        }
        return h;
    }

    /** Width of the gate run on the back wall that the centre street (u 0) passes through, or 0 (no such gate). */
    static int mainGateWidth(int[] cells, int vB) {
        java.util.Set<Integer> g = new java.util.HashSet<>();
        for (int i = 0; i + 2 < cells.length; i += 3) if (cells[i + 1] == vB && cells[i + 2] == GATE) g.add(cells[i]);
        if (!g.contains(0)) return 0;
        int w = 1;
        for (int u = 1; g.contains(u); u++) w++;
        for (int u = -1; g.contains(u); u--) w++;
        return w;
    }

    static void add(List<Integer> out, int u, int v, int type) { out.add(u); out.add(v); out.add(type); }

    static boolean opening(Plan p, int ui, int vi, int uo, int vo) {
        byte in = p.get(ui, vi), outside = p.get(uo, vo);
        return in == Plan.STREET || in == Plan.MARKET || in == Plan.BRIDGE || in == Plan.PATH || in == Plan.LANDING || in == Plan.STAIR
                || outside == Plan.PATH || outside == Plan.PIER || outside == Plan.LANDING || outside == Plan.BRIDGE;
    }

    /** True where a pier, landing or berth meets the quay row at u (within a block either side): the quay edge must stay open there. */
    static boolean dockAt(Plan p, int u) {
        for (int du = -2; du <= 2; du++) {
            byte t = p.get(u + du, p.q - 1);
            if (t == Plan.PIER || t == Plan.LANDING) return true;
        }
        for (int[] b : p.berths) if (Math.abs(b[0] - u) <= 1) return true;
        return false;
    }

}
