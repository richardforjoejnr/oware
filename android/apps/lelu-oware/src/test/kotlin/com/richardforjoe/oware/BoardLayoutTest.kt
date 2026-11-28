package com.richardforjoe.oware

import com.richardforjoe.oware.board.BoardLayout
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.ui.TestTags
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Where the board puts things, on every shape of screen the plan asks to be checked (docs/ANDROID.md §6). */
class BoardLayoutTest {
    // Width and height of the board's area in pixels: small phone, tall phone, the same turned,
    // a foldable open, a tablet both ways, and a narrow split screen.
    private val shapes = listOf(
        "small phone" to (720f to 1100f), "tall phone" to (1344f to 2500f), "phone turned" to (2500f to 1100f),
        "small phone turned" to (1280f to 560f), "foldable open" to (2076f to 1900f), "tablet" to (2560f to 1400f),
        "tablet upright" to (1600f to 2300f), "split screen" to (1344f to 1200f),
    )

    @Test
    fun `every house and both stores are on the board and no two houses overlap`() {
        for ((name, size) in shapes) {
            val layout = BoardLayout(size.first, size.second)
            val centers = (0 until 12).map { layout.houseCenter(it) }
            for ((house, c) in centers.withIndex()) {
                assertTrue(c.x - layout.ringRadius >= 0 && c.x + layout.ringRadius <= layout.width, "$name: house $house is inside left and right")
                assertTrue(c.y - layout.ringRadius >= 0 && c.y + layout.ringRadius <= layout.height, "$name: house $house is inside top and bottom")
                val label = layout.countLabelPoint(house)
                assertTrue(label.x in 0f..layout.width && label.y in 0f..layout.height, "$name: house $house's count is on the board")
            }
            for (a in 0 until 12) for (b in a + 1 until 12) {
                val distance = hypot(centers[a].x - centers[b].x, centers[a].y - centers[b].y)
                assertTrue(distance >= layout.ringRadius * 2, "$name: houses $a and $b do not touch ($distance, ring ${layout.ringRadius})")
            }
            for (player in Player.entries) {
                val store = layout.storeRect(player)
                assertTrue(store.left >= 0 && store.right <= layout.width && store.top >= 0 && store.bottom <= layout.height, "$name: store ${player.label} is on the board")
                for ((house, c) in centers.withIndex()) {
                    val clear = c.x + layout.houseRadius < store.left || c.x - layout.houseRadius > store.right ||
                        c.y + layout.houseRadius < store.top || c.y - layout.houseRadius > store.bottom
                    assertTrue(clear, "$name: store ${player.label} is clear of house $house")
                }
            }
        }
    }

    @Test
    fun `an upright board sows up the right and down the left, a wide one along the bottom and back along the top`() {
        val upright = BoardLayout(1000f, 2000f)
        assertEquals(BoardLayout.Orientation.Vertical, upright.orientation)
        val a = (0..5).map { upright.houseCenter(it) }
        val b = (6..11).map { upright.houseCenter(it) }
        assertTrue(a.zipWithNext().all { (first, next) -> next.y < first.y }, "A1 to A6 run bottom to top")
        assertTrue(b.zipWithNext().all { (first, next) -> next.y > first.y }, "B1 to B6 run top to bottom")
        assertTrue(a.all { it.x > upright.width / 2 } && b.all { it.x < upright.width / 2 }, "A on the right, B on the left")
        assertTrue(upright.storeRect(Player.South).top > a.first().y && upright.storeRect(Player.North).bottom < b.first().y, "each store is at its player's end")

        val wide = BoardLayout(2000f, 1000f)
        assertEquals(BoardLayout.Orientation.Horizontal, wide.orientation)
        val wa = (0..5).map { wide.houseCenter(it) }
        val wb = (6..11).map { wide.houseCenter(it) }
        assertTrue(wa.zipWithNext().all { (first, next) -> next.x > first.x }, "A1 to A6 run left to right")
        assertTrue(wb.zipWithNext().all { (first, next) -> next.x < first.x }, "B1 to B6 run right to left")
        assertTrue(wa.all { it.y > wide.height / 2 } && wb.all { it.y < wide.height / 2 }, "A along the bottom, B along the top")
        // A6 and B1 face each other, as do A1 and B6: the seeds go round.
        assertEquals(wa[5].x, wb[0].x)
        assertEquals(wa[0].x, wb[5].x)
    }

    // The tests below are the iOS `BoardLayoutTests.swift`, on the same sizes (in points there,
    // pixels here; the arithmetic does not care).
    private val iosSizes = listOf(402f to 780f, 1024f to 700f)

