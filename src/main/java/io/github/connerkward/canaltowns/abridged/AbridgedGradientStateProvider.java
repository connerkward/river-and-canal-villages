package io.github.connerkward.canaltowns.abridged;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProviderType;

/**
 * {@code tradewind_canal_villages:abridged_gradient}: pick between an upper and a lower provider by height, with a linear probability
 * band between {@code start_y} and {@code end_y}. Ported from Abridged 2.0.2's
 * {@code dev.worldgen.abridged.worldgen.stateprovider.GradientStateProvider} (MIT).
 */
public final class AbridgedGradientStateProvider extends BlockStateProvider {
    public static final BlockStateProviderType<AbridgedGradientStateProvider> TYPE =
            new BlockStateProviderType<>(AbridgedGradientStateProvider.CODEC);

    public static final MapCodec<AbridgedGradientStateProvider> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            BlockStateProvider.CODEC.fieldOf("upper").forGetter(p -> p.upper),
            BlockStateProvider.CODEC.fieldOf("lower").forGetter(p -> p.lower),
            Codec.INT.fieldOf("start_y").forGetter(p -> p.startY),
            Codec.INT.fieldOf("end_y").forGetter(p -> p.endY)
    ).apply(i, AbridgedGradientStateProvider::new));

    private final BlockStateProvider upper, lower;
    private final int startY, endY;

    public AbridgedGradientStateProvider(BlockStateProvider upper, BlockStateProvider lower, int startY, int endY) {
        this.upper = upper;
        this.lower = lower;
        this.startY = startY;
        this.endY = endY;
    }

    public BlockStateProvider upper() { return upper; }
    public BlockStateProvider lower() { return lower; }
    public int startY() { return startY; }
    public int endY() { return endY; }

    @Override protected BlockStateProviderType<?> type() { return TYPE; }

    @Override
    public BlockState getState(RandomSource random, BlockPos pos) {
        int y = pos.getY();
        if (y > endY) return upper.getState(random, pos);
        if (y < startY) return lower.getState(random, pos);
        double d = (double) (y - startY) / (endY - startY);
        return random.nextFloat() < d ? upper.getState(random, pos) : lower.getState(random, pos);
    }
}
