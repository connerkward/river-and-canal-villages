package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.Palettes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The two waterside houses of a canal town (MM-595), block by block in their own frame: x = a (along the water), z = d (inward from the
 * quay edge, 0 = the row at the water), y above the canal's water block. Paving is y 1, so people walk at y 2.
 *
 * <p>The old city built the lower storey in stone, the village the upper ones in its own wood (MM-D139).</p>
 */
final class WaterHouse {
    static final int WATER_DOOR = WaterHouses.WATER_DOOR, ARCADE = WaterHouses.ARCADE;
    static final int BOTTOM = -3, TOP = 17, BALCONY = 1;

    final int kind;
    final String style;
    final Direction in, out, along, back;
    final int look;
    final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();

    private WaterHouse(int kind, String style, Direction in, Direction along, int look) {
        this.kind = kind; this.style = style; this.in = in; this.out = in.getOpposite(); this.along = along; this.back = along.getOpposite(); this.look = look;
    }

    /** @param in inward from the water, {@code along} the +a side; {@code look} varies the trade in it. Marker {@link Blocks#STONE_BRICKS} is old-city stone, for the piece to weather. */
    static WaterHouse of(int kind, String style, Direction in, Direction along, int look) {
        WaterHouse h = new WaterHouse(kind, style, in, along, look);
        if (kind == WATER_DOOR) h.waterDoor(); else h.arcade();
        h.join();
        return h;
    }

