package io.github.connerkward.canaltowns;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.regex.Pattern;

/**
 * Village stakes as set dressing where a defence makes sense (Conner 2026-12-09: "they should be set dressing around parts of
 * town where it actually make sense (base of military structures, main entrances off the side, etc. like medieval wood
 * spikes)"). Pure geometry, no Minecraft classes, so it is unit-testable: from a village's piece boxes (blocks, inclusive) and
 * the anchors of our own town walls it plans a few small groups and returns their tiles. Terrain checks (solid level ground, no
 * road, door, crop or water) happen at placement time in {@link VillageSpikesFeature}.
 *
 * <ul>
 * <li>{@link Kind#BASE}: a cluster of 2-4 stakes at the foot of a military piece (template name matches the configured list:
 *     barracks, archery range, weaponsmith, armourer, guard/watch tower, gatehouse, outpost...) or one of our wall towers, on the
 *     piece's open side (the side with the most free ground before the next piece), off-centre so it does not sit on a doorway,
 *     every stake leaning outward.</li>
 * <li>{@link Kind#CHEVAL}: instead of a cluster, sometimes, in a town or city: a cheval-de-frise in front of a barracks or wall
 *     tower, a 3-log beam with stakes leaning out on both sides.</li>
 * <li>{@link Kind#FLANK}: at a main entrance (an open road end on the village's outer edge, or a gate in our town wall) two
 *     short angled rows, one each side of the road, widening outward like a funnel. They start 2 blocks clear of the road's
 *     edge and only ever slide further away from it, so they never block the road or gate.</li>
 * </ul>
 * Number of groups by size: hamlet 0-1, village 1-2, town 2-4, city 3-6 (config). A village with no military piece and no
 * main road gets none.
 */
final class SpikePlan {
    record Box(int x0, int z0, int x1, int z1) {
        int w() { return x1 - x0 + 1; }
        int d() { return z1 - z0 + 1; }
        /** Chebyshev gap from the point to this box (0 inside). */
        int gap(int x, int z) { return Math.max(Math.max(x0 - x, x - x1), Math.max(Math.max(z0 - z, z - z1), 0)); }
        double cx() { return (x0 + x1) / 2.0; }
        double cz() { return (z0 + z1) / 2.0; }
    }
    record Piece(Box b, String name) {}

    enum Kind { BASE, FLANK, CHEVAL }

    /** One block: a stake leaning toward (dx, dz), or a log ({@code log}) lying along (dx, dz). */
    record Tile(int x, int z, int dx, int dz, boolean log) {}

    /**
     * A planned group. (fx, fz) is outward, (lx, lz) the sideways axis. Slides: outward 0..2 always; sideways -2..2, or for a
     * flank row 0..2 only (away from the road, {@code awayOnly}). {@code own} is the index of the piece it dresses (-1 none):
     * that piece only needs a 1-block gap, every other piece the clearance.
     */
    record Group(Kind kind, String source, List<Tile> tiles, int fx, int fz, int lx, int lz, boolean awayOnly, int own) {
        List<Tile> shifted(int out, int side) {
            List<Tile> t = new ArrayList<>(tiles.size());
            for (Tile a : tiles) t.add(new Tile(a.x() + fx * out + lx * side, a.z() + fz * out + lz * side, a.dx(), a.dz(), a.log()));
            return t;
        }
        /** The same group cut to its first n tiles (a row that does not fit whole); null for a cheval or when n is not shorter. */
        Group trimmed(int n) { return kind == Kind.CHEVAL || n >= tiles.size() ? null : new Group(kind, source, List.copyOf(tiles.subList(0, n)), fx, fz, lx, lz, awayOnly, own); }
    }

    /** A feature of our own town walls ({@link TownWallPiece}): BASE = a tower, FLANK = a gate. halfWidth: tower 1, gate run/2. */
    record Anchor(Kind kind, String source, int x, int z, int fx, int fz, int halfWidth) {}

    /** tierMax: most groups for hamlet, village, town, city (the fewest is half of it, rounded down). */
    record Cfg(List<Pattern> military, int[] tierMax, double chevalChance, int clearance) {}

    static final Pattern STREET = Pattern.compile("street|road|lane|avenue|path", Pattern.CASE_INSENSITIVE);
    /** Road caps (vanilla terminators/terminator_0x): ignored as obstacles, the ground check keeps stakes off their paving. */
    static final Pattern CAP = Pattern.compile("terminator", Pattern.CASE_INSENSITIVE);
    static final Pattern CENTRE = Pattern.compile("town_?cent|meeting_point|plaza|square|centre|center", Pattern.CASE_INSENSITIVE);
    /** Default military template names (regex, matched against the template's last path segment). */
    static final List<String> MILITARY_DEFAULT = List.of("barracks", "archery", "archer", "gunsmith", "weapon_?smith", "armou?rer",
            "armou?rsmith", "armou?ry", "^smith$", "blacksmith", "guard", "watch_?tower", "lookout", "gatehouse", "outpost", "garrison", "sentry");

