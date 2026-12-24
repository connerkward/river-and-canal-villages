package io.github.connerkward.canaltowns;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.fml.ModList;

import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Hooks a generated town into the network, the way the road bridge does: when its start chunk loads,
 * queue it; on the server tick, once per town (persisted), register the VILLAGE node with Caravan Roads, adopt its
 * own quays/piers as its port with ports-mod (no ports-mod dock is built in it; ports-mod's adopted-docks pass skips
 * any structure id containing "canal"), and place Contracts and Crates contract boards. All calls are reflective soft
 * dependencies. Nothing here searches for structures or replays starts: the start comes from the loaded chunk.
 */
public final class Integration {
    private static final ResourceKey<Structure> TOWN = ResourceKey.create(Registries.STRUCTURE, CanalTowns.id("canal_town"));
    private static final Deque<Pending> QUEUE = new ArrayDeque<>();
    private static final Set<Long> QUEUED = new HashSet<>();

    record Pending(long chunk, BlockPos centre, List<BlockPos> berths, BlockPos roadBoard, BlockPos waterBoard, boolean coastal, String id) {
        Pending(long chunk, BlockPos centre, List<BlockPos> berths, BlockPos roadBoard, BlockPos waterBoard, boolean coastal) {
            this(chunk, centre, berths, roadBoard, waterBoard, coastal, TOWN.location().toString());
        }
    }

    /** A hand-placed village start of any id (/canaltowns place): road node only; board beside the centre. */
    static void queueVillage(ServerLevel level, net.minecraft.world.level.ChunkPos cp, String id, BlockPos centre) {
        // persist it, keyed by the CENTRE's chunk: the hookup needs the centre loaded, and a hand-placed start of a
        // vanilla/other id is otherwise invisible to the chunk-load re-queue (which only knows canal_town)
        Done done = done(level);
        done.placed.put(new net.minecraft.world.level.ChunkPos(centre).toLong(), new Placed(cp.toLong(), id, centre));
        done.setDirty();
        synchronized (QUEUE) {
            if (QUEUED.add(cp.toLong())) QUEUE.add(new Pending(cp.toLong(), centre, List.of(), null, null, false, id));
        }
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load e) {
        if (!(e.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD) return;
        if (!(e.getChunk() instanceof LevelChunk chunk)) return;
        queue(level, chunk);
        Done done = DONE;
        Placed pl = done == null ? null : done.placed.get(chunk.getPos().toLong());
        if (pl != null && !done.chunks.contains(pl.chunk())) {
            synchronized (QUEUE) {
                if (QUEUED.add(pl.chunk())) QUEUE.add(new Pending(pl.chunk(), pl.centre(), List.of(), null, null, false, pl.id()));
            }
        }
    }

    /** Queue the canal town whose start lives in this chunk (chunk load, or /canaltowns place). */
    static void queue(ServerLevel level, LevelChunk chunk) {
        for (Map.Entry<Structure, StructureStart> en : chunk.getAllStarts().entrySet()) {
            StructureStart start = en.getValue();
            if (!start.isValid() || !start.getChunkPos().equals(chunk.getPos())) continue;
            var key = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getResourceKey(en.getKey());
            if (key.isEmpty() || !key.get().equals(TOWN)) continue;
            for (StructurePiece p : start.getPieces()) {
                if (!(p instanceof OldCityPiece city)) continue;
                long c = chunk.getPos().toLong();
                synchronized (QUEUE) {
                    if (QUEUED.add(c)) QUEUE.add(new Pending(c, city.centre(), city.berths(), city.roadBoard(), city.waterBoard(), city.coastal()));
                }
            }
        }
    }

    private static int tick;

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post e) {
        if (++tick % 40 != 0) return;
        ServerLevel level = e.getServer().overworld();
        Done done = done(level);
        for (int i = 0; i < 4; i++) {
            Pending p;
            synchronized (QUEUE) { p = QUEUE.poll(); }
            if (p == null) return;
            if (done.chunks.contains(p.chunk())) continue;
            // not loaded any more (pregen, a passing chunk load): forget it; the start chunk's next load queues it again
            if (!level.isLoaded(p.centre())) { synchronized (QUEUE) { QUEUED.remove(p.chunk()); } continue; }
            // a board's own ground may still be ungenerated: setting a block there would hold the server thread until it is (MM-383, minutes on a first start). Asked again in 2 s.
            if (!ready(level, p.roadBoard()) || !ready(level, p.waterBoard())) { synchronized (QUEUE) { QUEUE.add(p); } continue; }
            hook(level, p);
            done.chunks.add(p.chunk());
            done.setDirty();
        }
    }

    /** The block and those beside it are in chunks that exist in memory (or there is no such board). Not {@code hasChunksAt}: that is true as soon as a chunk is asked for, and setting a block then waits for it (259 s, MM-383). */
    private static boolean ready(ServerLevel level, BlockPos pos) { 
        if (pos == null) return true;
        for (int x = pos.getX() - 1 >> 4; x <= pos.getX() + 1 >> 4; x++) for (int z = pos.getZ() - 1 >> 4; z <= pos.getZ() + 1 >> 4; z++) if (level.getChunkSource().getChunkNow(x, z) == null) return false;
        return true;
    }

