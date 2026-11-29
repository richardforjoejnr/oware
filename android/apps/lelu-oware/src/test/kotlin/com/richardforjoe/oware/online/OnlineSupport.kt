package com.richardforjoe.oware.online

import com.richardforjoe.matchkit.LoopbackTransport
import com.richardforjoe.matchkit.ManualClock
import com.richardforjoe.matchkit.RoomTiming
import com.richardforjoe.matchkit.online.Dial
import com.richardforjoe.matchkit.online.LocalRelay
import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.GameSession
import com.richardforjoe.oware.game.SavedGame
import com.richardforjoe.oware.game.online.MatchLink
import com.richardforjoe.oware.game.online.MemorySecrets
import com.richardforjoe.oware.game.online.OnlineLobby
import com.richardforjoe.oware.game.online.OnlineNetwork
import com.richardforjoe.oware.game.online.OnlinePlay
import com.richardforjoe.oware.game.online.OnlineSaves
import com.richardforjoe.oware.game.online.PlayerIdentity
import com.richardforjoe.oware.game.online.RecentPlayers
import java.io.File
import java.nio.file.Files
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.CoroutineContext
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

/**
 * Runs a test on one thread, where its sessions, lobbies and rooms live too, as the app keeps
 * them on the main thread (and the iOS tests on the main actor).
 */
fun phones(test: suspend CoroutineScope.() -> Unit) = runBlocking { test() }

/** That one thread, without the test's job: something left listening does not keep the test from ending. */
val CoroutineScope.home: CoroutineContext get() = coroutineContext[ContinuationInterceptor]!!

/** Waits for the phones to catch up with each other. The relay's connections run on other threads, so this waits on the clock. */
suspend fun until(what: String, timeoutMs: Long = 30_000, condition: () -> Boolean) {
    val end = System.nanoTime() + timeoutMs * 1_000_000
    while (!condition()) {
        if (System.nanoTime() > end) fail("timed out waiting: $what")
        delay(2)
    }
}

/** Lets messages arrive, for checking that something did not happen. */
suspend fun settle() = delay(80)

fun folder(): File = Files.createTempDirectory("lelu-oware-online").toFile()

/** A session with nothing saved anywhere. */
fun session(onChange: (SavedGame) -> Unit = {}) = GameSession(SavedGame(OwareMatch(rules = RuleSet.abapa)), onChange)

/**
 * Two phones joined directly (no relay), each with its own session: the first made the game and
 * is in charge (South), the second joined (North).
 */
class Pair(
    val host: GameSession,
    val guest: GameSession,
    val hostLink: MatchLink,
    val guestLink: MatchLink,
    val guestTransport: LoopbackTransport,
)

/**
 * `ready`: both players press Ready, as on the Ready to play screen. The timings are nearby
 * play's unless told, as in the iOS tests: a ping every 2 s, reconnecting after 4 s, gone after 15 s.
 */
suspend fun CoroutineScope.pair(
    clock: ManualClock,
    rules: RuleSet = RuleSet.abapa,
    starter: Player = Player.South,
    hostPace: Double = 1.0,
    guestPace: Double = 1.0,
    names: kotlin.Pair<String, String> = "Kofi" to "Ama",
    ready: Boolean = true,
    host: GameSession = session(),
    timing: RoomTiming = RoomTiming.nearby,
): Pair {
    val guest = session()
    val hostTransport = LoopbackTransport()
    val guestTransport = LoopbackTransport()
    val hostLink = MatchLink.hosting(OwareMatch(rules = rules, starter = starter), names.first, hostTransport, home, hostPace, clock, timing)
    val guestLink = MatchLink.joining(names.second, guestTransport, home, guestPace, clock, timing)
    host.startRemote(hostLink)
    guest.startRemote(guestLink)
    hostTransport.connect(guestTransport)
    until("the guest asks to join") { hostLink.joinRequests.size == 1 }
    hostLink.accept(hostLink.joinRequests[0].peer)
    until("both seated") { host.opponentName.isNotEmpty() && guest.opponentName.isNotEmpty() }
    if (ready) {
        hostLink.ready()
        guestLink.ready()
        until("both phones ready") { host.isStarted && guest.isStarted }
    }
    return Pair(host, guest, hostLink, guestLink, guestTransport)
}

