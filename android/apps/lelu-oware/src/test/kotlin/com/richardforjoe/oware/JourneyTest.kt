package com.richardforjoe.oware

import com.richardforjoe.oware.ai.Difficulty
import com.richardforjoe.oware.ai.Personality
import com.richardforjoe.oware.engine.GameEndReason
import com.richardforjoe.oware.engine.GameOutcome
import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RoundResult
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.Journey
import com.richardforjoe.oware.game.JourneyProgress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Journey: its places and opponents, the stars a win earns, and how chapters open. */
class JourneyTest {
    private fun won(by: Player, southSeeds: Int): GameState =
        GameState.initial().copy(
            stores = listOf(southSeeds, 48 - southSeeds),
            houses = List(12) { 0 },
            outcome = GameOutcome.Win(by, GameEndReason.ReachedWinningSeeds),
        )

    @Test
    fun `eight places, three opponents in each, none harder than the next place's`() {
        assertEquals(8, Journey.chapters.size)
        assertEquals(
            listOf("Kumasi", "Bonwire", "Lake Bosomtwe", "Techiman", "Cape Coast", "Makola, Accra", "Ho", "Tamale"),
            Journey.chapters.map { it.title },
        )
        val opponents = Journey.chapters.flatMap { it.opponents }
        assertEquals(24, opponents.size)
        assertEquals(24, opponents.map { it.id }.toSet().size, "ids are what stars are saved under")
        for (chapter in Journey.chapters) {
            assertEquals(3, chapter.opponents.size, chapter.title)
            assertEquals(listOf(1, 2, 3).map { "${chapter.id}-$it" }, chapter.opponents.map { it.id })
            assertTrue(chapter.blurb.isNotBlank() && chapter.region.isNotBlank())
        }
        val levels = opponents.map { it.difficulty.rawValue }
        assertEquals(levels.sorted(), levels, "the road only gets harder")
        assertEquals(Difficulty.Beginner, opponents.first().difficulty)
        assertEquals(Difficulty.Grandmaster, opponents.last().difficulty)
        assertTrue(opponents.all { it.personality in Personality.all })
    }

    @Test
    fun `an opponent is found by place and seat, and plays as its level and style`() {
        val yaw = assertNotNull(Journey.opponent(chapter = 0, index = 2))
        assertEquals("Yaw", yaw.name)
        assertEquals("Yaw · taxi driver", yaw.title)
        assertEquals(Difficulty.Learner, yaw.aiPlayer.difficulty)
        assertEquals(Personality.aggressive, yaw.aiPlayer.personality)
        assertEquals("Alhassan", Journey.opponent(7, 2)?.name)
        assertNull(Journey.opponent(8, 0))
        assertNull(Journey.opponent(0, 3))
        assertNull(Journey.opponent(-1, 0))
        assertNull(Journey.chapter(-1))
        assertNull(Journey.chapter(8))
    }

    @Test
    fun `Abapa stars count the seeds won`() {
        assertEquals(0, Journey.stars(GameState.initial()), "not finished")
        assertEquals(0, Journey.stars(won(Player.North, 20)), "lost")
        assertEquals(0, Journey.stars(GameState.initial().copy(outcome = GameOutcome.Draw(GameEndReason.Repetition))), "a draw")
        assertEquals(1, Journey.stars(won(Player.South, 25)))
        assertEquals(1, Journey.stars(won(Player.South, 27)))
        assertEquals(2, Journey.stars(won(Player.South, 28)))
        assertEquals(2, Journey.stars(won(Player.South, 31)))
        assertEquals(3, Journey.stars(won(Player.South, 32)))
    }

