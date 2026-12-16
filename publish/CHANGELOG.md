# Changelog

Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Jar name: `tradewind-lib-neoforge-1.21.1-<version>.jar`.

## [0.5.0]

### Added
- Razed-village overlay moved here from River and Canal Villages, one shared implementation for all village mods: `RazedTowns.isRazed(ServerLevel, BlockPos)` and the deterministic `RazedTowns.isRazedStart(seed, chunkX, chunkZ, structureId)`; per-mod flags through `RazedTowns.registerOwner`; ordinary villages keep the 25% share under a master switch (`razedVillages`, `razedVillageShare` in `tradewind_lib-common.toml`).
- New piece type `tradewind_lib:ruin` (the older `tradewind_canal_villages:ruin` still loads in saved worlds).
- Add-ons of a razed town are built as ruins of themselves through the ruin processor, which now also removes Create bearings, sails and wheels and strips the block data of what stays.
- The ruin processor can also raze a plain block list (`RuinProcessor.raze`), for add-ons that build in code rather than from a template; a town's raze pass leaves add-on pieces (windmill, water wheel, drawbridge) to their own ruin or intact form.
- `TownAddons`: razed flags and a ruined-watermill hook for the water wheel and drawbridge add-ons.

### Changed
- Needs the village mods built for Lib 0.5.0.

## [0.4.0]

### Changed
- The mod id is now `tradewind_lib` (was `tradewindlib`), matching the rest of the family. The Lib registers no blocks, items or saved data under its id, so worlds are unaffected; dependents need 0.4.0.

### Added
- `TradewindLib.forcedPlacement()` and `TradewindLib.forcePlacement()`: a per-thread setting that is true while a structure is being placed by hand (River and Canal Villages' `/canaltowns place`), so other mods can step their own vetoes aside without guessing at thread names.

## [0.3.0]

First public release, for Minecraft 1.21.1 on NeoForge.

### Added
- Structure-start veto: keep-area buffer, major-structure spacing, ghost-rival existence, no floating on water, ocean-adjacent, site relief and wetness, Lost Cities soft link.
- Shared bridge kit, quay landings, wagon gates, ruin rules and processor, razed-village rules, site rules.
- Village style palettes and bridge look rules.
- Tradewind currency seam (mod id `tradewind_currency`, same jar).
