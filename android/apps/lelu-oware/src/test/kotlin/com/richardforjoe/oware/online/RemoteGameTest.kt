package com.richardforjoe.oware.online

import com.richardforjoe.matchkit.LoopbackTransport
import com.richardforjoe.matchkit.ManualClock
import com.richardforjoe.matchkit.RoomTiming
import com.richardforjoe.oware.ai.Difficulty
import com.richardforjoe.oware.engine.GameEndReason
import com.richardforjoe.oware.engine.GameOutcome
import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.MoveEvent
import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.AppSettings
import com.richardforjoe.oware.game.GameMode
import com.richardforjoe.oware.game.GameStore
import com.richardforjoe.oware.game.online.MatchLink
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay

/**
 * A game on two phones, each with its own session, joined directly: who moves, what each board
 * shows, and what happens when a phone goes quiet or leaves. The twin of `RemoteGameTests.swift`.
 */
class RemoteGameTest {
    private val clock = ManualClock()

    @Test
    fun `both phones start the same game, each on their own side`() = phones {
        val p = pair(clock, rules = RuleSet.namNam)
        assertEquals(Player.South, p.host.remoteGame?.mySide)
        assertEquals(Player.North, p.guest.remoteGame?.mySide)
        assertEquals(p.host.state, p.guest.state)
        assertEquals(RuleSet.namNam, p.guest.state.rules, "the creator's rules")
        assertTrue(p.host.humanToMove)
        assertFalse(p.guest.humanToMove)
        assertEquals("Kofi's turn", p.guest.turnText)
        assertEquals("Your turn", p.host.turnText)
        assertEquals("vs Ama", p.host.mode.title)
        assertEquals(Player.North, p.host.mode.otherSide, "the other phone's seat")
        assertEquals(Player.South, p.guest.mode.otherSide)
    }

    /**
     * Each phone has its own sowing speed; in a game on two phones both sow at the slower one, so
     * the boards keep in step, and nobody who chose Slow is hurried.
     */
    @Test
    fun `both phones sow at the slower speed`() = phones {
        val p = pair(clock, hostPace = AppSettings.AnimationSpeed.Fast.rawValue, guestPace = AppSettings.AnimationSpeed.Slow.rawValue)
        until("both know both speeds") { p.host.sharedPace == 0.7 && p.guest.sharedPace == 0.7 }

        // A rematch keeps it.
        val q = pair(clock, hostPace = 0.7, guestPace = 1.6)
        until("the creator's Slow wins") { q.host.sharedPace == 0.7 && q.guest.sharedPace == 0.7 }
        q.host.resign()
        until("over") { q.guest.state.isOver }
        q.host.requestRematch()
        q.guest.requestRematch()
        until("rematch") { !q.host.state.isOver && !q.guest.state.isOver }
        assertEquals(0.7, q.guest.sharedPace)

        // Alone, a phone keeps its own speed.
        assertNull(session().sharedPace)
    }

    /** Connected is not started: until both phones have acknowledged the same opening, nobody moves. */
    @Test
    fun `no move before both phones are ready`() = phones {
        val host = session()
        val link = MatchLink.hosting(OwareMatch(rules = RuleSet.abapa), "Kofi", LoopbackTransport(), home, clock = clock)
        host.startRemote(link)
        assertFalse(host.isStarted)
        assertFalse(host.humanToMove, "nobody to play with yet")
        host.play(2)
        settle()
        assertEquals(0, host.state.moveNumber)
        assertEquals("Waiting for the other player…", host.turnText)
    }

    /** Being seated is not enough: the game starts only once both players have pressed Ready. */
    @Test
    fun `neither phone starts until both press Ready`() = phones {
        val p = pair(clock, ready = false)
        settle()
        assertFalse(p.host.isStarted)
        p.hostLink.ready()
        settle()
        assertFalse(p.host.isStarted, "the guest has not pressed Ready")
        assertFalse(p.guest.isStarted)
        p.guestLink.ready()
        until("both start") { p.host.isStarted && p.guest.isStarted }
        assertTrue(p.host.humanToMove)
    }

    @Test
    fun `the joining player may press Ready first`() = phones {
        val p = pair(clock, ready = false)
        p.guestLink.ready()
        until("the creator's phone has it") { p.hostLink.table?.ready == setOf(Player.North) }
        assertFalse(p.guest.isStarted)
        p.hostLink.ready()
        until("both start") { p.host.isStarted && p.guest.isStarted }
    }

