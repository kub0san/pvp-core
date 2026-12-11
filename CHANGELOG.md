# Changelogs

This file tracks notable changes to **pvp-core** (formerly PvPCore). This project follows [Keep a Changelog](https://keepachangelog.com/) formatting and [Semantic Versioning](https://semver.org/); pre-1.0 history before the dated entries below lives in `git log`.

## [Unreleased]

### Added

- Standardized GitHub workflows, templates, and community health files; this changelog was renamed from `CHANGELOGS.md` to `CHANGELOG.md`.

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
