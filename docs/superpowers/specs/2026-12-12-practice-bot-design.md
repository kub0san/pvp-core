# Practice Bot: design

Date: 2026-12-12
Status: awaiting owner approval (revised after critical review)

## 1. Intent and why

Players on a PvP server need something to fight that behaves like a real
opponent: one that blocks with a shield, gets stunned by axes, pops totems,
takes knockback, and answers late when it has ping. Today pvp-core has no
such target; the only practice tooling is the existing `PRACTICE` server
profile, which toggles mechanics but spawns nothing.

The feature adds `/practice`: a per-player session with one configurable
bot, optionally in an isolated void arena, plus a GUI to configure the bot,
edit its inventory, and load the player's own or public kits onto it.

## 2. What the player sees

- `/practice` opens a chest GUI (or enters the arena when
  `void-world.default-enabled` is true).
- Power-user subcommands: `/practice local`, `/practice void`,
  `/practice reset`, `/practice leave`.
- **Summon / Despawn bot**: spawns the bot at the arena center (void) or in
  front of the player (local); becomes Despawn while one is active.
- **Edit bot inventory**: a 54-slot editor with the bot's 36 main slots,
  4 armor slots, offhand, "copy my inventory", "save", "clear".
- **Load kit**: paginated list of the player's kit slots (`1..max-kits`,
  default 99) and public kits; clicking applies the kit to the bot.
- **Bot settings**: ping (`0/25/50/70/100/150` ms via buttons), auto totem,
  auto shield, shield stun cooldown (`0/5/10` s), regear mode
  (`on death / 3 s idle / threshold / off`), knockback, natural regen.
- **Arena / mode controls**: outside the arena, enter the void arena or
  practice locally; inside, **Reset arena** and **Leave practice dimension**.

## 3. Goals

- One bot per session that behaves like a vanilla player in combat: shield
  blocking and axe stun, totem pops, armor/absorption, knockback, death.
- Configurable simulated latency that affects both the bot's reactions and
  the packets the practicing player receives about the bot.
- Full isolation between sessions: separate arena slot, separate block
  journal, separate bot, no shared state.
- Kits integration through the existing public kit seam.
- Everything optional and fail-closed: on a version where the bot cannot be
  built, the module reports why and `/practice` says it is unavailable; the
  rest of the plugin is unaffected.

## 4. Non-goals

- The bot does not attack the player, pathfind, or play a full duel.
- No per-player worlds: one practice world, many spaced-out slots.
- No persisted bot inventories or sessions across restarts.
- No support for more than one bot per player in this iteration.
- No new kit, storage or GUI framework: reuse `KitManager`, `GuiScreen`.

## 5. Anti-goals

- A bot that is only a zombie with armor (breaks shield/totem practice).
- A "ping" that is only cosmetic text in the GUI.
- A practice world that accumulates chunks or leaked blocks across sessions.
- Any crash or kick path from fake-player plumbing: a bot problem must
  degrade the practice feature, never the server.
- Any way for the practice GUI to duplicate or steal a player's real items.

## 6. Constraints from this repo

- Compiled against `paper-api:1.21.11`; the same jar runs on 1.21.11 through
  26.4. Newer APIs are reached by reflection (`org.pvpcore.util.VersionSupport`,
  `org.pvpcore.util.Reflect`, and existing mechanics such as
  `legacyprojectiles/TickCountAccess`).
- No paperweight/NMS compile dependency exists. All NMS access is reflective,
  resolved once, cached in MethodHandles, and fail-closed.
- Paper runs Mojang-mapped NMS at runtime; class names are stable in
  principle across the range, members are not.
- `PacketEvents` is optional (compileOnly 2.15.0, runtime fail-closed).
- Feature modules implement `org.pvpcore.module.PvPCoreModule`, are ordered
  by `dependsOn()`, and are listed in `PvPCorePlugin#featureModules()`.
- GUIs extend `org.pvpcore.gui.base.GuiScreen` with a `GuiSession`.
- `KitManager` is the only public kits seam (ADR 0008).
- Source files must be UTF-8 (`checkSourceEncoding`); `./gradlew check` is
  the verification gate.

