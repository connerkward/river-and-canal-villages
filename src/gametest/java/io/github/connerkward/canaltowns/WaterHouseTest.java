package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The waterside houses (MM-595) in a whole canal town: old city, bridges and the houses, painted chunk by chunk as in worldgen. */
@GameTestHolder("tradewind_canal_villages")
@PrefixGameTestTemplate(false)
public class WaterHouseTest {
    record Town(ServerLevel l, Site site, Plan plan, List<WaterHousePiece> houses) {
        WaterHousePiece house(int kind) { return houses.stream().filter(h -> h.kind == kind).findFirst().orElseThrow(); }
        List<Villager> villagers() {
            BlockPos c = site.pos(0, site.waterY, plan.q + 30);
            return l.getEntitiesOfClass(Villager.class, new AABB(c).inflate(80, 40, 80));
        }
    }

    /** Columns (u, rows from the quay) of a hill 40 high where the town comes: over a canal leg, the cross canal, a street and a lot. */
    static final int[][] HILL = {{-24, 30}, {0, 45}, {24, 10}, {0, 21}, {10, 28}};

    static Town town(GameTestHelper t, int dx, String palette, boolean alongX) { return town(t, dx, palette, alongX, false); }

    static Town town(GameTestHelper t, int dx, String palette, boolean alongX, boolean razed) {
        ServerLevel l = t.getLevel();
        ChunkPos c = new ChunkPos(t.absolutePos(BlockPos.ZERO).offset(dx, 0, 600));
        int w = l.getMinBuildHeight() + 14;
        Site site = new Site(alongX, 1, c.getMinBlockX(), c.getMinBlockZ(), w, 14, false);
        int[] bank = new int[Plan.NU / 16];
        Arrays.fill(bank, Integer.MIN_VALUE);
        for (int s = 2; s <= 7; s++) bank[s] = 0;
        Plan plan = Plan.layout(bank, 14);
        List<WaterHouses.Spot> spots = WaterHouses.lay(plan);
        List<StructurePiece> pieces = new ArrayList<>();
        pieces.add(new OldCityPiece(site, plan, palette, "minecraft:village_" + palette));
        for (Plan.BridgeSpot b : plan.bridges) pieces.add(KitBridgePiece.create(l.getStructureManager(), "bridge_canal_7__" + palette, site.pos(b.u(), w, b.v()), b.alongU() ? site.dirU() : site.dirV()));
        List<WaterHousePiece> houses = spots.stream().map(s -> WaterHousePiece.of(site, s, palette, razed)).toList();
        pieces.addAll(houses);
        if (razed) pieces.add(new RuinPiece(CanalTowns.RUIN_PIECE.get(), RuinRules.RUINED, 595L, w, houses.stream().map(WaterHousePiece::walls).toList(), List.of(),
                BoundingBox.encapsulatingBoxes(houses.stream().map(StructurePiece::getBoundingBox).toList()).orElseThrow()));
        BlockPos p0 = site.pos(-56, 0, -20), p1 = site.pos(56, 0, plan.vEnd + 4);
        int x0 = Math.min(p0.getX(), p1.getX()), x1 = Math.max(p0.getX(), p1.getX()), z0 = Math.min(p0.getZ(), p1.getZ()), z1 = Math.max(p0.getZ(), p1.getZ());
        for (int x = x0 >> 4; x <= x1 >> 4; x++) for (int z = z0 >> 4; z <= z1 >> 4; z++) l.setChunkForced(x, z, true);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) for (int y = w - 6; y <= w + 1; y++) {
            boolean river = site.v(x, z) < 0;
            BlockState s = y <= w - 4 ? Blocks.STONE.defaultBlockState() : river ? (y <= w ? Blocks.WATER : Blocks.AIR).defaultBlockState() : (y == w + 1 ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState();
            l.setBlock(m.set(x, y, z), s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        for (int[] h : HILL) for (int y = w + 2; y <= w + 40; y++) l.setBlock(site.pos(h[0], y, plan.q + h[1]), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        var gen = l.getChunkSource().getGenerator();
        for (int x = x0 >> 4; x <= x1 >> 4; x++) for (int z = z0 >> 4; z <= z1 >> 4; z++) {
            ChunkPos cp = new ChunkPos(x, z);
            BoundingBox cb = new BoundingBox(cp.getMinBlockX(), l.getMinBuildHeight(), cp.getMinBlockZ(), cp.getMaxBlockX(), l.getMaxBuildHeight() - 1, cp.getMaxBlockZ());
            for (StructurePiece p : pieces) if (p.getBoundingBox().intersects(cb)) p.postProcess(l, l.structureManager(), gen, l.random, cb, cp, BlockPos.ZERO);
        }
        return new Town(l, site, plan, houses);
    }

    /** One block a line for tools/build-view, u to the right and v away from the viewer. */
    static void dump(Town w, String name, int u0, int u1, int v0, int v1) {
        String dir = System.getProperty("canaltowns.dump", "");
        if (dir.isEmpty()) return;
        StringBuilder b = new StringBuilder();
        for (int u = u0; u <= u1; u++) for (int v = v0; v <= v1; v++) for (int y = w.site.waterY - 1; y <= w.site.waterY + 20; y++) {
            BlockPos p = w.site.pos(u, y, v);
            BlockState s = w.l.getBlockState(p);
            if (s.isAir()) continue;
            String st = net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(s);
            b.append(p.getX() - w.site.ox).append(' ').append(y - w.site.waterY + 1).append(' ').append(p.getZ() - w.site.oz).append(' ').append(st).append('\n');
        }
        try { Files.writeString(Path.of(dir, name + ".txt"), b); } catch (IOException e) { throw new IllegalStateException(e); }
    }

    /** Every boat of the pack that is smaller than a Small Ship rows from the canal through the water gate and out again. */
    @GameTest(template = "plot", timeoutTicks = 200)
    public static void boatsRowInAndOut(GameTestHelper t) {
        Town w = town(t, 0, "plains", true);
        dump(w, "plains", -47, 47, 20, 60);
        List<String> boats = new ArrayList<>(List.of("minecraft:boat", "minecraft:chest_boat"));
        for (String b : List.of("boatload:furnace_boat", "boatload:large_boat")) if (BuiltInRegistries.ENTITY_TYPE.containsKey(ResourceLocation.parse(b))) boats.add(b);
        for (WaterHousePiece h : w.houses) if (h.kind == WaterHouse.WATER_DOOR) for (String b : boats) {
            Entity e = BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse(b)).create(w.l);
            Vec3 out = Vec3.atBottomCenterOf(h.world(5, 0, -3)).add(0, 0.6, 0), in = Vec3.atBottomCenterOf(h.world(5, 0, 3)).add(0, 0.6, 0);
            e.setPos(out);
            t.assertTrue(w.l.noCollision(e), b + " has no room in the canal");
            Vec3 step = in.subtract(out).scale(1 / 40.0);
            for (int i = 0; i < 40; i++) e.move(MoverType.SELF, step);
            t.assertTrue(e.position().distanceTo(in) < 0.2, b + " stopped " + e.position().distanceTo(in) + " short of the dock");
            t.assertTrue(w.l.getFluidState(e.blockPosition()).isSource(), b + " lies on no water");
            for (int i = 0; i < 40; i++) e.move(MoverType.SELF, step.scale(-1));
            t.assertTrue(e.position().distanceTo(out) < 0.2, b + " does not get out again");
            e.discard();
        }
        t.assertTrue(boats.size() >= 2, "no boats");
        System.out.println("[waterhouse] rowed: " + boats);
        t.succeed();
    }

    /** A hill higher than the town is taken away whole; its top does not stay hanging over the canal. */
    @GameTest(template = "plot", batch = "hill", timeoutTicks = 100)
    public static void noHilltopHangsOverTheTown(GameTestHelper t) {
        Town w = town(t, 1200, "plains", true);
        for (int[] c : HILL) for (int y = w.site.waterY + 24; y <= w.site.waterY + 41; y++)
            t.assertTrue(w.l.isEmptyBlock(w.site.pos(c[0], y, w.plan.q + c[1])), "ground left hanging " + (y - w.site.waterY) + " above the water at u " + c[0] + " row " + c[1]);
        t.succeed();
    }

    /** A razed town: roofless walls round a dock that still holds its water, no balcony in the air, nobody home. */
    @GameTest(template = "plot", batch = "razed", timeoutTicks = 100)
    public static void razedTheyAreRoofless(GameTestHelper t) {
        Town w = town(t, 1600, "plains", true, true);
        dump(w, "razed", -47, 47, 20, 60);
        t.runAfterDelay(20, () -> {
            for (WaterHousePiece h : w.houses) {
                int left = 0, high = 0;   // high: solid blocks from the eaves up; the whole roof is over 150, a tall wall stub a few
                for (int a = 0; a < WaterHouses.width(h.kind); a++) for (int d = -1; d < WaterHouses.depth(h.kind); d++) {
                    for (int y = 10; y <= WaterHouse.TOP; y++) if (!w.l.getBlockState(h.world(a, y, d)).getCollisionShape(w.l, h.world(a, y, d)).isEmpty()) high++;
                    if (d < 0) for (int y = 2; y <= 9; y++) t.assertTrue(w.l.getBlockState(h.world(a, y, d)).getCollisionShape(w.l, h.world(a, y, d)).isEmpty(), "a piece of balcony hangs over the canal: " + w.l.getBlockState(h.world(a, y, d)));
                    if (!w.l.isEmptyBlock(h.world(a, 2, d))) left++;
                }
                System.out.println("[waterhouse] razed house " + h.kind + ": " + left + " at floor level, " + high + " from the eaves up");
                t.assertTrue(high <= 20, high + " blocks of roof left on house " + h.kind);
                t.assertTrue(left >= 12, "hardly a wall left of house " + h.kind + ": " + left);
                if (h.kind == WaterHouse.WATER_DOOR) for (int a = 0; a <= 10; a++) for (int d = 6; d <= 10; d++)
                    t.assertTrue(!w.l.isEmptyBlock(h.world(a, 0, d)) && w.l.getFluidState(h.world(a, 0, d)).isEmpty(), "the ground floor broke open to the canal at " + a + "," + d);
            }
            t.assertTrue(w.villagers().isEmpty(), "somebody lives in a ruin");
            t.succeed();
        });
    }

    /** People live in them: one in each house, all of them reach bed and work on foot, and nobody ends up in the dock. */
    @GameTest(template = "plot", batch = "live", timeoutTicks = 3000)
    public static void villagersLiveInThemDry(GameTestHelper t) {
        Town w = town(t, 400, "taiga", false);
        dump(w, "taiga", -47, 47, 20, 60);
        w.l.setDayTime(3000);
        int[] wet = {0};
        t.startSequence()
                .thenExecuteAfter(20, () -> {                                        // the forced chunks show their entities by now
                    for (WaterHousePiece h : w.houses) t.assertTrue(w.villagers().stream().anyMatch(v -> h.getBoundingBox().inflatedBy(3).isInside(v.blockPosition())),
                            "nobody lives in house " + h.kind + " at " + h.at + "; villagers at " + w.villagers().stream().map(v -> v.blockPosition().toShortString()).toList());
                    for (Villager v : w.villagers()) v.setInvulnerable(true);
                    for (WaterHousePiece h : w.houses) {
                        Villager v = EntityType.VILLAGER.spawn(w.l, h.kind == WaterHouse.WATER_DOOR ? h.world(5, 2, 13) : h.world(4, 2, 2), MobSpawnType.EVENT);   // on the street
                        v.setOnGround(true);
                        for (BlockPos to : h.kind == WaterHouse.WATER_DOOR ? new BlockPos[] {h.world(2, 2, 8), h.world(3, 7, 2), h.world(8, 1, 3)} : new BlockPos[] {h.world(6, 2, 6), h.world(3, 7, 2)}) {
                            var path = v.getNavigation().createPath(to, 1);
                            t.assertTrue(path != null && path.canReach(), "house " + h.kind + ": no way on foot from the street to " + to.subtract(h.at));
                        }
                        v.discard();
                    }
                })
                .thenExecuteFor(1800, () -> { for (Villager v : w.villagers()) if (v.isInWater()) wet[0]++; })
                .thenExecute(() -> {
                    t.assertTrue(wet[0] == 0, "villagers were in the water for " + wet[0] + " ticks");
                    long jobs = w.villagers().stream().filter(v -> v.getVillagerData().getProfession() != net.minecraft.world.entity.npc.VillagerProfession.NONE).count();
                    t.assertTrue(jobs >= 4, "only " + jobs + " took up work");
                })
                .thenSucceed();
    }

    /** Whoever does fall into the dock gets out by the ledge. */
    @GameTest(template = "plot", batch = "swim", timeoutTicks = 1500)
    public static void aSwimmerGetsOutOfTheDock(GameTestHelper t) {
        Town w = town(t, 800, "desert", true);
        dump(w, "desert", -47, 47, 20, 60);
        w.l.setDayTime(3000);
        w.villagers().forEach(Entity::discard);
        WaterHousePiece h = w.house(WaterHouse.WATER_DOOR);
        Villager v = EntityType.VILLAGER.spawn(w.l, h.world(5, 0, 2), MobSpawnType.EVENT);
        t.startSequence()
                .thenWaitUntil(() -> t.assertTrue(v.isInWater(), "not in the dock"))
                .thenWaitUntil(() -> { t.assertTrue(v.isAlive(), "drowned"); t.assertTrue(!v.isInWater() && v.onGround(), "still swimming at " + v.blockPosition().subtract(h.at)); })
                .thenSucceed();
    }
}