    /** Two players often keep the default name: add the side's colour, the same on both phones. */
    @Test
    fun `two players with the same name are told apart by colour`() = phones {
        val p = pair(clock, names = "Oware Player" to "Oware Player")
        assertEquals("Oware Player · red", p.host.opponentName)
        assertEquals("Oware Player · gold", p.guest.opponentName)
    }

    /** Leaving on purpose is not a lost connection: no "reconnecting", the computer is offered at once. */
    @Test
    fun `leaving is told apart from a lost phone`() = phones {
        val p = pair(clock)
        p.host.play(2)
        until("guest sees the move") { p.guest.state.moveNumber == 1 }
        p.guest.leaveNearbyGame()
        until("the creator hears Ama left") { p.host.opponentLeft }
        assertFalse(p.host.isReconnecting)
        assertTrue(p.host.offersComputer)
    }

    @Test
    fun `the creator moves and the other board matches`() = phones {
        val p = pair(clock)
        p.host.play(2)
        until("guest sees the move") { p.guest.state.moveNumber == 1 }
        assertEquals(p.host.state, p.guest.state)
        assertTrue(p.guest.humanToMove)
        assertEquals("Your turn", p.guest.turnText)
        assertEquals("Ama's turn", p.host.turnText)
    }

    @Test
    fun `the joining player moves and the creator's board matches`() = phones {
        val p = pair(clock)
        p.host.play(2)
        until("guest's turn") { p.guest.humanToMove }
        p.guest.play(8)
        until("the creator sees the move") { p.host.state.moveNumber == 2 }
        until("guest sees its own move once the creator's phone agrees") { p.guest.state.moveNumber == 2 }
        assertEquals(p.host.state, p.guest.state)
    }

    /**
     * The joining phone sows its own move the moment it is tapped. Online the answer takes a
     * moment to come back; waiting for it made that phone feel slow.
     */
    @Test
    fun `the joining player's own move is sown at once, not when the answer comes`() = phones {
        val p = pair(clock)
        p.host.play(2)
        until("guest's turn") { p.guest.humanToMove }
        p.guestTransport.isQuiet = true   // nothing reaches the creator's phone, and nothing comes back
        assertNotNull(p.guest.play(8), "sown here and now")
        assertEquals(2, p.guest.state.moveNumber)
        assertFalse(p.guest.humanToMove, "one move, then the other player's turn")
        settle()
        assertEquals(1, p.host.state.moveNumber, "the creator's phone has not heard yet")
    }

    @Test
    fun `the answer to a move already sown changes nothing`() = phones {
        val p = pair(clock)
        p.host.play(2)
        until("guest's turn") { p.guest.humanToMove }
        p.guest.play(8)
        until("the creator sees the move") { p.host.state.moveNumber == 2 }
        settle()
        assertEquals(p.host.state, p.guest.state)
        assertEquals(2, p.guest.state.moveNumber, "sown once, not again when the creator's copy arrives")
        p.host.play(3)
        until("and play goes on") { p.guest.state.moveNumber == 3 }
        assertEquals(p.host.state, p.guest.state)
    }

    /**
     * The move never reached the phone in charge (the connection died as it was sent): the board
     * goes back to the game as that phone has it, and the player can move again.
     */
    @Test
    fun `a move the phone in charge never got is taken back`() = phones {
        val p = pair(clock)
        p.guest.unansweredMoveWaitMs = 150
        p.host.play(2)
        until("guest's turn") { p.guest.humanToMove }
        val before = p.guest.state
        p.guestTransport.isQuiet = true
        p.guest.play(8)
        assertEquals(2, p.guest.state.moveNumber)
        until("taken back") { p.guest.state.moveNumber == 1 }
        assertEquals(before, p.guest.state)
        assertTrue(p.guest.humanToMove)

        p.guestTransport.isQuiet = false
        p.guest.play(8)
        until("this time it arrives") { p.host.state.moveNumber == 2 }
        settle()
        assertEquals(p.host.state, p.guest.state)
    }