## 7. Approaches for the bot (decided by the owner)

1. **Fake NMS player** (chosen): construct a real `ServerPlayer`, place it in
   the level, and let vanilla run damage, shield, totem, knockback and
   physics. Exact behavior, because it is the same code path as a player.
   Cost: reflective construction of player, connection and join sequence;
   the most version-fragile part of the feature.
2. Packet-driven player NPC plus a hidden real entity. Cheaper and more
   stable, but shield block, axe stun and totem would be simulated by us,
   which is the opposite of what this practice bot is for.
3. Plain equipped mob. Cheapest, but mobs do not block with shields or pop
   totems like players; rejected as a practice target.

The owner chose 1 after being shown the trade-off. The design front-loads
the risk: one reflective bridge, one runtime self-check, fail-closed.

## 8. Decisions

### 8.1 How the bot exists (my call)

The bot is a real NMS `ServerPlayer` registered through the server's
player-list join path (the path Carpet-style fake players use), with a
`Connection` backed by an embedded channel. Chosen over "entity only, not
in the player list" because `ServerPlayer#tick()` assumes a connection and
player-list bookkeeping; the join path is what fake-player projects
actually exercise.

Isolation duties that come with it:

- The bot appears in `Bukkit.getOnlinePlayers()`; every practice listener
  ignores bot UUIDs, and the module keeps a registry of bot UUIDs.
- **Registry before join**: the bot UUID is registered in
  `PracticeManager` *before* it is added to the level/player list, so
  listeners can recognise it from the first event.
- Join/quit messages are cleared and advancement/recipe/tab traffic for
  bot UUIDs is suppressed by an `EventPriority.LOWEST` listener. Other
  plugins may still react to the join; that is an accepted, documented
  limitation of fake players.
- Visibility: the bot is hidden from every player except its owner with
  `Player#hidePlayer(plugin, bot)` (and re-hidden for late joiners). Tab
  entry is removed or listed false via `ClientboundPlayerInfoUpdatePacket`.
- Embedded channel: an `EmbeddedChannel` whose outbound tail handler
  releases messages (`ReferenceCountUtil.release`) so fake outbound packets
  never accumulate in Netty.
- Removal: discard from the level, remove from the player list, send
  remove-entity and player-info-remove packets to the owner, and delete
  `<world>/playerdata/<uuid>.dat` and `.dat_old` asynchronously.

### 8.2 The bot is wrapped, not re-created (my call)

`PracticeBot` holds the NMS handle as `Object` plus its entity id and UUID.
When Bukkit types are convenient (inventory, attributes, health), it uses
`handle.getBukkitEntity()` reflectively, which returns the server's own
`CraftPlayer` for that `ServerPlayer`. We never construct a `CraftPlayer`
ourselves.

### 8.3 One bot per session (my call)

The config template says `max-bots-per-player: 1`. This iteration implements
exactly one active bot per session. Values above 1 are clamped to 1 with a
startup log line; a `shortcut:` comment in code records the limit.

### 8.4 Latency semantics (my call)

`ping-ms` P is one-way simulated latency, clamped 0..500:

- **Bot reactions** (raise shield after stun, refill totem hand, regear
  triggers) are scheduled P ms later on the server scheduler,
  `ceil(P/50)` ticks, minimum 1 tick when P > 0.
- **Packets to the owner** about the bot (entity velocity, equipment,
  metadata, status, animation) are delayed P ms by a PacketEvents outgoing
  listener, only for the owner's connection and only when the packet's
  entity id is the bot's. P = 0 means no interception.

Packet delay requires PacketEvents; reaction delay does not. Without
PacketEvents the GUI shows packet delay as unavailable and only reactions
lag.

Safety rules for the listener:

- Never retain `event.getByteBuf()` across ticks. Extract the fields and
  construct a fresh typed wrapper to re-send.
- Delivery is monotonic per session:
  `targetTick = max(lastTargetTick, currentTick + delayTicks)`. Lowering
  `ping-ms` mid-fight must never deliver an old packet after a newer one.
- Replayed packets must not be delayed again: a `ThreadLocal<Boolean>`
  replay guard set around the re-send, not packet identity.
