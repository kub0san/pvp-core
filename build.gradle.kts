import xyz.jpenilla.runpaper.task.RunServer
import org.gradle.api.attributes.java.TargetJvmVersion
import java.io.File
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

plugins {
    id("java-library")
    id("com.gradleup.shadow") version "9.6.1"
    id("xyz.jpenilla.run-paper") version "3.1.0"
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.codemc.io/repository/maven-releases/")
    // Multiverse-Core: optional at runtime, used for world lifecycle work.
    maven("https://repo.onarandombox.com/content/groups/public/")
    maven("https://jitpack.io")
    maven("https://maven.enginehub.org/repo/")
}

// Lock the shipped runtime classpath so the shaded jar's dependencies are reproducible.
// Test-only configurations stay unlocked: paper-api snapshots change over time.
configurations.named("runtimeClasspath") {
    resolutionStrategy.activateDependencyLocking()
}

dependencies {
    // Compile against the oldest supported Paper API so the jar stays binary-compatible with
    // every server from 1.21.11 up to 26.4.1. APIs added after 1.21.11 are reached through
    // reflection; org.pvpcore.util.VersionSupport reports and compares the running version.
    compileOnly("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    // PacketEvents 2.15.0 supports every Minecraft version this plugin targets (1.21.11-26.4.1).
    // Optional at runtime: Faster Crystals and Shield Fixes need it.
    compileOnly("com.github.retrooper:packetevents-spigot:2.15.0")

    // Kits module (merged PerPlayerKit) dependencies.
    implementation("com.github.stefvanschie.inventoryframework:IF:0.12.2")
    implementation("com.zaxxer:HikariCP:7.1.0")
    // SQLite JDBC driver: HikariCP configures org.sqlite.JDBC explicitly, but nothing on the
    // runtime/shaded classpath provided it, so every kits storage connection failed at enable.
    // The default artifact bundles natives for ~17 OS/arch combinations (11 MB of the jar);
    // shadowJar below keeps only the x86_64 binaries for Linux and Windows.
    implementation("org.xerial:sqlite-jdbc:3.55.0.0")
    compileOnly("com.sk89q.worldguard:worldguard-bukkit:7.0.22")
    compileOnly("com.sk89q.worldedit:worldedit-bukkit:7.4.6")

    // Command framework (shaded). See https://docs.commandapi.dev/dev-setup/shading.html
    implementation("dev.jorel:commandapi-paper-shade:12.1.0")

    // Managed config layer (org.pvpcore.config.managed). 4.2.0 is the latest 4.x on Maven Central.
    implementation("org.spongepowered:configurate-yaml:4.2.0")

    // Unit tests: MockBukkit v26.3 is built for Paper 26.3 and Java 25. The tests therefore
    // run against paper-api 26.3 while the plugin itself still compiles against the 1.21.11
    // floor. Both test artifacts are JVM-25 only, so request their JVM 25 variants per
    // dependency; the configuration stays at Java 21, which keeps CommandAPI resolving its
    // plain (non-shadowed) jar. Packet/GUI behaviour still needs a real server.
    testImplementation("io.papermc.paper:paper-api:26.3.build.273-stable") {
        attributes { attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, 25) }
    }
    testImplementation("org.mockbukkit.mockbukkit:mockbukkit-v26.3:4.134.1") {
        attributes { attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, 25) }
    }
    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter:6.1.3")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:6.1.3")
    // Hard PacketEvents consumers are instantiated by the dependency-declaration test.
    testRuntimeOnly("com.github.retrooper:packetevents-spigot:2.15.0")
}

