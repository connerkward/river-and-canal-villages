package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.*;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

/** MM-112: every way a road or bridge enters a fortified canal town is at least {@link WagonGate#ENTRY_W} clear wide, and its gate at least MAIN_H high. */
class EntryInventoryTest {
    record Entry(String kind, String where, int width, int height) {
        boolean ok() { return width >= WagonGate.ENTRY_W && (height == 0 || height >= WagonGate.MAIN_H); }
        public String toString() { return String.format("%-12s %-22s %2d wide %s %s", kind, where, width, height == 0 ? "   -" : height + " high", ok() ? "ok" : "FAIL"); }
    }

    /** Contiguous walkable run through (u, v) across the given axis. */
    static int walkRun(Plan p, int u, int v, boolean acrossU) {
        if (!(Plan.isWalk(p.get(u, v)) || p.get(u, v) == Plan.PATH)) return 0;
        int n = 1;
        for (int d = 1; ok(p.get(acrossU ? u + d : u, acrossU ? v : v + d)); d++) n++;
        for (int d = 1; ok(p.get(acrossU ? u - d : u, acrossU ? v : v - d)); d++) n++;
        return n;
    }
    static boolean ok(byte t) { return Plan.isWalk(t) || t == Plan.PATH; }

    static List<Entry> entries(Plan p) {
        List<Entry> out = new ArrayList<>();
        int[] cells = WallRing.ringCells(p);
        int vB = p.vEnd + 1;
        // wall gates: group GATE cells into runs along each wall, height from clearHeights
        Map<String, byte[]> walls = new LinkedHashMap<>();
        Map<String, int[]> wallPos = new LinkedHashMap<>();
        int uMin = Integer.MAX_VALUE, uMax = Integer.MIN_VALUE;
        for (int i = 0; i + 2 < cells.length; i += 3) if (cells[i + 1] == vB) { uMin = Math.min(uMin, cells[i]); uMax = Math.max(uMax, cells[i]); }
        int uL = uMin, uR = uMax;
        int n = vB - p.q + 1;
        byte[] left = new byte[n], right = new byte[n], back = new byte[uR - uL + 1];
        for (int i = 0; i + 2 < cells.length; i += 3) {
            int u = cells[i], v = cells[i + 1], t = cells[i + 2];
            if (u == uL && v >= p.q) left[v - p.q] = (byte) t;
            if (u == uR && v >= p.q) right[v - p.q] = (byte) t;
            if (v == vB) back[u - uL] = (byte) t;
        }
        gateRuns(out, "side W", left, p.q, true, uL + 1, p);
        gateRuns(out, "side E", right, p.q, true, uR - 1, p);
        gateRuns(out, "back", back, uL, false, vB - 1, p);
        // bridge ends: the walkable width where the deck's ramp meets the street, at both ends
        for (Plan.BridgeSpot b : p.bridges) {
            for (int end : new int[]{-15, 15}) {
                int u = b.alongU() ? b.u() + end : b.u(), v = b.alongU() ? b.v() : b.v() + end;
                int deck = 0;
                for (int w = -3; w <= 3; w++) if (p.get(b.alongU() ? b.u() : b.u() + w, b.alongU() ? b.v() + w : b.v()) == Plan.BRIDGE) deck++;
                out.add(new Entry("bridge end", "(" + b.u() + "," + b.v() + ")" + (end < 0 ? "-" : "+"), Math.min(deck == 0 ? 99 : 99, walkRun(p, u, v, !b.alongU())), 0));
            }
        }
        // towpaths that carry a road or bridge
        for (int[] tp : new int[][]{{-18, p.q + 6}, {18, p.q + 6}, {-29, p.q + 6}, {29, p.q + 6}})
            out.add(new Entry("towpath", "u " + tp[0], walkRun(p, tp[0], tp[1], true), 0));
        return out;
    }

    static void gateRuns(List<Entry> out, String name, byte[] t, int start, boolean alongV, int insideCoord, Plan p) {
        int[] h = WallRing.clearHeights(t);
        for (int i = 0; i < t.length; i++) {
            if (t[i] != WallRing.GATE || (i > 0 && t[i - 1] == WallRing.GATE)) continue;
            int j = i; while (j + 1 < t.length && t[j + 1] == WallRing.GATE) j++;
            int mid = start + (i + j) / 2;
            int street = alongV ? walkRun(p, insideCoord, mid, false) : walkRun(p, mid, insideCoord, true);
            out.add(new Entry("gate " + name, "run " + (start + i) + ".." + (start + j), j - i + 1, h[i]));
            out.add(new Entry("street " + name, "behind " + mid, street, 0));
        }
    }

    @Test void everyRoadEntryPassesAWagon() {
        List<String> fails = new ArrayList<>();
        for (int river : new int[]{6, 14, 24, 40}) for (int bankV : new int[]{-10, 0, 7, 20}) {
            int[] bank = new int[10]; Arrays.fill(bank, bankV);
            Plan p = Plan.layout(bank, river);
            for (Entry e : entries(p)) {
                if (river == 14 && bankV == 0) System.out.println("ENTRY " + e);
                if (!e.ok()) fails.add("river " + river + " bank " + bankV + ": " + e);
            }
        }
        assertTrue(fails.isEmpty(), fails.size() + " entries narrower than " + WagonGate.ENTRY_W + " or lower than " + WagonGate.MAIN_H + ":\n" + String.join("\n", fails.subList(0, Math.min(12, fails.size()))));
    }
}
