package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.GorgeGen;

import io.github.connerkward.tradewindlib.Site;

/**
 * The gorge site search behind {@link BridgeStructure#findGorge} (moved here in MM-222 so it runs on plain height
 * functions, without Minecraft's structure registries, in {@code GorgeSearchTest}). Same rules and same answers as the
 * 0.2.38 search; only the reads changed: every column is read at most once per search (the 5x5 window's 121-row lines
 * overlap heavily) and the water surface only where the rim / approach tests look at it.
 */
final class GorgeSearch {
    private GorgeSearch() {}

    /** The two generator heightmaps the gorge search reads ({@code getBaseHeight}, so no chunk access). */
    interface Heights {
        int oceanFloor(int x, int z);
        int worldSurface(int x, int z);
    }

    static BridgeStructure.GorgeSite find(Heights heights, int bx, int bz) {
        // One chunk per structure-set cell is far too narrow a net for a gorge: try a 7x7 window of centres (+-48 blocks, MM-D634: was 5x5 / +-32,
        // nearest first) so a crossing anywhere near the cell chunk is found. Pieces stay within the 8-chunk reference range.
        GorgeColumns cols = new GorgeColumns(heights);
        int[] mags = {0, 16, 32, 48};
        for (int ring : mags) {
            for (int mi : mags) {
                for (int mj : mags) {
                    if (Math.max(mi, mj) != ring) continue;
                    for (int sx : mi == 0 ? new int[]{1} : new int[]{1, -1}) {
                        for (int sz : mj == 0 ? new int[]{1} : new int[]{1, -1}) {
                            BridgeStructure.GorgeSite gs = findGorgeAt(cols, bx + mi * sx, bz + mj * sz);
                            if (gs != null) return gs;
                        }
                    }
                }
            }
        }
        return null;
    }

    /**
     * Column reads for one gorge search, each made at most once: {@code floor} = {@code OCEAN_FLOOR_WG - 1} (the old
     * {@code fastProbe} floor, also the coarse-stride height), {@code wet} = water above it ({@code WORLD_SURFACE_WG >
     * OCEAN_FLOOR_WG}), read lazily. One search runs on one thread, so no locking.
     */
    static final class GorgeColumns {
        private static final int NONE = Integer.MIN_VALUE;
        final Heights heights;
        final java.util.HashMap<Long, int[]> cache = new java.util.HashMap<>();

        GorgeColumns(Heights heights) { this.heights = heights; }

        private int[] col(int x, int z) {
            return cache.computeIfAbsent(((long) x << 32) ^ (z & 0xFFFFFFFFL), k -> new int[]{NONE, NONE});
        }

        int floor(int x, int z) {
            int[] c = col(x, z);
            if (c[0] == NONE) c[0] = heights.oceanFloor(x, z) - 1;
            return c[0];
        }

        boolean wet(int x, int z) {
            int[] c = col(x, z);
            if (c[1] == NONE) c[1] = heights.worldSurface(x, z) - 1;
            return c[1] > floor(x, z);
        }
    }

    private static BridgeStructure.GorgeSite findGorgeAt(GorgeColumns cols, int cx, int cz) {
        for (boolean alongX : new boolean[]{true, false}) {
            int n = BridgeStructure.GORGE_REACH * 2 + 1, vMin = -BridgeStructure.GORGE_REACH;
            // Coarse stride first: reject flat plains/oceans with ~6x fewer surface queries before filling all 121 rows.
            int cMin = Integer.MAX_VALUE, cMax = Integer.MIN_VALUE;
            for (int i = 0; i < n; i += 6) {
                int y = cols.floor(alongX ? cx : cx + vMin + i, alongX ? cz + vMin + i : cz);
                if (y < cMin) cMin = y;
                if (y > cMax) cMax = y;
            }
            if (cMax - cMin < 4) continue;
            final boolean ax = alongX;
            int[] h = new int[n];
            for (int i = 0; i < n; i++) h[i] = cols.floor(ax ? cx : cx + vMin + i, ax ? cz + vMin + i : cz);
            // wet(i): water over row i, read only where the tests below look
            java.util.function.IntPredicate wet = i -> cols.wet(ax ? cx : cx + vMin + i, ax ? cz + vMin + i : cz);
            int iMin = 0;
            for (int i = 1; i < n; i++) if (h[i] < h[iMin]) iMin = i;
            int floor = h[iMin];

            // Scan outward from the deepest point to find the innermost dry, level rim plateau on each side.
            int a = -1, b = -1, rimL = 0, rimR = 0;
            for (int i = iMin - 1; i >= BridgeStructure.GORGE_APPROACH - 1; i--) {
                if (h[i] - floor < GorgeGen.MIN_DEPTH || wet.test(i)) continue;
                boolean flat = true;
                for (int k = i - BridgeStructure.GORGE_APPROACH + 1; k <= i && flat; k++) {
                    if (Math.abs(h[k] - h[i]) > 4 || wet.test(k)) flat = false;
                }
                if (flat) { a = i + 1; rimL = h[i]; break; }
            }
            if (a < 0) continue;
            for (int j = iMin + 1; j <= n - BridgeStructure.GORGE_APPROACH; j++) {
                if (Math.abs(h[j] - rimL) > 5 || wet.test(j)) continue;
                boolean flat = true;
                for (int k = j; k < j + BridgeStructure.GORGE_APPROACH && flat; k++) {
                    if (Math.abs(h[k] - h[j]) > 4 || wet.test(k)) flat = false;
                }
                if (flat) { b = j - 1; rimR = h[j]; break; }
            }
            if (b < 0) continue;
            int width = b - a + 1;
            if (width < BridgeStructure.GORGE_MIN_WIDTH || width > BridgeStructure.GORGE_MAX_WIDTH) continue;
            int rim = Math.max(rimL, rimR);
            int lowRim = Math.min(rimL, rimR);
            if (rim - floor < GorgeGen.MIN_DEPTH) continue;
            boolean ok = true;
            for (int i = a; i <= b && ok; i++) if (h[i] > lowRim - 2) ok = false;
            for (int i = a - BridgeStructure.GORGE_APPROACH; i <= b + BridgeStructure.GORGE_APPROACH && ok; i++) {
                if (i >= a && i <= b) continue;
                int ref = i < a ? rimL : rimR;
                if (Math.abs(h[i] - ref) > 4 || wet.test(i)) ok = false;
            }
            if (!ok) continue;
            // Confirm the gorge continues laterally (u = +-4) at the midpoint, not just a single-column pit.
            int midV = vMin + (a + b) / 2;
            for (int du : new int[]{-4, 4}) {
                int lh = cols.floor(alongX ? cx + du : cx + midV, alongX ? cz + midV : cz + du);
                if (lh > rim - 6) { ok = false; break; }
            }
            if (!ok) continue;
            int[] top = new int[n];
            for (int i = 0; i < n; i++) top[i] = h[i] - rim;
            Site site = new Site(alongX, 1, cx, cz, rim, width, false);
            return new BridgeStructure.GorgeSite(site, top, a, b, rim, floor);
        }
        return null;
    }

}
