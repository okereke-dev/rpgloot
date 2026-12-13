# Changelog

## 0.17.2

- The fighter who lands the final blow can earn a second random Hero or Legendary gear piece.

## 0.17.1

- The Dragon’s Wake can award the Dragon Egg to the top damage dealer, announce the final blow and launch one harmless firework. The persisted result closes the event early.
- Timed dragon events can award each eligible fighter one randomly selected Hero or Legendary weapon or armor piece.

## [0.17.0] — 2026-12-13

### Added
- **Rarity tags** (`rarity-tags`, off by default): each rarity (and artifacts) can show as a badge glyph from a resource-pack font instead of the plain word — in the item's rarity line and in drop announcements. The glyph is written with its font directly, so it does not depend on another plugin parsing tags inside items.
- `rarity-tags.colors`: optional item-name colors per rarity and for artifacts (works with tags off too).
- `<rarity_tag>` placeholder in raffle/event messages (badge, or the colored word when tags are off).
- **Existing items restyle themselves** (`rarity-tags.update-existing-items`, default on) on join, inventory open and pickup: only the rarity line and name/set colors change, never stats or data.

## [0.16.0] — 2026-12-12

### Added
- **Boss raffle** (`boss-raffle.<boss>`, off by default; Ender Dragon first). The boss weapon is no longer dropped for whoever grabs it: one participant wins it at random (1 in N) and gets it straight into their inventory (feet if full; on respawn if dead). Participants are the players in the boss's world (optional `radius`), not spectators, not AFK (`afk-minutes`), optionally only those who hit the boss (`require-damage`; End Crystal hits count with `crystal-hits-count`). Event rewards use the same participant list. Rarity from `rarity-weights` (default HERO 70 / LEGENDARY 30). MiniMessage announcement plus optional console `commands`.
- **Boss events** (`events.<id>`): during a time window (`start`/`end`, ISO-8601) the raffle uses a fixed `rarity` (e.g. LEGENDARY) and every participant gets `reward-commands` once per event, plus `bonus-commands` when at least `bonus-min-players` fought. `max-raffles` (default 1) limits how many kills count as the event; later kills use the normal raffle.
- **`/rpgloot raffles`** (`rpgloot.command.raffles`, op): last 10 draws with fighters, winner and item. History and pending deliveries live in `raffles.yml`.

## [0.15.0] — 2026-11-29

### Changed
- **Built for Paper 26.3 and Java 25** (was compiled against Paper 1.20.4 / Java 21). `api-version: '26.3'`.
- Uses Paper 26's attribute names (`ARMOR`, `ATTACK_DAMAGE`, `MAX_HEALTH`… without `GENERIC_`) and `PotionEffectType.SLOWNESS`; these no longer rely on Paper's legacy-plugin remapping.
- Build CI on pushes and pull requests to `master`, with the jar as an artifact.

## [0.14.4] — 2026-07-15

### Fixed
- **Enable crash on Paper 26** — `Villager.Profession` is no longer a Java enum; `EnumSet` / enum `valueOf` in `VillagerTradeListener` aborted `onEnable` (then masked by the disable NPE). Now uses `HashSet` + static profession constants.
- **Particle renames on Paper 26** — `ParticleEffects` resolves DUST/REDSTONE, EXPLOSION/EXPLOSION_NORMAL, etc. by name.

## [0.14.3] — 2026-07-15

### Fixed
- **Null-safe `onDisable`** — if `onEnable` fails before `SetListener` is created, disable no longer throws NPE (was masking the real enable error).
- **Chest debug particles on Paper 26** — resolve `Particle.DUST` / `REDSTONE` at runtime.

## [0.14.2] — 2026-07-15

### Added
- **Virgin chest debug** — `/rpgloot debug chests` toggles per-player markers (green dust = recognized RPGLoot table still unopened; yellow = other loot table). Looking at a container shows virgin vs already-generated on the action bar. Opening a virgin recognized chest pings nearby debug players with table key + whether ensure-gear ran. `/rpgloot debug scan [radius]` lists nearby virgin containers. Permission: `rpgloot.command.debug`.

