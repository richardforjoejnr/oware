package com.richardforjoe.oware

import com.richardforjoe.oware.board.BoardLayout
import com.richardforjoe.oware.board.BoardMotion
import com.richardforjoe.oware.board.SeedField
import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.MoveEvent
import com.richardforjoe.oware.engine.MoveResult
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.BoardPicture
import com.richardforjoe.oware.game.BoardSteps
import com.richardforjoe.oware.game.GameSession
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The seeds as things of their own (`SeedField`): a hand lifts them, carries them round and lets
 * one fall into each house, and captured seeds fly to the store. Whatever they do on the way, they
 * end exactly where the position says, and they are the same seeds throughout.
 */
class SeedFieldTest {
    private val layout = BoardLayout(1080f, 1800f)
    private val frame = 1.0 / 60

    private fun SeedField.run(seconds: Double) {
        var left = seconds
        while (left > 0) {
            advanceBy(minOf(frame, left))
            left -= frame
        }
    }

    /** Shows a move as the game screen does: each step's picture and motion, for as long as the step's pause. */
    private fun SeedField.play(before: GameState, result: MoveResult, pace: Double = 1.0, during: (MoveEvent?) -> Unit = {}) {
        val pause = BoardSteps.pauses(result)
        val sows = BoardSteps.sows(result)
        for ((picture, event) in BoardSteps.withEvents(before, result)) {
            show(picture, event?.let { BoardMotion(it, pace, sows) }, layout)
            during(event)
            run(pause(event) / 1000.0 / pace)
        }
    }

    private fun near(a: Float, b: Float) = abs(a - b) < 0.01f

    /** Every seed lies in its place, flat and still, and each house and store has as many as the position says. */
    private fun assertAtRest(field: SeedField, state: GameState, what: String) {
        assertFalse(field.isMoving, "$what: still moving")
        assertTrue(field.seedsInHand.isEmpty(), "$what: seeds left in the hand")
        assertTrue(field.flying.isEmpty(), "$what: seeds left in the air")
        for (house in 0 until 12) {
            val seeds = field.seedsIn(house)
            assertEquals(state.houses[house], seeds.size, "$what: house $house")
            for ((k, seed) in seeds.withIndex()) {
                val slot = layout.seedSlot(house, k)
                assertTrue(near(seed.x, slot.x) && near(seed.y, slot.y), "$what: seed $k of house $house is at ${seed.x}, ${seed.y}, not $slot")
                assertTrue(near(seed.scale, 1f) && near(seed.squash, 1f) && near(seed.lift, 0f), "$what: seed $k of house $house is not lying flat")
            }
        }
        for (player in Player.entries) {
            val seeds = field.seedsInStore(player)
            assertEquals(state.stores[player.rawValue], seeds.size, "$what: store ${player.label}")
            for ((k, seed) in seeds.withIndex()) {
                val slot = layout.storeSlot(player, k)
                assertTrue(near(seed.x, slot.x) && near(seed.y, slot.y), "$what: seed $k of store ${player.label} is at ${seed.x}, ${seed.y}, not $slot")
                assertTrue(near(seed.scale, 1f) && near(seed.squash, 1f) && near(seed.lift, 0f), "$what: seed $k of store ${player.label} is not lying flat")
            }
        }
    }

    private fun everySeed(field: SeedField): List<SeedField.Seed> =
        (0 until 12).flatMap { field.seedsIn(it) } + Player.entries.flatMap { field.seedsInStore(it) } + field.seedsInHand

    @Test
    fun `at rest every seed lies in its place`() {
        val field = SeedField()
        val state = GameState.initial()
        field.show(BoardPicture.of(state), null, layout)
        assertAtRest(field, state, "the opening position")
        assertEquals(48, field.resting.size)
    }

    @Test
    fun `a pick-up gathers the house into the hand, lifted, and the hand lets one seed fall into each house in turn`() {
        val field = SeedField()
        val session = GameSession(RuleSet.abapa)
        val before = session.state
        field.show(BoardPicture.of(before), null, layout)
        val lifted = field.seedsIn(0).toList()
        val result = session.play(0)!!
        var dropped = 0
        field.play(before, result) { event ->
            when (event) {
                is MoveEvent.PickUp -> {
                    assertEquals(lifted.toSet(), field.seedsInHand.toSet(), "the hand holds the house's own seeds")
                    assertTrue(field.seedsIn(0).isEmpty())
                    field.run(0.25)
                    assertTrue(lifted.all { it.flying && near(it.lift, 1f) }, "seeds in the hand are lifted")
                    // A loose cluster round the hand, over the house.
                    val center = layout.houseCenter(0)
                    assertTrue(lifted.all { abs(it.x - center.x) < layout.cell && abs(it.y - center.y) < layout.cell })
                }
                is MoveEvent.Sow -> {
                    dropped += 1
                    assertEquals(4 - dropped, field.seedsInHand.size, "one seed fewer in the hand")
                    assertTrue(field.seedsIn(event.house).last() in lifted, "the seed that falls is one that was lifted")
                }
                else -> Unit
            }
        }
        field.run(0.5)
        assertAtRest(field, session.state, "after A1")
        assertEquals(4, dropped)
    }

