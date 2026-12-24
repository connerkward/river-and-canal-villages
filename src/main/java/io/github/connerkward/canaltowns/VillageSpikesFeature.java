package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.TownWallPiece;

import io.github.connerkward.tradewindlib.SettlementSupportFeature;

import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;

/**
 * Wooden stakes as set dressing where a defence makes sense (Conner 2026-12-09: "they should be set dressing around parts of
 * town where it actually make sense (base of military structures, main entrances off the side, etc. like medieval wood
 * spikes)"; first version 2026-12-08 placed rows off every road end). Same hook as {@link SettlementSupportFeature}: a feature at
 * top_layer_modification in new chunks, run per chunk over the village starts that reach it (this chunk and its 8 neighbours).
 * The plan is a pure function of the start ({@link SpikePlan}: clusters at the foot of military pieces and our wall towers,
 * funnel rows beside main entrances and wall gates, a cheval-de-frise now and then), so every chunk computes the same groups;
 * the chunk holding a group's first tile places it whole, sliding it a little until every tile is on solid level ground away
 * from roads, doors, crops and water. Needs the Simply Traps mod (blocks {@code simply_traps:stake} and
 * {@code simply_traps:<wood>_stake}); without it the feature does nothing. Existing chunks never run it.
 */
final class VillageSpikesFeature extends Feature<NoneFeatureConfiguration> {
    VillageSpikesFeature(Codec<NoneFeatureConfiguration> codec) { super(codec); }

