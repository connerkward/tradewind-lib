# Changelog

Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Jar name: `tradewind-lib-neoforge-1.21.1-<version>.jar`.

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