    @Test
    fun `a seed in the air is between where it was let go and where it lands`() {
        val field = SeedField()
        val session = GameSession(RuleSet.abapa)
        val before = session.state
        field.show(BoardPicture.of(before), null, layout)
        val result = session.play(0)!!
        val steps = BoardSteps.withEvents(before, result)
        val sows = BoardSteps.sows(result)
        // The pick-up, then the first seed.
        field.show(steps[0].first, BoardMotion(steps[0].second!!, 1.0, sows), layout)
        field.run(0.3)
        field.show(steps[1].first, BoardMotion(steps[1].second!!, 1.0, sows), layout)
        val seed = field.seedsIn(1).last()
        val slot = layout.seedSlot(1, 4)
        // Still in the hand while the hand travels…
        field.run(0.05)
        assertTrue(seed.flying)
        // …then falling: nearer its place with every frame, and there in the end.
        field.run(0.08)
        var far = Float.MAX_VALUE
        repeat(12) {
            val now = abs(seed.x - slot.x) + abs(seed.y - slot.y)
            assertTrue(now <= far + 0.01f, "the falling seed went away from its place")
            far = now
            field.run(frame)
        }
        field.run(0.3)
        assertTrue(near(seed.x, slot.x) && near(seed.y, slot.y))
        assertFalse(seed.flying)
    }

    @Test
    fun `captured seeds fly to the store, and are the seeds that lay in the house`() {
        // A2 holds one seed and B's houses are set for a capture: A plays into two houses of 1 and 2.
        val state = GameState.of(listOf(0, 0, 0, 0, 0, 2, 1, 2, 5, 5, 5, 5), stores = listOf(12, 11))
        val result = state.legalMoves().map { state.applying(it) }.first { r -> r.events.any { it is MoveEvent.Capture } }
        val field = SeedField()
        field.show(BoardPicture.of(state), null, layout)
        val capture = result.events.filterIsInstance<MoveEvent.Capture>().first()
        var taken: List<SeedField.Seed> = emptyList()
        var seenFlying = false
        val before = field.seedsInStore(capture.by).toList()
        field.play(state, result) { event ->
            if (event === capture) {
                taken = field.seedsInStore(capture.by) - before.toSet()
                assertEquals(capture.seeds, taken.size)
                assertTrue(field.seedsIn(capture.house).isEmpty())
                assertTrue(field.rings.any { !it.isPuff }, "the house is marked before its seeds leave")
                field.run(0.85)
                seenFlying = taken.any { it.flying && it.lift > 0.5f }
            }
        }
        field.run(1.0)
        assertTrue(seenFlying, "a captured seed was seen in the air, lifted")
        assertAtRest(field, result.state, "after the capture")
        assertTrue(field.seedsInStore(capture.by).containsAll(taken))
    }

    @Test
    fun `whole games, at every speed, end each move with every seed in its place and no seed made or lost`() {
        for ((rules, pace) in listOf(RuleSet.abapa to 1.0, RuleSet.namNam to 1.0, RuleSet.abapa to 2.0, RuleSet.namNam to 0.6)) {
            val random = Random(11)
            val session = GameSession(rules)
            val field = SeedField()
            field.show(BoardPicture.of(session.state), null, layout)
            var moves = 0
            while (!session.state.isOver && moves < 400) {
                val before = session.state
                val seeds = everySeed(field).toSet()
                val legal = before.legalMoves()
                val result = session.play(legal[random.nextInt(legal.size)].absoluteIndex)!!
                field.play(before, result, pace)
                // What the game screen does when a move has been shown.
                field.show(BoardPicture.of(session.state), null, layout)
                field.run(1.5)
                assertAtRest(field, session.state, "${rules.variant} at pace $pace, move ${moves + 1}")
                // A new round of Nam-Nam lays the board out afresh; otherwise they are the same seeds.
                if (result.events.none { it is MoveEvent.RoundOver }) assertEquals(seeds, everySeed(field).toSet(), "move ${moves + 1}: seeds made or lost")
                moves += 1
            }
            assertTrue(moves > 10)
        }
    }

    @Test
    fun `the next step may come before a seed has landed, and nothing is left hanging`() {
        // Twice as fast as the seeds are told to move: every step interrupts the one before.
        val session = GameSession(RuleSet.abapa)
        val random = Random(3)
        val field = SeedField()
        field.show(BoardPicture.of(session.state), null, layout)
        repeat(40) {
            if (session.state.isOver) return@repeat
            val before = session.state
            val legal = before.legalMoves()
            val result = session.play(legal[random.nextInt(legal.size)].absoluteIndex)!!
            val sows = BoardSteps.sows(result)
            for ((picture, event) in BoardSteps.withEvents(before, result)) {
                field.show(picture, event?.let { BoardMotion(it, 1.0, sows) }, layout)
                field.run(0.03)
            }
            field.show(BoardPicture.of(session.state), null, layout)
        }
        field.run(3.0)
        assertAtRest(field, session.state, "after hurried moves")
    }

