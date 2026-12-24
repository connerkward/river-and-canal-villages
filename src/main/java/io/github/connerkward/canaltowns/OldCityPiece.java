package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.Site;

import io.github.connerkward.tradewindlib.RuinRules;

import io.github.connerkward.tradewindlib.QuayLandings;

import io.github.connerkward.tradewindlib.Palettes;
import io.github.connerkward.tradewindlib.Plan;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.neoforged.neoforge.common.world.PieceBeardifierModifier;

import java.util.ArrayList;
import java.util.List;

/**
 * The old city (Conner 2026-12-06: stone "built by a previous civilization long ago"): the level town platform, the
 * dug canal loop, stone quays and canal walls, recessed landings, piers, paved streets and the spill path along the
 * bank. Painted per chunk from the stored plan against the real blocks (so Streams' carved river is seen as it is).
 * It never writes a block into river or canal water except the pier posts and deck (DECISIONS 2026-12-07 06:30:
 * nothing beyond the quay line). No terrain adaptation (the beard would bank earth into the water).
 */
public final class OldCityPiece extends StructurePiece implements PieceBeardifierModifier {
    final Site site;
    final Plan plan;
    final String palette;
    final String village;
    int houses;
    /** {@link RuinRules#INTACT} (0) normal, 1 ruined, 2 burnt: tradewind_canal_villages:canal_town_ruined / _burnt. */
    int ruin;
    long ruinSeed;

    OldCityPiece(Site site, Plan plan, String palette, String village) {
        super(CanalTowns.OLD_CITY.get(), 0, box(site));
        this.site = site; this.plan = plan; this.palette = palette; this.village = village;
    }

    private static BoundingBox box(Site s) {
        int x0 = s.x(Plan.U0, Plan.V0), x1 = s.x(Plan.U1 - 1, Plan.V1 - 1);
        int z0 = s.z(Plan.U0, Plan.V0), z1 = s.z(Plan.U1 - 1, Plan.V1 - 1);
        return new BoundingBox(Math.min(x0, x1), s.waterY - 6, Math.min(z0, z1), Math.max(x0, x1), s.waterY + 32,
                Math.max(z0, z1));
    }

    public OldCityPiece(StructurePieceSerializationContext ctx, CompoundTag t) {
        super(CanalTowns.OLD_CITY.get(), t);
        this.site = new Site(t.getBoolean("alongX"), t.getInt("vSign"), t.getInt("ox"), t.getInt("oz"), t.getInt("waterY"),
                t.getInt("riverWidth"), t.getBoolean("coastal"));
        this.plan = new Plan();
        byte[] c = t.getByteArray("cells");
        System.arraycopy(c, 0, plan.cells, 0, Math.min(c.length, plan.cells.length));
        byte[] d = t.getByteArray("stairDir");
        System.arraycopy(d, 0, plan.stairDir, 0, Math.min(d.length, plan.stairDir.length));
        plan.q = t.getInt("q"); plan.vC = t.getInt("vC"); plan.vEnd = t.getInt("vEnd");
        plan.marketV0 = t.getInt("marketV0"); plan.marketV1 = t.getInt("marketV1");
        ListTag b = t.getList("berths", Tag.TAG_INT_ARRAY);
        for (int i = 0; i < b.size(); i++) plan.berths.add(b.getIntArray(i));
        this.palette = t.getString("palette");
        this.village = t.getString("village");
        this.houses = t.getInt("houses");
        this.ruin = t.getInt("ruin"); this.ruinSeed = t.getLong("ruinSeed");
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag t) {
        t.putBoolean("alongX", site.alongX); t.putInt("vSign", site.vSign); t.putInt("ox", site.ox); t.putInt("oz", site.oz);
        t.putInt("waterY", site.waterY); t.putInt("riverWidth", site.riverWidth); t.putBoolean("coastal", site.coastal);
        t.putByteArray("cells", plan.cells); t.putByteArray("stairDir", plan.stairDir);
        t.putInt("q", plan.q); t.putInt("vC", plan.vC); t.putInt("vEnd", plan.vEnd);
        t.putInt("marketV0", plan.marketV0); t.putInt("marketV1", plan.marketV1);
        ListTag b = new ListTag();
        for (int[] p : plan.berths) b.add(new IntArrayTag(p));
        t.put("berths", b);
        t.putString("palette", palette); t.putString("village", village); t.putInt("houses", houses);
        t.putInt("ruin", ruin); t.putLong("ruinSeed", ruinSeed);
    }

