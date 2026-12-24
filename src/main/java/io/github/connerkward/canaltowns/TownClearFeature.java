package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.SettlementSupportFeature;

import io.github.connerkward.tradewindlib.Headroom;
import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;

/**
 * Town clear pass: natural trees and swamp clutter over a generated canal/river town. The old-city piece clears the
 * air above the streets and canals when the structure is placed, but trees, vines, lily pads, seagrass and mangrove
 * roots are VEGETAL_DECORATION features and are generated after the structure, so they grow back over the streets, the
 * canal and the houses (test world 2026-12-08: dark-oak canopy hiding most of a town, 45 channel cells with lily pads,
 * seagrass or mud, moss carpet and vines on the streets). Runs at {@code top_layer_modification}, after vegetation, like
 * {@link SettlementSupportFeature}: in this chunk and its 8 neighbours (a canopy from one chunk reaches the next), inside
 * every old-city piece box + {@link #MARGIN}, it removes leaves, logs, vines and the plants listed in {@link #natural},
 * except inside the box of any other piece (the houses and bridges are template blocks and keep their own trees, hedges
 * and decoration), and turns mud on the channel bed into gravel. Worldgen threads only, like the support pass.
 */
final class TownClearFeature extends Feature<NoneFeatureConfiguration> {
    TownClearFeature(Codec<NoneFeatureConfiguration> codec) { super(codec); }

    static final int MARGIN = 3;   // columns around the town plan: a canopy leans over the edge
    static final int ABOVE = 20;   // blocks above the old-city box (trees are taller than the box)

    static boolean natural(BlockState s) {
        return s.is(BlockTags.LEAVES) || s.is(BlockTags.LOGS) || s.is(Blocks.VINE) || s.is(Blocks.LILY_PAD)
                || s.is(Blocks.SEAGRASS) || s.is(Blocks.TALL_SEAGRASS) || s.is(Blocks.KELP) || s.is(Blocks.KELP_PLANT)
                || s.is(Blocks.MOSS_CARPET) || s.is(Blocks.MANGROVE_ROOTS) || s.is(Blocks.MUDDY_MANGROVE_ROOTS)
                || s.is(Blocks.MANGROVE_PROPAGULE) || s.is(Blocks.BROWN_MUSHROOM) || s.is(Blocks.RED_MUSHROOM);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        WorldGenLevel level = ctx.level();
        ChunkPos here = new ChunkPos(ctx.origin());
        Registry<Structure> reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        List<OldCityPiece> cities = new ArrayList<>();
        List<BoundingBox> keep = new ArrayList<>();
        List<Long> seen = new ArrayList<>();
        List<BoundingBox> allBoxes = new ArrayList<>();
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            ChunkAccess chunk;
            try { chunk = level.getChunk(here.x + dx, here.z + dz, ChunkStatus.CARVERS); } catch (RuntimeException e) { continue; }
            Map<Structure, LongSet> all = chunk.getAllReferences();
            if (all.isEmpty()) continue;
            for (Map.Entry<Structure, LongSet> e : all.entrySet()) {
                var id = reg.getKey(e.getKey());
                if (id == null || !(CanalTowns.MODID.equals(id.getNamespace()) || CanalTowns.HIGHLAND.equals(id.getNamespace())) || e.getValue().isEmpty()) continue;
                for (long l : e.getValue()) {
                    if (seen.contains(l)) continue;
                    seen.add(l);
                    ChunkPos sp = new ChunkPos(l);
                    StructureStart start;
                    if (!level.hasChunk(sp.x, sp.z)) continue;   // out of the region's reach: asking anyway writes a whole crash report first, half a second each (MM-383)
                    try { start = level.getChunk(sp.x, sp.z, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(e.getKey()); } catch (RuntimeException ex) { continue; }
                    if (start == null || !start.isValid()) continue;
                    for (StructurePiece p : start.getPieces()) {
                        if (p instanceof OldCityPiece c) cities.add(c); else keep.add(p.getBoundingBox());
                        allBoxes.add(p.getBoundingBox());
                    }
                }
            }
        }
        int cut = Headroom.pass(level, here, allBoxes);
        if (cut > 0) CanalTowns.LOG.info("[canaltowns] headroom: chunk {} {}: {} terrain blocks cut above stairs and paths", here.x, here.z, cut);
        if (cities.isEmpty()) return cut > 0;
        int removed = 0, mud = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            ChunkPos cp = new ChunkPos(here.x + dx, here.z + dz);
            for (OldCityPiece city : cities) {
                BoundingBox b = city.getBoundingBox();
                int x0 = Math.max(cp.getMinBlockX(), b.minX() - MARGIN), x1 = Math.min(cp.getMaxBlockX(), b.maxX() + MARGIN);
                int z0 = Math.max(cp.getMinBlockZ(), b.minZ() - MARGIN), z1 = Math.min(cp.getMaxBlockZ(), b.maxZ() + MARGIN);
                if (x0 > x1 || z0 > z1) continue;
                int yLo = Math.max(b.minY(), level.getMinBuildHeight() + 1), yHi = Math.min(b.maxY() + ABOVE, level.getMaxBuildHeight() - 1);
                int w = city.waterY();
                for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
                    boolean channel = city.isChannel(x, z);
                    for (int y = yLo; y <= yHi; y++) {
                        m.set(x, y, z);
                        BlockState s = level.getBlockState(m);
                        if (channel && y >= w - 4 && y <= w - 2 && s.is(Blocks.MUD)) {
                            level.setBlock(m, Blocks.GRAVEL.defaultBlockState(), Block.UPDATE_CLIENTS); mud++; continue;
                        }
                        if (!natural(s) || inKeep(keep, x, y, z)) continue;
                        level.setBlock(m, s.getFluidState().isEmpty() ? Blocks.AIR.defaultBlockState()
                                : (y <= w ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState()), Block.UPDATE_CLIENTS);
                        removed++;
                    }
                }
            }
        }
        if (removed + mud > 0)
            CanalTowns.LOG.info("[canaltowns] town clear: chunk {} {}: {} natural blocks removed, {} bed mud -> gravel", here.x, here.z, removed, mud);
        return removed + mud > 0;
    }

    private static boolean inKeep(List<BoundingBox> keep, int x, int y, int z) {
        for (BoundingBox k : keep) if (k.isInside(x, y, z)) return true;
        return false;
    }
}
