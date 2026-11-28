package com.richardforjoe.oware.board

import com.richardforjoe.oware.engine.Player
import kotlin.math.max
import kotlin.math.min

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
 */
data class BoardLayout(val width: Float, val height: Float) {
    enum class Orientation { Horizontal, Vertical }

    data class Point(val x: Float, val y: Float)
    data class Rect(val left: Float, val top: Float, val width: Float, val height: Float) {
        val right get() = left + width
        val bottom get() = top + height
        val centerX get() = left + width / 2
        val centerY get() = top + height / 2
    }

    val orientation: Orientation = if (height > width * 1.05f) Orientation.Vertical else Orientation.Horizontal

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

    /** The ring round each house, in its holder's colour, a little wider than the pit and never touching the next ring. */
    val ringRadius: Float get() = min(min(houseRadius * 2.3f, pitch * 0.9f) * 1.1f / 2, pitch * 0.46f)

    /** How far a house's count sits from its centre: just outside the ring. */
    val labelOffset: Float get() = ringRadius + cell * (if (orientation == Orientation.Vertical) 0.2f else 0.11f)
    val seedRadius: Float get() = cell * 0.095f
    val cornerRadius: Float get() = cell * 0.45f

    private val midX get() = width / 2
    private val midY get() = height / 2

    /** Position along the long axis of house row or column k = 0 … 5, centred in the playing area. */
    private fun along(k: Int): Float = (if (orientation == Orientation.Vertical) midY else midX) + (k - 2.5f) * pitch
    private val firstLane get() = (if (orientation == Orientation.Vertical) midX else midY) - cell * 0.86f
    private val secondLane get() = (if (orientation == Orientation.Vertical) midX else midY) + cell * 0.86f

    /** Centre of house 0–11. */
    fun houseCenter(index: Int): Point = when (orientation) {
        // South along the bottom left to right; north along the top right to left.
        Orientation.Horizontal -> if (Player.South.owns(index)) Point(along(index), secondLane) else Point(along(11 - index), firstLane)
        // South up the right, bottom to top; north down the left, top to bottom.
        Orientation.Vertical -> if (Player.South.owns(index)) Point(secondLane, along(5 - index)) else Point(firstLane, along(index - 6))
    }

    /** Where a house's count is written: on the outer side of its ring. */
    fun labelCenter(index: Int): Point {
        val c = houseCenter(index)
        val outward = if (Player.South.owns(index)) 1f else -1f
        return when (orientation) {
            Orientation.Horizontal -> Point(c.x, c.y + outward * labelOffset)
            Orientation.Vertical -> Point(c.x + outward * labelOffset, c.y)
        }
    }

    /** The store's bowl at either end: the area its seeds rest in. */
    fun storeRect(player: Player): Rect = when (orientation) {
        Orientation.Horizontal -> {
            val x = if (player == Player.South) width - storeZone * 0.52f else storeZone * 0.52f
            val w = cell * 0.62f
            val h = cell * 2.5f
            Rect(x - w / 2, midY - h / 2, w, h)
        }
        Orientation.Vertical -> {
            val y = if (player == Player.South) height - storeZone * 0.52f else storeZone * 0.52f
            val w = cell * 2.5f
            val h = cell * 0.62f
            Rect(midX - w / 2, y - h / 2, w, h)
        }
    }
}