    /** Config from the toml values; a bad regex is dropped. */
    static Cfg cfgOf(List<? extends String> mil, List<? extends Integer> tiers, double cheval) {
        List<Pattern> ps = new ArrayList<>();
        for (String r : mil) try { ps.add(Pattern.compile(r, Pattern.CASE_INSENSITIVE)); } catch (RuntimeException e) { /* skipped */ }
        int[] t = new int[4];
        for (int i = 0; i < 4; i++) t[i] = i < tiers.size() ? tiers.get(i) : (i == 0 ? 1 : 2 * i);
        return new Cfg(List.copyOf(ps), t, cheval, 2);
    }

    static String tier(int n) { return n <= 12 ? "hamlet" : n <= 40 ? "village" : n <= 110 ? "town" : "city"; }

    /** The template's last path segment ("barracks" from "Single[Left[ctov:village/plains_fortified/jobsite/barracks]]"). */
    static String base(String name) {
        String s = name.replaceAll("[\\]\\[]", " ").trim();
        int sp = s.lastIndexOf(' ');
        if (sp >= 0) s = s.substring(sp + 1);
        int sl = Math.max(s.lastIndexOf('/'), s.lastIndexOf(':'));
        return sl >= 0 ? s.substring(sl + 1) : s;
    }

    static boolean military(String name, Cfg c) {
        String b = base(name).toLowerCase();
        for (Pattern p : c.military()) if (p.matcher(b).find()) return true;
        return false;
    }

    /** Cluster shapes as (out, along) offsets; the first n are used, mirrored at random. */
    static final int[][][] SHAPES = {
            {{0, 0}, {1, 1}, {2, 2}, {3, 3}},     // angled row
            {{0, 0}, {1, 1}, {0, 2}, {1, 3}},     // staggered
            {{2, 0}, {1, -1}, {1, 1}, {0, -2}},   // chevron, point out
    };