## [0.14.1] — 2026-07-15

### Changed
- **Default `structure-loot.extra-rolls` is now `0`.** Gear frequency relies on `ensure-gear` (adds only weapon/armor/tool from native re-rolls) so chests do not duplicate food/ingots/etc. Set `extra-rolls: 1+` only if you want denser non-gear loot too.

## [0.14.0] — 2026-07-15

### Added
- **Ensure gear in structure chests** — if base + `extra-rolls` still produced no weapon/armor/tool, `structure-loot.ensure-gear` re-rolls the same vanilla `LootTable` (up to `attempts`, default 8) and adds only gear stacks from the first successful roll. Native materials only — no custom `ItemPools` inject. Same pipeline for vault/trial loot.
- **Chest capacity trim** — when merged loot exceeds 27 stacks, non-gear is removed first so gear is preserved.

### Note
- Gear **frequency** = `extra-rolls` + `ensure-gear`. Gear **rarity** remains `rarity-weights` + `structure-loot.max-rarity` (unchanged).

## [0.13.0] — 2026-07-15

### Added
- **Native structure-chest density** — `structure-loot.extra-rolls` re-rolls the same vanilla `LootTable` via `populateLoot` (native pools/weights) and merges into the chest before RPGLoot convert. Default `1` (~denser chests). `luck-bonus` is available but most vanilla structure tables ignore luck (`bonus_rolls`/`quality` often 0). Also applies to vault/trial `BlockDispenseLootEvent` loot.

## [0.12.0] — 2026-07-15

### Added
- **Villager smith trades convert to RPGLoot.** Toolsmith, weaponsmith, and armorer offers with weapons/armor/tools become RPGLoot items (axes as `AXE_TOOL`). Max rarity is always **Rare** — Hero and Legendary stay drop/chest only. Config: `villager-trades`.

## [0.11.0] — 2026-07-15

### Added
- **Tools drop from mobs** — death drops and mob-equip now roll tools (pick/shovel/hoe/woodcutting axe/rod) via `drop-weights` (default 70% weapon / 15% armor / 15% tool). Same full rarity roller as weapons, so **Legendary tools** can appear from kills (craft still caps Legendary out).
- **Vault / trial-spawner loot converts** — `BlockDispenseLootEvent` converts gear from vault unlocks and trial rewards using the same `structure-loot.max-rarity` keys (including ominous reward tables).
- **Archaeology converts tools** — brushing suspicious sand/gravel converts iron axes / wooden hoes (and any other gear) with max rarity from `structure-loot.max-rarity.archaeology` (default Rare).

### Changed
- Shared `LootConvert` helper for chest / vault / archaeology conversion (axes always `AXE_TOOL`).

## [0.10.0] — 2026-07-15

### Added
- **Crafted tools are always RPGLoot.** Pickaxes, shovels, hoes, fishing rods, and axes from the crafting table (and the Crafter block when available) become RPGLoot tools with tool stats. Crafted axes are **woodcutting tools** (`AXE_TOOL`), not combat axes. Configurable under `tool-crafting`: wood/stone/gold/iron cap at **Rare**; diamond/netherite at **Hero**; **Legendary is loot-only** (never from craft).
- **Structure chests convert tools too** — vanilla picks/shovels/hoes/rods/axes in recognized loot tables become RPGLoot (axes as `AXE_TOOL`). Rarity still uses the structure `max-rarity` cap (can be Legendary from End/Ancient City).
- **Netherite smithing** preserves an existing tool's RPGLoot rarity when upgrading; vanilla tools upgraded to netherite get a craft-tier roll capped at Hero.

## [0.9.2] — 2026-07-15

### Changed
- **Structure chests convert vanilla gear instead of injecting extras.** When a recognized structure loot table generates a weapon or armor piece, that exact item is turned into RPGLoot (same material, rarity capped by `structure-loot.max-rarity`). Removed `inject-chance` / `max-items` / `extra-item-chance` / `armor-chance` — no more separate roll that invents gear Minecraft didn't place. Tools (pickaxe/shovel/hoe/rod) stay vanilla. If a chest rolls no weapon/armor, it gets no RPGLoot gear.

