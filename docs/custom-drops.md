# External custom item drops

RPGLoot can add items created by external plugins to mob death drops without applying RPGLoot's procedural equipment generation. The bundled `custom-drops.yml` starts with `drops: {}`, so custom drops are opt-in and do not change existing servers' loot.

## CraftEngine

Install CraftEngine alongside RPGLoot. CraftEngine is an optional dependency; RPGLoot continues to load when it is absent, and its definitions stay inactive until it is available. Item identifiers are resolved by CraftEngine and generated using its item definition, preserving the external item's metadata. RPGLoot only changes the stack amount when applying configured quantity.

Each definition is placed under `drops` in the server's `plugins/RPGLoot/custom-drops.yml`:

| Key | Required | Meaning |
|---|---|---|
| `enabled` | no | Whether the definition is active; defaults to `true`. |
| `provider` | yes | Provider name. Currently `craftengine`. |
| `item` | yes | Namespaced provider item ID, such as `friendlyoaks:blank_scroll`. |
| `rarity` | no | RPGLoot classification (`COMMON`, `UNCOMMON`, `RARE`, `HERO`, `LEGENDARY`); defaults to `COMMON`. It does not alter the item or its configured chance. |
| `chance` | yes | Independent probability in percent, inclusive range `0`–`100`. |
| `min-quantity`, `max-quantity` | no | Inclusive quantity range, defaults to `1` each; valid range is `1`–`64`. Oversized quantities are split into legal item stacks. |
| `entities` | yes | Bukkit entity type names eligible for this definition. |
| `worlds` | no | Exact world names; empty means any world. |
| `spawn-reasons` | no | Optional allow-list of Paper spawn-reason names; empty means all except farming/admin reasons. Generic `CUSTOM`/`DEFAULT` reasons are accepted only for opted-in bosses. |
| `require-player-kill` | no | Require a player killer; defaults to `true`. |
| `require-combat-participation` | no | Require direct player kill attribution; defaults to `true`. Player projectile kills are supported through Bukkit's killer attribution. |
| `looting-bonus-per-level` | no | Additional percentage points per Looting level; defaults to `0` (disabled). |
| `allow-bosses` | no | Permit boss entity types; defaults to `false`. A player kill and the boss-drop permission are still required by default. |

Spawner, spawn-egg, dispenser-egg, trial spawner, ominous item spawner, command, and unavailable/unknown spawn reasons are rejected even when `spawn-reasons` is empty. Generic `CUSTOM` or `DEFAULT` origins are only permitted for explicitly opted-in bosses (`allow-bosses: true`); this supports plugin-driven legitimate Ender Dragon respawns while command summons remain rejected. Player-built Withers (`BUILD_WITHER`) are accepted for opted-in bosses. To customize eligible spawn origins, set `spawn-reasons` explicitly; the farming/admin deny-list remains enforced.

Definitions are validated before replacing the active registry. Invalid probability, quantity, entity type, rarity, item ID, or missing CraftEngine item disables only that definition. A malformed YAML reload keeps the last valid registry. Each enabled definition rolls independently, and RPGLoot rarity/equipment multipliers do not affect custom drops.

## Friendly Oaks Travel Scrolls (opt-in example)

The complete example is at [`examples/custom-drops-friendlyoaks.yml`](../examples/custom-drops-friendlyoaks.yml). Copy its `drops` section into `custom-drops.yml` only if you want to enable these drops. It does not configure scroll activation, teleportation, resource packs, or RPGMood.

## Administration

- `/rpgloot customdrops` lists provider availability and loaded definitions.
- `/rpgloot customdrops validate` validates and safely reloads the definitions.
- `/rpgloot customdrops entity <type>` lists definitions indexed for an entity type.
- `/rpgloot customdrops simulate <id>` rolls the configured probability without creating or dropping an item.
- `/rpgloot reload` reloads the main and custom drop configuration.

These diagnostics require `rpgloot.command.customdrops` (granted by `rpgloot.admin`). Set `custom-drops-debug: true` in `config.yml` to log successful custom-item drops.
