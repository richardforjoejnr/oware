package com.richardforjoe.oware.board

import com.richardforjoe.oware.engine.Player
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Where everything on the board sits, for a board of a given size. The twin of the iOS
 * `BoardLayout.swift`: the same arithmetic, so the two boards have the same proportions.
 * Coordinates are in pixels from the top-left, y down.
 *
 * The board fills the whole area it is given. Two arrangements, both sown anticlockwise like a
 * real board:
 * - **Horizontal** (landscape, tablets): north's store, six columns of two houses, south's store.
 *   A1…A6 run left to right on the bottom row, B1…B6 right to left on the top row.
 * - **Vertical** (upright phones): A1…A6 run bottom to top on the right, B1…B6 top to bottom on
 *   the left. South's store is at the bottom, north's at the top.
 *
 * [bottomSide] is the player nearest you: South unless you play North on your own phone (a game
 * on two phones), when the board is turned round so your row is still the near one.
 */
data class BoardLayout(val width: Float, val height: Float, val bottomSide: Player = Player.South) {
    enum class Orientation { Horizontal, Vertical }

    data class Point(val x: Float, val y: Float)
    data class Rect(val left: Float, val top: Float, val width: Float, val height: Float) {
        val right get() = left + width
        val bottom get() = top + height
        val centerX get() = left + width / 2
        val centerY get() = top + height / 2
    }

    val orientation: Orientation = if (height > width * 1.05f) Orientation.Vertical else Orientation.Horizontal
    private val vertical get() = orientation == Orientation.Vertical

    /** Base unit: roughly one house's footprint across the short axis. */
    val cell: Float = if (orientation == Orientation.Vertical) {
        max(24f, min(width / 3.6f, height / 9.0f))
    } else {
        max(24f, min(width / 9.0f, height / 3.2f))
    }

    /** Depth of each store zone at the ends, including the board's edge. */
    val storeZone: Float = cell * 1.25f

    /** Distance between neighbouring houses along the long axis (stretches to fill). */
    val pitch: Float = min(cell * 1.4f, max(cell * 0.95f, ((if (orientation == Orientation.Vertical) height else width) - 2 * storeZone) / 6))

    val houseRadius: Float get() = min(cell * 0.5f, pitch * 0.42f)

    /** The carved pit sprite's footprint: a little wider than the hollow, always short of the next pit so neighbouring rims never touch. */
    val pitSpriteDiameter: Float get() = min(houseRadius * 2.3f, pitch * 0.9f)

    /** The carved ring round each house (its holder's colour), a little wider than the pit. */
    val ringDiameter: Float get() = pitSpriteDiameter * 1.1f
    val ringRadius: Float get() = ringDiameter / 2

    /**
     * How far a house's count sits from its centre: just outside the ring, so they never touch.
     * Across the board (upright) a label's width must clear it, along it only its height.
     */
    val labelOffset: Float get() = ringDiameter / 2 + cell * (if (vertical) 0.2f else 0.11f)
    val seedRadius: Float get() = cell * 0.095f

    /** Corner radius of the slab. */
    val cornerRadius: Float get() = cell * 0.45f

    private val midX get() = width / 2
    private val midY get() = height / 2

    /** Position along the long axis of house row or column k = 0 … 5, centred in the playing area. */
    private fun along(k: Int): Float = (if (vertical) midY else midX) + (k - 2.5f) * pitch
    private val firstLane get() = (if (vertical) midX else midY) - cell * 0.86f
    private val secondLane get() = (if (vertical) midX else midY) + cell * 0.86f

    /** Where a house or a player sits as if South were nearest: turned round half the board when North is. */
    private fun near(index: Int): Int = if (bottomSide == Player.South) index else (index + 6) % 12
    private fun near(player: Player): Player = if (bottomSide == Player.South) player else player.opponent

    /** Centre of house 0–11. */
    fun houseCenter(index: Int): Point {
        val seat = near(index)
        return when (orientation) {
            // South along the bottom left to right; north along the top right to left.
            Orientation.Horizontal -> if (Player.South.owns(seat)) Point(along(seat), secondLane) else Point(along(11 - seat), firstLane)
            // South up the right, bottom to top; north down the left, top to bottom.
            Orientation.Vertical -> if (Player.South.owns(seat)) Point(secondLane, along(5 - seat)) else Point(firstLane, along(seat - 6))
        }
    }

    /** The store's bowl at either end: the area its seeds rest in. */
    fun storeRect(player: Player): Rect {
        val seat = near(player)
        return when (orientation) {
            Orientation.Horizontal -> {
                val x = if (seat == Player.South) width - storeZone * 0.52f else storeZone * 0.52f
                val w = cell * 0.62f
                val h = cell * 2.5f
                Rect(x - w / 2, midY - h / 2, w, h)
            }
            Orientation.Vertical -> {
                val y = if (seat == Player.South) height - storeZone * 0.52f else storeZone * 0.52f
                val w = cell * 2.5f
                val h = cell * 0.62f
                Rect(midX - w / 2, y - h / 2, w, h)
            }
        }
    }

    /**
     * The carved rail along a player's home row, at the board's long edge (South's on the right,
     * North's on the left): it says whose row is whose when the phone is held upright and the rows
     * run side by side. Null when the board lies wide (the rows then lie near and far, as on a real
     * board) or is too narrow to fit one clear of the houses and their counts.
     */
    fun railRect(player: Player): Rect? {
        if (!vertical || railRoom < 30f) return null
        val railWidth = min(railRoom, max(cell * 0.6f, 40f))
        val x = if (near(player) == Player.South) width - railInset - railWidth else railInset
        return Rect(x, railInset, railWidth, height - railInset * 2)
    }

