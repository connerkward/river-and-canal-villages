package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.TownWallPiece;

import io.github.connerkward.tradewindlib.KitBridgePiece;

import io.github.connerkward.tradewindlib.Site;

import io.github.connerkward.tradewindlib.Plan;

import io.github.connerkward.tradewindlib.StyleRules;

import io.github.connerkward.tradewindlib.Style;

import io.github.connerkward.tradewindlib.Palettes;

import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.neoforged.fml.ModList;

/**
 * Plans the generated river town's bridge (DECISIONS 2026-12-08 23:30, 2026-12-08 23:55) on top of the town's {@link Plan},
 * from noise-only probes (nothing loaded). The bridge crosses the river at the centre street (u -3..3) from the quay row to the
 * far bank's first land row. Its kind and look come from the context style rules ({@link StyleRules}, data/tradewind/bridge_look.json,
 * docs/design/2026-12-09-context-style-rules.md; canal-towns 0.2.17): Chinese villages get the covered bridge, a one-bank town
 * (a village) a stone arch or a drawbridge, a two-bank town a drawbridge, fortified bridge or arch (a Ponte Vecchio on a wide river). The two
 * drawbridges need Create and a watermill site (the mill goes on the natural bank beyond the platform end with a straight,
 * level bank, joined to the hinge by a buried shaft trunk); without either they become the stone arch bridge.
 *
 * <p>The far bank gets a town of its own when it is level: half of those (when the whole far platform is level) are the
 * symmetric river village, a mirror of this bank's plan (canal loop, streets, market plaza at the bridgehead, town centre);
 * the rest the small far-bank grid of 0.2.11. A fortified bridge walls both towns. Never throws into town generation.</p>
 *
 * <p>Test overrides (JVM properties): {@code -Dcanaltowns.bridgeKind=draw|fort|arch|chinese|ponte}, {@code -Dcanaltowns.bridgeDouble=true|false} (leaf count of the two drawbridge kinds; default a 50 % roll),
 * {@code -Dcanaltowns.symmetric=true|false}.</p>
 */
final class RiverCrossing {
    private RiverCrossing() {}

    static final StringBuilder WHY = new StringBuilder();
    /**
     * Span limits in rows of river between the banks. MAX_ROWS was 50 until 0.2.38, which dropped the bridge (and its fort) on any
     * river wider than that (Millstead's is 52). The real ceiling is structure reach, not the bridge builder (arches, timber bays
     * and Ponte piers repeat to any length): vanilla only places a structure's pieces in chunks within {@value #REACH} blocks of
     * the start chunk's middle, so {@link #inReach} refuses a far end or far town that would be cut off; 80 rows leaves headroom
     * over the widest river the site test accepts (a 56-block search either side of a 6-wide minimum, measured 52 in a test world).
     */
    static final int MAX_ROWS = 80, MIN_ROWS = 16, RAMP = 10, REACH = 128;

    /** True when the world cell (x, z) is within {@value #REACH} blocks of the start chunk's middle, i.e. in a chunk that still sees this structure's start. */
    static boolean inReach(Structure.GenerationContext ctx, int x, int z) {
        return Math.abs(x - ctx.chunkPos().getMiddleBlockX()) <= REACH && Math.abs(z - ctx.chunkPos().getMiddleBlockZ()) <= REACH;
    }

    /** True when the whole far-bank plan frame (u +-halfU, v 0..rows) stands in reach. */
    private static boolean farInReach(Structure.GenerationContext ctx, Site far, int halfU, int rows) {
        for (int u : new int[]{-halfU, halfU}) for (int v : new int[]{0, rows + 2})
            if (!inReach(ctx, far.x(u, v), far.z(u, v))) return false;
        return true;
    }