    private fun BoardLayout.Rect.contains(p: BoardLayout.Point) = p.x >= left && p.x <= right && p.y >= top && p.y <= bottom
    private fun BoardLayout.Rect.intersects(other: BoardLayout.Rect) =
        left < other.right && other.left < right && top < other.bottom && other.top < bottom

    @Test
    fun `seeds rest inside the carved shapes, a store's clear of its count`() {
        for ((w, h) in iosSizes) {
            val layout = BoardLayout(w, h)
            val inset = layout.seedRadius * 0.5f
            for (player in Player.entries) {
                val store = layout.storeRect(player)
                val bowl = BoardLayout.Rect(store.left + inset, store.top + inset, store.width - inset * 2, store.height - inset * 2)
                val label = layout.storeLabelPoint(player)
                assertTrue(store.contains(label), "$w×$h: store ${player.label}'s count is in its bowl")
                for (k in 0 until 24) {
                    val p = layout.storeSlot(player, k)
                    assertTrue(bowl.contains(p), "$w×$h store ${player.label} seed $k at $p outside bowl $bowl")
                    assertTrue(hypot(p.x - label.x, p.y - label.y) > layout.seedRadius * 2.2f, "$w×$h store ${player.label} seed $k sits on the count")
                }
            }
            for (house in 0 until 12) {
                val c = layout.houseCenter(house)
                assertEquals(c, layout.seedSlot(house, 0), "the first seed lies in the middle")
                for (k in 0 until 20) {
                    val p = layout.seedSlot(house, k)
                    assertTrue(hypot(p.x - c.x, p.y - c.y) < layout.houseRadius * 0.8f, "$w×$h house $house seed $k")
                }
            }
        }
    }

    @Test
    fun `pit sprites never touch, and a count sits outside its house's ring`() {
        for ((w, h) in iosSizes + listOf(402f to 522f, 375f to 400f)) {
            val layout = BoardLayout(w, h)
            val centers = (0 until 12).map { layout.houseCenter(it) }
            for (a in 0 until 12) for (b in a + 1 until 12) {
                assertTrue(hypot(centers[a].x - centers[b].x, centers[a].y - centers[b].y) > layout.pitSpriteDiameter * 1.04f, "$w×$h pit sprites $a and $b touch")
            }
            // A count is about 0.25 cells wide and 0.15 tall.
            for (house in 0 until 12) {
                val p = layout.countLabelPoint(house)
                val dx = max(abs(p.x - centers[house].x) - layout.cell * 0.13f, 0f)
                val dy = max(abs(p.y - centers[house].y) - layout.cell * 0.08f, 0f)
                assertTrue(hypot(dx, dy) > layout.ringDiameter / 2, "$w×$h house $house's count at $p touches its ring")
            }
        }
    }

    @Test
    fun `an upright board has a rail beside each home row with a plaque halfway, clear of every house and count`() {
        for ((w, h) in listOf(402f to 677f, 375f to 470f, 440f to 760f, 820f to 1000f)) {
            val layout = BoardLayout(w, h)
            assertEquals(BoardLayout.Orientation.Vertical, layout.orientation)
            val south = assertNotNull(layout.railRect(Player.South), "$w×$h: no room for the rails")
            val north = assertNotNull(layout.railRect(Player.North))
            val southPlaque = assertNotNull(layout.plaqueRect(Player.South))
            val northPlaque = assertNotNull(layout.plaqueRect(Player.North))
            assertTrue(south.left > layout.houseCenter(0).x, "$w×$h: A's rail is outside A's row")
            assertTrue(north.right < layout.houseCenter(6).x, "$w×$h: B's rail is outside B's row")
            assertTrue(south.width >= 30, "$w×$h: rail too thin")
            assertTrue(southPlaque.width >= 50, "$w×$h: plaque too small to read")
            assertEquals(600f / 258f, southPlaque.height / southPlaque.width, 0.001f, "the plaque keeps its art's proportions")
            for (shape in listOf(south, north, southPlaque, northPlaque)) {
                assertTrue(shape.left >= 0 && shape.right <= w && shape.top >= 0 && shape.bottom <= h, "$w×$h: $shape off the board")
                for (house in 0 until 12) {
                    val c = layout.houseCenter(house)
                    val d = layout.pitSpriteDiameter
                    assertFalse(shape.intersects(BoardLayout.Rect(c.x - d / 2, c.y - d / 2, d, d)), "$w×$h: $shape covers house $house")
                    val wider = BoardLayout.Rect(shape.left - layout.cell * 0.1f, shape.top, shape.width + layout.cell * 0.2f, shape.height)
                    assertFalse(wider.contains(layout.countLabelPoint(house)), "$w×$h: $shape covers the count of house $house")
                }
            }
            assertTrue(south.contains(BoardLayout.Point(south.centerX, southPlaque.centerY)), "$w×$h: plaque off its rail")
        }
    }

