# Changelog

Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Jar name: `canal-towns-neoforge-1.21.1-<version>.jar`.

## [0.7.32]

- The old city takes its woods from Tradewind Lib's shared village palettes. The five village styles look as before.

## [0.7.31]

- Ancient and illager river bridges and the ancient and illager gorge bridges are on by default. A world that already has a config file keeps its own settings.

## [0.7.28]

- Bridge repairs and raider camps use the wood that grows there (oak, spruce, acacia, dark oak or jungle with one partner wood), or piled local stone where trees are scarce.
- Raider-held river and gorge bridges fly the square raider flag on both towers and on gorge posts, with no scaffolding standing beside them.
- Bridge outposts get their road barricades again, and barricades sit properly on slopes.
- Nothing on a bridge hangs in the air, and there is no gorge bridge in eroded badlands.
- Bridge rubble reaches the real riverbed.
- Needs Tradewind Lib 0.7.49 or newer.

## [0.7.20]

- Town walls have a gate at each street end, wide enough for a wagon.
- River banks are built up beside villages, and razed villages no longer dig ponds.
- Towns no longer dam the river they stand on, and more towns find a site.
- Forts, lairs and dungeons keep their ground when a town wants the same spot.
- Needs Tradewind Lib 0.7.28 or newer.

## [0.7.2]

### Changed
- The razed-village overlay (ordinary villages razed, `RazedGen`, `RazeMixin`, `RuinPiece`) moved to Tradewind Lib 0.5.0. The piece type `tradewind_canal_villages:ruin` stays registered (it loads as Lib's ruin piece), so razed towns in saved worlds stay razed. The config keys `ruins`, `razedVillageShare`, `razedVillageIds` and `razedVillageCampChance` keep working; while this mod is installed they, not Lib's, set the share, ids and camp chance. `razedVillageIds` now defaults to every village (cliff and harbor villages have their own flags).
- In a razed river town the Create water wheel add-on builds its mill as a ruin; with the add-on's own flag off the mill (and a working drawbridge) stay intact. A razed town's drawbridge is built as a ruin of itself (charred, collapsed, no leaf, no working parts) when the drawbridge add-on's flag is on.

## [0.7.1]

### Changed
- `/canaltowns place` now flags the hand placement through Tradewind Lib (`TradewindLib.forcedPlacement()`), so Rugged Cliff Villages can follow it. Needs Tradewind Lib 0.4.0 (mod id `tradewind_lib`).

## [0.7.0]

First public release, for Minecraft 1.21.1 on NeoForge. Needs Lithostitched and Tradewind Lib 0.3.0.

### Changed
- The rugged cliff villages (`tradewind_cliff_villages:*`) moved out to their own mod, Tradewind: Rugged Cliff Villages. All ids are unchanged. The `ruggedVillages`, `ruggedVillageChance`, `ruggedIllagerRazed` and `ruggedSupport*` config keys moved with them.
- Shared town logic (start veto, bridge kit, palettes, ruin rules, currency seam) now lives in Tradewind Lib.
- Display name is now "Tradewind: River and Canal Villages"; the mod id `tradewind_canal_villages` is unchanged.