### Note for existing servers
- `ConfigMerge` does not delete obsolete keys. Old `structure-loot.inject-chance` (and related) entries may remain in your live `config.yml` but are **ignored**. You can delete them by hand for clarity.

## [0.9.1] — 2026-07-15

### Changed
- **Structure chest loot feels denser and less "trashy".** `structure-loot.inject-chance` raised `0.45` → `0.75`; chests can inject up to **2** items (`max-items` + `extra-item-chance: 0.30`); each item has a `35%` chance to be armor instead of a weapon. Early structures (dungeon/mineshaft/shipwreck) now cap at `RARE` instead of `UNCOMMON`. Weapon pools for chests no longer roll wood/stone — mid-tier structures use iron/gold, high-tier use iron→diamond (still no netherite). Many previously unrecognized loot tables are now covered (bastion non-treasure, buried treasure, nether bridge, village smiths, trial chambers, etc.).

### Note for existing servers
- `ConfigMerge` only **adds missing keys** — it does not overwrite values you already have. After updating the jar, raise `structure-loot.inject-chance` (and related keys) manually in your live `config.yml`, or delete those keys so the new defaults merge in.

## [0.9.0] — 2026-07-13

### Added
- **Armor now has its own multiplier range** (`rarity-multipliers.<tier>.armor`), separate from weapon damage — a 10-20% bonus meant for weapons was nearly invisible on low-base-armor pieces like helmets/boots. Armor ranges from +15% (Common) to +60-85% (Legendary), tuned so the improvement is clearly felt on every piece, not just chestplates.
- **Structure loot max-rarity is now configurable** (`structure-loot.max-rarity` in `config.yml`) instead of hardcoded in Java — tune per-structure rarity caps, or recognize additional loot tables, without recompiling.

## [0.8.3] — 2026-07-13

### Fixed
- **Only one piece of a full armor set was actually granting armor.** Every armor piece's `GENERIC_ARMOR` `AttributeModifier` used the exact same fixed UUID (`rpgloot_armor`) regardless of which piece it was. Minecraft's attribute system only keeps one active modifier per UUID — when a player wore a full 4-piece set, all four pieces collided on that identical UUID and only one of them actually contributed to the player's armor value, instead of all four summing together. A "Legendary" full iron set could show barely more armor than a single piece, let alone more than plain vanilla iron. Same collision affected weapon damage/speed (harmless in practice, since only one weapon is ever held) and the HEALTH_BOOST/SPEED_BOOST/LUCK_BOOST bonus stats (real impact: two pieces rolling the same bonus stat would silently drop one). Modifier UUIDs are now keyed per-material, so every equipped piece contributes independently. Same caveat as v0.8.2 — only affects newly generated items, not gear already in inventories.

## [0.8.2] — 2026-07-13

### Fixed
- **RPGLoot weapons and armor were far weaker than plain vanilla gear.** `ItemRarityService` computed each item's attack damage/speed/armor bonus as *only the increment over vanilla* (e.g. `+0.3 armor` for an Uncommon iron piece) and applied that as the item's sole custom `AttributeModifier`. Minecraft replaces — not stacks — an item's intrinsic material attribute with any custom modifier you add, so the item ended up granting just that tiny increment instead of vanilla-plus-bonus (an Uncommon Iron Chestplate was granting ~0.3 armor instead of ~6.3). This affected every weapon and armor piece ever generated, at every rarity, via both normal drops and Artifacts. Newly generated items (from a fresh kill, chest, or `/rpgloot get`) now correctly carry the full vanilla-plus-bonus value. **Items already in player inventories (or already worn by mobs) keep their old, too-weak values baked in** — only re-rolling/re-obtaining the item fixes it, there's no automatic migration for existing items.

## [0.8.1] — 2026-07-13