- The delayed set stays cosmetic. Movement/teleport/rotation packets are
  not delayed, so the bot's position is perceived live while knockback,
  equipment, metadata, status and animation arrive late. Held-item packets
  are not in the set: observers see hand swaps through entity equipment.

### 8.5 Arena model (my call)

One shared void world `pvpcore_practice` created lazily with a no-op
`ChunkGenerator`. On enable, a leftover world folder on disk is deleted
before creation (only when the world is not already loaded, e.g. by
Multiverse). Immediately after creation: auto-save off, keep spawn
unloaded, mob spawning off, keep inventory on, daylight cycle off. On
disable the world is unloaded without saving.

Slots are integers spaced `grid-spacing` (2048) blocks along X at
`platform-y`; a `PriorityQueue<Integer>` recycles released slots. The
platform is rebuilt on allocation and removed on release.

Block changes inside the build radius are journaled by packed position to
the *previous* `BlockData`:

- `BlockPlaceEvent`: `getBlockReplacedState()` is the original.
- `BlockBreakEvent`: the block's current data before removal.
- `BlockFromToEvent`, `BlockIgniteEvent`, `BlockFadeEvent`,
  `BlockFormEvent`, `BlockPistonExtendEvent`, `BlockPistonRetractEvent`,
  `PlayerBucketEmptyEvent`, `PlayerBucketFillEvent`, `EntityExplodeEvent`,
  `BlockExplodeEvent`: record each affected block before the change.

Reset restores only journaled blocks, removes non-player entities in the
arena bounds, and rebuilds the platform. Release does reset, removes the
platform, and returns the slot.

Players below `void-fall-y` are teleported back to the arena center with
fall distance and velocity cleared. Players are teleported with
`teleportAsync`; the GUI opens one tick after completion so the inventory
is not closed by the cross-world teleport.

### 8.6 Session rules (my call)

- One `PracticeSession` per owner, held in a main-thread map.
- `/practice` requires `pvpcore.practice.use` (default true).
- If `block-when-combat-tagged` and the owner is combat-tagged (from
  `CombatTagFeature#getCombatManager()`, null-safe) without
  `pvpcore.combat.bypass`, the command is refused with a message.
- The return location is captured once, when the session starts.
- Leaving the practice world by any teleport, quitting, dying, or disabling
  the module ends the session: bot removed, arena reset and released,
  player returned if still online and still in the practice world.
- In local mode, the bot despawns when the owner is more than
  `local-spawn.max-distance` away; the session (and settings) stays.
- In local mode, `local-spawn.allow-explosions` (default false) clears the
  block list of explosions near a practice bot while leaving entity damage
  and knockback intact, so crystal/anchor practice cannot grief the world.
  Existing spawn protection / WorldGuard restrictions still apply.
- Combat tagging is excluded in both directions: a hit by the owner on
  their bot never tags either of them. `CombatManager` gains one generic
  seam: an optional pair predicate (`attacker, victim`) consulted before
  tagging. Practice registers "either party is a practice bot".
- Damage to the bot from anyone but the owner, and environmental damage,
  is cancelled (void falls and admin removal excepted).

### 8.7 Bot behavior (my call)

Per tick, server thread only:

- **Facing**: face the nearest imminent threat within 6 blocks
  (`EndCrystal` or `PrimedTnt`, otherwise the owner), because explosion
  damage uses the explosion center for the shield's front-cone check.
  Update body yaw/pitch and head yaw (`ServerPlayer#setYHeadRot`) so the
  client renders the turn consistently.
- **Shield**: if auto-shield and a shield is equipped, it is held up
  continuously (`startUsingItem` on the shield hand) while not stunned.
  After an axe stun: stop using it, and override the shield cooldown one
  tick later, because vanilla's `disableShield` (100 ticks) runs in the
  same attack pipeline and would otherwise overwrite the configured value.
  Re-raise after `cooldown + P`.
- **Hands**: offhand is reserved for the shield while auto-shield is on;
  totem refill then fills the main hand (a totem works in either hand and
  the bot never attacks). Without auto-shield, totems refill the offhand.
