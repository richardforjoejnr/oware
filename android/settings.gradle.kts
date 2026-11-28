// One Gradle build for every Android app and the Kotlin modules they share (docs/ANDROID.md §7.3).
// The modules mirror the Swift packages one for one, with the same type and function names.
pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "lelu-android"

include(":engines:oware-engine")
include(":kits:match-kit")
include(":apps:lelu-oware")
