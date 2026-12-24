package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.BridgePiece;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Prevents ancient and illager bridges from being placed where {@code caravan-roads} / Country Roads routes a land
 * trade road across (Conner, 2026-12-09). All mod calls are reflective soft dependencies so canal-towns still loads
 * cleanly without caravan-roads.
 */
final class RoadGuard {
    private RoadGuard() {}

    /** Horizontal clearance (blocks) kept around every piece bounding box from any routed road polyline. */
    static final int ROAD_PAD = 6;

    /**
     * Pure segment-vs-box check: true if any polyline segment intersects or passes within {@code pad} blocks (Chebyshev
     * X/Z) of any {@code {minX, minZ, maxX, maxZ}} rectangle. Unit-tested offline.
     */
    static boolean crossesAny(List<int[]> boxesXz, List<double[]> polylines, int pad) {
        if (boxesXz.isEmpty() || polylines.isEmpty()) return false;
        for (double[] poly : polylines) {
            if (poly == null || poly.length < 2) continue;
            if (poly.length == 2) {
                if (pointInAny(boxesXz, poly[0], poly[1], pad)) return true;
                continue;
            }
            for (int i = 0; i + 3 < poly.length; i += 2) {
                double ax = poly[i], az = poly[i + 1], bx = poly[i + 2], bz = poly[i + 3];
                for (int[] b : boxesXz) {
                    if (segmentHitsBox(ax, az, bx, bz, b[0] - pad, b[1] - pad, b[2] + pad, b[3] + pad)) return true;
                }
            }
        }
        return false;
    }

    private static boolean pointInAny(List<int[]> boxesXz, double x, double z, int pad) {
        for (int[] b : boxesXz) {
            if (x >= b[0] - pad && x <= b[2] + pad && z >= b[1] - pad && z <= b[3] + pad) return true;
        }
        return false;
    }

    /** Exact Liang-Barsky 2D segment-vs-AABB intersection. */
    static boolean segmentHitsBox(double ax, double az, double bx, double bz, double x0, double z0, double x1, double z1) {
        double dx = bx - ax, dz = bz - az;
        double t0 = 0.0, t1 = 1.0;
        double[] p = {-dx, dx, -dz, dz};
        double[] q = {ax - x0, x1 - ax, az - z0, z1 - az};
        for (int k = 0; k < 4; k++) {
            if (Math.abs(p[k]) < 1e-12) {
                if (q[k] < 0.0) return false;
            } else {
                double t = q[k] / p[k];
                if (p[k] < 0.0) {
                    if (t > t1) return false;
                    if (t > t0) t0 = t;
                } else {
                    if (t < t0) return false;
                    if (t < t1) t1 = t;
                }
            }
        }
        return t0 <= t1;
    }

    /** True when caravan-roads / Country Roads routes a land road across any of {@code pieces}'s bounding boxes. */
    static boolean roadCrosses(Structure.GenerationContext ctx, List<BridgePiece> pieces) {
        if (pieces.isEmpty()) return false;
        MinecraftServer server;
        try {
            server = ServerLifecycleHooks.getCurrentServer();
        } catch (Throwable t) {
            return false;
        }
        if (server == null) return false;
        ServerLevel overworld = server.overworld();
        if (overworld == null || overworld.getSeed() != ctx.seed()) return false;

        List<int[]> boxes = new ArrayList<>(pieces.size());
        for (BridgePiece p : pieces) {
            BoundingBox b = p.getBoundingBox();
            boxes.add(new int[]{b.minX(), b.minZ(), b.maxX(), b.maxZ()});
        }
        if (checkCaravanGraph(overworld, boxes)) return true;
        return checkCountryRoads(overworld, ctx.chunkPos().x, ctx.chunkPos().z, boxes);
    }