### Added
- **`config.yml` now auto-merges new keys on startup/`/rpgloot reload`** instead of only writing a default file when it's entirely missing. Any key added by a newer plugin version is filled in automatically without touching anything you've already customized. (New `ConfigMerge` utility, uses Bukkit's own `setDefaults`/`copyDefaults` mechanism.) Trade-off: the first merge strips the file's comments (values are all preserved exactly, comments are not — a `YamlConfiguration` limitation).

## [0.8.0] — 2026-07-13

### Changed
- **Loot visibility pass**, based on tester feedback that loot felt too rare: `drop-chance` raised `0.08` → `0.20` and `structure-loot.inject-chance` raised `0.25` → `0.45`. Rarity weights and the RPGMood level-floor system are untouched — this only makes *something* appear more often, not makes good items easier to get.

### Added
- **Mobs can now spawn already wielding/wearing a real RPGLoot item** (`mob-equip`, 15% chance per eligible hostile non-boss mob) — visible loot signal before a kill even happens, separate from and additive to the on-death drop-chance above. Reuses `LootListener`'s existing tier/pool/rarity-floor logic as-is, so this doesn't add a second rarity system to balance. If the mob dies, the item it's wearing is what drops (its equipment slot's drop chance is set to 100%).

## [0.7.1] — 2026-07-12

### Changed
- Java package renamed `com.ricardo.*` → `com.okereke.*`. No functional change — the cross-plugin `PersistentDataContainer` keys (`rpgmood:*`, `rpgloot:*`) are plugin-name-based, not package-based, so RPGMood's soft-integration is unaffected.

## [0.7.0] — 2026-07-12

