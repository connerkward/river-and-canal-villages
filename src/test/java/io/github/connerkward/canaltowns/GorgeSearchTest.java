package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.GorgeGen;

import io.github.connerkward.tradewindlib.Site;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * MM-222: the memoised / lazy gorge search ({@link GorgeSearch#find}) must
 * return exactly what the 0.2.38 search returned. {@link Old} is a frozen copy of that search (two heightmap reads per
 * probed column, no memo); both run over the same random terrains and every field of the result is compared.
 */
class GorgeSearchTest {

    /** Frozen copy of BridgeStructure.findGorge / findGorgeAt / fastProbe as of canal-towns 0.2.38. */
    static final class Old {
        final GorgeSearch.Heights hts;
        Old(GorgeSearch.Heights hts) { this.hts = hts; }

        Site.Probe fastProbe(int x, int z) {
            int floor = hts.oceanFloor(x, z) - 1;
            int surf = hts.worldSurface(x, z) - 1;
            return surf > floor ? new Site.Probe(true, surf, floor) : new Site.Probe(false, floor, floor);
        }

        BridgeStructure.GorgeSite findGorge(int bx, int bz) {
            int[] mags = {0, 16, 32, 48};
            for (int ring : mags)
                for (int mi : mags)
                    for (int mj : mags) {
                        if (Math.max(mi, mj) != ring) continue;
                        for (int sx : mi == 0 ? new int[]{1} : new int[]{1, -1})
                            for (int sz : mj == 0 ? new int[]{1} : new int[]{1, -1}) {
                                BridgeStructure.GorgeSite gs = findGorgeAt(bx + mi * sx, bz + mj * sz);
                                if (gs != null) return gs;
                            }
                    }
            return null;
        }

        BridgeStructure.GorgeSite findGorgeAt(int cx, int cz) {
            int R = BridgeStructure.GORGE_REACH, AP = BridgeStructure.GORGE_APPROACH;
            for (boolean alongX : new boolean[]{true, false}) {
                int n = R * 2 + 1, vMin = -R;
                int cMin = Integer.MAX_VALUE, cMax = Integer.MIN_VALUE;
                for (int i = 0; i < n; i += 6) {
                    int y = hts.oceanFloor(alongX ? cx : cx + vMin + i, alongX ? cz + vMin + i : cz) - 1;
                    if (y < cMin) cMin = y;
                    if (y > cMax) cMax = y;
                }
                if (cMax - cMin < 4) continue;
                int[] h = new int[n];
                boolean[] wet = new boolean[n];
                for (int i = 0; i < n; i++) {
                    Site.Probe p = fastProbe(alongX ? cx : cx + vMin + i, alongX ? cz + vMin + i : cz);
                    wet[i] = p.water();
                    h[i] = p.water() ? p.floor() : p.top();
                }
                int iMin = 0;
                for (int i = 1; i < n; i++) if (h[i] < h[iMin]) iMin = i;
                int floor = h[iMin];
                int a = -1, b = -1, rimL = 0, rimR = 0;
                for (int i = iMin - 1; i >= AP - 1; i--) {
                    if (wet[i] || h[i] - floor < GorgeGen.MIN_DEPTH) continue;
                    boolean flat = true;
                    for (int k = i - AP + 1; k <= i && flat; k++) if (wet[k] || Math.abs(h[k] - h[i]) > 4) flat = false;
                    if (flat) { a = i + 1; rimL = h[i]; break; }
                }
                if (a < 0) continue;
                for (int j = iMin + 1; j <= n - AP; j++) {
                    if (wet[j] || Math.abs(h[j] - rimL) > 5) continue;
                    boolean flat = true;
                    for (int k = j; k < j + AP && flat; k++) if (wet[k] || Math.abs(h[k] - h[j]) > 4) flat = false;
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
                for (int i = a - AP; i <= b + AP && ok; i++) {
                    if (i >= a && i <= b) continue;
                    int ref = i < a ? rimL : rimR;
                    if (wet[i] || Math.abs(h[i] - ref) > 4) ok = false;
                }
                if (!ok) continue;
                int midV = vMin + (a + b) / 2;
                for (int du : new int[]{-4, 4}) {
                    Site.Probe lat = fastProbe(alongX ? cx + du : cx + midV, alongX ? cz + midV : cz + du);
                    int lh = lat.water() ? lat.floor() : lat.top();
                    if (lh > rim - 6) { ok = false; break; }
                }
                if (!ok) continue;
                int[] top = new int[n];
                for (int i = 0; i < n; i++) top[i] = h[i] - rim;
                return new BridgeStructure.GorgeSite(new Site(alongX, 1, cx, cz, rim, width, false), top, a, b, rim, floor);
            }
            return null;
        }
    }

    /**
     * Random terrain around the origin: a rolling base, sometimes one or two straight canyons (random axis, offset, width,
     * depth, wall slope, floor noise), sometimes a lake or a river in a canyon, plus per-column jitter; ocean floor and
     * water surface heights as {@code getBaseHeight} returns them (first free y).
     */
    static final class Terrain implements GorgeSearch.Heights {
        final long seed; final int base, sea; final double amp, fx, fz, jitter;
        final int[][] canyons; // {alongX(1/0), offset, width, depth, slope, wetFloor(1/0)}
        final int lakeX, lakeZ, lakeR;
        int calls;

        Terrain(Random r) {
            seed = r.nextLong();
            base = 70 + r.nextInt(40);
            sea = 62;
            amp = r.nextInt(4) == 0 ? 0 : r.nextDouble() * 12;
            fx = 0.01 + r.nextDouble() * 0.08; fz = 0.01 + r.nextDouble() * 0.08;
            jitter = r.nextInt(3) == 0 ? 0 : r.nextDouble() * 3;
            int nc = r.nextInt(3);
            canyons = new int[nc][];
            for (int c = 0; c < nc; c++)
                canyons[c] = new int[]{r.nextInt(2), r.nextInt(161) - 80, 6 + r.nextInt(30), 6 + r.nextInt(35), r.nextInt(4), r.nextInt(5) == 0 ? 1 : 0};
            boolean lake = r.nextInt(4) == 0;
            lakeX = r.nextInt(161) - 80; lakeZ = r.nextInt(161) - 80; lakeR = lake ? 4 + r.nextInt(30) : -1;
        }

        int ground(int x, int z) {
            double g = base + amp * Math.sin(x * fx + seed % 7) * Math.cos(z * fz + seed % 5);
            long hsh = (x * 73856093L) ^ (z * 19349663L) ^ seed;
            hsh ^= hsh >>> 17; hsh *= 0x9E3779B97F4A7C15L; hsh ^= hsh >>> 29;
            g += jitter * ((hsh & 0xFFFF) / 65535.0 - 0.5) * 2;
            for (int[] c : canyons) {
                int v = c[0] == 1 ? z : x;   // a canyon running along X spans rows in z
                double d = Math.abs(v - c[1]) - c[2] / 2.0;
                if (d < 0) g -= c[3];
                else if (c[4] > 0 && d < c[3] / (double) c[4]) g -= c[3] - d * c[4];
            }
            return (int) Math.round(g);
        }

        boolean wet(int x, int z) {
            if (lakeR > 0 && (x - lakeX) * (x - lakeX) + (z - lakeZ) * (z - lakeZ) <= lakeR * lakeR) return true;
            for (int[] c : canyons) {
                if (c[5] == 0) continue;
                int v = c[0] == 1 ? z : x;
                if (Math.abs(v - c[1]) < c[2] / 2.0 - 1) return true;
            }
            return false;
        }

        @Override public int oceanFloor(int x, int z) { calls++; return ground(x, z) + 1; }
        @Override public int worldSurface(int x, int z) {
            calls++;
            int g = ground(x, z);
            return wet(x, z) ? Math.max(g, Math.max(sea, g + 2)) + 1 : g + 1;
        }
    }

    static String show(BridgeStructure.GorgeSite g) {
        if (g == null) return "none";
        Site s = g.site();
        return s.alongX + " " + s.vSign + " " + s.ox + "," + s.oz + " y" + s.waterY + " w" + s.riverWidth + " " + s.coastal
                + " a" + g.a() + " b" + g.b() + " rim" + g.rim() + " floor" + g.floor() + " " + Arrays.toString(g.top());
    }

    @Test void sameVerdictsAsTheOldSearch() {
        Random r = new Random(222);
        int found = 0, cases = 6000;
        long oldCalls = 0, newCalls = 0;
        for (int t = 0; t < cases; t++) {
            Terrain ta = new Terrain(new Random(t * 31L + 7)), tb = new Terrain(new Random(t * 31L + 7));
            int bx = r.nextInt(33) - 16, bz = r.nextInt(33) - 16;
            BridgeStructure.GorgeSite want = new Old(ta).findGorge(bx, bz);
            BridgeStructure.GorgeSite got = GorgeSearch.find(tb, bx, bz);
            assertEquals(show(want), show(got), "terrain " + t + " at " + bx + "," + bz);
            if (want != null) found++;
            oldCalls += ta.calls; newCalls += tb.calls;
        }
        System.out.printf("GorgeSearchTest: %d terrains, %d gorges found, heightmap reads old %d new %d (%.1f%%)%n",
                cases, found, oldCalls, newCalls, 100.0 * newCalls / oldCalls);
        assertTrue(found > cases / 20, "the random terrains must include real gorges (found " + found + ")");
        assertTrue(newCalls <= oldCalls);
    }
}