    @Test
    fun `a board lying wide has no rails or plaques`() {
        for ((w, h) in listOf(852f to 300f, 1180f to 700f)) {
            val layout = BoardLayout(w, h)
            assertNull(layout.railRect(Player.South), "$w×$h")
            assertNull(layout.plaqueRect(Player.North), "$w×$h")
        }
    }

    @Test
    fun `with North nearest, the board is the same board turned round`() {
        for ((w, h) in iosSizes) {
            val south = BoardLayout(w, h)
            val north = BoardLayout(w, h, bottomSide = Player.North)
            for (house in 0 until 12) {
                assertEquals(south.houseCenter((house + 6) % 12), north.houseCenter(house), "$w×$h house $house")
                assertEquals(south.countLabelPoint((house + 6) % 12), north.countLabelPoint(house))
            }
            for (player in Player.entries) {
                assertEquals(south.storeRect(player.opponent), north.storeRect(player))
                assertEquals(south.storeLabelPoint(player.opponent), north.storeLabelPoint(player))
                assertEquals(south.railRect(player.opponent), north.railRect(player))
                assertEquals(south.plaqueRect(player.opponent), north.plaqueRect(player))
                assertEquals(south.storeSlot(player.opponent, 5), north.storeSlot(player, 5))
            }
        }
        val upright = BoardLayout(440f, 956f, bottomSide = Player.North)
        assertTrue(upright.storeRect(Player.North).centerY > upright.storeRect(Player.South).centerY, "your store at the bottom")
    }

    /** One board worked by hand from `BoardLayout.swift`, so a slip in the port shows as a number. */
    @Test
    fun `an iPhone-sized board has the numbers the Swift layout gives`() {
        val layout = BoardLayout(402f, 780f)
        assertEquals(86.667f, layout.cell, 0.01f)             // min(402 / 3.6, 780 / 9)
        assertEquals(93.889f, layout.pitch, 0.01f)            // (780 − 2 × 108.33) / 6
        assertEquals(39.433f, layout.houseRadius, 0.01f)      // pitch × 0.42
        assertEquals(84.5f, layout.pitSpriteDiameter, 0.01f)  // pitch × 0.9
        assertEquals(92.95f, layout.ringDiameter, 0.01f)
        assertEquals(275.533f, layout.houseCenter(0).x, 0.01f)       // 201 + cell × 0.86
        assertEquals(624.722f, layout.houseCenter(0).y, 0.01f)
        val rail = assertNotNull(layout.railRect(Player.South))
        assertEquals(44.458f, rail.width, 0.01f)              // all the room there is
        assertEquals(353.208f, rail.left, 0.01f)
        val plaque = assertNotNull(layout.plaqueRect(Player.North))
        assertEquals(44.458f, plaque.width, 0.01f)
        assertEquals(103.391f, plaque.height, 0.01f)
    }

    /**
     * The identifiers are the contract with the end-to-end tests (apps/lelu-oware/e2e/helpers/board.ts).
     * Every one that file lists is either in this build or named here as not built yet, so a
     * screen cannot go untested without this list saying so.
     */
    @Test
    fun `the identifiers are the ones the iOS end-to-end tests use`() {
        val helper = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "apps/lelu-oware/e2e/helpers/board.ts") }.first { it.isFile }
        val header = helper.readText().substringBefore("*/")
        val listed = Regex("[a-z]+(?:-[A-Za-z0-9<>]+)+").findAll(header).map { it.value }
            .filter { it.startsWith("btn-") || it.startsWith("house-") || it.startsWith("store-") || it.startsWith("game-over-") || it in setOf("home-title", "turn-indicator") }
            .toSet() + setOf("board", "hint")
        // Not in this build: the computer, the Journey, the lesson, riddles, heritage and settings
        // (docs/ANDROID.md §8, steps 7 and 8).
        val notYet = setOf("btn-play-ai", "btn-journey", "btn-learn", "btn-level", "btn-puzzles", "btn-heritage", "btn-settings")
        val expected = listed - notYet
        assertTrue(expected.size >= 15, "the list was read from board.ts: $expected")
        assertEquals(emptySet(), expected - TestTags.all, "identifiers the iOS tests use that this build lacks")
        assertEquals("house-A1", TestTags.house(0))
        assertEquals("house-B6", TestTags.house(11))
    }
}
