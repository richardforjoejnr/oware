package com.richardforjoe.oware.board

import com.richardforjoe.oware.engine.MoveEvent
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.game.BoardPicture
import com.richardforjoe.oware.game.BoardSteps
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * One thing a move does on the board, for the seeds to act out: the event, and how fast the
 * board is playing (1 is Normal). A new one for every step, so the board can tell two alike apart.
 */
class BoardMotion(
    val event: MoveEvent,
    val pace: Double = 1.0,
    /** How many seeds the whole move sows: long sowings go a little faster. */
    val sows: Int = 1,
)

/**
 * Every seed on the board as a thing of its own, so that a move is seen to happen: a hand lifts
 * the seeds from a house, carries them round and lets one fall into each house; captured seeds
 * fly to the store. The movements and their timings are the iOS board's (`BoardScene.play`).
 *
 * The counts the board writes and reads out still come from the [BoardPicture]; this only says
 * where each seed is drawn. After every step the seeds are checked against the picture, and any
 * house that disagrees is simply laid out again.
 *
 * Time is given from outside ([advance]), so nothing here needs a screen.
 *
 * @param calm the phone asks for less motion: seeds still travel and settle, without tumble,
 *   lift or the puff where they land (as iOS does for Reduce Motion).
 */
class SeedField(private val calm: Boolean = false) {
    class Seed internal constructor(val sprite: Int, var turn: Float) {
        var x = 0f
        var y = 0f
        var scale = 1f
        /** Height only: under 1 while a captured seed flips over in the bowl. */
        var squash = 1f
        /** 0 lying in a house, 1 held up towards you: larger, its shadow further off and fainter. */
        var lift = 0f
        /** Above everything at rest: in the hand or in the air. */
        var flying = false
        internal var held = false
        internal var handX = 0f
        internal var handY = 0f
        internal val tweens = ArrayList<Tween>()

        internal fun rest(at: BoardLayout.Point) {
            tweens.clear()
            x = at.x; y = at.y; scale = 1f; squash = 1f; lift = 0f; flying = false; held = false
        }
    }

    /** A ring drawn for a moment: where a seed landed, or round a house about to be emptied. */
    class Ring internal constructor(val x: Float, val y: Float, val isPuff: Boolean, internal val start: Double, internal val pace: Double) {
        /** How far it has spread (a puff grows from 1 to 2.2). */
        var spread = 1f
        var alpha = 0f
    }

    internal class Tween(
        val start: Double, val length: Double, val ease: (Float) -> Float,
        val begin: () -> Unit, val apply: (Float) -> Unit, val end: () -> Unit,
    ) {
        var begun = false
    }

    private var layout: BoardLayout? = null
    private val houses = List(12) { ArrayList<Seed>() }
    private val stores = List(2) { ArrayList<Seed>() }
    private val hand = ArrayList<Seed>()
    private var handX = 0f
    private var handY = 0f
    private val handTweens = ArrayList<Tween>()
    private val ringList = ArrayList<Ring>()
    private var applied: BoardMotion? = null
    private var now = 0.0
    private var lastFrame = -1L
    private val random = Random(7)

    /** Seeds lying in houses and stores, back to front. */
    val resting: List<Seed> get() = (houses.flatten() + stores.flatten()).filter { !it.flying }

    /** Seeds in the hand or in the air, drawn over the rest. */
    val flying: List<Seed> get() = (houses.flatten() + stores.flatten()).filter { it.flying } + hand
    val rings: List<Ring> get() = ringList
    val isMoving: Boolean
        get() = handTweens.isNotEmpty() || ringList.isNotEmpty() || hand.any { it.tweens.isNotEmpty() } ||
            houses.any { h -> h.any { it.tweens.isNotEmpty() } } || stores.any { s -> s.any { it.tweens.isNotEmpty() } }

