package io.github.connerkward.canaltowns;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import java.util.regex.Pattern;

/** The noFloatAllowRegex exemption: "raft" must not match "minecraft". */
class FloatAllowTest {
    static final String OLD = "(tradewind_canal_villages:|tradewind_cliff_villages:|port|pirate|p[n]s|ship|wreck|ocean|tidal|boardwalk|harbo|dock|pier|sunken|underwater|raft|seafarer|mermaid|waterside|watertown|canal|seadwellers|sea_|octopolis|kraken|reef|coral|atlantis)";

    @Test void theOldRegexExemptedEveryMinecraftId() {
        assertTrue(Pattern.compile(OLD).matcher("minecraft:village_plains").find(), "red: the bare word raft matched minecraft");
    }

    @Test void theFixedRegexDoesNot() {
        Pattern p = Pattern.compile(FloatAllowRegex.fixRaft(OLD));
        assertFalse(p.matcher("minecraft:village_plains").find());
        assertFalse(p.matcher("minecraft:village_taiga").find());
        assertTrue(p.matcher("tradewind_canal_villages:canal_town").find(), "our towns stay exempt");
        assertTrue(p.matcher("somemod:raft_village").find(), "rafts stay exempt");
        assertTrue(p.matcher("somemod:pirate_raft").find());
        assertTrue(p.matcher("joshie:village_ocean").find(), "ocean villages stay exempt");
    }
}
