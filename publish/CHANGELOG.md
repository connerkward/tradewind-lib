# Changelog

Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Jar name: `tradewind-lib-neoforge-1.21.1-<version>.jar`.

## [0.7.91]

- Two neighbouring walled towns can be given one wall: the stretches that face each other are taken down, but for their gates and whatever a player built on them, and two short walls close the gap (used by Growing Villages).

## [0.7.90]

- Other mods that ask where a canal town's wall stands get the right answer when the town lies turned or mirrored, so road gates are cut on the right side.

## [0.7.89]

- A road that meets a village wall beside a corner tower, or on a slant, gets its gate.

## [0.7.88]

- Sieges find the wall of a canal town that lies turned or mirrored.

## [0.7.87]

- Walled villages beside water are no longer turned down because of their own wall.

## [0.7.86]

- Roads keep off gate towers and are led to the gate.

## [0.7.85]

- Razed hillside towns keep a ruined wall, and castle roofs are whole.

## [0.7.84]

- Town plans know the way out of a walled town's waterfront gates (used by the canal villages).

## [0.7.83]

- Walls of canal towns: steps lead down from a gate that lies higher than the town inside, and the waterfront street widens towards its gates, past the corner tower.

## [0.7.82]

- The gates of a village wall stand on the street itself. Before, a gate was placed at the middle of the 16 x 16 street piece, up to six blocks beside the path that leads out. Goes for stone walls, climbing walls and round palisades in newly explored land, and for walls that growing towns put up from now on.
- A walled village whose streets all end inside the wall has its gate where a street comes nearest to the wall, not always in the middle of the north side.

## [0.7.80]

- Villages on steep hillsides can come with a stone wall now. It is the climbing wall of towns that grew their own: level from tower to tower, stairs where the slope is steep, the strongest tower at the highest point, a gate for every street that leaves. Before, such a village never had one. Shows up in newly explored land; razed villages on steep ground still have no wall.
- A round palisade no longer runs through a house that stands a little apart from the village: it goes round that house too, or stops at it where it cannot.

## [0.7.79]

- Villages that come with a stone wall now have the same gatehouses as towns that grew their own: two roofed towers, or one tall tower in the desert, with a portcullis, open gate leaves and a ladder up to the wall walk. A gate keeps its plain opening where there is no room for towers. Shows up in newly explored land.
- The gatehouse of a village's main street is wide enough for a wagon with its team.
- On a slope the door to a gatehouse's ladder is at the height of the ground beside it, no longer half buried. This goes for grown towns too.
- Great towers and castles keep clear of the gates.

## [0.7.78]

- Internal: the new town wall can also be built chunk by chunk, for walls that generate with a village. Nothing changes in the game yet.

## [0.7.77]

- Town walls are redone after real hill towns. The wall walk runs level from one tower to the next and changes its height at a tower; only where the ground is too steep does it climb in stairs.
- Towers are round and stand about 50 blocks apart instead of 20. The walk goes through a room in each, with a ladder up to the battlements. The strongest tower stands at the highest point, under a roof.
- Two streets that leave a town side by side no longer get two big gatehouses next to each other: the second is a plain arch.
- The road through a gate on a slope is graded further, so it no longer ends in a ledge.

## [0.7.76]

- New worlds are made faster: places for bridges, mines and harbours are looked for on several processor threads, and neighbouring ground heights are worked out together. Settings `parallelOwnSites` and `keepNoiseCells`; the world comes out the same.
- Placing river banks and dry-land discs costs less per block.

## [0.7.75]

- Stone town walls run diagonally past water, cliffs and hills in a few straight stretches, instead of stepping back and forth. Towers stand only at real corners, and a road that arrives at a slanting stretch gets a way through. Walls that already stand keep their shape.

## [0.7.74]

- Ruins keep the shape of what they were. One end of a ruined building still stands to its roof line, and from there the walls break down to the ground, so you can tell a house, a hall or a tower from far away. Some small houses are still burnt to their foundations.
- Ruined windmills keep the bare arms of their sails, two of them broken, with a few rags of cloth.
- Ruined water mills keep a broken wooden wheel standing in the mill race, a little larger than the working one.

## [0.7.73]

- The main gates of a town's stone wall have roofed towers now, like the smaller gates over country roads. In the desert it is one tall gate tower.

## [0.7.72]

