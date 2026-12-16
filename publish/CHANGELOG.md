# Changelog

Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Jar name: `canal-towns-neoforge-1.21.1-<version>.jar`.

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
