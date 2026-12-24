package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.CoarseExistence;

import io.github.connerkward.tradewindlib.BridgePiece;

import io.github.connerkward.tradewindlib.GorgeGen;

import io.github.connerkward.tradewindlib.Site;

import io.github.connerkward.tradewindlib.BridgeGen;


import io.github.connerkward.tradewindlib.LocalWood;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * {@code tradewind_canal_villages:bridge}: the ancient stone bridge with a later timber retrofit ({@code variant "retrofit"}) or the illager bridge
 * outpost ({@code "illager"}) over a sea-level river with land on both banks (DECISIONS 2026-12-09). Both are on by default
 * ({@code ancientBridges}, {@code illagerBridges}). The layout is noise-only like {@link Site}: probes across the river along the crossing
 * line fix the bridge's rows, deck height and approaches; the camp elements are placed on probed flat ground beside the road, off the
 * approach corridor, never in water. Spawns: the structure JSON's {@code spawn_overrides} (outpost-style pillager / vindicator, in
 * the pieces only) plus the persistent raiders placed with the camp.
 */
public final class BridgeStructure extends Structure implements CoarseExistence {
    public static final MapCodec<BridgeStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            settingsCodec(i), Codec.STRING.fieldOf("variant").forGetter(s -> s.variant)).apply(i, BridgeStructure::new));

    static final int APPROACH = 9, MIN_WATER = 8, MAX_WATER = 30;
    final String variant;

    public BridgeStructure(StructureSettings settings, String variant) { super(settings); this.variant = variant; }

    @Override public StructureType<?> type() { return CanalTowns.BRIDGE.get(); }

    boolean illager() { return variant.equals(BridgeGen.ILLAGER) || variant.equals(GorgeGen.ILLAGER); }

    /** Gorge variants cross a dry canyon on a stone arc; the river variants cross sea-level water. */
    boolean gorge() { return GorgeGen.isGorge(variant); }

    /** The roll plus, for river variants, the biome-only river test (0 height samples); gorge sites are pure terrain, so the roll alone. */
    @Override
    public boolean coarseExists(GenerationContext ctx) {
        WorldgenRandom roll = new WorldgenRandom(new LegacyRandomSource(0L));
        roll.setLargeFeatureWithSalt(ctx.seed(), ctx.chunkPos().x, ctx.chunkPos().z, illager() ? 0x1b0c4a : 0x1b0c4b);
        double chance = gorge() ? CanalTowns.gorgeChance(illager()) : CanalTowns.bridgeChance(illager());
        if (roll.nextDouble() >= chance) return false;
        return gorge() || Site.coarseBridge(ctx) != null;
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        WorldgenRandom roll = new WorldgenRandom(new LegacyRandomSource(0L));
        roll.setLargeFeatureWithSalt(ctx.seed(), ctx.chunkPos().x, ctx.chunkPos().z, illager() ? 0x1b0c4a : 0x1b0c4b);
        double chance = gorge() ? CanalTowns.gorgeChance(illager()) : CanalTowns.bridgeChance(illager());
        if (roll.nextDouble() >= chance) return Optional.empty();
        Site site;
        Layout lay;
        int s0 = Site.probes();
        if (gorge()) {
            GorgeSite gs = findGorge(ctx);
            if (gs == null) return Optional.empty();
            site = gs.site();
            lay = layoutGorge(ctx, gs, roll);
            if (lay == null) return Optional.empty();
            if (RoadGuard.roadCrosses(ctx, lay.pieces) || onCaravanRoute(lay.pieces)) {
                CanalTowns.LOG.info("[canaltowns] {} bridge at chunk {}: skipped, caravan-roads road crosses site", variant, ctx.chunkPos());
                return Optional.empty();
            }
            CanalTowns.LOG.info("[canaltowns] {} bridge at chunk {}: gorge {} rows, {} deep, {} parts, {} noise columns", variant, ctx.chunkPos(),
                    gs.b() - gs.a() + 1, gs.rim() - gs.floor(), lay.pieces.size(), Site.probes() - s0);
        } else {
            site = Site.find(ctx, false);
            if (site == null) return Optional.empty();
            lay = layout(ctx, site, roll);
            if (lay == null) return Optional.empty();
            if (RoadGuard.roadCrosses(ctx, lay.pieces) || onCaravanRoute(lay.pieces)) {
                CanalTowns.LOG.info("[canaltowns] {} bridge at chunk {}: skipped, caravan-roads road crosses site", variant, ctx.chunkPos());
                return Optional.empty();
            }
            CanalTowns.LOG.info("[canaltowns] {} bridge at chunk {}: river {} rows, deck dy {}, {} parts, {} noise columns", variant, ctx.chunkPos(), lay.water, lay.D, lay.pieces.size(), Site.probes() - s0);
        }
        BlockPos at = site.pos(0, site.waterY, lay.v0 + lay.top.length / 2);
        return Optional.of(new GenerationStub(at, b -> lay.pieces.forEach(b::addPiece)));
    }

    private static final int ROUTE_MARGIN = 8;

    /**
     * Non-blocking check against already-planned/captured Caravan Roads {@code ROAD} routes (never blocks on
     * {@code RoadNetwork.plan} or loads chunks; ignores {@code WATER} sea routes).
     */
    @SuppressWarnings("unchecked")
    private static boolean onCaravanRoute(List<BridgePiece> pieces) {
        if (!net.neoforged.fml.ModList.get().isLoaded("tradewind_caravan_roads")) return false;
        try {
            Object overworld = Class.forName("dev.connerward.caravanroads.CaravanServer").getMethod("overworld").invoke(null);
            if (!(overworld instanceof net.minecraft.server.level.ServerLevel level)) return false;
            List<BoundingBox> boxes = new ArrayList<>(pieces.size());
            for (BridgePiece bp : pieces) boxes.add(bp.getBoundingBox());

            Object net = Class.forName("io.github.profetgit.countryroads.plan.RoadNetwork")
                    .getMethod("get", net.minecraft.server.level.ServerLevel.class).invoke(null, level);
            if (net != null) {
                List<?> plans = (List<?>) net.getClass().getMethod("readyPlans").invoke(net);
                for (Object plan : plans) {
                    double[] xs = (double[]) plan.getClass().getField("x").get(plan);
                    double[] zs = (double[]) plan.getClass().getField("z").get(plan);
                    int n = Math.min(xs.length, zs.length);
                    for (int i = 0; i < n; i++) {
                        int px = (int) Math.round(xs[i]), pz = (int) Math.round(zs[i]);
                        if (hitsAnyBox(boxes, px, pz)) return true;
                    }
                }
            }

            var liveField = Class.forName("dev.connerward.caravanroads.graph.CaravanGraphState").getDeclaredField("live");
            liveField.setAccessible(true);
            Object state = liveField.get(null);
            if (state != null) {
                List<List<BlockPos>> roadPolys = new ArrayList<>();
                synchronized (state) {
                    java.util.Collection<?> edges = (java.util.Collection<?>) state.getClass().getMethod("edges").invoke(state);
                    for (Object edge : edges) {
                        Object kind = edge.getClass().getField("kind").get(edge);
                        if (kind == null || !kind.toString().equals("ROAD")) continue;
                        roadPolys.add(new ArrayList<>((List<BlockPos>) edge.getClass().getField("polyline").get(edge)));
                    }
                }
                for (List<BlockPos> poly : roadPolys) {
                    for (BlockPos p : poly) {
                        if (hitsAnyBox(boxes, p.getX(), p.getZ())) return true;
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
        return false;
    }

    private static boolean hitsAnyBox(List<BoundingBox> boxes, int x, int z) {
        for (BoundingBox b : boxes) {
            if (x >= b.minX() - ROUTE_MARGIN && x <= b.maxX() + ROUTE_MARGIN
                    && z >= b.minZ() - ROUTE_MARGIN && z <= b.maxZ() + ROUTE_MARGIN) return true;
        }
        return false;
    }

    record Layout(List<BridgePiece> pieces, int[] top, int v0, int D, int water) {}

    private Layout layout(GenerationContext ctx, Site site, WorldgenRandom rnd) {
        int wy = site.waterY;
        // 1. the crossing line u = 0: probe every block from 14 rows into the river's far land to 70 rows into the near land
        int vMin = -(site.riverWidth + 22), vMax = 26;
        int n = vMax - vMin + 1;
        Site.Probe[] pr = new Site.Probe[n];
        for (int i = 0; i < n; i++) pr[i] = Site.probe(ctx, site.x(0, vMin + i), site.z(0, vMin + i));
        // the water run that contains the river centre
        int mid = -site.riverWidth / 2 - vMin;
        int lo = -1, hi = -1;
        for (int i = Math.max(0, mid - 6); i <= Math.min(n - 1, mid + 6) && lo < 0; i++) if (pr[i].water()) { lo = i; hi = i; }
        if (lo < 0) return null;
        while (lo > 0 && pr[lo - 1].water()) lo--;
        while (hi < n - 1 && pr[hi + 1].water()) hi++;
        int water = hi - lo + 1;
        if (water < MIN_WATER || water > MAX_WATER) return null;
        int a0 = lo - APPROACH, a1 = hi + APPROACH;
        if (a0 < 0 || a1 >= n) return null;
        int[] top = new int[a1 - a0 + 1];
        int bankMax = Integer.MIN_VALUE;
        for (int i = a0; i <= a1; i++) {
            Site.Probe q = pr[i];
            boolean inRun = i >= lo && i <= hi;
            if (!inRun && q.water()) return null;                    // a second water body on the approach
            top[i - a0] = q.water() ? q.floor() - wy : q.top() - wy;
            if (q.water() && q.top() != wy) return null;             // not the river's level (a sloping river)
            if (!inRun && (i == lo - 1 || i == lo - 2 || i == hi + 1 || i == hi + 2)) bankMax = Math.max(bankMax, top[i - a0]);
            if (inRun && top[i - a0] < -14) return null;
        }
        int D = Math.max(5, Math.min(9, bankMax + 3));
        if (D - Math.min(top[0], top[top.length - 1]) > APPROACH + 2) return null;
        for (int i = 0; i < top.length; i++) if (top[i] > D + 1 && !(i >= APPROACH - 0 && i < top.length - APPROACH)) return null;   // the approach must not need a deep cutting
        int v0 = vMin + a0;
        // 2. the timber: cut where the bridge stands
        if (spires(ctx, site, wy + D, v0, top.length)) return null;
        String wood = localWood(ctx, site, wy, v0 + top.length / 2);
        long seed = ctx.seed() ^ ctx.chunkPos().toLong() * 0x9E3779B97F4A7C15L;
        boolean ill = illager();
        List<BridgePiece> out = new ArrayList<>();
        out.add(new BridgePiece(site, BridgePiece.BRIDGE, variant, 0, v0, wy, 0, seed, 0, 0, D, top, wood, ill, ill ? 0.85 : 0.7));
        if (!ill) return new Layout(out, top, v0, D, water);
        // 3. the camp
        List<CampRect> taken = new ArrayList<>();
        taken.add(new CampRect(-7, v0 - 2, 7, v0 + top.length + 1));
        int vN = v0 + top.length, vF = v0 - 1;                      // first row beyond the near / far approach
        barricade(ctx, site, out, taken, ill, vN, 1, seed + 1, wood);
        barricade(ctx, site, out, taken, ill, vF, -1, seed + 2, wood);
        for (int k = 0; k < 8; k++) if (place(ctx, site, out, taken, BridgePiece.TOWER, ill, (k % 2 == 0 ? 1 : -1) * (9 + k / 2 * 3), vN + 4 + k % 3 * 2, 0, seed + 3, 5, 0, wood)) break;
        for (int k = 0; k < 8; k++) if (place(ctx, site, out, taken, BridgePiece.TOWER, ill, (k % 2 == 0 ? -1 : 1) * (9 + k / 2 * 3), vF - 5 - k % 3 * 2, 0, seed + 4, 5, 0, wood)) break;
        int fu = -11, fv = vN + 13;
        place(ctx, site, out, taken, BridgePiece.FIRE, ill, fu, fv, 0, seed + 5, 0, 0, wood);
        int tents = 0;
        for (int k = 0; k < 6 && tents < 3; k++) {
            double ang = (k * 60 + rnd.nextInt(25)) * Math.PI / 180;
            int tu = fu + (int) Math.round(Math.cos(ang) * 9), tv = fv + (int) Math.round(Math.sin(ang) * 9);
            int rot = 0; double best = -9;
            for (int r = 0; r < 4; r++) {                           // the open end (local -z) faces the fire
                int[] zh = BridgePiece.turn(0, -1, r);
                double dot = zh[0] * (fu - tu) + zh[1] * (fv - tv);
                if (dot > best) { best = dot; rot = r; }
            }
            if (place(ctx, site, out, taken, BridgePiece.TENT, ill, tu, tv, rot, seed + 10 + k, 6, k, wood)) tents++;
        }
        place(ctx, site, out, taken, BridgePiece.CAGE, ill, 12, vN + 12, 0, seed + 30, 0, 0, wood);
        int razed = 0;
        for (int k = 0; k < 8 && razed < 3; k++) {
            int su = rnd.nextBoolean() ? 1 : -1;
            if (place(ctx, site, out, taken, BridgePiece.RAZED, ill, su * (12 + rnd.nextInt(10)), vN + 22 + rnd.nextInt(24), rnd.nextInt(4), seed + 40 + k, 5 + rnd.nextInt(3), 4 + rnd.nextInt(3), wood)) razed++;
        }
        return new Layout(out, top, v0, D, water);
    }

    // ------------------------------------------------------------------ gorge variants (DECISIONS 2026-12-09)

    /** A canyon site: the crossing frame, the rim height, the floor, and the surface profile along v relative to the rim. */
    record GorgeSite(Site site, int[] top, int a, int b, int rim, int floor) {}

    static final int GORGE_MIN_WIDTH = 10, GORGE_MAX_WIDTH = 28, GORGE_REACH = 60, GORGE_APPROACH = 7;

    /**
     * Find a dry canyon under the chunk middle: a run of {@value #GORGE_MIN_WIDTH}..{@value #GORGE_MAX_WIDTH} rows at least
     * {@link GorgeGen#MIN_DEPTH} below the rim, with dry ground near deck level for {@value #GORGE_APPROACH} rows either side.
     * The frame is tried along X first, then along Z; the first that fits wins (deterministic, so a seed replays).
     *
     * <p>Performance only (MM-222), same verdicts as the 0.2.38 search ({@code GorgeSearchTest} checks this against a frozen
     * copy over random terrain): the result is remembered per cell ({@link GorgeMemo}), and within one search every column
     * is read once ({@link GorgeSearch}: the 5x5 window's lines overlap heavily) and its water-surface height only when
     * the rim / approach tests ask for it.</p>
     */
    static GorgeSite findGorge(GenerationContext ctx) {
        var gen = ctx.chunkGenerator();
        var acc = ctx.heightAccessor();
        var rs = ctx.randomState();
        int bx = ctx.chunkPos().getMiddleBlockX(), bz = ctx.chunkPos().getMiddleBlockZ();
        return GorgeMemo.get(rs, ctx.chunkPos().toLong(), GorgeMemo.mode(acc), () -> GorgeSearch.find(new GorgeSearch.Heights() {
            @Override public int oceanFloor(int x, int z) { return gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, acc, rs); }
            @Override public int worldSurface(int x, int z) { return gen.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, acc, rs); }
        }, bx, bz));
    }

    /** The bridge over the gorge, plus the camp on both rims for the illager variant. */
    private Layout layoutGorge(GenerationContext ctx, GorgeSite gs, WorldgenRandom rnd) {
        Site site = gs.site();
        int rim = gs.rim();
        int v0 = -GORGE_REACH;
        int[] top = gs.top();
        // trim to the approach rows plus a margin, so the piece is no wider than the crossing
        int lo = Math.max(0, gs.a() - GORGE_APPROACH - 1), hi = Math.min(top.length - 1, gs.b() + GORGE_APPROACH + 1);   // MM-D634: the wider search finds gorges whose approach rows touch the line's end (arraycopy -1)
        int[] trimmed = new int[hi - lo + 1];
        System.arraycopy(top, lo, trimmed, 0, trimmed.length);
        v0 += lo;

        if (spires(ctx, site, rim, v0, trimmed.length)) return null;
        String wood = localWood(ctx, site, rim, v0 + trimmed.length / 2);
        long seed = ctx.seed() ^ ctx.chunkPos().toLong() * 0x9E3779B97F4A7C15L;
        boolean ill = illager();
        List<BridgePiece> out = new ArrayList<>();
        out.add(new BridgePiece(site, BridgePiece.BRIDGE, variant, 0, v0, rim, 0, seed, 0, 0, 0, trimmed, wood, ill, ill ? 0.85 : 0.7));
        if (!ill) return new Layout(out, trimmed, v0, 0, 0);

        List<CampRect> taken = new ArrayList<>();
        taken.add(new CampRect(-7, v0 - 1, 7, v0 + trimmed.length + 1));
        int vN = v0 + trimmed.length, vF = v0 - 1;
        barricade(ctx, site, out, taken, ill, vN, 1, seed + 1, wood);
        barricade(ctx, site, out, taken, ill, vF, -1, seed + 2, wood);
        for (int k = 0; k < 8; k++) if (place(ctx, site, out, taken, BridgePiece.TOWER, ill, (k % 2 == 0 ? 1 : -1) * (9 + k / 2 * 3), vN + 4 + k % 3 * 2, 0, seed + 3, 5, 0, wood)) break;
        for (int k = 0; k < 8; k++) if (place(ctx, site, out, taken, BridgePiece.TOWER, ill, (k % 2 == 0 ? -1 : 1) * (9 + k / 2 * 3), vF - 5 - k % 3 * 2, 0, seed + 4, 5, 0, wood)) break;
        int fu = -11, fv = vN + 13;
        place(ctx, site, out, taken, BridgePiece.FIRE, ill, fu, fv, 0, seed + 5, 0, 0, wood);
        int tents = 0;
        for (int k = 0; k < 6 && tents < 3; k++) {
            double ang = (k * 60 + rnd.nextInt(25)) * Math.PI / 180;
            int tu = fu + (int) Math.round(Math.cos(ang) * 9), tv = fv + (int) Math.round(Math.sin(ang) * 9);
            int rot = 0; double best = -9;
            for (int r = 0; r < 4; r++) {
                int[] zh = BridgePiece.turn(0, -1, r);
                double dot = zh[0] * (fu - tu) + zh[1] * (fv - tv);
                if (dot > best) { best = dot; rot = r; }
            }
            if (place(ctx, site, out, taken, BridgePiece.TENT, ill, tu, tv, rot, seed + 10 + k, 6, k, wood)) tents++;
        }
        place(ctx, site, out, taken, BridgePiece.CAGE, ill, 12, vN + 12, 0, seed + 30, 0, 0, wood);
        // Far-rim camp presence: an extra tent / fire near the far watchtower when level ground permits
        place(ctx, site, out, taken, BridgePiece.TENT, ill, -10, vF - 14, 0, seed + 35, 6, 3, wood);
        place(ctx, site, out, taken, BridgePiece.TENT, ill, 10, vF - 16, 2, seed + 36, 6, 4, wood);
        // Razed gorge-bridge town: occupied plaza/well + clustered house foundations on both rims
        for (int[] wc : new int[][]{{0, vN + 18}, {-8, vN + 22}, {8, vN + 22}, {0, vF - 20}}) {
            if (place(ctx, site, out, taken, BridgePiece.WELL, ill, wc[0], wc[1], 0, seed + 38, 0, 0, wood)) break;
        }
        int razed = 0;
        for (int k = 0; k < 18 && razed < 6; k++) {
            int su = (k % 2 == 0) ? 1 : -1;
            boolean farSide = k % 3 == 2;
            int rv = farSide ? (vF - 18 - rnd.nextInt(26)) : (vN + 16 + rnd.nextInt(36));
            int ru = su * (10 + rnd.nextInt(18));
            if (place(ctx, site, out, taken, BridgePiece.RAZED, ill, ru, rv, rnd.nextInt(4), seed + 40 + k, 5 + rnd.nextInt(3), 4 + rnd.nextInt(3), wood)) razed++;
        }
        return new Layout(out, trimmed, v0, 0, 0);
    }

    private static String localWood(GenerationContext ctx, Site site, int y, int v) {
        String wood = LocalWood.at(ctx, site.x(0, v), y, site.z(0, v));
        CanalTowns.LOG.info("[canaltowns] bridge at chunk {}: timber {}", ctx.chunkPos(), wood);
        return wood;
    }

    /** The barricade across one road end: as near the bridge as the ground allows, a few rows further out on a slope (MM-361: the savanna gorge had none). */
    private void barricade(GenerationContext ctx, Site site, List<BridgePiece> out, List<CampRect> taken, boolean ill, int end, int dir, long seed, String wood) {
        for (int off = CampRect.BARRICADE_OFF; off <= CampRect.BARRICADE_OFF + 8; off += 2)
            if (place(ctx, site, out, taken, BridgePiece.BARRICADE, ill, 0, end + dir * off, dir > 0 ? 0 : 2, seed, 0, 0, wood)) return;
    }

    /**
     * Eroded badlands grow their spires after the terrain noise, so no height probe sees them: one stood through a gorge bridge (MM-361).
     * True when that biome touches the crossing.
     */
    private static boolean spires(GenerationContext ctx, Site site, int y, int v0, int len) {
        for (int v = v0; v < v0 + len + 4; v += 4) for (int u = -8; u <= 8; u += 8)
            if (Site.biome(ctx, site.x(u, v), y, site.z(u, v)).is(net.minecraft.world.level.biome.Biomes.ERODED_BADLANDS)) return true;
        return false;
    }

    /** Place one camp part at (ou, ov) if the ground under its footprint is dry and level enough and it misses everything already placed. */
    private boolean place(GenerationContext ctx, Site site, List<BridgePiece> out, List<CampRect> taken, String part, boolean ill, int ou, int ov, int rot, long seed,
                          int a, int b, String wood) {
        BridgePiece probe = new BridgePiece(site, part, variant, ou, ov, site.waterY + 1, rot, seed, a, b, 0, new int[0], wood, true, 0);
        BoundingBox bb = probe.getBoundingBox();
        int u0 = Math.min(site.u(bb.minX(), bb.minZ()), site.u(bb.maxX(), bb.maxZ())), u1 = Math.max(site.u(bb.minX(), bb.minZ()), site.u(bb.maxX(), bb.maxZ()));
        int v0 = Math.min(site.v(bb.minX(), bb.minZ()), site.v(bb.maxX(), bb.maxZ())), v1 = Math.max(site.v(bb.minX(), bb.minZ()), site.v(bb.maxX(), bb.maxZ()));
        CampRect r = new CampRect(u0, v0, u1, v1);
        for (CampRect t : taken) if (t.hit(r, 1)) return false;
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        boolean gorge = gorge();
        for (int i = 0; i <= 2; i++) for (int j = 0; j <= 2; j++) {
            Site.Probe p = Site.probe(ctx, site.x(u0 + (u1 - u0) * i / 2, v0 + (v1 - v0) * j / 2), site.z(u0 + (u1 - u0) * i / 2, v0 + (v1 - v0) * j / 2));
            if (p.water()) return false;
            if (gorge ? (p.top() < site.waterY - 6 || p.top() > site.waterY + 6) : p.top() < site.waterY) return false;
            lo = Math.min(lo, p.top()); hi = Math.max(hi, p.top());
        }
        if (hi - lo > (part.equals(BridgePiece.TOWER) ? 1 : 3)) return false;   // a watchtower's legs may not stand on a slope (stilt limit 8)
        taken.add(r);
        out.add(new BridgePiece(site, part, variant, ou, ov, hi + 1, rot, seed, a, b, 0, new int[0], wood, true, 0));
        return true;
    }
}
