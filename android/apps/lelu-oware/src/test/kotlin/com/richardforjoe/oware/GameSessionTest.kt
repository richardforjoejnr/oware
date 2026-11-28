package com.richardforjoe.oware

import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.AppSettings
import com.richardforjoe.oware.game.BoardPicture
import com.richardforjoe.oware.game.BoardSteps
import com.richardforjoe.oware.ai.Difficulty
import com.richardforjoe.oware.game.GameMode
import com.richardforjoe.oware.game.GameSession
import com.richardforjoe.oware.game.SavedGame
import com.richardforjoe.oware.game.GameStore
import java.io.File
import java.nio.file.Files
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pass & Play on one phone: turns, refusals, undo, the end of a game, and what is saved. */
class GameSessionTest {
    private fun playToTheEnd(session: GameSession, seed: Int) {
        val random = Random(seed)
        while (!session.state.isOver) {
            val legal = session.state.legalMoves()
            assertNotNull(session.play(legal[random.nextInt(legal.size)].absoluteIndex))
        }
    }

    @Test
    fun `the turn passes from A to B and the words say so`() {
        val session = GameSession(RuleSet.abapa)
        assertEquals("A to move", session.turnText)
        assertFalse(session.canUndo)
        assertNotNull(session.play(0))
        assertEquals("B to move", session.turnText)
        assertEquals(listOf(0, 5, 5, 5, 5, 4), session.state.houses.take(6))
        assertTrue(session.canUndo)
        assertNull(session.gameOverTitle)
    }

    @Test
    fun `a house that cannot be played is refused in the iOS app's words and nothing changes`() {
        val session = GameSession(RuleSet.abapa)
        assertNull(session.play(7))
        assertEquals("Not your house", session.message)
        assertEquals("A to move", session.turnText)
        session.play(0)
        session.play(7)
        assertNull(session.message, "a move that is played clears the message")
        assertNull(session.play(0))
        assertEquals("Empty house", session.message)
        assertNull(session.play(12))
        assertEquals(2, session.match.houses.size)

        val namNam = GameSession(RuleSet.namNam)
        assertNull(namNam.play(7))
        assertEquals("That house is theirs this round", namNam.message)
    }

    @Test
    fun `undo takes back one move at a time, back to the opening`() {
        val session = GameSession(RuleSet.abapa)
        session.play(2)
        val afterOne = session.state
        session.play(9)
        session.undo()
        assertEquals(afterOne.copy(lastMove = session.state.lastMove), session.state)
        assertEquals("B to move", session.turnText)
        assertNull(session.lastResult, "nothing to animate after an undo")
        session.undo()
        assertEquals(GameState.initial().houses, session.state.houses)
        assertEquals("A to move", session.turnText)
        session.undo()
        assertEquals(emptyList(), session.match.houses)
    }

    @Test
    fun `a finished game names the winner and the score, and nothing more can be played`() {
        for (rules in listOf(RuleSet.abapa, RuleSet.namNam)) {
            for (seed in 1..10) {
                val session = GameSession(rules)
                playToTheEnd(session, seed)
                val title = assertNotNull(session.gameOverTitle)
                assertTrue(title.startsWith("A wins") || title.startsWith("B wins") || title.startsWith("Draw"), title)
                assertEquals(title, session.turnText, "once it is over the turn line says how it ended, as on iOS")
                assertEquals("${session.state.store(Player.South)} – ${session.state.store(Player.North)}", session.gameOverScore)
                val moves = session.match.houses.size
                assertNull(session.play(0))
                assertNull(session.message, "no complaint once the game is over")
                assertEquals(moves, session.match.houses.size)
            }
        }
    }

    @Test
    fun `the words for how a game ended are the iOS app's`() {
        val session = GameSession(RuleSet(repetitionLimit = 2))
        playToTheEnd(session, 3)
        val outcome = assertNotNull(session.state.outcome)
        assertEquals(GameSession.describe(outcome), session.gameOverTitle)
        assertEquals("A wins", GameSession.describe(com.richardforjoe.oware.engine.GameOutcome.Win(Player.South, com.richardforjoe.oware.engine.GameEndReason.ReachedWinningSeeds)))
        assertEquals("Draw — the game went round in circles", GameSession.describe(com.richardforjoe.oware.engine.GameOutcome.Draw(com.richardforjoe.oware.engine.GameEndReason.Repetition)))
        assertEquals("B wins — every house is theirs", GameSession.describe(com.richardforjoe.oware.engine.GameOutcome.Win(Player.North, com.richardforjoe.oware.engine.GameEndReason.Territory)))
    }