### Added
- **RPGMood achievements integration** — exposes two new soft-integration hooks for other plugins (namely RPGMood) to read via `PersistentDataContainer`, no dependency either way:
  - `rpgloot:active_set_rarity` — written on the *player* while a full 5-piece set bonus is active (value is the set's rarity), cleared when it stops being full (`SetTracker.recalculate()`)
  - Distinct Artifacts found are now tracked per-player (`PlayerStats.artifactsFound`, persisted to `playerstats.yml` as `artifacts-found`), recorded in `LootListener` alongside the existing Legendary-found tracking

## [0.6.0] — 2026-07-05

### Added
- **RPGMood integration** — if RPGMood is installed, mobs it scales carry a `rpgmood:level` PersistentDataContainer tag; RPGLoot now reads that level and raises the minimum rarity floor for the drop based on configurable thresholds (`rpgmood-integration` in `config.yml`). No dependency between the two plugins, no effect if RPGMood isn't installed.

## [0.2.0] — 2026-06-30

### Added
- **Armor** — helmets, chestplates, leggings, boots now drop from hostile mobs (20% of all drops)
  - Rarity scales defense via flat ADD_NUMBER modifier — complementary to enchantments
  - Armor bonus stats: Thorns Chance, Dodge Chance, Damage Reduction, Health Boost, Speed Boost, Fall Reduction, Night Vision Chance
  - Health Boost and Speed Boost applied as passive attribute modifiers on the item
  - Night Vision Chance has a 10-second cooldown to prevent spam during bleed ticks
- **Tools** — pickaxe, shovel, hoe, fishing rod, woodcutter axe (AXE_TOOL) supported via `/rpgloot` command
  - Tool bonus stats: Fortune Boost, XP Boost, Auto-Smelt Chance, Replant Chance, Luck Boost, Double Catch Chance
  - Auto-Smelt converts ores and wood to smelted output on break
  - Replant auto-plants crops after breaking them (1 tick delayed)
  - Luck Boost applied as passive LUCK attribute modifier (improves vanilla fishing loot tables natively)
  - Double Catch fires on PlayerFishEvent to duplicate the catch
- **Mob-specific weapon pools** — mobs now drop weapons fitting their playstyle
  - Skeleton / Stray → Bow
  - Drowned → Trident
  - Pillager → Crossbow
  - Piglin / Brute / Zombified Piglin → Golden weapons / Crossbow
  - Wither Skeleton → Sword
  - Vindicator → Axe
  - All others → full weapon pool
- **Boss drops** — guaranteed RPGLoot items from bosses with configurable rarity range
  - Warden → Rare–Legendary (100%)
  - Wither → Rare–Legendary (100%)
  - Elder Guardian → Rare–Hero (80%)
  - Ender Dragon → Rare–Legendary (100%)
  - Elder Guardian caps at Diamond; all other bosses can yield Netherite
- **Structure loot** — vanilla structure chests have a 25% chance to contain an RPGLoot weapon (no Netherite)
  - Dungeon / Mineshaft → up to Uncommon
  - Desert Pyramid / Jungle Temple / Stronghold → up to Rare
  - Pillager Outpost / Ruined Portal / Woodland Mansion / Bastion Remnant → up to Hero
  - End City / Ancient City → up to Legendary
- **New config sections** — `structure-loot` (enabled + inject-chance) and `boss-drops` (per-boss chance + min-rarity + max-rarity)
- **AXE_TOOL** — woodcutter axe as a separate type from combat axe, distinguishable via PDC `item_category`
- `/rpgloot get/getall` — now supports all new types: helmet, chestplate, leggings, boots, pickaxe, shovel, hoe, fishing_rod, axe_tool
- **Mob material tier system (ceiling model)** — mobs drop weapons/armor made of materials up to their tier cap, never above
  - T1 Overworld basic mobs → up to Iron
  - T2 Overworld structure mobs (Pillager, Vindicator, Witch, Evoker, Ravager) → up to Golden
  - T3 Nether + End mobs → up to Diamond
  - Bosses only → up to Netherite
- **Weighted mob weapon pools** — 70% chance of mob's signature weapon type, 30% generic tier pool

### Changed
- Common rarity now grants a fixed +5% damage/defense bonus (was identical to vanilla stats); all rarities now show real stat lines in lore
- Armor drops reduced from 35% to 20% of total mob drops (weapons remain 80%)
- Structure loot inject chance reduced from 40% to 25%
- Netherite weapons are now boss-exclusive — no longer appear in regular mob drops or structure loot
- `rarity-weights` in config are now auto-normalized if they don't sum to 100 (warning logged)
- `RolledStat.deserialize()` now returns null on corrupted PDC data instead of crashing

## [0.1.1] — 2026-06-29

### Fixed
- Bleeding now has a proper proc chance (20–75% by rarity) instead of always triggering on every hit
- Bleeding damage per tick is now derived from weapon base damage × rarity factor, not from random hit damage — makes it predictable and weapon-tier consistent
- Bleed ticks no longer apply knockback, which was causing mobs to freeze/bounce in place
- Damage numbers no longer round small values to 0 — values under 10 show one decimal (e.g. `0.3`, `♥ +0.2`)
- Bleed re-hit on same target now correctly cancels the previous bleed before starting a new one
- Bleed ticks no longer re-trigger bonus stats (lifesteal, crit, etc.) on the attacker

### Added
- `damage-numbers` config option — set to `false` to disable floating damage numbers
- Damage numbers pop-in animation: numbers scale in quickly then rise, crits scale larger

## [0.1.0] — 2026-06-29

Initial release.

### Features
- 5 rarity tiers: Common, Uncommon, Rare, Hero, Legendary
- Supported weapons: swords, axes, tridents, maces, bows, crossbows
- Rarity scales attack damage and attack speed via flat ADD_NUMBER modifiers — enchantments unaffected
- Random RPG-style weapon names generated per weapon type
- Bonus stat system with unique pools per weapon type:
  - Sword / Axe: Lifesteal, Crit Chance, Knockback, Bleeding
  - Trident: Lifesteal, Crit Chance, Riptide Speed, Lightning Strike
  - Mace: Lifesteal, Knockback, Smash Radius, Fall Damage Bonus
  - Bow: Arrow Damage, Flame Chance, Arrow Punch, Multishot
  - Crossbow: Arrow Damage, Piercing, Multishot, Charge Speed
- Weapons obtainable only via hostile mob drops (no crafting)
- Floating damage numbers using TextDisplay with client-side interpolation
- Particle effects for crit, bleed ticks, lifesteal, and smash radius
- Admin command `/rpgloot get [rarity] [material]`, `getall [type]`, `stats`

### Configuration (`config.yml`)
- `drop-chance` — probability per kill (default 0.08)
- `rarity-weights` — percentage weights per tier, must sum to 100
- `stat-display` — `percentage` / `absolute` / `mixed`
