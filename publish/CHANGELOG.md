# Changelog

Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Jar name: `canal-towns-neoforge-1.21.1-<version>.jar`.

## [0.7.0]

First public release, for Minecraft 1.21.1 on NeoForge. Needs Lithostitched and Tradewind Lib 0.3.0.

### Changed
- The rugged cliff villages (`tradewind_cliff_villages:*`) moved out to their own mod, Tradewind: Rugged Cliff Villages. All ids are unchanged. The `ruggedVillages`, `ruggedVillageChance`, `ruggedIllagerRazed` and `ruggedSupport*` config keys moved with them.
- Shared town logic (start veto, bridge kit, palettes, ruin rules, currency seam) now lives in Tradewind Lib.
- Display name is now "Tradewind: River and Canal Villages"; the mod id `tradewind_canal_villages` is unchanged.
