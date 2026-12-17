// Conner Ward via Opus 5.5 2026
package io.github.connerkward.canaltowns;

import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** The shipped majorStructureSpacing default against every structure id of the gen8 pack (mod jars + datapacks + vanilla), structure_ids_gen8.txt. */
class MajorDefaultsTest {
    static List<String> ids() throws Exception {
        try (var r = new BufferedReader(new InputStreamReader(MajorDefaultsTest.class.getResourceAsStream("/structure_ids_gen8.txt")))) {
            return r.lines().map(String::trim).filter(s -> !s.isEmpty()).toList();
        }
    }

    static int priority(String id) {
        for (int i = 0; i < MajorDefaults.LIST.size(); i++) if (Pattern.compile(MajorDefaults.LIST.get(i)).matcher(id).find()) return i;
        return -1;
    }

    static boolean town(String id) {
        String path = id.substring(id.indexOf(':') + 1);
        String leaf = path.substring(path.lastIndexOf('/') + 1);
        return (leaf.startsWith("village_") && !id.equals("joshie:village_ocean"))
                || id.matches("tradewind_canal_villages:(canal_town.*|windmill_hill)")
                || id.startsWith("tradewind_cliff_villages:") || id.equals("tradewind_harbor_villages:port_town");
    }

    @Test void townsAndOnlyTownsAreTheTopGroup() throws Exception {
        List<String> ids = ids();
        assertTrue(ids.size() > 300, "the real id list is loaded");
        int towns = 0;
        for (String id : ids) {
            boolean top = priority(id) == 0;
            assertEquals(town(id), top, id);
            if (top) towns++;
        }
        assertTrue(towns >= 85, "CTOV x66, vanilla x5, epic x5, chinese, canal x5, cliff villages, port town: " + towns);
    }

    @Test void gen8GhostBlockersLeaveTheTopGroup() {
        // gen8 vetoes: epic plains 264,-762 by ancient_gorge_bridge@6ch, 1817,233 by illager_gorge_bridge@4ch; villager_grave beat towns on salt
        for (String id : List.of("tradewind_canal_villages:ancient_gorge_bridge", "tradewind_canal_villages:illager_gorge_bridge", "tradewind_canal_villages:illager_bridge",
                "tradewind_canal_villages:ancient_bridge", "tradewind_canal_villages:abridged_bridge", "abridged:bridge", "betterarcheology:villager_grave"))
            assertEquals(-1, priority(id), id + " is not a major structure");
        assertEquals(1, priority("joshie:village_ocean"), "Tidal Towns' ocean village ranks just below the towns");
        assertTrue(priority("joshie:village_ocean") > priority("minecraft:village_plains"));
        assertTrue(priority("minecraft:ancient_city") > priority("joshie:village_ocean"));
    }

    @Test void oldBareVillageWasTheBug() {
        Pattern old = Pattern.compile("village|^tradewind_canal_villages:(canal_town|windmill_hill)|^tradewind_cliff_villages:|tidal_towns|^tradewind_harbor_villages:port_town");
        assertTrue(old.matcher("tradewind_canal_villages:ancient_gorge_bridge").find());
        assertTrue(old.matcher("betterarcheology:villager_grave").find());
        assertNotEquals(0, priority("tradewind_canal_villages:ancient_gorge_bridge"));
    }

    @Test void mineTownsStayInTheTownGroupForTheCodeSideExemption() {
        // cliff-villages exempts rugged_mine in code (MajorMatcher.exempt, MM-D555); the regex keeps the namespace so the flag alone decides
        assertEquals(0, priority("tradewind_cliff_villages:rugged_mine"));
    }
}