    static void plan(Structure.GenerationContext ctx, Site site, Plan plan, Style style, int[] bank, net.minecraft.util.RandomSource random, int variant, java.util.List<WaterHouses.Spot> waterside, StructurePiecesBuilder out) {
        try {
            WALLS.get().clear();
            if (variant != 0) {                                         // razed town (MM-D538): its add-ons are ruins of themselves, or intact when their own flag is off
                boolean bridges = io.github.connerkward.tradewindlib.TownAddons.drawbridgesOn();
                boolean[] millDone = {false};
                if (bridges) run(ctx, site, plan, style, bank, random, waterside, out, true, !io.github.connerkward.tradewindlib.TownAddons.drawbridgeRazedOn(), millDone);
                if (!millDone[0]) ruinedMill(ctx, site, plan, style, bank, out);   // no drawbridge (or no bridge fitted): the water wheel still stands as its ruin
                return;
            }
            run(ctx, site, plan, style, bank, random, waterside, out, false, false, new boolean[1]);
        } catch (RuntimeException e) {
            CanalTowns.LOG.warn("[canaltowns] bridge planning failed, town without it: {}", e.toString());
        }
    }

    /** The far bank's own small town plan in its frame (v 0 = the far bank's first land row): quay street, centre street, cross street, lots. */
    static Plan farPlan() {
        Plan p = new Plan();
        // 14 rows of lots (tried 2026-12-08) left room for 0-2 houses; 22 rows give 5-10
        p.q = 0; p.vEnd = 22; p.vC = 22;
        p.fill(-24, 23, -Plan.FAIRWAY, -1, Plan.RIVER);
        p.fill(-24, 23, 0, 22, Plan.LOT);
        p.fillIf(-24, 23, 0, 3, Plan.STREET, Plan.LOT);
        p.fillIf(-2, 2, 0, 22, Plan.STREET, Plan.LOT);
        p.fillIf(-24, 23, 10, 13, Plan.STREET, Plan.LOT);
        return p;
    }

    /**
     * The symmetric river village's far plan: this bank's plan mirrored across the river (its own frame has v 0 at the far bank's
     * first land row, so the copy is a shift by q), {@code depth} rows deep. Full depth: canal loop, streets, market plaza at the
     * bridgehead, lots, landings, canal bridges. A shallower depth (the far bank is level only near the water) keeps the quay
     * street, the market plaza, the centre and cross streets and the lots, without the canal loop. Never copied: spill plots and
     * paths (they follow this bank's natural shore), piers and berths. River cells only up to half the river.
     */
    static Plan mirror(Plan near, int rows, int depth) {
        Plan p = new Plan();
        boolean full = depth >= near.vEnd - near.q;
        int keep = Math.min(Plan.FAIRWAY, Math.max(3, (rows - 2) / 2));
        p.q = 0; p.vC = near.vC - near.q; p.vEnd = Math.min(depth, near.vEnd - near.q);
        p.marketU0 = near.marketU0; p.marketU1 = near.marketU1;
        p.marketV0 = near.marketV0 - near.q; p.marketV1 = near.marketV1 - near.q;
        for (int u = Plan.U0; u < Plan.U1; u++) for (int v = near.q - keep; v <= near.q + p.vEnd; v++) {
            byte t = near.get(u, v);
            int r = v - near.q;
            if (t == Plan.SPILL_LOT || t == Plan.PATH) t = Plan.NONE;
            if (t == Plan.PIER) t = Plan.RIVER;
            if (!full) {                                                // no canal loop: its cells become the street or lots they cut
                if (t == Plan.CANAL) t = r < 0 ? Plan.RIVER : r <= 3 ? Plan.STREET : Plan.LOT;
                if (t == Plan.BRIDGE) t = Plan.STREET;
                if (t == Plan.LANDING && r != 0) t = Plan.STREET;
                if (t == Plan.STAIR && r != 1) t = Plan.STREET;
            }
            if (t == Plan.NONE) continue;
            p.set(u, r, t);
            if (Plan.in(u, v) && Plan.in(u, r)) p.stairDir[Plan.idx(u, r)] = near.stairDir[Plan.idx(u, v)];
        }
        if (!full) p.fillIf(-2, 2, 4, p.vEnd, Plan.STREET, Plan.LOT);  // the centre street runs out to the platform's end
        if (full) for (Plan.BridgeSpot b : near.bridges) p.bridges.add(new Plan.BridgeSpot(b.u(), b.v() - near.q, b.alongU()));
        return p;
    }

