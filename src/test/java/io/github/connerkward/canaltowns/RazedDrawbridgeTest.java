package io.github.connerkward.canaltowns;

import static org.junit.jupiter.api.Assertions.*;

import io.github.connerkward.tradewindlib.CreateRuin;
import org.junit.jupiter.api.Test;

/** MM-D538: a razed town builds its drawbridge as a ruin of itself (flag on) or intact (flag off); the ruin has no Create contraption. */
class RazedDrawbridgeTest {
    @Test void razedTownWithFlagOnBuildsRuin() { assertTrue(RiverCrossing.ruinedBridge(true, true)); }
    @Test void razedTownWithFlagOffKeepsWorkingBridge() { assertFalse(RiverCrossing.ruinedBridge(true, false)); }
    @Test void ordinaryTownNeverRuined() { assertFalse(RiverCrossing.ruinedBridge(false, true)); assertFalse(RiverCrossing.ruinedBridge(false, false)); }

    @Test void ruinProcessorStripsTheMovingParts() {
        for (String id : new String[]{"create:mechanical_bearing", "create:sequenced_gearshift", "create:large_water_wheel", "create:water_wheel"})
            for (int i = 0; i < 20; i++) assertEquals(CreateRuin.Fate.REMOVE, CreateRuin.fate(id, 7L, i, 70, -i), id);
        assertEquals(CreateRuin.Fate.KEEP, CreateRuin.fate("minecraft:stone_bricks", 7L, 0, 70, 0));
    }
}
