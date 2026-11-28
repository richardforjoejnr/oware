package com.richardforjoe.oware

import com.richardforjoe.oware.board.BoardLayout
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.ui.TestTags
import java.io.File
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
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
                val label = layout.labelCenter(house)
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
