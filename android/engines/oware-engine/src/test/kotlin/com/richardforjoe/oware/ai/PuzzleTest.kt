package com.richardforjoe.oware.ai

import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.Move
import com.richardforjoe.oware.engine.MoveEvent
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Riddles: the twin of the Swift `PuzzleTests`. Swift makes its puzzles with `PuzzleGenerator`,
 * which is not ported, so these tests use the two files that generator wrote and the iOS app
 * ships (ios/apps/lelu-oware/Oware/Resources/Puzzles).
 */
class PuzzleTest {
    companion object {
        /** The iOS app's puzzle files, found by walking up from wherever the tests run. */
        val folder: File by lazy {
            generateSequence(File("").absoluteFile) { it.parentFile }
                .map { File(it, "ios/apps/lelu-oware/Oware/Resources/Puzzles") }
                .firstOrNull { it.isDirectory }
                ?: error("the iOS puzzle files were not found above ${File("").absolutePath}")
        }

        val abapa: PuzzleSet by lazy { PuzzleSet.decode(File(folder, "puzzles.json").readText()) }
        val namNam: PuzzleSet by lazy { PuzzleSet.decode(File(folder, "puzzles-namnam.json").readText()) }

        /** Seeds the mover captures with each legal move (the twin of `PuzzleGenerator.captureValues`). */
        fun captureValues(state: GameState): List<Pair<Move, Int>> = state.legalMoves().map { move ->
            move to state.applying(move).events.sumOf { if (it is MoveEvent.Capture && it.by == move.player) it.seeds else 0 }
        }

        /** Best reply capture the opponent gets after `move` (the twin of `PuzzleGenerator.opponentBestCapture`). */
        fun opponentBestCapture(move: Move, state: GameState): Int {
            val next = state.applying(move).state
            return if (next.isOver) 0 else captureValues(next).maxOfOrNull { it.second } ?: 0
        }
    }

    @Test
    fun `both shipped files load, with every kind they should have`() {
        assertEquals(60, abapa.puzzles.size)
        for (kind in Puzzle.Kind.entries) assertEquals(12, abapa.puzzles(kind).size, "$kind")
        assertTrue(abapa.puzzles.all { it.variant == null && it.state.rules == RuleSet.abapa }, "older files have no variant: Abapa")

        assertEquals(43, namNam.puzzles.size)
        // Nam-Nam is not won by one move, so it has no "Win in one".
        assertTrue(namNam.puzzles(Puzzle.Kind.WinInOne).isEmpty())
        assertTrue(namNam.puzzles.all { it.variant == RuleSet.Variant.NamNam && it.state.rules == RuleSet.namNam && it.id.startsWith("namNam-") })

        val ids = (abapa.puzzles + namNam.puzzles).map { it.id }
        assertEquals(ids.size, ids.toSet().size, "every riddle has its own id")
    }

    @Test
    fun `every shipped puzzle is a real position and its solution is a legal move in it`() {
        for (puzzle in abapa.puzzles + namNam.puzzles) {
            val state = puzzle.state
            assertEquals(48, state.totalSeeds, puzzle.id)
            assertEquals(puzzle.toMove, state.sideToMove, puzzle.id)
            assertEquals(puzzle.toMove, puzzle.solution.player, puzzle.id)
            assertTrue(state.isLegal(puzzle.solution), "${puzzle.id} solution must be legal")
            assertTrue(puzzle.isSolved(puzzle.solution))
            assertTrue(state.legalMoves().filterNot { puzzle.isSolved(it) }.size >= 2, "${puzzle.id} has wrong answers too")
            assertTrue(puzzle.difficulty in 1..5, puzzle.id)
        }
    }

    @Test
    fun `capture-in-one solutions really capture the most seeds`() {
        for (puzzle in abapa.puzzles(Puzzle.Kind.CaptureInOne) + namNam.puzzles(Puzzle.Kind.CaptureInOne)) {
            val best = captureValues(puzzle.state).maxBy { it.second }
            assertEquals(puzzle.solution, best.first, puzzle.id)
            assertEquals(puzzle.target, best.second, puzzle.id)
        }
    }

    @Test
    fun `escape-the-trap solutions leave the opponent no capture`() {
        for (puzzle in abapa.puzzles(Puzzle.Kind.EscapeTheTrap) + namNam.puzzles(Puzzle.Kind.EscapeTheTrap)) {
            assertEquals(0, opponentBestCapture(puzzle.solution, puzzle.state), puzzle.id)
        }
    }

    @Test
    fun `win-in-one solutions win the game`() {
        for (puzzle in abapa.puzzles(Puzzle.Kind.WinInOne)) {
            assertEquals(puzzle.toMove, puzzle.state.applying(puzzle.solution).state.outcome?.winner, puzzle.id)
        }
    }