    static List<Group> plan(List<Piece> pieces, List<Anchor> wall, long seed, Cfg c) {
        List<Group> out = new ArrayList<>();
        if (pieces.isEmpty() && wall.isEmpty()) return out;
        Random rng = new Random(seed);
        int ti = switch (tier(pieces.size())) { case "hamlet" -> 0; case "village" -> 1; case "town" -> 2; default -> 3; };
        if (!wall.isEmpty()) ti = Math.max(ti, 2);   // a walled town dresses like a town
        int max = c.tierMax()[ti], min = max / 2;
        int budget = min + rng.nextInt(Math.max(1, max - min + 1));
        if (budget <= 0) return out;

        double cx = 0, cz = 0;
        for (Piece p : pieces) { cx += p.b().cx(); cz += p.b().cz(); }
        if (!pieces.isEmpty()) { cx /= pieces.size(); cz /= pieces.size(); }

        // military bases: named pieces, then our wall towers
        List<Group> mil = new ArrayList<>();
        for (int i = 0; i < pieces.size(); i++) {
            Piece p = pieces.get(i);
            if (!military(p.name(), c)) continue;
            int[] side = openSide(pieces, i, cx, cz);
            if (side == null) continue;
            Box b = p.b();
            int fx = side[0], fz = side[1], lx = -fz, lz = fx;
            int len = fx != 0 ? b.d() : b.w();
            int along = rng.nextBoolean() ? len / 4 : (3 * len) / 4;   // off-centre: doorways sit mid-side
            int ax = fx > 0 ? b.x1() + 1 : fx < 0 ? b.x0() - 1 : b.x0() + along;   // 1 block off the wall: at its foot
            int az = fz > 0 ? b.z1() + 1 : fz < 0 ? b.z0() - 1 : b.z0() + along;
            String src = base(p.name());
            boolean cheval = ti >= 2 && src.toLowerCase().contains("barracks") && rng.nextDouble() < c.chevalChance();
            mil.add(cheval ? cheval(src, ax - lx, az - lz, fx, fz, i) : cluster(src, ax, az, fx, fz, i, rng));
        }
        for (Anchor a : wall) {
            if (a.kind() != Kind.BASE) continue;
            int lx = -a.fz(), lz = a.fx(), off = rng.nextBoolean() ? 1 : -1;
            int ax = a.x() + a.fx() * (a.halfWidth() + 2) + lx * off, az = a.z() + a.fz() * (a.halfWidth() + 2) + lz * off;
            boolean cheval = rng.nextDouble() < c.chevalChance();
            mil.add(cheval ? cheval(a.source(), ax - lx, az - lz, a.fx(), a.fz(), -1) : cluster(a.source(), ax, az, a.fx(), a.fz(), -1, rng));
        }
        shuffle(mil, rng);
        mil.sort(Comparator.comparingInt(g -> g.source().toLowerCase().contains("barracks") ? 0 : 1));   // barracks first (stable)

        // entrances: wall gates, then open road ends on the outer edge
        List<List<Group>> ents = new ArrayList<>();
        for (Anchor a : wall) if (a.kind() == Kind.FLANK) ents.add(funnel(a.source(), a.x(), a.z(), a.fx(), a.fz(), a.halfWidth() + 1, -1, rng));
        List<int[]> ends = new ArrayList<>();   // x, z, fx, fz, hw, piece, dist2
        for (int i = 0; i < pieces.size(); i++) {
            Piece p = pieces.get(i);
            if (!STREET.matcher(p.name()).find()) continue;
            Box b = p.b();
            boolean alongX = b.w() > b.d(), alongZ = b.d() > b.w();
            for (int[] s : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                if (alongX && s[0] == 0 || alongZ && s[1] == 0) continue;
                int ax = s[0] > 0 ? b.x1() : s[0] < 0 ? b.x0() : (b.x0() + b.x1()) / 2;
                int az = s[1] > 0 ? b.z1() : s[1] < 0 ? b.z0() : (b.z0() + b.z1()) / 2;
                if (!openBeyond(pieces, i, s[0], s[1], 12)) continue;
                double ddx = ax - cx, ddz = az - cz;
                if (ddx * s[0] + ddz * s[1] <= 0) continue;   // the road must head away from the village
                int hw = Math.min(2, (s[0] != 0 ? b.d() : b.w()) / 2);   // a T or crossroad box is wider than its 3-5 wide road arm
                ends.add(new int[]{ax, az, s[0], s[1], hw, i, (int) (ddx * ddx + ddz * ddz)});
            }
        }
        ends.sort(Comparator.comparingInt((int[] e) -> -e[6]));
        List<int[]> picked = new ArrayList<>();
        for (int[] e : ends) {   // the farthest ends (at least 60 percent of the farthest one's distance), 24+ blocks apart
            if (e[6] < 0.36 * ends.get(0)[6]) break;
            boolean near = false;
            for (int[] q : picked) if (Math.hypot(e[0] - q[0], e[1] - q[1]) < 24) near = true;
            if (!near) picked.add(e);
        }
        for (int[] e : picked) ents.add(funnel(base(pieces.get(e[5]).name()), e[0], e[1], e[2], e[3], e[4], e[5], rng));

        // interleave: military, entrance, military, entrance ... (an entrance = both of its rows)
        int mi = 0, ei = 0;
        while (budget > 0 && (mi < mil.size() || ei < ents.size())) {
            if (mi < mil.size() && (mi <= ei || ei >= ents.size())) out.add(mil.get(mi++));
            else out.addAll(ents.get(ei++));
            budget--;
        }
        return out;
    }

