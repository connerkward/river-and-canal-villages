package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.TownWallPiece;

import io.github.connerkward.tradewindlib.Plan;

import net.minecraft.world.level.levelgen.structure.StructurePiece;

import java.util.ArrayList;
import java.util.List;

/**
 * Read-only road hooks for other mods (caravan-roads reads these by reflection, so the signatures are the contract; no
 * canal-towns type appears in them). Both take any {@link StructurePiece} and return empty for pieces that are not ours,
 * and both use only the piece's stored plan: no chunk or world access, safe on a planner thread.
 */
public final class TownRoads {
    private TownRoads() {}

    /**
     * The gates of a town wall piece, one per run of gate cells: {@code {x, z, outX, outZ, halfWidth, floorY}}. (x, z) is
     * the middle wall cell of the gate, (outX, outZ) the unit world step from inside the town to outside, halfWidth the
     * gate's half width in cells, floorY the gate passage's floor block y, planned at generation and the one the wall piece
     * places ({@code waterY + 1 .. waterY + 4}; {@code waterY + 1} for pieces saved before 0.2.26).
     */
    public static List<int[]> gates(StructurePiece p) {
        List<int[]> out = new ArrayList<>();
        if (!(p instanceof TownWallPiece w)) return out;
        for (SpikePlan.Anchor a : WallAnchors.of(w)) {
            if (a.kind() == SpikePlan.Kind.FLANK) out.add(new int[]{a.x(), a.z(), Integer.signum(a.fx()), Integer.signum(a.fz()), a.halfWidth(), Math.max(w.gateFloorAt(a.x(), a.z()), w.site.waterY + 1)});
        }
        return out;
    }

    /**
     * Every walkable street, market, canal-bridge, landing, stair and bank-path column of a city piece as {@code x, z}
     * pairs ({@code {x0, z0, x1, z1, ...}}); the town's own roads. Empty for any other piece.
     */
    public static int[] walkColumns(StructurePiece p) {
        if (!(p instanceof OldCityPiece c)) return new int[0];
        Plan plan = c.plan;
        int n = 0;
        int[] buf = new int[2 * 4096];
        for (int u = Plan.U0; u < Plan.U1; u++) for (int v = Plan.V0; v < Plan.V1; v++) {
            byte t = plan.get(u, v);
            if (!(Plan.isWalk(t) || t == Plan.PATH)) continue;
            if (n + 2 > buf.length) buf = java.util.Arrays.copyOf(buf, buf.length * 2);
            buf[n++] = c.site.x(u, v);
            buf[n++] = c.site.z(u, v);
        }
        return java.util.Arrays.copyOf(buf, n);
    }
}
