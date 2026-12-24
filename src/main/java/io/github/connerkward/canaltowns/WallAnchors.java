package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.Site;
import io.github.connerkward.tradewindlib.TownWallPiece;

import java.util.ArrayList;
import java.util.List;

/** Village-spike anchors of a town wall piece (the wall itself lives in Tradewind Lib since MM-D628). */
final class WallAnchors {
    private WallAnchors() {}

    /**
     * Village-spike anchors (SpikePlan): every tower (BASE, half-width 1) and every gate (FLANK; a run of adjacent gate cells on one
     * side, half-width run/2), with the outward direction in world x/z. Sides: u min = -u, u max = +u, the back row = +v; a tower
     * on the quay row faces its side, a back tower faces the back.
     */
    static List<SpikePlan.Anchor> of(TownWallPiece w) {
        int[] cells = w.cells; Site site = w.site;
        int uMin = Integer.MAX_VALUE, uMax = Integer.MIN_VALUE, vMax = Integer.MIN_VALUE;
        for (int i = 0; i + 2 < cells.length; i += 3) {
            if (cells[i + 2] == TownWallPiece.QUAY) continue;
            uMin = Math.min(uMin, cells[i]); uMax = Math.max(uMax, cells[i]); vMax = Math.max(vMax, cells[i + 1]);
        }
        List<SpikePlan.Anchor> out = new ArrayList<>();
        java.util.Map<String, List<int[]>> gates = new java.util.TreeMap<>();   // side -> gate cells (u, v)
        for (int i = 0; i + 2 < cells.length; i += 3) {
            int u = cells[i], v = cells[i + 1], type = cells[i + 2];
            int du = u == uMin ? -1 : u == uMax ? 1 : 0, dv = du == 0 && v == vMax ? 1 : 0;
            if (type == TownWallPiece.TOWER) {
                if (v == vMax) { du = 0; dv = 1; }
                out.add(anchor(site, SpikePlan.Kind.BASE, "town_wall_tower", u, v, du, dv, 1));
            } else if (type == TownWallPiece.GATE && (du != 0 || dv != 0)) {
                gates.computeIfAbsent(du + "," + dv, k -> new ArrayList<>()).add(new int[]{u, v});
            }
        }
        for (var e : gates.entrySet()) {
            String[] d = e.getKey().split(",");
            int du = Integer.parseInt(d[0]), dv = Integer.parseInt(d[1]);
            List<int[]> cs = e.getValue();
            cs.sort(java.util.Comparator.comparingInt(c -> du != 0 ? c[1] : c[0]));
            int start = 0;
            for (int k = 1; k <= cs.size(); k++) {
                boolean end = k == cs.size() || (du != 0 ? cs.get(k)[1] - cs.get(k - 1)[1] : cs.get(k)[0] - cs.get(k - 1)[0]) > 1;
                if (!end) continue;
                int[] a = cs.get(start), b = cs.get(k - 1);
                out.add(anchor(site, SpikePlan.Kind.FLANK, "town_wall_gate", (a[0] + b[0]) / 2, (a[1] + b[1]) / 2, du, dv, (k - start) / 2));
                start = k;
            }
        }
        return out;
    }

    private static SpikePlan.Anchor anchor(Site site, SpikePlan.Kind kind, String src, int u, int v, int du, int dv, int hw) {
        int x = site.x(u, v), z = site.z(u, v);
        return new SpikePlan.Anchor(kind, src, x, z, site.x(u + du, v + dv) - x, site.z(u + du, v + dv) - z, hw);
    }

}
