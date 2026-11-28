package com.richardforjoe.oware

import com.richardforjoe.oware.ai.Puzzle
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.ProgressStore
import com.richardforjoe.oware.game.PuzzleAttempt
import com.richardforjoe.oware.game.PuzzleLibrary
import com.richardforjoe.oware.game.attempt
import com.richardforjoe.oware.game.turnDescription
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The shipped riddles: the files, what is solved, which comes next, and what a tap does. */
class PuzzleLibraryTest {
    /** The riddles are made by the Swift tool, so the iOS files are the originals. */
    @Test
    fun `the Android puzzle files are the iOS ones, byte for byte`() {
        for (name in listOf(PuzzleLibrary.ABAPA_FILE, PuzzleLibrary.NAM_NAM_FILE)) {
            val original = TestSupport.ios("Oware/Resources/Puzzles/$name")
            val copy = File(TestSupport.assets, name)
            assertTrue(copy.isFile, "$copy is missing: copy it from $original")
            assertContentEquals(original.readBytes(), copy.readBytes(), "$name differs from the iOS file: copy $original over $copy")
        }
        assertEquals(
            setOf(PuzzleLibrary.ABAPA_FILE, PuzzleLibrary.NAM_NAM_FILE),
            TestSupport.assets.list()?.toSet(),
            "only the two puzzle files ship",
        )
    }

    @Test
    fun `every shipped puzzle loads and its solution is a legal move in its position`() {
        val library = TestSupport.library()
        for ((variant, count) in listOf(RuleSet.Variant.Abapa to 60, RuleSet.Variant.NamNam to 43)) {
            library.variant = variant
            assertEquals(count, library.puzzles.size, "$variant")
            for (puzzle in library.puzzles) {
                assertEquals(48, puzzle.state.totalSeeds, puzzle.id)
                assertTrue(puzzle.state.isLegal(puzzle.solution), "${puzzle.id} solution must be legal")
            }
        }
    }

    @Test
    fun `Nam-Nam riddles are shown until Settings says otherwise`() {
        val library = PuzzleLibrary(TestSupport.store(), PuzzleLibrary.folder(TestSupport.assets))
        assertEquals(RuleSet.Variant.NamNam, library.variant)
        assertTrue(library.puzzles.isNotEmpty())
    }

    @Test
    fun `a missing or damaged file is no riddles, not a failure`() {
        val missing = PuzzleLibrary(TestSupport.store()) { null }
        assertTrue(missing.puzzles.isEmpty())
        assertNull(missing.daily)
        assertFalse(missing.dailySolved)

        val damaged = PuzzleLibrary(TestSupport.store()) { name -> if (name == PuzzleLibrary.ABAPA_FILE) "{ not json" else null }
        damaged.variant = RuleSet.Variant.Abapa
        assertTrue(damaged.puzzles.isEmpty())

        val emptyFolder = PuzzleLibrary(TestSupport.store(), PuzzleLibrary.folder(TestSupport.folder()))
        assertTrue(emptyFolder.puzzles.isEmpty())
    }

    @Test
    fun `solved riddles are counted by kind and remembered`() {
        val store = TestSupport.store()
        val library = TestSupport.library(store)
        val traps = library.puzzles(Puzzle.Kind.EscapeTheTrap)
        assertEquals(0, library.solvedCount(Puzzle.Kind.EscapeTheTrap))
        library.markSolved(traps[0], today = 5)
        library.markSolved(traps[1], today = 5)
        library.markSolved(traps[1], today = 6)
        assertTrue(library.isSolved(traps[0]))
        assertFalse(library.isSolved(traps[2]))
        assertEquals(2, library.solvedCount(Puzzle.Kind.EscapeTheTrap))
        assertEquals(0, library.solvedCount(Puzzle.Kind.WinInOne))

        val reopened = TestSupport.library(store)
        assertEquals(setOf(traps[0].id, traps[1].id), reopened.solvedIDs)
        assertEquals(2, reopened.solvedCount(Puzzle.Kind.EscapeTheTrap))
    }

    @Test
    fun `next is the next unsolved riddle of the same kind, wrapping round`() {
        val library = TestSupport.library()
        val list = library.puzzles(Puzzle.Kind.CaptureInTwo)
        assertEquals(list[1], library.next(list[0]))
        library.markSolved(list[1], today = 5)
        assertEquals(list[2], library.next(list[0]), "solved ones are skipped")
        assertEquals(list[0], library.next(list.last()), "after the last comes the first")
        for (puzzle in list.drop(1)) library.markSolved(puzzle, today = 5)
        assertNull(library.next(list[0]), "only itself is left, and it is not its own next")
        library.markSolved(list[0], today = 5)
        assertNull(library.next(list[0]), "all solved")

        library.variant = RuleSet.Variant.NamNam
        assertNull(library.next(list[0]), "a riddle from the other rules has no next here")
    }

    @Test
    fun `today's riddle is one of the shipped ones and knows when it is solved`() {
        val library = TestSupport.library()
        val today = assertNotNull(library.daily)
        assertTrue(today in library.puzzles)
        assertTrue(library.isDaily(today))
        assertFalse(library.dailySolved)
        library.markSolved(today)
        assertTrue(library.dailySolved)
        assertEquals(1, library.currentStreak())
    }

    @Test
    fun `only the solution solves a riddle, and the words say how it went`() {
        val puzzle = TestSupport.library().puzzles(Puzzle.Kind.CaptureInOne).first()
        val wrong = puzzle.state.legalMoves().first { it != puzzle.solution }
        assertEquals("Find the move that captures the most seeds.", puzzle.turnDescription(null))
        assertEquals(PuzzleAttempt.Wrong(wrong), puzzle.attempt(wrong))
        assertEquals("Not that one. Try again.", puzzle.turnDescription(puzzle.attempt(wrong)))
        assertEquals(PuzzleAttempt.Solved, puzzle.attempt(puzzle.solution))
        assertEquals("Ayekoo — well done", puzzle.turnDescription(PuzzleAttempt.Solved))
    }

    @Test
    fun `a damaged or half-written progress file starts again from nothing`() {
        val folder = TestSupport.folder()
        File(folder, "riddles.json").writeText("""{"solvedPuzzleIDs":["a",7,"b"],"dailyStreak":"many"}""")
        File(folder, "journey.json").writeText("{ not json")
        val store = ProgressStore(folder)
        assertEquals(ProgressStore.Riddles(setOf("a", "b"), 0, null), store.riddles)
        assertEquals(emptyMap(), store.journeyStars)

        store.riddles = ProgressStore.Riddles(setOf("b", "a"), 3, -4)
        store.journeyStars = mapOf("kumasi-1" to 2)
        assertEquals("""{"solvedPuzzleIDs":["a","b"],"dailyStreak":3,"lastDailySolvedDay":-4}""", File(folder, "riddles.json").readText())
        assertEquals("""{"journeyStars":{"kumasi-1":2}}""", File(folder, "journey.json").readText())
        assertEquals(ProgressStore.Riddles(setOf("a", "b"), 3, -4), ProgressStore(folder).riddles)

        store.reset()
        assertEquals(ProgressStore.Riddles(), store.riddles)
        assertEquals(emptyMap(), store.journeyStars)
    }
}