    fun seedsIn(house: Int): List<Seed> = houses[house]
    fun seedsInStore(player: Player): List<Seed> = stores[player.rawValue]
    val seedsInHand: List<Seed> get() = hand

    /**
     * The board now shows `picture`, reached by `motion` if there is one. Safe to call again with
     * the same things: a motion is acted out once.
     */
    fun show(picture: BoardPicture, motion: BoardMotion?, layout: BoardLayout) {
        if (this.layout != layout) {
            // Another size of board (the phone was turned): everything lies where it belongs on it.
            this.layout = layout
            settle(picture, all = true)
            return
        }
        if (motion != null && motion !== applied) {
            applied = motion
            act(motion, picture, layout)
        }
        settle(picture, all = motion == null && hand.isNotEmpty())
    }

    /** Moves everything on to the frame at `nanos` (a frame clock's time). */
    fun advance(nanos: Long) {
        // A long gap is a pause (the app was away), not a leap.
        if (lastFrame >= 0) now += min((nanos - lastFrame) / 1e9, 0.1)
        lastFrame = nanos
        step()
    }

    /** No frames for a while: the next one starts from where this left off. */
    fun pause() {
        lastFrame = -1
    }

    /** Seconds on, for tests. */
    fun advanceBy(seconds: Double) {
        now += seconds
        step()
    }

    private fun step() {
        run(handTweens)
        for (seed in hand) move(seed)
        for (house in houses) for (seed in house) move(seed)
        for (store in stores) for (seed in store) move(seed)
        val each = ringList.iterator()
        while (each.hasNext()) {
            val ring = each.next()
            val t = (now - ring.start) * ring.pace
            if (ring.isPuff) {
                val f = (t / 0.28).toFloat().coerceIn(0f, 1f)
                ring.spread = 1f + 1.2f * f
                ring.alpha = 0.35f * (1f - f)
                if (t >= 0.28) each.remove()
            } else {
                // In, held, and away: 0.12 s, 0.18 s, 0.3 s.
                ring.alpha = when {
                    t < 0.12 -> (t / 0.12).toFloat()
                    t < 0.3 -> 1f
                    else -> (1 - (t - 0.3) / 0.3).toFloat().coerceAtLeast(0f)
                }
                if (t >= 0.6) each.remove()
            }
        }
    }

    private fun move(seed: Seed) {
        run(seed.tweens)
        if (seed.held) {
            seed.x = handX + seed.handX
            seed.y = handY + seed.handY
        }
    }

    private fun run(tweens: ArrayList<Tween>) {
        var i = 0
        while (i < tweens.size) {
            val tween = tweens[i]
            if (now < tween.start) {
                i += 1
                continue
            }
            if (!tween.begun) {
                tween.begun = true
                tween.begin()
            }
            val f = if (tween.length <= 0) 1f else ((now - tween.start) / tween.length).toFloat().coerceIn(0f, 1f)
            tween.apply(tween.ease(f))
            if (f >= 1f) {
                tween.end()
                tweens.removeAt(i)
            } else {
                i += 1
            }
        }
    }

    /** What the seed was still doing is done at once: it is needed for the next thing. */
    private fun finish(seed: Seed) {
        val pending = seed.tweens.toList()
        seed.tweens.clear()
        for (tween in pending) {
            if (!tween.begun) tween.begin()
            tween.apply(1f)
            tween.end()
        }
    }

    // region A move's steps

