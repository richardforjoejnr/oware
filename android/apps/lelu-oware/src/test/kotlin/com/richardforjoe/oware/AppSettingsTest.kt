package com.richardforjoe.oware

import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.AppSettings
import com.richardforjoe.oware.game.BoardUse
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The twin of the iOS `AppSettingsTests`. Its two tests about repairing leaked test preferences
 * have no twin: that leak was in iOS builds before 2026-09-24, and no Android build ever wrote a
 * test's speed or silence to the player's settings (the first test here holds it to that).
 */
class AppSettingsTest {
    @Test
    fun `test mode is instant and silent but never saved`() {
        val folder = TestSupport.folder()
        val settings = AppSettings(folder, testMode = true)
        assertEquals(AppSettings.AnimationSpeed.Instant.rawValue, settings.effectiveSpeed)
        assertFalse(settings.effectiveSound)
        assertFalse(settings.effectiveHaptics)
        assertFalse(File(folder, "settings.json").exists(), "test mode must not persist")
        assertEquals(AppSettings.AnimationSpeed.Normal, settings.animationSpeed, "the player's own preference is untouched")
        assertTrue(settings.soundEnabled && settings.hapticsEnabled)

        // A choice made during a test run is the player's own speed, never Instant.
        settings.chooseVariant(RuleSet.Variant.Abapa)
        val saved = File(folder, "settings.json").readText()
        assertTrue("\"animationSpeed\":1.0" in saved && "\"soundEnabled\":true" in saved && "\"hapticsEnabled\":true" in saved, saved)
    }

    /**
     * House names and per-house counts: off in ordinary games unless switched on. The lesson
     * names houses, so it always shows both; riddles never name a house but are solved by counting,
     * so they show the counts only. The stores' score is not part of this setting.
     */
    @Test
    fun `house labels are off in games, names in lessons, counts in riddles`() {
        val folder = TestSupport.folder()
        val settings = AppSettings(folder)
        assertFalse(settings.showHouseLabels, "off by default")
        assertFalse(settings.labelsHouses(required = BoardUse.Game.namesHouses), "a game shows no names")
        assertFalse(settings.labelsHouses(required = BoardUse.Game.countsSeeds), "a game shows no counts")
        assertTrue(settings.labelsHouses(required = BoardUse.Lesson.namesHouses), "the lesson names houses")
        assertTrue(settings.labelsHouses(required = BoardUse.Lesson.countsSeeds), "the lesson counts seeds")
        assertFalse(settings.labelsHouses(required = BoardUse.Riddle.namesHouses), "a riddle names no houses")
        assertTrue(settings.labelsHouses(required = BoardUse.Riddle.countsSeeds), "a riddle counts seeds")
        settings.chooseHouseLabels(true)
        assertTrue(AppSettings(folder).showHouseLabels, "the choice persists")
        assertTrue(settings.labelsHouses(required = BoardUse.Game.namesHouses), "switched on, games show names")
        assertTrue(settings.labelsHouses(required = BoardUse.Game.countsSeeds), "switched on, games show counts")
        assertTrue(settings.labelsHouses(required = BoardUse.Riddle.namesHouses), "switched on, riddles show names too")
    }

    @Test
    fun `Nam-Nam is the default rule set for new games`() {
        val folder = TestSupport.folder()
        val settings = AppSettings(folder)
        assertEquals(RuleSet.Variant.NamNam, settings.variant)
        assertEquals(RuleSet.Variant.NamNam, settings.rules.variant)
        settings.chooseVariant(RuleSet.Variant.Abapa)
        assertEquals(RuleSet.Variant.Abapa, AppSettings(folder).variant, "the choice persists")
    }

    @Test
    fun `a normal launch plays at the chosen speed with sound and haptics`() {
        val settings = AppSettings(TestSupport.folder())
        assertEquals(1.0, settings.effectiveSpeed)
        assertTrue(settings.effectiveSound)
        assertTrue(settings.effectiveHaptics)
        assertFalse(settings.instantMoves)
    }
}
