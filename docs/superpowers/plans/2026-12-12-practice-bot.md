# Practice Bot Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add `/practice`: a per-player session with one vanilla-accurate fake-player bot (NMS `ServerPlayer`), optional isolated void arena, configurable simulated ping, and GUI/kit integration.

**Architecture:** A new `practice` feature module (`PvPCoreModule`, depends on `kits` and `combat`) owns sessions, a void-slot arena manager, the reflective `BotNmsBridge`, and three `GuiScreen`s. The bot is a real NMS `ServerPlayer` joined to the server with an embedded-channel connection; all NMS names live behind one reflective bridge that fails closed. PacketEvents (optional) delays cosmetic bot packets to the owner.

**Tech Stack:** Java 21 bytecode, Paper API 1.21.11 compile floor (runtime 1.21.11–26.4), PacketEvents 2.15.0 (optional), CommandAPI/Bukkit commands, InventoryFramework via the existing `GuiScreen` base, MockBukkit + JUnit 5.

**Spec:** `docs/superpowers/specs/2026-12-12-practice-bot-design.md`

## Global Constraints

- Compile against `paper-api:1.21.11`; the same jar must run on 1.21.11, 26.2, 26.3 and 26.4 (owner's version bar).
- No NMS compile dependency. Every `net.minecraft.*`/`com.mojang.*`/`io.netty.*` name appears only inside `BotNmsBridge` (reflection), following `mechanic/legacyprojectiles/TickCountAccess`'s MethodHandle pattern.
- PacketEvents is optional and fail-closed: no practice feature may behave active without it; the ping listener is registered only when it is present.
- `KitManager` is the only public kits seam (ADR 0008). Never read kits internals from practice.
- No new static global state (ADR 0008).
- Practice values: ping 0..500 ms (default 0), grid spacing 2048, platform Y 100, platform radius 7, arena build radius 24, void fall Y 60, max bots per player clamped to 1.
- All bot/arena/session mutations run on the server thread.
- Source files are UTF-8; never shell-write source on Windows.
- `./gradlew check` (encoding + compile + JUnit) must pass before any in-game claim.

## Review Focus

- **Duplicate or ghost bots:** summoning twice, or a bot left behind after a failed join, must never leave two entities or a dead entity in the registry.
- **Queued ping packets after despawn / ping change:** delayed packets must be dropped when the session ends and must never reorder when ping is lowered mid-fight.
- **Block journal misses:** pistons, buckets, fire spread and explosions must be restorable; a missed mutation leaves blocks in the arena after reset.
- **Inventory editor duplication/theft:** dragging or shift-clicking must clone into the template and never move items between bot template and real inventory.
- **Owner disconnect / server crash:** sessions, slots and the ephemeral world folder must not leak; a crash must not resurrect old arena blocks.

---

### Task 1: Practice foundation (config, module skeleton, command, profile)

**Files:**
- Create: `src/main/resources/practice/config.yml`
- Create: `src/main/java/org/pvpcore/features/practice/config/PracticeConfig.java`
- Create: `src/main/java/org/pvpcore/features/practice/model/RegearMode.java`
- Create: `src/main/java/org/pvpcore/features/practice/PracticeMessages.java`
- Create: `src/main/java/org/pvpcore/features/practice/PracticeModule.java`
- Create: `src/main/java/org/pvpcore/features/practice/PracticeCommand.java` (with `PracticeSubcommand`)
- Modify: `src/main/resources/plugin.yml` (command + permissions)
- Modify: `src/main/resources/messages.yml` (practice keys)
- Modify: `src/main/java/org/pvpcore/util/ConfigUpdater.java:14-24`
- Modify: `src/main/java/org/pvpcore/PvPCorePlugin.java` (field, `featureModules()`, accessor, switch cases)
- Modify: `src/main/java/org/pvpcore/config/profile/ServerProfile.java`
- Modify: `src/main/java/org/pvpcore/commands/core/ProfileFeatureCommands.java:100-103`
- Test: `src/test/java/org/pvpcore/features/practice/config/PracticeConfigTest.java`
- Test: `src/test/java/org/pvpcore/features/practice/model/RegearModeTest.java`
- Test: `src/test/java/org/pvpcore/features/practice/PracticeSubcommandTest.java`
- Test: `src/test/java/org/pvpcore/config/profile/ServerProfileTest.java` (modify)

**Interfaces:**
- Consumes: `PvPCoreModule` (`name()`, `dependsOn()`, `enable(PvPCorePlugin)`, `disable()`, `reload()`), `ConfigUpdater.ConfigSpec`, `ServerProfile`'s existing preset fields.
- Produces:
  - `PracticeConfig.load(JavaPlugin): PracticeConfig`, `PracticeConfig.from(FileConfiguration): PracticeConfig` (package-private for tests), getters: `enabled()`, `voidDefaultEnabled()`, `worldName()`, `gridSpacing()`, `platformY()`, `platformRadius()`, `platformMaterial()`, `arenaBuildRadius()`, `allowBlockChanges()`, `voidFallY()`, `localSpawnEnabled()`, `blockWhenCombatTagged()`, `localMaxDistance()`, `localAllowExplosions()`, `botName()`, `defaultPingMs()`, `defaultAutoTotem()`, `defaultAutoShield()`, `defaultShieldCooldownSeconds()`, `defaultRegearMode()`, `defaultRegearHealthThreshold()`, `defaultKnockback()`, `defaultNaturalRegen()`, `maxBotsPerPlayer()`.
  - `RegearMode { ON_DEATH, IDLE_3S, THRESHOLD, OFF }` with `static RegearMode parse(String, RegearMode fallback)`.
  - `PracticeModule` with `PracticeConfig config()`, `PracticeMessages messages()`, `boolean available()`, and (later tasks) `PracticeManager manager()`.
  - `ServerProfile.practiceEnabled(): boolean`.

- [ ] **Step 1: Write the failing config test**

```java
// src/test/java/org/pvpcore/features/practice/config/PracticeConfigTest.java
@Test
void bundledDefaultsMatchTheDesign() throws Exception {
    var stream = PracticeConfig.class.getResourceAsStream("/practice/config.yml");
    var yaml = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));
    PracticeConfig cfg = PracticeConfig.from(yaml);
    assertEquals(2048, cfg.gridSpacing());
    assertEquals(100, cfg.platformY());
    assertEquals(7, cfg.platformRadius());
    assertEquals(24, cfg.arenaBuildRadius());
    assertEquals(60, cfg.voidFallY());
    assertTrue(cfg.voidDefaultEnabled());
    assertTrue(cfg.defaultAutoShield());
    assertEquals(0, cfg.defaultPingMs());
    assertEquals(RegearMode.ON_DEATH, cfg.defaultRegearMode());
    assertEquals(1, cfg.maxBotsPerPlayer());
}

@Test
void outOfRangeValuesAreClamped() {
    var yaml = new YamlConfiguration();
    yaml.set("bot-defaults.ping-ms", 9000);
    yaml.set("limits.max-bots-per-player", 5);
    yaml.set("bot-defaults.shield-cooldown-seconds", -2);
    PracticeConfig cfg = PracticeConfig.from(yaml);
    assertEquals(500, cfg.defaultPingMs());
    assertEquals(1, cfg.maxBotsPerPlayer());
    assertEquals(0.0, cfg.defaultShieldCooldownSeconds(), 1e-9);
}
```

- [ ] **Step 2: Run it and confirm it fails**

Run: `./gradlew test --tests "org.pvpcore.features.practice.config.PracticeConfigTest"`
Expected: compilation failure, `PracticeConfig` does not exist.

- [ ] **Step 3: Create `practice/config.yml` and `PracticeConfig`**

Resource content = the spec's template, plus `regear-mode: "on-death"` and `regear-health-threshold: 6.0` under `bot-defaults`, and `local-spawn.allow-explosions: false`. `PracticeConfig.from` reads with defaults and clamps: ping `0..500`, bots `1`, cooldown `>= 0`, grid spacing `>= 512`, radius `>= 1`, build radius `>= platformRadius`.

- [ ] **Step 4: Run the test and confirm it passes**

Run: `./gradlew test --tests "org.pvpcore.features.practice.config.PracticeConfigTest"`
Expected: PASS (2 tests).

- [ ] **Step 5: Write the failing RegearMode test**

```java
@Test
void parsesCaseInsensitivelyWithFallback() {
    assertEquals(RegearMode.ON_DEATH, RegearMode.parse("on-death", RegearMode.OFF));
    assertEquals(RegearMode.IDLE_3S, RegearMode.parse("IDLE_3S", RegearMode.OFF));
    assertEquals(RegearMode.THRESHOLD, RegearMode.parse("threshold", RegearMode.OFF));
    assertEquals(RegearMode.OFF, RegearMode.parse("nonsense", RegearMode.OFF));
    assertEquals(RegearMode.OFF, RegearMode.parse(null, RegearMode.OFF));
}
```

- [ ] **Step 6: Run it, then implement `RegearMode`**

Run: `./gradlew test --tests "org.pvpcore.features.practice.model.RegearModeTest"` → FAIL (missing class).
Implement the enum with `parse` (trim, `toUpperCase(Locale.ROOT)`, hyphen→underscore) → rerun → PASS.

- [ ] **Step 7: Add the practice toggle to `ServerProfile` and its test**

Add `private final boolean practiceEnabled;` as the last constructor parameter; `PRACTICE` and `CRYSTAL` pass `true`, `SURVIVAL` passes `false`. Extend `ServerProfileTest`:

```java
assertTrue(ServerProfile.PRACTICE.practiceEnabled());
assertTrue(ServerProfile.CRYSTAL.practiceEnabled());
assertFalse(ServerProfile.SURVIVAL.practiceEnabled());
```

Run: `./gradlew test --tests "org.pvpcore.config.profile.ServerProfileTest"` → PASS after the change.

- [ ] **Step 8: Create the module skeleton, command and wiring**

- `PracticeSubcommand { OPEN, LOCAL, VOID, RESET, LEAVE }` with `parse(String[])`: case-insensitive, unknown input falls back to `OPEN`. Write `PracticeSubcommandTest` first (red), then the enum (green).
- `PracticeCommand` dispatches the parsed subcommand.
- `PracticeModule` implements `PvPCoreModule`: `name()` = `"practice"`, `dependsOn()` = `Set.of("kits", "combat")`, loads `PracticeConfig`, registers `/practice` on `plugin.getCommand("practice")`, and for now replies `messages.notReady()` from every subcommand.
- `PvPCorePlugin`: add `private final PracticeModule practice = new PracticeModule(this);`, add it to `featureModules()`, add `public PracticeModule practice()`, and add `case "practice"` lines to `enableFailureMessage`/`disableStepName`.
- `plugin.yml`: add the `practice:` command block shaped like `rtp:` and permissions `pvpcore.practice.use` (default true) and `pvpcore.practice.admin` (default op).
- `messages.yml`: add `practice.prefix`, `practice.not-ready`, `practice.no-permission`, `practice.combat-tagged`, `practice.unavailable`, `practice.session-started`, `practice.session-ended`, `practice.arena-reset`, `practice.bot-summoned`, `practice.bot-despawned`, `practice.kit-applied`.
- `ConfigUpdater.BUNDLED_CONFIGS`: add `new ConfigSpec("practice/config.yml", List.of())`.
- `ProfileFeatureCommands`: add
  `writeYaml(plugin, "practice/config.yml", "practice", yaml -> yaml.set("enabled", chosen.practiceEnabled()), failures);`

- [ ] **Step 9: Full check and commit**

Run: `./gradlew check`
Expected: BUILD SUCCESSFUL, encoding check passes.

```bash
git add src/main/resources/practice/config.yml src/main/java/org/pvpcore/features/practice src/test/java/org/pvpcore/features/practice src/main/resources/plugin.yml src/main/resources/messages.yml src/main/java/org/pvpcore/util/ConfigUpdater.java src/main/java/org/pvpcore/PvPCorePlugin.java src/main/java/org/pvpcore/config/profile/ServerProfile.java src/main/java/org/pvpcore/commands/core/ProfileFeatureCommands.java src/test/java/org/pvpcore/config/profile/ServerProfileTest.java
git commit -m "feat(practice): add practice module foundation, config and profile toggle"
```

---

### Task 2: Session models (settings, kit template, block journal)

**Files:**
- Create: `src/main/java/org/pvpcore/features/practice/model/BotSettings.java`
- Create: `src/main/java/org/pvpcore/features/practice/model/PracticeSession.java`
- Create: `src/main/java/org/pvpcore/features/practice/bot/PracticeBot.java` (holder only in this task)
- Test: `src/test/java/org/pvpcore/features/practice/model/BotSettingsTest.java`
- Test: `src/test/java/org/pvpcore/features/practice/model/PracticeSessionTest.java`

**Interfaces:**
- Consumes: `PracticeConfig` getters, `RegearMode`.
- Produces:
  - `BotSettings(PracticeConfig defaults)`; getters/setters for ping, autoTotem, autoShield, shieldCooldownSeconds, regearMode, regearHealthThreshold, knockbackEnabled, naturalRegen; `setPingMs(int)` clamps 0..500; `ItemStack[] kitContents()` (defensive copy, length 41); `void setKitContents(ItemStack[] contents, String label)`; `String activeKitLabel()`; `BotSettings copy()`.
  - `PracticeSession(UUID ownerId, BotSettings settings, Location returnLocation)`; `UUID ownerId()`; `BotSettings settings()`; `Location returnLocation()` (clone); `int gridSlot()` / `void setGridSlot(int)`; `Location arenaCenter()` / `void setArenaCenter(Location)`; `PracticeBot bot()` / `void setBot(PracticeBot)`; `void recordOriginalBlock(Block block, BlockData previous)`; `Map<Long, BlockData> originalBlocks()` (unmodifiable); `void clearRecordedBlocks()`; `static long packBlockPos(int x, int y, int z)`; `static int unpackX/Y/Z(long)`.

- [ ] **Step 1: Write the failing model tests**

```java
// BotSettingsTest
@Test
void pingAndCooldownClampAndKitCopies() {
    BotSettings settings = new BotSettings(PracticeConfig.from(new YamlConfiguration()));
    settings.setPingMs(9000);
    assertEquals(500, settings.getPingMs());
    settings.setPingMs(-1);
    assertEquals(0, settings.getPingMs());
    settings.setShieldCooldownSeconds(-5);
    assertEquals(0.0, settings.getShieldCooldownSeconds());

    ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
    ItemStack[] kit = new ItemStack[41];
    kit[0] = sword;
    settings.setKitContents(kit, "test");
    sword.setAmount(7);                    // mutating the source must not leak in
    assertEquals(1, settings.getKitContents()[0].getAmount());
    settings.getKitContents()[0].setAmount(5); // mutating the copy must not leak in
    assertEquals(1, settings.getKitContents()[0].getAmount());
    assertEquals("test", settings.activeKitLabel());
}

// PracticeSessionTest
@Test
void packedBlockCoordinatesRoundTripIncludingNegatives() {
    for (int x : new int[]{0, 1, -1, 123456, -123456}) {
        for (int z : new int[]{0, 7, -7, -99999}) {
            for (int y : new int[]{0, 62, 319, -64}) {
                long packed = PracticeSession.packBlockPos(x, y, z);
                assertEquals(x, PracticeSession.unpackX(packed));
                assertEquals(y, PracticeSession.unpackY(packed));
                assertEquals(z, PracticeSession.unpackZ(packed));
            }
        }
    }
}
```

Add a `recordOriginalBlockKeepsTheFirstData` test using a MockBukkit world/block: record the same block twice with different `BlockData` and assert the first is kept.

- [ ] **Step 2: Run and confirm failure**

Run: `./gradlew test --tests "org.pvpcore.features.practice.model.*"`
Expected: compilation failure (missing classes).

- [ ] **Step 3: Implement `BotSettings` and `PracticeSession`**

Follow the spec's model, with defensive copies and 41-slot constants (`MAIN_SLOTS = 36`, `ARMOR_OFFSET = 36`, `OFFHAND_SLOT = 40`). `PracticeSession` references `PracticeBot`, created in this task as a holder (`UUID uuid`, `int entityId`, `Player bukkit`, `Location spawnAnchor`); Task 8 adds behavior to it. Keep `packBlockPos` exactly as the spec.

- [ ] **Step 4: Run tests and confirm they pass**

Run: `./gradlew test --tests "org.pvpcore.features.practice.model.*"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/org/pvpcore/features/practice/model src/test/java/org/pvpcore/features/practice/model
git commit -m "feat(practice): add bot settings, session model and block journal packing"
```

---

### Task 3: Void arena and slot pool

**Files:**
- Create: `src/main/java/org/pvpcore/features/practice/world/ArenaSlotPool.java`
- Create: `src/main/java/org/pvpcore/features/practice/world/PocketDimensionManager.java`
- Test: `src/test/java/org/pvpcore/features/practice/world/ArenaSlotPoolTest.java`

**Interfaces:**
- Consumes: `PracticeSession` journal, `PracticeConfig` arena values, `VersionSupport`/`Reflect` if needed.
- Produces:
  - `ArenaSlotPool`: `int allocate()`, `void release(int slot)`, `int freeCount()`, `static int platformX(int slot, int spacing)`.
  - `PocketDimensionManager(Plugin, PracticeConfig)`: `boolean initializeWorld()`, `World world()`, `Location platformCenter(int slot)`, `void buildPlatform(int slot)`, `void resetArena(PracticeSession)`, `void destroyArena(PracticeSession)`, `boolean isWithinArenaBounds(PracticeSession, Location)`, `void shutdown()`.

- [ ] **Step 1: Write the failing slot-pool test**

```java
@Test
void reusesTheLowestReleasedSlotOnce() {
    ArenaSlotPool pool = new ArenaSlotPool();
    assertEquals(0, pool.allocate());
    assertEquals(1, pool.allocate());
    assertEquals(2, pool.allocate());
    pool.release(1);
    pool.release(1);              // duplicate release must not double-add
    assertEquals(1, pool.freeCount());
    assertEquals(1, pool.allocate());
    assertEquals(3, pool.allocate());
}

@Test
void platformXIsSlotTimesSpacing() {
    assertEquals(0, ArenaSlotPool.platformX(0, 2048));
    assertEquals(4096, ArenaSlotPool.platformX(2, 2048));
}
```

- [ ] **Step 2: Run and confirm failure**

Run: `./gradlew test --tests "org.pvpcore.features.practice.world.ArenaSlotPoolTest"`
Expected: compilation failure.

- [ ] **Step 3: Implement `ArenaSlotPool`**

`TreeSet<Integer> free` plus `int next`; `release` ignores negatives and only adds slots `< next` that are not already free.

- [ ] **Step 4: Run and confirm pass**

Run: `./gradlew test --tests "org.pvpcore.features.practice.world.ArenaSlotPoolTest"`
Expected: PASS.

- [ ] **Step 5: Implement `PocketDimensionManager`**

- `initializeWorld()`: if `Bukkit.getWorld(worldName) == null`, delete a leftover world folder first (`Bukkit.getWorldContainer().toPath().resolve(worldName)`), then `WorldCreator` with a no-op `ChunkGenerator`; immediately set auto-save false, keep-spawn false, mob spawning off, keep-inventory on, daylight cycle off. Return `false` with a log line on failure.
- `buildPlatform`: 15×15 disc/square of `platformMaterial` at `platformY`.
- `resetArena`: restore every journaled `BlockData`, clear the journal, remove non-player entities in bounds, rebuild the platform.
- `destroyArena`: reset, remove platform blocks, release the slot, set `gridSlot(-1)`.
- `isWithinArenaBounds`: same world, `|dx| <= arenaBuildRadius`, `|dz| <= arenaBuildRadius`, `y` inside world bounds.
- `shutdown()`: `Bukkit.unloadWorld(world, false)` when loaded.

- [ ] **Step 6: Compile and commit**

Run: `./gradlew check`
Expected: BUILD SUCCESSFUL.

```bash
git add src/main/java/org/pvpcore/features/practice/world src/test/java/org/pvpcore/features/practice/world
git commit -m "feat(practice): add void arena world manager with recyclable slots"
```

---

### Task 4: Session manager, command flow and arena listeners

**Files:**
- Create: `src/main/java/org/pvpcore/features/practice/PracticeManager.java`
- Create: `src/main/java/org/pvpcore/features/practice/PracticeListener.java`
- Create: `src/main/java/org/pvpcore/features/practice/PracticeAccess.java`
- Modify: `src/main/java/org/pvpcore/features/practice/PracticeModule.java`
- Modify: `src/main/java/org/pvpcore/features/practice/PracticeCommand.java`
- Test: `src/test/java/org/pvpcore/features/practice/PracticeAccessTest.java`

**Interfaces:**
- Consumes: `PracticeConfig`, `PracticeSession`, `PocketDimensionManager`, `CombatTagFeature#getCombatManager()`, `PracticeMessages`.
- Produces:
  - `PracticeManager(Plugin, PracticeConfig, PocketDimensionManager)`: `boolean start(Player owner, PracticeMode mode)`, `PracticeSession session(UUID ownerId)`, `void endSession(UUID ownerId, EndReason reason)`, `void endAll(EndReason reason)`, `void resetArena(Player owner)`, `void leave(Player owner)`, `void registerBot(PracticeBot bot)`, `void unregisterBot(PracticeBot bot)`, `boolean isBot(UUID id)`, `Collection<PracticeBot> bots()`.
  - `PracticeMode { LOCAL, VOID }`, `EndReason { LEAVE, QUIT, TELEPORT, DEATH, DISABLE, RELOAD }`.
  - `PracticeAccess`: `static boolean canEnter(boolean combatTagged, boolean bypassPermission, boolean blockWhenTagged)`.
  - `PracticeListener` handles quit, teleport, void fall, block journal events and local-distance despawn.

- [ ] **Step 1: Write the failing combat-gate test**

```java
@Test
void combatTagGateHonoursBypassAndConfig() {
    assertFalse(PracticeAccess.canEnter(true, false, true));   // tagged, no bypass
    assertTrue(PracticeAccess.canEnter(true, true, true));     // bypass
    assertTrue(PracticeAccess.canEnter(true, false, false));   // gate configured off
    assertTrue(PracticeAccess.canEnter(false, false, true));   // not tagged
}
```

- [ ] **Step 2: Run and confirm failure**

Run: `./gradlew test --tests "org.pvpcore.features.practice.PracticeAccessTest"`
Expected: FAIL (missing class).

- [ ] **Step 3: Implement the command flow**

`start` rules: permission `pvpcore.practice.use`; refuse when `blockWhenCombatTagged` and combat-tagged without `pvpcore.combat.bypass`; one session per owner (re-running opens the GUI, never creates a second); capture return location once; in `VOID` mode allocate a slot, build the platform, `teleportAsync`, and open the GUI one tick after completion (Task 5 hooks the GUI call; until then send a message). `endSession` removes the bot if any, resets/releases the arena, removes the map entry, and teleports the owner back when appropriate. `endAll` iterates a copy of the map.

- [ ] **Step 4: Implement the arena listeners**

Register `PracticeListener` in the module. Cover: `PlayerQuitEvent`, `PlayerTeleportEvent` (leaving the practice world ends the session, except the manager's own return teleport), `PlayerMoveEvent` (void fall below `voidFallY`; local max distance), and block journal events from spec 8.5: place (record `getBlockReplacedState`), break, `BlockFromToEvent`, `BlockIgniteEvent`, `BlockFadeEvent`, `BlockFormEvent`, pistons, bucket empty/fill, `EntityExplodeEvent`, `BlockExplodeEvent`. In local mode, explosion block lists near a bot are cleared when `localAllowExplosions` is false.

- [ ] **Step 5: Compile and in-game smoke the arena flow**

Run: `./gradlew check` (BUILD SUCCESSFUL), then on the global test server: `/practice void` teleports to `(slot*2048, 100, 0)`, places a block, `/practice reset` restores it, `/practice leave` returns and reuses the slot on the next entry. Quit mid-session and rejoin: no leftover session and the slot is reusable.
Expected: all four pass. Bot-specific checks come in Task 8.

- [ ] **Step 6: Commit**

```bash
git add src/main/java/org/pvpcore/features/practice src/test/java/org/pvpcore/features/practice
git commit -m "feat(practice): add session manager, command flow and arena listeners"
```

---

### Task 5: Main practice GUI

**Files:**
- Create: `src/main/java/org/pvpcore/features/practice/gui/PracticeMainGui.java`
- Modify: `src/main/java/org/pvpcore/features/practice/PracticeManager.java` (openGui hook)
- Test: in-game only (GUI rendering); pure helpers tested elsewhere.

**Interfaces:**
- Consumes: `GuiScreen`, `GuiSession.ofPlugin(Plugin)`, `GuiCard`, `GuiDock`, `BotSettings`, `PracticeManager`.
- Produces: `PracticeMainGui(GuiSession session, Player player, PracticeModule module)`; buttons for summon/despawn, edit inventory (opens Task 12 GUI), load kit (Task 12), settings toggles, arena toggle/enter/reset/leave.

- [ ] **Step 1: Implement the screen**

Rows and layout follow the existing `GuiScreen` conventions (frame/content/chrome). Settings buttons cycle their values; every click re-checks the owner and permission and calls the manager. Arena buttons are: outside arena → "Enter void arena"; inside → "Reset arena" and "Leave practice dimension".

- [ ] **Step 2: Wire it into the manager**

`start(...)` opens the GUI after the teleport (or immediately in local mode); `/practice` with an existing session reopens it.

- [ ] **Step 3: In-game smoke**

Run on the test server: `/practice` opens the GUI; toggling a setting survives closing and reopening within the session; Enter arena teleports; Reset and Leave work; a second player cannot use another player's session GUI (clicking is a no-op with a message).
Expected: all pass.

- [ ] **Step 4: Commit**

```bash
git add src/main/java/org/pvpcore/features/practice
git commit -m "feat(practice): add main practice GUI"
```

---

### Task 6: Inventory mapping and kit source helpers

**Files:**
- Create: `src/main/java/org/pvpcore/features/practice/gui/BotInventoryMapping.java`
- Create: `src/main/java/org/pvpcore/features/practice/gui/PracticeKitSource.java`
- Test: `src/test/java/org/pvpcore/features/practice/gui/BotInventoryMappingTest.java`
- Test: `src/test/java/org/pvpcore/features/practice/gui/PracticeKitSourceTest.java`

**Interfaces:**
- Consumes: `KitManager#getPlayerKit(UUID, int)`, `#getPublicKit(String)`, `#getPublicKitList()`, `KitSlots` constants, `PublicKit`, `KitsContext#config()`.
- Produces:
  - `BotInventoryMapping.applyKit(PlayerInventory, ItemStack[] kit41)`, `static ItemStack[] fromPlayerInventory(PlayerInventory)`, `static ItemStack cloneOrNull(ItemStack)`.
  - `PracticeKitSource.personal(KitManager, UUID, int maxSlots): List<KitEntry>`, `publicKits(KitManager): List<KitEntry>`, `static List<KitEntry> page(List<KitEntry>, int page, int pageSize)`, `static int maxSlots(FileConfiguration kitsConfig)` (reads `kits.max-slots`, default `KitSlots.DEFAULT_LIMIT`, clamped 1..99), `record KitEntry(String id, String label, ItemStack[] contents, boolean publicKit)`.

- [ ] **Step 1: Write the failing tests**

```java
@Test
void mapsThe41SlotsToPlayerInventory() {
    // MockBukkit player
    Player player = server.addPlayer();
    ItemStack[] kit = new ItemStack[41];
    kit[0] = new ItemStack(Material.DIAMOND_SWORD);
    kit[36] = new ItemStack(Material.IRON_BOOTS);
    kit[37] = new ItemStack(Material.IRON_LEGGINGS);
    kit[38] = new ItemStack(Material.IRON_CHESTPLATE);
    kit[39] = new ItemStack(Material.IRON_HELMET);
    kit[40] = new ItemStack(Material.SHIELD);
    BotInventoryMapping.applyKit(player.getInventory(), kit);
    assertEquals(Material.DIAMOND_SWORD, player.getInventory().getItem(0).getType());
    assertEquals(Material.IRON_BOOTS, player.getInventory().getBoots().getType());
    assertEquals(Material.SHIELD, player.getInventory().getItemInOffHand().getType());
}

@Test
void pagesClampAndSlice() {
    List<KitEntry> entries = IntStream.range(1, 100).mapToObj(i -> new KitEntry("k" + i, "k" + i, new ItemStack[41], false)).toList();
    assertEquals(45, PracticeKitSource.page(entries, 0, 45).size());
    assertEquals(9, PracticeKitSource.page(entries, 2, 45).size()); // 99 entries, last page
    assertTrue(PracticeKitSource.page(entries, 9, 45).isEmpty());
}
```

- [ ] **Step 2: Run and confirm failure, implement, rerun**

Run: `./gradlew test --tests "org.pvpcore.features.practice.gui.*"` → FAIL.
Implement (defensive `cloneOrNull` everywhere; max slots read via `KitSlots`/`KitsContext` config only) → rerun → PASS.

- [ ] **Step 3: Commit**

```bash
git add src/main/java/org/pvpcore/features/practice/gui src/test/java/org/pvpcore/features/practice/gui
git commit -m "feat(practice): add bot inventory mapping and kit source helpers"
```

---

### Task 7: Reflective NMS bridge: resolve, spawn, isolate, remove

**Files:**
- Create: `src/main/java/org/pvpcore/features/practice/bot/NmsClassResolver.java`
- Create: `src/main/java/org/pvpcore/features/practice/bot/BotNmsBridge.java`
- Modify: `src/main/java/org/pvpcore/features/practice/bot/PracticeBot.java`
- Modify: `src/main/java/org/pvpcore/features/practice/PracticeModule.java` (resolve at enable, fail closed)
- Modify: `src/main/java/org/pvpcore/features/practice/PracticeManager.java` (bot registry, summon/despawn)
- Modify: `src/main/java/org/pvpcore/features/practice/PracticeListener.java` (bot join suppression)
- Test: `src/test/java/org/pvpcore/features/practice/bot/BotNmsBridgeSmokeTest.java` (resolution-failure path only, MockBukkit)

**Interfaces:**
- Consumes: `Reflect.findField`, `VersionSupport.minecraftVersion()` (self-check log line only), `PracticeSession`, `PracticeManager`.
- Produces:
  - `NmsClassResolver`: `Class<?> resolve(String binaryName) throws ClassNotFoundException`, `static NmsClassResolver defaultResolver(ClassLoader)`.
  - `BotNmsBridge(PracticeManager, NmsClassResolver)`: `boolean resolve()`, `boolean isAvailable()`, `String unavailableReason()`, `PracticeBot spawn(PracticeSession)`, `void remove(PracticeBot)`, `void setUsingShield(PracticeBot, boolean)`, `void setHeadRotation(PracticeBot, float yaw)`, `void sendPacket(Player receiver, Object packet)`.
  - `PracticeBot`: `UUID uuid()`, `int entityId()`, `Player bukkit()`, `Location spawnAnchor()`, `void tick()`, `void destroy()`.

- [ ] **Step 1: Write the resolution-failure test**

```java
@Test
void missingClassesFailClosedWithAReason() {
    BotNmsBridge bridge = new BotNmsBridge(null, name -> { throw new ClassNotFoundException(name); });
    assertFalse(bridge.resolve());
    assertFalse(bridge.isAvailable());
    assertNotNull(bridge.unavailableReason());
}

@Test
void classesThatLackTheExpectedMembersAlsoFailClosed() {
    // Every lookup resolves to a real but wrong class, so member binding must fail.
    BotNmsBridge bridge = new BotNmsBridge(null, name -> String.class);
    assertFalse(bridge.resolve());
    assertNotNull(bridge.unavailableReason());
}
```

- [ ] **Step 2: Run and confirm failure**

Run: `./gradlew test --tests "org.pvpcore.features.practice.bot.BotNmsBridgeSmokeTest"`
Expected: FAIL (missing class).

- [ ] **Step 3: Implement the resolution layer**

Resolve and cache MethodHandles for: `MinecraftServer` (`Bukkit.getServer().getServer()` via `CraftServer#getServer`), `ServerLevel` (`CraftWorld#getHandle`), `ServerPlayer`, `GameProfile`, `ClientInformation`, `Connection`, `PacketFlow`, `ServerGamePacketListenerImpl`, `CommonListenerCookie` (candidate), `PlayerList`, `InteractionHand`, `ClientboundPlayerInfoUpdatePacket`, `ClientboundPlayerInfoRemovePacket`, `ClientboundAddEntityPacket`, `ClientboundRemoveEntitiesPacket`, and `ServerPlayer#startUsingItem/stopUsingItem/setYHeadRot/getBukkitEntity`. Try candidate signature lists in order and log the winning candidate at INFO. Any missing member: log WARN with the member name, set the reason, return false.

- [ ] **Step 4: Implement spawn/remove with isolation**

Spawn: construct `ServerPlayer`, register the UUID in `PracticeManager` **before** joining, join through the player list with an `EmbeddedChannel` whose outbound tail releases messages, then hide the bot from every online player except the owner (`Player#hidePlayer`) and send a player-info update with `listed = false`. Remove: discard from the level, remove from the player list, send remove-entity/player-info-remove to the owner, unregister the UUID and delete `<world>/playerdata/<uuid>.dat(.old)` asynchronously. Guard against a second active bot for the same session.

Add `PracticeListener` `LOWEST` handlers clearing join/quit messages and suppressing advancement/recipe events for bot UUIDs.

- [ ] **Step 5: Compile and smoke on 26.3**

Run: `./gradlew check` → BUILD SUCCESSFUL.
On the global test server: summon → exactly one hidden bot (not in tab, not visible to a second player, visible to owner), `/practice` despawn removes it, no `PlayerJoinEvent` broadcast message, and no playerdata file remains for the bot UUID. Re-summon twice quickly: still one bot.
Expected: all pass.

- [ ] **Step 6: Commit**

```bash
git add src/main/java/org/pvpcore/features/practice src/test/java/org/pvpcore/features/practice
git commit -m "feat(practice): add fail-closed NMS bridge that spawns and isolates the practice bot"
```

---

### Task 8: Bot facing, shield use and per-tick wrapper

**Files:**
- Modify: `src/main/java/org/pvpcore/features/practice/bot/PracticeBot.java`
- Modify: `src/main/java/org/pvpcore/features/practice/bot/BotNmsBridge.java`
- Create: `src/main/java/org/pvpcore/features/practice/bot/BotFacing.java` (pure threat selection)
- Modify: `src/main/java/org/pvpcore/features/practice/PracticeManager.java` (tick task)
- Test: `src/test/java/org/pvpcore/features/practice/bot/BotFacingTest.java`

**Interfaces:**
- Consumes: `BotNmsBridge`, `PracticeBot`, `PracticeSession`, `BotSettings`.
- Produces: `BotFacing.nearestThreat(Location bot, Player owner, List<Location> explosives, double maxDistance): Location` (pure: the closest of explosives and owner, owner last); `PracticeBot.tick()` drives facing, shield and (Task 9) the rest.

- [ ] **Step 1: Write the failing facing test**

```java
@Test
void picksTheNearestThreatAndFallsBackToTheOwner() {
    Location bot = new Location(null, 0, 100, 0);
    Location owner = new Location(null, 5, 100, 0);
    Location crystal = new Location(null, 2, 100, 0);
    Location farTnt = new Location(null, 50, 100, 0);
    assertEquals(crystal, BotFacing.nearestThreat(bot, owner, List.of(farTnt, crystal), 6.0));
    assertEquals(owner, BotFacing.nearestThreat(bot, owner, List.of(farTnt), 6.0));
}
```

- [ ] **Step 2: Run, implement `BotFacing`, rerun**

Run: `./gradlew test --tests "org.pvpcore.features.practice.bot.BotFacingTest"` → FAIL → implement (squared distance, ignore threats beyond `maxDistance`, owner fallback) → PASS.

- [ ] **Step 3: Implement facing and shield on the bot**

Each tick (scheduled once per tick in the manager): collect nearby `EndCrystal`/`PrimedTnt` locations, select with `BotFacing`, set body yaw/pitch and `setYHeadRot`. Shield: if auto-shield and a shield is equipped, call the bridge's `setUsingShield(bot, true)` while not stunned; `setUsingShield` maps to `startUsingItem`/`stopUsingItem` with the hand holding the shield (offhand preferred).

- [ ] **Step 4: In-game smoke**

On the test server: summon; the bot's head turns toward the owner; place a crystal beside it and the bot turns toward the crystal; with a shield equipped the bot blocks a sword hit (damage reduced) and the client shows the shield raised.
Expected: all pass.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/org/pvpcore/features/practice src/test/java/org/pvpcore/features/practice
git commit -m "feat(practice): add threat-aware bot facing and shield use"
```

---

### Task 9: Bot defensive behaviors (totem, regear, regen, knockback, death)

**Files:**
- Create: `src/main/java/org/pvpcore/features/practice/bot/BotDecisions.java` (pure)
- Modify: `src/main/java/org/pvpcore/features/practice/bot/PracticeBot.java`
- Modify: `src/main/java/org/pvpcore/features/practice/PracticeManager.java`
- Test: `src/test/java/org/pvpcore/features/practice/bot/BotDecisionsTest.java`

**Interfaces:**
- Consumes: `BotSettings`, `RegearMode`, `PracticeBot`.
- Produces: `PracticeBot.beginRespawn(): boolean` (atomic CAS, false if a respawn is already in flight), `PracticeBot.finishRespawn(): void`, `BotDecisions.totemSourceSlot(PlayerInventory): int` (-1 when no totem), `BotDecisions.totemGoesToOffhand(boolean autoShield): boolean`, `BotDecisions.shouldRegear(RegearMode, double health, double threshold, long msSinceDamage): boolean` (always false for `ON_DEATH`; the death path owns it), `BotDecisions.foodLevel(boolean naturalRegen): int` (20 when on, 17 when off).

- [ ] **Step 1: Write the failing decisions test**

```java
@Test
void regearModesDecideIndependently() {
    assertFalse(BotDecisions.shouldRegear(RegearMode.ON_DEATH, 20, 6, 999_999)); // death path owns it
    assertFalse(BotDecisions.shouldRegear(RegearMode.IDLE_3S, 20, 6, 59_000));
    assertTrue(BotDecisions.shouldRegear(RegearMode.IDLE_3S, 20, 6, 60_000));
    assertTrue(BotDecisions.shouldRegear(RegearMode.THRESHOLD, 5.9, 6, 0));
    assertFalse(BotDecisions.shouldRegear(RegearMode.THRESHOLD, 6.0, 6, 0));
    assertFalse(BotDecisions.shouldRegear(RegearMode.OFF, 1, 6, 999_999));
}

@Test
void shieldOwnsTheOffhandSoTotemsUseTheMainHand() {
    // MockBukkit inventory with a shield in the offhand and a totem in slot 3
    assertEquals(3, BotDecisions.totemSourceSlot(inv));
    assertFalse(BotDecisions.totemGoesToOffhand(true));
    assertTrue(BotDecisions.totemGoesToOffhand(false));
}
```

- [ ] **Step 2: Run, implement, rerun**

Run: `./gradlew test --tests "org.pvpcore.features.practice.bot.BotDecisionsTest"` → FAIL → implement → PASS. Document the totem target sentinel in the Interfaces block.

- [ ] **Step 3: Wire the behaviors into `PracticeBot.tick()`**

- Totem pop: on `EntityResurrectEvent` for the bot (Task 10 calls `bot.onTotemPop()`), schedule the refill by `BotReactionScheduler.delayTicks(ping)` (Task 11).
- Regear: evaluate `BotDecisions.shouldRegear` each tick; on `ON_DEATH`, reapply on the recreate path.
- Regen: pin food to `BotDecisions.foodLevel(false)` = 17 when regen is off, restore 20/20 when on.
- Knockback off: set the knockback-resistance attribute to 1.0 (and back to 0 when on).
- Death: clear drops/exp/message; recreate only if `beginRespawn()` wins the CAS (a same-tick burst of lethal damage can never spawn duplicates) and, for `ON_DEATH`, only when `BotDecisions.totemSourceSlot(...) == -1`; recreate at the anchor with the same settings and kit, then `finishRespawn()`.

- [ ] **Step 4: In-game smoke**

Summon with a totem in the hand, hit it with a lethal axe crit: the totem pops, the bot survives, and (with `auto-totem`) a spare totem appears in the correct hand after the ping delay. With `regear-mode: on-death` and no totems, the bot respawns once, not in a loop. With knockback off, hits do not move it.
Expected: all pass.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/org/pvpcore/features/practice src/test/java/org/pvpcore/features/practice
git commit -m "feat(practice): add bot totem, regear, regen, knockback and death behaviors"
```

---

### Task 10: Combat integration (tag veto, axe stun, damage rules)

**Files:**
- Modify: `src/main/java/org/pvpcore/features/combat/CombatManager.java`
- Modify: `src/main/java/org/pvpcore/features/practice/PracticeListener.java`
- Modify: `src/main/java/org/pvpcore/features/practice/PracticeManager.java` (register the veto on start/disable)
- Test: `src/test/java/org/pvpcore/features/combat/CombatManagerExclusionTest.java`

**Interfaces:**
- Consumes: `CombatManager`, `CombatContext`, `PracticeManager.isBot(UUID)`, `PracticeBot.onShieldStunned()`, `onTotemPop()`.
- Produces: `CombatManager.setTagVeto(BiPredicate<UUID, UUID>)` (attacker may be null; default `(a, b) -> false`), consulted by `recordPlayerCombat`, `tagPlayer` and `tagBoth`.

- [ ] **Step 1: Write the failing veto test**

```java
@Test
void vetoedParticipantsAreNeverTagged() {
    CombatConfig config = new CombatConfig(true, TimeUnit.SECONDS.toNanos(15), TimeUnit.SECONDS.toNanos(3),
            2.0, PenaltyMode.NONE, true, true, false, 10.0, true);
    CombatManager manager = new CombatManager(config);
    UUID attacker = UUID.randomUUID();
    UUID bot = UUID.randomUUID();
    manager.setTagVeto((a, b) -> bot.equals(a) || bot.equals(b));

    manager.recordPlayerCombat(new CombatContext(bot, attacker, CombatCause.PLAYER_MELEE, Attribution.DIRECT));
    assertFalse(manager.isInCombat(attacker));
    assertFalse(manager.isInCombat(bot));

    manager.recordPlayerCombat(new CombatContext(UUID.randomUUID(), attacker, CombatCause.PLAYER_MELEE, Attribution.DIRECT));
    assertTrue(manager.isInCombat(attacker));
}
```

- [ ] **Step 2: Run and confirm failure, implement the veto, rerun**

Run: `./gradlew test --tests "org.pvpcore.features.combat.CombatManagerExclusionTest"` → FAIL → add the predicate field/setter and early returns → PASS.

- [ ] **Step 3: Implement the practice combat listener**

- `EntityDamageByEntityEvent` where the victim is a practice bot:
  - cancel unless the damager is the owner (void falls handled elsewhere);
  - if the bot is blocking and the damager holds an axe (`Tag.ITEMS_AXES`), call `bot.onShieldStunned()` and schedule a **next-tick** `setCooldown(Material.SHIELD, round(seconds*20))` (vanilla's `disableShield` runs later in the same pipeline), stop item use, and schedule the re-raise after `cooldown + ping`.
- `EntityResurrectEvent` for a bot → `bot.onTotemPop()`.
- Bot death → clear drops/exp, recreate (Task 9).
- Owner hits never tag because the veto is registered on `PracticeManager` start and unregistered on end.

- [ ] **Step 4: In-game smoke**

With a shield bot: sword hits are mostly blocked; an axe hit breaks the shield and the cooldown matches `0s/5s/10s` exactly (measured by trying to block again); the owner is never combat-tagged by bot hits (check with the combat action bar/`/pvp-core features`); the bot's explosion damage from a crystal beside it is blocked only when the bot faces it (facing test from Task 8).
Expected: all pass.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/org/pvpcore/features/combat/CombatManager.java src/test/java/org/pvpcore/features/combat src/main/java/org/pvpcore/features/practice
git commit -m "feat(practice): exclude bots from combat tagging and add axe stun handling"
```

---

### Task 11: Simulated latency (reaction scheduler + PacketEvents listener)

**Files:**
- Create: `src/main/java/org/pvpcore/features/practice/bot/BotReactionScheduler.java`
- Create: `src/main/java/org/pvpcore/features/practice/bot/BotPingPacketListener.java`
- Modify: `src/main/java/org/pvpcore/features/practice/bot/PracticeBot.java` (use the scheduler)
- Modify: `src/main/java/org/pvpcore/features/practice/PracticeModule.java` (register/unregister listener only when PacketEvents is enabled)
- Test: `src/test/java/org/pvpcore/features/practice/bot/BotReactionSchedulerTest.java`

**Interfaces:**
- Consumes: `PracticeManager`, `PracticeSession`, PacketEvents wrappers.
- Produces: `BotReactionScheduler.delayTicks(int pingMs): long`, `static long nextDeliveryTick(long lastTargetTick, long currentTick, int pingMs): long`; `BotPingPacketListener.start()`, `stop()`, `clearOwner(UUID ownerId)`.

- [ ] **Step 1: Write the failing scheduler test**

```java
@Test
void convertsMsToTicksAndKeepsDeliveryMonotonic() {
    assertEquals(0, BotReactionScheduler.delayTicks(0));
    assertEquals(1, BotReactionScheduler.delayTicks(1));
    assertEquals(1, BotReactionScheduler.delayTicks(50));
    assertEquals(2, BotReactionScheduler.delayTicks(51));
    assertEquals(3, BotReactionScheduler.delayTicks(150));

    assertEquals(10, BotReactionScheduler.nextDeliveryTick(0, 7, 150));
    assertEquals(10, BotReactionScheduler.nextDeliveryTick(10, 8, 0));   // ping lowered: no reorder
    assertEquals(11, BotReactionScheduler.nextDeliveryTick(10, 9, 100));
}
```

- [ ] **Step 2: Run, implement the scheduler, rerun**

Run: `./gradlew test --tests "org.pvpcore.features.practice.bot.BotReactionSchedulerTest"` → FAIL → implement with `Math.ceil(ms/50.0)` → PASS.

- [ ] **Step 3: Implement `BotPingPacketListener`**

Only construct/register when `Bukkit.getPluginManager().isPluginEnabled("PacketEvents")`. On send: receiver must be the session owner; extract the entity id from a fresh wrapper for `ENTITY_VELOCITY`, `ENTITY_EQUIPMENT`, `ENTITY_METADATA`, `ENTITY_STATUS`, `ENTITY_ANIMATION`; if it is not the bot's id, pass. Otherwise cancel, rebuild a typed wrapper copy (never keep the `ByteBuf`), and schedule delivery at `nextDeliveryTick`. Capture the expected bot entity id; at delivery time drop the send unless the owner is online and the session still has a bot with that entity id (this also covers despawn/respawn). Guard the re-send with a `ThreadLocal<Boolean>`. Clear the owner's ordering state in `clearOwner(ownerId)` when the session ends.

- [ ] **Step 4: In-game smoke**

Ping 0 vs 150: with 150 the bot's shield re-raise and totem refill visibly lag, and the owner's knockback feedback on the bot arrives late; lowering ping mid-fight never snaps the bot backwards. Disable PacketEvents: practice still works with reaction delay only and the GUI reports packet delay unavailable.
Expected: all pass.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/org/pvpcore/features/practice src/test/java/org/pvpcore/features/practice
git commit -m "feat(practice): add ping simulation for bot reactions and cosmetic packets"
```

---

### Task 12: Bot inventory editor and kit selector GUIs

**Files:**
- Create: `src/main/java/org/pvpcore/features/practice/gui/BotInventoryEditorGui.java`
- Create: `src/main/java/org/pvpcore/features/practice/gui/BotKitSelectorGui.java`
- Modify: `src/main/java/org/pvpcore/features/practice/gui/PracticeMainGui.java` (open buttons)
- Test: in-game only; template rules covered by `BotInventoryMappingTest`.

**Interfaces:**
- Consumes: `GuiScreen`, `GuiPager`, `BotInventoryMapping`, `PracticeKitSource`, `BotSettings`.
- Produces: 54-slot editor (`0..35` main, `36..39` boots/leggings/chestplate/helmet, `40` offhand, `45` copy my inventory, `49` save & back, `53` clear) and a paginated kit selector with personal/public switch.

- [ ] **Step 1: Implement the editor with template semantics**

`InventoryClickEvent`/`InventoryDragEvent` on the top inventory: items moved in from the player's inventory are cloned into the template (`cloneOrNull`), the source stack is untouched; clicks that would move a template item into the player's inventory are cancelled. Closing without Save discards the staged copy. Save writes `settings.setKitContents(...)` and applies the kit to a live bot.

- [ ] **Step 2: Implement the kit selector**

`PracticeKitSource.personal(km, playerId, maxSlots)` and `publicKits(km)`; render 45 per page with `GuiPager`; navigation: previous, next, personal/public switch, back. Click applies to the bot (or stores as the pending template if no bot).

- [ ] **Step 3: In-game smoke**

Open the editor, drag a real item into a template slot: it stays in the player's inventory and appears in the template. Try shift-clicking a template item out: nothing moves into the real inventory. Save applies it to the bot. The kit selector lists personal slots up to `max-kits` and public kits, and pagination works with `kits.max-slots: 99`.
Expected: all pass.

- [ ] **Step 4: Commit**

```bash
git add src/main/java/org/pvpcore/features/practice/gui
git commit -m "feat(practice): add bot inventory editor and kit selector GUIs"
```

---

### Task 13: Full wiring, cross-version verification and release gate

**Files:**
- Modify: `src/main/java/org/pvpcore/PvPCorePlugin.java` (reload + disable order)
- Modify: `src/main/java/org/pvpcore/features/practice/PracticeModule.java` (`reload()`, `disable()`: endAll, unregister listeners, unload world)
- Modify: `src/main/java/org/pvpcore/features/practice/PracticeManager.java` (force-eject on reload/profile change)
- Modify: `docs/superpowers/specs/2026-12-12-practice-bot-design.md` only if a decision changed

**Interfaces:**
- Consumes: everything above.
- Produces: a verified feature.

- [ ] **Step 1: Final wiring**

`PracticeModule.reload()` re-reads config and force-ejects sessions when `enabled` turns false. `disable()` ends all sessions, unregisters listeners and the PacketEvents listener, and unloads the practice world without saving. `PvPCorePlugin.onDisable` already iterates modules in reverse dependency order; confirm practice disables before kits and combat.

- [ ] **Step 2: Full local check**

Run: `./gradlew check`
Expected: BUILD SUCCESSFUL; `checkSourceEncoding` passes; all unit tests pass.

- [ ] **Step 3: Four-version bridge smoke (owner's version bar)**

For each of `./gradlew runServer12111`, `./gradlew runServer262`, the global 26.3 server, and `./gradlew runServer264`:
- start the server, confirm the `BotNmsBridge` self-check log line names a resolved candidate;
- run `/practice void`, summon, hit the bot, confirm shield block, axe stun, totem pop, knockback and despawn;
- `/practice reset` restores blocks and `/practice leave` releases the slot.
Expected: all pass on all four versions. Any failure: report the version, the missing member from the log, and stop rather than claiming a pass.

- [ ] **Step 4: Final commit**

```bash
git add src/main/java/org/pvpcore/PvPCorePlugin.java src/main/java/org/pvpcore/features/practice
git commit -m "feat(practice): wire lifecycle, reload and cross-version verification"
```
