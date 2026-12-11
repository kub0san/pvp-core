# Contributing to pvp-core

## Build setup

- **JDK 25** is required to build. Locally, Zulu 25 is installed under `C:\Tools\Java`; CI uses Temurin 25. The plugin itself emits Java 21 bytecode (`options.release.set(21)`), so it runs on Java 21+ servers.
- Build and test with the Gradle wrapper from the repository root:

```powershell
.\gradlew.bat build
.\gradlew.bat test
```

`build` depends on `shadowJar` and `check`; the shaded jar is written to `build/libs/pvp-core-<version>.jar` (`<version>` from `gradle.properties`). `check` also runs the `checkSourceEncoding` guard, so keep sources UTF-8.

## Test lanes

- Unit tests use JUnit 5 with MockBukkit (`mockbukkit-v26.3`) and run via `./gradlew test`.
- CI runs `./gradlew build` on Ubuntu. The `runServer*` tasks (`runServer`, `runServer12111`, `runServer262`, `runServer264`) start local smoke-test servers only — they are **not CI** and slow, interactive servers are not part of the automated gate.

## Dependency coordinates (known limitation)

- Compile classpath: `paper-api:1.21.11-R0.1-SNAPSHOT`. Test classpath: `paper-api:26.3.build.200-stable` paired with `mockbukkit-v26.3`. These snapshot/stable coordinates must be bumped together when either changes.
- PacketEvents is pinned in `build.gradle.kts` (currently `packetevents-spigot:2.15.0`, including the `runServer*` download URL in the same script).

## Dependency updates

Dependabot is configured in `.github/dependabot.yml` (Gradle and GitHub Actions ecosystems, weekly on Mondays, minor/patch updates grouped). Prefer letting Dependabot open the update PRs; bump the paired test coordinates above in the same change.

## Pull requests

- Keep changes scoped; update docs (especially command/permission tables) when behavior changes.
- Run `./gradlew build` locally and note the result in the PR.
