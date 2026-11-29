package com.richardforjoe.oware

import com.richardforjoe.oware.game.AppChannel
import com.richardforjoe.oware.game.AppVersion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** The twin of the iOS `AppVersionTests`. */
class AppVersionTest {
    @Test
    fun `store builds show only the version`() {
        assertEquals("Version 1.2.0 (202609271730)", AppVersion.label(version = "1.2.0", build = "202609271730", channel = AppChannel.Store))
    }

    /**
     * On iOS a "Beta" label on a sandbox build made 1.0.0 look like a pre-release to App Review.
     * Android has one kind of release build (Play's, and the ones handed to friends), and it
     * never says Beta or Test.
     */
    @Test
    fun `release builds never say Beta`() {
        val label = AppVersion.label(version = "1.3.0", build = "42", channel = AppChannel.current(debug = false))
        assertEquals("Version 1.3.0 (42)", label)
        assertFalse("Beta" in label || "Test" in label)
    }

    @Test
    fun `development builds say so`() {
        assertEquals(AppChannel.Development, AppChannel.current(BuildConfig.DEBUG), "tests run a debug build")
        assertEquals("Version 0.1.0 (1) · Development", AppVersion.label("0.1.0", "1", AppChannel.Development))
    }
}