    /**
     * The connection broke as the move was sent, and came back. The phone in charge never had
     * the move, so it is sent again by itself: the player does not have to notice and tap twice.
     */
    @Test
    fun `a move lost with the connection is sent again when it returns`() = phones {
        val p = pair(clock)
        p.host.play(2)
        until("guest's turn") { p.guest.humanToMove }
        p.guestTransport.isQuiet = true
        p.guest.play(8)
        assertEquals(2, p.guest.state.moveNumber)
        clock.advance(5.0)
        p.guestLink.tick()
        p.hostLink.tick()
        assertTrue(p.guest.isReconnecting)

        p.guestTransport.isQuiet = false
        p.guestLink.tick()
        p.hostLink.tick()
        until("the move arrives after all") { p.host.state.moveNumber == 2 }
        settle()
        assertEquals(p.host.state, p.guest.state)
        assertEquals(2, p.guest.state.moveNumber, "sown once, never taken back")
    }

    @Test
    fun `North can start`() = phones {
        val p = pair(clock, starter = Player.North)
        assertFalse(p.host.humanToMove)
        assertTrue(p.guest.humanToMove)
        p.guest.play(6)
        until("the creator sees the move") { p.host.state.moveNumber == 1 }
        assertTrue(p.host.humanToMove)
    }

    @Test
    fun `you cannot move on the other player's turn`() = phones {
        val p = pair(clock)
        p.guest.play(8)
        settle()
        assertEquals(0, p.host.state.moveNumber)
        p.host.play(2)
        until("guest sees the move") { p.guest.state.moveNumber == 1 }
        p.host.play(3)   // not the creator's turn any more
        settle()
        assertEquals(1, p.host.state.moveNumber)
        assertEquals(1, p.guest.state.moveNumber)
    }

    @Test
    fun `a house that cannot be played is refused in the same words as on one phone`() = phones {
        val p = pair(clock)
        assertNull(p.host.play(7))
        assertEquals("Not your house", p.host.message)
        settle()
        assertEquals(0, p.guest.state.moveNumber)
    }

    @Test
    fun `there is no undo and no hint, and resigning is allowed`() = phones {
        val p = pair(clock)
        p.host.play(2)
        until("guest's turn") { p.guest.humanToMove }
        for (session in listOf(p.host, p.guest)) {
            assertFalse(session.canUndo)
            assertFalse(session.canHint)
            assertNull(session.hintThinking())
            assertTrue(session.canEndGame, "resigning is allowed")
        }
        p.guest.undo()
        p.guest.playAgain()
        settle()
        assertEquals(1, p.host.state.moveNumber)
        assertEquals(1, p.guest.state.moveNumber)
    }

    @Test
    fun `resigning ends it on both phones`() = phones {
        val p = pair(clock)
        p.host.play(2)
        until("guest sees the move") { p.guest.state.moveNumber == 1 }
        p.guest.resign()
        until("both over") { p.host.state.isOver && p.guest.state.isOver }
        assertEquals(GameOutcome.Win(Player.South, GameEndReason.Agreement), p.host.state.outcome)
        assertEquals(GameOutcome.Win(Player.South, GameEndReason.Agreement), p.guest.state.outcome)
        assertEquals("You win — by agreement", p.host.turnText)
        assertEquals("You lose — by agreement", p.guest.gameOverTitle)
        assertFalse(p.host.canEndGame)
    }

    @Test
    fun `a rematch needs both, and the starter swaps`() = phones {
        val p = pair(clock)
        p.host.resign()
        until("both over") { p.host.state.isOver && p.guest.state.isOver }

        p.host.requestRematch()
        until("guest hears the creator wants another") { p.guest.rematchAsked == setOf(Player.South) }
        settle()
        assertTrue(p.host.state.isOver && p.guest.state.isOver, "one player asking is not enough")

        p.guest.requestRematch()
        until("a new game on both") { !p.host.state.isOver && !p.guest.state.isOver }
        assertEquals(p.host.state, p.guest.state)
        assertEquals(0, p.host.state.moveNumber)
        assertEquals(Player.North, p.host.state.sideToMove, "the other player starts the rematch")
        assertTrue(p.guest.humanToMove)
        assertEquals(emptySet(), p.guest.rematchAsked)
    }

