package com.richardforjoe.oware.game

import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.MoveEvent
import com.richardforjoe.oware.engine.MoveResult
import com.richardforjoe.oware.engine.Player

/** What the board shows at one moment: the seeds in each house and store, and who owns which house. */
data class BoardPicture(
    val houses: List<Int>,
    val stores: List<Int>,
    val territory: List<Player>,
    /** The house a seed has just dropped into or been lifted from, to light it for a moment. */
    val active: Int? = null,
) {
    companion object {
        fun of(state: GameState) = BoardPicture(state.houses, state.stores, state.territory)
    }
}

/**
 * The pictures a move passes through, one for each thing that happens (a lift, a seed dropped, a
 * capture), ending on the position after the move. The board shows them one after another.
 */
object BoardSteps {
    fun of(before: GameState, result: MoveResult): List<BoardPicture> = withEvents(before, result).map { it.first }

    /**
     * How long each picture of a move stays up, in milliseconds at Normal speed: the iOS board's
     * own timings (`BoardScene.play`), so a move takes as long on both phones. The hand takes
     * 120–160 ms between houses and a seed about as long to fall; long sowings speed up a little
     * so twenty seeds still finish in a few seconds. A lift, a capture and a sweep each get their
     * moment. The last picture, the position after the move, has no pause.
     */
    fun pauses(result: MoveResult): (MoveEvent?) -> Long {
        val (step, drop) = sowTiming(sows(result))
        return { event ->
            val seconds = when (event) {
                is MoveEvent.PickUp -> 0.3
                is MoveEvent.Sow -> step * 0.7 + drop * 0.9
                is MoveEvent.Relay -> 0.26
                // The house darkens for a moment, then its seeds fly to the store one after another.
                is MoveEvent.Capture -> 0.6 + 0.62 + event.seeds * 0.035
                is MoveEvent.Sweep -> 0.6
                else -> 0.0
            }
            (seconds * 1000).toLong()
        }
    }

    /**
     * How far into a step its sound and touch belong, in milliseconds at Normal speed, as on iOS:
     * a seed clicks when it lands, not when the hand sets off, and a capture sounds when the
     * marked house's seeds leave. A lift is heard at once.
     */
    fun feedbackAfter(event: MoveEvent?, sows: Int): Long = when (event) {
        is MoveEvent.Sow -> sowTiming(sows).let { (step, drop) -> ((step * 0.7 + drop * 0.9) * 1000).toLong() }
        is MoveEvent.Capture -> 600
        else -> 0
    }

    /** How many seeds a move sows. */
    fun sows(result: MoveResult): Int = result.events.count { it is MoveEvent.Sow }

    /** The hand's travel between houses and a seed's fall, in seconds at Normal speed, for a move that sows `sows` seeds. */
    fun sowTiming(sows: Int): Pair<Double, Double> {
        val step = minOf(0.16, maxOf(0.12, 2.0 / maxOf(sows, 1)))
        return step to minOf(0.14, maxOf(0.11, step * 0.85))
    }

    /** The same pictures, each with the event it shows; the last, the position after, has none. */
    fun withEvents(before: GameState, result: MoveResult): List<Pair<BoardPicture, MoveEvent?>> {
        val houses = before.houses.toMutableList()
        val stores = before.stores.toMutableList()
        val pictures = mutableListOf<Pair<BoardPicture, MoveEvent?>>()
        var showing: MoveEvent? = null
        fun picture(active: Int?) {
            pictures += BoardPicture(houses.toList(), stores.toList(), before.territory, active) to showing
        }
        for (event in result.events) {
            showing = event
            when (event) {
                is MoveEvent.PickUp -> { houses[event.house] = 0; picture(event.house) }
                is MoveEvent.Sow -> { houses[event.house] = event.count; picture(event.house) }
                is MoveEvent.SkipOrigin -> Unit
                is MoveEvent.Relay -> { houses[event.house] = 0; picture(event.house) }
                is MoveEvent.Capture -> {
                    houses[event.house] = 0
                    stores[event.by.rawValue] += event.seeds
                    picture(event.house)
                }
                is MoveEvent.GrandSlamForfeited -> Unit
                is MoveEvent.Sweep -> {
                    for (house in before.housesOf(event.player)) houses[house] = 0
                    stores[event.player.rawValue] += event.seeds
                    picture(null)
                }
                // The position after says the rest: a new round's board, or the final stores.
                is MoveEvent.RoundOver, is MoveEvent.GameOver -> Unit
            }
        }
        pictures += BoardPicture.of(result.state) to null
        return pictures
    }
}
