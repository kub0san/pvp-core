# Changelog

This file tracks notable changes to **pvp-core** (formerly PvPCore). This project follows [Keep a Changelog](https://keepachangelog.com/) formatting and [Semantic Versioning](https://semver.org/); pre-1.0 history before the dated entries below lives in `git log`.

## [Unreleased]

### Added

- Standardized GitHub workflows, templates, and community health files; this changelog was renamed from `CHANGELOGS.md` to `CHANGELOG.md`.
- Managed config layer for the root `config.yml` and the `combat`, `teleport` and `worldgen` files: strict parsing (Configurate, shaded and relocated), comment-preserving line-level writes, atomic replacement with timestamped backups, and versioned migrations (`config-version`).
- `worldgen/config.yml` version 2 migration: legacy top-level desert terrain keys move under `biomes.desert`; day-cycle aliases map to `allow-day-cycle`/`day-time` (`disable-*` inverted, canonical keys win) with a warning.

### Changed

- Supported Paper range now includes **26.4** and **26.4.1** (`VersionSupport.MAXIMUM` and the practice bot ServerPlayer gate); README, descriptors and docs follow.
- Combat logout penalty default is now `drop` (was `none`); a missing `penalty.mode` is written into the file as `drop`.
- The worldgen legacy desert fallback was removed; the migration owns those keys now.
- `/pvpcore profile` applies every file in one all-or-nothing transaction, and keeps comments in the root, combat, teleport and worldgen files.
- Kit slot limit and the item-filter whitelist are no longer static state; a reload or a second filter no longer clears the kit-room whitelist for other users.

### Fixed

- RTP fails closed on WorldGuard linkage errors (issue #144): a broken or incompatible WorldGuard API now denies candidate spots instead of turning region avoidance off, and a linkage error from a location verifier no longer hangs the search until timeout.
- Knockback Sync's stored-toggle fallback reads the mechanic's registry default instead of a hardcoded `false`.
- A failed config write is now reported instead of silently losing the change; a mechanic toggle that cannot be saved says it will revert on restart.

### Upgrade notes

- Existing `worldgen/config.yml` files migrate automatically on first start; check the log for moved keys.
- Servers that never set `penalty.mode` now get `drop`; set `penalty.mode: none` to keep the old behaviour.
- Managed files may rewrite numbers canonically (`10.0` → `10`) on lines that change, and accumulate `.bak-*` backups until pruning ships.

## 2026-12-10 (server profiles + production hardening)

### Added
- Server profiles: `/pvpcore profile <survival|practice|crystal>` presets every feature toggle (mechanics, kits, teleport/RTP/RTP queue, combat enforcement + penalty, worldgen, kit/regear cooldowns); `/pvpcore features` lists current toggle state. Fresh installs default to the crystal profile via bundled templates; existing installs keep saved values.
- Combat enforcement (`combat/config.yml` `enforcement.*`): action-bar countdown with opponent name, out-of-combat message, configurable blocking of teleports and kit actions while tagged (`pvpcore.combat.bypass` exempts).
- Kit load gates: `kits.load-cooldown-seconds` and `kits.load-overflow` (`drop` preserves current inventory at the player's feet, `destroy` is legacy); regear command cooldown now applies in shulker/hybrid modes too.
- Starter contents for declared public kits, seeded on fresh installs; `/perplayerkit autosetup add-kits` now actually works (it previously only tab-completed).
- New toggles: `queue.enabled` in `teleport/rtp.yml`, `enabled` in `worldgen/config.yml`.

### Changed
- `/heal` and `/repair` permissions now default to op (previously everyone) and left the `*.use` permission groups. Grant `pvpcore.kits.heal`/`repair` to restore player access.
- `/pvpcore reload` reports failed steps by name instead of unconditional success.
- Kits config template no longer advertises MySQL/PostgreSQL/Redis storage (never implemented; SQLite is the only backend).

### Upgrade notes
- Saved values are preserved for existing installs. Fresh installs get crystal-profile mechanics enabled by default and combat-log penalty `drop`.

## 2026-11-24 (repository setup)

### Added
- Published the project as `kub0san/pvp-core` on GitHub from a clean initial commit.
- Added `README.md`, `CHANGELOGS.md` and the GPL-3.0 `LICENSE` to the repository root.
- Added ADR 0009 superseding ADR 0001's "No git" decision.

### Changed
- Local-only agent files, JVM crash dumps and tooling data are now excluded via `.gitignore`.

## 2026-11-12 (Combat Tag)

### Added
- **Combat Tag** (`org.pvpcore.features.combat`): modular, API-only combat-state tracking.
  - Master switch `enabled: true` in `combat/config.yml`; disabling it turns off tagging and anchor tracking without unloading the module.
  - Logout penalty (`penalty.mode`): `none` (default), `drop` or `kill`.
  - Smart triggers for explosions, ender-pearl landings and proximity, plus WorldGuard safe-zone entry blocking.
  - `CombatManager` owns live sessions and attributes indirect damage to the responsible player where reliable.

### Changed
- `logout-penalty-enabled` was replaced by `penalty.mode`; the old key is ignored.
- `penalty.mode` defaults to `none` so upgrading servers do not silently start punishing combat logs.
- `CombatConfig` is nanos-first, and every `CombatManager`/`AnchorAttributionTracker` call is server-thread checked.

### Fixed
- Numeric config overflow no longer produces never-sticking combat tags; out-of-range values fall back to defaults with a warning.
- Non-number YAML values for numeric keys now warn and fall back instead of being silently coerced.
