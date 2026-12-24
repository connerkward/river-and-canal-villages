package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.BridgeGen;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BarricadePlaceTest {
    /** The barricades stood inside the bridge's own reserved rectangle, so no outpost ever got one (MM-361). */
    @Test void barricadesClearTheBridge() {
        int v0 = -20, len = 40, vN = v0 + len, vF = v0 - 1;
        var bridge = new CampRect(-7, v0 - 2, 7, v0 + len + 1);
        for (int[] at : new int[][]{{vN + CampRect.BARRICADE_OFF, 0}, {vF - CampRect.BARRICADE_OFF, 2}}) {
            int[] m = {99, 99, -99, -99};
            BridgeGen.barricade(1L, BridgeGen.Wood.of("oak")).each((x, z, y, c) -> {
                int[] r = at[1] == 2 ? new int[]{-x, -z} : new int[]{x, z};
                m[0] = Math.min(m[0], r[0]); m[2] = Math.max(m[2], r[0]);
                m[1] = Math.min(m[1], at[0] + r[1]); m[3] = Math.max(m[3], at[0] + r[1]);
            });
            assertFalse(bridge.hit(new CampRect(m[0], m[1], m[2], m[3]), 1), "barricade rows " + m[1] + ".." + m[3] + " touch the bridge");
        }
    }
}