    private static void hook(ServerLevel level, Pending p) {
        String id = p.id();
        String node = "cr:" + p.chunk();
        try {
            Object endpoints = call("dev.connerward.caravanroads.api.CaravanCore", "endpoints", null, level);
            if (endpoints != null) {
                Method reg = endpoints.getClass().getMethod("registerVillage", ServerLevel.class, long.class, BlockPos.class, String.class, String.class);
                reg.setAccessible(true);
                Object n = reg.invoke(endpoints, level, p.chunk(), p.centre(), id, CanalTowns.MODID);
                if (n instanceof String s && !s.isEmpty()) node = s;
            }
        } catch (ReflectiveOperationException | RuntimeException ex) {
            CanalTowns.LOG.warn("[canaltowns] caravan roads registerVillage failed: {}", ex.toString());
        }
        boolean port = false;
        if (CanalTowns.ADOPT_PORTS.get() && !p.berths().isEmpty() && ModList.get().isLoaded("tradewind_harbor_villages")) {
            try {
                Class<?> api = Class.forName("io.github.connerkward.ports.PortsApi");
                Object ok = api.getMethod("adoptPort", ServerLevel.class, long.class, String.class, BlockPos.class, List.class, int.class)
                        .invoke(null, level, p.chunk(), id, p.centre(), new ArrayList<>(p.berths()), p.coastal() ? 3 : 2);
                port = Boolean.TRUE.equals(ok);
            } catch (ReflectiveOperationException | RuntimeException ex) {
                CanalTowns.LOG.warn("[canaltowns] ports adoptPort failed: {}", ex.toString());
            }
        }
        if (CanalTowns.PLACE_BOARDS.get()) {
            if (p.roadBoard() != null) board(level, p.roadBoard(), node, "ROAD");
            if (port) board(level, p.waterBoard(), node, "WATER");
        }
        CanalTowns.LOG.info("[canaltowns] town {} at {}: node {}, port {} ({} berths, coastal {})", p.chunk(), p.centre().toShortString(),
                node, port, p.berths().size(), p.coastal());
    }

    private static void board(ServerLevel level, BlockPos pos, String node, String kind) {
        try {
            // Contracts and Crates (tradewind_contracts): ContractsApi.boards().place(level, pos, node, RouteKind, label)
            Class<?> api = Class.forName("io.github.connerkward.contracts.api.ContractsApi");
            Class<?> boardsType = Class.forName("io.github.connerkward.contracts.api.ContractsApi$Boards");
            Class<?> rk = Class.forName("io.github.connerkward.contracts.route.RouteKind");
            @SuppressWarnings({"unchecked", "rawtypes"})
            Object kindValue = Enum.valueOf((Class<Enum>) rk, kind);
            Object boards = api.getMethod("boards").invoke(null);
            boardsType.getMethod("place", ServerLevel.class, BlockPos.class, String.class, rk, String.class)
                    .invoke(boards, level, pos, node, kindValue, "");
        } catch (ClassNotFoundException ignored) {
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            CanalTowns.LOG.warn("[canaltowns] contract board failed: {}", ex.toString());
        }
    }

    private static Object call(String cls, String method, Object self, Object... args) throws ReflectiveOperationException {
        Class<?> c;
        try { c = Class.forName(cls); } catch (ClassNotFoundException e) { return null; }
        for (Method m : c.getMethods()) if (m.getName().equals(method) && m.getParameterCount() == args.length) return m.invoke(self, args);
        return null;
    }

    private static volatile Done DONE;

    static Done done(ServerLevel level) {
        Done d = CanalTowns.savedData(level, new SavedData.Factory<>(Done::new, Done::load), "tradewind_watersidetowns_done", "canaltowns_done");
        DONE = d;
        return d;
    }

    record Placed(long chunk, String id, BlockPos centre) {}

    /** Towns already hooked (by start chunk), and hand-placed non-canal starts awaiting hookup (by centre chunk). */
    static final class Done extends SavedData {
        final Set<Long> chunks = new HashSet<>();
        final Map<Long, Placed> placed = new java.util.concurrent.ConcurrentHashMap<>();
        static Done load(CompoundTag t, HolderLookup.Provider p) {
            Done d = new Done();
            for (long l : t.getLongArray("chunks")) d.chunks.add(l);
            for (net.minecraft.nbt.Tag x : t.getList("placed", 10)) {
                CompoundTag c = (CompoundTag) x;
                BlockPos centre = BlockPos.of(c.getLong("centre"));
                d.placed.put(new net.minecraft.world.level.ChunkPos(centre).toLong(), new Placed(c.getLong("chunk"), c.getString("id"), centre));
            }
            return d;
        }
        @Override public CompoundTag save(CompoundTag t, HolderLookup.Provider p) {
            t.put("chunks", new LongArrayTag(chunks.stream().mapToLong(Long::longValue).toArray()));
            net.minecraft.nbt.ListTag l = new net.minecraft.nbt.ListTag();
            for (Placed pl : placed.values()) {
                CompoundTag c = new CompoundTag();
                c.putLong("chunk", pl.chunk()); c.putString("id", pl.id()); c.putLong("centre", pl.centre().asLong());
                l.add(c);
            }
            t.put("placed", l);
            return t;
        }
    }

    @SuppressWarnings("unused") private static ResourceLocation unused() { return null; }
}
