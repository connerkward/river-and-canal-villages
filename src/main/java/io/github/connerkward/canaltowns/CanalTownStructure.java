package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.TownWallPiece;

import io.github.connerkward.tradewindlib.CoarseExistence;

import io.github.connerkward.tradewindlib.KitBridgePiece;

import io.github.connerkward.tradewindlib.Site;

import io.github.connerkward.tradewindlib.RuinRules;

import io.github.connerkward.tradewindlib.Plan;

import io.github.connerkward.tradewindlib.StyleRules;

import io.github.connerkward.tradewindlib.Style;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.Pools;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.JigsawBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.level.levelgen.structure.pools.EmptyPoolElement;
import net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.pools.alias.PoolAliasLookup;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * {@code tradewind_canal_villages:canal_town}: a canal/river town that is a real village start. findGenerationPoint does the chance
 * roll and the noise-only site test ({@link Site#find}); the layout, the old-city piece, the kit bridges and the
 * village's own jigsaw pieces (town centre, houses, their villagers) are built lazily in the stub, like vanilla
 * jigsaw structures. Nothing here touches loaded chunks or searches for structures.
 */
public final class CanalTownStructure extends Structure implements CoarseExistence {
    public static final MapCodec<CanalTownStructure> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.mapCodec(i -> i.group(
            settingsCodec(i),
            com.mojang.serialization.Codec.INT.optionalFieldOf("variant", 0).forGetter(s -> s.variant)).apply(i, CanalTownStructure::new));

    /** {@link RuinRules#INTACT}, {@link RuinRules#RUINED} (canal_town_ruined) or {@link RuinRules#BURNT} (legacy canal_town_burnt: built as razed; canal_town_razed is the spawned id, _ruined and _burnt are aliases kept for saved worlds). */
    public final int variant;

    public CanalTownStructure(StructureSettings settings) { this(settings, 0); }
    public CanalTownStructure(StructureSettings settings, int variant) { super(settings); this.variant = variant; }

    @Override public StructureType<?> type() { return CanalTowns.CANAL_TOWN.get(); }

    /**
     * Vanilla's Structure.generate, restated on this class. Measured 2026-12-07 (test world s8675309, /canaltowns sites):
     * through the inherited method 4 of 7 sites came back as INVALID_START after a full layout (another mod's hook on
     * the base method drops starts there; Streams Reflowing ships a Structure mixin, not inspected: its licence forbids
     * analysis). A canal town is meant to sit on the river, so it keeps vanilla's own logic. Verified by the town's
     * blocks in the generated world, not by this comment.
     */
    @Override
    public net.minecraft.world.level.levelgen.structure.StructureStart generate(net.minecraft.core.RegistryAccess access,
            net.minecraft.world.level.chunk.ChunkGenerator gen, net.minecraft.world.level.biome.BiomeSource biomes,
            net.minecraft.world.level.levelgen.RandomState random, StructureTemplateManager templates, long seed,
            net.minecraft.world.level.ChunkPos chunk, int references, net.minecraft.world.level.LevelHeightAccessor height,
            java.util.function.Predicate<Holder<Biome>> validBiome) {
        GenerationContext ctx = new GenerationContext(access, gen, biomes, random, templates, seed, chunk, height, validBiome);
        Optional<GenerationStub> stub = findValidGenerationPoint(ctx);
        if (stub.isPresent()) {
            var start = new net.minecraft.world.level.levelgen.structure.StructureStart(this, chunk, references, stub.get().getPiecesBuilder().build());
            if (start.isValid()) return start;
        }
        return net.minecraft.world.level.levelgen.structure.StructureStart.INVALID_START;
    }

    @Override
    public boolean coarseExists(GenerationContext ctx) {
        WorldgenRandom roll = new WorldgenRandom(new LegacyRandomSource(0L));
        roll.setLargeFeatureWithSalt(ctx.seed(), ctx.chunkPos().x, ctx.chunkPos().z, 0x5ca7a1);
        if (variant > 0 && !CanalTowns.ruinsEnabled()) return false;
        if (roll.nextDouble() >= CanalTowns.chance()) return false;
        Site.Coarse coarse = Site.coarseTown(ctx);
        if (coarse == null) return false;
        Site biomeSite = coarse.site(ctx.chunkGenerator().getSeaLevel());
        BlockPos biomeStub = biomeSite.pos(0, biomeSite.waterY + 2, 12);
        Holder<Biome> biome = Site.styleBiome(ctx, biomeStub.getX(), biomeStub.getY(), biomeStub.getZ());   // MM-D587: the darker biome of the footprint
        WorldgenRandom styleRandom = new WorldgenRandom(new LegacyRandomSource(0L));
        styleRandom.setLargeFeatureWithSalt(ctx.seed(), ctx.chunkPos().x, ctx.chunkPos().z, 0x57e1e);
        return Style.pick(ctx.registryAccess(), biome, styleRandom) != null;
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        WorldgenRandom roll = new WorldgenRandom(new LegacyRandomSource(0L));
        roll.setLargeFeatureWithSalt(ctx.seed(), ctx.chunkPos().x, ctx.chunkPos().z, 0x5ca7a1);
        if (variant > 0 && !CanalTowns.ruinsEnabled()) return Optional.empty();
        if (roll.nextDouble() >= CanalTowns.chance()) return Optional.empty();
        // EXISTENCE is decided from biomes alone (Site.coarseTown, 0 height samples, then the village style at the biome site): the same answer in
        // Country Roads' oracle (FastHeights active) and in real generation, cold or warm. Heights only tune WHERE the town sits (Site.fine, at most
        // Site.FINE_MAX = 64 columns, real generation only); if the terrain refuses, the biome site is kept. The layout is lazy either way.
        Site.Coarse coarse = Site.coarseTown(ctx);
        if (coarse == null) { CanalTowns.LOG.debug("[canaltowns] cell {}: no river site", ctx.chunkPos()); return Optional.empty(); }
        int sea = ctx.chunkGenerator().getSeaLevel();
        Site biomeSite = coarse.site(sea);
        BlockPos biomeStub = biomeSite.pos(0, biomeSite.waterY + 2, 12);
        Holder<Biome> biome = Site.styleBiome(ctx, biomeStub.getX(), biomeStub.getY(), biomeStub.getZ());   // MM-D587: the darker biome of the footprint
        WorldgenRandom styleRandom = new WorldgenRandom(new LegacyRandomSource(0L));
        styleRandom.setLargeFeatureWithSalt(ctx.seed(), ctx.chunkPos().x, ctx.chunkPos().z, 0x57e1e);
        Style style = Style.pick(ctx.registryAccess(), biome, styleRandom);
        if (style == null) { CanalTowns.LOG.debug("[canaltowns] cell {}: site but no village style for {}", ctx.chunkPos(), biome.getRegisteredName()); return Optional.empty(); }
        if (GorgeMemo.mode(ctx.heightAccessor()) != 0) {   // Country Roads' oracle: the position only; the layout (footprint pass) fine-sites lazily
            java.util.function.Supplier<Site> lazy = new java.util.function.Supplier<>() {
                Site s;
                @Override public synchronized Site get() { if (s == null) s = Site.townSite(ctx, coarse); return s; }
            };
            return Optional.of(new GenerationStub(biomeStub, b -> build(ctx, lazy.get(), style, b, variant > 0 ? RuinRules.RUINED : 0)));
        }
        int before = Site.probes();
        Site site = Site.townSite(ctx, coarse);
        if (site == null) { CanalTowns.LOG.debug("[canaltowns] cell {}: terrain refuses the site (platform would cover the river): no town", ctx.chunkPos()); return Optional.empty(); }
        BlockPos stub = site.pos(0, site.waterY + 2, 12);   // market centre (u 0, v ~ q + 10); q is only known after the lazy layout, the bank at the probe line is close
        CanalTowns.LOG.debug("[canaltowns] cell {}: town stub at {} ({}), {} height samples", ctx.chunkPos(), stub.toShortString(), style.village(), Site.probes() - before);
        return Optional.of(new GenerationStub(stub, b -> build(ctx, site, style, b, variant > 0 ? RuinRules.RUINED : 0)));
    }

    // ---------------------------------------------------------------------------------------------------------------

    private static void build(GenerationContext ctx, Site site, Style style, StructurePiecesBuilder out, int variant) {
        if (site == null) return;   // the terrain refused the site (Site.townSite): no town, empty start
        long t0 = System.nanoTime();
        int w = site.waterY;
        // bank per 16-block segment along u: first land row, scanning from the water side, every 2 blocks
        int[] bank = new int[Plan.NU / 16];
        for (int s = 0; s < bank.length; s++) {
            int u = Plan.U0 + s * 16 + 8;
            bank[s] = Integer.MIN_VALUE;
            boolean seenWater = false;
            for (int v = -22; v <= 30; v += 2) {
                Site.Probe p = Site.probe(ctx, site.x(u, v), site.z(u, v));
                if (p.water()) { seenWater = true; bank[s] = Integer.MIN_VALUE; }
                else if (seenWater && bank[s] == Integer.MIN_VALUE) bank[s] = v;
            }
        }
        int found = 0;
        for (int s = 2; s <= 7; s++) if (bank[s] != Integer.MIN_VALUE) found++;
        if (found < 3) {   // a biome-only site whose terrain has no river bank under it (fine siting refused it): no town rather than a floating platform
            CanalTowns.LOG.info("[canaltowns] town at {} dropped: river bank found on only {} of 6 platform segments", site.pos(0, w, 0).toShortString(), found);
            return;
        }
        if (Plan.spread(bank) > Plan.MAX_BANK_SPREAD) {              // a ragged bank: the quay cannot sit on it without digging deep or filling the river
            CanalTowns.LOG.info("[canaltowns] town at {} dropped: platform banks differ by {} rows (limit {})", site.pos(0, w, 0).toShortString(), Plan.spread(bank), Plan.MAX_BANK_SPREAD);
            return;
        }
        Plan plan = Plan.layout(bank, site.riverWidth);
        List<WaterHouses.Spot> waterside = CanalTowns.WATER_HOUSES.get() ? WaterHouses.lay(plan) : List.of();   // before anything reads the plan
        WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
        random.setLargeFeatureSeed(ctx.seed(), ctx.chunkPos().x, ctx.chunkPos().z);

        OldCityPiece city = new OldCityPiece(site, plan, style.palette(), style.village().toString());
        out.addPiece(city);
        // kit bridges
        List<BoundingBox> bridgeBoxes = new ArrayList<>();
        for (Plan.BridgeSpot b : plan.bridges) {
            Direction across = b.alongU() ? site.dirU() : site.dirV();
            KitBridgePiece kb = KitBridgePiece.create(ctx.structureTemplateManager(), "bridge_canal_7__" + style.palette(),
                    site.pos(b.u(), w, b.v()), across);
            out.addPiece(kb);
            bridgeBoxes.add(kb.getBoundingBox());
        }
        RiverCrossing.plan(ctx, site, plan, style, bank, random, variant, waterside, out);      // drawbridge + watermill (after the bridges, before the houses)
        // the village: town centre in the market, houses on lots along every street, spill houses along the bank path
        Houses h = new Houses(ctx, site, plan, random, variant);
        if (!RiverCrossing.WALLS.get().isEmpty()) h.keepFree(RiverCrossing.WALLS.get().getFirst());   // the first is this bank's; the far bank kept its own free
        h.townCentre(style.start());
        h.fillLots(style.houses(), Plan.LOT, Plan.STREET, 70);
        h.fillLots(style.houses(), Plan.SPILL_LOT, Plan.PATH, 10);
        for (PoolElementStructurePiece p : h.pieces) out.addPiece(p);
        List<BoundingBox> watersideBoxes = new ArrayList<>();
        for (WaterHouses.Spot s : waterside) {
            WaterHousePiece p = WaterHousePiece.of(site, s, style.palette(), variant > 0);
            out.addPiece(p);
            watersideBoxes.add(p.walls());
        }
        city.houses = h.houseCount;
        // fortified bridge towns: the wall height follows the median house height (StyleRules walls; house top above the street block w+1)
        if (!RiverCrossing.WALLS.get().isEmpty()) {
            int[] hs = h.pieces.stream().mapToInt(p -> p.getBoundingBox().maxY() - (w + 1)).filter(v -> v > 0).sorted().toArray();
            double med = hs.length == 0 ? Double.NaN : hs.length % 2 == 1 ? hs[hs.length / 2] : (hs[hs.length / 2 - 1] + hs[hs.length / 2]) / 2.0;
            for (TownWallPiece wp : RiverCrossing.WALLS.get()) wp.median(med);
            CanalTowns.LOG.info("[canaltowns] town walls: median house height {} -> wall {} high", med, RiverCrossing.WALLS.get().get(0).height);
            RiverCrossing.WALLS.get().clear();
        }
        if (variant > 0) {   // abandoned / burnt: the city piece rules + the last piece, which rewrites the houses and bridges
            long ruinSeed = ctx.seed() ^ (ctx.chunkPos().toLong() * 0x9E3779B97F4A7C15L);
            city.ruin = variant; city.ruinSeed = ruinSeed;
            List<BoundingBox> houseBoxes = new ArrayList<>();
            for (PoolElementStructurePiece p : h.pieces) houseBoxes.add(p.getBoundingBox());
            houseBoxes.addAll(watersideBoxes);
            BoundingBox all = city.getBoundingBox();
            out.addPiece(new io.github.connerkward.tradewindlib.RuinPiece(CanalTowns.RUIN_PIECE.get(), variant, ruinSeed, w, houseBoxes, bridgeBoxes, all));
        }
        CanalTowns.LOG.debug("[canaltowns] layout {} at {} ({} houses, {} pieces) in {} ms", style.village(),
                site.pos(0, w, plan.q), h.houseCount, h.pieces.size(), (System.nanoTime() - t0) / 1_000_000);
    }

    /** Places village pool elements at chosen spots and lets vanilla jigsaw fill their children (villagers etc). */
    static final class Houses {
        final GenerationContext ctx; final Site site; final Plan plan; final RandomSource random;
        final StructureTemplateManager mgr; final Registry<StructureTemplatePool> pools;
        final boolean[] used = new boolean[Plan.NU * Plan.NV];
        final List<PoolElementStructurePiece> pieces = new ArrayList<>();
        int houseCount;
        final PoolAliasLookup alias;

        /** No house on the cells the wall's stairs rise from, nor on the way in from its gates. */
        void keepFree(TownWallPiece wall) {
            for (int[] c : wall.accessCells()) if (Plan.in(c[0], c[1])) used[Plan.idx(c[0], c[1])] = true;
        }

        Houses(GenerationContext ctx, Site site, Plan plan, RandomSource random, int variant) {
            this.ctx = ctx; this.site = site; this.plan = plan; this.random = random;
            this.mgr = ctx.structureTemplateManager();
            this.pools = ctx.registryAccess().registryOrThrow(Registries.TEMPLATE_POOL);
            this.alias = variant == 0 ? CHILDREN_ONLY : ruinedChildren(pools, random, variant);
        }

        void townCentre(ResourceKey<StructureTemplatePool> startKey) {
            StructureTemplatePool pool = pools.get(startKey);
            if (pool == null) return;
            for (int tries = 0; tries < 8; tries++) {
                StructurePoolElement el = pool.getRandomTemplate(random);
                if (el == EmptyPoolElement.INSTANCE) continue;
                Rotation rot = Rotation.getRandom(random);
                BoundingBox at0 = el.getBoundingBox(mgr, BlockPos.ZERO, rot);
                int mu = (plan.marketU0 + plan.marketU1) / 2, mv = (plan.marketV0 + plan.marketV1) / 2;
                BlockPos c = site.pos(mu, 0, mv);
                int y = site.waterY + 2 - el.getGroundLevelDelta();
                BlockPos origin = new BlockPos(c.getX() - (at0.minX() + at0.maxX()) / 2, y - at0.minY(),
                        c.getZ() - (at0.minZ() + at0.maxZ()) / 2);
                BoundingBox box = el.getBoundingBox(mgr, origin, rot);
                if (!fits(box, Plan.MARKET, true)) continue;
                place(el, rot, origin, box);
                return;
            }
        }

        void fillLots(ResourceKey<StructureTemplatePool> housesKey, byte lot, byte street, int max) {
            StructureTemplatePool pool = pools.get(housesKey);
            if (pool == null) return;
            List<int[]> front = new ArrayList<>();      // lot cell + direction index to the street
            for (int u = Plan.U0; u < Plan.U1; u++) for (int v = Plan.V0; v < Plan.V1; v++) {
                if (plan.get(u, v) != lot) continue;
                int[][] d = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
                for (int k = 0; k < 4; k++) {
                    byte t = plan.get(u + d[k][0], v + d[k][1]);
                    if (t == street || (street == Plan.STREET && (t == Plan.MARKET))) front.add(new int[]{u, v, k});
                }
            }
            Collections.shuffle(front, new java.util.Random(random.nextLong()));
            int placed = 0;
            for (int[] f : front) {
                if (placed >= max) break;
                if (used[Plan.idx(f[0], f[1])]) continue;
                Direction toStreet = switch (f[2]) {
                    case 0 -> site.dirU(); case 1 -> site.dirU().getOpposite();
                    case 2 -> site.dirV(); default -> site.dirV().getOpposite();
                };
                if (tryHouse(pool, f[0], f[1], toStreet, lot)) placed++;
            }
        }

        private boolean tryHouse(StructureTemplatePool pool, int u, int v, Direction toStreet, byte lot) {
            for (int tries = 0; tries < 5; tries++) {
                StructurePoolElement el = pool.getRandomTemplate(random);
                if (el == EmptyPoolElement.INSTANCE) continue;
                for (Rotation rot : Rotation.getShuffled(random)) {
                    StructureTemplate.StructureBlockInfo entrance = entrance(el, rot);
                    if (entrance == null || JigsawBlock.getFrontFacing(entrance.state()) != toStreet) continue;
                    BlockPos cell = site.pos(u, 0, v);
                    int jy;
                    if (lot == Plan.SPILL_LOT) jy = Site.probe(ctx, cell.getX(), cell.getZ()).top() + 1;
                    else jy = site.waterY + 2;
                    BlockPos e = entrance.pos();
                    BlockPos origin = new BlockPos(cell.getX() - e.getX(), jy - e.getY(), cell.getZ() - e.getZ());
                    BoundingBox box = el.getBoundingBox(mgr, origin, rot);
                    if (!fits(box, lot, false)) continue;
                    place(el, rot, origin, box);
                    houseCount++;
                    return true;
                }
            }
            return false;
        }

        private StructureTemplate.StructureBlockInfo entrance(StructurePoolElement el, Rotation rot) {
            StructureTemplate.StructureBlockInfo best = null;
            for (StructureTemplate.StructureBlockInfo j : el.getShuffledJigsawBlocks(mgr, BlockPos.ZERO, rot, random)) {
                if (j.nbt() == null) continue;
                String pool = j.nbt().getString("pool"), name = j.nbt().getString("name");
                if (!pool.equals("minecraft:empty")) continue;
                if (name.contains("building_entrance")) return j;
                if (best == null) best = j;
            }
            return best;
        }

        /** Every footprint column is {@code lot} (or the market for the town centre) and unused; marks it used. */
        private boolean fits(BoundingBox box, byte lot, boolean marketOnly) {
            List<Integer> cells = new ArrayList<>();
            for (int x = box.minX(); x <= box.maxX(); x++) for (int z = box.minZ(); z <= box.maxZ(); z++) {
                int u = site.u(x, z), v = site.v(x, z);
                if (!Plan.in(u, v)) return false;
                int i = Plan.idx(u, v);
                if (used[i] || plan.get(u, v) != lot) return false;
                cells.add(i);
            }
            for (int x = box.minX() - 1; x <= box.maxX() + 1; x++) for (int z = box.minZ() - 1; z <= box.maxZ() + 1; z++) {
                int u = site.u(x, z), v = site.v(x, z);
                if (Plan.in(u, v)) used[Plan.idx(u, v)] = true;
            }
            return true;
        }

        private void place(StructurePoolElement el, Rotation rot, BlockPos origin, BoundingBox box) {
            PoolElementStructurePiece piece = new PoolElementStructurePiece(mgr, el, origin, el.getGroundLevelDelta(), rot, box,
                    LiquidSettings.IGNORE_WATERLOGGING);
            List<PoolElementStructurePiece> list = new ArrayList<>();
            list.add(piece);
            AABB room = AABB.of(box).inflate(24);
            VoxelShape free = Shapes.join(Shapes.create(room), Shapes.create(AABB.of(box)), BooleanOp.ONLY_FIRST);
            expand(ctx.randomState(), ctx.chunkGenerator(), mgr, ctx.heightAccessor(), random, pools, piece, list, free, alias);
            pieces.addAll(list);
        }
    }

    // ---- jigsaw children of a placed element (villagers, golem, decorations), never streets or more houses ----------

    /** Streets, roads, terminators, houses and town centres resolve to the empty pool: only the element's own
     *  children (villager/golem/animal/decor pools) are placed. */
    static final PoolAliasLookup CHILDREN_ONLY = key -> {
        String p = key.location().getPath();
        if (p.contains("street") || p.contains("road") || p.contains("terminator") || p.contains("town_center")
                || p.endsWith("/houses") || p.endsWith("/house")) return Pools.EMPTY;
        return key;
    };

    /**
     * Children of a ruined/burnt town's houses: no villagers and no golem. A ruined (not burnt) town may keep a zombie
     * villager at a villager spot, from vanilla's own {@code village/<biome>/zombie/villagers} pool when that biome has one.
     */
    static PoolAliasLookup ruinedChildren(Registry<StructureTemplatePool> pools, RandomSource random, int variant) {
        return key -> {
            ResourceKey<StructureTemplatePool> k = CHILDREN_ONLY.lookup(key);
            if (k != key) return k;
            String p = key.location().getPath();
            if (p.contains("golem")) return Pools.EMPTY;
            if (p.contains("villager")) {
                String[] seg = p.split("/");
                if (variant == RuinRules.RUINED && seg.length >= 2 && random.nextDouble() < CanalTowns.zombieChance()) {
                    ResourceKey<StructureTemplatePool> z = ResourceKey.create(Registries.TEMPLATE_POOL,
                            net.minecraft.resources.ResourceLocation.withDefaultNamespace("village/" + seg[1] + "/zombie/villagers"));
                    if (pools.containsKey(z)) return z;
                }
                return Pools.EMPTY;
            }
            return key;
        };
    }

    private static final Method ADD_PIECES;
    static {
        Method m = null;
        try {
            m = JigsawPlacement.class.getDeclaredMethod("addPieces", RandomState.class, int.class, boolean.class,
                    ChunkGenerator.class, StructureTemplateManager.class, LevelHeightAccessor.class, RandomSource.class,
                    Registry.class, PoolElementStructurePiece.class, List.class, VoxelShape.class, PoolAliasLookup.class,
                    LiquidSettings.class);
            m.setAccessible(true);
        } catch (ReflectiveOperationException | RuntimeException e) {
            CanalTowns.LOG.error("[canaltowns] JigsawPlacement.addPieces not found; towns get no villagers", e);
        }
        ADD_PIECES = m;
    }

    static void expand(RandomState rs, ChunkGenerator gen, StructureTemplateManager mgr, LevelHeightAccessor h,
                       RandomSource random, Registry<StructureTemplatePool> pools, PoolElementStructurePiece start,
                       List<PoolElementStructurePiece> list, VoxelShape free, PoolAliasLookup alias) {
        if (ADD_PIECES == null) return;
        try {
            ADD_PIECES.invoke(null, rs, 4, false, gen, mgr, h, random, pools, start, list, free, alias,
                    LiquidSettings.IGNORE_WATERLOGGING);
        } catch (ReflectiveOperationException e) {
            CanalTowns.LOG.warn("[canaltowns] jigsaw children failed for {}: {}", start.getElement(), e.toString());
        }
    }

}
