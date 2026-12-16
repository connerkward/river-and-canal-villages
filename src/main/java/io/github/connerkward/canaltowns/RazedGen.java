package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.RazedVillages;

import io.github.connerkward.tradewindlib.RuinRules;

import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.PiecesContainer;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Razed-village overlay (MM-D507 Q198 = B). Called from the Structure.generate mixin on every finished start: an ordinary
 * village-tagged start that wins the per-start roll is rebuilt with (1) its inhabitant pieces (villager, zombie villager, iron golem
 * templates) removed, so none are ever placed, (2) a trailing {@link RuinPiece} (the canal towns' own raze pass, looted chests) over
 * every remaining piece, and (3) sometimes a few vanilla pillager-outpost tents beside it.
 */
public final class RazedGen {
    private RazedGen() {}

    /**
     * Deterministic, world-access-free: would the village start of {@code structureId} (null = unknown, assumed an eligible village)
     * at chunk (cx, cz) of a world with {@code seed} be generated razed? Same roll as {@link #maybe}. For civ-layer's trade filter (MM-D511 Q208).
     */
    public static boolean isRazedStart(long seed, int cx, int cz, String structureId) {
        double share = CanalTowns.RAZED_SHARE.get();
        if (share <= 0) return false;
        if (structureId != null && !RazedVillages.eligible(structureId, true, CanalTowns.razedIdsPattern())) return false;
        return RazedVillages.razed(seed, cx, cz, share);
    }

    private static final String[] CAMP = {"minecraft:pillager_outpost/feature_tent1", "minecraft:pillager_outpost/feature_tent2", "minecraft:pillager_outpost/feature_targets"};

    public static StructureStart maybe(Structure self, StructureStart start, RegistryAccess access, ChunkGenerator gen, RandomState rs,
                                StructureTemplateManager tm, long seed, ChunkPos cp, int refs, LevelHeightAccessor lha) {
        double share = CanalTowns.RAZED_SHARE.get();
        if (share <= 0) return null;
        var reg = access.registryOrThrow(Registries.STRUCTURE);
        var key = reg.getKey(self);
        if (key == null) return null;
        boolean village = reg.wrapAsHolder(self).is(StructureTags.VILLAGE);
        if (!RazedVillages.eligible(key.toString(), village, CanalTowns.razedIdsPattern())) return null;
        if (!RazedVillages.razed(seed, cp.x, cp.z, share)) return null;

        List<StructurePiece> kept = new ArrayList<>();
        List<BoundingBox> boxes = new ArrayList<>();
        int dropped = 0;
        for (StructurePiece p : start.getPieces()) {
            if (p instanceof PoolElementStructurePiece pe && RazedVillages.inhabitant(String.valueOf(pe.getElement()))) { dropped++; continue; }
            kept.add(p);
            boxes.add(p.getBoundingBox());
        }
        if (kept.isEmpty()) return null;
        BoundingBox all = BoundingBox.encapsulatingBoxes(boxes).orElse(start.getBoundingBox());
        int sea = gen.getSeaLevel();
        RuinPiece ruin = new RuinPiece(RuinRules.RUINED, RazedVillages.ruinSeed(seed, cp.x, cp.z), sea, boxes, List.of(), all);
        ruin.looted = true;
        // the ruin pass must run last, after the camp too (it only rewrites the village boxes, so the camp is unaffected)
        if (RazedVillages.camp(seed, cp.x, cp.z, CanalTowns.RAZED_CAMP.get())) camp(kept, all, gen, rs, tm, seed, cp, lha);
        kept.add(ruin);
        CanalTowns.LOGGER.info("razed village overlay: {} at {} (dropped {} inhabitant pieces)", key, all.getCenter(), dropped);
        return new StructureStart(self, cp, refs, new PiecesContainer(kept));
    }

    private static void camp(List<StructurePiece> out, BoundingBox all, ChunkGenerator gen, RandomState rs,
                             StructureTemplateManager tm, long seed, ChunkPos cp, LevelHeightAccessor lha) {
        int side = RazedVillages.campSide(seed, cp.x, cp.z);
        int step = 0;
        for (String id : CAMP) {
            var el = SinglePoolElement.single(id).apply(StructureTemplatePool.Projection.RIGID);
            int dx = side == 0 ? all.maxX() + 8 + step * 7 : side == 1 ? all.minX() - 14 - step * 7 : all.minX() + (all.getXSpan() / 2) + step * 7 - 7;
            int dz = side == 2 ? all.maxZ() + 8 : side == 3 ? all.minZ() - 14 : all.minZ() + (all.getZSpan() / 2) + step * 7 - 7;
            step++;
            int y = gen.getBaseHeight(dx, dz, Heightmap.Types.WORLD_SURFACE_WG, lha, rs);
            BlockPos pos = new BlockPos(dx, y, dz);
            try {
                BoundingBox bb = el.getBoundingBox(tm, pos, Rotation.NONE);
                out.add(new PoolElementStructurePiece(tm, el, pos, 1, Rotation.NONE, bb, LiquidSettings.IGNORE_WATERLOGGING));
            } catch (RuntimeException e) {
                CanalTowns.LOGGER.warn("razed village camp piece {} skipped: {}", id, e.toString());
            }
        }
    }
}
