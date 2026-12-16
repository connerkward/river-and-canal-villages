package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.*;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** The variant structure files exist under their registry names and carry the right variant (a bad file name or value broke a first boot). */
class RuinDataTest {
    static final Path DIR = Path.of("src/main/resources/data/tradewind_canal_villages/worldgen/structure");

    private static int variant(String name) throws Exception {
        Path f = DIR.resolve(name + ".json");
        assertTrue(Files.exists(f), f + " must exist");
        Matcher m = Pattern.compile("\"variant\"\\s*:\\s*(\\d+)").matcher(Files.readString(f));
        assertTrue(m.find(), name + " needs a numeric variant");
        return Integer.parseInt(m.group(1));
    }

    @Test void variantsMatchStructureNames() throws Exception {
        assertEquals(RuinRules.RUINED, variant("canal_town_razed"));
        assertEquals(RuinRules.RUINED, variant("canal_town_ruined"));   // alias kept for saved worlds
        assertEquals(RuinRules.BURNT, variant("canal_town_burnt"));
        assertFalse(Files.readString(DIR.resolve("canal_town.json")).contains("variant"));
    }

    @Test void villageSetListsAllVariants() throws Exception {
        String s = Files.readString(Path.of("src/main/resources/data/tradewind_canal_villages/lithostitched/worldgen_modifier/add_to_villages.json"));
        for (String id : new String[]{"canal_town", "canal_town_razed"}) assertTrue(s.contains("tradewind_canal_villages:" + id + "\""), id);
        for (String id : new String[]{"canal_town_ruined", "canal_town_burnt"}) assertFalse(s.contains("tradewind_canal_villages:" + id + "\""), id + " is an alias only");
    }
}