    @Test
    fun `play again starts a new game with the same rules and the other player first`() {
        val session = GameSession(RuleSet.namNam)
        playToTheEnd(session, 5)
        session.playAgain()
        assertEquals(RuleSet.namNam, session.rules)
        assertEquals("B to move", session.turnText)
        assertEquals(2, session.match.game)
        assertFalse(session.canUndo)
        assertNull(session.gameOverTitle)
    }

    // region What the board shows during a move

    @Test
    fun `the pictures of a move end on the position after it, in every game`() {
        for (rules in listOf(RuleSet.abapa, RuleSet.namNam, RuleSet(grandSlam = RuleSet.GrandSlamRule.CaptureEndsGame))) {
            val random = Random(11)
            repeat(15) {
                var state = GameState.initial(rules = rules)
                while (!state.isOver) {
                    val legal = state.legalMoves()
                    val result = state.applying(legal[random.nextInt(legal.size)])
                    val pictures = BoardSteps.of(state, result)
                    assertEquals(BoardPicture.of(result.state), pictures.last())
                    assertTrue(pictures.size >= 2, "a move has something to show")
                    for (picture in pictures) {
                        assertTrue(picture.houses.all { it >= 0 } && picture.stores.all { it >= 0 })
                        // Seeds in the hand are not on the board, so a picture never shows more than 48.
                        assertTrue(picture.houses.sum() + picture.stores.sum() <= GameState.TOTAL_SEEDS)
                    }
                    state = result.state
                }
            }
        }
    }

    @Test
    fun `the first picture of a move lifts the seeds and the next drops one`() {
        val state = GameState.initial()
        val pictures = BoardSteps.of(state, state.applying(com.richardforjoe.oware.engine.Move(Player.South, 2)))
        assertEquals(0, pictures[0].houses[2])
        assertEquals(2, pictures[0].active)
        assertEquals(5, pictures[1].houses[3])
        assertEquals(3, pictures[1].active)
        assertEquals(6, pictures.size, "a lift, four drops, and the position after")
    }

    /** The iOS test `testFourSeedSowingTakesRealTime`: a short move takes over a second, seed by seed. */
    @Test
    fun `a move is shown at the iOS board's pace`() {
        val state = GameState.initial()
        val result = state.applying(com.richardforjoe.oware.engine.Move(Player.South, 0))
        val pause = BoardSteps.pauses(result)
        val total = BoardSteps.withEvents(state, result).sumOf { pause(it.second) }
        assertTrue(total in 1_000..2_000, "four seeds from the opening take a little over a second: $total ms")
        assertEquals(300, pause(result.events.first()), "the lift")
        assertEquals(234, pause(result.events[1]), "the hand's travel and the seed's fall")
        assertEquals(0, pause(null), "the position after the move is simply shown")

        // A long Nam-Nam sowing speeds up a little, but every seed still takes at least 180 ms.
        val long = GameState.initial(rules = RuleSet.namNam).let { it to it.applying(com.richardforjoe.oware.engine.Move(Player.South, 2)) }
        val quick = BoardSteps.pauses(long.second)
        val sow = long.second.events.first { it is com.richardforjoe.oware.engine.MoveEvent.Sow }
        assertTrue(quick(sow) in 180..240, "${quick(sow)}")
        // A capture has its moment: longer than a seed's drop.
        val capture = com.richardforjoe.oware.engine.MoveEvent.Capture(7, 3, Player.South)
        assertTrue(pause(capture) > 1_200)
    }

    // endregion
    // region Saving

    private fun folder(): File = Files.createTempDirectory("lelu-oware-test").toFile()

    @Test
    fun `every move is saved and the game comes back as it was`() {
        val store = GameStore(folder())
        assertNull(store.load())
        val session = GameSession(SavedGame(OwareMatch(rules = RuleSet.namNam)), store::save)
        session.play(1)
        session.play(8)
        val again = GameSession(assertNotNull(store.load()), store::save)
        assertEquals(session.match, again.match)
        assertEquals(GameMode.PassAndPlay, again.mode)
        assertEquals(session.state.fingerprint, again.state.fingerprint)
        again.undo()
        assertEquals(listOf(1), assertNotNull(store.load()).match.houses)
        store.clear()
        assertNull(store.load())
    }

