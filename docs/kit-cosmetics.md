# Kit Cosmetics GUI

Cosmetic-only editing of a player's own saved personal kit. The editor is **item-centric**: an item is selected in the kit editor, then a compact one-row hub offers Rename, Enchant, Trim (armor only), Apply and Cancel. Shield banner customization was removed; see [Shield banners](#shield-banners-removed).

## Config

`customize:` section in `kits/config.yml`:

- `enabled` (default false) — hides the hub entry, blocks direct entry and rejects Apply when false.
- `allow-click-events` (default false) — allow `<click:...>` tags in item names.
- `allow-hover-events` (default false) — allow `<hover:...>` tags in item names.
- `max-name-length` (default 256, clamped 1..1024).
- `allowed-trim-patterns`, `allowed-trim-materials` (empty = all).
- `enchantments.allow-over-levelled`, `enchantments.allow-incompatible` (both default false) — vanilla enchant limits by default (levels capped at the vanilla max; no non-applicable or conflicting enchants). Both values are snapshotted when the item filter is built (enable / `/pvpcore reload`), so file or settings-GUI edits need a reload to take effect. They govern only while `item-filter.enabled` is false; while the item filter is enabled, its own enchantment rules (including `max-levels` caps and per-material overrides) govern instead.

Legacy `customize.max-layers` and `customize.allowed-banner-patterns` are no longer read. They are removed from existing configs automatically by `ConfigUpdater` (registered in the kits `ConfigSpec.removedKeys`); no manual cleanup is needed.

## Permissions

`perplayerkit.kit` + `LocationFeature.KITS`, personal kit editor only. Guards are rechecked at Apply. The item filter must be ready before entry.

## Item hub

- **Rename** — chat prompt accepting MiniMessage; formatting-only by default, with click/hover tags rejected unless enabled in config. `cancel` or timeout changes nothing.
- **Enchant** — paged catalog of registered enchantments, grouped by category (sort order plus a category lore line) and paginated over the *visible* set only. An enchantment is visible when it is already on the item (even a grandfathered illegal one, so it can be lowered or removed), or — when the resolved policy allows incompatible enchants — always, or otherwise only when it is applicable to the item and does not conflict with an enchantment already on the draft: adding an enchantment hides its conflicts on the next repaint, and removing it brings them back. An empty enchanted book shows every enchantment (stored enchants skip the applicability check). Selecting an entry cycles its level; right-click removes it. The resulting item is validated by `ItemFilter` before staging; unrelated enchantments are preserved. Visibility follows exactly the policy validation uses — the *resolved* rule: the per-material item-filter rule while `item-filter.enabled` is true, otherwise the snapshotted `customize.enchantments` fallback (both default false, i.e. strict). Illegal enchants on items entering kits by any path are clamped/stripped on save/load/give (items kept, never deleted for enchants alone). Pre-existing illegal enchants on the opened item are grandfathered in the editor: over-levelled or conflicting ones may be kept unchanged or lowered, but a non-applicable grandfathered enchantment is removal-only (unchanged keeping allowed, any changed level rejected — right-click removes it); all of them will be sanitized at save.
- **Trim** — offered only for genuine armor (`CosmeticValidator.isArmor`). Patterns and materials are picked from `CosmeticCatalog`; a Remove control clears the trim. Shields and weapons never see the button.
- **Apply / Cancel** — Apply commits staged changes; Cancel discards and returns to the editor. Back from a sub-editor keeps staged edits; closing the hub discards only when it is the last customize screen and no write or rename prompt is pending. Sub-editor close does not discard.

Both browsers (Enchant and Trim) are six-row bordered screens: glass frame on top and in the dock row, 27 entries per page in the three content rows below the frame (in Trim, patterns and materials share those slots, switched with the dock Mode button), then an info row with a read-only preview, a state card and a hint card. The dock row carries a single pager item in the middle, shown only when there is more than one page: left-click goes to the next page, right-click to the previous (both wrap around), shift-left jumps to the last page and shift-right to the first. Enchant's remaining dock actions are Back (keeps staged edits), Apply and Cancel; Trim's are the pattern/material switch, Remove Trim and Back. When nothing is available to show, the entry area is filled with glass and a single message card explains why.

## Shield banners (removed)

Shield banner customization was intentionally removed with the oversized customize flow: the Banner Designer and Banner Pattern Picker screens, `Mode.BANNER`, `CosmeticTarget.SHIELD`, banner-only validator/service checks and config keys are gone. A possible reimplementation is deferred and tracked in [issue #35](https://github.com/kub0san/pvp-core/issues/35) after UX and architecture reconsideration.

Saved shields are unaffected: banner layers on shields in stored kits/enderchests remain opaque and survive edit/copy/save/load untouched. No banner-layer validation or stripping was added to `ItemFilter`; `ShieldMetadataPreservationTest` pins this invariant. Enchantments are the one exception: they are sanitized (clamped/stripped, item kept) on save/load as described above; all other meta is untouched.

## Staging and save

Choices are staged with an explicit Apply. Back discards; reload invalidates open sessions. Names are formatting-only by default (colours, decorations, gradients); click/hover tags are rejected unless enabled.

Apply returns QUEUED, not saved. The write completes after close/quit; only feedback and session cleanup are discarded. Reload invalidates open sessions.
