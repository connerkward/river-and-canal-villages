// Conner Ward via Sonnet 5.5 2026
package io.github.connerkward.canaltowns;

import org.junit.jupiter.api.Test;

import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** (The tradewind-lib default is a Feature subclass and cannot load outside the game.) MM-D617: mining towns are settlements for the attached additions that read settlementSupportIds. */
class MineAdditionsTest {
    @Test void canalTownsDefaultMatchesAMiningTownAndKeepsGravesOut() {
        Pattern p = Pattern.compile(SupportIds.DEFAULT.get(0));
        assertTrue(p.matcher("tradewind_cliff_villages:rugged_mine").find());
        assertFalse(p.matcher("betterarcheology:villager_grave").find());
    }
}