    @Test
    fun `a damaged or newer save is treated as no save`() {
        val dir = folder()
        val store = GameStore(dir)
        val rules = """{"grandSlam":"forfeitCapture","mustFeed":true,"winningSeeds":25,"repetitionLimit":3}"""
        val pass = """"mode":{"kind":"passAndPlay"},"aiSeed":"1""""
        for (text in listOf(
            """{$pass,"match":{"version":99,"rules":$rules,"houses":[]}}""",
            """{$pass,"match":{"version":2,"rules":$rules,"houses":[0,0]}}""",
            """{"mode":{"kind":"something newer"},"match":{"version":2,"rules":$rules,"houses":[]}}""",
            """{"mode":{"kind":"versusAI","difficulty":99},"match":{"version":2,"rules":$rules,"houses":[]}}""",
            """{"match":{"version":2,"rules":$rules,"houses":[]}}""", "[]",
        )) {
            File(dir, "game.json").writeText(text)
            assertNull(store.load(), text)
        }
        File(dir, "game.json").writeText("""{$pass,"match":{"version":2,"rules":$rules,"houses":[0]}}""")
        assertEquals(listOf(0), assertNotNull(store.load()).match.houses)
        for (text in listOf("", "{", "not a game", """{"version":99,"rules":{"grandSlam":"forfeitCapture","mustFeed":true,"winningSeeds":25,"repetitionLimit":3},"houses":[]}""",
            """{"version":2,"rules":{"grandSlam":"forfeitCapture","mustFeed":true,"winningSeeds":25,"repetitionLimit":3},"houses":[0,0]}""")) {
            File(dir, "game.json").writeText(text)
            assertNull(store.load(), text)
        }
    }

    @Test
    fun `the player's choices start as on iOS, are remembered, and reset forgets them`() {
        val dir = folder()
        val settings = AppSettings(dir)
        assertEquals(RuleSet.Variant.NamNam, settings.variant, "Nam-Nam to begin with, as on iOS")
        assertEquals(Difficulty.Beginner, settings.difficulty, "Novice until a level is chosen")
        assertEquals(AppSettings.AnimationSpeed.Normal, settings.animationSpeed)
        assertTrue(settings.soundEnabled && settings.hapticsEnabled)
        assertFalse(settings.showHouseLabels)
        assertTrue(settings.labelsHouses(required = true))

        settings.chooseVariant(RuleSet.Variant.Abapa)
        settings.chooseDifficulty(Difficulty.Master)
        settings.chooseAnimationSpeed(AppSettings.AnimationSpeed.Fast)
        settings.chooseSound(false)
        settings.chooseHaptics(false)
        settings.chooseHouseLabels(true)
        val again = AppSettings(dir)
        assertEquals(RuleSet.Variant.Abapa, again.variant)
        assertEquals(RuleSet.abapa, again.rules)
        assertEquals(Difficulty.Strong, again.difficulty, "an in-between level is kept as the one the picker shows")
        assertEquals(1.6, again.effectiveSpeed)
        assertFalse(again.effectiveSound || again.effectiveHaptics)
        assertTrue(again.showHouseLabels)

        again.reset()
        assertEquals(RuleSet.Variant.NamNam, AppSettings(dir).variant)
    }

    @Test
    fun `a test run shows moves at once and is silent, whatever is saved, and can ask for its rules`() {
        val dir = folder()
        AppSettings(dir).chooseAnimationSpeed(AppSettings.AnimationSpeed.Slow)
        val test = AppSettings(dir, testMode = true, variantOverride = RuleSet.Variant.Abapa)
        assertTrue(test.instantMoves)
        assertFalse(test.effectiveSound || test.effectiveHaptics)
        assertEquals(RuleSet.Variant.Abapa, test.variant)
        assertFalse(AppSettings(dir).instantMoves)
        assertEquals(RuleSet.Variant.NamNam, AppSettings(dir).variant, "the override is not saved")
    }

    @Test
    fun `a damaged settings file is treated as no file`() {
        val dir = folder()
        for (text in listOf("", "{", "[]", """{"animationSpeed":"quick","soundEnabled":"yes","rulesVariant":"chess","preferredDifficulty":42}""")) {
            File(dir, "settings.json").writeText(text)
            val settings = AppSettings(dir)
            assertEquals(AppSettings.AnimationSpeed.Normal, settings.animationSpeed, text)
            assertTrue(settings.soundEnabled, text)
            assertEquals(RuleSet.Variant.NamNam, settings.variant, text)
            assertEquals(Difficulty.Beginner, settings.difficulty, text)
        }
    }

    // endregion
}
