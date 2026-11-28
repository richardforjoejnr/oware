package com.richardforjoe.oware.online

import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.OwareIntent
import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.online.OwareRoomRules
import com.richardforjoe.oware.game.online.OwareTable
import com.richardforjoe.oware.game.online.OwareTableCoder
import com.richardforjoe.oware.game.online.TableIntent
import com.richardforjoe.oware.game.online.TableIntentCoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int

/**
 * The checks of the phone in charge before a game starts: nobody moves until both phones have
 * acknowledged the same opening. The twin of `ReadyHandshakeTests.swift`.
 */
class ReadyHandshakeTest {
    private val rules = OwareRoomRules

    private fun opening(ruleSet: RuleSet = RuleSet.abapa, starter: Player = Player.South) = OwareTable(OwareMatch(rules = ruleSet, starter = starter))

    private fun fingerprint(table: OwareTable) = table.match.state().fingerprint

    private fun play(house: Int) = TableIntent.Game(OwareIntent.Play(house))

    @Test
    fun `nobody moves until both are ready`() {
        var table = opening()
        assertFalse(table.isStarted)
        assertFails { rules.applying(play(2), 0, table) }

        table = rules.applying(TableIntent.Ready(fingerprint(table)), 0, table)
        assertEquals(setOf(Player.South), table.ready)
        assertFails("the other phone is not ready") { rules.applying(play(2), 0, table) }

        table = rules.applying(TableIntent.Ready(fingerprint(table)), 1, table)
        assertTrue(table.isStarted)
        table = rules.applying(play(2), 0, table)
        assertEquals(listOf(2), table.match.houses)
    }

    @Test
    fun `ready in either order starts the game`() {
        var table = opening()
        table = rules.applying(TableIntent.Ready(fingerprint(table)), 1, table)
        assertEquals(setOf(Player.North), table.ready)
        assertFalse(table.isStarted)
        table = rules.applying(TableIntent.Ready(fingerprint(table)), 0, table)
        assertTrue(table.isStarted)
    }

    /**
     * A phone whose engine replays the opening differently (another version of the game) cannot
     * start: both are told rather than playing two different games.
     */
    @Test
    fun `a different opening is caught, not played`() {
        var table = opening(RuleSet.namNam)
        table = rules.applying(TableIntent.Ready(fingerprint(table)), 0, table)
        table = rules.applying(TableIntent.Ready(GameState.initial(rules = RuleSet.abapa).fingerprint), 1, table)
        assertTrue(table.isOutOfStep)
        assertFalse(table.isStarted)
        assertFails { rules.applying(play(2), 0, table) }
    }

    /** Every snapshot says what the position should be, so a phone can check its own replay. */
    @Test
    fun `the phone in charge stamps each position with its fingerprint`() {
        var table = OwareTable.opening(OwareMatch(rules = RuleSet.abapa))
        assertEquals(fingerprint(table), table.stateHash)
        for (seat in 0..1) table = rules.applying(TableIntent.Ready(fingerprint(table)), seat, table)
        table = rules.applying(play(3), 0, table)
        assertEquals(fingerprint(table), table.stateHash)
    }

    /** Both asked for the rematch, so both are there: the new game starts without asking again. */
    @Test
    fun `a rematch starts at once`() {
        var table = opening()
        for (seat in 0..1) table = rules.applying(TableIntent.Ready(fingerprint(table)), seat, table)
        table = rules.applying(TableIntent.Game(OwareIntent.Resign), 1, table)
        table = rules.applying(TableIntent.Game(OwareIntent.Rematch), 0, table)
        table = rules.applying(TableIntent.Game(OwareIntent.Rematch), 1, table)
        assertEquals(2, table.match.game)
        assertTrue(table.isStarted)
        assertEquals(fingerprint(table), table.stateHash)
    }

    /** Readiness only grows: a late snapshot without it never replaces one with it. */
    @Test
    fun `a snapshot with more ready replaces one with less`() {
        val before = opening()
        val after = before.copy(ready = setOf(Player.South))
        assertTrue(rules.shouldReplace(before, after))
        assertFalse(rules.shouldReplace(after, before))
    }

    @Test
    fun `a sowing speed is kept within what a board can show, and both phones sow at the slower`() {
        var table = opening()
        assertNull(table.sharedPace)
        table = rules.applying(TableIntent.Pace(1.6), 0, table)
        table = rules.applying(TableIntent.Pace(0.7), 1, table)
        assertEquals(0.7, table.sharedPace)
        assertEquals(0.1, rules.applying(TableIntent.Pace(0.0), 1, table).paces[Player.North], "never so slow the game stands still")
        assertEquals(100.0, rules.applying(TableIntent.Pace(5_000.0), 1, table).paces[Player.North])
    }
}

/** Rematch, as the phone in charge rules on it, and as it is written. The twin of the first half of `RematchTests.swift`. */
class RematchRulesTest {
    private val rules = OwareRoomRules
    private val rematch = TableIntent.Game(OwareIntent.Rematch)