    /** The twin of `RulesFollowSettingsTests.testNamNamJourneyStarsCountRounds`. */
    @Test
    fun `Nam-Nam stars count rounds`() {
        val round = RoundResult(round = 1, southSeeds = 30, northSeeds = 18, southHouses = 7, northHouses = 5)
        fun wonIn(rounds: Int) = GameState.initial(RuleSet.namNam).copy(
            outcome = GameOutcome.Win(Player.South, GameEndReason.Territory),
            roundHistory = List(rounds) { round },
        )
        assertEquals(3, Journey.stars(wonIn(2)))
        assertEquals(2, Journey.stars(wonIn(4)))
        assertEquals(1, Journey.stars(wonIn(8)))
        assertEquals(3, Journey.stars(wonIn(0)), "no round on record counts as one")
        assertEquals(3, Journey.stars(wonIn(3)))
        assertEquals(2, Journey.stars(wonIn(5)))
        assertEquals(1, Journey.stars(wonIn(6)))
        assertEquals(0, Journey.stars(wonIn(2).copy(outcome = GameOutcome.Win(Player.North, GameEndReason.Territory))))
    }

    @Test
    fun `a place opens once everyone in the place before it has been beaten`() {
        val progress = JourneyProgress(TestSupport.store())
        val kumasi = Journey.chapters[0]
        assertTrue(progress.isReached(0) && progress.isUnlocked(0), "the first place is always open")
        assertFalse(progress.isReached(1))
        assertFalse(progress.isComplete(0))

        progress.record(1, kumasi.opponents[0])
        progress.record(3, kumasi.opponents[1])
        assertFalse(progress.isUnlocked(1), "one opponent is still unbeaten")
        progress.record(0, kumasi.opponents[2])
        assertFalse(progress.isUnlocked(1), "a loss earns no stars and opens nothing")
        progress.record(2, kumasi.opponents[2])
        assertTrue(progress.isComplete(0))
        assertTrue(progress.isReached(1) && progress.isUnlocked(1))
        assertFalse(progress.isReached(2))
        assertFalse(progress.isComplete(1))

        assertEquals(6, progress.stars(kumasi))
        assertEquals(0, progress.stars(Journey.chapters[1]))
        assertEquals(6, progress.totalStars)
        assertFalse(progress.isComplete(8), "there is no ninth place")
        assertFalse(progress.isComplete(-1))
    }

    @Test
    fun `the best result is kept, and it is still there when the app opens again`() {
        val store = TestSupport.store()
        val progress = JourneyProgress(store)
        val kofi = Journey.chapters[0].opponents[0]
        progress.record(2, kofi)
        progress.record(1, kofi)
        assertEquals(2, progress.stars(kofi), "a worse win does not lower the stars")
        progress.record(3, kofi)
        assertEquals(3, progress.stars(kofi))

        assertEquals(mapOf("kumasi-1" to 3), JourneyProgress(store).stars)
        progress.reset()
        assertEquals(0, progress.totalStars)
        assertEquals(emptyMap(), JourneyProgress(store).stars)
    }

    /**
     * The Journey part of the iOS `GameFlowTests.testAResultIsRecordedOnceEvenWithoutAScreen`:
     * a finished game earns its stars with no screen involved, and says when a place is completed.
     */
    @Test
    fun `a finished game is recorded, and completing a place is reported once`() {
        val progress = JourneyProgress(TestSupport.store())
        assertEquals(JourneyProgress.Recorded(totalStars = 1, chapterCompleted = null), progress.recordResult(won(Player.South, 25), 0, 0))
        assertEquals(JourneyProgress.Recorded(1, null), progress.recordResult(won(Player.North, 10), 0, 1), "a loss changes nothing")
        assertEquals(JourneyProgress.Recorded(4, null), progress.recordResult(won(Player.South, 33), 0, 1))
        assertEquals(JourneyProgress.Recorded(6, 0), progress.recordResult(won(Player.South, 28), 0, 2), "Kumasi is done")
        assertEquals(JourneyProgress.Recorded(7, null), progress.recordResult(won(Player.South, 30), 0, 0), "done already: not reported again")
        assertNull(progress.recordResult(won(Player.South, 30), 9, 0), "no such opponent")
        assertEquals(7, progress.totalStars)
    }
}
