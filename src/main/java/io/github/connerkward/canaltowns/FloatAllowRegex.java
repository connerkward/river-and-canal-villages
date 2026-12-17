package io.github.connerkward.canaltowns;

/** Pure helper for the noFloatAllowRegex config value (no Minecraft or config classes, so it is unit-tested). */
final class FloatAllowRegex {
    private FloatAllowRegex() {}

    /**
     * The bare word {@code raft} in this regex matched "min<b>ecraft</b>", so EVERY {@code minecraft:} id was exempt from noFloatOnWater and from the footprint rules
     * (gen7: minecraft:village_plains at -480,-2624 stood 35% in a river, "footprint rules NOT run ... floatAllow true"). Rafts keep their exemption (a raft preceded by a
     * non-letter); a config file written with the old regex is read with the bare word replaced.
     */
    static String fixRaft(String src) { return src.replace("|raft|", "|(?<![a-z])raft|"); }
}
