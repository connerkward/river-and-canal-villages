package io.github.connerkward.canaltowns.abridged;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.connerkward.canaltowns.CanalTowns;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructurePieceAccessor;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;

/**
 * {@code tradewind_canal_villages:abridged_bridge}: the ported Abridged bridge (MIT, {@code dev.worldgen.abridged.worldgen.structure.BridgeStructure}).
 *
 * <p>Upstream is a plain {@code Structure} that walks the heightmap outward along both horizontal axes from the chunk
 * middle to find two banks that satisfy a style's height and segment window, then lays 16-wide templates across the gap.
 * That logic is kept as-is. What changes:</p>
 *
 * <ul>
 *   <li>the upstream structure JSON is wrapped by lithostitched's {@code delegating} type so a {@code spawn_condition}
 *       can veto a site. The same condition (a 2x2 grid at +-3 blocks, {@code OCEAN_FLOOR_WG} in 0..61, all four points)
 *       is evaluated here in code, so the structure is registered as its own type and needs no Lithostitched at runtime;</li>
 *   <li>the per-chunk {@code frequency} roll and the heightmap mode come from the mod config instead of Abridged's own
 *       {@code config/abridged.json};</li>
 *   <li>everything is behind {@code portedAbridged} (default off) so the jar and the port can coexist for parity tests.</li>
 * </ul>
 *
 * <p>Placement parity (structure set salt 930457394, spacing 4, separation 2, locate offset 8,0,8) lives in
 * {@code data/tradewind_canal_villages/worldgen/structure_set/abridged_bridges.json}.</p>
 */