    /** Flat, dry land (water+0..+10) under a far platform: probes every 11 u and {@code step} v over v 2..vMax, at most {@code maxBad} misses. */
    private static boolean farLevel(Structure.GenerationContext ctx, Site far, int w, int uHalf, int vMax, int step, int maxBad) {
        for (int u = -uHalf; u <= uHalf; u += 4)                      // the far frontage must be dry land at its first row: a platform never fills the river
            if (Site.probe(ctx, far.x(u, 0), far.z(u, 0)).water()) { CanalTowns.LOG.debug("[canaltowns] far bank wet at u {}", u); return false; }
        int bad = 0, n = 0;
        for (int u = -uHalf; u <= uHalf; u += 11) for (int v = 2; v <= vMax; v += step) {
            Site.Probe pr = Site.probe(ctx, far.x(u, v), far.z(u, v));
            n++;
            if (pr.water() || pr.top() < w || pr.top() > w + 10) bad++;
        }
        CanalTowns.LOG.debug("[canaltowns] far bank u +-{} v 2..{}: {} of {} probes off-level (limit {})", uHalf, vMax, bad, n, maxBad);
        return bad <= maxBad;
    }

    /** First land row going away from the quay at column u (rows the town digs count as water), or MIN_VALUE if the water runs on. */
    private static int farBank(Structure.GenerationContext ctx, Site site, Plan plan, int u) {
        int v = plan.q - 1;
        while (plan.get(u, v) == Plan.RIVER) v--;
        for (int guard = 0; guard < MAX_ROWS; guard++, v--)
            if (!Site.probe(ctx, site.x(u, v), site.z(u, v)).water()) return v;
        return Integer.MIN_VALUE;
    }

    /** Test override {@code -Dcanaltowns.bridgeKind}, else null. */
    static String forcedKind() {
        String forced = System.getProperty("canaltowns.bridgeKind", "");
        return DrawbridgePiece.KINDS.contains(forced) ? forced : null;
    }

    /**
     * The town's context for the style rules (docs/design/2026-12-09-context-style-rules.md). A canal town's platform is a village
     * (one bank, 20-40 houses); with a full-depth symmetric town on the far bank it is a town. Terrain is a gorge when the far bank
     * stands 6+ above the water. Condition: this method only runs for intact towns (razed towns keep no bridge). Era: always normal
     * (the generator has no ancient towns).
     */
    static StyleRules.Context context(Style style, int waterRows, boolean bothBanks, int farRise) {
        StyleRules r = StyleRules.get();
        return new StyleRules.Context(Palettes.styleId(style.village().toString(), style.palette()), null, bothBanks ? "town" : "village",
                r.waterOf(waterRows), farRise >= 6 ? "gorge" : "flat", "intact", "normal");
    }

    /** The drawbridge add-on's own flag decides: a razed town with it on builds the bridge as a ruin of itself, with it off the working bridge. */
    static boolean ruinedBridge(boolean razedTown, boolean addonFlag) {
        return io.github.connerkward.tradewindlib.RazedTowns.addonRuined(addonFlag, razedTown);
    }

    /** Bank site of the watermill {side, u0, b} nearest the centre, or null. {@code clear}: blocks kept free outside a wall's gate. */
    private static int[] millSite(Structure.GenerationContext ctx, Site site, Plan plan, int[] bank, io.github.connerkward.tradewindlib.TownAddons.MillProvider millApi, int clear) {
        int[] best = null;
        for (int sd : new int[]{1, -1}) {
            for (int k = 0; k < 6; k++) {
                int u0 = sd > 0 ? Plan.HALF + 2 + clear + k * 3 : -Plan.HALF - 2 - clear - millApi.width() + 1 - k * 3;
                if (u0 < Plan.U0 + 1 || u0 + millApi.width() > Plan.U1 - 1) continue;
                int b = millBank(ctx, site, plan, bank, u0);
                if (b == Integer.MIN_VALUE) continue;
                if (best == null || Math.abs(u0) < Math.abs(best[1])) best = new int[]{sd, u0, b};
                break;
            }
        }
        return best;
    }

    /** Razed town (MM-D538): the water wheel add-on stands as a ruin of itself (charred, collapsed, no wheel) on the bank, when its flag is on. */
    private static void ruinedMill(Structure.GenerationContext ctx, Site site, Plan plan, Style style, int[] bank, StructurePiecesBuilder out) {
        var millApi = io.github.connerkward.tradewindlib.TownAddons.mill();
        if (millApi == null || !io.github.connerkward.tradewindlib.TownAddons.millRazedOn()) return;
        WHY.setLength(0);
        int[] best = millSite(ctx, site, plan, bank, millApi, 0);
        if (best == null) { CanalTowns.LOG.info("[canaltowns] razed town: no bank for the ruined watermill:{}", WHY); return; }
        var piece = millApi.createRuined(ctx.structureTemplateManager(), site, style.palette(), best[1], best[2]);
        if (piece != null) out.addPiece(piece);
    }

