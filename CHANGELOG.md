# Changelog

All notable changes to Integrare are documented here. Format loosely follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [1.0.0] - 2026-12-20

First stable release. Extracted from [CharmedChars](https://github.com/badbabywentaway/CharmedChars)
and generalized into a standalone library.

### Added
- `ItemCatalog`: a provider-neutral description of a plugin's items, blocks,
  recipes, and textures, installed into whichever of ItemsAdder, Oraxen, Nexo,
  or the built-in Native provider is present on the server.
- `CatalogItem.Armor` and `CatalogItem.Furniture`, with a worn-layer texture
  convention per provider (ItemsAdder's `equipments:` block, Oraxen's
  filename-convention armor layers, Nexo's explicit `CustomArmor` layers).
- `CatalogItems`: a cached `/give`-style item lookup, and `CatalogGiveCommand`,
  a reusable command built on it.
- `SlotRegistry`, so multiple Integrare-based plugins on the same server don't
  collide on custom model data or note block state numbering.
- Setup/runtime warnings for every previously-silent capability gap: a recipe
  referencing a vanilla material unavailable on the running server version,
  ItemsAdder's lack of a stonecutter recipe type, and each of Native's
  deliberate limits (see below).
- The Native fallback is now deliberately limited as an incentive to use a
  premium provider: no armor, no furniture, only shaped/shapeless recipes (no
  furnace or stonecutting), and custom blocks capped at 256
  (`NativeSetup.MAX_NATIVE_BLOCKS`). Each limit logs a warning naming what was
  skipped.

### Fixed
- `OraxenSetup.appendArmor` referenced a worn-skin equipment asset under the
  item's own plugin namespace (`$namespace:<id>`), but Oraxen's
  filename-convention scanner always generates that asset under the
  `oraxen:` namespace regardless of which plugin's pack the source texture
  came from. Worn armor now correctly references `oraxen:<id>`.
- `CatalogItems.get()` threw an unhandled `NullPointerException` instead of
  returning `null` whenever the active provider had no item for a requested
  id (e.g. Native + armor/furniture, or any provider queried before setup has
  run) — `ConcurrentHashMap.putIfAbsent` rejects null values, and the
  previous implementation relied on it via `getOrPut`.

### Compatibility
- Targets Paper. All four providers verified live on Minecraft 26.3.
- On Minecraft 26.4.x: Native, Oraxen (`1.222.1`+), and Nexo (`1.32`+, beta)
  all work. **ItemsAdder does not yet have a public 26.4-compatible build** —
  its `NativePackets` dependency refuses to run past 26.3, and its own code
  independently breaks against Paper's updated Adventure library on 26.4.
  None of these are Integrare bugs; every failure reproduces using each
  provider's own bundled example content.

[1.0.0]: https://github.com/badbabywentaway/Integrare/releases/tag/1.0.0