    /** Fifteen seconds without the other phone (nearby's timing) and the computer is offered. */
    @Test
    fun `a player gone fifteen seconds can be replaced by the computer`() = phones {
        val store = GameStore(folder())
        val p = pair(clock, host = session(store::save))
        p.host.play(2)
        until("guest sees the move") { p.guest.state.moveNumber == 1 }
        p.guestTransport.isQuiet = true   // the guest walks out of range

        clock.advance(5.0)
        p.hostLink.tick()
        assertTrue(p.host.isReconnecting)
        assertFalse(p.host.offersComputer, "not yet: they may come back")
        assertNull(store.load(), "a game on two phones is not kept as an ordinary game")

        clock.advance(9.0)
        p.hostLink.tick()
        assertFalse(p.host.offersComputer, "14 s: still time")

        clock.advance(2.0)
        p.hostLink.tick()
        assertTrue(p.host.offersComputer)
        assertFalse(p.host.canKeepWaiting, "nearby the seat is not kept")

        val position = p.host.state
        p.host.finishAgainstComputer(Difficulty.Beginner)
        assertEquals(position, p.host.state, "the game carries on from where it was")
        assertEquals(GameMode.VersusAI(Difficulty.Beginner, humanPlays = Player.South), p.host.mode)
        assertFalse(p.host.offersComputer)
        assertNull(p.host.remoteGame)
        assertNull(p.host.link)
        assertEquals(p.host.saved, store.load(), "kept from here on, as any game against the computer")

        assertTrue(p.host.computerToMove, "the computer moves for Ama")
        val move = assertNotNull(p.host.computerThinking(timeBudgetMs = null)).invoke()
        assertNotNull(p.host.playComputer(assertNotNull(move)))
        assertEquals(2, p.host.state.moveNumber)
        assertTrue(p.host.canUndo, "an ordinary game again")
    }

    /** While the other phone is reconnecting, the board takes no move: it would be lost. */
    @Test
    fun `no move while reconnecting`() = phones {
        val p = pair(clock)
        p.guestTransport.isQuiet = true
        clock.advance(5.0)
        p.hostLink.tick()
        assertTrue(p.host.isReconnecting)
        assertFalse(p.host.humanToMove)
        p.host.play(2)
        settle()
        assertEquals(0, p.host.state.moveNumber)
        p.guestTransport.isQuiet = false
        p.guestLink.tick()
        until("back") { !p.host.isReconnecting }
        assertTrue(p.host.humanToMove)
    }

    @Test
    fun `the joining player can finish against the computer too`() = phones {
        val p = pair(clock)
        p.guestTransport.isQuiet = true
        clock.advance(16.0)
        p.guestLink.tick()
        assertTrue(p.guest.offersComputer)
        p.guest.finishAgainstComputer(Difficulty.Beginner)
        assertEquals(GameMode.VersusAI(Difficulty.Beginner, humanPlays = Player.North), p.guest.mode)
        assertTrue(p.guest.computerToMove, "the computer opens as South")
    }

    /**
     * Every rule of the game is the engine's, on both phones, whoever moves: a whole game on two
     * phones ends in the same positions as the same moves played on one. Nam-Nam is the one that
     * shows a slip at once: a last seed in a house with seeds is scooped up and sown on.
     */
    @Test
    fun `a two-phone game follows the same rules as a game on one phone`() = phones {
        for (rules in listOf(RuleSet.namNam, RuleSet.abapa)) {
            val p = pair(clock, rules = rules)
            var alone = GameState.initial(rules = rules)
            val random = Random(11)
            var plies = 0
            var relays = 0
            while (!alone.isOver && plies < 120) {
                val mover = if (alone.sideToMove == Player.South) p.host else p.guest
                until("${rules.variant} move ${plies + 1}: the mover's turn") { mover.humanToMove }
                assertEquals(alone, mover.state, "${rules.variant} before move ${plies + 1}")
                val legal = alone.legalMoves()
                val result = alone.applying(legal[random.nextInt(legal.size)])
                relays += result.events.count { it is MoveEvent.Relay }
                alone = result.state
                mover.play(result.move.absoluteIndex)
                plies += 1
                until("${rules.variant} move $plies on both phones") { p.host.state == alone && p.guest.state == alone }
            }
            if (rules.variant == RuleSet.Variant.NamNam) assertTrue(relays > 10, "the game had relay sowing in it")
            assertEquals(rules, p.host.state.rules)
            assertEquals(rules, p.guest.state.rules)
        }
    }

