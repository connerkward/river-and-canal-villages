package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.Site;

import io.github.connerkward.tradewindlib.Plan;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Blends the LAND edges of the town platform into the natural ground (Conner 2026-12-08: "your savana canal town dug
 * into the side of a hilld and didnt smooth the transition naturally"). The platform is a flat slab at water+1; outside
 * its rectangle (sides and inland end, never the river side) the ground eases from the platform height to the natural
 * height of each column over a noisy slope length (smoothstep, Euclidean distance so the corners round, meandering
 * contours), topped with the column's own surface block over its own filler. Where the gap is large a retaining wall
 * in the town's old stone stands at the platform edge, its height and length varying with a smooth noise (it tapers
 * out, it is not a continuous band); a few steep grass columns turn to coarse dirt. Skips plan cells (water, streets,
 * spill lots, paths), water and non-natural columns; reach is {@link #REACH} blocks.
 */
final class PlatformBlend {
    static final int REACH = 15, WALL_MAX = 3, WALL_GAP = 6;

    private PlatformBlend() {}

    private static double hash(int seed, int x, int z) {
        long h = seed * 0x9E3779B97F4A7C15L ^ x * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L;
        h ^= h >>> 29; h *= 0xBF58476D1CE4E5B9L; h ^= h >>> 32;
        return (h & 0xFFFFFF) / (double) 0x1000000;
    }
    /** Smooth value noise in [0,1], feature size about {@code scale} blocks. */
    static double noise(int seed, double x, double z, double scale) {
        double fx = x / scale, fz = z / scale;
        int ix = (int) Math.floor(fx), iz = (int) Math.floor(fz);
        double tx = fx - ix, tz = fz - iz;
        tx = tx * tx * (3 - 2 * tx); tz = tz * tz * (3 - 2 * tz);
        double a = hash(seed, ix, iz), b = hash(seed, ix + 1, iz), c = hash(seed, ix, iz + 1), d = hash(seed, ix + 1, iz + 1);
        return (a + (b - a) * tx) + ((c + (d - c) * tx) - (a + (b - a) * tx)) * tz;
    }

    static void blend(OldCityPiece piece, WorldGenLevel level, BoundingBox cb) {
        Site site = piece.site; Plan plan = piece.plan;
        int w = site.waterY, P = w + 1;
        int seed = site.ox * 31 + site.oz;
        int uMin = -Plan.HALF, uMax = Plan.HALF - 1, vMin = plan.q, vMax = plan.vEnd;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = cb.minX(); x <= cb.maxX(); x++) for (int z = cb.minZ(); z <= cb.maxZ(); z++) {
            int u = site.u(x, z), v = site.v(x, z);
            if (v < vMin) continue;                                        // river side: quays stay sheer
            int du = u < uMin ? uMin - u : u > uMax ? u - uMax : 0;
            int dv = v > vMax ? v - vMax : 0;
            if (du == 0 && dv == 0) continue;
            double d = Math.sqrt(du * du + dv * dv);                       // rounds the platform corners
            if (d > REACH) continue;
            if (plan.get(u, v) != Plan.NONE) continue;
            int g = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
            if (g < w) continue;
            BlockState top = level.getBlockState(m.set(x, g, z));
            if (!natural(top) || !level.getBlockState(m.set(x, g + 1, z)).getFluidState().isEmpty()) continue;
            if (!level.getBlockState(m.set(x, Math.max(g, w + 1), z)).getFluidState().isEmpty()) continue;
            BlockState under = level.getBlockState(m.set(x, g - 1, z));
            if (!natural(under) || under.is(BlockTags.LOGS)) under = Blocks.DIRT.defaultBlockState();
            if (top.is(Blocks.GRASS_BLOCK) || top.is(Blocks.PODZOL) || top.is(Blocks.MYCELIUM)) under = Blocks.DIRT.defaultBlockState();
            int gap = g - P;
            if (gap == 0) continue;
            int dir = Integer.signum(gap), abs = Math.abs(gap);
            // retaining wall at the platform edge: only for a real gap, height and length vary smoothly
            int wallH = 0;
            boolean wallCol = d <= 1.5;
            if (abs > WALL_GAP) {
                int eu = Math.max(uMin, Math.min(uMax, u)), ev = Math.max(vMin, Math.min(vMax, v));   // nearest platform edge point
                double wn = noise(seed + 7, site.x(eu, ev), site.z(eu, ev), 11);
                wallH = (int) Math.min(Math.min(WALL_MAX, abs - 4), Math.round(Math.max(0, (wn - 0.35) * 9)));
            }
            int top2;
            boolean wall = false;
            if (dir > 0) {                                                  // ground above the platform: cut
                if (wallCol && wallH > 0) { top2 = P + wallH; wall = true; }
                else {
                    int base = P + wallH, rest = g - base;
                    top2 = base + (int) Math.round(rest * ease(d, rest, seed, x, z));
                }
            } else {                                                        // ground below the platform: bank earth up
                if (wallCol && wallH > 0) { top2 = P; wall = true; }        // coping column, the drop follows it
                else {
                    int base = P - wallH, rest = g - base;                  // rest < 0
                    top2 = base + (int) Math.round(rest * ease(d, rest, seed, x, z));
                }
            }
            if (dir > 0 ? top2 > g : top2 < g) top2 = g;
            if (top2 == g && !wall) continue;
            // a few steep grass columns weather to coarse dirt (natural, not slabs everywhere)
            BlockState surf = top;
            if (!wall && top.is(Blocks.GRASS_BLOCK) && Math.abs(g - top2) >= 2 && noise(seed + 13, x, z, 4) > 0.72) surf = Blocks.COARSE_DIRT.defaultBlockState();
            if (top2 > g) {                                                // fill
                for (int y = g + 1; y <= top2; y++) {
                    BlockState s = wall && y > top2 - WALL_MAX ? piece.oldStone(x, y, z) : y == top2 && !wall ? surf : under;   // masonry only the top WALL_MAX rows, earth below
                    put(level, m.set(x, y, z), s, cb);
                }
            } else {                                                       // cut
                for (int y = g; y > top2; y--) put(level, m.set(x, y, z), Blocks.AIR.defaultBlockState(), cb);
                put(level, m.set(x, top2, z), wall ? piece.oldStone(x, top2, z) : surf, cb);
                for (int y = top2 - 1; y >= top2 - 3 && y > w - 2; y--) {
                    BlockState e = level.getBlockState(m.set(x, y, z));
                    if (e.isAir() || !e.getFluidState().isEmpty()) put(level, m, under, cb);
                    else if (y == top2 - 1 && natural(e) && !wall) put(level, m, under, cb);
                }
            }
        }
    }

    /** 0..1 progress from the platform height to this column's natural height at distance d (smoothstep, noisy length). */
    private static double ease(double d, int rest, int seed, int x, int z) {
        double len = Math.min(REACH - 1, Math.max(3, Math.abs(rest) * (1.6 + 1.6 * noise(seed + 1, x, z, 9))));
        double dd = d + (noise(seed + 2, x, z, 6) - 0.5) * 3.0;            // meander the contours
        double t = Math.max(0, Math.min(1, (dd - 0.5) / len));
        return 0.4 * t + 0.6 * t * t * (3 - 2 * t);
    }

    static boolean natural(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD)
                || s.is(BlockTags.TERRACOTTA) || s.is(Blocks.GRAVEL) || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE)
                || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.CLAY) || s.is(Blocks.MUD) || s.is(Blocks.COARSE_DIRT)
                || s.is(BlockTags.DIRT) || s.is(Blocks.PACKED_ICE) || s.is(Blocks.MOSS_BLOCK);
    }

    private static void put(WorldGenLevel level, BlockPos p, BlockState s, BoundingBox cb) {
        if (cb.isInside(p)) level.setBlock(p, s, 2);
    }
}
