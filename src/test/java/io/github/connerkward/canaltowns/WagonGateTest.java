package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.*;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** MM-D497: every main gate of a town wall passes the largest wagon in the pack (team 3.6 wide + 1 margin each side, odd = 7; rider top 3.3 + 1 = 5). */
class WagonGateTest {
    @Test void minimumFromMeasuredWagon() {
        assertEquals(7, WagonGate.MAIN_W);
        assertEquals(5, WagonGate.MAIN_H);
        assertTrue(WagonGate.MAIN_W >= WagonGate.TEAM_W + 2 && WagonGate.MAIN_W % 2 == 1);
        assertTrue(WagonGate.MAIN_H >= WagonGate.RIDER_TOP + 1);
        assertFalse(WagonGate.meets(5, 4));
    }

    @Test void mainRoadGateOfEveryPlanIsWagonSized() {
        for (int river : new int[]{6, 14, 24, 40}) for (int bankV : new int[]{-10, 0, 7, 20}) {
            int[] bank = new int[10]; Arrays.fill(bank, bankV);
            Plan p = Plan.layout(bank, river);
            int[] cells = WallRing.ringCells(p);
            int vB = p.vEnd + 1;
            int w = WallRing.mainGateWidth(cells, vB);
            assertTrue(w >= WagonGate.MAIN_W, "main gate width " + w + " (river " + river + ", bank " + bankV + ")");
            // the street that feeds it is as wide, so the gate is not a bottleneck in the road
            for (int u = -WagonGate.MAIN_W / 2; u <= WagonGate.MAIN_W / 2; u++) assertTrue(Plan.isWalk(p.get(u, vB - 1)), "street cell u " + u);
        }
    }

    @Test void everyRoadGateRunGetsWagonHeight() {
        byte[] t = new byte[30];
        Arrays.fill(t, (byte) TownWallPiece.WALL);
        for (int i = 3; i < 6; i++) t[i] = (byte) TownWallPiece.GATE;                    // a 3-wide side gate
        for (int i = 10; i < 10 + WagonGate.MAIN_W; i++) t[i] = (byte) TownWallPiece.GATE;
        int[] h = WallRing.clearHeights(t);
        assertEquals(3, h[4]);                                                             // a 3-wide pedestrian gate stays low
        byte[] r = new byte[10]; Arrays.fill(r, (byte) TownWallPiece.WALL);
        for (int i = 2; i < 2 + WagonGate.ENTRY_W; i++) r[i] = (byte) TownWallPiece.GATE;   // a road side gate (4 wide) is wagon high too
        assertEquals(WagonGate.MAIN_H, WallRing.clearHeights(r)[3]);
        assertEquals(WagonGate.MAIN_H, h[10]); assertEquals(WagonGate.MAIN_H, h[16]);
        assertEquals(0, h[0]);
    }
}