    @Test
    fun `both phones always show the same position, to the end of the game`() = phones {
        val p = pair(clock)
        val random = Random(3)
        var plies = 0
        while (!p.host.state.isOver && plies < 400) {
            until("someone can move") { p.host.humanToMove || p.guest.humanToMove }
            val mover = if (p.host.humanToMove) p.host else p.guest
            val legal = mover.state.legalMoves()
            if (legal.isEmpty()) break
            mover.play(legal[random.nextInt(legal.size)].absoluteIndex)
            plies += 1
            until("both show move $plies") {
                (p.host.match.houses.size == plies && p.guest.match.houses.size == plies && !p.guest.isBehind) || (p.host.state.isOver && p.guest.state.isOver)
            }
            assertEquals(p.host.state, p.guest.state, "after move $plies")
        }
        assertTrue(p.host.state.isOver || plies == 400)
        assertEquals(p.host.state.outcome, p.guest.state.outcome)
        assertEquals(p.host.gameOverScore, p.guest.gameOverScore)
    }

    /**
     * Android: a screen showing the game sows one move at a time and says when the board has
     * caught up; nothing is skipped, and nobody moves while moves are still to be shown.
     */
    @Test
    fun `with a board keeping pace, moves that arrive together are shown one at a time`() = phones {
        val p = pair(clock)
        p.guest.boardKeepsPace = true
        p.host.play(2)
        until("the move has arrived") { p.guest.isBehind }
        assertEquals(0, p.guest.state.moveNumber, "not shown until the board asks")
        assertFalse(p.guest.humanToMove)
        assertTrue(p.guest.showNext())
        assertEquals(1, p.guest.state.moveNumber)
        assertEquals(p.guest.state, p.guest.lastResult?.state, "with the sowing, for the board to show")
        assertFalse(p.guest.showNext(), "up to date")
        assertTrue(p.guest.humanToMove)

        p.guest.play(8)
        assertTrue(p.guest.isBehind, "its own move waits for the board too")
        p.guest.showNext()
        until("the creator sees it") { p.host.state.moveNumber == 2 }
        p.host.play(3)
        until("arrived") { p.guest.isBehind }
        // The screen goes away (Home): the board takes everything at once.
        p.guest.boardKeepsPace = false
        assertEquals(p.host.state, p.guest.state)
    }
}

/**
 * Rematch on two phones: asked, answered, declined, lapsed. The twin of the second half of
 * `RematchTests.swift`.
 */
class RematchTest {
    private val clock = ManualClock()

    /** Time goes by with both phones there, each pinging the other as their heartbeats do. */
    private suspend fun pass(seconds: Double, p: Pair) {
        var left = seconds
        while (left > 0) {
            val step = minOf(left, 3.0)
            clock.advance(step)
            left -= step
            p.guestLink.tick()
            delay(3)
            p.hostLink.tick()
            delay(3)
        }
    }

    /** Kofi (in charge, South) and Ama, their game just finished: Kofi resigned. */
    private suspend fun CoroutineScope.afterAGame(): Pair {
        val p = pair(clock)
        p.host.resign()
        until("both over") { p.host.state.isOver && p.guest.state.isOver }
        return p
    }

    @Test
    fun `the other player sees who asked and can answer`() = phones {
        val p = afterAGame()
        assertFalse(p.guest.canAnswerRematch, "nobody has asked")
        assertNull(p.guest.rematchRequest)
        p.host.requestRematch()
        until("Ama sees the request") { p.guest.canAnswerRematch }
        assertEquals("Kofi wants a rematch", p.guest.rematchRequest)
        assertFalse(p.host.canAnswerRematch, "it is Kofi's own request")
        assertNull(p.host.rematchRequest)
    }

    @Test
    fun `Not now tells the asker in plain words, and they may ask again`() = phones {
        val p = afterAGame()
        p.host.requestRematch()
        until("Ama sees the request") { p.guest.canAnswerRematch }
        p.guest.declineRematch()
        until("Kofi is told") { p.host.rematchNote == "Ama said not now" }
        assertEquals(emptySet(), p.host.rematchAsked, "the request is cleared")
        assertTrue(p.host.canAskRematch, "and may be made again")
        until("cleared on Ama's phone too") { p.guest.rematchAsked.isEmpty() }
        assertFalse(p.guest.canAnswerRematch)
        assertNull(p.guest.rematchNote, "the one who said it needs no telling")
        assertTrue(p.host.state.isOver && p.guest.state.isOver)

        p.host.requestRematch()
        until("asked again") { p.guest.canAnswerRematch }
        assertNull(p.host.rematchNote, "the old answer goes when a new request is made")
        p.guest.requestRematch()
        until("a new game") { !p.host.state.isOver && !p.guest.state.isOver }
    }