    private static boolean checkCaravanGraph(ServerLevel overworld, List<int[]> boxes) {
        try {
            Class<?> core = Class.forName("dev.connerward.caravanroads.api.CaravanCore");
            Object graph = core.getMethod("graph", ServerLevel.class).invoke(null, overworld);
            if (graph == null) return false;
            Collection<?> edges = (Collection<?>) graph.getClass().getMethod("edges").invoke(graph);
            if (edges == null || edges.isEmpty()) return false;
            List<double[]> polys = new ArrayList<>();
            // through the public interface: the edge's own class is hidden, and a method taken from it may not be called
            Class<?> api = Class.forName("dev.connerward.caravanroads.api.GraphEdge");
            Method kindOf = api.getMethod("kind"), line = api.getMethod("polyline");
            for (Object edge : edges) {
                Object kind = kindOf.invoke(edge);
                if (!"ROAD".equals(String.valueOf(kind))) continue;
                @SuppressWarnings("unchecked")
                List<BlockPos> pts = (List<BlockPos>) line.invoke(edge);
                if (pts == null || pts.isEmpty()) continue;
                double[] arr = new double[pts.size() * 2];
                for (int i = 0; i < pts.size(); i++) {
                    BlockPos bp = pts.get(i);
                    arr[i * 2] = bp.getX();
                    arr[i * 2 + 1] = bp.getZ();
                }
                polys.add(arr);
            }
            return crossesAny(boxes, polys, ROAD_PAD);
        } catch (ClassNotFoundException ignored) {
            return false;
        } catch (ReflectiveOperationException | RuntimeException e) {
            CanalTowns.LOG.debug("[canaltowns] road graph query failed: {}", e.toString());
            return false;
        }
    }

    private static boolean checkCountryRoads(ServerLevel overworld, int cx, int cz, List<int[]> boxes) {
        try {
            Class<?> rn = Class.forName("io.github.profetgit.countryroads.plan.RoadNetwork");
            Object net = rn.getMethod("get", ServerLevel.class).invoke(null, overworld);
            if (net == null) return false;
            Method readyM = rn.getMethod("readyPlans");
            if (plansCross((List<?>) readyM.invoke(net), boxes)) return true;
            // Never block or re-enter RoadNetwork.plansNear while Country Roads' own StructureOracle/Planner is on the stack.
            if (insideCountryRoads()) return false;
            boolean ready = (boolean) rn.getMethod("plansReady", int.class, int.class, int.class).invoke(net, cx, cz, 80);
            Method nearM = rn.getMethod("plansNear", int.class, int.class, int.class);
            if (ready) {
                return plansCross((List<?>) nearM.invoke(net, cx, cz, 80), boxes);
            }
            // Do not synchronously trigger far-region road planning on Server thread (/locate, /canaltowns) or during /force.
            if ("Server thread".equals(Thread.currentThread().getName())
                    || Boolean.TRUE.equals(CanalTowns.FORCE.get())) {
                return false;
            }
            try {
                List<?> plans = CompletableFuture.supplyAsync(() -> {
                    try {
                        return (List<?>) nearM.invoke(net, cx, cz, 80);
                    } catch (ReflectiveOperationException e) {
                        throw new RuntimeException(e);
                    }
                }).get(2, TimeUnit.SECONDS);
                return plansCross(plans, boxes);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return false;
            } catch (TimeoutException | ExecutionException e) {
                CanalTowns.LOG.debug("[canaltowns] countryroads plansNear bounded wait failed: {}", e.toString());
                return false;
            }
        } catch (ClassNotFoundException ignored) {
            return false;
        } catch (ReflectiveOperationException | RuntimeException e) {
            CanalTowns.LOG.debug("[canaltowns] countryroads plans query failed: {}", e.toString());
            return false;
        }
    }

    private static boolean plansCross(List<?> plans, List<int[]> boxes) throws ReflectiveOperationException {
        if (plans == null || plans.isEmpty()) return false;
        List<double[]> polys = new ArrayList<>(plans.size());
        Field fx = null, fz = null;
        for (Object p : plans) {
            if (p == null) continue;
            if (fx == null) {
                fx = p.getClass().getField("x");
                fz = p.getClass().getField("z");
            }
            double[] xs = (double[]) fx.get(p);
            double[] zs = (double[]) fz.get(p);
            if (xs == null || zs == null) continue;
            int n = Math.min(xs.length, zs.length);
            if (n == 0) continue;
            double[] arr = new double[n * 2];
            for (int i = 0; i < n; i++) {
                arr[i * 2] = xs[i];
                arr[i * 2 + 1] = zs[i];
            }
            polys.add(arr);
        }
        return crossesAny(boxes, polys, ROAD_PAD);
    }

    private static boolean insideCountryRoads() {
        if (Thread.currentThread().getName().startsWith("CountryRoads-")) return true;
        return StackWalker.getInstance().walk(s -> s.anyMatch(f -> f.getClassName().startsWith("io.github.profetgit.countryroads.")));
    }
}