public final class AbridgedBridgeStructure extends Structure implements io.github.connerkward.tradewindlib.CoarseExistence {
    public static final MapCodec<AbridgedBridgeStructure> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            settingsCodec(i),
            Codec.INT.fieldOf("max_chunk_radius").forGetter(s -> s.maxChunkRadius)
    ).apply(i, AbridgedBridgeStructure::new));

    /** Stock {@code spawn_condition}: {@code grid(radius 3, step 6, height_filter OCEAN_FLOOR_WG 0..61, allowed 4)}. */
    static final int SPAWN_RADIUS = 3, SPAWN_STEP = 6, SPAWN_ALLOWED = 4, SPAWN_MAX_HEIGHT = 61;

    private final int maxChunkRadius;

    public AbridgedBridgeStructure(StructureSettings settings, int maxChunkRadius) {
        super(settings);
        this.maxChunkRadius = maxChunkRadius;
    }

    @Override public StructureType<?> type() { return AbridgedBridges.STRUCTURE.get(); }

    /** The frequency roll (ctx.random() is seeded per chunk, so its first float is the same here) and the stock spawn grid. */
    @Override
    public boolean coarseExists(GenerationContext ctx) {
        if (!CanalTowns.portedAbridged()) return false;
        if (ctx.random().nextFloat() > CanalTowns.abridgedFrequency()) return false;
        return spawnsHere(ctx, new BlockPos(ctx.chunkPos().getMiddleBlockX(), 90, ctx.chunkPos().getMiddleBlockZ()));
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        if (!CanalTowns.portedAbridged()) return Optional.empty();
        if (ctx.random().nextFloat() > CanalTowns.abridgedFrequency()) return Optional.empty();

        BlockPos origin = new BlockPos(ctx.chunkPos().getMiddleBlockX(), 90, ctx.chunkPos().getMiddleBlockZ());
        if (!spawnsHere(ctx, origin)) return Optional.empty();

        Heightmaps heightmaps = buildHeightmapData(ctx, origin);
        Map<ResourceLocation, AbridgedBridgeConfig> configs = AbridgedConfigs.all(ctx.registryAccess());
        if (configs.isEmpty()) return Optional.empty();

        List<ResourceLocation> ids = new ArrayList<>(configs.keySet());
        List<Integer> indices = Util.toShuffledList(IntStream.range(0, ids.size()), ctx.random());
        for (int index : indices) {
            ResourceLocation configId = ids.get(index);
            AbridgedBridgeConfig config = configs.get(configId);
            BridgeData data = bridgeData(ctx, origin, heightmaps, config);
            if (data == null) continue;
            BlockPos pos = new BlockPos(ctx.chunkPos().getMiddleBlockX(), data.height(), ctx.chunkPos().getMiddleBlockZ());
            return onTopOfChunkCenter(ctx, Heightmap.Types.OCEAN_FLOOR_WG,
                    collector -> addPieces(ctx.structureTemplateManager(), ctx.random(), pos, collector, data, config, configId));
        }
        return Optional.empty();
    }

    /** The lithostitched {@code spawn_condition} the stock structure JSON carried, evaluated in code. */
    static boolean spawnsHere(GenerationContext ctx, BlockPos pos) {
        int count = 0;
        for (int x = pos.getX() - SPAWN_RADIUS; x <= pos.getX() + SPAWN_RADIUS; x += SPAWN_STEP) {
            for (int z = pos.getZ() - SPAWN_RADIUS; z <= pos.getZ() + SPAWN_RADIUS; z += SPAWN_STEP) {
                int h = ctx.chunkGenerator().getFirstFreeHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG,
                        ctx.heightAccessor(), ctx.randomState());
                if (h >= 0 && h <= SPAWN_MAX_HEIGHT) {
                    count++;
                    if (count > SPAWN_ALLOWED) return false;
                }
            }
        }
        return count == SPAWN_ALLOWED;
    }

    private static BridgeData bridgeData(GenerationContext ctx, BlockPos pos, Heightmaps maps, AbridgedBridgeConfig config) {
        if (!config.condition().test(ctx, pos)) return null;
        BridgeData x = findLayout(Direction.EAST, maps, config);
        return x != null ? x : findLayout(Direction.SOUTH, maps, config);
    }

    /** The first (left height, right height) pair inside the style's windows; the nearer bank wins. */
    private static BridgeData findLayout(Direction direction, Heightmaps maps, AbridgedBridgeConfig config) {
        List<Integer> left = maps.heights().get(direction.getOpposite());
        List<Integer> right = maps.heights().get(direction);

        Integer negative = null, positive = null, offset = null, segments = null;
        search:
        for (int k = 0; k < left.size(); k++) {
            Integer lh = left.get(k);
            if (!config.height().isValueInRange(lh)) continue;
            for (int l = 0; l < right.size(); l++) {
                Integer rh = right.get(l);
                if (!config.height().isValueInRange(rh)) continue;
                int n = k + l + 2;
                if (Math.abs(lh - rh) <= config.maxHeightDifference() && config.segments().isValueInRange(n)) {
                    negative = lh;
                    positive = rh;
                    offset = -k - 1;
                    segments = n;
                    break search;
                }
            }
        }
        if (negative == null) return null;
        return new BridgeData(negative, positive, offset, segments, direction);
    }

    private Heightmaps buildHeightmapData(GenerationContext ctx, BlockPos pos) {
        EnumMap<Direction, List<Integer>> map = new EnumMap<>(Direction.class);
        for (Direction d : List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)) {
            map.put(d, heightColumn(ctx, pos, d));
        }
        return new Heightmaps(map);
    }

    private List<Integer> heightColumn(GenerationContext ctx, BlockPos pos, Direction direction) {
        List<Integer> heights = new ArrayList<>();
        for (int j = 1; j <= maxChunkRadius; j++) {
            int h = heightAt(pos.relative(direction, 16 * j), ctx);
            if (j != 1 && heights.get(heights.size() - 1) > h) break;
            heights.add(h);
        }
        return heights;
    }

    private static int heightAt(BlockPos pos, GenerationContext ctx) {
        ChunkGenerator generator = ctx.chunkGenerator();
        if (generator instanceof NoiseBasedChunkGenerator && !CanalTowns.abridgedDirectHeightmap()) {
            double depth = ctx.randomState().router().depth()
                    .compute(new DensityFunction.SinglePointContext(pos.getX(), 64, pos.getZ()));
            return (int) ((depth + 0.5) * 128) + 2;
        }
        return generator.getFirstFreeHeight(pos.getX(), pos.getZ(), Heightmap.Types.OCEAN_FLOOR_WG,
                ctx.heightAccessor(), ctx.randomState());
    }

    /** An abutment at each end (the far one mirrored), a mid template per segment, and two beard strata under the ends. */
    static void addPieces(StructureTemplateManager manager, RandomSource random, BlockPos pos, StructurePieceAccessor pieces,
                          BridgeData data, AbridgedBridgeConfig config, ResourceLocation configId) {
        for (int i = 0; i < data.totalSegments(); i++) {
            if (i == 0) {
                pieces.addPiece(new AbridgedBridgePiece(manager, pick(config.edge(), random),
                        pos.relative(data.direction(), (data.chunkOffset() + i) * 16), data.rotation(), Mirror.NONE, config, configId));
            } else if (i == data.totalSegments() - 1) {
                pieces.addPiece(new AbridgedBridgePiece(manager, pick(config.edge(), random),
                        pos.relative(data.direction(), (data.chunkOffset() + i) * 16 + 15), data.rotation(), Mirror.FRONT_BACK, config, configId));
            } else {
                pieces.addPiece(new AbridgedBridgePiece(manager, pick(config.base(), random),
                        pos.relative(data.direction(), (data.chunkOffset() + i) * 16), data.rotation(), Mirror.NONE, config, configId));
            }
        }
        pieces.addPiece(new AbridgedBridgePiece(manager, AbridgedBridgePiece.BEARD_BASE,
                pos.relative(data.direction(), data.chunkOffset() * 16).relative(Direction.DOWN, -1), data.rotation(), Mirror.NONE, config, configId));
        pieces.addPiece(new AbridgedBridgePiece(manager, AbridgedBridgePiece.BEARD_BASE,
                pos.relative(data.direction(), (data.chunkOffset() + data.totalSegments()) * 16 - 8).relative(Direction.DOWN, -1),
                data.rotation(), Mirror.NONE, config, configId));
    }

    private static ResourceLocation pick(List<ResourceLocation> ids, RandomSource random) {
        return Util.getRandom(ids, random);
    }

    /**
     * Extend the bottom layer of the bridge down until it meets something solid, so a pier reaches the ground. Unchanged
     * from upstream: only columns whose base block matches an extension's {@code blocks} and that sit inside the piece
     * are filled, and only through air / fluid / dirt.
     */
    @Override
    public void afterPlace(WorldGenLevel world, StructureManager structures, ChunkGenerator generator, RandomSource random,
                           BoundingBox box, ChunkPos chunkPos, PiecesContainer pieces) {
        if (pieces.pieces().isEmpty() || !(pieces.pieces().get(0) instanceof AbridgedBridgePiece first)) return;
        AbridgedBridgeConfig config = AbridgedConfigs.all(world.registryAccess()).get(first.configId);
        if (config == null) return;
        List<AbridgedBridgeConfig.Extension> extensions = config.extensions();
        if (extensions.isEmpty()) return;

        int minY = world.dimensionType().minY();
        BoundingBox all = pieces.calculateBoundingBox();
        int baseY = all.minY();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int x = box.minX(); x <= box.maxX(); x++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                pos.set(x, baseY, z);
                BlockState here = world.getBlockState(pos);
                for (AbridgedBridgeConfig.Extension ext : extensions) {
                    if (!ext.blocks().contains(here.getBlockHolder())) continue;
                    if (!all.isInside(pos) || !pieces.isInsidePiece(pos)) continue;
                    for (int y = baseY - 1; y > minY; y--) {
                        pos.setY(y);
                        BlockState b = world.getBlockState(pos);
                        if (!(b.isAir() || !b.getFluidState().isEmpty() || b.is(BlockTags.DIRT))) break;
                        world.setBlock(pos, ext.state(random, pos), 3);
                    }
                }
            }
        }
    }

    public record Heightmaps(EnumMap<Direction, List<Integer>> heights) {}

    /** Where the bridge goes: the two bank heights, the chunk offset of the first segment, and how many segments it needs. */
    public record BridgeData(int leftHeight, int rightHeight, int chunkOffset, int totalSegments, Direction direction) {
        public Rotation rotation() {
            return direction.getAxis() == Direction.Axis.X ? Rotation.NONE : Rotation.CLOCKWISE_90;
        }

        /** Deck origin: the lower of the two banks, as upstream. */
        public int height() { return Math.min(leftHeight, rightHeight); }
    }
}
