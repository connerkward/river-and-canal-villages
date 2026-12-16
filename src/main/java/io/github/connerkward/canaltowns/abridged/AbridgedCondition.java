package io.github.connerkward.canaltowns.abridged;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.QuartPos;
import net.minecraft.util.InclusiveRange;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.structure.Structure;

import java.util.List;

/**
 * A placement condition for the ported Abridged bridge configs.
 *
 * <p>The upstream mod's {@code bridge_config} files gate each bridge style on lithostitched's
 * {@code all_of} / {@code sample_noise_router} / {@code grid} / {@code in_biome} conditions. Rather than take a compile
 * dependency on Lithostitched (it is not one), the four kinds are reimplemented here with the same field names and the
 * same test order, so the upstream JSON is copied verbatim apart from the type prefix.</p>
 *
 * <p>Semantics copied from lithostitched 1.8.1:
 * {@code GridPlacementCondition} walks {@code pos +- radius} stepping {@code distance_between_points} on both horizontal
 * axes, counting matches and bailing as soon as the count exceeds the allowed maximum.</p>
 */
public interface AbridgedCondition {
    /** {@code range} in JSON is either one int/float or {@code [min, max]}; always written back as a pair. */
    Codec<InclusiveRange<Integer>> INT_RANGE = Codec.either(Codec.INT, Codec.INT.listOf(1, 2)).xmap(
            e -> e.map(v -> new InclusiveRange<>(v, v), l -> new InclusiveRange<>(l.get(0), l.get(l.size() - 1))),
            r -> Either.right(List.of(r.minInclusive(), r.maxInclusive())));

    Codec<AbridgedCondition> CODEC = Codec.STRING.dispatch("type", AbridgedCondition::type, AbridgedCondition::codec);

    String type();

    MapCodec<? extends AbridgedCondition> mapCodec();

    boolean test(Structure.GenerationContext ctx, BlockPos pos);

    static MapCodec<? extends AbridgedCondition> codec(String type) {
        return switch (type) {
            case "all_of" -> AllOf.CODEC;
            case "grid" -> Grid.CODEC;
            case "in_biome" -> InBiome.CODEC;
            case "sample_noise_router" -> SampleNoiseRouter.CODEC;
            default -> throw new IllegalArgumentException("unknown abridged bridge condition: " + type);
        };
    }

    /** Every listed condition must pass. */
    record AllOf(List<AbridgedCondition> conditions) implements AbridgedCondition {
        static final MapCodec<AllOf> CODEC = AbridgedCondition.CODEC.listOf().fieldOf("conditions")
                .xmap(AllOf::new, AllOf::conditions);

        @Override public String type() { return "all_of"; }
        @Override public MapCodec<? extends AbridgedCondition> mapCodec() { return CODEC; }

        @Override
        public boolean test(Structure.GenerationContext ctx, BlockPos pos) {
            for (AbridgedCondition c : conditions) if (!c.test(ctx, pos)) return false;
            return true;
        }
    }

    /** A square grid of samples around {@code pos}; the count of passing samples must fall inside {@code allowed_count}. */
    record Grid(int radius, int distanceBetweenPoints, AbridgedCondition condition, InclusiveRange<Integer> allowedCount)
            implements AbridgedCondition {
        static final MapCodec<Grid> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.intRange(1, Integer.MAX_VALUE).fieldOf("radius").forGetter(Grid::radius),
                Codec.intRange(1, Integer.MAX_VALUE).fieldOf("distance_between_points").forGetter(Grid::distanceBetweenPoints),
                AbridgedCondition.CODEC.fieldOf("condition").forGetter(Grid::condition),
                INT_RANGE.fieldOf("allowed_count").forGetter(Grid::allowedCount)
        ).apply(i, Grid::new));

        @Override public String type() { return "grid"; }
        @Override public MapCodec<? extends AbridgedCondition> mapCodec() { return CODEC; }

        @Override
        public boolean test(Structure.GenerationContext ctx, BlockPos pos) {
            int count = 0;
            for (int x = pos.getX() - radius; x <= pos.getX() + radius; x += distanceBetweenPoints) {
                for (int z = pos.getZ() - radius; z <= pos.getZ() + radius; z += distanceBetweenPoints) {
                    if (condition.test(ctx, new BlockPos(x, pos.getY(), z))) {
                        count++;
                        if (allowedCount.maxInclusive() < count) return false;
                    }
                }
            }
            return allowedCount.isValueInRange(count);
        }
    }

    /** The noise biome at {@code pos} is one of {@code biomes} (a tag or a list). */
    record InBiome(HolderSet<Biome> biomes) implements AbridgedCondition {
        static final MapCodec<InBiome> CODEC = Biome.LIST_CODEC.fieldOf("biomes").xmap(InBiome::new, InBiome::biomes);

        @Override public String type() { return "in_biome"; }
        @Override public MapCodec<? extends AbridgedCondition> mapCodec() { return CODEC; }

        @Override
        public boolean test(Structure.GenerationContext ctx, BlockPos pos) {
            Holder<Biome> biome = ctx.biomeSource().getNoiseBiome(QuartPos.fromBlock(pos.getX()), QuartPos.fromBlock(pos.getY()),
                    QuartPos.fromBlock(pos.getZ()), ctx.randomState().sampler());
            return biomes.contains(biome);
        }
    }

    /** One noise-router channel (Abridged only uses {@code erosion}) inside a range at {@code pos}. */
    record SampleNoiseRouter(String target, double minInclusive, double maxInclusive) implements AbridgedCondition {
        static final MapCodec<SampleNoiseRouter> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.fieldOf("target").forGetter(SampleNoiseRouter::target),
                Codec.DOUBLE.optionalFieldOf("min_inclusive", -Double.MAX_VALUE).forGetter(SampleNoiseRouter::minInclusive),
                Codec.DOUBLE.optionalFieldOf("max_inclusive", Double.MAX_VALUE).forGetter(SampleNoiseRouter::maxInclusive)
        ).apply(i, SampleNoiseRouter::new));

        @Override public String type() { return "sample_noise_router"; }
        @Override public MapCodec<? extends AbridgedCondition> mapCodec() { return CODEC; }

        @Override
        public boolean test(Structure.GenerationContext ctx, BlockPos pos) {
            DensityFunction df = switch (target) {
                case "erosion" -> ctx.randomState().router().erosion();
                case "temperature" -> ctx.randomState().router().temperature();
                case "vegetation" -> ctx.randomState().router().vegetation();
                case "continents" -> ctx.randomState().router().continents();
                default -> null;
            };
            if (df == null) return false;
            double v = df.compute(new DensityFunction.SinglePointContext(pos.getX(), pos.getY(), pos.getZ()));
            return v >= minInclusive && v <= maxInclusive;
        }
    }
}
