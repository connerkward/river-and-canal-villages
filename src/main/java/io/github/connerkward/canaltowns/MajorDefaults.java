// Conner Ward via Opus 5.5 2026
package io.github.connerkward.canaltowns;

import java.util.List;

/**
 * Shipped default of {@code majorStructureSpacing} (plain data, unit-tested against the real structure id list in MajorDefaultsTest).
 * The first group is the towns: ids whose path (after any folders) starts {@code village_} (vanilla, CTOV, epic, Chinese villages), canal towns and
 * windmill hill, cliff villages, port towns. Not a bare {@code village}: it matched the canal-towns bridges through their namespace and
 * Better Archeology's {@code villager_grave}, which tied the towns at priority 0 and won on salt (gen8 few-towns, 2026-12-16; MM-D523 meant
 * bridges out). Tidal Towns' {@code joshie:village_ocean} (an island-pois offshore POI) ranks just below the towns: it still keeps its distance
 * from the other majors, but never thins a town.
 */
final class MajorDefaults {
    private MajorDefaults() {}

    static final String TOWNS = "^(?!joshie:)[a-z0-9_.-]+:([a-z0-9_]+/)*village_|^tradewind_canal_villages:(canal_town|windmill_hill)|^tradewind_cliff_villages:"
            + "|tidal_towns|^tradewind_harbor_villages:port_town";

    static final List<String> LIST = List.of(
            TOWNS, "^joshie:village_ocean", "^minecraft:ancient_city", "^minecraft:trial_chambers", "^minecraft:mansion", "^minecraft:monument",
            "^minecraft:stronghold", "^mowziesmobs:monastery", "^legendary_monsters:", "^betterdungeons:(zombie|skeleton|spider)_dungeon", "^underground_bunkers:",
            "^block_factorys_bosses:", "^kingsandmonsters:", "^netherman:(mansion_nether|maze)", "^lowlands_clothing:pillager_war_forge");
}