    /**
     * @param razedTown razed town (MM-D538): its add-ons are ruins of themselves
     * @param intactBridge razed town whose drawbridge flag is off: the drawbridge is built whole and working; true in an ordinary town
     * @param millDone out: set when this run placed the (ruined or intact) watermill
     */
    private static void run(Structure.GenerationContext ctx, Site site, Plan plan, Style style, int[] bank, net.minecraft.util.RandomSource random, java.util.List<WaterHouses.Spot> waterside, StructurePiecesBuilder out,
                            boolean razedTown, boolean intactBridge, boolean[] millDone) {
        boolean ruinedBridge = ruinedBridge(razedTown, !intactBridge);
        int w = site.waterY, q = plan.q;
        double kindRoll = random.nextDouble();
        boolean symRoll = random.nextDouble() < 0.5;
        String symForced = System.getProperty("canaltowns.symmetric", "");
        if (!symForced.isEmpty()) symRoll = Boolean.parseBoolean(symForced);
        int vfm = Integer.MAX_VALUE;
        for (int u : new int[]{-3, 0, 3}) {
            int f = farBank(ctx, site, plan, u);
            if (f == Integer.MIN_VALUE) { CanalTowns.LOG.info("[canaltowns] bridge: river too wide at u {}", u); return; }
            vfm = Math.min(vfm, f);
        }
        int len = q - vfm + 1;
        if (len < MIN_ROWS || len > MAX_ROWS) { CanalTowns.LOG.info("[canaltowns] bridge: span of {} rows out of range ({}..{})", len, MIN_ROWS, MAX_ROWS); return; }
        if (!inReach(ctx, site.x(0, vfm - RAMP), site.z(0, vfm - RAMP))) {   // the far ramp would stand outside the chunks that see this start: no bridge rather than half of one
            CanalTowns.LOG.info("[canaltowns] bridge: far bank at {} rows is beyond structure reach ({} blocks from the start chunk)", len, REACH); return;
        }
        int[] ground = new int[RAMP];
        for (int i = 0; i < RAMP; i++) ground[i] = Site.probe(ctx, site.x(0, vfm - 1 - i), site.z(0, vfm - 1 - i)).top();
        if (ground[0] > w + 10) { CanalTowns.LOG.info("[canaltowns] bridge: far bank {} blocks above the water", ground[0] - w); return; }
        // the far bank first (its size decides the town's size tier): the symmetric village (mirror of this bank's plan) when its whole
        // platform is level, else the small grid, else a ramp
        Site far = new Site(site.alongX, -site.vSign, site.alongX ? site.ox : site.ox + site.vSign * vfm,
                site.alongX ? site.oz + site.vSign * vfm : site.oz, w, site.riverWidth, site.coastal);
        Plan fp = null;
        boolean symmetric = false, fullMirror = false;
        if (symRoll) {
            if (farInReach(ctx, far, 44, plan.vEnd - q) && farLevel(ctx, far, w, 44, plan.vEnd - q, 10, 12)) { fp = mirror(plan, len, plan.vEnd - q); fullMirror = true; }
            else if (farInReach(ctx, far, 44, 22) && farLevel(ctx, far, w, 44, 22, 5, 9)) fp = mirror(plan, len, 22);
            symmetric = fp != null;
        }
        if (fp == null && farInReach(ctx, far, 24, 22) && farLevel(ctx, far, w, 22, 20, 6, 3)) fp = farPlan();
        // the look from the context rules
        StyleRules.Context cx = context(style, len - 2, fullMirror, ground[0] - w);
        StyleRules.Look look = StyleRules.get().derive(cx, kindRoll, Double.NaN);
        DrawbridgePiece.Geo geo = DrawbridgePiece.Geo.of(look);
        String kind = forcedKind() != null ? forcedKind() : look.kind();
        // arch style (Conner 2026-12-09 10:43, "i like both these bridge types"): the 0.2.24 slim arch or the 0.2.23 heavy one, per bridge seed;
        // an ancient or razed town leans heavy (70 / 30), others lean slim (35 / 65)
        boolean old = cx.era().equals("ancient") || cx.condition().equals("razed");
        geo = geo.withHeavy(new java.util.Random(site.ox * 73856093L ^ site.oz * 19349663L ^ 0x61c4L).nextDouble() < (old ? 0.7 : 0.35));
        if (!DrawbridgePiece.KINDS.contains(kind)) { CanalTowns.LOG.info("[canaltowns] bridge: rules give {} for {}, stone arches instead", kind, cx); kind = DrawbridgePiece.ARCH; }
        // the town's pier at u 3..5 stands where the bridge's cutwaters go: drop it (and its berth)
        plan.piers.removeIf(p -> Math.abs(p.u() + 1) <= 9);
        plan.berths.removeIf(b -> Math.abs(b[0]) <= 9);
        for (int u = -9; u <= 9; u++) for (int v = q - 12; v < q; v++) if (plan.get(u, v) == Plan.PIER) plan.set(u, v, Plan.RIVER);
        // kind: the drawbridges need Create, the config switch, room for the tower group and a mill site, else the stone arch bridge
        var millApi = io.github.connerkward.tradewindlib.TownAddons.mill();
        boolean create = ruinedBridge || (io.github.connerkward.tradewindlib.TownAddons.drawbridgesOn() && millApi != null && ModList.get().isLoaded("create"));   // a ruined bridge has no Create parts
        boolean dbl = DrawbridgePiece.leafy(kind) && random.nextBoolean();   // one leaf from the tower pier, or two meeting mid-channel
        String dblForced = System.getProperty("canaltowns.bridgeDouble", "");
        if (!dblForced.isEmpty()) dbl = Boolean.parseBoolean(dblForced);
        if (dbl && !DrawbridgePiece.fits(len, kind, true, geo)) dbl = false;
        if (!DrawbridgePiece.fits(len, kind, dbl, geo) || (DrawbridgePiece.leafy(kind) && !create)) {
            CanalTowns.LOG.info("[canaltowns] bridge: {} does not fit {} rows (create {}), stone arches instead", kind, len, create);
            kind = DrawbridgePiece.ARCH;
        }
        int side = 1, mu = 0, mv = q;
        if (DrawbridgePiece.leafy(kind)) {
            WHY.setLength(0);
            int[] best = millApi == null ? null : millSite(ctx, site, plan, bank, millApi, kind.equals(DrawbridgePiece.FORT) ? Plan.WAY_OUT : 0);     // side, u0, b
            if (best == null && ruinedBridge) {
                CanalTowns.LOG.info("[canaltowns] razed town: no bank for a watermill; the drawbridge ruin stands without one");
            } else if (best == null) {
                CanalTowns.LOG.info("[canaltowns] bridge: no bank for the watermill (q={}, w={}):{}; stone arches instead", q, w, WHY);
                kind = DrawbridgePiece.ARCH;
            } else {
                side = best[0];
                int u0 = best[1], b = best[2];
                mu = u0 + 6; mv = b + 3;                                // template gearbox column (local 6, 5)
                plan.fill(u0 - 1, u0 + millApi.width(), b - 3, b + millApi.depth() - 2, Plan.NONE);   // no houses or path under the mill
                var millPiece = razedTown && io.github.connerkward.tradewindlib.TownAddons.millRazedOn() ? millApi.createRuined(ctx.structureTemplateManager(), site, style.palette(), u0, b) : null;
                out.addPiece(millPiece != null ? millPiece : millApi.create(ctx.structureTemplateManager(), site, style.palette(), u0, b));
                millDone[0] = true;
            }
        }
        if (kind.equals(DrawbridgePiece.FORT)) {                         // a wall comes: room beside its corner towers, before any house takes it (MM-270)
            plan.widenQuayEnds();
            if (fp != null) fp.widenQuayEnds();
        }
        TownWallPiece farWall = fp == null || !kind.equals(DrawbridgePiece.FORT) ? null : TownWallPiece.of(CanalTowns.TOWN_WALL.get(), far, fp, look.palette(), look, ctx);
        if (fp != null) {
            out.addPiece(new OldCityPiece(far, fp, style.palette(), style.village().toString()));
            for (Plan.BridgeSpot b : fp.bridges) {
                Direction across = b.alongU() ? far.dirU() : far.dirV();
                out.addPiece(KitBridgePiece.create(ctx.structureTemplateManager(), "bridge_canal_7__" + style.palette(), far.pos(b.u(), w, b.v()), across));
            }
            CanalTownStructure.Houses h = new CanalTownStructure.Houses(ctx, far, fp, random, 0);
            if (farWall != null) h.keepFree(farWall);
            if (symmetric) h.townCentre(style.start());
            h.fillLots(style.houses(), Plan.LOT, Plan.STREET, symmetric ? 70 : 40);
            for (var p : h.pieces) out.addPiece(p);
            if (fullMirror) for (WaterHouses.Spot s : WaterHouses.shift(waterside, q)) out.addPiece(WaterHousePiece.of(far, s, style.palette(), false));   // frontage on both banks
            ground = new int[0];
            CanalTowns.LOG.info("[canaltowns] bridge town ({}): {} houses on the far bank", symmetric ? "symmetric, " + fp.vEnd + " rows deep" : "far grid", h.houseCount);
        }
        String palette = look.palette();   // chinese: suzhou only in a Chinese village, else the biome's own palette (reskin)
        if (kind.equals(DrawbridgePiece.FORT)) {
            TownWallPiece nearWall = TownWallPiece.of(CanalTowns.TOWN_WALL.get(), site, plan, palette, look, ctx);
            out.addPiece(nearWall); WALLS.get().add(nearWall);
            plan.waysOut((u, v) -> { Site.Probe p = Site.probe(ctx, site.x(u, v), site.z(u, v)); return p.water() || p.top() < w; });
            if (farWall != null) { out.addPiece(farWall); WALLS.get().add(farWall); }
        }
        out.addPiece(new DrawbridgePiece(site, q, vfm, side, mu, mv, ground, palette, kind, dbl && DrawbridgePiece.leafy(kind), geo, ruinedBridge));
        CanalTowns.LOG.info("[canaltowns] bridge: {} ({} leaf, {} scale, {} / {} / {} water, moss {} cracked {}) at {} over {} rows (q {} far {}), far bank {}, mill at u {} row {}, machinery side {}",
                kind, dbl && DrawbridgePiece.leafy(kind) ? "double" : "single", look.scale(), palette, cx.size(), cx.water(), look.moss(), look.cracked(),
                site.pos(0, w, q).toShortString(), len, q, vfm, fp == null ? "ramp" : symmetric ? "symmetric town" : "small town", mu, mv, side);
    }

