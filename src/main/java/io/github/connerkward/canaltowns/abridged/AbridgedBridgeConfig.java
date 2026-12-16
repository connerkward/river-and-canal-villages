package io.github.connerkward.canaltowns.abridged;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryCodecs;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.InclusiveRange;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorList;

import java.util.List;
import java.util.Optional;

/**
 * One bridge style, as a data-pack registry entry under {@code data/<ns>/abridged_bridge_config/}. Field names and
 * defaults match Abridged 2.0.2 ({@code dev.worldgen.abridged.worldgen.structure.BridgeConfig}) so the shipped JSON is a
 * namespace rewrite, not a rewrite of the format.
 *
 * @param condition          where this style may be built
 * @param height             permitted bank height at the deck origin
 * @param segments           number of 16-wide segments, 2..12
 * @param maxHeightDifference permitted difference between the two banks
 * @param base               mid-span templates (one pool entry per chunk, picked at random)
 * @param edge               abutment templates (first and last segment, second one mirrored)
 * @param processors         the processor list applied to every template of this style
 * @param extensions         bottom-layer blocks extended down to the ground as piers
 */
public record AbridgedBridgeConfig(AbridgedCondition condition, InclusiveRange<Integer> height, InclusiveRange<Integer> segments,
                                   int maxHeightDifference, List<ResourceLocation> base, List<ResourceLocation> edge,
                                   Holder<StructureProcessorList> processors, List<Extension> extensions) {
    /** {@code base_template} / {@code edge_template}: one id, or a list to pick from. */
    public static final Codec<List<ResourceLocation>> COMPACT_ID_LIST_CODEC = Codec.either(ResourceLocation.CODEC.listOf(), ResourceLocation.CODEC)
            .xmap(e -> e.map(l -> l, List::of), Either::left);

    /**
     * {@code extended_state}: the port's own gradient provider, or any vanilla one.
     *
     * <p>{@link BlockStateProvider#CODEC} dispatches on {@code type} through the block-state-provider-type registry, and
     * that dispatch came back with a null decoder for {@code tradewind_canal_villages:abridged_gradient} on 1.21.1 (a
     * {@code KeyDispatchCodec} NPE that silently dropped two of the eleven styles). The gradient is therefore decoded
     * here by name, and everything else falls through to the vanilla codec. Read-only: the JSON is never written back.</p>
     */
    static final Codec<BlockStateProvider> EXTENDED_STATE = new Codec<>() {
        @Override
        public <T> DataResult<com.mojang.datafixers.util.Pair<BlockStateProvider, T>> decode(DynamicOps<T> ops, T input) {
            MapLike<T> map = ops.getMap(input).result().orElse(null);
            boolean gradient = map != null && ops.getStringValue(map.get("type")).result()
                    .filter("tradewind_canal_villages:abridged_gradient"::equals).isPresent();
            if (gradient) {
                return AbridgedGradientStateProvider.CODEC.codec().decode(ops, input)
                        .map(p -> com.mojang.datafixers.util.Pair.of((BlockStateProvider) p.getFirst(), p.getSecond()));
            }
            return BlockStateProvider.CODEC.decode(ops, input);
        }

        @Override
        public <T> DataResult<T> encode(BlockStateProvider input, DynamicOps<T> ops, T prefix) {
            return DataResult.error(() -> "abridged: extended_state is read-only");
        }
    };

    public static final Codec<AbridgedBridgeConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
            AbridgedCondition.CODEC.fieldOf("condition").forGetter(AbridgedBridgeConfig::condition),
            AbridgedCondition.INT_RANGE.fieldOf("height").forGetter(AbridgedBridgeConfig::height),
            AbridgedCondition.INT_RANGE.fieldOf("segments").forGetter(AbridgedBridgeConfig::segments),
            Codec.INT.fieldOf("max_height_difference").forGetter(AbridgedBridgeConfig::maxHeightDifference),
            COMPACT_ID_LIST_CODEC.fieldOf("base_template").forGetter(AbridgedBridgeConfig::base),
            COMPACT_ID_LIST_CODEC.fieldOf("edge_template").forGetter(AbridgedBridgeConfig::edge),
            net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType.LIST_CODEC.fieldOf("processors")
                    .forGetter(AbridgedBridgeConfig::processors),
            Extension.CODEC.listOf().fieldOf("extensions").forGetter(AbridgedBridgeConfig::extensions)
    ).apply(i, AbridgedBridgeConfig::new));

    /** The processor list id, or {@code minecraft:empty} when the config names an inline list rather than a registry entry. */
    public ResourceLocation processorId() {
        Optional<ResourceKey<StructureProcessorList>> key = processors.unwrapKey();
        return key.map(ResourceKey::location).orElseGet(() -> ResourceLocation.parse("minecraft:empty"));
    }

    /** A block of the bottom layer that is repeated downward until it meets something solid, so a pier reaches the ground. */
    public record Extension(HolderSet<Block> blocks, BlockStateProvider extendedState) {
        public static final Codec<Extension> CODEC = RecordCodecBuilder.create(i -> i.group(
                RegistryCodecs.homogeneousList(Registries.BLOCK).fieldOf("blocks").forGetter(Extension::blocks),
                EXTENDED_STATE.fieldOf("extended_state").forGetter(Extension::extendedState)
        ).apply(i, Extension::new));

        public BlockState state(net.minecraft.util.RandomSource random, net.minecraft.core.BlockPos pos) {
            return extendedState.getState(random, pos);
        }
    }
}