    @Test
    fun `daily pick is stable per day and round-trips through JSON`() {
        for (set in listOf(abapa, namNam)) {
            assertEquals(set.daily(266), set.daily(266))
            // A clock set before 2026-01-01 gives negative day numbers: still a puzzle, never a failure.
            for (day in listOf(-1L, -266L, -100_000L, Long.MIN_VALUE, Long.MAX_VALUE)) {
                assertNotNull(set.daily(day))
                assertEquals(set.daily(day), set.daily(day))
            }
            assertEquals(set, PuzzleSet.decode(set.encoded()))
        }
        assertNull(PuzzleSet(emptyList()).daily(266))
    }

    /**
     * The numbers are the Swift ones: `PuzzleSet.daily(dayNumber:)` with the Swift
     * `SeededGenerator`, run on 2026-11-28 for sets of 60 and 43 puzzles. If this fails, the two
     * apps show different riddles on the same day.
     */
    @Test
    fun `the daily riddle is the one the iOS app picks`() {
        val days = listOf(0L, 1L, 73L, 100L, 101L, 102L, 103L, 266L, 331L, -1L, -266L, -100_000L, Long.MIN_VALUE, Long.MAX_VALUE)
        val inSixty = listOf(55, 0, 38, 28, 16, 46, 48, 24, 9, 0, 11, 2, 55, 30)
        val inFortyThree = listOf(18, 11, 16, 0, 0, 22, 30, 34, 22, 0, 8, 0, 38, 6)
        assertEquals(inSixty, days.map { abapa.puzzles.indexOf(abapa.daily(it)) })
        assertEquals(inFortyThree, days.map { namNam.puzzles.indexOf(namNam.daily(it)) })
    }

    @Test
    fun `kinds keep the Swift names and words`() {
        assertEquals(
            listOf("captureInOne", "captureInTwo", "escapeTheTrap", "feedOrLose", "winInOne"),
            Puzzle.Kind.entries.map { it.rawValue },
        )
        assertEquals(
            listOf("Capture in one", "Capture in two", "Escape the trap", "Feed or lose", "Win in one"),
            Puzzle.Kind.entries.map { it.title },
        )
        assertEquals("The other side is empty. Give them seeds — the right way.", Puzzle.Kind.FeedOrLose.instruction)
        assertTrue(Puzzle.Kind.entries.all { it.instruction.endsWith(".") && Puzzle.Kind.fromRawValue(it.rawValue) == it })
    }

    private fun one(solution: String, extra: String = ""): String =
        """{"puzzles":[{"difficulty":1,"houses":[4,4,4,4,4,4,4,4,4,4,4,4],"id":"x","kind":"captureInOne","solution":$solution,"stores":[0,0],"target":2,"toMove":1$extra}]}"""

    @Test
    fun `a move is read in both the forms Swift reads`() {
        // Since Nam-Nam: the house on the board. Before: the house within the player's own row.
        assertEquals(Move(Player.North, 7), PuzzleSet.decode(one("""{"absoluteIndex":7,"player":1}""")).puzzles[0].solution)
        assertEquals(Move(Player.North, 10), PuzzleSet.decode(one("""{"house":4,"player":1}""")).puzzles[0].solution)
        assertEquals(Move(Player.South, 4), PuzzleSet.decode(one("""{"house":4,"player":0}""")).puzzles[0].solution)
        val namNam = PuzzleSet.decode(one("""{"absoluteIndex":7,"player":1}""", ""","variant":"namNam"""")).puzzles[0]
        assertEquals(RuleSet.Variant.NamNam, namNam.variant)
        assertEquals(Player.North, namNam.state.sideToMove)
    }

    @Test
    fun `a file that is not a set of puzzles is refused, not half read`() {
        val bad = listOf(
            "",
            "not json",
            "[]",
            "{}",
            """{"puzzles":{}}""",
            one("""{"absoluteIndex":12,"player":1}"""),
            one("""{"house":6,"player":1}"""),
            one("""{"player":1}"""),
            one("""{"absoluteIndex":7,"player":2}"""),
            one("""{"absoluteIndex":"7","player":1}"""),
            one("""{"absoluteIndex":7,"player":1}""", ""","variant":"other""""),
            one("""{"absoluteIndex":7,"player":1}""").replace("captureInOne", "captureInThree"),
            one("""{"absoluteIndex":7,"player":1}""").replace("[4,4,4,4,4,4,4,4,4,4,4,4]", "[4,4,4]"),
            one("""{"absoluteIndex":7,"player":1}""").replace("[0,0]", "[0,-1]"),
            one("""{"absoluteIndex":7,"player":1}""").replace(""""id":"x",""", ""),
        )
        for (text in bad) assertFailsWith<PuzzleSet.Unreadable>(text) { PuzzleSet.decode(text) }
    }
}
