pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Kuromoji's last release crashes on Android; JitPack builds the fixed commit, and the AnkiDroid API is only
        // published there (ADR-0028). Exclusive, so Gradle never asks Maven Central for them and a rate-limited Central
        // can't fail the build.
        exclusiveContent {
            forRepository { maven("https://jitpack.io") }
            filter {
                includeGroup("com.github.atilika.kuromoji")
                includeGroup("com.github.ankidroid")
            }
        }
    }
}

rootProject.name = "Yomu"
include(":app")
include(":pipeline")
include(":ml")
include(":core")
include(":learning")
include(":dictionary-builder")
