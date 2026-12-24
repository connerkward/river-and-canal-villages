package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.TownWallPiece;

import io.github.connerkward.tradewindlib.BridgePiece;

import io.github.connerkward.tradewindlib.KitBridgePiece;

import io.github.connerkward.tradewindlib.SettlementSupportFeature;

import io.github.connerkward.tradewindlib.SiteRules;

import io.github.connerkward.tradewindlib.RuinProcessor;

import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import java.util.List;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

/**
 * Canal and river towns as a real village structure (DECISIONS 2026-12-07, Conner: "I just want there to be a random
 * chance that these occur"). One structure type, {@code tradewind_canal_villages:canal_town}, joins the {@code minecraft:villages}
 * structure set and the {@code #minecraft:village} tag. It only generates where a sea-level river runs past flat
 * village land; otherwise the set falls through to the ordinary villages at that grid cell.
 */
@Mod(CanalTowns.MODID)
public final class CanalTowns {
    public static final String MODID = "tradewind_canal_villages";
    /** The rugged/highland structures live in their own mod (Tradewind: Rugged Cliff Villages, mod id tradewind_cliff_villages); /canaltowns place rugged looks them up by this namespace. */
    public static final String HIGHLAND = "tradewind_cliff_villages";
    public static final Logger LOG = LogUtils.getLogger();