- **Regear modes**: `ON_DEATH` (default: reapply the kit on death, so kill
  combos and totem chains are not interrupted), `IDLE_3S` (after 60 ticks
  without damage), `THRESHOLD` (health at or below the configured
  threshold) and `OFF`. The old `regear-health-threshold` key remains the
  threshold value for `THRESHOLD`.
- **Natural regen off** is approximated by pinning food to 17 (no regen,
  no starvation); on restores 20/20. Documented approximation.
- **Knockback off** sets the knockback-resistance attribute to 1.0 instead
  of fighting the velocity each tick.
- **Death**: drops cleared, no exp, no death message; the bot is re-created
  fresh at its spawn anchor with the same settings and kit.

### 8.8 GUI (my call)

Three `GuiScreen` subclasses with `GuiSession.ofPlugin(plugin)`:
`PracticeMainGui`, `BotInventoryEditorGui` (editable via the editor
pattern), `BotKitSelectorGui` (`GuiPager`, 45 kits per page,
personal/public switch). All clicks are guarded by owner check and
permission.

The inventory editor is a template editor: items dragged in from the
player's inventory are cloned, never removed from the player, and items
can never be pulled from the bot's template into the player's inventory.
Closing without Save leaves the template unchanged.

The kit list uses `KitManager#getPlayerKit(uuid, slot)`,
`#getPublicKit(id)` and `#getPublicKitList()`; the max slot count is read
from the kits config (`max-kits`, via `KitsContext`/`KitSlots`), never from
kits internals.

### 8.9 Command, config, profile (my call)