    /** Outward unit side of piece i with the most free ground (at least 5 blocks) before another piece; ties go away from the centre. */
    static int[] openSide(List<Piece> pieces, int i, double cx, double cz) {
        Box b = pieces.get(i).b();
        int[] best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int[] s : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int free = 16;
            for (int j = 0; j < pieces.size(); j++) {
                if (j == i) continue;
                Box q = pieces.get(j).b();
                int d;
                if (s[0] != 0) {
                    if (q.z1() < b.z0() - 1 || q.z0() > b.z1() + 1) continue;
                    d = s[0] > 0 ? q.x0() - b.x1() - 1 : b.x0() - q.x1() - 1;
                    if (s[0] > 0 ? q.x1() <= b.x1() : q.x0() >= b.x0()) continue;   // not on this side
                } else {
                    if (q.x1() < b.x0() - 1 || q.x0() > b.x1() + 1) continue;
                    d = s[1] > 0 ? q.z0() - b.z1() - 1 : b.z0() - q.z1() - 1;
                    if (s[1] > 0 ? q.z1() <= b.z1() : q.z0() >= b.z0()) continue;
                }
                free = Math.min(free, Math.max(d, 0));
            }
            if (free < 5) continue;
            double away = (b.cx() - cx) * s[0] + (b.cz() - cz) * s[1];
            double score = free * 1000 + away;
            if (score > bestScore) { bestScore = score; best = s; }
        }
        return best;
    }

    static Group cluster(String src, int ax, int az, int fx, int fz, int own, Random rng) {
        int lx = -fz, lz = fx, m = rng.nextBoolean() ? 1 : -1;
        int[][] shape = SHAPES[rng.nextInt(SHAPES.length)];
        int n = 3 + rng.nextInt(2);   // 3-4; the feature trims to 2 where only 2 fit
        List<Tile> t = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            int o = shape[k][0], a = shape[k][1] * m;
            t.add(new Tile(ax + fx * o + lx * a, az + fz * o + lz * a, fx, fz, false));
        }
        return new Group(Kind.BASE, src, t, fx, fz, lx, lz, false, own);
    }

    /** Cheval-de-frise from (ax, az) along the side axis: stakes leaning out at out 2, a 3-log beam at out 1, stakes leaning back at out 0. */
    static Group cheval(String src, int ax, int az, int fx, int fz, int own) {
        int lx = -fz, lz = fx;
        List<Tile> t = new ArrayList<>();
        for (int k = 0; k < 3; k++) t.add(new Tile(ax + lx * k + fx * 2, az + lz * k + fz * 2, fx, fz, false));
        for (int k = 0; k < 3; k++) t.add(new Tile(ax + lx * k + fx, az + lz * k + fz, lx, lz, true));
        for (int k = 0; k < 3; k++) t.add(new Tile(ax + lx * k, az + lz * k, -fx, -fz, false));
        return new Group(Kind.CHEVAL, src, t, fx, fz, lx, lz, false, own);
    }

    /** Two angled rows flanking a road end / gate at (x, z) heading (fx, fz), road half-width hw: tile i at out 1+i, side hw+2+i. */
    static List<Group> funnel(String src, int x, int z, int fx, int fz, int hw, int own, Random rng) {
        List<Group> g = new ArrayList<>();
        int lx = -fz, lz = fx;
        for (int s = -1; s <= 1; s += 2) {
            int n = 2 + rng.nextInt(3);
            List<Tile> t = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                int o = 1 + i, a = s * (hw + 2 + i);
                t.add(new Tile(x + fx * o + lx * a, z + fz * o + lz * a, fx, fz, false));
            }
            g.add(new Group(Kind.FLANK, src, t, fx, fz, lx * s, lz * s, true, own));
        }
        return g;
    }

    /** Slides (out, side) tried in order, nearest first: outward 0..2, sideways 0, +-1, +-2 (a flank row only away from its road). */
    static int[][] slides(Group g) {
        List<int[]> l = new ArrayList<>();
        for (int out = 0; out <= 2; out++)
            for (int a = 0; a <= 2; a++) {
                l.add(new int[]{out, a});
                if (a > 0 && !g.awayOnly()) l.add(new int[]{out, -a});
            }
        return l.toArray(new int[0][]);
    }

    /**
     * The group's tiles slid by (out, side), or null when a tile is inside or too close to a piece: the piece it dresses needs a
     * 1-block gap, every other piece the clearance, and a town-centre piece 8.
     */
    static List<Tile> candidate(List<Piece> pieces, Group g, int out, int side, int clearance) {
        List<Tile> t = g.shifted(out, side);
        for (Tile s : t)
            for (int i = 0; i < pieces.size(); i++) {
                Piece p = pieces.get(i);
                if (i != g.own() && CAP.matcher(base(p.name())).find()) continue;
                int need = i == g.own() ? 1 : clearance;
                if (CENTRE.matcher(base(p.name())).find()) need = Math.max(need, 8);
                if (p.b().gap(s.x(), s.z()) < need) return null;
            }
        return t;
    }

    /** True when the strip beyond the street's end (its width, depth blocks) touches no other piece. */
    static boolean openBeyond(List<Piece> pieces, int self, int dx, int dz, int depth) {
        Box b = pieces.get(self).b();
        int x0 = dx != 0 ? (dx > 0 ? b.x1() + 1 : b.x0() - depth) : b.x0(), x1 = dx != 0 ? (dx > 0 ? b.x1() + depth : b.x0() - 1) : b.x1();
        int z0 = dz != 0 ? (dz > 0 ? b.z1() + 1 : b.z0() - depth) : b.z0(), z1 = dz != 0 ? (dz > 0 ? b.z1() + depth : b.z0() - 1) : b.z1();
        for (int j = 0; j < pieces.size(); j++) {
            if (j == self || CAP.matcher(base(pieces.get(j).name())).find()) continue;
            Box q = pieces.get(j).b();
            if (q.x1() >= x0 && q.x0() <= x1 && q.z1() >= z0 && q.z0() <= z1) return false;
        }
        return true;
    }

    private static <T> void shuffle(List<T> l, Random r) {
        for (int i = l.size() - 1; i > 0; i--) { int j = r.nextInt(i + 1); T t = l.get(i); l.set(i, l.get(j)); l.set(j, t); }
    }
}