- A country road that runs through a stone town wall gets a real gate: a wide arch with a raised portcullis, battlements over it, and a tower with a steep roof on each side. Before, it was just a hole in the wall under a beam.
- A street that leaves the town close to that gate gets a plain arch, so the two no longer compete.

## [0.7.71]

- Castles in village stone walls are lived in: four guards (with the Guard Villagers mod) and one small chest at the top of the keep. Settings `castleGuards` and `castleChest`. Castles left in ruins have neither.

## [0.7.70]

- For mods: `WallApi.walled` tells whether a village has a palisade or a stone wall, and `WallApi.wallAt` whether that wall stands in a column. Sieges use it to break the wall and nothing beside it.

## [0.7.69]

- A razed village can hold the ruin of a landmark: with Growing Villages installed, a church, a bell tower or a bathhouse. It stands on free, dry, level ground among the houses or beside them.

## [0.7.68]

- Village houses at a river or lake stand on ground. Before, a house whose floor lies one block above the water hung over it. Swamp villages keep their stilts. Frozen lakes count as water too.
- River banks and dug-out ponds are filled inside walled villages too, not only in villages without a wall.
## [0.7.67]

- For mods: `WallApi.palisadePlan` tells what ground a raised palisade would take before it is built, and `WallApi.palisadeGround` where a standing one runs.

## [0.7.66]

- A razed village that had a wall still has what is left of it: breaches down to the ground, a ragged mossy top, broken towers, the shell of its castle, and a stub on either side of each gate. Palisades stand as charred posts, without their walkways and roofs. Setting: `ruinedWalls` in `tradewind_lib-walls.toml` (on).
- The stairs of a stone wall stand on earth where the ground dips under them.

## [0.7.65]

- Villages no longer put houses on water. A village beside a lake or across a river leaves out the houses that would stand in it, and streets that would only run out into the water. Fishing huts, docks, water mills and bridges stay, and so do swamp houses on stilts.

## [0.7.64]

- For mods: a standing village's round palisade can be raised to a higher stage, or given to a village that has none (`WallApi.raisePalisade`, `WallApi.palisadeStage`). It is planned anew round the houses, leaves everything players built alone, and is remembered with the village.
- A round palisade that was taken down is forgotten: no road gate is cut for it any more.

## [0.7.63]

- A village's stone wall can have a small castle built into it: its own walled yard with four round towers, a gate to the village and a tall keep with a hall, a store and a fighting top.
- Great round towers with pointed roofs can stand in the wall too. The wall's walk goes on through castles and towers, so you can walk the whole wall.
- Settings: how often a stone wall gets a castle, and the most great towers (`tradewind_lib-walls.toml`).

## [0.7.62]

- Palisades are round and follow the village and its shore, instead of a rectangle. They come in four stages: a single row of posts; the same with a tower or two; a double row with a walkway, towers, stakes and a watchtower; and a stronghold with roofed gatehouses and blockhouses. Bigger villages get the higher stages.
- A small wooden fort with its own ring, walkway and lookout can stand in the line of a village's palisade, also where the rest of it is a plain row of posts.
- Stairs lead up to the walkways beside the gates, so guards and players can walk and shoot from the wall.
- Settings: lowest and highest stage, and how often a palisade gets a fort (`tradewind_lib-walls.toml`).
- Taking a palisade down follows the wall's own line, also where it bends round water.

## [0.7.61]

- Village walls follow the shore. A stone wall goes round water and cliffs in a few long steps with a tower at each corner, a palisade in small steps close to the water's edge. Where there is no land to stand on, the stone wall ends at the shore with a tower and leaves the water open.
- A palisade closes the step where the ground beside it jumps up.
- A road that reaches a village wall over a bridge gets its gate too, and the gap between bridge and wall is closed.
- A road that reaches a big village wall far from any street gets a gate on to the grass inside, instead of ending at a shut wall.

## [0.7.60]

- Road mods can ask where a village's wall stands, so a road can run right up to it. Caravan Roads 3.13.4 does.
- A road that reaches a village wall now gets a gate even where the street inside ends a few blocks short of the wall: the road is paved on to the street. Before, a gate opened only where road already stood on both sides.

## [0.7.58]

- Town walls let country roads through: an opening as wide as the road between two towers, or a wide timber gate in a palisade. No corner, tower or gatehouse stands on a road.
- Taking a palisade down also removes gate frames of any width.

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