    /** The town walls this thread's last {@link #plan} made; the town sets their height from its median house height once the houses stand. */
    static final ThreadLocal<java.util.List<TownWallPiece>> WALLS = ThreadLocal.withInitial(java.util.ArrayList::new);

    /**
     * The row b for a mill whose template x 0 sits at u0 (template z 2 = v b), or MIN_VALUE. The mill needs level-ish dry land under
     * its 13 x 10 footprint; the river side of it (template z 0..1) is a stone-walled moat the piece fills with water, so a natural
     * river bank is not required (the template's leat is fed by its own intake source).
     */
    private static int millBank(Structure.GenerationContext ctx, Site site, Plan plan, int[] bank, int u0) {
        int w = site.waterY;
        for (int db : new int[]{0, 2, -2, 4, -4, 6}) {
            int b = plan.q + db;
            boolean ok = true;
            for (int c : new int[]{0, 3, 6, 9, 12}) {
                for (int k : new int[]{2, 5, 8, 11}) {
                    int v = b + k - 2;
                    Site.Probe p = Site.probe(ctx, site.x(u0 + c, v), site.z(u0 + c, v));
                    if (p.water() || p.top() < w - 1 || p.top() > w + 6) { ok = false; WHY.append(" u0=" + u0 + ",b=" + b + ":c" + c + "k" + k + (p.water() ? " water" : " top-w=" + (p.top() - w))); break; }
                }
                if (!ok) break;
            }
            if (ok) return b;
        }
        return Integer.MIN_VALUE;
    }
}
