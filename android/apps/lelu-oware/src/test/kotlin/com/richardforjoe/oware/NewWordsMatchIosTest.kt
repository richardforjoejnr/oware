package com.richardforjoe.oware

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The words for ending a game, the riddle reminder and rating are the iOS app's: each is looked
 * for in the Swift file that says it and in the Kotlin file that says it here. A word changed in
 * one app and not the other fails. (`WordsMatchIosTest` does the same for the longer texts.)
 */
class NewWordsMatchIosTest {
    private fun android(path: String): String = File(TestSupport.repo, "android/apps/lelu-oware/src/main/kotlin/com/richardforjoe/oware/$path").readText()
    private fun ios(path: String): String = TestSupport.ios("Oware/Sources/$path").readText()

    private fun same(words: List<String>, swift: String, kotlin: String) {
        for (word in words) {
            assertTrue(word in swift, "iOS no longer says: $word")
            assertTrue(word in kotlin, "Android does not say: $word")
        }
    }

    @Test
    fun `the question behind the End game flag`() {
        same(
            listOf(
                "End the game or the round?", "End the game?", "Resigning gives the game to the other side. ",
                "Ending the round: each player keeps the seeds on their own side and houses are shared out.",
                "Stopping here: each player keeps the seeds on their own side and the scores decide.",
                "A resigns (B wins)", "B resigns (A wins)", "End this round", "Stop here and count", "Keep playing",
            ),
            ios("Screens/GameView.swift"), android("ui/EndGameCard.kt"),
        )
        same(listOf("btn-end-game", "\"End game\""), ios("Screens/GameView.swift"), android("ui/GameScreen.kt") + android("ui/TestTags.kt"))
    }

    @Test
    fun `the words after a Nam-Nam round`() {
        same(
            listOf("houses stay as they were", "houses need only", "you keep", "you gain", "you lose", " to move", "'s turn", "last seed lands in", "takes nothing", ", but the grand slam is forfeited"),
            ios("Game/GameSession.swift"), android("game/GameSession.kt"),
        )
    }

    @Test
    fun `the riddle reminder`() {
        same(listOf("Today's riddle is ready", "-day streak going.", "One position, one right answer.", "daily-riddle"), ios("Support/RiddleReminder.swift"), android("game/RiddleReminder.kt"))
        same(
            listOf("Daily riddle reminder", "setting-riddle-reminder", "A note at 9 am when today's riddle is ready, skipped once you've solved it."),
            ios("Screens/SettingsView.swift"), android("ui/SettingsScreen.kt"),
        )
        same(
            listOf("Remind me each morning", "btn-riddle-reminder", "A note at 9 am when the next riddle is ready."),
            ios("Screens/GameView.swift"), android("ui/PracticeScreens.kt"),
        )
    }

    @Test
    fun `rating`() {
        same(listOf("Rate Lelu Oware", "a review helps others find it", "btn-feedback"), ios("Screens/HomeView.swift"), android("ui/HomeScreen.kt"))
        same(listOf("Lelu Oware feedback"), ios("Support/Links.swift"), android("game/Links.kt"))
    }
}
