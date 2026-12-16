# Abridged: required attribution (MIT)

The classes in this package, and the data under `data/tradewind_canal_villages/abridged_bridge_config/`,
`data/tradewind_canal_villages/structure/abridged/`, `data/tradewind_canal_villages/worldgen/processor_list/abridged/`,
`data/tradewind_canal_villages/loot_table/abridged/` and `data/tradewind_canal_villages/tags/worldgen/biome/abridged/`, are ported from

**Abridged** 2.0.2 (NeoForge 1.21.1) — https://github.com/Apollounknowndev/abridged — by **Apollo**.

The upstream repository carries no `LICENSE` file. MIT is declared in the shipped jar's `META-INF/neoforge.mods.toml`
(`license = "MIT"`, `authors = "Apollo"`, mod id `abridged`, version 2.0.2) and on both distribution pages
([Modrinth `tb5O1ssC`](https://modrinth.com/mod/abridged), [CurseForge 948999](https://www.curseforge.com/minecraft/mc-mods/abridged)),
which is the licence the upstream author chose for the work. The port is therefore used and redistributed under the MIT
terms below, with this notice kept beside the code and repeated in the repo's `ATTRIBUTION.md` and
`canal-towns/README.md`.

Changes from upstream (not additions to the licence's requirements, listed so a reader can diff):
`BridgeStructure` no longer goes through Lithostitched's `delegating` structure type or its `PlacementCondition`
classes (the four conditions are reimplemented in `AbridgedCondition`); the piece applies its processor list once and
implements NeoForge's `PieceBeardifierModifier` directly instead of a class extension / `Beardifier` mixin; the
per-chunk frequency and heightmap mode come from the canal-towns config; everything is behind `portedAbridged`.

The bridge style files (`data/tradewind_canal_villages/abridged_bridge_config/`) are read off the jar by `AbridgedConfigs` rather than
loaded through a data-pack registry, because the registry this port declared registered but loaded zero entries on
1.21.1 NeoForge (see `docs/experiments/2026-12-09-abridged-port.md`). The file format is upstream's, unchanged.

---

MIT License

Copyright (c) Apollo

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