/**
 * One phone: what it keeps (a folder and secrets of its own) and the app running on it, with
 * its own session, network and lobby, as in the app.
 */
class Phone(
    private val scope: CoroutineScope,
    val dial: Dial,
    val install: String,
    val clock: ManualClock = ManualClock(),
    val folder: File = folder(),
    val secrets: MemorySecrets = MemorySecrets(),
    private val numbered: Boolean = false,
    val session: GameSession = session(),
) {
    constructor(scope: CoroutineScope, relay: LocalRelay, install: String, numbered: Boolean = false) :
        this(scope, relay.dial, install, numbered = numbered)

    val network = OnlineNetwork(dial, install, scope.home, retryDelays = listOf(0.01, 0.01, 0.02))
    val saves = OnlineSaves(folder, secrets)

    /** With `numbered`, the phone has a player number, and lists the people it plays. */
    val identity: PlayerIdentity? = if (numbered) PlayerIdentity.mine(secrets) else null
    val recent = RecentPlayers(folder)
    val play = OnlinePlay(session, network, scope.home, saves, identity, recent, clock)
    val lobby: OnlineLobby = play.lobby.also { it.onStart = {} }

    /** The houses played, as this phone's room has them. */
    val houses: List<Int>? get() = (session.link ?: lobby.link)?.table?.match?.houses

    init {
        made += this
    }

    /** The app is closed: no goodbye to anyone. What is in its folder and its secrets stays. */
    fun closeApp() {
        network.abandon()
        session.link?.stop()
        lobby.link?.stop()
        network.shutDown()
    }

    /** The app is opened again (through `dial`, or another relay). */
    fun openApp(dial: Dial = this.dial) = Phone(scope, dial, install, clock, folder, secrets, numbered)

    companion object {
        /** The phones of the test now running (`online`). */
        val made = mutableListOf<Phone>()
    }
}

/** Ama starts a game and Kofi joins with her code. */
class Phones(val relay: LocalRelay, val ama: Phone, val kofi: Phone)

/** Nobody has pressed Ready. */
suspend fun CoroutineScope.phonesMet(
    rules: RuleSet = RuleSet.abapa,
    relay: LocalRelay = LocalRelay(),
    ama: Phone = Phone(this, relay, "ama"),
    kofi: Phone = Phone(this, relay, "kofi"),
): Phones {
    ama.lobby.start("Ama", rules)
    until("Ama has a code") { ama.lobby.roomCode != null }
    assertTrue(kofi.lobby.join(ama.lobby.roomCode ?: "", "Kofi"))
    until("Ama sees Kofi") { ama.lobby.phase == OnlineLobby.Phase.Ready && ama.lobby.opponent?.name == "Kofi" }
    until("Kofi is in") { kofi.lobby.opponent?.isConnected == true && kofi.lobby.link?.table != null }
    return Phones(relay, ama, kofi)
}

/** Both pressed Ready: the game is on both boards. */
suspend fun CoroutineScope.phonesPlaying(
    rules: RuleSet = RuleSet.abapa,
    relay: LocalRelay = LocalRelay(),
    ama: Phone = Phone(this, relay, "ama"),
    kofi: Phone = Phone(this, relay, "kofi"),
): Phones {
    val p = phonesMet(rules, relay, ama, kofi)
    p.kofi.lobby.ready()
    p.ama.lobby.ready()
    until("both playing") { p.ama.lobby.phase == OnlineLobby.Phase.Playing && p.kofi.lobby.phase == OnlineLobby.Phase.Playing }
    until("both started") { p.ama.session.isStarted && p.kofi.session.isStarted }
    return p
}

/** One move on `mover`'s phone, seen on both. */
suspend fun play(house: Int, mover: Phone, other: Phone) {
    val count = mover.session.state.moveNumber
    until("it is their turn") { mover.session.humanToMove }
    mover.session.play(house)
    until("move ${count + 1} on both phones: mover at ${mover.session.state.moveNumber}, other at ${other.session.state.moveNumber}") {
        mover.session.state.moveNumber == count + 1 && other.session.state == mover.session.state
    }
}

/** Every phone made in `test` is switched off afterwards, so nothing goes on dialling the relay. */
fun online(test: suspend CoroutineScope.() -> Unit) = phones {
    Phone.made.clear()
    try {
        test()
    } finally {
        Phone.made.toList().forEach { it.closeApp() }
    }
}