    @Test
    fun `a motion is acted out once however often it is shown`() {
        val field = SeedField()
        val session = GameSession(RuleSet.abapa)
        val before = session.state
        field.show(BoardPicture.of(before), null, layout)
        val result = session.play(2)!!
        val (picture, event) = BoardSteps.withEvents(before, result).first()
        val motion = BoardMotion(event!!, 1.0, 4)
        field.show(picture, motion, layout)
        val held = field.seedsInHand.toList()
        field.run(0.1)
        field.show(picture, motion, layout)
        field.show(picture.copy(active = null), motion, layout)
        assertEquals(held, field.seedsInHand)
        assertEquals(4, held.size)
    }

    @Test
    fun `a position that is not the one the seeds were heading for is simply laid out`() {
        val field = SeedField()
        val session = GameSession(RuleSet.abapa)
        val before = session.state
        field.show(BoardPicture.of(before), null, layout)
        val result = session.play(0)!!
        val steps = BoardSteps.withEvents(before, result)
        field.show(steps[0].first, BoardMotion(steps[0].second!!, 1.0, 4), layout)
        field.run(0.1)
        // Undo in the middle of the move: back to the opening position.
        field.show(BoardPicture.of(before), null, layout)
        assertAtRest(field, before, "after undo in mid-move")
    }

    @Test
    fun `another size of board puts every seed in its place on it`() {
        val field = SeedField()
        val state = GameState.initial()
        field.show(BoardPicture.of(state), null, layout)
        val turned = BoardLayout(1800f, 1080f)
        field.show(BoardPicture.of(state), null, turned)
        val slot = turned.seedSlot(3, 2)
        val seed = field.seedsIn(3)[2]
        assertTrue(near(seed.x, slot.x) && near(seed.y, slot.y))
        assertFalse(field.isMoving)
    }

    @Test
    fun `asked for less motion, seeds still travel but are not lifted, turned or puffed`() {
        val field = SeedField(calm = true)
        val session = GameSession(RuleSet.abapa)
        val before = session.state
        field.show(BoardPicture.of(before), null, layout)
        val turns = field.seedsIn(0).associateWith { it.turn }
        val result = session.play(0)!!
        var moved = false
        field.play(before, result) { event ->
            assertTrue(field.rings.none { it.isPuff }, "no puff")
            assertTrue(everySeed(field).all { near(it.lift, 0f) }, "no lift")
            if (event is MoveEvent.Sow) moved = true
        }
        field.run(0.5)
        assertTrue(moved)
        assertAtRest(field, session.state, "after a calm move")
        for ((seed, turn) in turns) assertTrue(near(seed.turn, turn), "a calm seed does not turn")
    }

    @Test
    fun `a seed is heard when it lands and a capture when its seeds leave, never after the step is over`() {
        for (sows in listOf(1, 4, 12, 30)) {
            val (step, drop) = BoardSteps.sowTiming(sows)
            val lands = ((step * 0.7 + drop) * 1000).toLong()
            val heard = BoardSteps.feedbackAfter(MoveEvent.Sow(3, 2), sows)
            assertTrue(heard in (lands - 20)..lands, "$sows seeds: heard at $heard ms, lands at $lands ms")
        }
        assertEquals(600, BoardSteps.feedbackAfter(MoveEvent.Capture(7, 2, Player.South), 4))
        assertEquals(0, BoardSteps.feedbackAfter(MoveEvent.PickUp(0, 4), 4))
        assertEquals(0, BoardSteps.feedbackAfter(MoveEvent.Relay(5, 3), 4))
        assertEquals(0, BoardSteps.feedbackAfter(null, 4))
        val session = GameSession(RuleSet.namNam)
        val random = Random(5)
        repeat(60) {
            if (session.state.isOver) return@repeat
            val legal = session.state.legalMoves()
            val result = session.play(legal[random.nextInt(legal.size)].absoluteIndex)!!
            val pause = BoardSteps.pauses(result)
            for (event in result.events) assertTrue(BoardSteps.feedbackAfter(event, BoardSteps.sows(result)) <= pause(event), "$event is heard after its step")
        }
    }

    @Test
    fun `a puff where a seed lands spreads and fades away`() {
        val field = SeedField()
        val session = GameSession(RuleSet.abapa)
        val before = session.state
        field.show(BoardPicture.of(before), null, layout)
        val result = session.play(0)!!
        var puffs = 0
        field.play(before, result) { puffs = maxOf(puffs, field.rings.count { it.isPuff }) }
        assertTrue(puffs > 0 || field.rings.any { it.isPuff }, "a puff where a seed landed")
        field.run(0.6)
        assertTrue(field.rings.isEmpty(), "the puffs are gone")
    }
}