    @Test
    fun `the joining player's request can be declined by the phone in charge`() = phones {
        val p = afterAGame()
        p.guest.requestRematch()
        until("Kofi sees the request") { p.host.canAnswerRematch }
        p.host.declineRematch()
        until("Ama is told") { p.guest.rematchNote == "Kofi said not now" }
        assertTrue(p.guest.canAskRematch)
    }

    @Test
    fun `a request nobody answers lapses after a minute`() = phones {
        val p = afterAGame()
        p.guest.requestRematch()
        until("Kofi sees the request") { p.host.canAnswerRematch }

        pass(59.0, p)
        settle()
        assertEquals(setOf(Player.North), p.guest.rematchAsked, "59 s: still asking")
        assertFalse(p.host.isReconnecting || p.guest.isReconnecting, "both are there all along")

        pass(1.0, p)
        until("the request lapses on Ama's phone") { p.guest.rematchAsked.isEmpty() }
        assertEquals("Kofi did not answer. You can ask again.", p.guest.rematchNote)
        assertTrue(p.guest.canAskRematch)
        assertFalse(p.host.canAnswerRematch, "nothing left to answer")
        assertNull(p.host.rematchNote)
        assertTrue(p.host.canAskRematch, "either may ask again")

        p.host.requestRematch()
        until("Ama sees his") { p.guest.canAnswerRematch }
        assertNull(p.guest.rematchNote)
    }

    @Test
    fun `the minute starts again with each request`() = phones {
        val p = afterAGame()
        p.host.requestRematch()
        until("asked") { p.guest.canAnswerRematch }
        pass(40.0, p)
        p.guest.declineRematch()
        // On both phones, so that Ama's phone is not still showing the first request when the
        // second is waited for below (asking is sent in the background, and the clock must not be
        // moved on before the phone in charge has taken the request and started its minute).
        until("declined") { p.host.rematchNote != null && !p.guest.canAnswerRematch }
        p.host.requestRematch()
        until("asked again") { p.host.rematchAsked == setOf(Player.South) && p.host.rematchNote == null && p.guest.canAnswerRematch }
        pass(40.0, p)
        settle()
        assertEquals(setOf(Player.South), p.host.rematchAsked, "40 s into the second request, not 80 s into the first")
        pass(20.0, p)
        until("lapsed") { p.host.rematchNote == "Ama did not answer. You can ask again." }
    }

    @Test
    fun `a rematch both agreed to is not lapsed later`() = phones {
        val p = afterAGame()
        p.host.requestRematch()
        until("asked") { p.guest.canAnswerRematch }
        p.guest.requestRematch()
        until("a new game") { !p.host.state.isOver && !p.guest.state.isOver }
        pass(61.0, p)
        settle()
        assertNull(p.host.rematchNote)
        assertFalse(p.host.state.isOver)
    }

    /** No rematch with someone who is not there: gone for good, or reconnecting. */
    @Test
    fun `rematch is not offered while the other player is away`() = phones {
        val p = afterAGame()
        assertTrue(p.host.canAskRematch)
        p.guestTransport.isQuiet = true
        clock.advance(5.0)
        p.hostLink.tick()
        assertTrue(p.host.isReconnecting)
        assertFalse(p.host.canAskRematch, "reconnecting")
        clock.advance(11.0)
        p.hostLink.tick()
        assertTrue(p.host.opponentGone)
        assertFalse(p.host.offersComputer, "the game is over: nothing to carry on")
        assertFalse(p.host.canAskRematch, "gone")
        assertFalse(p.host.canAnswerRematch)
    }

    @Test
    fun `a request is not answered once the asker has left`() = phones {
        val p = afterAGame()
        p.host.requestRematch()
        until("asked") { p.guest.canAnswerRematch }
        p.host.leaveNearbyGame()
        until("Ama is told he left") { p.guest.opponentLeft }
        assertFalse(p.guest.canAnswerRematch)
        assertFalse(p.guest.canAskRematch)
        assertNull(p.guest.rematchRequest)
    }
}

/** The room's timings online, as the plan decided them (docs/ONLINE_PLAY.md §5, Connections). */
class OnlineTimingTest {
    @Test
    fun `online a ping goes every 10 s, reconnecting shows after 25 s, and the player is asked after 90 s with the seat kept`() {
        assertEquals(RoomTiming(heartbeatInterval = 10.0, quietAfter = 25.0, lostAfter = 90.0, keepsSeats = true), RoomTiming.online)
        assertEquals(60.0, MatchLink.REMATCH_WAIT)
    }
}
