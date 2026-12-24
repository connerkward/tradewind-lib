# Tradewind Lib

Shared logic for the Tradewind village mods. Adds no blocks, items or structures of its own. Required by Tradewind: River and
Canal Villages today; the other village mods, Harbor and the road mods will move their shared parts here.

Today it holds the structure-start veto (`StartVeto.check`: keep-area buffer, major-structure spacing, ghost-rival existence,
no floating on water, ocean-adjacent, site relief/wetness, W1 surface-water for third-party surface structures such as the illager
labyrinth, Lost Cities rule), its Mixin on `Structure.generate`, the keep-area table reader, the Lost Cities soft link, the river-bank
ground under villages that stand beside a river (`VillageBank`), leaving out village houses that would stand on water (`siting.DryHouses`), and the headroom and support-taper helpers.

The veto reads its tunables through `VetoSettings`; the mod that owns the config file registers it with
`TradewindLib.setSettings`. MIT licensed.

## Building
`./gw build` (JDK 21) writes `build/libs/tradewind-lib-neoforge-1.21.1-<version>.jar`. The palette table and bridge look rules ship as
`src/main/resources/tradewind/`.