    /**
     * The name plaque on a rail, halfway along it; wider than the rail, reaching in toward the
     * houses (never onto them). The plaque art is 258 × 600.
     */
    fun plaqueRect(player: Player): Rect? {
        val rail = railRect(player) ?: return null
        val plaqueWidth = min(railRoom, rail.width * 1.7f)
        val plaqueHeight = plaqueWidth * 600 / 258
        val x = if (near(player) == Player.South) rail.right - plaqueWidth else rail.left
        return Rect(x, midY - plaqueHeight / 2, plaqueWidth, plaqueHeight)
    }

    private val railInset get() = cell * 0.05f

    /** Room between the board's long edge and the houses' counts. */
    private val railRoom get() = width / 2 - (cell * 0.86f + labelOffset + cell * 0.16f) - railInset

    /** The store's count sits at the bowl's outer end, clear of the seeds. */
    fun storeLabelPoint(player: Player): Point {
        val r = storeRect(player)
        return when (orientation) {
            Orientation.Horizontal -> Point(r.centerX, if (near(player) == Player.South) r.bottom - r.width * 0.5f else r.top + r.width * 0.5f)
            Orientation.Vertical -> Point(r.right - r.height * 0.5f, r.centerY)
        }
    }

    /**
     * Where a house's seed count is drawn: outside the house, away from the board's centre. With
     * house names shown, the count makes room for the name beside it.
     */
    fun countLabelPoint(house: Int, withName: Boolean = false): Point {
        val c = houseCenter(house)
        val outward = if (Player.South.owns(near(house))) labelOffset else -labelOffset
        val shift = if (withName) houseRadius * 0.34f else 0f
        return when (orientation) {
            Orientation.Horizontal -> Point(c.x + shift, c.y + outward)
            Orientation.Vertical -> Point(c.x + outward, c.y + shift)
        }
    }

    /**
     * Where a house's name (A1…B6) is drawn: on the same outer side as its count, just before it
     * (above it on a phone held upright, to its left when the board lies wide).
     */
    fun nameLabelPoint(house: Int): Point {
        val count = countLabelPoint(house)
        val shift = houseRadius * 0.34f
        return when (orientation) {
            Orientation.Horizontal -> Point(count.x - shift, count.y)
            Orientation.Vertical -> Point(count.x, count.y - shift)
        }
    }

    /** Where the hand hovers while it lets a seed fall into `house`: half a cell towards the middle of the board. */
    fun handPoint(house: Int): Point {
        val c = houseCenter(house)
        val shift = if (Player.South.owns(near(house))) -cell * 0.5f else cell * 0.5f
        return if (vertical) Point(c.x + shift, c.y) else Point(c.x, c.y + shift)
    }

    /** Resting spot for the k-th seed in a house (sunflower packing). */
    fun seedSlot(house: Int, k: Int): Point {
        val c = houseCenter(house)
        val angle = k * 2.399963 + house * 0.7
        val spread = min(houseRadius * 0.62f, seedRadius * 1.15f * sqrt(k.toFloat()))
        return Point(c.x + spread * cos(angle).toFloat(), c.y + spread * sin(angle).toFloat())
    }

    /**
     * Resting spot for the k-th seed in a store: rows of seeds packed along the bowl, leaving the
     * outer end for the count. Overflow beyond the grid stacks loosely on top.
     */
    fun storeSlot(player: Player, k: Int): Point {
        val r = storeRect(player)
        val step = seedRadius * 2.05f
        // Usable area: inset from the bowl's edge, less the end the count sits at.
        val long = (if (vertical) r.width else r.height) - seedRadius * 2.6f - (if (vertical) r.height else r.width) * 0.9f
        val short = (if (vertical) r.height else r.width) - seedRadius * 2.4f
        val perRow = max(1, (long / step).toInt())
        val rows = max(1, (short / (step * 0.9f)).toInt())
        val capacity = perRow * rows
        val i = k % capacity
        val layer = k / capacity
        val row = i / perRow
        val col = i % perRow
        val alongOffset = (col - (perRow - 1) / 2f) * step + (if (row % 2 == 0) 0f else step * 0.25f) + layer * seedRadius * 0.4f
        val acrossOffset = (row - (rows - 1) / 2f) * step * 0.9f + layer * seedRadius * 0.3f
        // The centre of the seeds' area is shifted away from the count's end.
        return when (orientation) {
            Orientation.Vertical -> Point(r.left + seedRadius * 1.3f + long / 2 + alongOffset, r.centerY + acrossOffset)
            Orientation.Horizontal -> {
                val cy = if (near(player) == Player.South) r.top + seedRadius * 1.3f + long / 2 else r.bottom - seedRadius * 1.3f - long / 2
                Point(r.centerX + acrossOffset, cy + alongOffset)
            }
        }
    }

    companion object {
        /** How much of the trough sprite's width is bowl (the rest is rim). [storeRect] is the bowl. */
        const val TROUGH_BOWL_FRACTION = 0.84f

        /** The trough sprite's proportions, long side to short. */
        const val TROUGH_ASPECT = 3.09f
    }
}