    static final DeferredRegister<StructureType<?>> TYPES = DeferredRegister.create(Registries.STRUCTURE_TYPE, MODID);
    static final DeferredRegister<StructurePieceType> PIECES = DeferredRegister.create(Registries.STRUCTURE_PIECE, MODID);
    static final DeferredRegister<StructureProcessorType<?>> PROCESSORS = DeferredRegister.create(Registries.STRUCTURE_PROCESSOR, MODID);
    static { PROCESSORS.register("ruin", () -> RuinProcessor.TYPE); }
    static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE, MODID);
    static {
        FEATURES.register("settlement_support", () -> new SettlementSupportFeature(NoneFeatureConfiguration.CODEC));
        FEATURES.register("village_spikes", () -> new VillageSpikesFeature(NoneFeatureConfiguration.CODEC));
    }
    static { FEATURES.register("town_clear", () -> new TownClearFeature(NoneFeatureConfiguration.CODEC)); }

    public static final DeferredHolder<StructureType<?>, StructureType<CanalTownStructure>> CANAL_TOWN =
            TYPES.register("canal_town", () -> () -> CanalTownStructure.CODEC);
    public static final DeferredHolder<StructureType<?>, StructureType<BridgeStructure>> BRIDGE =
            TYPES.register("bridge", () -> () -> BridgeStructure.CODEC);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> BRIDGE_PART =
            PIECES.register("bridge_part", () -> (StructurePieceType) BridgePiece::new);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> OLD_CITY =
            PIECES.register("old_city", () -> (StructurePieceType) OldCityPiece::new);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> RUIN_PIECE =
            PIECES.register("ruin", () -> (StructurePieceType) (ctx, t) -> new io.github.connerkward.tradewindlib.RuinPiece(CanalTowns.RUIN_PIECE.get(), t));
    public static final DeferredHolder<StructurePieceType, StructurePieceType> KIT_BRIDGE =
            PIECES.register("kit_bridge", () -> (StructurePieceType) KitBridgePiece::new);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> DRAWBRIDGE =
            PIECES.register("drawbridge", () -> (StructurePieceType) DrawbridgePiece::new);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> WATER_HOUSE =
            PIECES.register("water_house", () -> (StructurePieceType) WaterHousePiece::new);
    public static final DeferredHolder<StructurePieceType, StructurePieceType> TOWN_WALL =
            PIECES.register("town_wall", () -> (StructurePieceType) (ctx, t) -> new TownWallPiece(CanalTowns.TOWN_WALL.get(), ctx, t));

    // ---- config (common: read by world generation on every side) ----
    static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();
    /** Master switch: false = the structure never finds a site (the set falls through to ordinary villages). */
    public static final ModConfigSpec.BooleanValue ENABLED = B
            .comment("Generate canal/river towns in new chunks. false = never (ordinary villages only).")
            .define("enabled", true);
    /** Chance a village grid cell whose site qualifies (river past flat land) becomes a canal town. */
    public static final ModConfigSpec.DoubleValue CHANCE = B
            .comment("Chance that a village grid cell on a qualifying river site becomes a canal town (0..1).",
                     "The site test (sea-level river past flat village land) runs only after this roll passes.")
            .defineInRange("chance", 1.0, 0.0, 1.0);
    /** MM-D507 Q201 C/E: relaxed site test for canal towns (perched rivers, narrower water, tolerant banks, estuaries). Bridges keep the strict test. */
    public static final ModConfigSpec.BooleanValue RELAXED_SITES = B
            .comment("Relaxed canal-town site test (MM-D507 Q201 C/E): rivers perched above sea level up to perchedRiverMaxY, water down to minRiverWidth wide,",
                     "a tolerant bank test, and estuary sites (a river mouth into the ocean). false = the old test (sea-level rivers 6+ wide, at most 3 bad bank probes of 20).")
            .define("relaxedSites", true);
    public static final ModConfigSpec.IntValue PERCHED_RIVER_MAX_Y = B
            .comment("With relaxedSites: highest water surface y a canal town may stand on (sea level is 63; Tectonic rivers sit perched on slopes).")
            .defineInRange("perchedRiverMaxY", 75, 62, 200);
    public static final ModConfigSpec.IntValue MIN_RIVER_WIDTH = B
            .comment("With relaxedSites: narrowest water (blocks, across the probe line) that can carry a canal town. Was 6.")
            .defineInRange("minRiverWidth", 4, 2, 16);
    public static final ModConfigSpec.IntValue BANK_BAD_MAX = B
            .comment("With relaxedSites: of the 20 flat-platform probes, how many may be water or outside the height window. Was 3.")
            .defineInRange("bankBadMax", 6, 0, 20);
    public static final ModConfigSpec.IntValue BANK_RISE_MAX = B
            .comment("With relaxedSites: highest a platform probe may stand above the water surface (blocks). Was 10.")
            .defineInRange("bankRiseMax", 16, 4, 40);
    public static final ModConfigSpec.BooleanValue ESTUARY_SITES = B
            .comment("With relaxedSites: a river mouth into the ocean (fewer river-biome samples, the sea beside it) is a site too; the town is flagged coastal (T3 harbour cap).")
            .define("estuarySites", true);
    public static final ModConfigSpec.BooleanValue ADOPT_PORTS = B
            .comment("Register each town's own quays/piers with ports-mod as its port (PortsApi.adoptPort).")
            .define("adoptPorts", true);
    public static final ModConfigSpec.BooleanValue PLACE_BOARDS = B
            .comment("Place Contracts and Crates contract boards (ROAD at the market, WATER at the quay when it is a port).")
            .define("placeBoards", true);
    /** Ruined / burnt variants (tradewind_canal_villages:canal_town_ruined, canal_town_burnt). Share of towns: the weights in add_to_villages.json. */
    public static final ModConfigSpec.BooleanValue WATER_HOUSES = B
            .comment("Canal towns get houses that stand in the canal: water-door houses a boat rows into, and arcade houses over the towpath.")
            .define("waterHouses", true);
    public static final ModConfigSpec.BooleanValue RUINS = B
            .comment("Generate razed (canal_town_razed; a few buildings get charred touches) canal/river towns in new chunks. false = never.",
                     "How many: the entry weights in data/tradewind_canal_villages/lithostitched/worldgen_modifier/add_to_villages.json (default ~12% razed of canal towns).")
            .define("ruins", true);
    public static final ModConfigSpec.DoubleValue RUIN_ZOMBIES = B
            .comment("In a ruined (not burnt) town, the chance that a villager spot holds a zombie villager (vanilla zombie-village pools). Else it is empty.")
            .defineInRange("ruinZombieChance", 0.35, 0.0, 1.0);
    /** Ancient bridges (BridgeStructure; Conner 2026-12-09). Both variants are OFF until verified in a generated world. */
    public static final ModConfigSpec.BooleanValue ANCIENT_BRIDGES = B
            .comment("Generate ancient stone bridges with a later timber retrofit (broken stone arches, a trestle where the centre fell) over sea-level rivers.",
                     "false = never. Rarity: the structure set data/tradewind_canal_villages/worldgen/structure_set/ancient_bridges.json times the chance below.")
            .define("ancientBridges", true);
    public static final ModConfigSpec.DoubleValue ANCIENT_BRIDGE_CHANCE = B
            .comment("Chance that a grid cell of the ancient-bridge set on a river becomes one (0..1).")
            .defineInRange("ancientBridgeChance", 0.6, 0.0, 1.0);
    public static final ModConfigSpec.BooleanValue ILLAGER_BRIDGES = B
            .comment("Generate illager bridge outposts: the ancient bridge hastily patched by raiders, a camp (tents, towers, barricades, cage, loot cart),",
                     "razed village remains and a few pillagers / vindicators (structure spawns like a pillager outpost). false = never.")
            .define("illagerBridges", true);
    public static final ModConfigSpec.DoubleValue ILLAGER_BRIDGE_CHANCE = B
            .comment("Chance that a grid cell of the illager-bridge set on a river becomes one (0..1).")
            .defineInRange("illagerBridgeChance", 0.5, 0.0, 1.0);
    /** Settlement support (SettlementSupportFeature; INCIDENTS 2026-12-07 village collapse). Independent of ENABLED. */
    public static final ModConfigSpec.BooleanValue SETTLEMENT_SUPPORT = B
            .comment("Settlement support: in NEW chunks, fill the cavity under any sand/gravel/concrete powder inside a village or",
                     "town's piece boxes with stone, so it cannot fall when a block next to it changes. false = off.")
            .define("settlementSupport", true);
    public static final ModConfigSpec.IntValue SUPPORT_MAX_DEPTH = B
            .comment("Most blocks filled under one gravity block (a deeper cavity keeps a stone plug that holds it).")
            .defineInRange("settlementSupportMaxDepth", 64, 1, 384);
    public static final ModConfigSpec.ConfigValue<List<? extends String>> SUPPORT_IDS = B
            .comment("Structure ids (regex, any match) treated as settlements; only SURFACE_STRUCTURES structures are checked.")
            .defineListAllowEmpty("settlementSupportIds", SupportIds.DEFAULT, () -> "", o -> o instanceof String);
    /** Village spikes (VillageSpikesFeature + SpikePlan; Conner 2026-12-08, redone 2026-12-09 as set dressing at military pieces and entrances). */
    public static final ModConfigSpec.BooleanValue VILLAGE_SPIKES = B
            .comment("Village spikes: in NEW chunks, small groups of outward-leaning Simply Traps wooden stakes where a defence makes sense:",
                     "at the foot of military pieces (barracks, weaponsmith, guard tower...) and our wall towers, beside main entrances and",
                     "wall gates (never on the road), now and then a cheval-de-frise. Never in fields, gardens, the centre, doorways, paths",
                     "or water. Needs Simply Traps. false = off.")
            .define("villageSpikes", true);
    public static final ModConfigSpec.ConfigValue<List<? extends String>> SPIKES_MILITARY = B
            .comment("Military piece names (regex, case-insensitive, matched against the template's last path segment, e.g. 'barracks').")
            .defineListAllowEmpty("villageSpikesMilitary", SpikePlan.MILITARY_DEFAULT, () -> "", o -> o instanceof String);
    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> SPIKES_TIER_MAX = B
            .comment("Most groups (a cluster, a cheval-de-frise or an entrance's pair of rows) per hamlet, village, town, city; the fewest is half, rounded down.")
            .defineList("villageSpikesTierMax", List.of(1, 2, 4, 6), () -> 0, o -> o instanceof Integer i && i >= 0 && i <= 16);
    public static final ModConfigSpec.DoubleValue SPIKES_CHEVAL_CHANCE = B
            .comment("Chance a barracks (town or city) or a wall tower gets a cheval-de-frise (log beam with stakes both ways) instead of a cluster.")
            .defineInRange("villageSpikesChevalChance", 0.35, 0.0, 1.0);
    /** Ancient gorge bridge (stone arc over a dry canyon, later timber retrofit). On by default. */
    public static final ModConfigSpec.BooleanValue GORGE_ANCIENT_BRIDGES = B
            .comment("Generate the ancient gorge bridge: a stone arc over a dry canyon with a timber retrofit.")
            .define("gorgeAncientBridge", true);
    public static final ModConfigSpec.DoubleValue GORGE_ANCIENT_CHANCE = B
            .comment("Chance a qualifying canyon chunk builds the ancient gorge bridge (0..1).")
            .defineInRange("gorgeAncientBridgeChance", 0.6, 0.0, 1.0);
    /** Illager gorge bridge (blown span, haphazard repairs, camps on both rims). On by default. */
    public static final ModConfigSpec.BooleanValue GORGE_ILLAGER_BRIDGES = B
            .comment("Generate the illager gorge bridge: a blown-out canyon bridge repaired in a hurry, with camps on both rims.")
            .define("gorgeIllagerBridge", true);
    public static final ModConfigSpec.DoubleValue GORGE_ILLAGER_CHANCE = B
            .comment("Chance a qualifying canyon chunk builds the illager gorge bridge (0..1).")
            .defineInRange("gorgeIllagerBridgeChance", 0.5, 0.0, 1.0);

    // ---- ported Abridged bridges (MIT; see abridged/ATTRIBUTION-ABRIDGED.md) ----
    /** Master switch for the ported Abridged bridge structure. Off while the Abridged jar is still in the pack. */
    public static final ModConfigSpec.BooleanValue PORTED_ABRIDGED = B
            .comment("Generate the ported Abridged bridges (data/tradewind_canal_villages/abridged_bridge_config).",
                     "Leave false while the Abridged jar is in the pack: two generators on the same structure-set slot place two bridges.")
            .define("portedAbridged", false);
    /** Abridged's own per-chunk frequency roll (its config/abridged.json 'frequency', stock 0.8). */
    public static final ModConfigSpec.DoubleValue ABRIDGED_FREQUENCY = B
            .comment("Ported Abridged: chance a candidate chunk tries a bridge (upstream stock 0.8).")
            .defineInRange("abridgedFrequency", 0.8, 0.0, 1.0);
    /** Abridged's 'directly_sample_heightmap': false samples the depth noise instead of walking the heightmap. */
    public static final ModConfigSpec.BooleanValue ABRIDGED_DIRECT_HEIGHTMAP = B
            .comment("Ported Abridged: true reads OCEAN_FLOOR_WG directly; false (upstream stock) samples the depth noise.")
            .define("abridgedDirectHeightmap", false);
    // ---- structure-start veto (StructureGenerateMixin / StartVeto; Conner 2026-12-15) ----
    public static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    public static final ModConfigSpec.ConfigValue<List<? extends String>> OCEAN_ADJACENT = B
            .comment("Structure ids that may only start with an ocean biome (#minecraft:is_ocean) at sea level within 16 blocks of the start.")
            .defineListAllowEmpty("oceanAdjacentStructures", List.of("lowlands_clothing:lighthouse"), () -> "", o -> o instanceof String);
    public static final ModConfigSpec.BooleanValue LOST_CITY_VETO = B
            .comment("MM-D525 (Conner 2026-12-15): cancel any structure start whose bounding box touches a Lost Cities city chunk, except structures",
                     "in the cities' avoid list (lostcities_fixes avoidStructures / villageStructures / #minecraft:village) and underground-only ones.",
                     "Needs lostcities_fixes 0.4.0+ (soft link); also applied to the road oracle. Log: 'start veto' with rule=lost-city.")
            .define("lostCityVeto", true);
    public static final ModConfigSpec.BooleanValue NO_FLOAT_ON_WATER = B
            .comment("Reject surface_structures structures with terrain_adaptation none whose start sits over water deeper than 2 blocks",
                     "(centre, or >= 2 of 4 corners ~16 blocks around), unless the id matches noFloatAllowRegex.")
            .define("noFloatOnWater", true);
    public static final ModConfigSpec.ConfigValue<String> NO_FLOAT_ALLOW = B
            .comment("Regex (find) of structure ids exempt from noFloatOnWater: ports, pirate-ship mods, boardwalk/ocean villages, ships, wrecks, bridges, our canal towns. MM-D533: no longer exempts any id containing the bare word 'water' (it matched rugged_waterfall). Cliff villages stay exempt (a wet gorge legitimately has a river under its centre) but have their own sea gate in RuggedStructure.")
            .define("noFloatAllowRegex", "(tradewind_canal_villages:|tradewind_cliff_villages:|bridge|port|pirate|p[n]s|ship|wreck|ocean|tidal|boardwalk|harbo|dock|pier|sunken|underwater|(?<![a-z])raft|seafarer|mermaid|waterside|watertown|canal|seadwellers|sea_|octopolis|kraken|reef|coral|atlantis)");
    private static volatile java.util.regex.Pattern floatAllow;
    private static volatile String floatAllowSrc;
    public static java.util.regex.Pattern floatAllowPattern() {
        String src = FloatAllowRegex.fixRaft(NO_FLOAT_ALLOW.get());
        if (floatAllow == null || !src.equals(floatAllowSrc)) {
            try { floatAllow = java.util.regex.Pattern.compile(src); } catch (RuntimeException e) { floatAllow = java.util.regex.Pattern.compile("(?!)"); }
            floatAllowSrc = src;
        }
        return floatAllow;
    }
    public static final ModConfigSpec.ConfigValue<String> SITE_CHECK_IDS = B
            .comment("Regex (find) of structure ids whose start site is checked for terrain (siteMaxRelief, siteMaxWetShare) on a 5 x 5 grid over the footprint,",
                     "except ids matching noFloatAllowRegex. Third-party villages are built rigid at one height, so on a mountain flank they hang off the cliff and",
                     "over a lake they stand on water (Conner 2026-12-15: ctov large plains at 1681 -1633, Epic Villages at 283 -770). Empty = off.")
            .define("siteCheckIds", "village");
    public static final ModConfigSpec.IntValue SITE_MAX_RELIEF = B
            .comment("siteCheckIds: veto when the footprint's ocean-floor heights span more than this many blocks (5 x 5 grid, +-half the footprint, at most 64).")
            .defineInRange("siteMaxRelief", 40, 4, 400);
    public static final ModConfigSpec.DoubleValue SITE_MAX_WET = B
            .comment("siteCheckIds: veto when more than this share of the grid's columns holds water deeper than 2 blocks.")
            .defineInRange("siteMaxWetShare", 0.3, 0.0, 1.0);
    public static final ModConfigSpec.ConfigValue<String> SITE_FLAT_IDS = B
            .comment("Regex (find) of small rigid surface structures (raider camps, labs) that must sit on near-flat ground: same test as siteCheckIds but with siteFlatMaxRelief.",
                     "Their jigsaw pieces are rigid at the start height, so on uneven ground tents and platforms hang in the air (Conner 2026-12-15, Immersive Pillagers camps). Empty = off.")
            .define("siteFlatIds", "^immersive_pillagers:(camp|lab|desert_lab|snow_lab)$");
    public static final ModConfigSpec.IntValue SITE_FLAT_RELIEF = B
            .comment("siteFlatIds: veto when the footprint's ocean-floor heights span more than this many blocks.")
            .defineInRange("siteFlatMaxRelief", 24, 2, 100);
    private static volatile java.util.regex.Pattern flatPat;
    private static volatile String flatSrc;
    public static java.util.regex.Pattern siteFlatPattern() {
        String src = SITE_FLAT_IDS.get();
        if (flatPat == null || !src.equals(flatSrc)) {
            try { flatPat = src.isEmpty() ? java.util.regex.Pattern.compile("(?!)") : java.util.regex.Pattern.compile(src); } catch (RuntimeException e) { flatPat = java.util.regex.Pattern.compile("(?!)"); }
            flatSrc = src;
        }
        return flatPat;
    }
    public static final ModConfigSpec.ConfigValue<String> SURFACE_WATER_IDS = B
            .comment("Rule W1 (Tradewind Lib 0.7.14): regex (find) of third-party surface structures whose surface pieces must not stand over planned water: water in the",
                     "generator's heights, low ground within 8 blocks of a river biome (Navigable Rivers widens the river there after the start is placed), or a Streams channel.",
                     "Ids matching noFloatAllowRegex, siteCheckIds or siteFlatIds are not tested. Empty = off. (2026-12-17: illagerinvasion:labyrinth stood as a tower on a sand pad in mid-river.)")
            .define("surfaceWaterIds", io.github.connerkward.tradewindlib.VetoSettings.SURFACE_WATER_IDS);
    public static final ModConfigSpec.DoubleValue SURFACE_WATER_MAX = B
            .comment("surfaceWaterIds: veto when more than this share of the sampled columns under the surface pieces (+4 blocks) is planned water.")
            .defineInRange("surfaceWaterMaxShare", 0.10, 0.0, 1.0);
    // ---- Terrain fit (Tradewind Lib 0.7.26, MM-D633): no surface structure on a pedestal or over a drop ----
    public static final ModConfigSpec.BooleanValue TERRAIN_FIT_ON = B
            .comment("Terrain fit: a rigid surface structure whose downhill part would hang in the air (a Cloudy Temple with 40 blocks of air under half of it, gen11 -1438,380) is",
                     "moved (jigsaw starts: sunk into the slope, then slid sideways, the cheapest fit) or vetoed (other starts, or when nothing fits). false = off.")
            .define("terrainFitEnabled", true);
    public static final ModConfigSpec.IntValue TERRAIN_FIT_TOLERANCE = B
            .comment("terrainFit: blocks of air under a column's lowest surface piece that still count as seated.")
            .defineInRange("terrainFitTolerance", 4, 0, 32);
    public static final ModConfigSpec.DoubleValue TERRAIN_FIT_MAX_HANG = B
            .comment("terrainFit: most share of the covered columns that may hang above the tolerance.")
            .defineInRange("terrainFitMaxHang", 0.15, 0.0, 1.0);
    public static final ModConfigSpec.IntValue TERRAIN_FIT_MAX_SINK = B
            .comment("terrainFit: deepest a start may be sunk into the slope, in blocks.")
            .defineInRange("terrainFitMaxSink", 8, 0, 32);
    public static final ModConfigSpec.IntValue TERRAIN_FIT_MAX_SHIFT = B
            .comment("terrainFit: farthest a jigsaw start may be slid sideways to find ground, in blocks (0 = never slid).")
            .defineInRange("terrainFitMaxShift", 48, 0, 128);
    public static final ModConfigSpec.ConfigValue<String> TERRAIN_FIT_EXEMPT = B
            .comment("terrainFit: regex (find) of structure ids that stand where they stand by design (sea islands, volcanoes, boss arenas, our own sited towns, bridges, ships). Ids matching",
                     "noFloatAllowRegex are never tested either, and neither are jigsaw structures with a fixed y (no project_start_to_heightmap). Empty = test everything else.")
            .define("terrainFitExemptIds", io.github.connerkward.tradewindlib.VetoSettings.TERRAIN_FIT_EXEMPT_IDS);
    private static volatile java.util.regex.Pattern terrainFitExempt;
    private static volatile String terrainFitExemptSrc;
    public static java.util.regex.Pattern terrainFitExemptPattern() {
        String src = TERRAIN_FIT_EXEMPT.get();
        if (terrainFitExempt == null || !src.equals(terrainFitExemptSrc)) {
            try { terrainFitExempt = src.isEmpty() ? java.util.regex.Pattern.compile("(?!)") : java.util.regex.Pattern.compile(src); } catch (RuntimeException e) { terrainFitExempt = java.util.regex.Pattern.compile("(?!)"); }
            terrainFitExemptSrc = src;
        }
        return terrainFitExempt;
    }
    private static volatile java.util.regex.Pattern surfaceWater;
    private static volatile String surfaceWaterSrc;
    public static java.util.regex.Pattern surfaceWaterPattern() {
        String src = SURFACE_WATER_IDS.get();
        if (surfaceWater == null || !src.equals(surfaceWaterSrc)) {
            try { surfaceWater = src.isEmpty() ? null : java.util.regex.Pattern.compile(src); } catch (RuntimeException e) { surfaceWater = null; }
            surfaceWaterSrc = src;
        }
        return surfaceWater;
    }
    private static volatile java.util.regex.Pattern siteCheck;
    private static volatile String siteCheckSrc;
    public static java.util.regex.Pattern siteCheckPattern() {
        String src = SITE_CHECK_IDS.get();
        if (siteCheck == null || !src.equals(siteCheckSrc)) {
            try { siteCheck = src.isEmpty() ? java.util.regex.Pattern.compile("(?!)") : java.util.regex.Pattern.compile(src); } catch (RuntimeException e) { siteCheck = java.util.regex.Pattern.compile("(?!)"); }
            siteCheckSrc = src;
        }
        return siteCheck;
    }
    public static java.util.Set<String> oceanAdjacentIds() { return new java.util.HashSet<>(OCEAN_ADJACENT.get()); }
    // ---- razed ordinary villages (MM-D507 Q198 = B) ----
    public static final ModConfigSpec.DoubleValue RAZED_SHARE = B
            .comment("Share of villages (any village-tagged structure) that generate razed, in their own style (the razed-village overlay lives in Tradewind Lib; while this mod is installed these keys, not Lib's, set the share, ids and camp chance):",
                     "charred / collapsed buildings, no villagers or iron golems, looted chests. Chosen per village start (world seed + start chunk). 0 = off.")
            .defineInRange("razedVillageShare", 0.25, 0.0, 1.0);
    public static final ModConfigSpec.ConfigValue<String> RAZED_IDS = B
            .comment("Regex (find) of village structure ids eligible for razedVillageShare. tradewind_canal_villages: ids and ids containing razed/ruin/abandon/burnt are never touched.")
            .define("razedVillageIds", ".*");
    public static final ModConfigSpec.DoubleValue RAZED_CAMP = B
            .comment("Chance that a razed village also gets a small raider camp (vanilla pillager-outpost tents) beside it.")
            .defineInRange("razedVillageCampChance", 0.4, 0.0, 1.0);
    private static volatile java.util.regex.Pattern razedIds;
    private static volatile String razedIdsSrc;
    public static java.util.regex.Pattern razedIdsPattern() {
        String src = RAZED_IDS.get();
        if (razedIds == null || !src.equals(razedIdsSrc)) {
            try { razedIds = java.util.regex.Pattern.compile(src); } catch (RuntimeException e) { razedIds = java.util.regex.Pattern.compile(".*"); }
            razedIdsSrc = src;
        }
        return razedIds;
    }
    public static final ModConfigSpec.BooleanValue MAJOR_ON = B
            .comment("Major-structure spacing: two major structures (majorStructureSpacing) whose placements land closer than the minimum distance never both generate;",
                     "the higher priority (earlier in the list, then lower placement salt) is kept. Predicted from placements, so independent of generation order.")
            .define("majorStructureSpacingEnabled", true);
    public static final ModConfigSpec.ConfigValue<List<? extends String>> MAJOR_LIST = B
            .comment("Major structure id regexes (find), in priority order (first = wins).")
            .defineListAllowEmpty("majorStructureSpacing", MajorDefaults.LIST,
                    () -> "", o -> o instanceof String);
    public static final ModConfigSpec.IntValue MAJOR_SURFACE_CHUNKS = B
            .comment("Minimum distance in chunks between two surface major structures.")
            .defineInRange("majorSpacingChunks", 12, 0, 64);
    public static final ModConfigSpec.IntValue MAJOR_UNDERGROUND_CHUNKS = B
            .comment("Minimum distance in chunks when either structure is underground-only.")
            .defineInRange("majorSpacingUndergroundChunks", 6, 0, 64);
    // ---- keep-area buffer (MM-D507) ----
    public static final ModConfigSpec.IntValue KEEP_AREA_BUFFER = B
            .comment("Chunks of clearance around the kept (converted from the older world) chunks listed in <world>/data/keepmask_ground.bin:",
                     "a structure start whose bounding box, widened by this many chunks, touches a kept chunk is vetoed. -1 = off, 0 = only direct overlap.")
            .defineInRange("keepAreaBuffer", 4, -1, 64);
    public static final ModConfigSpec.IntValue KEEP_WATER_BUFFER = B
            .comment("MM-D533: chunks around kept chunks that hold water (ocean, sea, lake) inside which a surface structure that is float-checked (noFloatOnWater / siteCheckIds)",
                     "is vetoed. New chunks next to kept ocean are blended down toward its floor, and the veto's height sampling cannot see that blend, so it would call a flooded footprint dry.",
                     "0 = off. Needs keepAreaBuffer >= 0.")
            .defineInRange("keepWaterBuffer", 8, 0, 64);
    public static final ModConfigSpec.ConfigValue<String> KEEP_AREA_EXCEPT = B
            .comment("Regex (find) of structure ids exempt from keepAreaBuffer. Empty = none.")
            .define("keepAreaExceptRegex", "");
    private static volatile java.util.regex.Pattern keepExcept;
    private static volatile String keepExceptSrc;
    public static java.util.regex.Pattern keepExceptPattern() {
        String src = KEEP_AREA_EXCEPT.get();
        if (src.isEmpty()) return null;
        if (keepExcept == null || !src.equals(keepExceptSrc)) {
            try { keepExcept = java.util.regex.Pattern.compile(src); } catch (RuntimeException e) { keepExcept = null; }
            keepExceptSrc = src;
        }
        return keepExcept;
    }
    static final ModConfigSpec SPEC = B.build();

    public CanalTowns(IEventBus modBus, ModContainer container) {
        TYPES.register(modBus);
        PIECES.register(modBus);
        PROCESSORS.register(modBus);
        FEATURES.register(modBus);
        io.github.connerkward.canaltowns.abridged.AbridgedBridges.register(modBus);
        container.registerConfig(ModConfig.Type.COMMON, SPEC);
        io.github.connerkward.tradewindlib.RazedTowns.overrideSettings(new io.github.connerkward.tradewindlib.RazedTowns.Settings() {
            public boolean master() { return io.github.connerkward.tradewindlib.RazedConfig.MASTER.get(); }
            public double share() { return RAZED_SHARE.get(); }
            public java.util.regex.Pattern ids() { return razedIdsPattern(); }
            public double camp() { return RAZED_CAMP.get(); }
        });
        NeoForge.EVENT_BUS.register(Integration.class);
        NeoForge.EVENT_BUS.register(SitesCommand.class);
        io.github.connerkward.tradewindlib.Site.KNOBS = CanalTowns::siteKnobs;
        io.github.connerkward.tradewindlib.Site.REJECTS = m -> LOG.info("[canaltowns] {}", m);
        io.github.connerkward.tradewindlib.KitBridgePiece.KIT_BRIDGE = KIT_BRIDGE::get;
        io.github.connerkward.tradewindlib.BridgePiece.BRIDGE_PART = BRIDGE_PART::get;
        io.github.connerkward.tradewindlib.SettlementSupportFeature.IDS = SUPPORT_IDS::get;
        io.github.connerkward.tradewindlib.SettlementSupportFeature.ENABLED = SETTLEMENT_SUPPORT::get;
        io.github.connerkward.tradewindlib.SettlementSupportFeature.MAX_DEPTH = SUPPORT_MAX_DEPTH::get;
        io.github.connerkward.tradewindlib.TradewindLib.setSettings(new CanalVetoSettings());   // the start veto, keep-area table and major spacing live in Tradewind Lib
    }

    public static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(MODID, path); }
    /** Id in the highland namespace (rugged/cliff/gorge structures). */
    public static ResourceLocation hid(String path) { return ResourceLocation.fromNamespaceAndPath(HIGHLAND, path); }

    /** Saved data under its new name; if only the pre-MM-D512 file (old name) exists, it is adopted under the new name. */
    public static <T extends net.minecraft.world.level.saveddata.SavedData> T savedData(net.minecraft.server.level.ServerLevel level,
            net.minecraft.world.level.saveddata.SavedData.Factory<T> f, String name, String legacyName) {
        var st = level.getDataStorage();
        T d = st.get(f, name);
        if (d == null) {
            T o = st.get(f, legacyName);
            if (o != null) { st.set(name, o); o.setDirty(); return o; }
        }
        return d != null ? d : st.computeIfAbsent(f, name);
    }

    /** Set on the thread running /canaltowns sites|hills|place: hand placement ignores the worldgen flags and chances. */
    /** Hand-placement hints for the Create: Windmill Villages add-on (/canaltowns mills): the existing village's piece boxes and its structure id. */
    public static final ThreadLocal<List<net.minecraft.world.level.levelgen.structure.BoundingBox>> MILLS_BESIDE = new ThreadLocal<>();
    public static final ThreadLocal<String> MILLS_BESIDE_ID = new ThreadLocal<>();
    public static final ThreadLocal<Boolean> FORCE = ThreadLocal.withInitial(() -> false);

    /** Ported Abridged bridge generation on/off (default off; the release script flips it when the jar is removed). */
    public static boolean portedAbridged() {
        if (FORCE.get()) return true;
        try { return PORTED_ABRIDGED.get(); } catch (IllegalStateException e) { return false; }
    }

    /** Ported Abridged per-chunk frequency roll. */
    public static double abridgedFrequency() {
        try { return ABRIDGED_FREQUENCY.get(); } catch (IllegalStateException e) { return 0.8; }
    }

    /** Ported Abridged heightmap mode: true = OCEAN_FLOOR_WG, false = the depth noise (upstream stock). */
    public static boolean abridgedDirectHeightmap() {
        try { return ABRIDGED_DIRECT_HEIGHTMAP.get(); } catch (IllegalStateException e) { return false; }
    }

    /** The site-test knobs, read with fallbacks (the spec is not loaded in unit tests and before the config loads). */
    static SiteRules.Knobs siteKnobs() {
        try {
            return new SiteRules.Knobs(RELAXED_SITES.get(), PERCHED_RIVER_MAX_Y.get(), MIN_RIVER_WIDTH.get(), BANK_BAD_MAX.get(), BANK_RISE_MAX.get(), ESTUARY_SITES.get());
        } catch (IllegalStateException e) {
            return SiteRules.Knobs.RELAXED;
        }
    }

    static boolean ruinsEnabled() {
        if (FORCE.get()) return true;
        try { return RUINS.get(); } catch (IllegalStateException e) { return true; }
    }

    static double zombieChance() {
        try { return RUIN_ZOMBIES.get(); } catch (IllegalStateException e) { return 0.35; }
    }

    static boolean spikesEnabled() {
        try { return VILLAGE_SPIKES.get(); } catch (IllegalStateException e) { return true; }
    }

    /** The config key and the Cfg built from it, swapped as one immutable pair: two fields (key written after cfg, neither volatile) let a worker thread see the new key with the old or null cfg. */
    private record SpikeCfgCache(List<?> key, SpikePlan.Cfg cfg) {}
    private static volatile SpikeCfgCache spikeCfgCache;

    static SpikePlan.Cfg spikeCfg() {
        try {
            List<?> key = List.of(SPIKES_MILITARY.get(), SPIKES_TIER_MAX.get(), SPIKES_CHEVAL_CHANCE.get());
            SpikeCfgCache c = spikeCfgCache;
            if (c == null || !key.equals(c.key())) {
                c = new SpikeCfgCache(key, SpikePlan.cfgOf(SPIKES_MILITARY.get(), SPIKES_TIER_MAX.get(), SPIKES_CHEVAL_CHANCE.get()));
                spikeCfgCache = c;
            }
            return c.cfg();
        } catch (IllegalStateException e) { return SpikePlan.cfgOf(SpikePlan.MILITARY_DEFAULT, List.of(1, 2, 4, 6), 0.35); }
    }

    /** Roll chance for a gorge bridge variant: 1 when hand-placed, 0 while its flag is off. */
    static double gorgeChance(boolean illager) {
        if (FORCE.get()) return 1.0;
        try { return (illager ? GORGE_ILLAGER_BRIDGES : GORGE_ANCIENT_BRIDGES).get() ? (illager ? GORGE_ILLAGER_CHANCE : GORGE_ANCIENT_CHANCE).get() : 0.0; }
        catch (IllegalStateException e) { return 0.0; }
    }

    /** Roll chance for a bridge structure variant: 1 when hand-placed, 0 while its flag is off. */
    static double bridgeChance(boolean illager) {
        if (FORCE.get()) return 1.0;
        try { return (illager ? ILLAGER_BRIDGES : ANCIENT_BRIDGES).get() ? (illager ? ILLAGER_BRIDGE_CHANCE : ANCIENT_BRIDGE_CHANCE).get() : 0.0; }
        catch (IllegalStateException e) { return 0.0; }
    }

    static double chance() {
        if (FORCE.get()) return 1.0;
        try { return ENABLED.get() ? CHANCE.get() : 0.0; } catch (IllegalStateException e) { return 1.0; }
    }
}
