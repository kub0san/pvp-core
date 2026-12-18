# pvp-core

An all-in-one Paper PvP plugin: competitive mechanics, kits, teleportation, combat-state tracking, and optional PvP world generation.

pvp-core bundles the mechanics that used to live in separate plugins into a single jar. Features are organised into modules with an ordered lifecycle, and each one can be toggled from `/pvpcore list`.

[![CI](https://github.com/kub0san/pvp-core/actions/workflows/ci.yml/badge.svg)](https://github.com/kub0san/pvp-core/actions/workflows/ci.yml)
[![License: GPLv3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)
![Java](https://img.shields.io/badge/Java-21%2B%20runtime%20%2F%20JDK%2025%20to%20build-orange.svg)
![Paper](https://img.shields.io/badge/Paper-1.21.11%E2%80%9326.4.1-lightgrey.svg)

## Overview

pvp-core is a single shaded jar for Paper PvP servers. It combines toggleable PvP mechanics, per-player kits with a GUI, teleport requests and random teleportation, API-only combat-state tracking, and an optional PvP world generator. Modules enable in dependency-derived order; optional integrations fail closed when their dependency is missing.

## Features

- **Kits** — per-player kits and ender chests, public/premade kits, kit rooms, sharing, transfer, regear, heal and repair.
- **Teleportation** — `/tpa`, `/tpahere`, `/tpaccept`, `/tpdeny`, `/tpcancel`, `/tphere`, `/back`, `/spawn`, `/setspawn` and `/rtp`, with region settings and a management GUI.
- **Combat Tag** — API-only combat-state tracking with optional logout penalty, smart triggers and respawn-anchor attribution.
- **PvP mechanics** — Faster Crystals, Shield Fixes, Consistent IPC, Knockback Sync, Anti-Totem-Ghost, and legacy projectile/ender-pearl behaviour.
- **World generation** — optional PvP world generator with biome and terrain profiles under the `pvp-core:*` namespace.

Optional dependencies fail closed: if PacketEvents, WorldGuard, Multiverse-Core or KnockbackSync are missing, the integrations that need them report as disabled and never behave as active.

### Server profiles

Run `/pvp-core profile <survival|practice|crystal>` to preset every feature toggle for your server type; `/pvp-core features` shows the current state. Profiles only write config values — every toggle stays individually editable afterwards (`/pvp-core toggle <mechanic>`, `enabled:` in each module config, `/pvp-core reload`). All bundled module configs ship with `enabled: false`, so every profile — including `crystal` — is opt-in: apply one explicitly with `/pvp-core profile`.

| Feature | survival | practice | crystal (opt-in) |
|---|---|---|---|
| Mechanics | Clumps + Consistent Durability only | Full packet set (crystals, shields, pearls, projectiles) | Crystal set: Faster Crystals, Shield Fixes/Sync/Stun, Anti-Totem-Ghost, Consistent IPC, Legacy Pearls, Consistent Durability, Clumps |
| Kits module | **off** | on (no load cooldown, overflow destroyed) | on (5s load cooldown, overflow drops) |
| Teleport / RTP | on | on | on |
| RTP queue (`/rtpq`) | **off** | on | on |
| Respawn | beds/anchors respected | server spawn | server spawn |
| Combat tag | on, teleports + kit actions blocked, logout drops loot | on, countdown only, no logout penalty | on, teleports + kit actions blocked, logout drops loot |
| World generator | on | on | on |

Notes for owners:

- Top-level `/heal` and `/repair` are gated by `perplayerkit.heal` / `perplayerkit.repair` (both default: op only). Grant those legacy nodes to your practice role if you want them player-facing. See the heal/repair split-brain note under [Commands & Permissions](#commands--permissions).
- While combat-tagged, only players explicitly granted `pvpcore.combat.bypass` (no default grant; OP does not include it) are exempt from teleport/kit-action blocking.
- Declared public kits ship with starter contents on a fresh install (seeded automatically; `/perplayerkit autosetup add-kits` reseeds missing ones).
- Kits storage is SQLite only (Linux/Windows x86_64).
- Upgrading: saved config values are preserved. The only default behaviour change on upgrade is that non-op players lose `/heal` and `/repair` unless you grant the permissions above.

## Requirements

- **Java 21+** at runtime (built with JDK 25, emits Java 21 bytecode)
- **Paper 1.21.11 – 26.4.1** (`api-version: '1.21.11'` in `plugin.yml`)
- Optional: PacketEvents 2.15.0, WorldGuard, Multiverse-Core, KnockbackSync

## Installation

Drop the shaded jar into your server's `plugins/` folder and restart. Release jars are attached to GitHub releases; a locally built jar is written to `build/libs/pvp-core-<version>.jar`, where `<version>` is the `version=` value in `gradle.properties` and `pvp-core` is `rootProject.name` in `settings.gradle.kts`. On first run the plugin generates its config files (see [Configuration](#configuration)).

## Configuration

On first run the plugin generates its config files in `plugins/pvp-core/`:

| File | Purpose |
|------|---------|
| `config.yml` | Main settings |
| `messages.yml` | MiniMessage message strings |
| `combat/config.yml` | Combat Tag settings |
| `kits/config.yml` | Kits and kit-room settings |
| `teleport/config.yml` | Teleport requests and warmups |
| `teleport/rtp.yml` | RTP regions and bounds |
| `rtp-gui.yml` | RTP management GUI |
| `worldgen/config.yml` | World generation profile |

Managed config files (root `config.yml`, `combat/config.yml`, `teleport/config.yml`, `worldgen/config.yml`) are written comment-preservingly and atomically, keep a timestamped `.bak-*` backup of the previous version, and migrate older schemas automatically (`config-version`). The remaining files are kept in sync with bundled defaults on enable; `/pvpcore reload` re-reads them. A legacy `plugins/PvPCore` folder is migrated to `plugins/pvp-core` on startup when the new folder does not exist.

## Commands & Permissions

The table below has 62 rows: the 53 top-level commands declared under `commands:` in `src/main/resources/plugin.yml`, plus 9 `/pvp-core` tree subcommands that have no top-level `plugin.yml` key (listed in their own subsection). Most kits and teleportation names are also registered under `/pvp-core <subcommand>`; those dual-path names are not double-counted.

Permission defaults below are from the `permissions:` section of `plugin.yml` unless noted as enforced in code. Legacy `perplayerkit.*` nodes are retained for compatibility alongside the unified `pvpcore.*` nodes.

### Core

| Command | Description | Permission (effective gate) |
|---------|-------------|-----------------------------|
| `/pvp-core` (aliases `/pvpcore`, `/pc`) | Manage PvPCore mechanics; bare invocation shows help | — at the root; per-subcommand gates in the `/pvp-core` subsection below |

### Teleportation

| Command | Description | Permission (effective gate) |
|---------|-------------|-----------------------------|
| `/tpa <player>` | Request to teleport to another player | — in `plugin.yml`; `pvpcore.teleportation.tpa` (default: true), checked in `TeleportCommands` |
| `/tpahere <player>` | Request another player to teleport to you | — in `plugin.yml`; `pvpcore.teleportation.tpahere` (default: true), checked in `TeleportCommands` |
| `/tpaccept` | Accept a teleport request | — in `plugin.yml`; `pvpcore.teleportation.tpaccept` (default: true), checked in `TeleportCommands` |
| `/tpdeny` | Deny a teleport request | — in `plugin.yml`; `pvpcore.teleportation.tpdeny` (default: true), checked in `TeleportCommands` |
| `/tpcancel` | Cancel your outgoing teleport request | — in `plugin.yml`; `pvpcore.teleportation.tpcancel` (default: true), checked in `TeleportCommands` |
| `/tphere <player>` | Instantly teleport a player to you | — in `plugin.yml`; `pvpcore.teleportation.tphere` (default: op), checked in `TeleportCommands` |
| `/back` | Return to your last location | — in `plugin.yml`; `pvpcore.teleportation.back` (default: true), checked in `TeleportCommands` |
| `/spawn` | Teleport to the server spawn | — in `plugin.yml`; `pvpcore.teleportation.spawn` (default: true), checked in `TeleportCommands` |
| `/setspawn` | Set the server spawn to your location | — in `plugin.yml`; `pvpcore.teleportation.setspawn` (default: op), checked in `TeleportCommands` |
| `/rtp [region]` | Teleport to a random safe location | `pvpcore.teleportation.rtp` (default: true); admin info/GUI gates use `pvpcore.teleportation.rtp.admin` (default: op) |
| `/rtpq [region\|leave]` | Join the 1v1 random teleport matchmaking queue | `pvpcore.teleportation.rtpq` (default: true) |

### Kits — player

| Command | Description | Permission (effective gate) |
|---------|-------------|-----------------------------|
| `/kit [slot\|settings]` | Open the kit menu, load a saved kit slot, or open the plugin settings (`settings` additionally requires `perplayerkit.editkitroom` or `perplayerkit.admin`) | `pvpcore.kits.use` (default: true) |
| `/copykit <code>` (aliases `/copyec`, `/copyenderchest`) | Copy a shared kit or ender chest by code | `perplayerkit.copykit` (default: true) |
| `/sharekit <slot> [player]` | Share a kit as a code, or request it from a player | `perplayerkit.sharekit` (default: true) |
| `/shareec <slot> [player]` (alias `/shareenderchest`) | Share an ender chest as a code, or request it from a player | `perplayerkit.shareenderchest` (default: true) |
| `/transferkits <player>` | Request to transfer all your kits and ender chests | `perplayerkit.transferkits` (default: true) |
| `/shareaccept [id]` | Accept a pending share request | `perplayerkit.copykit` (default: true) |
| `/sharedecline [id]` | Decline a pending share request | `perplayerkit.copykit` (default: true) |
| `/swapkit <slot>` | Swap two of your saved kit slots | `perplayerkit.swapkit` (default: true) |
| `/deletekit <slot>` | Delete a saved kit slot | `perplayerkit.deletekit` (default: true) |
| `/deleteec <slot>` (alias `/deleteenderchest`) | Delete a saved ender chest slot | `perplayerkit.deleteenderchest` (default: true) |
| `/publickit [id]` (aliases `/pk`, `/premadekit`) | Open the public kit menu, or load a public kit by id | `perplayerkit.publickit` (default: true) |
| `/k1` (alias `/kit1`) | Load saved kit slot 1 | `perplayerkit.kit` (default: true) |
| `/k2` (alias `/kit2`) | Load saved kit slot 2 | `perplayerkit.kit` (default: true) |
| `/k3` (alias `/kit3`) | Load saved kit slot 3 | `perplayerkit.kit` (default: true) |
| `/k4` (alias `/kit4`) | Load saved kit slot 4 | `perplayerkit.kit` (default: true) |
| `/k5` (alias `/kit5`) | Load saved kit slot 5 | `perplayerkit.kit` (default: true) |
| `/k6` (alias `/kit6`) | Load saved kit slot 6 | `perplayerkit.kit` (default: true) |
| `/k7` (alias `/kit7`) | Load saved kit slot 7 | `perplayerkit.kit` (default: true) |
| `/k8` (alias `/kit8`) | Load saved kit slot 8 | `perplayerkit.kit` (default: true) |
| `/k9` (alias `/kit9`) | Load saved kit slot 9 | `perplayerkit.kit` (default: true) |
| `/ec1` (alias `/enderchest1`) | Load saved ender chest slot 1 | `perplayerkit.enderchest` (default: true) |
| `/ec2` (alias `/enderchest2`) | Load saved ender chest slot 2 | `perplayerkit.enderchest` (default: true) |
| `/ec3` (alias `/enderchest3`) | Load saved ender chest slot 3 | `perplayerkit.enderchest` (default: true) |
| `/ec4` (alias `/enderchest4`) | Load saved ender chest slot 4 | `perplayerkit.enderchest` (default: true) |
| `/ec5` (alias `/enderchest5`) | Load saved ender chest slot 5 | `perplayerkit.enderchest` (default: true) |
| `/ec6` (alias `/enderchest6`) | Load saved ender chest slot 6 | `perplayerkit.enderchest` (default: true) |
| `/ec7` (alias `/enderchest7`) | Load saved ender chest slot 7 | `perplayerkit.enderchest` (default: true) |
| `/ec8` (alias `/enderchest8`) | Load saved ender chest slot 8 | `perplayerkit.enderchest` (default: true) |
| `/ec9` (alias `/enderchest9`) | Load saved ender chest slot 9 | `perplayerkit.enderchest` (default: true) |
| `/enderchest` (alias `/ec`) | Open the ender chest viewer | `perplayerkit.viewenderchest` (default: true) |
| `/regear` (alias `/rg`) | Regear to your last loaded kit | `perplayerkit.regear` (default: true) |
| `/heal` | Heal yourself | `perplayerkit.heal` (default: op) — see split-brain note below |
| `/repair` | Repair your gear | `perplayerkit.repair` (default: op) — see split-brain note below |

### Kits — admin/staff

| Command | Description | Permission (effective gate) |
|---------|-------------|-----------------------------|
| `/perplayerkit <subcommand>` | Kits admin: autosetup, migrate, import, location, about | `perplayerkit.admin` (default: op) |
| `/aboutperplayerkit` | Version and licence info | — in `plugin.yml` (the `/pvp-core` path requires `pvpcore.kits.staff`; see notes) |
| `/kitroom` | Manage the kit room | `perplayerkit.admin` (default: op) |
| `/inspectkit` | Inspect a player's saved kit | `perplayerkit.staff` (default: op) |
| `/inspectec` | Inspect a player's saved ender chest | `perplayerkit.staff` (default: op) |
| `/savepublickit <id>` | Save your inventory as a public kit | `perplayerkit.admin` (default: op) |
| `/purgeitem <item> <all confirm\|player ...>` (alias `/purgeitems`) | Purge an item type from stored kits | `perplayerkit.admin` (default: op) |
| `/kitdata <export ...\|import <file>>` | Export or import kit data to a `.ppk` file | `perplayerkit.admin` (default: op) |

### `/pvp-core` tree — subcommands with no top-level `plugin.yml` key

These 9 subcommands are registered in code (`CoreCommands`, `ProfileFeatureCommands`, `KitsCommands`) under the `/pvp-core` root and have no top-level key of their own in `plugin.yml`.

| Command | Description | Permission (effective gate) |
|---------|-------------|-----------------------------|
| `/pvp-core help [sub]` | Show help, or detail for one subcommand | — |
| `/pvp-core list` | List mechanics and their current state | `pvpcore.use` (default: op) |
| `/pvp-core toggle <mechanic>` | Flip a mechanic on or off | `pvpcore.toggle` (default: op) |
| `/pvp-core enable <mechanic>` | Enable a mechanic | `pvpcore.toggle` (default: op) |
| `/pvp-core disable <mechanic>` | Disable a mechanic | `pvpcore.toggle` (default: op) |
| `/pvp-core reload` | Reload messages, mechanics, worldgen, teleportation, kits and combat | `pvpcore.reload` (default: op) |
| `/pvp-core profile <survival\|practice\|crystal>` | Apply a server-type preset to all feature toggles | `pvpcore.toggle` and `pvpcore.reload` (both required; default: op) |
| `/pvp-core features` | Show which features are currently enabled | `pvpcore.use` (default: op) |
| `/pvp-core ec [slot]` | Open the ender chest viewer, or load an ender chest slot | — at the `/pvp-core` router (public; help lists `pvpcore.kits.viewenderchest`, default: true) |

**Heal/repair split-brain (documented, not fixed here):** the top-level `/heal` and `/repair` commands are gated in `plugin.yml` by the legacy nodes `perplayerkit.heal` / `perplayerkit.repair` (default: op), and those gates are what Bukkit enforces for `/heal` and `/repair`. The unified nodes `pvpcore.kits.heal` / `pvpcore.kits.repair` (also default: op) exist in `plugin.yml` permissions and are listed by `/pvp-core help`, but they are not children of `pvpcore.kits.use` and have no legacy alias linkage — granting `pvpcore.kits.heal` alone does not satisfy the top-level `/heal` gate. Conversely, the `/pvp-core heal` and `/pvp-core repair` subcommands have no entry in the `PvpcorePermissions` router map (`required()` returns null, so neither the CommandAPI registration nor the Bukkit fallback router gates them), and their executors perform no permission check of their own. Net effect as committed: `/heal` and `/repair` require `perplayerkit.heal` / `perplayerkit.repair`, while `/pvp-core heal` and `/pvp-core repair` are ungated at the router despite the help text naming the unified nodes.

Other dual-path differences: `/pvp-core transferkits` requires `pvpcore.kits.admin` in the router map although top-level `/transferkits` only requires `perplayerkit.transferkits` (default: true); `/pvp-core aboutperplayerkit` requires `pvpcore.kits.staff` although top-level `/aboutperplayerkit` has no `plugin.yml` gate; the inspect subcommands require `pvpcore.kits.staff` via `/pvp-core` (legacy `perplayerkit.staff` is accepted and is a parent of the unified node in `plugin.yml`); the remaining admin subcommands require `pvpcore.kits.admin` via `/pvp-core` (legacy `perplayerkit.admin` likewise accepted and parented).

## Building from Source

Build the shaded jar and run verification with the Gradle wrapper:

```powershell
.\gradlew.bat clean shadowJar
.\gradlew.bat check
```

`build` (which depends on `shadowJar`) is the CI command. `check` runs the UTF-8 source-encoding guard, compiles the sources and runs the JUnit 5 unit tests. The shaded jar is written to `build/libs/pvp-core-<version>.jar` (see [Installation](#installation)); the plain `jar` task is disabled.

Known build caveats, documented as-is:

- The compile classpath uses `paper-api:1.21.11-R0.1-SNAPSHOT` while the test classpath uses `paper-api:26.3.build.200-stable` paired with `mockbukkit-v26.3`. Bump those test coordinates together; the plugin itself still compiles against the 1.21.11 floor.
- PacketEvents is pinned in `build.gradle.kts` (currently `packetevents-spigot:2.15.0`); the version stated in [Requirements](#requirements) follows the build script.
- The `runServer*` tasks are local smoke-test servers only and are excluded from CI.

## Documentation

- `docs/` — architectural decision records (`docs/adr`) and reports, kept in place.
- Practice bot backends, hands and test procedure: [docs/practice-bot.md](docs/practice-bot.md).
- [CHANGELOG.md](CHANGELOG.md) — notable changes, newest first.
- [CREDITS.md](CREDITS.md) — attribution for upstream projects and adapted mechanics.

Project layout:

- `org.pvpcore.module` — feature-module contract and dependency-derived lifecycle ordering
- `org.pvpcore.features.{kits,teleport,worldgen,combat}` — feature modules
- `org.pvpcore.mechanic` — toggleable PvP mechanics with fail-closed requirement checks
- `org.pvpcore.commands` — CommandAPI registration and command implementations
- `org.pvpcore.gui` — GUI foundation and kit/RTP screens
- `org.pvpcore.config` — config and message loading
- `org.pvpcore.storage` — SQLite-backed kit and teleport storage

## Compatibility

- Paper **1.21.11 – 26.4.1** (compile floor `paper-api:1.21.11-R0.1-SNAPSHOT`; the same Java 21 bytecode runs across the range). Paper only – not Spigot or Folia.
- Java **21+** at runtime / **JDK 25** to build.
- Kits storage is SQLite only; the shaded jar bundles SQLite natives for Linux and Windows x86_64 only.
- Optional dependencies (PacketEvents 2.15.0 as pinned in `build.gradle.kts`, WorldGuard, Multiverse-Core, KnockbackSync) fail closed: integrations that need a missing dependency report as disabled.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) for build setup, test lanes, and contribution conventions.

## License

pvp-core is licensed under the GNU General Public License v3.0 — see [LICENSE](LICENSE). Attribution for upstream projects and adapted mechanics is in [CREDITS.md](CREDITS.md).
