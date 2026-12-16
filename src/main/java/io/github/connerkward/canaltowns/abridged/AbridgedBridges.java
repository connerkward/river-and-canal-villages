package io.github.connerkward.canaltowns.abridged;

import io.github.connerkward.canaltowns.CanalTowns;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Registry handles for the ported Abridged bridge. The structure type, piece type and gradient provider are registered
 * under {@code tradewind_canal_villages:} so the Abridged jar and the port can both be loaded (parity A/B runs), and so an already
 * generated world keeps its existing {@code abridged:bridge} starts either way.
 */
public final class AbridgedBridges {
    private AbridgedBridges() {}

    static final DeferredRegister<StructureType<?>> TYPES = DeferredRegister.create(net.minecraft.core.registries.Registries.STRUCTURE_TYPE, CanalTowns.MODID);
    static final DeferredRegister<StructurePieceType> PIECES = DeferredRegister.create(net.minecraft.core.registries.Registries.STRUCTURE_PIECE, CanalTowns.MODID);
    static final DeferredRegister<net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProviderType<?>> PROVIDERS =
            DeferredRegister.create(net.minecraft.core.registries.Registries.BLOCK_STATE_PROVIDER_TYPE, CanalTowns.MODID);

    public static final DeferredHolder<StructureType<?>, StructureType<AbridgedBridgeStructure>> STRUCTURE =
            TYPES.register("abridged_bridge", () -> () -> AbridgedBridgeStructure.CODEC);

    public static final DeferredHolder<StructurePieceType, StructurePieceType> PIECE =
            PIECES.register("abridged_bridge_part", () -> (StructurePieceType) AbridgedBridgePiece::new);

    static {
        PROVIDERS.register("abridged_gradient", () -> AbridgedGradientStateProvider.TYPE);
    }

    /** Called from {@link CanalTowns}'s constructor. */
    public static void register(net.neoforged.bus.api.IEventBus modBus) {
        TYPES.register(modBus);
        PIECES.register(modBus);
        PROVIDERS.register(modBus);
        // The bridge styles are read straight off the jar (AbridgedConfigs), not a data-pack registry: this loader
        // accepted DataPackRegistryEvent.NewRegistry but never populated the registry (0 entries, no parse error,
        // checked 2026-12-09). The cache holds a decode against one server's registry access, so drop it at shutdown.
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.event.server.ServerStoppedEvent e) -> AbridgedConfigs.invalidate());
    }
}
