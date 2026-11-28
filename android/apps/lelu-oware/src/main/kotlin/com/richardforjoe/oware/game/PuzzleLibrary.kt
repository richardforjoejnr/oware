package com.richardforjoe.oware.game

import android.content.res.AssetManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.richardforjoe.oware.ai.Puzzle
import com.richardforjoe.oware.ai.PuzzleSet
import com.richardforjoe.oware.engine.Move
import com.richardforjoe.oware.engine.RuleSet
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.max

/**
 * Loads the shipped puzzle sets (one per rules variant) and remembers which ones the player has
 * solved. The twin of `PuzzleLibrary.swift`.
 *
 * `read` gives the text of a shipped file by name (`puzzles.json`, `puzzles-namnam.json`), or
 * null if it is not there: [assets] in the app, [folder] in tests. A file that is missing or
 * cannot be read is an empty set, as on iOS.
 */
class PuzzleLibrary(private val store: ProgressStore, read: (String) -> String?) {
    /** Which rules the riddles are shown for; set from Settings. */
    var variant: RuleSet.Variant by mutableStateOf(RuleSet.Variant.NamNam)

    private val sets: Map<RuleSet.Variant, PuzzleSet> = mapOf(
        RuleSet.Variant.Abapa to load(read, ABAPA_FILE),
        RuleSet.Variant.NamNam to load(read, NAM_NAM_FILE),
    )

    val puzzleSet: PuzzleSet get() = sets[variant] ?: PuzzleSet(emptyList())

    var solvedIDs: Set<String> by mutableStateOf(emptySet())
        private set

    /** Days in a row on which today's riddle was solved (as of the last daily solved). */
    var dailyStreak: Int by mutableStateOf(0)
        private set

    private var lastDailySolvedDay: Long? = null

    init {
        val saved = store.riddles
        solvedIDs = saved.solvedPuzzleIDs
        dailyStreak = saved.dailyStreak
        lastDailySolvedDay = saved.lastDailySolvedDay
    }

    val puzzles: List<Puzzle> get() = puzzleSet.puzzles
    fun puzzles(kind: Puzzle.Kind): List<Puzzle> = puzzleSet.puzzles(kind)
    fun isSolved(puzzle: Puzzle): Boolean = puzzle.id in solvedIDs
    fun solvedCount(kind: Puzzle.Kind): Int = puzzles(kind).count { isSolved(it) }

    fun markSolved(puzzle: Puzzle, today: Long = dayNumber()) {
        solvedIDs = solvedIDs + puzzle.id
        if (isDaily(puzzle, today)) extendStreak(today)
        store.riddles = ProgressStore.Riddles(solvedIDs, dailyStreak, lastDailySolvedDay)
    }

    fun isDaily(puzzle: Puzzle, today: Long = dayNumber()): Boolean = puzzleSet.daily(today)?.id == puzzle.id

    /** The streak as it stands today: it lapses once a whole day passes without the daily riddle. */
    fun currentStreak(today: Long = dayNumber()): Int {
        val last = lastDailySolvedDay ?: return 0
        return if (last >= today - 1) dailyStreak else 0
    }

    private fun extendStreak(today: Long) {
        val last = lastDailySolvedDay
        if (last == today) return
        dailyStreak = if (last == today - 1) dailyStreak + 1 else 1
        lastDailySolvedDay = today
    }

    /** The next unsolved puzzle of the same kind after `puzzle`, wrapping around; null if all solved. */
    fun next(after: Puzzle): Puzzle? {
        val list = puzzles(after.kind)
        val index = list.indexOf(after)
        if (index < 0) return null
        for (offset in 1 until max(list.size, 2)) {
            val candidate = list[(index + offset) % list.size]
            if (!isSolved(candidate)) return candidate
        }
        return null
    }

    val daily: Puzzle? get() = puzzleSet.daily(dayNumber())
    val dailySolved: Boolean get() = daily?.let { isSolved(it) } ?: false

    companion object {
        const val ABAPA_FILE = "puzzles.json"
        const val NAM_NAM_FILE = "puzzles-namnam.json"

        /** Where the shipped files sit in the app's assets. */
        const val ASSET_FOLDER = "puzzles"

        private val epoch: LocalDate = LocalDate.of(2026, 1, 1)

        /**
         * Days since 1 January 2026 (Gregorian); same puzzle for everyone on the same day. Only
         * the time zone is used, for when the day starts. `LocalDate` is always the ISO calendar,
         * so a phone set to the Japanese, Buddhist or Islamic calendar gives the same number.
         */
        fun dayNumber(instant: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): Long =
            ChronoUnit.DAYS.between(epoch, instant.atZone(zone).toLocalDate())

        /** Reads the shipped files from the app's assets. */
        fun assets(assets: AssetManager): (String) -> String? = { name ->
            try {
                assets.open("$ASSET_FOLDER/$name").bufferedReader().use { it.readText() }
            } catch (_: IOException) {
                null
            }
        }

        /** Reads the shipped files from a folder on disk (tests). */
        fun folder(folder: File): (String) -> String? = { name ->
            try {
                File(folder, name).takeIf { it.isFile }?.readText()
            } catch (_: IOException) {
                null
            }
        }

        private fun load(read: (String) -> String?, name: String): PuzzleSet {
            val text = read(name) ?: return PuzzleSet(emptyList())
            return try {
                PuzzleSet.decode(text)
            } catch (_: PuzzleSet.Unreadable) {
                PuzzleSet(emptyList())
            }
        }
    }
}

/**
 * Outcome of the last attempt at a riddle.
 *
 * A seam: on iOS this is `GameSession.PuzzleAttempt`, set by `GameSession.play` in riddle mode.
 * The Android `GameSession` has no riddle mode yet; until it does, the riddle screen asks
 * [attempt] what a tap did, plays the move only when it is [Solved], and shows [turnDescription].
 */
sealed interface PuzzleAttempt {
    data object Solved : PuzzleAttempt
    data class Wrong(val move: Move) : PuzzleAttempt
}

/** What playing `move` does to a riddle: only the solution counts. */
fun Puzzle.attempt(move: Move): PuzzleAttempt = if (isSolved(move)) PuzzleAttempt.Solved else PuzzleAttempt.Wrong(move)

/** The line under the board in a riddle: what to do, then how the attempt went. */
fun Puzzle.turnDescription(attempt: PuzzleAttempt?): String = when (attempt) {
    PuzzleAttempt.Solved -> "Ayekoo — well done"
    is PuzzleAttempt.Wrong -> "Not that one. Try again."
    null -> kind.instruction
}
