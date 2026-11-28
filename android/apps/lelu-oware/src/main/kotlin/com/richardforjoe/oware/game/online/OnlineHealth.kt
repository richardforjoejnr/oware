package com.richardforjoe.oware.game.online

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.richardforjoe.matchkit.MatchKit
import com.richardforjoe.matchkit.RelayEvent
import com.richardforjoe.matchkit.RelayRequest
import com.richardforjoe.matchkit.online.Dial
import com.richardforjoe.matchkit.online.RelayCall
import com.richardforjoe.oware.engine.OwareMatch
import java.net.URI
import java.net.URISyntaxException
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred

/** Where the relay is, and who this phone is to it. The twin of the iOS `OnlineConfig`. */
object OnlineConfig {
    /** The address planned for prod, used when a build carries none it can use. */
    const val PLANNED = "wss://play.leluoware.com"

    /** A WebSocket address with a host, or null. */
    fun address(text: String?): String? {
        val uri = try {
            URI(text?.trim() ?: return null)
        } catch (_: URISyntaxException) {
            return null
        }
        return if (uri.scheme in setOf("ws", "wss") && !uri.host.isNullOrEmpty()) uri.toString() else null
    }

    /** The address in the build, if it is a WebSocket address; otherwise the one planned for prod. */
    fun relay(configured: String?): String = address(configured) ?: PLANNED

    /**
     * A launch option first (`relayURL`, for tests), then the build's own relay: the relay's dev
     * stage in a debug build, prod in the release build friends install (`BuildConfig.RELAY_URL`).
     */
    fun relayURL(launch: String?, build: String?): String = address(launch) ?: relay(build)

    /** What every phone in a game must agree on to play together. */
    val game = RelayRequest.Game(name = "oware", protocolVersion = MatchKit.PROTOCOL_VERSION, formatVersion = OwareMatch.FORMAT_VERSION)

    /**
     * What a friend taps to join. With the app it opens straight into the game; without, a page
     * with the code (docs/lelu-oware/join.html). The same link the iOS app shares.
     */
    fun joinLink(code: String): String = "https://leluoware.com/lelu-oware/join?c=$code"

    /**
     * The words that go with the link in a message. The code is there too, for a friend whose
     * phone opens the link somewhere it cannot open the app.
     */
    fun invitation(code: String): String =
        "Play Oware with me in Lelu Oware. Tap the link to join, or enter the code $code under Play online."

    const val INSTALL_KEY = "onlineInstall"

    /**
     * A random ID made on this phone, sent with `create` and `join` so the relay can limit how
     * many rooms one phone makes. It is not an account and names nobody. Kept with the phone's
     * secrets (docs/ONLINE_PLAY.md §6). If they cannot be written `fallback` keeps it (a plain
     * file in the app's folder), so the phone is still one phone.
     */
    fun installID(secrets: SecretStore, fallback: SecretStore): String {
        secrets.read(INSTALL_KEY)?.let { String(it, Charsets.UTF_8) }?.takeIf { it.isNotEmpty() }?.let { return it }
        val earlier = fallback.read(INSTALL_KEY)?.let { String(it, Charsets.UTF_8) }?.takeIf { it.isNotEmpty() }
        val id = earlier ?: UUID.randomUUID().toString().replace("-", "").lowercase()
        if (secrets.write(id.toByteArray(Charsets.UTF_8), INSTALL_KEY)) {
            fallback.remove(INSTALL_KEY)
        } else {
            fallback.write(id.toByteArray(Charsets.UTF_8), INSTALL_KEY)
        }
        return id
    }
}

/**
 * Whether online play can be used just now: asked of the relay as the app opens and each time
 * it comes to the front (`ping` with the game; shared/vectors/relay-v1). Home greys out Play
 * online when the relay is down or the game is paused there, instead of failing after Invite a
 * friend. The twin of the iOS `OnlineHealth`.
 *
 * @param wait how long the relay has to answer, in seconds.
 * @param now seconds, for the half minute between checks nobody asked for.
 * @param fixed test launches and the demo: never asks, always this.
 */
class OnlineHealth(
    private val dial: Dial,
    private val wait: Double = 6.0,
    private val now: () -> Double = { System.nanoTime() / 1e9 },
    private val fixed: State? = null,
) {
    enum class State {
        /** Not asked yet, or asking for the first time: nothing is held against online play. */
        Unknown,
        Up,

        /** The relay is there and Oware is paused on it (its off switch). */
        Resting,

        /** No answer: the relay is down, or this phone has no internet. */
        Unreachable,
    }

    var state: State by mutableStateOf(fixed ?: State.Unknown)
        private set

    val isDown: Boolean get() = state == State.Resting || state == State.Unreachable

    /** Under Play online on Home while it cannot be used. Tapping the row asks again. */
    val note: String?
        get() = when (state) {
            State.Resting -> "resting just now · tap to check again"
            State.Unreachable -> "can't be reached · tap to try again"
            State.Unknown, State.Up -> null
        }

    private var lastAsked: Double? = null
    private var asking: CompletableDeferred<State>? = null

    /**
     * Asks the relay, unless it was asked in the last half minute (`force`: ask anyway, as when
     * the player taps the greyed-out row). One silence is tried again before it counts as down.
     */
    suspend fun check(force: Boolean = false): State {
        fixed?.let { return it }
        asking?.let { return it.await() }
        val last = lastAsked
        if (!force && last != null && now() - last < INTERVAL) return state
        lastAsked = now()
        val answer = CompletableDeferred<State>()
        asking = answer
        try {
            val request = RelayRequest.Health(OnlineConfig.game.name)
            val heard = RelayCall.ask(request, dial, wait) ?: RelayCall.ask(request, dial, wait)
            state = reading(heard)
        } finally {
            asking = null
            answer.complete(state)
        }
        return state
    }

    companion object {
        /** Between checks nobody asked for (the app coming to the front), in seconds. */
        const val INTERVAL = 30.0

        /** What the relay's answer means. Any answer at all means it is there. */
        fun reading(answer: RelayEvent?): State = when {
            answer == null -> State.Unreachable
            answer is RelayEvent.Health && !answer.open -> State.Resting
            answer is RelayEvent.Refused && answer.reason == RelayEvent.Refusal.Paused -> State.Resting
            else -> State.Up
        }
    }
}