    private fun act(motion: BoardMotion, picture: BoardPicture, layout: BoardLayout) {
        val pace = motion.pace
        fun Seed.tween(
            after: Double, length: Double, ease: (Float) -> Float = linear,
            begin: () -> Unit = {}, end: () -> Unit = {}, apply: (Float) -> Unit,
        ) {
            tweens += Tween(now + after / pace, length / pace, ease, begin, apply, end)
        }

        /** Along a curve that rises between here and there, as a thrown seed does. */
        fun Seed.fly(after: Double, length: Double, to: BoardLayout.Point, tumble: Float, end: () -> Unit) {
            var fromX = 0f
            var fromY = 0f
            var fromTurn = 0f
            var topX = 0f
            var topY = 0f
            tween(after, length, easeInOut, begin = {
                flying = true
                fromX = x; fromY = y; fromTurn = turn
                val far = sqrt((to.x - x) * (to.x - x) + (to.y - y) * (to.y - y))
                topX = (x + to.x) / 2
                topY = min(y, to.y) - min(far * 0.35f, layout.cell * 0.9f)
            }, end = end) { f ->
                val g = 1 - f
                x = g * g * fromX + 2 * g * f * topX + f * f * to.x
                y = g * g * fromY + 2 * g * f * topY + f * f * to.y
                turn = fromTurn + tumble * f
            }
        }

        fun Seed.raise(after: Double, length: Double, up: Boolean) {
            if (calm) return
            var from = 0f
            tween(after, length, if (up) easeOut else easeIn, begin = { from = lift }) { f -> lift = from + ((if (up) 1f else 0f) - from) * f }
        }

        /** Every seed in the house gathers into the hand (a pick-up, or a relay's scoop). */
        fun scoop(house: Int, gather: Double) {
            handTweens.clear()
            val center = layout.houseCenter(house)
            handX = center.x
            handY = center.y
            val seeds = houses[house].toList()
            houses[house].clear()
            for (seed in seeds) {
                val k = hand.size
                hand += seed
                finish(seed)
                seed.held = true
                seed.flying = true
                seed.handX = seed.x - handX
                seed.handY = seed.y - handY
                // A loose cluster, the same spiral the seeds lie in.
                val angle = k * 2.399963
                val reach = layout.seedRadius * 0.95f * sqrt(k.toFloat())
                val toX = reach * cos(angle).toFloat()
                val toY = reach * sin(angle).toFloat()
                val fromX = seed.handX
                val fromY = seed.handY
                seed.tween(0.0, gather, easeOut) { f ->
                    seed.handX = fromX + (toX - fromX) * f
                    seed.handY = fromY + (toY - fromY) * f
                }
                seed.raise(0.0, gather, up = true)
            }
        }

        when (val event = motion.event) {
            is MoveEvent.PickUp -> scoop(event.house, 0.22)
            is MoveEvent.Relay -> scoop(event.house, 0.18)
            is MoveEvent.Sow -> {
                val seed = hand.removeLastOrNull() ?: return
                houses[event.house] += seed
                val (step, drop) = BoardSteps.sowTiming(motion.sows)
                // The hand goes over the next house…
                val over = layout.handPoint(event.house)
                var fromX = 0f
                var fromY = 0f
                handTweens += Tween(now, step / pace, easeInOut, { fromX = handX; fromY = handY }, { f ->
                    handX = fromX + (over.x - fromX) * f
                    handY = fromY + (over.y - fromY) * f
                }, {})
                // …and lets one seed go: it falls, turns a little, and settles where it lands.
                val slot = layout.seedSlot(event.house, max(0, event.count - 1))
                val tumble = if (calm) 0f else random.nextFloat() * 160f - 80f
                val let = step * 0.7
                var seedX = 0f
                var seedY = 0f
                var seedTurn = 0f
                seed.tween(let, drop, easeIn, begin = {
                    seed.held = false
                    seedX = seed.x; seedY = seed.y; seedTurn = seed.turn
                }, end = {
                    seed.flying = false
                    if (!calm) ringList += Ring(slot.x, slot.y, isPuff = true, start = now, pace = pace)
                }) { f ->
                    seed.x = seedX + (slot.x - seedX) * f
                    seed.y = seedY + (slot.y - seedY) * f
                    seed.turn = seedTurn + tumble * f
                }
                seed.raise(let, drop, up = false)
                seed.tween(let + drop, 0.05) { f -> seed.scale = 1f - 0.1f * f }
                seed.tween(let + drop + 0.05, 0.09) { f -> seed.scale = 0.9f + 0.1f * f }
            }
            is MoveEvent.Capture -> {
                // The house darkens for a moment, then its seeds leave for the store one after another.
                val center = layout.houseCenter(event.house)
                ringList += Ring(center.x, center.y, isPuff = false, start = now, pace = pace)
                val taken = houses[event.house].toList()
                houses[event.house].clear()
                val store = stores[event.by.rawValue]
                for ((k, seed) in taken.withIndex()) {
                    val slot = layout.storeSlot(event.by, store.size)
                    store += seed
                    finish(seed)
                    val leaves = 0.6 + k * 0.035
                    val tumble = if (calm) 0f else random.nextFloat() * 230f - 115f
                    seed.fly(leaves, 0.42, slot, tumble) {}
                    seed.raise(leaves, 0.2, up = true)
                    seed.raise(leaves + 0.42, 0.1, up = false)
                    // One turn over as it comes to rest in the bowl says "captured" without any glow.
                    val flips = leaves + 0.52
                    if (calm) {
                        seed.tween(flips, 0.0, end = { seed.flying = false }) {}
                    } else {
                        seed.tween(flips, 0.09) { f -> seed.squash = 1f - 0.85f * f }
                        seed.tween(flips + 0.09, 0.11, end = { seed.flying = false }) { f -> seed.squash = 0.15f + 0.85f * f }
                    }
                }
            }
            is MoveEvent.Sweep -> {
                // The end of a game: what is left on a player's side goes to their store.
                val store = stores[event.player.rawValue]
                var moved = 0
                for (house in 0 until 12) {
                    if (picture.territory[house] != event.player) continue
                    val taken = houses[house].toList()
                    houses[house].clear()
                    for (seed in taken) {
                        val slot = layout.storeSlot(event.player, store.size)
                        store += seed
                        finish(seed)
                        val leaves = moved * 0.02
                        seed.fly(leaves, 0.45, slot, 0f) {}
                        seed.tween(leaves + 0.45, 0.054) { f -> seed.scale = 1f + 0.18f * f }
                        seed.tween(leaves + 0.504, 0.081, end = { seed.flying = false }) { f -> seed.scale = 1.18f - 0.18f * f }
                        moved += 1
                    }
                }
            }
            else -> Unit
        }
    }