- `/practice [local|void|reset|leave]` is a Bukkit command declared in
  `plugin.yml`, executed by the practice module (same pattern as the
  teleport module's top-level commands), with tab completion. Permissions:
  `pvpcore.practice.use` (true), `pvpcore.practice.admin` (op).
- `practice/config.yml` is bundled and managed by `ConfigUpdater.updateAll`.
- `ServerProfile` gains a `practiceEnabled` field: `PRACTICE` and `CRYSTAL`
  write practice enabled, `SURVIVAL` disabled. `ProfileFeatureCommands`
  applies it and `ServerProfileTest` covers it.
- `/practice reset` requires being in the arena; `/practice leave` is the
  same as the GUI Leave button.

### 8.10 Session state machine (my call)

- `/practice` creates the session (settings from config defaults, owner,
  return location) and opens the main GUI. With void enabled it first
  allocates a slot, builds the platform, `teleportAsync`s the owner, and
  opens the GUI one tick after the teleport completes. `/practice local`
  skips the teleport; `/practice void` forces it.
- The void mode is chosen at entry. While the owner is in the arena the
  toggle is replaced by **Reset arena** and **Leave practice dimension**;
  there is no mid-session mode switch. With a bot active, changing modes is
  not offered.
- **Summon** requires no active bot and spawns it at the arena center
  (void) or in front of the owner (local). **Despawn** removes only the bot.
- **Leave** ends the session: bot removed, arena reset and slot released,
  owner teleported to the return location. A later `/practice local` starts
  a fresh local session; no per-player mode preference is persisted.
- Owner death, quit, or any teleport out of the practice world ends the
  session. In the practice world players keep inventory, so death costs
  nothing; a respawned owner is sent to the return location.
- Bot death is not session death: the bot is re-created at its spawn
  anchor with the same settings and kit.
- `/pvp-core reload`, a profile change, or module disable ends every
  session (force-eject) and returns owners to their return locations.
- Local-mode distance despawn removes the bot only (see 8.6).

## 9. Architecture

```
org.pvpcore.features.practice
  PracticeModule          implements PvPCoreModule (dependsOn kits, combat)
  PracticeManager         sessions, entry/exit, bot registry
  PracticeListener        damage, stun, resurrect, death, blocks, void fall,
                          join suppression, quit, teleport
  PracticeCommand         /practice [local|void|reset|leave] + tab completion
  PracticeMessages        messages.yml keys (MiniMessage)
  config/PracticeConfig   typed config
  model/PracticeSession   owner, settings, return location, arena slot, journal
  model/BotSettings       mutable settings + 41-slot kit contents
  model/RegearMode        ON_DEATH, IDLE_3S, THRESHOLD, OFF
  world/PocketDimensionManager  void world, slot pool, platform, journal restore
  bot/BotNmsBridge        reflective NMS construction/join/remove, self-check
  bot/PracticeBot         handle wrapper, per-tick behavior, shield/totem/regear
  bot/BotReactionScheduler ms -> ticks scheduling
  bot/BotPingPacketListener    PacketEvents outgoing delay (registered only if present)
  gui/PracticeMainGui, BotInventoryEditorGui, BotKitSelectorGui
```

Enable order: `practice` depends on `kits` and `combat`, so it enables after
them and disables before them. `PracticeModule#reload()` re-reads its config
and is called from `/pvp-core reload`.

`BotNmsBridge.resolve()` runs at enable: it resolves the classes and handles
for player construction, join, removal, item use and packet sending. Any
failure is reported with the missing member and the practice module disables
itself (fail closed); `/practice` then replies with that reason.

## 10. Version compatibility strategy

All NMS names and members live in `BotNmsBridge` only. It follows the
`TickCountAccess` pattern: `Class.forName`, `getMethod`/`getDeclaredField`,
`MethodHandles`, composed call sites, cached. Known version splits
(`ServerGamePacketListenerImpl` constructor signatures, join method
signatures, `ClientInformation` factories, listed-player info packets) are
resolved by trying a small ordered list of candidate signatures and keeping
the first that resolves. The self-check logs which candidate was used, so a
future Paper update is diagnosed from the log line. Nothing outside the
bridge knows NMS names.

Version bar (owner decision): the bridge must be proven on the full stated
range, 1.21.11, 26.2, 26.3 and 26.4. The plan therefore includes
per-version signature research and a smoke run on each (`runServer12111`,
`runServer262`, `runServer`/global 26.3, `runServer264`). A version where a
signature genuinely cannot be resolved is still fail-closed, but that is a
finding to report, not an accepted default.

## 11. Testing and verification

Unit tests (MockBukkit/JUnit, no NMS):

- grid slot allocation/release/reuse, platform coordinates;
- packed block position round-trip (including negative coordinates);
- settings clamping (ping 0..500, cooldown >= 0);
- ping ms to ticks (0 -> 0, 1 -> 1, 50 -> 1, 51 -> 2) and monotonic packet
  target ticks when ping drops mid-session;
- kit contents to inventory slot mapping (36 + armor + offhand);
- `ServerProfile` practice toggle per profile.

In-game verification on each supported version:

- bridge self-check resolves and logs its candidate;
- bot spawns, is hidden from tab and other players, faces threats, takes
  hits, blocks, is stunned by an axe, pops a totem, is knocked back, dies
  and respawns;
- ping 0 vs 150 changes reaction timing and packet delay without reordering;
- void arena teleport, reset restores blocks, disconnect releases the slot;
- kit selector shows personal and public kits up to `max-kits`;
- combat-tagged players without bypass are refused;
- `/pvp-core profile practice` enables the module.

`./gradlew check` must pass before any in-game pass is claimed. The bot
smoke test (spawn, hit, block, axe stun, totem, despawn) must pass on
1.21.11, 26.2, 26.3 and 26.4 to meet the owner's version bar.

## 12. What is left to the builder

- Exact reflective signatures (resolved at runtime; the bridge owns them).
- GUI layout details within the `GuiScreen` conventions.
- Message wording.
- The precise candidate-signature lists per version.

## 13. Risks

- Fake-player construction is the riskiest part and may need adjustment on a
  specific Paper build; the fail-closed path keeps that contained.
- Player-list registration can interact with other plugins that count or
  react to joins. Mitigations: registry, hidden tab entry, cleared messages,
  deleted playerdata; other plugins' reactions remain a documented limit.
- Packet delay can desync visuals if it delays a packet the client needs to
  acknowledge state; the delayed set is limited to cosmetic entity packets
  with monotonic ordering.
- Arena journaling misses a block mutation it does not listen for; the
  listener set must cover every event that can change blocks in the arena.
- The reflective bridge is proven per version; a signature that resolves but
  behaves differently on one version is caught only by that version's smoke
  test.
