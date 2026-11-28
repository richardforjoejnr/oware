package com.richardforjoe.oware.online

import com.richardforjoe.matchkit.online.OkHttpRelaySocket
import com.richardforjoe.oware.BuildConfig
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.online.OnlineHealth
import com.richardforjoe.oware.game.online.OnlineLobby
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable

/**
 * Two phones through the real relay's **dev** stage (never prod): the real WebSocket, the real
 * room. It needs the internet and uses the relay, so it runs only when asked for:
 *
 *     LELU_RELAY_LIVE=dev ./gradlew :apps:lelu-oware:testDebugUnitTest --tests '*OnlineLiveTest'
 *
 * The twin of `testTwoPhonesPlayThroughARealRelay` in `OnlinePairTests.swift`.
 */
@EnabledIfEnvironmentVariable(named = "LELU_RELAY_LIVE", matches = "dev")
class OnlineLiveTest {
    @Test
    fun `two phones play through the relay's dev stage`() = online {
        val url = BuildConfig.RELAY_URL_DEV
        assertTrue(url.endsWith("/dev"), "the dev stage, never prod: $url")
        val dial = OkHttpRelaySocket.dial(url)
        assertEquals(OnlineHealth.State.Up, OnlineHealth(dial).check(), "the relay answers")

        val ama = Phone(this, dial, "android-test-ama")
        val kofi = Phone(this, dial, "android-test-kofi")
        ama.lobby.start("Ama", RuleSet.abapa)
        until("the relay makes the game", 20_000) { ama.lobby.roomCode != null || ama.lobby.phase is OnlineLobby.Phase.Refused }
        assertEquals(OnlineLobby.Phase.Waiting, ama.lobby.phase)
        assertTrue(kofi.lobby.join(ama.lobby.roomCode!!, "Kofi"))
        until("Ama sees Kofi", 20_000) { ama.lobby.opponent?.name == "Kofi" }
        until("Kofi is in", 20_000) { kofi.lobby.opponent?.name == "Ama" }
        kofi.lobby.ready()
        ama.lobby.ready()
        until("the game starts", 20_000) { ama.session.isStarted && kofi.session.isStarted }

        ama.session.play(2)
        until("Kofi sees her move", 20_000) { kofi.session.state.moveNumber == 1 }
        until("his turn") { kofi.session.humanToMove }
        kofi.session.play(9)
        until("Ama sees his", 20_000) { ama.session.state.moveNumber == 2 }
        assertEquals(ama.session.state, kofi.session.state)

        kofi.session.resign()
        until("over on both", 20_000) { ama.session.state.isOver && kofi.session.state.isOver }
        assertTrue(ama.session.gameOverTitle!!.startsWith("You win"))
        kofi.session.leaveNearbyGame()
        until("Ama sees he has gone", 20_000) { ama.session.opponentGone }
        ama.session.leaveNearbyGame()
        settle()
    }
}
