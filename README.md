# Tradewind: River and Canal Villages (NeoForge 1.21.1)

Canal towns, river towns, and the bridge structures that cross their water: `tradewind_canal_villages:canal_town`,
`tradewind_canal_villages:windmill_hill`, `tradewind_canal_villages:bridge` (ancient retrofit / illager outpost / ancient gorge / illager gorge) and
the ported Abridged bridge `tradewind_canal_villages:abridged_bridge`.

Build with `./gw build` (JDK 21). Put the Tradewind Lib jar (Modrinth: `tradewind-lib`, or build github.com/connerkward/tradewind-lib) in `libs/` first. Tests: `./gw test`.
The rugged cliff villages moved to their own mod, Tradewind: Rugged Cliff Villages (`tradewind_cliff_villages`).

Waterside houses (0.7.33, MM-595): `WaterHouses` picks six spots in the canal town's plan (four water-door houses on the outer banks of the
canal legs, with the towpath rerouted behind them; two arcade houses over the cross canal's inner towpath), `WaterHouse` draws them block by
block in the village's palette over an old-city stone ground floor, `WaterHousePiece` places them. Water gate and dock are 5 wide because the
pack's large boat (Boatload) is 2.5. Config `waterHouses`. GameTests with boats and villagers: `./gw runGameTestServer` with Lithostitched, and
optionally Boatload and Blueprint, in `libs/gametest/`.

Gorge site search cost (0.2.39, MM-222, performance only): `BridgeStructure.findGorge` remembers each cell's answer
(`GorgeMemo`, per level and height source, bounded) and reads each column once per search (`GorgeSearch`); same sites as
0.2.38 (`GorgeSearchTest` against a frozen copy of the old search).

Covered bridge (0.2.42, MM-99): the Chinese covered bridge (`chinese` kind) is now a regular pick for ordinary river crossings
(`data/tradewind/bridge_look.json` kind rules) and keeps the biome's own palette (spruce/dark oak taiga and snowy, acacia savanna,
jungle, oak plains, sandstone masonry desert); only a Chinese (`suzhou`) village keeps the red-tile `suzhou` palette.

Covered bridge (0.2.44, MM-261/MM-254): only the Suzhou and taiga styles keep the covered bridge. Every other biome reskin (snowy, savanna, jungle/swamp/beach, mountain/mesa/desert, plains and the generic rows) lost the `chinese` pick and its weight in `bridge_look.json`; those biomes draw from the remaining kinds (timber/arch/draw/fort) at their unchanged weights.

## Credits

- **Abridged 2.0.2** by **Apollo** — <https://github.com/Apollounknowndev/abridged>, MIT. The port lives in
  `src/main/java/io/github/connerkward/canaltowns/abridged/` (`tradewind_canal_villages:abridged_bridge`), and its templates, bridge
  configs, processor lists, biome tags and loot tables are the upstream data files with the namespace rewritten. The
  required copyright + licence text is in `src/main/java/io/github/connerkward/canaltowns/abridged/ATTRIBUTION-ABRIDGED.md`;
