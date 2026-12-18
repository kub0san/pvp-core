plugins {
    // Lets Gradle download the JDK 25 toolchain when only an older JDK is installed.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "pvp-core"
