# Changelog

Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Jar name: `tradewind-lib-neoforge-1.21.1-<version>.jar`.

## [0.7.57]

- Other mods can ask which wood and stone style belongs to a village's building set. Growing Villages uses it to build in the village's own wood.

## [0.7.55]

- A shared bridge kit: small plank, timber and low stone-arch bridges sized to the water and built from the village's own materials. Growing Villages uses it to lay streets across streams.

## [0.7.54]

- A town wall can run up to 260 blocks, so it goes round every house of a big grown village instead of cutting through the far ones.
- A village wall takes in an outlying building (a stable far from the centre, say) rather than being drawn through it.
- A wall's reach is asked without reading terrain, so asking often no longer stalls a big pack.

## [0.7.50]

### Added
- Town walls for grown towns follow the ground (`CurtainPlan`, `Curtain`): stepped with the slope, cut to the shape of the town, open at cliffs, towers, a gatehouse with two round towers and a graded road for each road that crosses the line and, for streets that end short of it, one a side. Wall ladders start a block up, so strolling villagers do not climb them and get stuck. `WallApi.build` / `reach` take the town's streets; `openStreets` and `palisadeGate` add gates later.
- A palisade built through `WallApi` has no bare holes: a framed gate where a road goes through, posts everywhere else.
### Fixed
- `WallApi.reach` for a stone wall reads no terrain, so it can be asked often; asking it for a palisade every tick could stall a big pack.
- A gate's outer ramp no longer digs a pit on flat ground.
- Village walls on ground below y 0 (superflat) no longer rise to y 0 on an earth bank.

## [0.7.38]

- Razed villages are now razed however the village came to be placed.
- Villages can now stand inside a wall: a palisade or a stone wall with a gate wherever a street or a road crosses it. On by default, with one switch to turn it off.
- Razed villages collapse believably: walls and roofs only stay up where something still holds them.
- Villages and big structures no longer sit half-floating on a pedestal of ground.
- Where a town and a fort, lair or dungeon want the same spot, the fort, lair or dungeon keeps it.
- Fixed crashes and stalls while new terrain generates.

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