    static final TagKey<Structure> VILLAGE = TagKey.create(Registries.STRUCTURE, ResourceLocation.withDefaultNamespace("village"));

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        if (!CanalTowns.spikesEnabled()) return false;
        WorldGenLevel level = ctx.level();
        if (!(level instanceof WorldGenRegion region)) return false;
        if (BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("simply_traps", "stake")).isEmpty()) return false;
        ChunkPos here = new ChunkPos(ctx.origin());
        Registry<Structure> reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        Map<String, StructureStart> starts = new HashMap<>();
        TreeSet<String> ids = new TreeSet<>();
        int placed = 0, tried = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                ChunkAccess chunk;
                try {
                    chunk = level.getChunk(here.x + dx, here.z + dz, ChunkStatus.CARVERS);
                } catch (RuntimeException e) {
                    continue;
                }
                Map<Structure, LongSet> all = chunk.getAllReferences();
                if (all.isEmpty()) continue;
                for (Map.Entry<Structure, LongSet> e : all.entrySet()) {
                    Structure s = e.getKey();
                    if (e.getValue().isEmpty() || s.step() != GenerationStep.Decoration.SURFACE_STRUCTURES) continue;
                    ResourceLocation id = reg.getKey(s);
                    if (id == null) continue;
                    boolean village = SettlementSupportFeature.isSettlement(id.toString())
                            || reg.getResourceKey(s).flatMap(reg::getHolder).map(h -> h.is(VILLAGE)).orElse(false);
                    if (!village) continue;
                    for (long l : e.getValue()) {
                        String key = id + "@" + l;
                        if (starts.containsKey(key)) continue;
                        ChunkPos sp = new ChunkPos(l);
                        StructureStart start;
                        try {
                            start = !level.hasChunk(sp.x, sp.z) ? null   // out of the region's reach: asking anyway writes a whole crash report first, half a second each (MM-383)
                                    : level.getChunk(sp.x, sp.z, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(s);
                        } catch (RuntimeException ex) {
                            start = null;
                        }
                        starts.put(key, start);
                        if (start == null || !start.isValid()) continue;
                        List<SpikePlan.Piece> pieces = new ArrayList<>();
                        List<SpikePlan.Anchor> wall = new ArrayList<>();
                        for (StructurePiece p : start.getPieces()) {
                            if (p instanceof TownWallPiece tw) { wall.addAll(WallAnchors.of(tw)); continue; }   // its box is the whole ring: anchors only
                            if (p instanceof OldCityPiece) continue;   // the canal town's river/quay/street container: its box is the whole town plus margin
                            BoundingBox b = p.getBoundingBox();
                            String name = describe(p);
                            if (name.contains("/villagers/") || name.contains("/animals/") || name.contains("iron_golem")) continue;   // spawn markers
                            pieces.add(new SpikePlan.Piece(new SpikePlan.Box(b.minX(), b.minZ(), b.maxX(), b.maxZ()), name));
                        }
                        long seed = level.getSeed() ^ (sp.toLong() * 341873128712L) ^ id.toString().hashCode();
                        SpikePlan.Cfg cfg = CanalTowns.spikeCfg();
                        List<SpikePlan.Group> plan = SpikePlan.plan(pieces, wall, seed, cfg);
                        int mine = 0, ok = 0;
                        for (SpikePlan.Group g : plan) {
                            SpikePlan.Tile t0 = g.tiles().get(0);
                            if ((t0.x() >> 4) != here.x || (t0.z() >> 4) != here.z) continue;   // the group's first tile decides which chunk owns it
                            mine++;
                            int[] why = new int[8];
                            int n = placeGroup(region, pieces, g, cfg.clearance(), why);
                            ok += n;
                            CanalTowns.LOG.info("[canaltowns] village spikes group: {} start chunk {} {} kind {} at {} ({},{}) facing {},{} wants {}: placed {} (tile fails: chunk/surface/ground/above/fluid/nbrSurface/road/near-door-crop {})",
                                    id, sp.x, sp.z, g.kind(), g.source(), t0.x(), t0.z(), g.fx(), g.fz(), g.tiles().size(), n, java.util.Arrays.toString(why));
                        }
                        if (sp.x == here.x && sp.z == here.z) {
                            int nb = 0, nf = 0, nc = 0;
                            for (SpikePlan.Group g : plan) switch (g.kind()) { case BASE -> nb++; case FLANK -> nf++; case CHEVAL -> nc++; }
                            CanalTowns.LOG.info("[canaltowns] village spikes plan: {} at chunk {} {}: {} pieces ({}), {} wall anchors, groups: {} base, {} flank rows, {} cheval",
                                    id, sp.x, sp.z, pieces.size(), SpikePlan.tier(pieces.size()), wall.size(), nb, nf, nc);
                        }
                        if (mine > 0) {
                            ids.add(id.toString());
                            tried += mine;
                            placed += ok;
                        }
                    }
                }
            }
        }
        if (tried > 0)
            CanalTowns.LOG.info("[canaltowns] village spikes: chunk {} {} ({}): {} groups owned here, {} blocks placed",
                    here.x, here.z, String.join(", ", ids), tried, placed);
        return placed > 0;
    }

    private static String describe(StructurePiece p) {
        if (p instanceof PoolElementStructurePiece pe) return pe.getElement().toString();
        ResourceLocation k = BuiltInRegistries.STRUCTURE_PIECE.getKey(p.getType());
        return k == null ? "" : k.toString();
    }

    // ---- ground checks ----

    /** y of the first solid, non-replaceable block under open air or tree canopy at (x, z); MIN_VALUE for a trunk, water or nothing. */
    static int surface(WorldGenLevel level, int x, int z) {
        int top = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = Math.min(top + 2, level.getMaxBuildHeight() - 2); y >= Math.max(top - 24, level.getMinBuildHeight() + 1); y--) {
            BlockState s = level.getBlockState(m.set(x, y, z));
            if (s.isAir() || s.is(BlockTags.REPLACEABLE) || s.is(BlockTags.LEAVES)) continue;   // a stake may stand under a canopy
            if (!s.getFluidState().isEmpty() || s.is(BlockTags.LOGS)) return Integer.MIN_VALUE;
            return y;
        }
        return Integer.MIN_VALUE;
    }

    /** Solid ground a stake can stand on: dirt family, sand, snow block, bare stone, terracotta. Roads, gravel, farmland are not. */
    static boolean natural(BlockState s) {
        if (s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(net.minecraft.world.level.block.Blocks.SNOW_BLOCK)
                || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.TERRACOTTA)) return true;
        return false;
    }

    /** A human-made or road-like ground block: a stake may not stand next to one. */
    static boolean roadish(BlockState s) {
        if (natural(s)) return false;
        if (s.is(net.minecraft.world.level.block.Blocks.WATER)) return false;
        String id = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
        return id.contains("path") || id.contains("road") || id.contains("gravel") || id.contains("plank") || id.contains("cobble")
                || id.contains("brick") || id.contains("farmland") || id.contains("slab") || id.contains("stairs") || id.contains("log")
                || id.contains("concrete") || id.contains("polished") || id.contains("smooth");
    }

    /** Things a stake must keep 2 blocks from: doors, beds, crops, farmland, flowers in pots, hay, workstations' carpets... */
    static boolean homely(BlockState s) {
        if (s.is(BlockTags.DOORS) || s.is(BlockTags.BEDS) || s.is(BlockTags.CROPS) || s.is(BlockTags.FLOWER_POTS) || s.is(BlockTags.WOOL_CARPETS)
                || s.is(net.minecraft.world.level.block.Blocks.FARMLAND) || s.is(net.minecraft.world.level.block.Blocks.HAY_BLOCK)
                || s.is(BlockTags.FENCE_GATES) || s.is(BlockTags.TRAPDOORS)) return true;
        return false;
    }

    private static boolean has(WorldGenLevel level, int x, int z) {
        return level.hasChunk(x >> 4, z >> 4);
    }

    private static int fail(int[] why, int i) { why[i]++; return Integer.MIN_VALUE; }

    /** Ground y for a block at (x, z), or MIN_VALUE: solid natural ground, open above (no leaves within 5), no water within 2, no road beside it, no door/crop within 2. */
    static int tileGround(WorldGenLevel level, int x, int z, int[] why) {
        for (int d = -3; d <= 3; d += 6) if (!has(level, x + d, z) || !has(level, x, z + d)) return fail(why, 0);
        int y = surface(level, x, z);
        if (y == Integer.MIN_VALUE) return fail(why, 1);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        if (!natural(level.getBlockState(m.set(x, y, z)))) return fail(why, 2);
        BlockState above = level.getBlockState(m.set(x, y + 1, z));
        if (!(above.isAir() || above.is(BlockTags.REPLACEABLE))) return fail(why, 3);
        for (int dy = 2; dy <= 5; dy++) if (level.getBlockState(m.set(x, y + dy, z)).is(BlockTags.LEAVES)) return fail(why, 3);   // not hidden under a low canopy
        for (int dx = -2; dx <= 2; dx++)
            for (int dz = -2; dz <= 2; dz++) {
                if (!level.getFluidState(m.set(x + dx, y + 1, z + dz)).isEmpty() || !level.getFluidState(m.set(x + dx, y, z + dz)).isEmpty()) return fail(why, 4);
                for (int dy = -1; dy <= 2; dy++) if (homely(level.getBlockState(m.set(x + dx, y + dy, z + dz)))) return fail(why, 7);
                if (Math.abs(dx) + Math.abs(dz) == 1) {   // the four neighbours: not a road, path, gravel, plank...
                    int g = surface(level, x + dx, z + dz);
                    if (g == Integer.MIN_VALUE) return fail(why, 5);
                    if (roadish(level.getBlockState(m.set(x + dx, g, z + dz)))) return fail(why, 6);
                }
            }
        return y;
    }

    /**
     * Places one group whole: tries the planned position, then slides it (outward 0-2; sideways +-2, a flank row only away from
     * its road) and takes the first candidate where every tile passes and the ground varies by at most 1 across the group. A
     * stake row/cluster that fits nowhere whole is retried shorter (down to 2 stakes); a cheval-de-frise only whole. Returns
     * the blocks placed.
     */
    private int placeGroup(WorldGenRegion level, List<SpikePlan.Piece> pieces, SpikePlan.Group g0, int clearance, int[] why) {
        for (SpikePlan.Group g = g0; g != null && g.tiles().size() >= 2; g = g.trimmed(g.tiles().size() - 1)) {
            for (int[] sl : SpikePlan.slides(g)) {
                List<SpikePlan.Tile> t = SpikePlan.candidate(pieces, g, sl[0], sl[1], clearance);
                if (t == null) continue;
                int[] ys = new int[t.size()];
                int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
                boolean ok = true;
                for (int i = 0; i < ys.length && ok; i++) {
                    ys[i] = tileGround(level, t.get(i).x(), t.get(i).z(), why);
                    if (ys[i] == Integer.MIN_VALUE) ok = false;
                    else { lo = Math.min(lo, ys[i]); hi = Math.max(hi, ys[i]); }
                }
                if (!ok || hi - lo > 1) continue;
                int n = 0;
                for (int i = 0; i < ys.length; i++) if (placeOne(level, t.get(i), ys[i])) n++;
                return n;
            }
            if (g.kind() == SpikePlan.Kind.CHEVAL) return 0;
        }
        return 0;
    }

    private boolean placeOne(WorldGenLevel level, SpikePlan.Tile sk, int y) {
        BlockPos pos = new BlockPos(sk.x(), y + 1, sk.z());
        BlockState here = level.getBlockState(pos);
        if (!(here.isAir() || here.is(BlockTags.REPLACEABLE))) return false;
        String biome = level.getBiome(pos).unwrapKey().map(k -> k.location().getPath()).orElse("");
        String w = wood(biome);
        if (sk.log()) {
            Block log = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.withDefaultNamespace("stripped_" + (w.isEmpty() ? "oak_" : w) + (w.equals("bamboo_") ? "block" : "log")))
                    .orElse(net.minecraft.world.level.block.Blocks.STRIPPED_OAK_LOG);
            BlockState st = log.defaultBlockState();
            if (st.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS))
                st = st.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.AXIS, sk.dx() != 0 ? Direction.Axis.X : Direction.Axis.Z);
            level.setBlock(pos, st, 2);
            return true;
        }
        Block b = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("simply_traps", w + "stake"))
                .orElseGet(() -> BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("simply_traps", "stake")));
        BlockState st = b.defaultBlockState();
        Property<?> f = b.getStateDefinition().getProperty("facing");
        if (f instanceof DirectionProperty dp) {
            Direction d = Direction.fromDelta(sk.dx(), 0, sk.dz());
            if (d == null || !dp.getPossibleValues().contains(d)) return false;
            st = st.setValue(dp, d);   // the stake model leans toward its facing (block model: -45 deg about x, facing=north tips north)
        }
        level.setBlock(pos, st, 2);
        clearPlants(level, pos);
        return true;
    }

    /** Trampled ground: grass, ferns and flowers in the 3x3 round a stake go, so the stakes are not lost in tall grass. */
    private static void clearPlants(WorldGenLevel level, BlockPos pos) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++)
                for (int dy = 0; dy <= 2; dy++) {   // both halves of tall grass
                    if (dx == 0 && dz == 0 && dy == 0) continue;
                    BlockState b = level.getBlockState(m.set(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz));
                    if (b.is(BlockTags.REPLACEABLE_BY_TREES) && b.getFluidState().isEmpty() && !b.is(BlockTags.LEAVES))
                        level.setBlock(m, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
                }
    }

    /** Stake wood from the biome (oak when nothing fits): "spruce_" etc. */
    static String wood(String biome) {
        if (biome.contains("taiga") || biome.contains("snowy") || biome.contains("grove") || biome.contains("frozen") || biome.contains("ice")) return "spruce_";
        if (biome.contains("savanna") || biome.contains("badlands") || biome.contains("desert")) return "acacia_";
        if (biome.contains("jungle")) return biome.contains("bamboo") ? "bamboo_" : "jungle_";
        if (biome.contains("birch")) return "birch_";
        if (biome.contains("dark_forest")) return "dark_oak_";
        if (biome.contains("cherry")) return "cherry_";
        if (biome.contains("mangrove") || biome.contains("swamp")) return "mangrove_";
        return "";
    }
}
