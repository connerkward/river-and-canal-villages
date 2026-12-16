package io.github.connerkward.canaltowns;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.RandomState;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.function.Supplier;

/**
 * Per-cell memo of {@link BridgeStructure#findGorge} (MM-222, performance only). Country Roads' road oracle, its footprint
 * pass and world generation each ask the same cell (and the ancient and illager gorge variants share a cell grid), and the
 * answer is a pure function of the level's noise and the cell, so it is computed once.
 *
 * <p>Key: the level's {@link RandomState} (one per level, weakly held) and, per level, the cell's chunk plus the height
 * source. Country Roads runs its oracle under {@code FastHeights}, which answers {@code getBaseHeight} from its own
 * terrain sampler when the height accessor is the {@code ServerLevel}; those answers are kept apart from real-height
 * answers (as other Tradewind site memos do), so worldgen never builds from a site found on another height source.
 * Bounded LRU per level ({@value #CAP} cells), synchronized; the search itself runs outside the lock, so two threads may
 * both compute a cell once and store the same answer.</p>
 */
public final class GorgeMemo {
    private GorgeMemo() {}

    public static final int CAP = 8192;
    public record Key(long chunk, int mode) {}
    private static final Optional<BridgeStructure.GorgeSite> NONE = Optional.empty();
    private static final Map<RandomState, Map<Key, Optional<BridgeStructure.GorgeSite>>> BY_LEVEL =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<int[]> FAST_DEPTH = fastDepth();

    @SuppressWarnings("unchecked")
    private static ThreadLocal<int[]> fastDepth() {
        try {
            Class<?> c = Class.forName("io.github.profetgit.countryroads.world.FastHeights");
            Field f = c.getDeclaredField("DEPTH");
            f.setAccessible(true);
            return (ThreadLocal<int[]>) f.get(null);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 0 = generator heights; 1 = Country Roads FastHeights may answer (inside its oracle, level accessor); 2 = inside the oracle, other accessor. */
    public static int mode(LevelHeightAccessor acc) {
        if (FAST_DEPTH == null) return 0;
        int[] d = FAST_DEPTH.get();
        if (d == null || d[0] <= 0) return 0;
        return acc instanceof ServerLevel ? 1 : 2;
    }

    public static BridgeStructure.GorgeSite get(RandomState rs, long chunk, int mode, Supplier<BridgeStructure.GorgeSite> search) {
        Key key = new Key(chunk, mode);
        Map<Key, Optional<BridgeStructure.GorgeSite>> m = level(rs);
        Optional<BridgeStructure.GorgeSite> hit;
        synchronized (m) { hit = m.get(key); }
        if (hit != null) return hit.orElse(null);
        BridgeStructure.GorgeSite gs = search.get();
        synchronized (m) { m.put(key, gs == null ? NONE : Optional.of(gs)); }
        return gs;
    }

    private static Map<Key, Optional<BridgeStructure.GorgeSite>> level(RandomState rs) {
        synchronized (BY_LEVEL) {
            return BY_LEVEL.computeIfAbsent(rs, r -> new LinkedHashMap<>(256, 0.75f, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<Key, Optional<BridgeStructure.GorgeSite>> e) { return size() > CAP; }
            });
        }
    }

    public static void clear() { BY_LEVEL.clear(); }
}
