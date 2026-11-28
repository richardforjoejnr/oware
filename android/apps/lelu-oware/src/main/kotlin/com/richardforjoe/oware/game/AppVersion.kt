package com.richardforjoe.oware.game

/** Where this copy of the app came from: a release build (Play, or a build handed to friends) or Android Studio. */
enum class AppChannel(val rawValue: String) {
    /** A release build. Never labelled "Beta" or "Test": the store's reviewers read that as a pre-release (iOS, guideline 2.2). */
    Store(""),
    Development("Development");

    companion object {
        /** A debug build is one from Android Studio or `./gradlew installDebug`. */
        fun current(debug: Boolean): AppChannel = if (debug) Development else Store
    }
}

/**
 * "Version 1.2.0 (42)" for Settings, with "· Development" for debug builds only. The twin of the
 * iOS `AppVersion`; versions are set by the release pipeline.
 */
object AppVersion {
    fun label(version: String, build: String, channel: AppChannel): String {
        val base = "Version $version ($build)"
        return if (channel == AppChannel.Development) "$base · ${channel.rawValue}" else base
    }
}