    // endregion

    /**
     * Makes the seeds agree with the picture. A house or store with the right number of seeds is
     * left alone (its seeds may still be landing); any other is laid out again as the picture has it.
     */
    private fun settle(picture: BoardPicture, all: Boolean) {
        val layout = layout ?: return
        if (all) {
            hand.clear()
            handTweens.clear()
            ringList.clear()
        }
        fun lay(seeds: ArrayList<Seed>, count: Int, slot: (Int) -> BoardLayout.Point) {
            val wanted = max(0, count)
            if (!all && seeds.size == wanted) return
            while (seeds.size > wanted) seeds.removeAt(seeds.size - 1)
            while (seeds.size < wanted) seeds += Seed(random.nextInt(8), random.nextFloat() * 360f)
            for ((k, seed) in seeds.withIndex()) seed.rest(slot(k))
        }
        for (house in 0 until 12) lay(houses[house], picture.houses[house]) { layout.seedSlot(house, it) }
        for (player in Player.entries) lay(stores[player.rawValue], picture.stores[player.rawValue]) { layout.storeSlot(player, it) }
    }

    private companion object {
        val linear: (Float) -> Float = { it }
        val easeIn: (Float) -> Float = { it * it }
        val easeOut: (Float) -> Float = { 1 - (1 - it) * (1 - it) }
        val easeInOut: (Float) -> Float = { if (it < 0.5f) 2 * it * it else 1 - 2 * (1 - it) * (1 - it) }
    }
}
