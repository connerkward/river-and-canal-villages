# Modrinth listing: Tradewind: River and Canal Villages

## Description (markdown body)

A village with a river through the middle of it, and boats that can pass under the bridges.

**River and Canal Villages** adds canal and river towns to the village list. Where a river runs past flat land, a village can now generate as a level stone town with a dug canal loop, quays, piers and landings, and tall ship-arch bridges that boats clear. The houses are the biome's own village houses, so a desert canal town still looks like a desert village.

## Features
- **Canal and river towns.** Found where a river (or an estuary) runs past flat village land.
- **Ruined and razed towns.** A share of canal towns generate razed: charred buildings, no villagers, looted chests. Ordinary villages can generate razed too, in their own style.
- **Ancient and illager bridges.** Broken stone bridges with a timber retrofit over rivers and dry canyons, and illager-held versions with a camp on each bank. Off by default; turn them on in the config.
- **Bridge structures.** Ported Abridged bridges (off by default, so they do not double up with the Abridged mod).
- **Village spikes.** Outward-leaning stakes at barracks and wall towers when Simply Traps is installed.
- **Town rules.** Keeps new villages out of each other's way (through Tradewind Lib): no towns floating on water, no towns hanging off cliffs, spacing between big structures.

## Requirements
- Minecraft 1.21.1, NeoForge 21.1 or newer.
- [Lithostitched](https://modrinth.com/mod/lithostitched) and [Tradewind Lib](https://modrinth.com/mod/tradewind-lib).
- Install on both client and server.

## Config
`config/tradewind_canal_villages-common.toml`: `chance` (how often a qualifying river site becomes a canal town), `ruins`, `ancientBridges`, `illagerBridges`, `portedAbridged`, `villageSpikes`, `razedVillageShare` and the site tests.

## Compatibility
Works with any biome-styled village mod: the houses come from the village that would have generated. Optional soft links to Tradewind Caravan Roads, Lost Cities and Country Roads. Rugged cliff and gorge villages are a separate mod, [Tradewind: Rugged Cliff Villages](https://modrinth.com/mod/rugged-cliff-villages).

## Credits
The ported bridges are from **Abridged** by Apollo (MIT), used under its licence; the notice is in the jar and the source repo. Source: https://github.com/connerkward/river-and-canal-villages (MIT).