    // ---- materials ----
    private static final BlockState STONE = Blocks.STONE_BRICKS.defaultBlockState(), AIR = Blocks.AIR.defaultBlockState(), WATER = Blocks.WATER.defaultBlockState();
    private boolean desert() { return style.equals("desert"); }
    private BlockState role(String r, Block d) { return Palettes.state(style, r, d); }
    private BlockState planks() { return role("planks", Blocks.OAK_PLANKS); }
    private BlockState log(Direction.Axis x) { return role("log", Blocks.OAK_LOG).setValue(RotatedPillarBlock.AXIS, x); }
    private BlockState post() { return log(Direction.Axis.Y); }
    private BlockState fence() { return role("fence", Blocks.OAK_FENCE); }
    private BlockState wall() { return style.equals("plains") ? Blocks.WHITE_TERRACOTTA.defaultBlockState() : desert() ? Blocks.SMOOTH_SANDSTONE.defaultBlockState() : planks(); }
    private BlockState pane() { return Blocks.GLASS_PANE.defaultBlockState(); }
    private BlockState chiseled() { return (desert() ? Blocks.CHISELED_SANDSTONE : Blocks.CHISELED_STONE_BRICKS).defaultBlockState(); }
    private BlockState lantern(boolean hangs) { return Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, hangs); }
    private static BlockState stair(BlockState s, Direction full, boolean top) { return s.setValue(StairBlock.FACING, full).setValue(StairBlock.HALF, top ? Half.TOP : Half.BOTTOM); }
    private BlockState stoneStair(Direction full, boolean top) { return stair((desert() ? Blocks.SANDSTONE_STAIRS : Blocks.STONE_BRICK_STAIRS).defaultBlockState(), full, top); }
    private BlockState woodStair(Direction full, boolean top) { return stair(role("stairs", Blocks.OAK_STAIRS), full, top); }
    private BlockState roof(Direction full) { return stair(role("roof", Blocks.OAK_STAIRS), full, false); }

    // ---- helpers ----
    private void put(int a, int y, int d, BlockState s) { blocks.put(new BlockPos(a, y, d), s); }
    private void fill(int a0, int a1, int y0, int y1, int d0, int d1, BlockState s) {
        for (int a = a0; a <= a1; a++) for (int d = d0; d <= d1; d++) for (int y = y0; y <= y1; y++) put(a, y, d, s);
    }
    private void walls(int a0, int a1, int y0, int y1, int d0, int d1, BlockState s) {
        for (int a = a0; a <= a1; a++) for (int d = d0; d <= d1; d++) if (a == a0 || a == a1 || d == d0 || d == d1) for (int y = y0; y <= y1; y++) put(a, y, d, s);
    }
    private void door(int a, int y, int d, Direction facing) {
        BlockState s = role("door", Blocks.OAK_DOOR).setValue(DoorBlock.FACING, facing);
        put(a, y, d, s.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        put(a, y + 1, d, s.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }
    /** A bed with its head at {@code a}, the foot one cell to {@code foot}. */
    private void bed(int a, int y, int d, int foot, Block b) {
        BlockState s = b.defaultBlockState().setValue(BedBlock.FACING, foot > 0 ? back : along);
        put(a, y, d, s.setValue(BedBlock.PART, BedPart.HEAD));
        put(a + foot, y, d, s.setValue(BedBlock.PART, BedPart.FOOT));
    }
    /** Five steps from the ground floor (y 2) to the upper one (floor y 6), the first at {@code a}, going to -a. */
    private void steps(int a, int d) {
        for (int i = 0; i < 5; i++) {
            put(a - i, 2 + i, d, woodStair(back, false));
            if (i > 1) put(a - i, 1 + i, d, woodStair(along, true));       // the underside
            for (int y = 3 + i; y <= 6; y++) put(a - i, y, d, AIR);
        }
    }

    // ---- Venice ----
    private void waterDoor() {
        fill(0, 10, BOTTOM, 1, 0, 10, STONE);
        fill(0, 10, 2, 5, 0, 10, AIR);
        // the dock: 5 wide and 6 deep, a ledge at the water's level along one side, a step from it to the floor behind
        fill(3, 7, -2, 0, 0, 5, WATER);
        fill(3, 7, 1, 1, 0, 5, AIR);
        fill(8, 8, 1, 1, 1, 5, AIR);
        put(8, 1, 6, stoneStair(in, false));
        // ground floor, with the water gate: a round arch 5 wide, open to 5 above the water in the middle
        walls(0, 10, 2, 5, 0, 10, STONE);
        fill(3, 7, 2, 5, 0, 0, AIR);
        put(3, 4, 0, stoneStair(back, true)); put(7, 4, 0, stoneStair(along, true));
        put(3, 5, 0, STONE); put(7, 5, 0, STONE);
        put(4, 5, 0, stoneStair(back, true)); put(6, 5, 0, stoneStair(along, true));
        put(1, 4, 0, pane()); put(9, 4, 0, pane());
        put(2, 1, 0, chiseled()); put(8, 1, 0, chiseled());
        // rails: nobody walks into the dock by mistake; the ledge is reached by its step
        for (int d = 1; d <= 5; d++) put(2, 2, d, fence());
        for (int a = 2; a <= 7; a++) put(a, 2, 6, fence());
        // goods on both sides of it
        BlockState hay = Blocks.HAY_BLOCK.defaultBlockState();
        put(1, 2, 1, planks()); put(1, 2, 2, hay); put(1, 3, 2, hay); put(1, 2, 4, planks()); put(1, 2, 5, planks()); put(1, 3, 5, planks());
        put(9, 2, 1, hay); put(9, 2, 2, planks()); put(9, 3, 2, planks()); put(9, 2, 3, hay); put(9, 2, 4, planks()); put(9, 2, 5, hay);
        put(1, 2, 8, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP));
        put(1, 2, 9, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, along));
        put(5, 5, 3, lantern(true)); put(3, 5, 7, lantern(true));
        door(8, 2, 10, in);
        // upper floor
        fill(0, 10, 6, 6, 0, 10, planks());
        walls(0, 10, 6, 6, 0, 10, STONE);
        put(5, 6, 0, chiseled());
        fill(1, 9, 7, 12, 1, 9, AIR);
        walls(0, 10, 7, 9, 0, 10, wall());
        for (int a : new int[]{0, 10}) for (int d : new int[]{0, 10}) for (int y = 7; y <= 9; y++) put(a, y, d, post());
        for (int y = 7; y <= 9; y++) { put(3, y, 0, post()); put(7, y, 0, post()); }
        for (int y = 7; y <= 8; y++) { put(4, y, 0, pane()); put(6, y, 0, pane()); }
        door(5, 7, 0, out);
        for (int a : new int[]{1, 9}) { put(a, 7, 0, pane()); put(a, 8, 0, pane()); }
        for (int a : new int[]{3, 7}) put(a, 8, 10, pane());
        for (int d : new int[]{3, 7}) { put(0, 8, d, pane()); put(10, 8, d, pane()); }
        for (int a = 3; a <= 7; a++) {                                       // the balcony over the gate
            put(a, 6, -1, role("slab", Blocks.OAK_SLAB).setValue(SlabBlock.TYPE, SlabType.TOP));
            put(a, 7, -1, fence());
        }
        put(3, 5, -1, stoneStair(in, true)); put(7, 5, -1, stoneStair(in, true));
        steps(7, 9);
        bed(1, 7, 2, 1, Blocks.WHITE_BED); bed(1, 7, 5, 1, Blocks.WHITE_BED); bed(9, 7, 3, -1, Blocks.WHITE_BED);
        fill(1, 9, 10, 10, 5, 5, log(along.getAxis()));
        put(3, 9, 5, lantern(true)); put(7, 9, 4, AIR);
        // a low hipped roof with a terrace on posts (altana), reached by a ladder
        for (int r = 0; r < 3; r++) for (int a = r; a <= 10 - r; a++) for (int d = r; d <= 10 - r; d++) {
            if (Math.min(Math.min(a, 10 - a), Math.min(d, 10 - d)) != r) continue;
            put(a, 10 + r, d, roof(d == r ? in : d == 10 - r ? out : a == r ? along : back));
        }
        fill(3, 7, 13, 13, 3, 7, planks());
        for (int a : new int[]{3, 7}) for (int d : new int[]{3, 7}) put(a, 14, d, fence());
        fill(3, 7, 15, 15, 3, 7, role("slab", Blocks.OAK_SLAB).setValue(SlabBlock.TYPE, SlabType.TOP));
        for (int a = 3; a <= 7; a++) for (int d = 3; d <= 7; d++) if (a == 3 || a == 7 || d == 3 || d == 7) put(a, 16, d, fence());
        for (int y = 7; y <= 15; y++) {
            put(6, y, 6, post());
            put(5, y, 6, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, back));
        }
        // a chimney that widens at the top
        fill(9, 9, 7, 15, 7, 7, STONE);
        put(8, 15, 7, stoneStair(along, true)); put(10, 15, 7, stoneStair(back, true));
        put(9, 15, 6, stoneStair(in, true)); put(9, 15, 8, stoneStair(out, true));
    }

    // ---- old Paris ----
    private void arcade() {
        fill(0, 8, 2, 5, 0, 9, AIR);
        // two arches on the quay edge; the street behind them keeps its 4 blocks
        for (int a = 0; a <= 8; a += 4) { fill(a, a, 1, 3, 0, 0, STONE); put(a, 4, 0, chiseled()); }
        fill(0, 8, 5, 5, 0, 0, STONE);
        for (int a : new int[]{1, 5}) { put(a, 4, 0, stoneStair(back, true)); put(a + 2, 4, 0, stoneStair(along, true)); }
        // the shop
        fill(0, 8, 0, 1, 5, 9, STONE);
        walls(0, 8, 2, 5, 5, 9, STONE);
        door(4, 2, 5, in);
        for (int a : new int[]{2, 6}) { put(a, 3, 5, pane()); put(a, 4, 5, pane()); }
        put(1, 3, 5, pane()); put(7, 3, 5, pane());
        BlockState job = switch (Math.floorMod(look, 3)) { case 0 -> Blocks.CARTOGRAPHY_TABLE.defaultBlockState(); case 1 -> Blocks.LOOM.defaultBlockState().setValue(LoomBlock.FACING, back);
            default -> Blocks.FLETCHING_TABLE.defaultBlockState(); };
        put(7, 2, 6, job);
        put(1, 2, 6, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, along));
        for (int a : new int[]{2, 6}) put(a, 5, 4, lantern(true));    // against the wall: a wagon rider passes under the floor, 4 high
        put(3, 5, 7, lantern(true));
        // the upper floor stands over the street
        fill(0, 8, 6, 6, 0, 9, planks());
        for (int a = 0; a <= 8; a++) put(a, 6, 0, log(along.getAxis()));
        fill(1, 7, 7, 13, 1, 8, AIR);
        walls(0, 8, 7, 9, 0, 9, wall());
        for (int y = 7; y <= 9; y++) for (int d : new int[]{0, 9}) for (int a = 0; a <= 8; a += 4) put(a, y, d, post());
        for (int d : new int[]{0, 9}) for (int a : new int[]{2, 6}) { put(a, 7, d, pane()); put(a, 8, d, pane()); }
        for (int d : new int[]{3, 6}) { put(0, 8, d, pane()); put(8, 8, d, pane()); }
        steps(6, 8);
        bed(1, 7, 1, 1, Blocks.RED_BED); bed(1, 7, 4, 1, Blocks.RED_BED); bed(7, 7, 2, -1, Blocks.RED_BED);
        fill(1, 7, 10, 10, 5, 5, log(along.getAxis()));
        put(4, 9, 5, lantern(true));
        // a steep roof along the quay, two dormers in it
        for (int d = 0; d <= 9; d++) {
            int y = 10 + Math.min(d, 9 - d);
            for (int a = 0; a <= 8; a++) put(a, y, d, roof(d < 5 ? in : out));
            for (int g = 10; g < y; g++) { put(0, g, d, wall()); put(8, g, d, wall()); }
        }
        for (int a : new int[]{2, 6}) {
            put(a - 1, 11, 1, planks()); put(a + 1, 11, 1, planks()); put(a, 11, 1, pane());
            put(a, 11, 2, AIR);
            put(a - 1, 12, 1, roof(along)); put(a + 1, 12, 1, roof(back)); put(a, 12, 1, planks());
            put(a, 13, 1, role("roof_slab", Blocks.OAK_SLAB)); put(a, 13, 2, role("roof_slab", Blocks.OAK_SLAB));
        }
    }

    // ---- fences, panes and corner stairs take their shape from what stands beside them ----
    private Direction local(int da, int dd) { return da > 0 ? along : da < 0 ? back : dd > 0 ? in : out; }
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private BlockState beside(BlockPos p, Direction dir) {
        for (int[] s : SIDES) if (local(s[0], s[1]) == dir) return blocks.getOrDefault(p.offset(s[0], 0, s[1]), AIR);
        return AIR;
    }

    private static boolean full(BlockState s) {
        Block b = s.getBlock();
        return !s.isAir() && s.getFluidState().isEmpty() && !(b instanceof StairBlock || b instanceof SlabBlock || b instanceof CrossCollisionBlock || b instanceof DoorBlock || b instanceof LanternBlock
                || b instanceof LadderBlock || b instanceof BedBlock || b instanceof ChestBlock);
    }

    private void join() {
        for (Map.Entry<BlockPos, BlockState> e : blocks.entrySet()) {
            BlockState s = e.getValue();
            if (s.getBlock() instanceof CrossCollisionBlock) {
                for (Direction dir : Direction.Plane.HORIZONTAL) {
                    BlockState o = beside(e.getKey(), dir);
                    s = s.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(dir), full(o) || o.getBlock().getClass() == s.getBlock().getClass());
                }
                e.setValue(s);
            } else if (s.getBlock() instanceof StairBlock) e.setValue(s.setValue(StairBlock.SHAPE, shape(e.getKey(), s)));
        }
    }

    /** Vanilla's {@code StairBlock.getStairsShape}, read from this map. */
    private StairsShape shape(BlockPos p, BlockState s) {
        Direction f = s.getValue(StairBlock.FACING);
        BlockState o = beside(p, f);
        if (stairLike(o, s)) {
            Direction g = o.getValue(StairBlock.FACING);
            if (g.getAxis() != f.getAxis() && free(p, s, g.getOpposite())) return g == f.getCounterClockWise() ? StairsShape.OUTER_LEFT : StairsShape.OUTER_RIGHT;
        }
        o = beside(p, f.getOpposite());
        if (stairLike(o, s)) {
            Direction g = o.getValue(StairBlock.FACING);
            if (g.getAxis() != f.getAxis() && free(p, s, g)) return g == f.getCounterClockWise() ? StairsShape.INNER_LEFT : StairsShape.INNER_RIGHT;
        }
        return StairsShape.STRAIGHT;
    }
    private static boolean stairLike(BlockState o, BlockState s) { return o.getBlock() instanceof StairBlock && o.getValue(StairBlock.HALF) == s.getValue(StairBlock.HALF); }
    private boolean free(BlockPos p, BlockState s, Direction d) {
        BlockState o = beside(p, d);
        return !stairLike(o, s) || o.getValue(StairBlock.FACING) != s.getValue(StairBlock.FACING);
    }
}
