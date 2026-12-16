package io.github.connerkward.canaltowns.abridged;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorList;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.neoforged.neoforge.common.world.PieceBeardifierModifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * One template of a ported Abridged bridge (an abutment, a mid span, or a beard stratum). Ported from Abridged 2.0.2's
 * {@code dev.worldgen.abridged.worldgen.structure.BridgePiece} (MIT), with two changes:
 *
 * <ul>
 *   <li>the processor list is attached once (upstream re-added it on every chunk's {@code postProcess}, so the same
 *       processor stack grew and re-ran);</li>
 *   <li>the beardifier carve is implemented directly on the piece through NeoForge's {@link PieceBeardifierModifier}
 *       instead of upstream's class extension / Fabric mixin into {@code Beardifier}. Only the {@code beard_base}
 *       stratum shapes terrain; every real bridge template is {@code NONE}, which is exactly what the mixin did.</li>
 * </ul>
 */
public final class AbridgedBridgePiece extends TemplateStructurePiece implements PieceBeardifierModifier {
    public static final ResourceLocation BEARD_BASE = ResourceLocation.fromNamespaceAndPath("tradewind_canal_villages", "abridged/beard_base");

    public final ResourceLocation configId;
    public final ResourceLocation processorId;
    private final boolean beard;
    /** Templates already called for a processor list; a piece spanning several chunks asks once. */
    private transient boolean processorsAdded;

    public AbridgedBridgePiece(StructureTemplateManager manager, ResourceLocation template, BlockPos pos, Rotation rotation,
                               Mirror mirror, AbridgedBridgeConfig config, ResourceLocation configId) {
        super(AbridgedBridges.PIECE.get(), 0, manager, template, template.toString(),
                new StructurePlaceSettings().setRotation(rotation).setMirror(mirror), pos);
        this.configId = configId;
        this.processorId = config.processorId();
        this.beard = template.equals(BEARD_BASE);
    }

    public AbridgedBridgePiece(StructurePieceSerializationContext ctx, CompoundTag tag) {
        super(AbridgedBridges.PIECE.get(), tag, ctx.structureTemplateManager(), id -> new StructurePlaceSettings()
                .setRotation(Rotation.valueOf(tag.getString("rotation")))
                .setMirror(Mirror.valueOf(tag.getString("mirror"))));
        this.configId = ResourceLocation.parse(tag.getString("config"));
        this.processorId = ResourceLocation.parse(tag.getString("processor"));
        this.beard = tag.getBoolean("beard");
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag tag) {
        super.addAdditionalSaveData(ctx, tag);
        tag.putString("rotation", placeSettings.getRotation().name());
        tag.putString("mirror", placeSettings.getMirror().name());
        tag.putString("config", configId.toString());
        tag.putString("processor", processorId.toString());
        tag.putBoolean("beard", beard);
    }

    @Override
    protected void handleDataMarker(String metadata, BlockPos pos, ServerLevelAccessor level, RandomSource random, BoundingBox box) {
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random,
                            BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        if (!processorsAdded) {
            processorsAdded = true;
            loadProcessors(structures, processorId).ifPresent(list -> {
                this.placeSettings.addProcessor(BlockIgnoreProcessor.STRUCTURE_BLOCK);
                List<StructureProcessor> extra = new ArrayList<>(list.list());
                extra.forEach(this.placeSettings::addProcessor);
            });
        }
        super.postProcess(level, structures, generator, random, chunkBox, chunkPos, pivot);
    }

    private static Optional<StructureProcessorList> loadProcessors(StructureManager structures, ResourceLocation id) {
        if (id.equals(ResourceLocation.parse("minecraft:empty"))) return Optional.empty();
        return structures.registryAccess().lookupOrThrow(Registries.PROCESSOR_LIST)
                .get(ResourceKey.create(Registries.PROCESSOR_LIST, id))
                .map(Holder.Reference::value);
    }

    // ---- PieceBeardifierModifier: only the beard stratum carves terrain (upstream removed every other rigid from Beardifier)
    @Override public BoundingBox getBeardifierBox() { return this.boundingBox; }

    @Override public TerrainAdjustment getTerrainAdjustment() { return beard ? TerrainAdjustment.BEARD_THIN : TerrainAdjustment.NONE; }

    @Override public int getGroundLevelDelta() { return 0; }
}