java {
    // Build with the local JDK (25) but emit Java 21 bytecode, because Paper 1.21.11 runs on
    // Java 21. Newer Paper versions run the same jar on Java 25.
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

// The plugin ships its runtime dependencies (HikariCP, SQLite JDBC, InventoryFramework,
// CommandAPI) inside a shaded jar. Adventure comes from the server itself: the bundled
// adventure-platform-bukkit 4.x did not recognise Paper 26.x's Adventure 5 and silently
// dropped every message. Disable the plain jar: it writes the same filename and would
// otherwise replace the shaded jar (dropping bundled dependencies and resources) during build.
tasks.jar {
    enabled = false
}

tasks.shadowJar {
    archiveClassifier.set("")
    relocate("com.github.stefvanschie.inventoryframework", "org.pvpcore.inventoryframework")
    relocate("dev.jorel.commandapi", "org.pvpcore.libs.commandapi")
    relocate("org.spongepowered.configurate", "org.pvpcore.libs.configurate")
    relocate("io.leangen.geantyref", "org.pvpcore.libs.geantyref")
    // Paper provides its own SnakeYAML on the server classpath; an unrelocated copy would conflict.
    relocate("org.yaml.snakeyaml", "org.pvpcore.libs.snakeyaml")

    // sqlite-jdbc ships a native library for every OS/arch it supports (~11 MB compressed).
    // The plugin only needs the ones for the machines it actually runs on: the Linux x86_64
    // production server and the Windows x86_64 local test server. Anything else (ARM, musl,
    // FreeBSD, macOS) is dropped. Kits storage will fail on those platforms unless a matching
    // native is supplied externally via java.library.path.
    exclude { element ->
        element.path.startsWith("org/sqlite/native/") &&
            !element.path.startsWith("org/sqlite/native/Linux/x86_64/") &&
            !element.path.startsWith("org/sqlite/native/Windows/x86_64/")
    }
}

tasks.named("build") { dependsOn("shadowJar") }

// PacketEvents is only needed by the runServer dev tasks. run-paper's url() download cannot
// verify a checksum, so fetch it here and reject a moved release tag or tampered asset before
// the server loads it.
val packetEventsJar = layout.buildDirectory.file("packetevents/packetevents-spigot-2.15.0.jar")
val downloadPacketEvents = tasks.register("downloadPacketEvents") {
    val url = "https://github.com/retrooper/packetevents/releases/download/v2.15.0/packetevents-spigot-2.15.0.jar"
    val sha256 = "dbb8c7220f8ba5ef693e1d3c2296d42845d6a6d707a39ad5ab8599cceee92295"
    val jar = packetEventsJar.get().asFile
    outputs.file(jar)
    doLast {
        if (!jar.exists()) {
            jar.parentFile.mkdirs()
            URI(url).toURL().openStream().use { input -> jar.outputStream().use { input.copyTo(it) } }
        }
        val actual = MessageDigest.getInstance("SHA-256").digest(jar.readBytes())
            .joinToString("") { "%02x".format(it) }
        if (actual != sha256) {
            jar.delete()
            throw GradleException("PacketEvents checksum mismatch: expected $sha256, got $actual")
        }
    }
}

fun RunServer.configurePvpCore(minecraftVersion: String, runDir: String = "run") {
    this.minecraftVersion(minecraftVersion)
    args("--nogui")
    jvmArgs("-Xms2G", "-Xmx2G")
    // The shared run/ world is in the newest format; older servers cannot open it, which
    // made the compat tasks fail before the plugin was ever loaded. Give each compat line
    // its own isolated server directory instead.
    runDirectory(File(runDir))
    // Plugin jar auto-detection only happens for the default run task; custom tasks must
    // add their plugin jars manually, otherwise the server boots without pvp-core at all.
    pluginJars(tasks.shadowJar)
    // Optional dependency for Faster Crystals and Shield Fixes. The same PacketEvents build
    // supports all target server versions; downloadPacketEvents verifies its checksum.
    pluginJars(packetEventsJar)
    dependsOn(downloadPacketEvents)
}

tasks {
    withType<JavaCompile> {
        options.encoding = "UTF-8"
        // Emit Java 21 bytecode so the plugin also loads on servers still running Java 21.
        options.release.set(21)
        options.compilerArgs.addAll(listOf("-Xlint:deprecation", "-Xlint:unchecked"))
    }

    // Guard against silent source corruption. Windows PowerShell 5.1 writes files as
    // ASCII by default, which turns characters like the section sign into '?' and
    // quietly breaks regexes and message formatting. Any source file that is not
    // valid UTF-8, or that contains the replacement character, fails the build.
    register("checkSourceEncoding") {
        group = "verification"
        description = "Fails the build if any source or resource file is not valid UTF-8."
        val sourceDirs = listOf("src/main/java", "src/main/resources", "src/test/java")
        val files = sourceDirs.map { dir ->
            fileTree(dir) { include("**/*.java", "**/*.yml", "**/*.yaml", "**/*.md") }
        }
        inputs.files(files)
        outputs.upToDateWhen { false }
        doLast {
            val utf8 = StandardCharsets.UTF_8
            val problems = mutableListOf<String>()
            files.flatMap { it.files }.forEach { file ->
                val bytes = file.readBytes()
                // Decoding invalid UTF-8 yields U+FFFD, so this single check catches both
                // malformed byte sequences and literal replacement characters already in the file.
                val text = String(bytes, utf8)
                if (text.contains('\uFFFD')) {
                    problems += "${file.path} is not valid UTF-8 or contains the replacement character (U+FFFD)"
                }
            }
            if (problems.isNotEmpty()) {
                problems.forEach { logger.error(it) }
                throw GradleException("Source encoding check failed:\n" + problems.joinToString("\n"))
            }
        }
    }

    test { useJUnitPlatform() }

    named("check") { dependsOn("checkSourceEncoding") }

    // Latest supported version.
    runServer {
        configurePvpCore("26.3")
    }

    // Compatibility smoke tests for the oldest and newest non-26.3 target. Each gets an
    // isolated server directory (a fresh world) because the shared run/ world is in the
    // 26.3 format and older servers cannot open it.
    register<RunServer>("runServer12111") {
        configurePvpCore("1.21.11", "run/1.21.11")
    }
    register<RunServer>("runServer262") {
        configurePvpCore("26.2", "run/26.2")
    }
    register<RunServer>("runServer264") {
        configurePvpCore("26.4", "run/26.4")
    }

    processResources {
        val props = mapOf("version" to version)
        filesMatching("plugin.yml") {
            expand(props)
        }
    }
}