package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.Site;

import io.github.connerkward.tradewindlib.Masonry;

import io.github.connerkward.tradewindlib.StyleRules;

import io.github.connerkward.tradewindlib.Palettes;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The generated river town's bridge across the river on the centre street (DECISIONS 2026-12-08 23:30 and 2026-12-08 23:55). One
 * piece, five kinds, all built from one row layout ({@link #layout}): stone arches on piers with cutwaters, a stair ramp over a
 * solid abutment at each bank, the deck block at water + 5 (2 air under the arch springings, 4 under the crowns and under the
 * lowered leaf, so a vanilla boat passes under every arch).
 * <ul>
 *   <li>{@link #DRAW}: arches, a small roofed stone tower in mid-river, one Create bascule leaf over the {@link #CHAN}-row boat
 *       channel beside the tower, or (a per-town roll) two leaves hinged at opposite piers that meet mid-channel, a rest pier, a balustrade and lamps;</li>
 *   <li>{@link #FORT}: the same with crenellated parapets, a gatehouse on each bridgehead abutment and a crenellated gate tower
 *       with a raised portcullis in mid-river ({@link TownWallPiece} adds the town walls);</li>
 *   <li>{@link #ARCH}: a fixed medieval multi-arch bridge with pedestrian refuges over the cutwaters;</li>
 *   <li>{@link #CHINESE}: a covered "wind and rain" bridge: stone piers, timber beams and brackets, a tiled gallery roof and a
 *       two-tier pavilion over each pier;</li>
 *   <li>{@link #PONTE}: a Ponte Vecchio: wide arches on thick piers, small shops on corbels along both sides, an open terrace in
 *       the middle.</li>
 * </ul>
 *
 * <p>Frame: the town's (u, v, y); s = q - v counts rows from the near quay coping (s 0) to the far bank's first land row
 * (s {@link #rows()} - 1). The leafy kinds keep the Create drive of 0.2.11: mechanical bearing + sequenced gearshift at the
 * hinge, a gearbox and a riser to the buried shaft trunk at y = water - 9 to the watermill. Only blocks are placed here; the
 * program, the glue and the assembly are done at run time by {@link DrawbridgeLink}.</p>
 */
public final class DrawbridgePiece extends StructurePiece implements io.github.connerkward.tradewindlib.AddonPiece {
    public static final String DRAW = "draw", FORT = "fort", ARCH = "arch", CHINESE = "chinese", PONTE = "ponte", TIMBER = "timber";
    public static final List<String> KINDS = List.of(DRAW, FORT, ARCH, CHINESE, PONTE, TIMBER);
    public static final int LIMIT_BAY = 12;         // docs/research/2026-12-09-realistic-spans.md: the widest clear opening under timber beams

    public static final int HALF = 2;               // walkway u -2..2; the masonry body is u -3..3
    public static final int CHAN = 10;              // navigation channel rows (0.2.15: 6): a Small Ships galleon's beam is about 8.5, so 1.5 spare each side
    public static final int CHAN_OLD = 6;           // pieces saved by 0.2.15 and earlier have no "chan" tag: this
    public static final int TRUNK_DEPTH = 9;        // trunk y = water - 9, under the deepest river bed
    public static final int TOWER = 5;

    /**
     * The look numbers this piece builds with (canal-towns 0.2.17: from {@link StyleRules}, docs/design/2026-12-09-context-style-rules.md).
     * ramp = deckH - 1 stair rows at each bank; rest pier = max(2, pierRows); shops / pavilions are caps. Pieces saved before 0.2.17 have
     * no "look" tag and keep {@link #LEGACY}: 0.2.16's numbers, stone-brick masonry and its arch shape, so a half-generated bridge stays whole.
     */
    public record Geo(int deckH, int pierRows, int cutwater, int towerH, int gatehouses, int pavilions, int shops, int lampSpacing,
               double moss, double cracked, double mossyShare, double band, boolean legacy, boolean heavy) {
        int ramp() { return deckH - 1; }
        int rest() { return Math.max(2, pierRows); }
        static Geo of(StyleRules.Look l) {
            return new Geo(l.deckHeight(), l.pierRows(), l.cutwater(), l.towerHeight(), l.gatehouses(), l.pavilions(), l.shopsPerSide(), l.lampSpacing(),
                    l.moss(), l.cracked(), l.mossyShare(), l.mossBand(), false, false);
        }
        /** The 0.2.23 arch look (refuges over the piers, 3-row piers, arches of 7) instead of the 0.2.24 slim arch; ARCH kind only. */
        Geo withHeavy(boolean h) { return new Geo(deckH, pierRows, cutwater, towerH, gatehouses, pavilions, shops, lampSpacing, moss, cracked, mossyShare, band, legacy, h); }
    }
    public static final Geo LEGACY = new Geo(5, 3, 2, 8, 2, 99, 99, 0, 0, 0, 0, 1, true, false);

    /** Rows of the tower group + channel + rest pier: one hinge row, or two (a hinge row on the rest pier as well). */
    public static int central(int chan, boolean dbl, Geo g) { return TOWER + 1 + chan + (dbl ? 1 : 0) + g.rest(); }

    // segment types
    public static final int RAMP_NEAR = 0, RAMP_FAR = 1, SPAN = 3, PIER = 4, TOWERSEG = 5, HINGE = 6, CHANNEL = 7, SOLID = 8;
    public record Seg(int s0, int len, int type) {}

    public final Site site;
    public final int q, vfm, side, mu, mv;
    public final int[] ground;                       // far-bank ground y at rows vfm-1, vfm-2, ... (empty: a far town; stairs down to its quay)
    public final String palette, kind;
    public final boolean dbl;                        // two leaves, hinged at opposite piers, meeting mid-channel (else one leaf from the tower pier)
    public final int chan;                           // channel rows between the hinge rows
    public final Geo g;
    public final List<Seg> segs;
    private final Seg[] segAt;
    /** Razed town (MM-D538): the bridge stands as a ruin of itself, built through Tradewind Lib's ruin processor: charred, collapsed to stubs, no leaf, no Create machinery. */
    public final boolean ruined;

    DrawbridgePiece(Site site, int q, int vfm, int side, int mu, int mv, int[] ground, String palette, String kind, boolean dbl, Geo g) {
        this(site, q, vfm, side, mu, mv, ground, palette, kind, dbl, g, false);
    }

    DrawbridgePiece(Site site, int q, int vfm, int side, int mu, int mv, int[] ground, String palette, String kind, boolean dbl, Geo g, boolean ruined) {
        super(CanalTowns.DRAWBRIDGE.get(), 0, box(site, q, vfm, mu, mv, ground.length, leafy(kind)));
        this.site = site; this.q = q; this.vfm = vfm; this.side = side; this.mu = mu; this.mv = mv;
        this.ground = ground; this.palette = palette; this.kind = kind;
        this.dbl = dbl && leafy(kind); this.chan = CHAN; this.g = g; this.ruined = ruined;
        this.segs = layout(rows(), kind, this.dbl, chan, g); this.segAt = index(segs, rows());
    }

    public DrawbridgePiece(StructurePieceSerializationContext ctx, CompoundTag t) {
        super(CanalTowns.DRAWBRIDGE.get(), t);
        this.site = new Site(t.getBoolean("alongX"), t.getInt("vSign"), t.getInt("ox"), t.getInt("oz"), t.getInt("waterY"),
                t.getInt("riverWidth"), t.getBoolean("coastal"));
        this.q = t.getInt("q"); this.vfm = t.getInt("vfm"); this.side = t.getInt("side");
        this.mu = t.getInt("mu"); this.mv = t.getInt("mv");
        this.ground = t.getIntArray("ground");
        this.palette = t.getString("palette");
        String k = t.getString("kind");
        this.kind = KINDS.contains(k) ? k : DRAW;                   // 0.2.11 pieces had no kind: they were drawbridges
        this.dbl = t.getBoolean("double") && leafy(kind);
        this.chan = t.contains("chan") ? t.getInt("chan") : CHAN_OLD;
        this.g = t.contains("look") ? readGeo(t.getCompound("look")) : LEGACY;
        this.ruined = t.getBoolean("Ruined");
        this.segs = layout(rows(), kind, dbl, chan, g); this.segAt = index(segs, rows());
    }

    private static Geo readGeo(CompoundTag l) {
        return new Geo(l.getInt("deckH"), l.getInt("pierRows"), l.getInt("cutwater"), l.getInt("towerH"), l.getInt("gatehouses"), l.getInt("pavilions"),
                l.getInt("shops"), l.getInt("lamps"), l.getDouble("moss"), l.getDouble("cracked"), l.getDouble("mossyShare"), l.getDouble("band"), false, l.getBoolean("heavy"));
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag t) {
        t.putBoolean("alongX", site.alongX); t.putInt("vSign", site.vSign); t.putInt("ox", site.ox); t.putInt("oz", site.oz);
        t.putInt("waterY", site.waterY); t.putInt("riverWidth", site.riverWidth); t.putBoolean("coastal", site.coastal);
        t.putInt("q", q); t.putInt("vfm", vfm); t.putInt("side", side); t.putInt("mu", mu); t.putInt("mv", mv);
        t.putIntArray("ground", ground);
        t.putString("palette", palette);
        t.putString("kind", kind);
        t.putBoolean("double", dbl); t.putInt("chan", chan);
        if (ruined) t.putBoolean("Ruined", true);
        if (!g.legacy()) {
            CompoundTag l = new CompoundTag();
            l.putInt("deckH", g.deckH()); l.putInt("pierRows", g.pierRows()); l.putInt("cutwater", g.cutwater()); l.putInt("towerH", g.towerH());
            l.putInt("gatehouses", g.gatehouses()); l.putInt("pavilions", g.pavilions()); l.putInt("shops", g.shops()); l.putInt("lamps", g.lampSpacing());
            l.putDouble("moss", g.moss()); l.putDouble("cracked", g.cracked()); l.putDouble("mossyShare", g.mossyShare()); l.putDouble("band", g.band()); l.putBoolean("heavy", g.heavy());
            t.put("look", l);
        }
    }

    private static BoundingBox box(Site s, int q, int vfm, int mu, int mv, int ramp, boolean leafy) {
        int w = s.waterY;
        BoundingBox b = BoundingBox.fromCorners(s.pos(-9, w - 24, vfm - 2 - Math.max(ramp, 4)), s.pos(9, w + 5 + 15, q + 2));
        if (leafy) {
            b.encapsulate(s.pos(mu, w - TRUNK_DEPTH - 1, Math.min(q, mv)));
            b.encapsulate(s.pos(mu, w + 1, Math.max(q, mv)));
        }
        return b;
    }

    // ---- layout ----
    public static boolean leafy(String kind) { return kind.equals(DRAW) || kind.equals(FORT); }

    /** True when a river of {@code rows} rows (both bank rows included) takes this kind. */
    public static boolean fits(int rows, String kind, boolean dbl, Geo g) {
        int n = rows - 2 - 2 * g.ramp();                              // FORT gatehouses stand on the ramps: no rows of their own
        if (kind.equals(TIMBER)) {                                    // a beam bridge: every bay at most LIMIT_BAY clear
            if (n < 3) return false;
            for (Seg sg : layout(rows, kind, false, CHAN, g)) if (sg.type() == SPAN && sg.len() > LIMIT_BAY) return false;
            return true;
        }
        return leafy(kind) ? n >= central(CHAN, dbl, g) : kind.equals(PONTE) ? n >= 13 : n >= 3;   // a Ponte needs room for a shop each side of the terrace
    }

    /** Rows s 1..ramp and the last ramp water rows are the abutment ramps; between them spans and piers (and the tower group). */
    public static List<Seg> layout(int L, String kind, boolean dbl, int chan, Geo g) {
        List<Seg> out = new ArrayList<>();
        int R = g.ramp(), a = 1 + R, b = L - 2 - R, p = g.pierRows(), rest = g.rest();
        if (slimArch(kind, g)) p = Math.min(p, ARCH_PIER);
        out.add(new Seg(1, R, RAMP_NEAR));
        out.add(new Seg(b + 1, R, RAMP_FAR));
        boolean ponte = kind.equals(PONTE);
        int central = central(chan, dbl, g);
        if (leafy(kind) && b - a + 1 >= central) {
            int c = a + (b - a + 1 - central) / 2, e = c + TOWER + 1 + chan;
            spans(out, a, c - 1, p, 7);
            out.add(new Seg(c, TOWER, TOWERSEG));
            out.add(new Seg(c + TOWER, 1, HINGE));
            out.add(new Seg(c + TOWER + 1, chan, CHANNEL));
            if (dbl) out.add(new Seg(e++, 1, HINGE));                // the second leaf's hinge row, on the rest pier
            out.add(new Seg(e, rest, PIER));
            spans(out, e + rest, b, p, 7);
        } else if (ponte && b - a + 1 >= 3 * 6 + 2 * (p + 1)) spans(out, a, b, p + 1, 9, 3);     // a Ponte Vecchio has three wide arches
        else spans(out, a, b, ponte ? p + 1 : p, ponte ? 9 : slimArch(kind, g) ? ARCH_SPAN : 7);
        out.sort(Comparator.comparingInt(Seg::s0));
        return out;
    }

    /** Arches of about {@code target} rows between piers of {@code p} rows, as even as the length allows, the spare rows to the middle arches. */
    public static void spans(List<Seg> out, int a, int b, int p, int target) { spans(out, a, b, p, target, 0); }

    /** {@code fixedArches} > 0: exactly that many arches (when each gets at least 3 rows). */
    public static void spans(List<Seg> out, int a, int b, int p, int target, int fixedArches) {
        int n = b - a + 1;
        if (n <= 0) return;
        if (n < 3) { out.add(new Seg(a, n, SOLID)); return; }
        int k = Math.max(1, Math.round((n + p) / (float) (target + p)));
        while (k > 1 && (n - p * (k - 1)) / k < 3) k--;
        while ((n - p * (k - 1)) / k > target + 3 && (n - p * k) / (k + 1) >= 3) k++;
        if (fixedArches > 0 && (n - p * (fixedArches - 1)) / fixedArches >= 3) k = fixedArches;
        int tot = n - p * (k - 1);
        int[] sp = new int[k];
        for (int i = 0; i < k; i++) sp[i] = tot / k;
        Integer[] order = new Integer[k];
        for (int i = 0; i < k; i++) order[i] = i;
        final double c = (k - 1) / 2.0;
        java.util.Arrays.sort(order, Comparator.comparingDouble(i -> Math.abs(i - c)));
        for (int e = 0; e < tot % k; e++) sp[order[e]]++;
        int s = a;
        for (int i = 0; i < k; i++) {
            out.add(new Seg(s, sp[i], SPAN));
            s += sp[i];
            if (i < k - 1) { out.add(new Seg(s, p, PIER)); s += p; }
        }
    }

    private static Seg[] index(List<Seg> segs, int L) {
        Seg[] at = new Seg[Math.max(L, 0)];
        for (Seg g : segs) for (int s = g.s0(); s < g.s0() + g.len(); s++) if (s >= 0 && s < at.length) at[s] = g;
        return at;
    }

    // ---- geometry shared with DrawbridgeLink (all world positions) ----
    public int w() { return site.waterY; }
    /** Deck block y. Walking surface is deckY + 1. */
    public int deckY() { return w() + g.deckH(); }
    public int rows() { return q - vfm + 1; }
    public int leaves() { return !ruined && leafy(kind) && hingeS(0) >= 0 ? (dbl ? 2 : 1) : 0; }
    private int hingeS(int i) { int n = 0; for (Seg g : segs) if (g.type() == HINGE && n++ == i) return g.s0(); return -1; }
    /** The hinge row (v) of leaf i: 0 on the tower pier (the leaf runs toward the far bank), 1 (double) on the rest pier (toward the near bank). */
    public int hinge(int i) { return q - hingeS(i); }
    /** Rows of leaf i, its hinge row included: one leaf spans the whole channel; two meet in the middle of it. */
    public int leafRows(int i) { return 1 + (dbl ? (i == 0 ? (chan + 1) / 2 : chan / 2) : chan); }
    public int rowStep(int i) { return i == 0 ? -1 : 1; }
    public int maxLeafRows() { int m = 0; for (int i = 0; i < leaves(); i++) m = Math.max(m, leafRows(i)); return m; }
    public Direction dirU() { return site.dirU(); }
    public Direction toLeafEnd(int i) { return i == 0 ? site.dirV().getOpposite() : site.dirV(); }
    public BlockPos bearing(int i) { return site.pos(3 * side, deckY(), hinge(i)); }
    public BlockPos gearshift(int i) { return site.pos(4 * side, deckY(), hinge(i)); }
    public BlockPos pulse(int i) { return site.pos(4 * side, deckY() + 1, hinge(i)); }
    public Direction bearingFacing() { return side > 0 ? site.dirU().getOpposite() : site.dirU(); }
    public BlockPos at(int u, int y, int v) { return site.pos(u, y, v); }
    public int farRow(int i, int k) { return hinge(i) + rowStep(i) * k; }  // k-th row of leaf i (0 = hinge)

    // ---- placement ----
    private WorldGenLevel lv;
    private BoundingBox cb;
    private final BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();

    @Override
    public synchronized void postProcess(WorldGenLevel level, StructureManager sm, ChunkGenerator gen, RandomSource random,
                                         BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        lv = level; cb = chunkBox;
        try {
            if (ruined) written = new java.util.LinkedHashMap<>();
            build();
            if (ruined) ruinPass();
        } finally { lv = null; cb = null; written = null; }
    }

    /** Ruined form: the blocks this piece placed in this chunk and what stood there before. */
    private java.util.Map<Long, BlockState> written;

    private void place(BlockPos p, BlockState st) {
        if (written != null) written.putIfAbsent(p.asLong(), lv.getBlockState(p));
        lv.setBlock(p, st, Block.UPDATE_CLIENTS);
    }

    /**
     * Razes what {@link #build} placed through Tradewind Lib's ruin processor (the same rules as a ruined windmill): masonry stands to a stub above
     * the water, timber and the leaf are gone (the leaf is never built), loose spans collapse, growth and char on what is left. Cells it removes get
     * back what stood there before the bridge (water, the bed, air). Deterministic per block, so every chunk of the bridge agrees.
     */
    private void ruinPass() {
        java.util.List<net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo> list = new java.util.ArrayList<>();
        for (long k : written.keySet()) {
            BlockPos p = BlockPos.of(k);
            BlockState st = lv.getBlockState(p);
            if (!st.isAir()) list.add(new net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo(p, st, null));
        }
        long salt = site.ox * 73856093L ^ site.oz * 19349663L;
        var out = io.github.connerkward.tradewindlib.RuinProcessor.raze(lv, list, true, salt, w(), cb::isInside);
        java.util.Set<Long> kept = new java.util.HashSet<>();
        for (var i : out) {
            kept.add(i.pos().asLong());
            if (!cb.isInside(i.pos())) continue;
            if (!lv.getBlockState(i.pos()).equals(i.state()) && (written.containsKey(i.pos().asLong()) || lv.getBlockState(i.pos()).isAir())) lv.setBlock(i.pos(), i.state(), Block.UPDATE_CLIENTS);
        }
        for (var e : written.entrySet()) if (!kept.contains(e.getKey())) lv.setBlock(BlockPos.of(e.getKey()), e.getValue(), Block.UPDATE_CLIENTS);
    }

    private void build() {
        int w = w(), D = deckY(), L = rows();
        boolean farTown = ground.length == 0;
        // 1. clear the airspace over the water rows (trees, overhanging banks); on the two land rows only over the walkway
        for (int s = 0; s < L; s++) {
            boolean land = s == 0 || s == L - 1;
            int span = land ? 3 : 9;
            for (int u = -span; u <= span; u++) for (int y = land ? w + 2 : w + 1; y <= D + 14; y++) clearAt(u, s, y);
        }
        // 2. row by row
        for (int s = 1; s < L - 1; s++) {
            Seg g = segAt[s];
            if (g == null) { solidRow(s); continue; }
            int j = s - g.s0();
            switch (g.type()) {
                case RAMP_NEAR -> rampRow(s, j + 1, true);
                case RAMP_FAR -> { if (farTown) rampRow(s, g.len() - j, false); else solidRow(s); }
                case SPAN -> spanRow(s, j, g.len());
                case PIER -> pierRow(s, j, g.len());
                case TOWERSEG -> towerRow(s, j, g.len(), false);
                case HINGE -> hingeRow(s);
                case CHANNEL -> leafRow(s);
                default -> solidRow(s);
            }
        }
        for (Seg sg : segs) if (sg.type() == TOWERSEG && kind.equals(DRAW)) towerRoof(sg.s0(), sg.len());
        // FORT: a gatehouse over each bridgehead ramp (on the abutment, so it takes no river rows; Prague's bridge towers stand so)
        if (kind.equals(FORT)) for (Seg sg : segs) if ((sg.type() == RAMP_NEAR && g.gatehouses() >= 1) || (sg.type() == RAMP_FAR && g.gatehouses() >= 2))
            for (int j = 0; j < sg.len(); j++) towerRow(sg.s0() + j, j, sg.len(), true);
        // 3. the far landing without a far town: a deck row on the bank, then stairs that follow the ground inland
        if (!farTown) { solidRow(L - 1); ramp(); }
        // 4. kind dressing over the whole length
        if (kind.equals(CHINESE)) gallery();
        if (kind.equals(PONTE)) shops();
        if (g.lampSpacing() > 0) lamps();
        // 5. the bell at the town-side bridgehead (a meeting point both banks reach: it moved villager crossings from 1 to 8+ in 3 days)
        put(site.pos(-4 * (side == 0 ? 1 : side), w + 2, q + 1), with(block("minecraft:bell"), "attachment", "floor", "facing", "north"));
        if (leaves() > 0) machinery();
    }

    // ---- rows ----
    /** Ramp row whose stair stands i blocks above the street (i 1..ramp): stair at w+1+i, masonry under it to the bed, parapet beside. */
    private void rampRow(int s, int i, boolean near) {
        int y = w() + 1 + i;
        Direction up = near ? toFar() : toNear();
        boolean open = i >= 3 && !g.legacy();   // river-clear: low ramp rows stay masonry; higher rows stand on a beam with 2+ air over the water, so boats pass
        for (int u = -3; u <= 3; u++) {
            if (open) put(u, s, y - 1, masonry(u, s, y - 1)); else fillTo(u, s, y - 1);
            if (Math.abs(u) <= HALF) putClean(u, s, y, stair(kind.equals(TIMBER) ? woodStairs() : stoneStairs(), up, false));
            else { put(u, s, y, masonry(u, s, y)); parapet(u, s, y + 1, up); }
        }
        if (i == 1 && !kind.equals(FORT)) for (int sg = -1; sg <= 1; sg += 2) {   // lamp posts at the foot of each ramp (FORT: the wall-walk is there)
            put(3 * sg, s, y + 1, wall()); put(3 * sg, s, y + 2, wall()); put(3 * sg, s, y + 3, Blocks.LANTERN.defaultBlockState());
        }
    }

    /** Deck at D over masonry (abutments, short fills). */
    private void solidRow(int s) {
        int D = deckY();
        for (int u = -3; u <= 3; u++) { fillTo(u, s, D - 1); putClean(u, s, D, deck(u, s)); }
        for (int sg = -1; sg <= 1; sg += 2) parapet(3 * sg, s, D + 1);
    }

    /** Row j of an arch of {@code a} rows: haunch stairs at w+3 / w+4 on the two rows nearest each pier, open water under the rest. */
    private void spanRow(int s, int j, int a) {
        int w = w(), D = deckY(), e = Math.min(j, a - 1 - j);
        boolean middle = j == a - 1 - j;
        Direction toPier = j < (a - 1) / 2.0 ? toNear() : toFar();
        boolean chinese = kind.equals(CHINESE) || kind.equals(TIMBER);
        for (int u = -3; u <= 3; u++) {
            put(u, s, D, deck(u, s));
            if (chinese) {                                               // timber beams; stacked brackets out of the piers
                boolean beam = u == -3 || u == 0 || u == 3;
                if (beam) put(u, s, D - 1, log(site.dirV().getAxis()));
                if (e == 0) {
                    if (!beam) put(u, s, D - 1, stair(woodStairs(), toPier, true));
                    else put(u, s, D - 2, stair(woodStairs(), toPier, true));
                }
                continue;
            }
            if (!g.legacy()) { soffitCell(u, s, j, a, toPier); continue; }
            if (a >= 9) {                                                // wide span: a flatter segmental curve in half steps (2, 2.5, 3, 3.5, 4 air)
                if (e == 0) { put(u, s, w + 3, stair(stoneStairs(), toPier, true)); put(u, s, w + 4, masonry(u, s, w + 4)); }
                else if (e == 1) { put(u, s, w + 3, slab(true)); put(u, s, w + 4, masonry(u, s, w + 4)); }
                else if (e == 2) put(u, s, w + 4, middle ? slab(true) : stair(stoneStairs(), toPier, true));
                else if (e == 3) put(u, s, w + 4, slab(true));
            }
            else if (e == 0) { put(u, s, w + 3, stair(stoneStairs(), toPier, true)); put(u, s, w + 4, masonry(u, s, w + 4)); }
            else if (e == 1) put(u, s, w + 4, middle ? slab(true) : stair(stoneStairs(), toPier, true));
        }
        for (int sg = -1; sg <= 1; sg += 2) parapet(3 * sg, s, D + 1);
    }

    /**
     * The arch under deck cell (u, row j of an arch of a rows), as gen.js soffit(): 2 air at the springing rising on a segmental curve to
     * at most deckH - 1 air at the crown (rise = min(1.5, deckH - 3)), in half steps (a top slab, or an upside-down stair where the next row
     * inward is higher), masonry above it up to the deck.
     */
    private void soffitCell(int u, int s, int j, int a, Direction toPier) {
        int w = w(), D = deckY();
        double h = soffit(j, a), hIn = soffit(j < (a - 1) / 2.0 ? j + 1 : j - 1, a);
        int y = w + (int) Math.floor(h) + 1;
        if (slim()) {                                                  // the ring: its own stone (bricks over cobble), 1-2 blocks to the deck
            Masonry r = ring();
            if (h % 1 != 0) { putRing(u, s, y, hIn > h ? stair(r.stairs.defaultBlockState(), toPier, true) : top(r.slab.defaultBlockState())); y++; }
            for (; y < D; y++) putRing(u, s, y, r.full.defaultBlockState());
            return;
        }
        if (h % 1 != 0) { put(u, s, y, hIn > h ? stair(stoneStairs(), toPier, true) : slab(true)); y++; }
        for (; y < D; y++) put(u, s, y, masonry(u, s, y));
    }

    /** The 0.2.24 arch: piers 2 rows thick, arches of about 8, ring in a second stone, refuges back in 0.2.40 (MM-98), a coped wall for a parapet. */
    public static final int ARCH_PIER = 2, ARCH_SPAN = 8;
    public static boolean slimArch(String kind, Geo g) { return kind.equals(ARCH) && !g.legacy() && !g.heavy(); }
    private boolean slim() { return slimArch(kind, g); }

    public static final int SPRING = 2;
    public static final double ARCH_RISE = 1.5;
    public double soffit(int j, int a) {
        double rise = Math.max(0, Math.min(ARCH_RISE, g.deckH() - 1 - SPRING));
        int e = Math.min(j, a - 1 - j);
        double half = (a - 1) / 2.0, t = half > 0 ? (e + 0.5) / (half + 0.5) : 1;
        return Math.floor((SPRING + rise * Math.sqrt(Math.max(0, 1 - (1 - t) * (1 - t)))) * 2) / 2;
    }

    /**
     * Row j of a pier of {@code p} rows: masonry to the bed, pointed cutwaters upstream and downstream; ARCH: a bulb-out pedestrian
     * refuge over them (MM-98: the 0.2.24 slim arch had lost the 0.2.23 refuges; the slim pier is 2 rows, so its refuge bulbs out 2 blocks
     * (u 4..5, coped wall at 6) where the 0.2.23 one bulbed 1 (u 4, wall at 5)).
     */
    private void pierRow(int s, int j, int p) {
        int w = w(), D = deckY();
        boolean mid = p == 4 ? (j == 1 || j == 2) : j == p / 2;
        boolean refuge = kind.equals(ARCH);
        int e = slim() ? 5 : 4;                                       // outermost refuge deck column; the refuge wall stands at e + 1
        for (int u = -3; u <= 3; u++) { fillTo(u, s, D - 1); putClean(u, s, D, deck(u, s)); }
        for (int sg = -1; sg <= 1; sg += 2) {
            Direction in = sg > 0 ? site.dirU().getOpposite() : site.dirU();
            if (refuge) {
                for (int u = 4; u <= e; u++) { fillTo(u * sg, s, D - 1); put(u * sg, s, D, deck(u * sg, s)); }
                int x = (e + 1) * sg;
                fillTo(x, s, D); put(x, s, D + 1, slim() ? wall() : masonry(x, s, D + 1));
                if (mid) {
                    put(x, s, D + 2, Blocks.LANTERN.defaultBlockState());
                    if (g.cutwater() >= 2) { fillTo(x + sg, s, w + 1); put(x + sg, s, w + 2, stair(stoneStairs(), in, false)); }
                }
                if (j == 0 || j == p - 1) {                              // close the refuge's ends: a corbelled parapet block on the arch row beside
                    int so = j == 0 ? s - 1 : s + 1;
                    Direction toward = j == 0 ? toFar() : toNear();
                    for (int u = 4; u <= e; u++) {
                        put(u * sg, so, D - 1, stair(stoneStairs(), toward, true));
                        put(u * sg, so, D, masonry(u * sg, so, D));
                        if (slim()) put(u * sg, so, D + 1, wall());
                        else { put(u * sg, so, D + 1, masonry(u * sg, so, D + 1)); put(u * sg, so, D + 2, slab(false)); }
                    }
                }
                continue;
            }
            fillTo(4 * sg, s, w + 2); put(4 * sg, s, w + 3, stair(stoneStairs(), in, false));
            if (mid && g.cutwater() >= 2) { fillTo(5 * sg, s, w + 1); put(5 * sg, s, w + 2, stair(stoneStairs(), in, false)); }
            parapet(3 * sg, s, D + 1);
            if (j == p / 2 && kind.equals(DRAW)) put(3 * sg, s, D + 2, Blocks.LANTERN.defaultBlockState());
            if (j == p / 2 && kind.equals(FORT)) { put(3 * sg, s, D + 1, masonry(3 * sg, s, D + 1)); put(3 * sg, s, D + 2, wall()); put(3 * sg, s, D + 3, Blocks.LANTERN.defaultBlockState()); }
        }
    }

    /**
     * Row j of a tower of {@code n} rows (the mid-river tower; or, over a ramp, a FORT bridgehead gatehouse): a pier u -5..5 with cutwaters,
     * walls at u 3..4 either side, a 5-wide passage 4 high with an arched head on each face, an upper room, and a flat roof with
     * crenels (FORT; DRAW gets {@link #towerRoof}). FORT: a raised portcullis (iron bars) just inside each face.
     */
    private void towerRow(int s, int j, int n, boolean overRamp) {
        int w = w(), D = deckY(), top = D + g.towerH();
        boolean fort = kind.equals(FORT);
        boolean face = j == 0 || j == n - 1, inner = !face;
        if (!overRamp) for (int u = -5; u <= 5; u++) { fillTo(u, s, D - 1); putClean(u, s, D, deck(u, s)); }
        for (int sg = -1; sg <= 1; sg += 2) {
            Direction in = sg > 0 ? site.dirU().getOpposite() : site.dirU();
            Direction out = in.getOpposite();
            if (overRamp) { for (int u = 3; u <= 4; u++) fillTo(u * sg, s, top); }
            else {
                if (inner) { fillTo(6 * sg, s, w + 2); put(6 * sg, s, w + 3, stair(stoneStairs(), in, false)); }
                if (j >= 2 && j <= n - 3 && g.cutwater() >= 2) { fillTo(7 * sg, s, w + 1); put(7 * sg, s, w + 2, stair(stoneStairs(), in, false)); }
                for (int u = 3; u <= 4; u++) for (int y = D + 1; y <= top; y++) put(u * sg, s, y, masonry(u * sg, s, y));
                put(5 * sg, s, D + 1, fort ? masonry(5 * sg, s, D + 1) : wall());     // the ledge round the tower
            }
            if (face) put(2 * sg, s, D + 4, stair(stoneStairs(), out, true));        // arched head of the passage
            if (j == n / 2 && top >= D + 6) {                                        // side windows (open, no glass) / arrow slits
                put(4 * sg, s, D + 6, Blocks.AIR.defaultBlockState()); put(3 * sg, s, D + 6, Blocks.AIR.defaultBlockState());
                if (fort && top >= D + 7) { put(4 * sg, s, D + 7, Blocks.AIR.defaultBlockState()); put(3 * sg, s, D + 7, Blocks.AIR.defaultBlockState()); }
            }
        }
        for (int u = -2; u <= 2; u++) {
            put(u, s, D + 5, face ? masonry(u, s, D + 5) : planks());     // stone lintel on the faces, the upper room's floor inside
            for (int y = D + 6; y <= top; y++) put(u, s, y, face ? masonry(u, s, y) : Blocks.AIR.defaultBlockState());
        }
        if (face && top >= D + 7) {
            put(0, s, D + 7, Blocks.AIR.defaultBlockState());
            if (fort) put(0, s, D + 6, Blocks.AIR.defaultBlockState());   // arrow slit, 2 high
        }
        boolean bars = fort && (overRamp ? j == (s < rows() / 2 ? n - 2 : 1) : (j == 1 || j == n - 2));
        if (bars) for (int u = -1; u <= 1; u++) put(u, s, D + 4, Blocks.IRON_BARS.defaultBlockState());
        else if (j == n / 2) put(0, s, D + 4, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        if (fort) {                                                       // flat roof, crenels on the perimeter
            for (int u = -4; u <= 4; u++) {
                boolean edge = Math.abs(u) >= 3 || face;
                put(u, s, top + 1, edge ? masonry(u, s, top + 1) : slab(false));
                if (Math.abs(u) == 4 || (face && Math.abs(u) <= 4))
                    put(u, s, top + 2, Math.floorMod(u + j, 2) == 0 ? masonry(u, s, top + 2) : Blocks.AIR.defaultBlockState());
            }
            if (j == n / 2) for (int sg = -1; sg <= 1; sg += 2) put(4 * sg, s, top + 3, Blocks.LANTERN.defaultBlockState());
            if (j == shaftRow(n)) for (int sg = -1; sg <= 1; sg += 2) shaft(sg, s, j, n, overRamp, top);
        }
    }

    /** The row of a FORT tower (n rows) whose two walls carry the ladder shafts up to the roof battlement: not a face row, not the window row. */
    public static int shaftRow(int n) { return n >= 4 ? 1 : n / 2; }

    /**
     * A ladder shaft in the 2-thick tower wall (MM-100): the cell at u 3 is open from the passage floor up through the roof, a ladder on
     * the inner face of the wall behind it (u 4), reached from the passage at u 2. Its top is the cell above the roof deck, so the player
     * climbs out onto the roof walk with the crenels on the outside. The stand level at the foot is the passage floor of this row
     * (a ramp stair under a gatehouse, the deck in the mid-river tower).
     */
    private void shaft(int sg, int s, int j, int n, boolean overRamp, int top) {
        int w = w(), D = deckY();
        int floor;
        if (!overRamp) floor = D;
        else if (s < rows() / 2) floor = w + 2 + j;                       // near ramp: rampRow(s, j + 1)
        else floor = ground.length == 0 ? w + 1 + (n - j) : D;           // far ramp: rampRow(s, n - j); with no far town the rows are solid deck
        Direction in = sg > 0 ? site.dirU().getOpposite() : site.dirU();
        BlockState ladder = Blocks.LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING, in);
        for (int y = floor + 1; y <= top + 2; y++) {
            put(4 * sg, s, y, masonry(4 * sg, s, y));                      // backing, also where a window or crenel gap was
            put(3 * sg, s, y, ladder);
        }
    }

    /** DRAW tower roof: a gable whose ridge runs along u, over rows s0-1 .. s0+n (one row of overhang each side). */
    private void towerRoof(int s0, int n) {
        int D = deckY(), base = D + g.towerH() + 1, half = (n + 1) / 2;
        for (int r = -1; r <= n; r++) {
            if (r == n && !dbl && D + leafRows(0) - 1 >= base) continue;   // the raised leaf stands in the hinge row up to D + leafRows - 1: no overhang over it
            int d = Math.min(r + 1, n - r), s = s0 + r, y = base + d;
            boolean ridge = d >= half;
            for (int u = -5; u <= 5; u++) {
                if (ridge) { put(u, s, y - 1, roofFill()); put(u, s, y, roofSlab()); }
                else put(u, s, y, stair(roof(), r < n / 2.0 ? toFar() : toNear(), false));
                if (Math.abs(u) == 4 && r >= 0 && r < n) for (int yy = base - 1; yy < y; yy++) put(u, s, yy, masonry(u, s, yy));   // gables
            }
        }
    }

    /** The hinge row: the leaf's first row (timber) on the tower pier; the machinery side is built by {@link #machinery}. */
    private void hingeRow(int s) {
        int D = deckY();
        for (int u = -5; u <= 5; u++) fillTo(u, s, D - 1);
        leafRow(s);
        for (int sg = -1; sg <= 1; sg += 2) {
            Direction in = sg > 0 ? site.dirU().getOpposite() : site.dirU();
            fillTo(6 * sg, s, w() + 2); put(6 * sg, s, w() + 3, stair(stoneStairs(), in, false));
            if (sg == side) continue;
            for (int u = 3; u <= 5; u++) put(u * sg, s, D, masonry(u * sg, s, D));
            parapet(3 * sg, s, D + 1);
        }
    }

    private void leafRow(int s) { if (ruined) return; for (int u = -HALF; u <= HALF; u++) leafCell(u, s); }

    private void leafCell(int u, int s) { put(u, s, deckY(), Math.abs(u) == HALF ? log(site.dirV().getAxis()) : planks()); }

    /** Run time (after a stranded swing): the closed leaf i's deck blocks, where they are missing. */
    public synchronized void restoreLeaf(net.minecraft.server.level.ServerLevel level, int i) {
        lv = level; cb = getBoundingBox();
        try {
            for (int k = 0; k < leafRows(i); k++) {
                int s = q - farRow(i, k);
                for (int u = -HALF; u <= HALF; u++) if (lv.getBlockState(site.pos(u, deckY(), q - s)).isAir()) leafCell(u, s);
            }
        } finally { lv = null; cb = null; }
    }

    /** Far end without a far town: stairs from the deck that follow the ground inland, one block per row at most. */
    private void ramp() {
        int w = w();
        Direction away = site.dirV().getOpposite();
        int cur = deckY();
        for (int i = 0; i < ground.length; i++) {
            int s = q - (vfm - 1 - i);
            int prev = cur;
            cur += Integer.signum(Math.max(ground[i], w) - cur);
            for (int u = -HALF; u <= HALF; u++) {
                fillTo(u, s, cur - 1);
                for (int y = cur + 1; y <= cur + 6; y++) put(u, s, y, Blocks.AIR.defaultBlockState());
                if (cur > prev) put(u, s, cur, stair(stoneStairs(), away, false));
                else if (cur < prev) { put(u, s, cur, masonry(u, s, cur)); put(u, s, cur + 1, stair(stoneStairs(), away.getOpposite(), false)); }
                else put(u, s, cur, deck(u, s));
            }
        }
    }

    // ---- kind dressing ----
    /** CHINESE: posts and railing, a tiled gallery roof over the interior, a two-tier pavilion over each pier (or the middle). */
    private void gallery() {
        int D = deckY(), a = 1 + g.ramp(), b = rows() - 2 - g.ramp();
        List<Integer> pav = new ArrayList<>();
        for (Seg sg : segs) if (sg.type() == PIER) pav.add(sg.s0() + sg.len() / 2);
        if (pav.isEmpty()) pav.add((a + b) / 2);
        pav.removeIf(c -> c - 4 < a || c + 4 > b);
        if (pav.size() > g.pavilions()) {                                 // the most central ones
            double mid = (a + b) / 2.0;
            pav.sort(Comparator.comparingDouble(c -> Math.abs(c - mid)));
            pav = new ArrayList<>(pav.subList(0, Math.max(0, g.pavilions())));
        }
        for (int s = a; s <= b; s++) {
            boolean post = Math.floorMod(s - a, 2) == 0 || s == b;
            for (int sg = -1; sg <= 1; sg += 2) {
                if (post) for (int y = D + 1; y <= D + 2; y++) put(3 * sg, s, y, log(Direction.Axis.Y));   // 0.2.22: 2 clear, eaves on the post tops
                else { put(3 * sg, s, D + 1, fence()); put(3 * sg, s, D + 2, Blocks.AIR.defaultBlockState()); }
            }
            final int ss = s;
            if (pav.stream().anyMatch(c -> Math.abs(ss - c) <= 4)) continue;
            gableRow(s, 3, D + 3);
        }
        for (int s : new int[]{a, b}) put(0, s, D + 4, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        for (int c : pav) pavilion(c);
    }

    /** One row of a 45-degree roof whose ridge runs along v over u 0: eaves at u +-r, y0; ridge slab on top. */
    private void gableRow(int s, int r, int y0) {
        for (int u = -r; u <= r; u++) {
            int d = r - Math.abs(u);
            Direction in = u > 0 ? site.dirU().getOpposite() : site.dirU();
            if (u == 0) { put(u, s, y0 + d - 1, roofFill()); put(u, s, y0 + d, roofSlab()); }
            else put(u, s, y0 + d, stair(roof(), in, false));
        }
    }

    private void pavilion(int c) {
        int D = deckY();
        for (int su = -1; su <= 1; su += 2) for (int sv = -1; sv <= 1; sv += 2) for (int y = D + 1; y <= D + 5; y++) put(3 * su, c + 3 * sv, y, log(Direction.Axis.Y));
        // tier 1: rings at Chebyshev distance 4 (D+6) and 3 (D+7), the upper room's floor inside
        ring(c, 4, D + 6); ring(c, 3, D + 7);
        for (int du = -2; du <= 2; du++) for (int dv = -2; dv <= 2; dv++) put(du, c + dv, D + 7, planks());
        for (int su = -1; su <= 1; su += 2) for (int sv = -1; sv <= 1; sv += 2) {
            for (int y = D + 8; y <= D + 9; y++) put(2 * su, c + 2 * sv, y, log(Direction.Axis.Y));
            put(4 * su, c + 4 * sv, D + 7, stair(roof(), su > 0 ? site.dirU() : site.dirU().getOpposite(), false));   // upturned corners
        }
        for (int d = -1; d <= 1; d++) for (int sg = -1; sg <= 1; sg += 2) { put(2 * sg, c + d, D + 8, fence()); put(d, c + 2 * sg, D + 8, fence()); }
        // tier 2
        ring(c, 3, D + 10); ring(c, 2, D + 11); ring(c, 1, D + 12);
        put(0, c, D + 12, accent()); put(0, c, D + 13, roofSlab());
        put(0, c, D + 6, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
    }

    /** Roof stairs on the square ring at Chebyshev distance {@code d} round (u 0, s c), all facing in (up the slope). */
    private void ring(int c, int d, int y) {
        for (int du = -d; du <= d; du++) for (int dv = -d; dv <= d; dv++) {
            if (Math.max(Math.abs(du), Math.abs(dv)) != d) continue;
            Direction f;
            if (Math.abs(du) == d) f = du > 0 ? site.dirU().getOpposite() : site.dirU();
            else f = dv > 0 ? toNear() : toFar();
            put(du, c + dv, y, stair(roof(), f, false));
        }
    }

    /** PONTE: shops of 4 rows on both sides of the walkway, every third one two storeys, an open terrace in the middle. */
    private void shops() {
        int D = deckY(), a = 1 + g.ramp(), b = rows() - 2 - g.ramp(), mid = (a + b) / 2;
        int t0 = mid - 2, t1 = mid + 2;
        List<int[]> mods = new ArrayList<>();
        for (int s = a; s + 3 <= t0 - 1; s += 4) mods.add(new int[]{s, mods.size()});
        for (int s = b - 3; s >= t1 + 1; s -= 4) mods.add(new int[]{s, mods.size()});
        if (mods.size() > g.shops()) {                                    // a cap: the shops nearest the terrace, alternating banks (gen.js shops())
            List<int[]> near = new ArrayList<>(), far = new ArrayList<>(), take = new ArrayList<>();
            for (int[] md : mods) (md[0] < mid ? near : far).add(md);
            java.util.Collections.reverse(near); java.util.Collections.reverse(far);
            for (int i = 0; take.size() < g.shops() && (i < near.size() || i < far.size()); i++) {
                if (i < near.size() && take.size() < g.shops()) take.add(near.get(i));
                if (i < far.size() && take.size() < g.shops()) take.add(far.get(i));
            }
            take.sort(Comparator.comparingInt(x -> x[0]));
            mods = new ArrayList<>();
            for (int[] md : take) mods.add(new int[]{md[0], mods.size()});
        }
        boolean[] covered = new boolean[rows()];
        for (int[] md : mods) for (int r = 0; r < 4; r++) covered[md[0] + r] = true;
        for (int s = a; s <= b; s++) if (!covered[s]) {
            for (int sg = -1; sg <= 1; sg += 2) put(3 * sg, s, D + 1, wall());
            if (s == t0 || s == t1) for (int sg = -1; sg <= 1; sg += 2) put(3 * sg, s, D + 2, Blocks.LANTERN.defaultBlockState());
        }
        for (int[] md : mods) for (int sg = -1; sg <= 1; sg += 2) shop(md[0], sg, (md[1] % 3) == 1);
    }

    private void shop(int s0, int sg, boolean tall) {
        int D = deckY();
        Direction out = sg > 0 ? site.dirU() : site.dirU().getOpposite(), in = out.getOpposite();
        int roofY = tall ? D + 7 : D + 4;
        for (int r = 0; r < 4; r++) {
            int s = s0 + r;
            boolean end = r == 0 || r == 3;
            // floor: masonry over the body (u 3..4) on a stone corbel, planks cantilevered (u 5..6) on timber brackets
            put(3 * sg, s, D, masonry(3 * sg, s, D));
            put(4 * sg, s, D - 1, stair(stoneStairs(), in, true));
            put(4 * sg, s, D, masonry(4 * sg, s, D));
            put(5 * sg, s, D - 1, stair(woodStairs(), in, true));
            put(5 * sg, s, D, planks()); put(6 * sg, s, D, planks());
            for (int storey = 0; storey < (tall ? 2 : 1); storey++) {
                int y0 = D + 1 + 3 * storey;
                for (int y = y0; y <= y0 + 2; y++) for (int u = 3; u <= 6; u++) {
                    BlockState bs;
                    boolean corner = end && (u == 3 || u == 6);
                    if (corner) bs = log(Direction.Axis.Y);
                    else if (end) bs = storey == 0 ? planks() : accent();                          // party walls
                    else if (u == 3) bs = storey == 0 ? planks() : accent();                       // shop front
                    else if (u == 6) bs = accent();                                                // river side
                    else bs = Blocks.AIR.defaultBlockState();
                    put(u * sg, s, y, bs);
                }
                if (storey == 1) for (int u = 4; u <= 5; u++) put(u * sg, s, y0 - 1, planks());      // upper floor
                // openings (no glass): the shop door and a shuttered counter on the street, shuttered windows at the back and upstairs
                if (r == 1 && storey == 0) door(3 * sg, s, y0, out);
                if (r == 2 && storey == 0) put(3 * sg, s, y0 + 1, trapdoor(in));
                if (r == 2 && storey == 1) put(3 * sg, s, y0 + 1, trapdoor(in));
                if (r == 1 || r == 2) put(6 * sg, s, y0 + 1, trapdoor(out));
            }
            if (r == 2) put(5 * sg, s, D + 1, Blocks.BARREL.defaultBlockState());
            // roof: a low gable along v, ridge between u 4 and 5, eave over the river at u 7
            put(3 * sg, s, roofY, stair(roof(), out, false));
            put(4 * sg, s, roofY + 1, stair(roof(), out, false));
            put(5 * sg, s, roofY + 1, stair(roof(), in, false));
            put(6 * sg, s, roofY, stair(roof(), in, false));
            put(7 * sg, s, roofY - 1, stair(roof(), in, false));
            put(4 * sg, s, roofY, planks()); put(5 * sg, s, roofY, planks());
            if (r == 1) put(4 * sg, s, roofY - 1, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        }
    }

    // ---- the Create drive ----
    private void machinery() {
        int w = w(), D = deckY(), yt = w - TRUNK_DEPTH, n = leaves(), hLast = hinge(n - 1);
        String vAxis = site.dirV().getAxis().getName(), uAxis = dirU().getAxis().getName();
        Block bearingB = block("create:mechanical_bearing"), gs = block("create:sequenced_gearshift");
        Block shaft = block("create:shaft"), gearbox = block("create:gearbox");
        // per hinge: the winch house beside it: bearing, gearshift, gearbox at deck level, a pocket over the gearshift for the pulse
        for (int i = 0; i < n; i++) {
            int h = hinge(i);
            for (int u = 3; u <= 5; u++) {
                put(site.pos(u * side, D + 1, h), masonry(u * side, q - h, D + 1));
                put(site.pos(u * side, D + 2, h), slab(false));
            }
            put(bearing(i), with(bearingB, "facing", bearingFacing().getName()));
            put(gearshift(i), with(gs, "axis", uAxis, "vertical", "false", "state", "0"));
            put(site.pos(5 * side, D, h), with(gearbox, "axis", vAxis));
            put(pulse(i), Blocks.AIR.defaultBlockState());
            for (int y = yt + 1; y < D; y++) put(site.pos(5 * side, y, h), with(shaft, "axis", "y"));
        }
        // trunk: mill column -> along u under the quay row -> corner -> along v under the river bed (a gearbox tee below each hinge)
        for (int u = 5 * side; side > 0 ? u < mu : u > mu; u += side) put(site.pos(u, yt, q), with(shaft, "axis", uAxis));
        put(site.pos(5 * side, yt, q), with(gearbox, "axis", "y"));
        for (int v = q - 1; v > hLast; v--) put(site.pos(5 * side, yt, v), with(shaft, "axis", vAxis));
        for (int i = 0; i < n; i++) put(site.pos(5 * side, yt, hinge(i)), with(gearbox, "axis", uAxis));
        if (mv == q) put(site.pos(mu, yt, q), with(gearbox, "axis", vAxis));
        else {
            put(site.pos(mu, yt, q), with(gearbox, "axis", "y"));
            int dir = Integer.signum(mv - q);
            for (int v = q + dir; v != mv; v += dir) put(site.pos(mu, yt, v), with(shaft, "axis", vAxis));
            put(site.pos(mu, yt, mv), with(gearbox, "axis", uAxis));
        }
        for (int y = yt + 1; y < w; y++) put(site.pos(mu, y, mv), with(shaft, "axis", "y"));
    }

    /**
     * FORT side wall with a wall-walk behind its crenels (MM-100). {@code u} is +-3 and {@code y} the block above the local deck block
     * (the old parapet's row). Out from the walkway: a step (bottom stair rising outward) at u 3, a walk ledge at u 4 whose top is one
     * block above the deck (a stair rising along the ramp on {@code rampUp} rows), and the outer wall at u 5: solid up to head height,
     * then a merlon / gap every other row. A player steps deck -> stair -> ledge (0.5 + 0.5) and stands at y + 1 with the crenels on the outside.
     * The ledge is corbelled out over open water; the outer wall stands on it.
     */
    private void battlement(int u, int s, int y, Direction rampUp) {
        int sg = Integer.signum(u);
        Direction out = sg > 0 ? site.dirU() : site.dirU().getOpposite();
        put(3 * sg, s, y, stair(stoneStairs(), out, false));
        put(4 * sg, s, y - 1, masonry(4 * sg, s, y - 1));
        put(4 * sg, s, y, rampUp == null ? masonry(4 * sg, s, y) : stair(stoneStairs(), rampUp, false));
        m.set(site.x(4 * sg, q - s), y - 2, site.z(4 * sg, q - s));
        if (cb.isInside(m) && lv.getBlockState(m).isAir()) put(4 * sg, s, y - 2, stair(stoneStairs(), out.getOpposite(), true));   // corbel
        for (int yy = y - 1; yy <= y + 1; yy++) put(5 * sg, s, yy, masonry(5 * sg, s, yy));
        put(5 * sg, s, y + 2, Math.floorMod(s, 2) == 0 ? masonry(5 * sg, s, y + 2) : Blocks.AIR.defaultBlockState());
    }

    /** The parapet at the walkway's edge (u +-3) on a deck or ramp row, by kind: balustrade, crenels, or a coped stone wall. */
    private void parapet(int u, int s, int y) { parapet(u, s, y, null); }

    private void parapet(int u, int s, int y, Direction rampUp) {
        switch (kind) {
            case FORT -> battlement(u, s, y, rampUp);
            case ARCH -> { if (slim()) put(u, s, y, wall()); else { put(u, s, y, masonry(u, s, y)); put(u, s, y + 1, slab(false)); } }
            case TIMBER -> put(u, s, y, fence());
            default -> put(u, s, y, wall());
        }
    }

    /** Lanterns on the parapet tops every lampSpacing rows between the ramps (gen.js lamps). */
    private void lamps() {
        int D = deckY(), a = 1 + g.ramp(), b = rows() - 2 - g.ramp(), N = g.lampSpacing();
        for (int s = a; s <= b; s++) {
            if (!((s - a) % N == N / 2 || (s == (a + b) / 2 && b - a < N))) continue;
            Seg sg = segAt[s];
            if (sg == null || sg.type() == CHANNEL || sg.type() == HINGE || sg.type() == TOWERSEG) continue;
            if (kind.equals(CHINESE) || kind.equals(PONTE)) continue;       // the gallery and the shops carry their own lanterns
            for (int sgn = -1; sgn <= 1; sgn += 2) {
                BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
                boolean fort = kind.equals(FORT);                   // FORT: the lamps stand in the outer wall (u 5), clear of the wall-walk
                int lu = fort ? 5 : 3, y0 = fort ? D + 3 : D + 1;
                for (int y = y0; y <= y0 + 3; y++) {
                    p.set(site.x(lu * sgn, q - s), y, site.z(lu * sgn, q - s));
                    if (!cb.isInside(p)) break;
                    if (lv.getBlockState(p).isAir()) { if (y > D + 1) put(p.immutable(), Blocks.LANTERN.defaultBlockState()); break; }
                }
            }
        }
    }

    // ---- block helpers ----
    private void put(int u, int s, int y, BlockState st) { put(site.pos(u, y, q - s), st); }
    /** A walking surface: placed without weathering (decks, ramp treads stay clean). */
    private void putClean(int u, int s, int y, BlockState st) { BlockPos p = site.pos(u, y, q - s); if (cb.isInside(p)) place(p, st); }
    private void put(BlockPos p, BlockState st) {
        if (!cb.isInside(p)) return;
        if (!g.legacy()) st = mas().weather(st, p.getX(), p.getY(), p.getZ(), w(), deckY());
        place(p, st);
    }
    private Masonry ringMas;
    private Masonry ring() {
        if (ringMas == null) ringMas = new Masonry(mas(), Masonry.ringBase(mas().full));
        return ringMas;
    }
    private void putRing(int u, int s, int y, BlockState st) {
        BlockPos p = site.pos(u, y, q - s);
        if (!cb.isInside(p)) return;
        place(p, ring().weather(st, p.getX(), p.getY(), p.getZ(), w(), deckY()));
    }
    private static BlockState top(BlockState s) { return s.hasProperty(SlabBlock.TYPE) ? s.setValue(SlabBlock.TYPE, SlabType.TOP) : s; }
    private Masonry mas;
    private Masonry mas() {
        if (mas == null) mas = new Masonry(palette, g.moss(), g.cracked(), g.mossyShare(), g.band(), site.ox * 31 + site.oz);
        return mas;
    }
    private void clearAt(int u, int s, int y) {
        m.set(site.x(u, q - s), y, site.z(u, q - s));
        if (!cb.isInside(m)) return;
        BlockState b = lv.getBlockState(m);
        if (!b.isAir() && b.getFluidState().isEmpty()) lv.setBlock(m, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    /** Masonry from {@code top} downward until something solid (piers, abutments, cutwaters reach the river bed). */
    private void fillTo(int u, int s, int top) {
        int x = site.x(u, q - s), z = site.z(u, q - s);
        for (int y = top, n = 0; n < 40; y--, n++) {
            m.set(x, y, z);
            if (!cb.isInside(m)) return;
            BlockState b = lv.getBlockState(m);
            if (y < top && !b.isAir() && b.getFluidState().isEmpty() && !b.canBeReplaced() && !b.is(net.minecraft.tags.BlockTags.LEAVES)) return;
            BlockState st = masonry(u, s, y);
            place(m.immutable(), g.legacy() ? st : mas().weather(st, x, y, z, w(), deckY()));
        }
    }

    private Direction toFar() { return site.dirV().getOpposite(); }
    private Direction toNear() { return site.dirV(); }

    public static int hash(int x, int y, int z) {
        int h = x * 73428767 ^ y * 912931 ^ z * 4382893;
        h ^= h >>> 13; h *= 0x5bd1e995; h ^= h >>> 15;
        return h & 0x7fffffff;
    }
    private boolean desert() { return palette.equals("desert"); }
    /** The old city's masonry (as OldCityPiece.oldStone): stone bricks, some cracked, mossy at the waterline; sandstone in the desert. */
    public static BlockState masonry(boolean desert, int x, int y, int z, int w) {
        int r = hash(x, y, z) % 100;
        if (desert) return (r < 60 ? Blocks.CUT_SANDSTONE : r < 85 ? Blocks.SANDSTONE : Blocks.SMOOTH_SANDSTONE).defaultBlockState();
        if (y <= w + 1 && r < 30) return Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
        return (r < 82 ? Blocks.STONE_BRICKS : r < 92 ? Blocks.CRACKED_STONE_BRICKS : Blocks.MOSSY_STONE_BRICKS).defaultBlockState();
    }
    private BlockState masonry(int u, int s, int y) {
        return g.legacy() ? masonry(desert(), site.x(u, q - s), y, site.z(u, q - s), w()) : mas().full.defaultBlockState();
    }
    private BlockState deck(int u, int s) {
        if (kind.equals(TIMBER) && !g.legacy()) return planks();
        if (Math.abs(u) >= 3) return masonry(u, s, deckY());
        if (slim()) return ring().full.defaultBlockState();
        if (!g.legacy()) return mas().full.defaultBlockState();
        int r = hash(site.x(u, q - s), 7, site.z(u, q - s)) % 100;
        if (desert()) return (r < 55 ? Blocks.SMOOTH_SANDSTONE : Blocks.CUT_SANDSTONE).defaultBlockState();
        if (kind.equals(CHINESE)) return (r < 70 ? Blocks.STONE_BRICKS : Blocks.POLISHED_ANDESITE).defaultBlockState();
        return (r < 55 ? Blocks.STONE_BRICKS : r < 75 ? Blocks.COBBLESTONE : r < 90 ? Blocks.STONE : Blocks.CRACKED_STONE_BRICKS).defaultBlockState();
    }
    private BlockState stoneStairs() {
        if (!g.legacy()) return mas().stairs.defaultBlockState();
        return (desert() ? Blocks.SANDSTONE_STAIRS : Blocks.STONE_BRICK_STAIRS).defaultBlockState();
    }
    private BlockState slab(boolean top) {
        BlockState s = g.legacy() ? (desert() ? Blocks.SANDSTONE_SLAB : Blocks.STONE_BRICK_SLAB).defaultBlockState() : mas().slab.defaultBlockState();
        return top && s.hasProperty(SlabBlock.TYPE) ? s.setValue(SlabBlock.TYPE, SlabType.TOP) : s;
    }
    private BlockState wall() { return g.legacy() ? (desert() ? Blocks.SANDSTONE_WALL : Blocks.STONE_BRICK_WALL).defaultBlockState() : mas().wall.defaultBlockState(); }
    private BlockState planks() { return Palettes.state(palette, "planks", Blocks.OAK_PLANKS); }
    private BlockState woodStairs() { return Palettes.state(palette, "stairs", Blocks.OAK_STAIRS); }
    private BlockState fence() { return Palettes.state(palette, "fence", Blocks.OAK_FENCE); }
    private BlockState accent() { return Palettes.state(palette, "accent", Blocks.STONE_BRICKS); }
    private BlockState roof() { return Palettes.state(palette, "roof", Blocks.OAK_STAIRS); }
    private BlockState roofSlab() { return Palettes.state(palette, "roof_slab", Blocks.OAK_SLAB); }
    /** The full block under a ridge slab: the roof's own material when it exists as a block (deepslate tiles, bricks), else planks. */
    private BlockState roofFill() {
        String id = BuiltInRegistries.BLOCK.getKey(roof().getBlock()).getPath().replace("_stairs", "");
        for (String c : new String[]{id + "s", id}) {
            Block b = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(c));
            if (b != Blocks.AIR && !(b instanceof StairBlock) && !(b instanceof SlabBlock)) return b.defaultBlockState();
        }
        return planks();
    }
    private BlockState log(Direction.Axis axis) {
        BlockState l = Palettes.state(palette, "log", Blocks.OAK_LOG);
        return l.hasProperty(RotatedPillarBlock.AXIS) ? l.setValue(RotatedPillarBlock.AXIS, axis) : l;
    }
    private BlockState trapdoor(Direction facing) {
        return with(Palettes.block(palette, "trapdoor", Blocks.OAK_TRAPDOOR), "facing", facing.getName(), "open", "true", "half", "top");
    }
    private void door(int u, int s, int y, Direction facing) {
        Block d = Palettes.block(palette, "door", Blocks.OAK_DOOR);
        put(u, s, y, with(d, "facing", facing.getName(), "half", "lower"));
        put(u, s, y + 1, with(d, "facing", facing.getName(), "half", "upper"));
    }
    private static BlockState stair(BlockState base, Direction facing, boolean top) {
        BlockState s = base;
        if (s.hasProperty(StairBlock.FACING)) s = s.setValue(StairBlock.FACING, facing);
        if (s.hasProperty(StairBlock.HALF)) s = s.setValue(StairBlock.HALF, top ? Half.TOP : Half.BOTTOM);
        return s;
    }

    public static Block block(String id) { return BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)); }

    /** {@code block} with string properties ("axis","x", ...); unknown properties are skipped. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static BlockState with(Block b, String... kv) {
        BlockState s = b.defaultBlockState();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            Property p = b.getStateDefinition().getProperty(kv[i]);
            if (p == null) continue;
            java.util.Optional<?> v = p.getValue(kv[i + 1]);
            if (v.isPresent()) s = s.setValue(p, (Comparable) v.get());
        }
        return s;
    }
}