    /** A finished game (North resigned), both phones ready, nobody has asked for another. */
    private fun finished(): OwareTable =
        rules.applying(TableIntent.Game(OwareIntent.Resign), 1, OwareTable.opening(OwareMatch(rules = RuleSet.abapa)).copy(ready = setOf(Player.South, Player.North)))

    @Test
    fun `Not now clears the request and says who declined`() {
        val asked = rules.applying(rematch, 0, finished())
        assertEquals(setOf(Player.South), asked.rematchAsked)
        val declined = rules.applying(TableIntent.DeclineRematch, 1, asked)
        assertEquals(emptySet(), declined.rematchAsked)
        assertEquals(Player.North, declined.rematchDeclinedBy)
        assertEquals(asked.match, declined.match, "the finished game stays as it was")
        assertEquals(asked.rematchRound + 1, declined.rematchRound)
    }

    @Test
    fun `after Not now either player may ask again`() {
        var table = rules.applying(rematch, 0, finished())
        table = rules.applying(TableIntent.DeclineRematch, 1, table)
        val again = rules.applying(rematch, 0, table)
        assertEquals(setOf(Player.South), again.rematchAsked)
        assertNull(again.rematchDeclinedBy, "a new request is not an old answer")
        assertEquals(setOf(Player.North), rules.applying(rematch, 1, table).rematchAsked)

        val started = rules.applying(rematch, 1, again)
        assertEquals(2, started.match.game, "both asked: the next game")
        assertEquals(emptySet(), started.rematchAsked)
        assertNull(started.rematchDeclinedBy)
    }

    @Test
    fun `Not now means nothing unless the other player asked`() {
        val nobody = finished()
        assertEquals(nobody, rules.applying(TableIntent.DeclineRematch, 1, nobody))
        val mine = rules.applying(rematch, 1, nobody)
        assertEquals(mine, rules.applying(TableIntent.DeclineRematch, 1, mine), "you cannot decline your own request")
    }

    @Test
    fun `a rematch cannot be asked for before the game is over`() {
        val playing = OwareTable.opening(OwareMatch(rules = RuleSet.abapa)).copy(ready = setOf(Player.South, Player.North))
        assertFails { rules.applying(rematch, 0, playing) }
    }

    @Test
    fun `a request lapses for whoever asked`() {
        val asked = rules.applying(rematch, 1, finished())
        val lapsed = assertNotNull(OwareRoomRules.lapsing(asked))
        assertEquals(emptySet(), lapsed.rematchAsked)
        assertEquals(Player.North, lapsed.rematchLapsedFor)
        assertNull(lapsed.rematchDeclinedBy)
        assertEquals(asked.rematchRound + 1, lapsed.rematchRound)
        assertNull(OwareRoomRules.lapsing(finished()), "nothing asked, nothing to lapse")

        val again = rules.applying(rematch, 0, lapsed)
        assertEquals(setOf(Player.South), again.rematchAsked, "either may ask again")
        assertNull(again.rematchLapsedFor)
    }

    /**
     * A phone takes a snapshot only if it carries the game further. A request that was answered
     * or lapsed is further on than the request, though fewer players are asking.
     */
    @Test
    fun `a snapshot with the request ended replaces the request`() {
        val asked = rules.applying(rematch, 0, finished())
        val declined = rules.applying(TableIntent.DeclineRematch, 1, asked)
        assertTrue(rules.shouldReplace(asked, declined))
        assertFalse(rules.shouldReplace(declined, asked), "the request arriving late does not bring it back")
        val again = rules.applying(rematch, 0, declined)
        assertTrue(rules.shouldReplace(declined, again))
        assertFalse(rules.shouldReplace(again, asked), "the same asker, an older request")
    }

    /**
     * A table with nothing declined or lapsed is written exactly as before, so a phone on the
     * build before this one reads it; and a table from that build, without the new keys, is read.
     */
    @Test
    fun `the new values are left out until they mean something`() {
        val asked = rules.applying(rematch, 0, finished())
        val json = OwareTableCoder.encode(asked) as JsonObject
        assertEquals(setOf("match", "rematchAsked", "paces", "ready", "stateHash", "isOutOfStep"), json.keys)
        assertEquals(asked, OwareTableCoder.decode(json))

        val declined = rules.applying(TableIntent.DeclineRematch, 1, asked)
        val written = OwareTableCoder.encode(declined) as JsonObject
        assertEquals(1, (written["rematchDeclinedBy"] as JsonPrimitive).int)
        assertEquals(1, (written["rematchRound"] as JsonPrimitive).int)
        assertEquals(declined, OwareTableCoder.decode(written))
    }

    @Test
    fun `Not now is written as its example`() {
        val json = TableIntentCoder.encode(TableIntent.DeclineRematch)
        assertEquals("""{"type":"declineRematch"}""", json.toString())
        assertEquals(TableIntent.DeclineRematch, TableIntentCoder.decode(json))
    }
}
