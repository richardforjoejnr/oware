package com.richardforjoe.oware.game

import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.Move
import com.richardforjoe.oware.engine.MoveEvent
import com.richardforjoe.oware.engine.MoveException

/**
 * What a move would do, without playing it: the part of the iOS engine's `MovePreview` that is
 * read out ("A6: last seed lands in B1, takes 3 seeds."). The Kotlin engine has no preview of its
 * own, so this one plays the move on a copy and reads what happened.
 */
data class MovePreview(
    val move: Move,
    /** Where the last seed lands. */
    val landingHouse: Int,
    /** Seeds the mover would capture in total. */
    val capturedSeeds: Int,
    /** True when the move would take every seed on the other side and the rules forfeit that capture. */
    val grandSlamForfeited: Boolean,
)

/**
 * Preview a move from a house with seeds in it. Null if the house is empty, is not the mover's,
 * the game is over, or the rules refuse the move (iOS previews a refused move too; here there is
 * nothing to read out for one).
 */
fun GameState.preview(move: Move): MovePreview? {
    if (isOver || houses[move.absoluteIndex] <= 0 || move.player != sideToMove || owner(move.absoluteIndex) != move.player) return null
    val result = try {
        applying(move)
    } catch (_: MoveException) {
        return null
    }
    val landing = result.events.filterIsInstance<MoveEvent.Sow>().lastOrNull()?.house ?: return null
    return MovePreview(
        move = move,
        landingHouse = landing,
        capturedSeeds = result.events.filterIsInstance<MoveEvent.Capture>().filter { it.by == move.player }.sumOf { it.seeds },
        grandSlamForfeited = result.events.any { it is MoveEvent.GrandSlamForfeited },
    )
}