    // ---- integration data ----
    BlockPos centre() { return site.pos(0, site.waterY + 2, (plan.marketV0 + plan.marketV1) / 2); }
    List<BlockPos> berths() {
        List<BlockPos> out = new ArrayList<>();
        for (int[] p : plan.berths) out.add(site.pos(p[0], site.waterY, p[1]));
        return out;
    }
    BlockPos roadBoard() { return site.pos(plan.marketU0 + 1, site.waterY + 2, plan.marketV0 + 1); }
    BlockPos waterBoard() { return site.pos(13, site.waterY + 2, plan.q + 3); }
    boolean coastal() { return site.coastal; }
    int waterY() { return site.waterY; }
    /** True where the plan has river or canal water at this block column. */
    boolean isChannel(int x, int z) { byte t = plan.get(site.u(x, z), site.v(x, z)); return t == Plan.RIVER || t == Plan.CANAL; }

    // ---- placement ----
    @Override
    public void postProcess(WorldGenLevel level, StructureManager sm, ChunkGenerator gen, RandomSource random,
                            BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        int w = site.waterY;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = chunkBox.minX(); x <= chunkBox.maxX(); x++) for (int z = chunkBox.minZ(); z <= chunkBox.maxZ(); z++) {
            int u = site.u(x, z), v = site.v(x, z);
            byte t = plan.get(u, v);
            if (t == Plan.NONE || t == Plan.SPILL_LOT) continue;
            switch (t) {
                case Plan.RIVER -> {
                    int top = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
                    if (top < w) break;                                   // already water here
                    for (int y = w + 1; y <= top; y++) put(level, m.set(x, y, z), Blocks.AIR.defaultBlockState(), chunkBox);
                    for (int y = w - 2; y <= w; y++) put(level, m.set(x, y, z), Blocks.WATER.defaultBlockState(), chunkBox);
                    if (!solid(level, m.set(x, w - 3, z))) put(level, m, Blocks.GRAVEL.defaultBlockState(), chunkBox);
                }
                case Plan.CANAL -> {
                    for (int y = w + 1, sky = sky(level, x, z); y <= sky; y++) clear(level, m.set(x, y, z), chunkBox);
                    for (int y = w - 2; y <= w; y++) put(level, m.set(x, y, z), Blocks.WATER.defaultBlockState(), chunkBox);
                    put(level, m.set(x, w - 3, z), oldStone(x, w - 3, z), chunkBox);
                    if (!solid(level, m.set(x, w - 4, z))) put(level, m, oldStone(x, w - 4, z), chunkBox);
                }
                case Plan.PIER -> pier(level, m, x, z, u, v, chunkBox);
                case Plan.PATH -> {
                    int top = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1;
                    BlockState s = level.getBlockState(m.set(x, top, z));
                    if (!s.getFluidState().isEmpty() || top < w) break;
                    int at = pathFloor(u, top);
                    put(level, m.set(x, at, z), pathBlock(x, z), chunkBox);
                    for (int y = at + 1; y <= top + 3; y++) clear(level, m.set(x, y, z), chunkBox);
                }
                default -> platform(level, m, x, z, u, v, t, chunkBox);
            }
        }
        PlatformBlend.blend(this, level, chunkBox);   // land edges melt into the hillside (0.2.13)
        if (ruin > 0) RuinCity.apply(this, level, chunkBox, ruinSeed, ruin);
    }

    /** The path's height on ground at {@code top}: just outside the town it is cut through a hill down to the highest floor a gate can have (MM-680). */
    private int pathFloor(int u, int top) {
        boolean byTheGate = u < -Plan.HALF && u >= -Plan.HALF - Plan.WAY_OUT || u >= Plan.HALF && u < Plan.HALF + Plan.WAY_OUT;
        return byTheGate && top <= site.waterY + 12 ? Math.min(top, site.waterY + 4) : top;
    }

    private void platform(WorldGenLevel level, BlockPos.MutableBlockPos m, int x, int z, int u, int v, byte t, BoundingBox cb) {
        int w = site.waterY;
        boolean edge = false;
        int[][] d = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] k : d) if (Plan.isWater(plan.get(u + k[0], v + k[1]))) edge = true;
        // clear the air space above street level (houses are placed after this piece and fill their own boxes)
        for (int y = w + 2, sky = sky(level, x, z); y <= sky; y++) clear(level, m.set(x, y, z), cb);
        if (t == Plan.LANDING || landingDir(u, v) >= 0) {
            for (int y = w - 3; y <= w; y++) put(level, m.set(x, y, z), oldStone(x, y, z), cb);
            for (int y = w + 1; y <= w + 3; y++) put(level, m.set(x, y, z), Blocks.AIR.defaultBlockState(), cb);
            fillDown(level, m, x, w - 4, z, cb, true);
            return;
        }
        if (edge) {                                   // canal wall / quay: old stone from below the bed to the coping
            for (int y = w - 3; y <= w + 1; y++) put(level, m.set(x, y, z), oldStone(x, y, z), cb);
            fillDown(level, m, x, w - 4, z, cb, true);
            return;
        }
        boolean lot = t == Plan.LOT;
        for (int y = w; y >= w - 8; y--) {            // fill natural water arms and hollows under the platform
            BlockState s = level.getBlockState(m.set(x, y, z));
            if (solid(level, m) && s.getFluidState().isEmpty()) break;
            put(level, m, lot && y >= w - 1 ? Blocks.DIRT.defaultBlockState() : Blocks.STONE.defaultBlockState(), cb);
        }
        BlockState surface;
        if (t == Plan.STAIR) {
            Direction up = stairFacing(plan.stairDir[Plan.idx(u, v)]);
            surface = Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, up);
            if (palette.equals("desert")) surface = Blocks.SANDSTONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, up);
            put(level, m.set(x, w, z), oldStone(x, w, z), cb);
        } else if ((t == Plan.STREET || t == Plan.LOT) && stepDir(u, v) >= 0) {   // regular landing: the stair behind a quay-edge landing block
            surface = Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, stairFacing((byte) stepDir(u, v)));
            if (palette.equals("desert")) surface = Blocks.SANDSTONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, stairFacing((byte) stepDir(u, v)));
            put(level, m.set(x, w, z), oldStone(x, w, z), cb);
        } else if (lot) surface = palette.equals("desert") ? Blocks.SAND.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState();
        else surface = paving(x, z);
        put(level, m.set(x, w + 1, z), surface, cb);
        // a lantern on a post every 12 blocks along the waterfront quay street's inner row
        if (t == Plan.STREET && v == plan.q + 3 && Math.abs(u) <= Plan.HALF && Math.floorMod(u, 12) == 6) {
            put(level, m.set(x, w + 2, z), postBlock(), cb);
            put(level, m.set(x, w + 3, z), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, false), cb);
        }
    }

    private int landingDir(int u, int v) { return QuayLandings.landingDir(plan, u, v); }
    private int stepDir(int u, int v) { return QuayLandings.stepDir(plan, u, v); }

    private void pier(WorldGenLevel level, BlockPos.MutableBlockPos m, int x, int z, int u, int v, BoundingBox cb) {
        int w = site.waterY;
        if (level.getBlockState(m.set(x, w, z)).getFluidState().isEmpty()) return;   // only over real water
        // the column's role comes from its neighbours: posts and rails on the outer rows, a lantern at the end
        boolean sideU = plan.get(u - 1, v) != Plan.PIER || plan.get(u + 1, v) != Plan.PIER;
        boolean end = plan.get(u, v - 1) != Plan.PIER;
        boolean mid = !sideU;
        if (mid && end) {                                   // pier end: a plank block at water level (landing) ...
            put(level, m.set(x, w, z), planks(), cb);
            put(level, m.set(x, w + 1, z), Blocks.AIR.defaultBlockState(), cb);
            return;
        }
        if (mid && plan.get(u, v - 1) == Plan.PIER && plan.get(u, v - 2) != Plan.PIER) {   // ... and the stair behind it up to the deck
            put(level, m.set(x, w + 1, z), woodStairs().setValue(StairBlock.FACING, site.dirV()), cb);
            return;
        }
        put(level, m.set(x, w + 1, z), planks(), cb);
        if (sideU && (Math.floorMod(v - plan.q, 3) == 0 || end)) {
            for (int y = w - 3; y <= w; y++) put(level, m.set(x, y, z), log(), cb);
            put(level, m.set(x, w + 2, z), fence(), cb);
            if (end) put(level, m.set(x, w + 3, z), Blocks.LANTERN.defaultBlockState(), cb);
        }
    }

    // ---- palettes (tools/canal-city/kit bridgePalettes: old stone + village wood) ----
    private static int hash(int x, int y, int z) {
        int h = x * 73428767 ^ y * 912931 ^ z * 4382893;
        h ^= h >>> 13; h *= 0x5bd1e995; h ^= h >>> 15;
        return h & 0x7fffffff;
    }
    BlockState oldStone(int x, int y, int z) { return oldStone(palette, site.waterY, x, y, z); }
    static BlockState oldStone(String palette, int waterY, int x, int y, int z) {
        int r = hash(x, y, z) % 100;
        if (palette.equals("desert")) return (r < 60 ? Blocks.CUT_SANDSTONE : r < 85 ? Blocks.SANDSTONE : Blocks.SMOOTH_SANDSTONE).defaultBlockState();
        if (y <= waterY && r < 25) return Blocks.MOSSY_STONE_BRICKS.defaultBlockState();
        return (r < 78 ? Blocks.STONE_BRICKS : r < 88 ? Blocks.CRACKED_STONE_BRICKS : Blocks.MOSSY_STONE_BRICKS).defaultBlockState();
    }
    private BlockState paving(int x, int z) {
        int r = hash(x, 7, z) % 100;
        if (palette.equals("desert")) return (r < 55 ? Blocks.SMOOTH_SANDSTONE : r < 85 ? Blocks.CUT_SANDSTONE : Blocks.SANDSTONE).defaultBlockState();
        return (r < 50 ? Blocks.STONE_BRICKS : r < 72 ? Blocks.COBBLESTONE : r < 82 ? Blocks.MOSSY_COBBLESTONE
                : r < 92 ? Blocks.STONE : Blocks.CRACKED_STONE_BRICKS).defaultBlockState();
    }
    private BlockState pathBlock(int x, int z) {
        if (palette.equals("desert")) return Blocks.SMOOTH_SANDSTONE.defaultBlockState();
        return (hash(x, 3, z) % 10 < 7 ? Blocks.DIRT_PATH : Blocks.COARSE_DIRT).defaultBlockState();
    }
    private BlockState planks() { return Palettes.state(palette, "planks", Blocks.OAK_PLANKS); }
    private BlockState woodStairs() { return Palettes.state(palette, "stairs", Blocks.OAK_STAIRS); }
    private BlockState log() { return Palettes.state(palette, "log", Blocks.OAK_LOG); }
    private BlockState fence() { return Palettes.state(palette, "fence", Blocks.OAK_FENCE); }
    private BlockState postBlock() { return palette.equals("desert") ? Blocks.SANDSTONE_WALL.defaultBlockState() : Blocks.STONE_BRICK_WALL.defaultBlockState(); }

    private Direction stairFacing(byte d) {
        return switch (d) { case 0 -> site.dirU(); case 1 -> site.dirU().getOpposite(); case 2 -> site.dirV();
            default -> site.dirV().getOpposite(); };
    }

    // ---- block helpers ----
    private static boolean solid(WorldGenLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return !s.isAir() && s.getFluidState().isEmpty() && !s.canBeReplaced();
    }
    private void fillDown(WorldGenLevel level, BlockPos.MutableBlockPos m, int x, int y, int z, BoundingBox cb, boolean stone) {
        for (int i = 0; i < 12; i++, y--) {
            if (solid(level, m.set(x, y, z))) return;
            put(level, m, stone ? Blocks.COBBLESTONE.defaultBlockState() : Blocks.DIRT.defaultBlockState(), cb);
        }
    }
    /** How far up to clear a column: past the hill that stood there, or its top would hang over the town. */
    private int sky(WorldGenLevel level, int x, int z) { return Math.max(site.waterY + 30, level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z)); }
    private static void clear(WorldGenLevel level, BlockPos p, BoundingBox cb) {
        if (!level.getBlockState(p).isAir()) put(level, p, Blocks.AIR.defaultBlockState(), cb);
    }
    private static void put(WorldGenLevel level, BlockPos p, BlockState s, BoundingBox cb) {
        if (cb.isInside(p)) level.setBlock(p, s, Block.UPDATE_CLIENTS);
    }

    // ---- no beard: the platform is built here, not by bending the noise terrain ----
    @Override public BoundingBox getBeardifierBox() { return getBoundingBox(); }
    @Override public TerrainAdjustment getTerrainAdjustment() { return TerrainAdjustment.NONE; }
    @Override public int getGroundLevelDelta() { return 0; }
}
