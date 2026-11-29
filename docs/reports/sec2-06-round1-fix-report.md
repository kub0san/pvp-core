# SEC2-06 round 1 review fixes

Follow-up to commit `6dc57d4` in worktree `C:\Projects\.worktrees\issue-24-sec002`.

## Changes

1. **Hard PacketEvents consumers must declare the requirement (finding 1).**
   Added `packetEventsConsumersDeclareTheirRequirement()` to
   `MechanicRegistryDependencyTest`. It asserts that `FasterCrystalsMechanic`,
   `ShieldFixesMechanic`, `InstantPearlCatchMechanic` and `AntiTotemGhostMechanic` all
   return `true` from `requiresPacketEvents()`, and that the two opportunistic users
   (`LegacyPearlsMechanic`, `ShieldSyncMechanic`) do not. A blanket "any PE import must
   declare" rule would be wrong for those two.
   - `testRuntimeOnly("com.github.retrooper:packetevents-spigot:2.14.0")` was added in
     `build.gradle.kts` because `InstantPearlCatchMechanic` references PE types directly
     and cannot be instantiated on the test runtime classpath otherwise. This is the
     same artifact already declared `compileOnly`; no new dependency was introduced.

2. **Core enable path now covered (finding 2).**
   Added `enablePathRefusesMechanicWhoseDependencyDisablesDuringEnable()`: a stub returns
   `true` from `enable()` while disabling its required plugin inside `enable()`, then the
   registry's `set()` path must call `disable()` and end at `MISSING_DEPENDENCY`. This
   exercises the post-enable `checkRequirements(..., false)` in `enableSafely()` that the
   five static-gate tests never touched.

3. **No new static (finding 3).**
   `MechanicRegistry.checkRequirements` is now a package-private instance method; the
   tests construct a registry in `setUp()` and call it on that instance.

4. **Testability of the real enable path.**
   `PvPCorePlugin` is no longer `final`, and the test adds a `TestPlugin` subclass that
   overrides `onLoad`/`onEnable`/`onDisable` to no-ops. MockBukkit needs a subclassable
   main class to create a plugin with a valid classloader; without this, the enable path
   cannot be driven in MockBukkit. No runtime behaviour changed.

## Covering tests and commands

Test file: `src/test/java/org/pvpcore/mechanic/MechanicRegistryDependencyTest.java`
(7 tests, all passing):

- `packetEventsConsumersDeclareTheirRequirement`
- `enablePathRefusesMechanicWhoseDependencyDisablesDuringEnable`
- `declaredPacketEventsRequirementCannotPassWithoutThePlugin`
- `deferredCheckCanInstallLateStartHookButFinalCheckCannot`
- `rejectsMissingRequiredPlugin`
- `rejectsInstalledButDisabledRequiredPlugin`
- `acceptsEnabledRequiredPlugin`

```text
> ./gradlew check --console=plain --rerun-tasks
BUILD SUCCESSFUL in 18s
```

Full suite result: 48 XML suites, 250 tests, 0 failures, 0 errors.

Regression proof (temporary, reverted before commit):

- Removing the post-enable check in `MechanicRegistry.enableSafely()` made
  `enablePathRefusesMechanicWhoseDependencyDisablesDuringEnable()` fail
  (`1 test completed, 1 failed`).
- Flipping `FasterCrystalsMechanic.requiresPacketEvents()` to `false` made
  `packetEventsConsumersDeclareTheirRequirement()` fail
  (`1 test completed, 1 failed`).

## Deferred minors (not fixed, per review instruction)

- Unused `PluginMock` import in `MechanicRegistryDependencyTest`.
- `waitingAllowed=true` on the manual toggle path.
- `refuse()` outside the local guard.

## Risk / notes

- Only the four known hard PE consumers are enumerated; a brand-new hard consumer would
  need to be added to that test list. A generic "detect PE usage" rule would also flag
  the opportunistic consumers, so the focused list is deliberate.
- Making `PvPCorePlugin` non-final is a source-level API widening (subclassing is now
  possible); no behaviour or configuration changed.
