package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.Site;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.TerrainAdjustment;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.neoforged.neoforge.common.world.PieceBeardifierModifier;

/** One {@link WaterHouse} of a canal town, placed after the old city it stands on, with one villager living in it.
 * A razed town gives its ruin pass {@link #walls} only: this piece's own box goes down to the canal bed, and razing that would open the ground floor to the water. */
public final class WaterHousePiece extends StructurePiece implements PieceBeardifierModifier, io.github.connerkward.tradewindlib.AddonPiece {
    private static final ResourceKey<net.minecraft.world.level.storage.loot.LootTable> LOOT =
            ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.withDefaultNamespace("chests/village/village_fisher"));
    final int kind;
    final BlockPos at;                 // the a 0, d 0 column at the water's block
    final Direction in, along;
    final String palette;
    /** A razed town: no villager, no balcony. */
    final boolean empty;
    private WaterHouse house;

    WaterHousePiece(int kind, BlockPos at, Direction in, Direction along, String palette, boolean empty) {
        super(CanalTowns.WATER_HOUSE.get(), 0, box(kind, at, in, along));
        this.kind = kind; this.at = at; this.in = in; this.along = along; this.palette = palette; this.empty = empty;
    }

    static WaterHousePiece of(Site site, WaterHouses.Spot s, String palette, boolean empty) {
        return new WaterHousePiece(s.kind(), site.pos(s.u(), site.waterY, s.v()), dir(site, s.du(), s.dv()), dir(site, s.au(), s.av()), palette, empty);
    }

    private static Direction dir(Site site, int u, int v) {
        Direction d = u != 0 ? site.dirU() : site.dirV();
        return u + v > 0 ? d : d.getOpposite();
    }

    private static BoundingBox box(int kind, BlockPos at, Direction in, Direction along) {
        BlockPos p = at.relative(in, kind == WaterHouse.WATER_DOOR ? -WaterHouse.BALCONY : 0).above(WaterHouse.BOTTOM);
        return BoundingBox.fromCorners(p, at.relative(in, WaterHouses.depth(kind) - 1).relative(along, WaterHouses.width(kind) - 1).above(WaterHouse.TOP));
    }

    /** The walls above the paving: what a razed town ruins (its balcony is not built at all, see {@link #postProcess}). */
    BoundingBox walls() {
        return BoundingBox.fromCorners(at.above(2), at.relative(in, WaterHouses.depth(kind) - 1).relative(along, WaterHouses.width(kind) - 1).above(WaterHouse.TOP));
    }

    public WaterHousePiece(StructurePieceSerializationContext ctx, CompoundTag t) {
        super(CanalTowns.WATER_HOUSE.get(), t);
        kind = t.getInt("kind"); at = new BlockPos(t.getInt("x"), t.getInt("y"), t.getInt("z"));
        in = Direction.from2DDataValue(t.getInt("in")); along = Direction.from2DDataValue(t.getInt("along"));
        palette = t.getString("palette"); empty = t.getBoolean("empty");
    }

    @Override protected void addAdditionalSaveData(StructurePieceSerializationContext ctx, CompoundTag t) {
        t.putInt("kind", kind); t.putInt("x", at.getX()); t.putInt("y", at.getY()); t.putInt("z", at.getZ());
        t.putInt("in", in.get2DDataValue()); t.putInt("along", along.get2DDataValue());
        t.putString("palette", palette); t.putBoolean("empty", empty);
    }

    BlockPos world(int a, int y, int d) { return at.relative(along, a).relative(in, d).above(y); }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager sm, ChunkGenerator gen, RandomSource random, BoundingBox cb, ChunkPos chunk, BlockPos pivot) {
        if (house == null) house = WaterHouse.of(kind, palette, in, along, at.getX() * 31 + at.getZ());
        house.blocks.forEach((p, s) -> {
            BlockPos w = world(p.getX(), p.getY(), p.getZ());
            if (!cb.isInside(w) || empty && p.getZ() < 0) return;   // razed: the balcony fell long ago
            BlockState b = s.is(Blocks.STONE_BRICKS) ? OldCityPiece.oldStone(palette, at.getY(), w.getX(), w.getY(), w.getZ()) : s;
            level.setBlock(w, b, Block.UPDATE_CLIENTS);
            if (!b.getFluidState().isEmpty()) level.scheduleTick(w, b.getFluidState().getType(), 0);
            if (b.is(Blocks.CHEST) && level.getBlockEntity(w) instanceof RandomizableContainerBlockEntity c) c.setLootTable(LOOT, random.nextLong());
        });
        BlockPos home = kind == WaterHouse.WATER_DOOR ? world(5, 2, 7) : world(4, 2, 6);
        if (empty || !cb.isInside(home)) return;
        Villager v = EntityType.VILLAGER.create(level.getLevel());
        if (v == null) return;
        v.moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 0, 0);
        v.setPersistenceRequired();
        v.finalizeSpawn(level, level.getCurrentDifficultyAt(home), MobSpawnType.STRUCTURE, null);
        v.setVillagerData(v.getVillagerData().setType(VillagerType.byBiome(level.getBiome(home))));
        level.addFreshEntityWithPassengers(v);
    }

    // stands on the old city's platform: no beard of its own
    @Override public BoundingBox getBeardifierBox() { return getBoundingBox(); }
    @Override public TerrainAdjustment getTerrainAdjustment() { return TerrainAdjustment.NONE; }
    @Override public int getGroundLevelDelta() { return 0; }
}
