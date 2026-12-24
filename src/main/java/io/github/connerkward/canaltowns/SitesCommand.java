package io.github.connerkward.canaltowns;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * {@code /canaltowns sites <radiusBlocks>} (op 2): predicts canal-town starts in the villages grid around the caller by
 * running the town's own findGenerationPoint (chance roll + noise-only site test) on a background thread; prints and
 * logs each hit. Test-world tool, no chunk loads, nothing on the server thread but the reply.
 */
public final class SitesCommand {
    private static final AtomicBoolean RUNNING = new AtomicBoolean();

    @SubscribeEvent
    public static void register(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("canaltowns").requires(s -> s.hasPermission(2))
                .then(Commands.literal("sites").then(Commands.argument("radius", IntegerArgumentType.integer(256, 20000))
                        .executes(c -> run(c, "canal_town"))))
                // MM-D634: real-chance census of every start attempt of one structure set (flags and chances as configured, no forcing)
                .then(Commands.literal("count").then(Commands.argument("set", net.minecraft.commands.arguments.ResourceLocationArgument.id())
                        .then(Commands.argument("radius", IntegerArgumentType.integer(256, 20000)).executes(SitesCommand::count))))
                .then(Commands.literal("hills").then(Commands.argument("radius", IntegerArgumentType.integer(256, 20000))
                        .executes(c -> run(c, "windmill_hill"))))
                .then(Commands.literal("gorges").then(Commands.argument("radius", IntegerArgumentType.integer(256, 20000))
                        .executes(c -> run(c, "illager_gorge_bridge"))))
                .then(Commands.literal("place").then(Commands.literal("rugged").then(Commands.argument("type", com.mojang.brigadier.arguments.StringArgumentType.word())
                        .suggests((c, b) -> net.minecraft.commands.SharedSuggestionProvider.suggest(List.of("gorge", "waterfall", "cliff", "terrace", "gorge_illager_razed"), b))
                        .executes(c -> {
                            String t = com.mojang.brigadier.arguments.StringArgumentType.getString(c, "type");
                            var cp = new ChunkPos(BlockPos.containing(c.getSource().getPosition()));
                            return place(c, CanalTowns.hid("rugged_" + t), cp, null, null);
                        })))
                        .then(Commands.argument("structure", net.minecraft.commands.arguments.ResourceLocationArgument.id())
                        .then(Commands.argument("chunkX", IntegerArgumentType.integer()).then(Commands.argument("chunkZ", IntegerArgumentType.integer())
                                .executes(SitesCommand::place)))))
                // mills only, beside the village whose start is in this chunk (a natural third-party or vanilla village)
                .then(Commands.literal("mills").then(Commands.argument("chunkX", IntegerArgumentType.integer()).then(Commands.argument("chunkZ", IntegerArgumentType.integer())
                        .executes(SitesCommand::mills))))
                // re-hook an already-placed start (road node + board) without re-placing it: id, start chunk, centre
                .then(Commands.literal("hook").then(Commands.argument("structure", net.minecraft.commands.arguments.ResourceLocationArgument.id())
                        .then(Commands.argument("chunkX", IntegerArgumentType.integer()).then(Commands.argument("chunkZ", IntegerArgumentType.integer())
                        .then(Commands.argument("centre", net.minecraft.commands.arguments.coordinates.BlockPosArgument.blockPos())
                                .executes(c -> {
                                    var id = net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "structure");
                                    var cp = new net.minecraft.world.level.ChunkPos(IntegerArgumentType.getInteger(c, "chunkX"), IntegerArgumentType.getInteger(c, "chunkZ"));
                                    var centre = net.minecraft.commands.arguments.coordinates.BlockPosArgument.getBlockPos(c, "centre");
                                    Integration.queueVillage(c.getSource().getLevel(), cp, id.toString(), centre);
                                    c.getSource().sendSuccess(() -> Component.literal("queued hookup " + id + " " + cp + " centre " + centre.toShortString()), true);
                                    return 1;
                                })))))));
    }

    private static int run(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> c, String structure) {
        ServerLevel level = c.getSource().getLevel();
        BlockPos at = BlockPos.containing(c.getSource().getPosition());
        int r = IntegerArgumentType.getInteger(c, "radius");
        if (!RUNNING.compareAndSet(false, true)) { c.getSource().sendFailure(Component.literal("already running")); return 0; }
        var src = c.getSource();
        Thread t = new Thread(() -> {
            CanalTowns.FORCE.set(true);
            try (var forced = io.github.connerkward.tradewindlib.TradewindLib.forcePlacement()) { scan(level, at, r, structure, msg -> level.getServer().execute(() -> src.sendSystemMessage(Component.literal(msg)))); }
            finally { RUNNING.set(false); }
        }, "canaltowns-sites");
        t.setDaemon(true); t.start();
        return 1;
    }

    /**
     * {@code /canaltowns count <structure_set> <radius>}: walks every cell of a random_spread structure set within radius of the caller and, per cell,
     * does what vanilla does (weighted pick, retry the rest when a start is invalid), under the configured flags and chances (nothing forced).
     * Counts start ATTEMPTS that find a site after the set's own exclusion zone; the major-structure spacing veto and keep areas are applied later in real
     * generation and are not counted here. Deterministic per seed, so before/after runs compare cell by cell.
     */
    private static int count(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> c) {
        ServerLevel level = c.getSource().getLevel();
        BlockPos at = BlockPos.containing(c.getSource().getPosition());
        int r = IntegerArgumentType.getInteger(c, "radius");
        ResourceLocation setId = net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "set");
        if (!RUNNING.compareAndSet(false, true)) { c.getSource().sendFailure(Component.literal("already running")); return 0; }
        var src = c.getSource();
        Thread t = new Thread(() -> {
            try {
                var access = level.registryAccess();
                StructureSet set = access.registryOrThrow(Registries.STRUCTURE_SET).get(setId);
                if (set == null || !(set.placement() instanceof RandomSpreadStructurePlacement rs)) { level.getServer().execute(() -> src.sendSystemMessage(Component.literal("no random_spread set " + setId))); return; }
                var gen = level.getChunkSource().getGenerator();
                long seed = level.getSeed();
                int spacing = rs.spacing() * 16, cells = 0, excluded = 0;
                java.util.Map<String, Integer> won = new java.util.TreeMap<>();
                long t0 = System.currentTimeMillis();
                var structReg = access.registryOrThrow(Registries.STRUCTURE);
                for (int gx = Math.floorDiv(at.getX() - r, spacing); gx <= Math.floorDiv(at.getX() + r, spacing); gx++)
                    for (int gz = Math.floorDiv(at.getZ() - r, spacing); gz <= Math.floorDiv(at.getZ() + r, spacing); gz++) {
                        ChunkPos cp = rs.getPotentialStructureChunk(seed, gx * rs.spacing(), gz * rs.spacing());
                        cells++;
                        if (!rs.isStructureChunk(level.getChunkSource().getGeneratorState(), cp.x, cp.z)) { excluded++; continue; }   // frequency / exclusion_zone of the set
                        var list = new java.util.ArrayList<>(set.structures());
                        var rnd = new net.minecraft.world.level.levelgen.WorldgenRandom(new net.minecraft.world.level.levelgen.LegacyRandomSource(0L));
                        rnd.setLargeFeatureSeed(seed, cp.x, cp.z);
                        int total = 0;
                        for (var e : list) total += e.weight();
                        while (!list.isEmpty()) {
                            int j = rnd.nextInt(total), k = 0;
                            for (var e : list) { j -= e.weight(); if (j < 0) break; k++; }
                            var chosen = list.get(k);
                            Structure st = chosen.structure().value();
                            var start = st.generate(access, gen, gen.getBiomeSource(), level.getChunkSource().randomState(), level.getStructureManager(), seed, cp, 0, level, st.biomes()::contains);
                            if (start.isValid()) {
                                var key = structReg.getKey(st);
                                won.merge(key == null ? "?" : key.toString(), 1, Integer::sum);
                                break;
                            }
                            total -= chosen.weight();
                            list.remove(k);
                        }
                    }
                String m = "count " + setId + ": " + won + " of " + cells + " cells (" + excluded + " lost to the set's exclusion zone) within " + r + " of " + at.toShortString() + " (" + (System.currentTimeMillis() - t0) / 1000 + " s)";
                CanalTowns.LOG.info("[canaltowns] {}", m);
                level.getServer().execute(() -> src.sendSystemMessage(Component.literal(m)));
            } finally { RUNNING.set(false); }
        }, "canaltowns-count");
        t.setDaemon(true); t.start();
        return 1;
    }

    static void scan(ServerLevel level, BlockPos at, int r, String structure, java.util.function.Consumer<String> out) {
        var access = level.registryAccess();
        String setPath = switch (structure) {
            case "ancient_gorge_bridge" -> "ancient_gorge_bridges";
            case "illager_gorge_bridge" -> "illager_gorge_bridges";
            default -> "villages";
        };
        StructureSet set = access.registryOrThrow(Registries.STRUCTURE_SET).get(
                setPath.equals("villages") ? ResourceLocation.withDefaultNamespace(setPath) : CanalTowns.id(setPath));
        Structure town = access.registryOrThrow(Registries.STRUCTURE).get(CanalTowns.id(structure));
        if (set == null || town == null || !(set.placement() instanceof RandomSpreadStructurePlacement rs)) { out.accept("no villages set / " + structure); return; }
        var gen = level.getChunkSource().getGenerator();
        long seed = level.getSeed();
        int spacing = rs.spacing() * 16;
        int cells = 0, hits = 0;
        long t0 = System.currentTimeMillis();
        for (int gx = Math.floorDiv(at.getX() - r, spacing); gx <= Math.floorDiv(at.getX() + r, spacing); gx++)
            for (int gz = Math.floorDiv(at.getZ() - r, spacing); gz <= Math.floorDiv(at.getZ() + r, spacing); gz++) {
                ChunkPos cp = rs.getPotentialStructureChunk(seed, gx * rs.spacing(), gz * rs.spacing());
                cells++;
                long tb = System.nanoTime();
                var st = town.generate(access, gen, gen.getBiomeSource(), level.getChunkSource().randomState(),
                        level.getStructureManager(), seed, cp, 0, level, town.biomes()::contains);
                if (!st.isValid()) continue;
                hits++;
                String m = structure + " site: chunk " + cp + " box " + st.getBoundingBox() + ", " + st.getPieces().size()
                        + " pieces, built in " + (System.nanoTime() - tb) / 1_000_000 + " ms";
                CanalTowns.LOG.info("[canaltowns] {}", m);
                out.accept(m);
            }
        String m = structure + " sites: " + hits + " of " + cells + " village grid cells within " + r + " (" + (System.currentTimeMillis() - t0) + " ms)";
        CanalTowns.LOG.info("[canaltowns] {}", m);
        out.accept(m);
    }

    /**
     * {@code /canaltowns place <canal_town|windmill_hill> <chunkX> <chunkZ>} (op 2): hand placement into an existing,
     * already generated world. The start is computed off the server thread (flags and chance ignored), then on the
     * server thread its pieces are placed chunk by chunk (as vanilla /place structure does), the start is stored in its
     * chunk with references in every chunk of its box (so #village lookups, raids and Country Roads see a real start),
     * and the town is queued for Integration (roads, port, boards). Every chunk of the box must already be generated.
     */
    private static boolean isMillHill(ServerLevel level, Structure s) {
        var k = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getKey(s);
        return k != null && k.equals(CanalTowns.id("windmill_hill"));
    }

    private static int mills(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> c) {
        ServerLevel level = c.getSource().getLevel();
        ChunkPos cp = new ChunkPos(IntegerArgumentType.getInteger(c, "chunkX"), IntegerArgumentType.getInteger(c, "chunkZ"));
        List<net.minecraft.world.level.levelgen.structure.BoundingBox> boxes = new java.util.ArrayList<>();
        String village = null;
        for (var en : level.getChunk(cp.x, cp.z).getAllStarts().entrySet()) {
            if (!en.getValue().isValid() || isMillHill(level, en.getKey())) continue;
            var key = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getKey(en.getKey());
            if (key == null || !level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(
                    net.minecraft.resources.ResourceKey.create(Registries.STRUCTURE, key)).is(net.minecraft.tags.StructureTags.VILLAGE)) continue;
            village = key.toString();
            for (var p : en.getValue().getPieces()) boxes.add(p.getBoundingBox());
        }
        if (village == null) { c.getSource().sendFailure(Component.literal("no village start in chunk " + cp)); return 0; }
        CanalTowns.LOG.info("[canaltowns] mills: beside {} at {} ({} pieces)", village, cp, boxes.size());
        return place(c, CanalTowns.id("windmill_hill"), cp, boxes, village);
    }

    private static int place(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> c) {
        ChunkPos cp0 = new ChunkPos(IntegerArgumentType.getInteger(c, "chunkX"), IntegerArgumentType.getInteger(c, "chunkZ"));
        return place(c, net.minecraft.commands.arguments.ResourceLocationArgument.getId(c, "structure"), cp0, null, null);
    }

    private static int place(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> c, ResourceLocation rl,
                             ChunkPos cp, List<net.minecraft.world.level.levelgen.structure.BoundingBox> millsBeside, String besideId) {
        ServerLevel level = c.getSource().getLevel();
        var access = level.registryAccess();
        var reg = access.registryOrThrow(Registries.STRUCTURE);
        if (!reg.containsKey(rl) && rl.getNamespace().equals("minecraft")) rl = rl.getPath().startsWith("rugged_") ? CanalTowns.hid(rl.getPath()) : CanalTowns.id(rl.getPath());   // "canal_town" -> tradewind_canal_villages:
        final ResourceLocation rlf = rl;
        Structure st = reg.get(rl);
        String name = rl.toString();
        if (st == null) { c.getSource().sendFailure(Component.literal("unknown structure " + name)); return 0; }
        var src = c.getSource();
        java.util.function.Consumer<String> say = m -> { CanalTowns.LOG.info("[canaltowns] place {}", m); src.sendSystemMessage(Component.literal(m)); };
        Thread t = new Thread(() -> {
            CanalTowns.FORCE.set(true);
            io.github.connerkward.tradewindlib.TradewindLib.forcePlacement();   // thread ends after this run; Cliff reads TradewindLib.forcedPlacement()
            CanalTowns.MILLS_BESIDE.set(millsBeside);
            CanalTowns.MILLS_BESIDE_ID.set(besideId);
            var gen = level.getChunkSource().getGenerator();
            long t0 = System.currentTimeMillis();
            net.minecraft.world.level.levelgen.structure.StructureStart start;
            try {
                start = st.generate(access, gen, gen.getBiomeSource(), level.getChunkSource().randomState(),
                        level.getStructureManager(), level.getSeed(), cp, 0, level, b -> true);
            } catch (RuntimeException ex) {
                level.getServer().execute(() -> say.accept(name + " " + cp + ": layout failed " + ex));
                return;
            }
            long ms = System.currentTimeMillis() - t0;
            level.getServer().execute(() -> {
                if (!start.isValid()) { say.accept(name + " " + cp + ": no site here (" + ms + " ms)"); return; }
                var box = start.getBoundingBox();
                int cx0 = box.minX() >> 4, cx1 = box.maxX() >> 4, cz0 = box.minZ() >> 4, cz1 = box.maxZ() >> 4;
                for (int x = cx0; x <= cx1; x++) for (int z = cz0; z <= cz1; z++)
                    if (level.getChunk(x, z, net.minecraft.world.level.chunk.status.ChunkStatus.EMPTY, true).getPersistedStatus() != net.minecraft.world.level.chunk.status.ChunkStatus.FULL) {
                        say.accept(name + " " + cp + ": chunk " + x + "," + z + " not generated yet; box " + box); return;
                    }
                var rnd = net.minecraft.util.RandomSource.create(level.getSeed() ^ cp.toLong());
                for (int x = cx0; x <= cx1; x++) for (int z = cz0; z <= cz1; z++) {
                    ChunkPos p = new ChunkPos(x, z);
                    var ch = level.getChunk(x, z);
                    start.placeInChunk(level, level.structureManager(), gen, rnd,
                            new net.minecraft.world.level.levelgen.structure.BoundingBox(p.getMinBlockX(), level.getMinBuildHeight(), p.getMinBlockZ(),
                                    p.getMaxBlockX(), level.getMaxBuildHeight() - 1, p.getMaxBlockZ()), p);
                    ch.addReferenceForStructure(st, cp.toLong());
                    ch.setUnsaved(true);
                }
                var home = level.getChunk(cp.x, cp.z);
                home.setStartForStructure(st, start);
                home.setUnsaved(true);
                if (rlf.getNamespace().equals(CanalTowns.MODID) && rlf.getPath().equals("canal_town")) Integration.queue(level, home);
                else if (!rlf.equals(CanalTowns.id("illager_bridge"))) Integration.queueVillage(level, cp, rlf.toString(), new BlockPos((box.minX() + box.maxX()) / 2,
                        level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (box.minX() + box.maxX()) / 2, (box.minZ() + box.maxZ()) / 2),
                        (box.minZ() + box.maxZ()) / 2));
                say.accept(name + " " + cp + ": placed, box " + box + ", " + start.getPieces().size() + " pieces (layout " + ms + " ms)");
            });
        }, "canaltowns-place");
        t.setDaemon(true); t.start();
        return 1;
    }
}
