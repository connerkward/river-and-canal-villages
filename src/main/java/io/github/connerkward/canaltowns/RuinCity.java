package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.Site;

import io.github.connerkward.tradewindlib.RuinBlocks;

import io.github.connerkward.tradewindlib.RuinRules;

import io.github.connerkward.tradewindlib.Plan;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Ruin rules for the old-city piece's own blocks (called at the end of {@link OldCityPiece#postProcess}): silted canals
 * (mud and gravel raised into the water, a few mud banks), collapsed quay coping, broken pier decks, cracked / mossy /
 * grassed-over paving and, burnt, charred timber and plain cracked masonry. Never touches river water, only the canal loop.
 */
final class RuinCity {
    private RuinCity() {}

    static void apply(OldCityPiece city, WorldGenLevel level, BoundingBox cb, long seed, int variant) {
        Site site = city.site; Plan plan = city.plan; int w = site.waterY;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        BoundingBox b = city.getBoundingBox();
        int x0 = Math.max(b.minX(), cb.minX()), x1 = Math.min(b.maxX(), cb.maxX());
        int z0 = Math.max(b.minZ(), cb.minZ()), z1 = Math.min(b.maxZ(), cb.maxZ());
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            int u = site.u(x, z), v = site.v(x, z);
            byte t = plan.get(u, v);
            if (t == Plan.NONE || t == Plan.SPILL_LOT || t == Plan.RIVER) continue;
            if (t == Plan.CANAL) {
                if (variant == RuinRules.BURNT) continue;
                double r = RuinRules.unit(seed, x, w, z, 20);
                if (r < 0.40) { set(level, m.set(x, w - 2, z), r < 0.2 ? Blocks.MUD : Blocks.GRAVEL); set(level, m.set(x, w - 1, z), Blocks.MUD); }
                if (r < 0.09 && !level.getBlockState(m.set(x, w + 1, z)).isSolid()) set(level, m.set(x, w, z), Blocks.MUD);
                continue;
            }
            boolean edge = false;
            int[][] d = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (int[] k : d) if (Plan.isWater(plan.get(u + k[0], v + k[1]))) edge = true;
            if (t == Plan.PIER) {
                // the timber pier stands on posts only at some columns: deck, rail and lantern over open water go, so nothing floats
                boolean post = level.getBlockState(m.set(x, w, z)).getFluidState().isEmpty();
                if (!post) { for (int y = w + 1; y <= w + 3; y++) if (!level.getBlockState(m.set(x, y, z)).isAir()) set(level, m, Blocks.AIR); continue; }
                for (int y = w + 1; y <= w + 3; y++) {
                    BlockState s = level.getBlockState(m.set(x, y, z));
                    if (s.isAir()) continue;
                    if (RuinRules.unit(seed, x, y, z, 21) < (y == w + 1 ? 0.30 : 0.45)) { set(level, m, Blocks.AIR); continue; }
                    decay(level, m, s, seed, variant);
                }
                continue;
            }
            for (int y = w; y <= w + 3; y++) {
                BlockState s = level.getBlockState(m.set(x, y, z));
                if (s.isAir() || !s.getFluidState().isEmpty()) continue;
                if (edge && y == w + 1 && RuinRules.unit(seed, x, y, z, 22) < 0.28) {            // collapsed quay coping
                    set(level, m, Blocks.AIR);
                    if (RuinRules.unit(seed, x, y, z, 23) < 0.35) set(level, m.set(x, w, z), Blocks.COBBLESTONE);   // rubble where it fell
                    continue;
                }
                if (y == w + 1 && !edge && variant == RuinRules.RUINED && (t == Plan.STREET || t == Plan.MARKET || t == Plan.LOT)
                        && RuinRules.unit(seed, x, y, z, 24) < 0.16) {                               // paving gone to turf
                    set(level, m, Blocks.GRASS_BLOCK);
                    if (RuinRules.unit(seed, x, y, z, 25) < 0.6) set(level, m.set(x, w + 2, z), RuinRules.unit(seed, x, y, z, 26) < 0.3 ? Blocks.FERN : Blocks.SHORT_GRASS);
                    continue;
                }
                decay(level, m, s, seed, variant);
            }
            if (variant == RuinRules.BURNT && !edge && (t == Plan.STREET || t == Plan.MARKET)
                    && RuinRules.unit(seed, x, w + 2, z, 27) < 0.10 && level.getBlockState(m.set(x, w + 2, z)).isAir())
                level.setBlock(m, RuinBlocks.ash(), Block.UPDATE_CLIENTS);
        }
    }

    private static void decay(WorldGenLevel level, BlockPos.MutableBlockPos m, BlockState s, long seed, int variant) {
        RuinRules.Family f = RuinRules.family(RuinBlocks.idOf(s));
        RuinRules.Act a = RuinRules.act(seed, m.getX(), m.getY(), m.getZ(), f, 9, 0, 0, variant);
        if (a == RuinRules.Act.KEEP) return;
        BlockState n = RuinBlocks.apply(a, f, s);
        if (n != s) level.setBlock(m, n, Block.UPDATE_CLIENTS);
    }

    private static void set(WorldGenLevel level, BlockPos p, Block b) { level.setBlock(p, b.defaultBlockState(), Block.UPDATE_CLIENTS); }
}
