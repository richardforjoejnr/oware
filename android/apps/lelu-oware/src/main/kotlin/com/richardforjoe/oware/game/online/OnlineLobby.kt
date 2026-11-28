package com.richardforjoe.oware.game.online

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.richardforjoe.matchkit.MatchKit
import com.richardforjoe.matchkit.Refusal
import com.richardforjoe.matchkit.RelayEvent
import com.richardforjoe.matchkit.RoomClock
import com.richardforjoe.matchkit.RoomCode
import com.richardforjoe.matchkit.RoomEvent
import com.richardforjoe.matchkit.RoomTiming
import com.richardforjoe.matchkit.SystemClock
import com.richardforjoe.matchkit.online.OnlineTransport
import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.AppSettings
import com.richardforjoe.oware.game.GameSession
import java.io.File
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.launch

/**
 * Play online (docs/ONLINE_PLAY.md): start a game and get its code, or join one by its code;
 * then Ready to play on both phones, and the room goes to the `GameSession`. Lives as long as
 * the app.
 *
 * The twin of the iOS `NearbyLobby` with `kind == .online`: the same phases, the same Ready
 * handshake and the same words. What is only for nearby play (games found nearby, Wi-Fi and
 * Local Network) is not here: Android has no nearby play.
 *
 * It lives on the one-at-a-time dispatcher in `context` (the main thread in the app).
 */
class OnlineLobby(
    val session: GameSession,
    val network: OnlineNetwork,
    private val context: CoroutineContext,
    private val clock: RoomClock = SystemClock(),
) {
    sealed interface Phase {
        /** Invite a friend, and Join with code. */
        data object Lobby : Phase

        /** Your game has its room: waiting for your friend to join. */
        data object Waiting : Phase

        /** Ready to play: both players on the screen; the game starts when both press Ready. */
        data object Ready : Phase

        /** The game went away, or the creator said not now, or the versions differ. */
        data class Refused(val reason: String) : Phase
        data object Playing : Phase
    }

    /** The other player on the Ready screen. */
    data class Opponent(
        val name: String,
        /** Seated in the game (the creator sees someone asking as here already). */
        val isConnected: Boolean,
        val isReady: Boolean,
    )

    /** The code to give a friend, once the relay has made the room. */
    var roomCode: String? by mutableStateOf(null)
        private set
    var phase: Phase by mutableStateOf(Phase.Lobby)
        private set
    var link: MatchLink? by mutableStateOf(null)
        private set

    /** Ready to play: the other player, and what this game is ("Abapa · You start"). */
    var opponent: Opponent? by mutableStateOf(null)
        private set
    var gameNote: String by mutableStateOf("")
        private set
    var iAmReady: Boolean by mutableStateOf(false)
        private set

    /** Called once both are ready and the game is on the session. */
    var onStart: (() -> Unit)? = null

    /** This phone's player number, told to the other phone in a game. */
    var myPlayer: String? = null

    /** A game with this player has started (their player number and name). */
    var onMet: ((player: String, name: String) -> Unit)? = null

    /** Called once with the code of the game being started. */
    private var onRoomCode: ((String) -> Unit)? = null

    val isDemo: Boolean get() = network.isDemo
    val isCreator: Boolean get() = link?.isHost ?: false

    /** Only the creator turns someone away, and only before saying Ready. */
    val canSayNotNow: Boolean get() = isCreator && phase == Phase.Ready && opponent != null && !iAmReady

    /**
     * Either player, in either order: the creator once someone is there, the joining player at
     * once (sent as soon as the creator's phone has let them in, which it does when they ask, so
     * each phone sees the other's Ready).
     */
    val canPressReady: Boolean get() = phase == Phase.Ready && !iAmReady && link != null && (!isCreator || opponent != null)

    private val timing = RoomTiming.online
    private val via = RemoteGame.Via.Online

    /**
     * Hear the room's code, and whatever stops this phone getting into a room. Once in a game,
     * hear if the relay no longer has it.
     */
    private fun watchRoom() {
        network.watchRoom(code = { code ->
            roomCode = code
            val tell = onRoomCode
            onRoomCode = null
            tell?.invoke(code)
        }, problem = ::fail)
        network.watchSeat { reason ->
            if (phase == Phase.Playing && OnlinePlay.rejoinRefused(reason).ended) session.onlineGameEnded()
        }
    }

    /** The link saves this phone's place at the relay with the game. */
    private fun keepsSeat(link: MatchLink) {
        link.relaySeat = { network.roomSeat }
        link.room.player = myPlayer
        link.room.onPlayer = { _, _ -> met(link) }
    }

    /**
     * The other player goes on the Recent players list once a game with them has started and
     * their phone has said who it is, whichever comes second.
     */
    private fun met(link: MatchLink) {
        if (link.table?.isStarted != true) return
        val them = link.opponentPlayer ?: return
        onMet?.invoke(them.first, them.second)
    }

    /** Going back to a saved game, not yet let in by the relay. */
    private var isResuming = false

    /**
     * Back into the game saved before the app was closed, in the same seat. `opened` once the
     * relay has let this phone in and the game is on the session; `refused` if it will not.
     */
    fun resume(
        save: OnlineSave, pace: Double = AppSettings.AnimationSpeed.Normal.rawValue,
        opened: () -> Unit, refused: (RelayEvent.Refusal) -> Unit,
    ): Boolean {
        reset()
        val link = MatchLink.resuming(save, network.resume(save), context, pace, clock, timing)
        keepsSeat(link)
        this.link = link
        isResuming = true
        network.watchRoom(code = { code ->
            if (isResuming && this.link === link) {
                roomCode = code
                isResuming = false
                link.startHeartbeat()
                begin(link)
                opened()
            }
        }, problem = {})
        network.watchSeat { reason ->
            if (this.link === link) {
                if (isResuming) {
                    reset()
                    refused(reason)
                } else if (phase == Phase.Playing && OnlinePlay.rejoinRefused(reason).ended) {
                    session.onlineGameEnded()
                }
            }
        }
        return true
    }

    /** No game after all: say why, with Back. */
    private fun fail(reason: String) {
        if (phase == Phase.Playing) return
        link?.stop()
        link = null
        opponent = null
        iAmReady = false
        network.shutDown()
        phase = Phase.Refused(reason)
    }

    /** Opening the Play online screen. */
    fun prepare() = reset()

    /**
     * Invite a friend: whoever starts the game moves first. `pace`: this phone's sowing speed;
     * both phones sow at the slower of the two. `whenCoded`: called once, with the code, when
     * the relay has made the game.
     */
    fun start(name: String, rules: RuleSet, pace: Double = AppSettings.AnimationSpeed.Normal.rawValue, whenCoded: ((String) -> Unit)? = null) {
        reset()
        onRoomCode = whenCoded
        val match = OwareMatch(rules = rules, starter = Player.South)
        watchRoom()
        val link = MatchLink.hosting(match, name, network.host(), context, pace, clock, timing)
        keepsSeat(link)
        link.onEvent = ::handle
        this.link = link
        gameNote = "${rulesName(rules)} · You start"
        phase = Phase.Waiting
    }

    /**
     * Join the game with this code, as typed, or pasted as a whole invitation link or message.
     * False if there is no code in it.
     */
    fun join(code: String, name: String, pace: Double = AppSettings.AnimationSpeed.Normal.rawValue): Boolean {
        val found = RoomCode.fromPasted(code) ?: return false
        reset()
        watchRoom()
        val link = MatchLink.joining(name, network.connect(found), context, pace, clock, timing)
        keepsSeat(link)
        link.onEvent = ::handle
        this.link = link
        // Who made the game and its rules are not known until their phone answers.
        opponent = Opponent(FRIEND, isConnected = false, isReady = false)
        gameNote = ""
        iAmReady = false
        phase = Phase.Ready
        return true
    }

    /**
     * The Ready button, on either phone first, shown on both. A joining player not let in yet
     * says it once seated. The game starts when the creator's phone has both.
     */
    suspend fun ready() {
        val link = link ?: return
        if (!canPressReady) return
        iAmReady = true
        if (link.table != null && link.room.mySeat != null) link.ready()
        refresh()
    }

    /** The creator: not this player. The game keeps its code for someone else. */
    suspend fun notNow() {
        val link = link ?: return
        if (!canSayNotNow) return
        opponent = null
        iAmReady = false
        phase = Phase.Waiting
        link.sendAway()
    }

    /** Cancel: take your game down, or leave the one you were joining. */
    fun cancel() = reset()

    private fun reset() {
        if (isResuming) {
            // Not let back in yet: stop trying, but the seat in the saved game stays this phone's.
            isResuming = false
            network.abandon()
            link?.stop()
            link = null
        }
        network.shutDown()
        val leaving = link
        if (phase != Phase.Playing && leaving != null) leaving.scope.launch { leaving.leave() }
        link = null
        opponent = null
        iAmReady = false
        onRoomCode = null
        roomCode = null
        phase = Phase.Lobby
    }

    private fun handle(event: RoomEvent<OwareTable>) {
        val link = link ?: return
        when (event) {
            is RoomEvent.JoinRequest -> {
                if (opponent != null || phase != Phase.Waiting) return
                // Let them in at once: their Ready then reaches this phone whenever they press it.
                // Not now still sends them away until the game starts.
                opponent = Opponent(event.name, isConnected = true, isReady = false)
                phase = Phase.Ready
                link.scope.launch { link.accept(event.peer) }
            }
            is RoomEvent.Seated -> link.startHeartbeat()
            is RoomEvent.Refused -> {
                link.stop()
                this.link = null
                opponent = null
                phase = Phase.Refused(explain(event.refusal))
                return
            }
            is RoomEvent.Left, is RoomEvent.SeatLost -> if (phase == Phase.Ready) {
                if (link.isHost) {
                    // The joining player went before the game: wait for someone else.
                    opponent = null
                    iAmReady = false
                    phase = Phase.Waiting
                    link.scope.launch { link.startOver() }
                    return
                }
                val name = opponent?.name ?: OTHER_PLAYER
                link.scope.launch { link.leave() }
                this.link = null
                opponent = null
                phase = Phase.Refused("$name has gone.")
                return
            }
            else -> Unit
        }
        refresh()
    }

    /** The Ready screen from the table; once both are ready, the game. */
    private fun refresh() {
        val link = link ?: return
        if (phase != Phase.Ready) return
        val table = link.table ?: return
        val them = opponent ?: return
        if (link.room.mySeat == null) return
        val theirs = if (link.isHost) Player.North else Player.South
        var name = them.name
        if (!link.isHost) {
            // Joined by code: only now is it known whose game this is, and its rules.
            link.opponentName?.let { name = it }
            gameNote = "${rulesName(table.match.rules)} · " + startNote(creatorStarts = table.match.starter == Player.South, creatorName = name)
        }
        opponent = Opponent(name, isConnected = if (link.isHost) link.room.seats[1] != null else true, isReady = theirs in table.ready)
        iAmReady = iAmReady || link.iAmReady
        // Pressed before the creator let this phone in: say it now.
        if (iAmReady && !link.iAmReady) link.scope.launch { link.ready() }
        if (table.isStarted) begin(link)
    }

    private fun begin(link: MatchLink) {
        phase = Phase.Playing
        session.startRemote(link, via)
        met(link)
        onStart?.invoke()
    }

    /**
     * The rules of the game on the Ready screen, once this phone has it. Whoever starts a game
     * chooses them, so they may not be the ones in this phone's Settings.
     */
    val gameVariant: RuleSet.Variant? get() = link?.table?.match?.rules?.variant

    companion object {
        const val DEFAULT_NAME = "Oware Player"
        const val OTHER_PLAYER = "Other player"

        /** Before the other phone has said who it is. */
        const val FRIEND = "Your friend"

        /** How the Ready screen says who starts, on the joining phone. */
        fun startNote(creatorStarts: Boolean, creatorName: String): String = if (creatorStarts) "$creatorName starts" else "You start"

        /** Why the other phone said no, in words for the player. */
        fun explain(refusal: Refusal): String = when (refusal) {
            Refusal.RoomFull -> "That game has already started."
            Refusal.Declined -> "They said not this time."
            is Refusal.NeedsUpdate ->
                if (refusal.hostVersion > MatchKit.PROTOCOL_VERSION) "Update Lelu Oware to join this game." else "Their Lelu Oware needs updating to play with yours."
        }

        fun rulesName(rules: RuleSet): String = if (rules.variant == RuleSet.Variant.NamNam) "Nam-Nam" else "Abapa"

        /**
         * The one difference a player notices in the first move, said plainly, so nobody waits for
         * a sowing to carry on in Abapa or is surprised when it does in Nam-Nam.
         */
        fun rulesHint(variant: RuleSet.Variant): String = when (variant) {
            RuleSet.Variant.NamNam -> "Nam-Nam: when your last seed lands in a house with seeds, you pick them all up and sow on. A house brought to four is captured."
            RuleSet.Variant.Abapa -> "Abapa: you sow once and your turn ends, wherever the last seed lands. Twos and threes on the other side are captured."
        }

        /** For the player whose own Settings say otherwise. */
        fun rulesDiffer(game: RuleSet.Variant, mine: RuleSet.Variant, creator: String?, iAmCreator: Boolean): String? {
            if (game == mine) return null
            val theirs = rulesName(RuleSet(variant = game))
            val own = rulesName(RuleSet(variant = mine))
            return if (iAmCreator) {
                "You chose $theirs for this game. Your other games use $own."
            } else {
                "${creator ?: FRIEND} started this game with $theirs. Your own games use $own."
            }
        }

        /** What the other player sees: the name saved on this phone, else Oware Player. */
        fun myName(saved: String?): String = saved?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_NAME

        /**
         * Two players with the same name (both Oware Player): add the side's colour, which is the
         * same on both phones.
         */
        fun tellApart(theirs: String, mine: String?, side: Player): String =
            if (theirs == mine) "$theirs · ${if (side == Player.South) "gold" else "red"}" else theirs

        /**
         * A name as this phone shows it. Someone called "Me" or "You" would read as this phone's
         * own player ("Me's turn" beside "You"), so they are Friend here.
         */
        fun shown(name: String): String = if (name.trim().lowercase() in setOf("me", "you", "i", "myself", "yourself")) "Friend" else name
    }
}

/** The name this phone plays online under, kept in a small file. On iOS it is the `nearbyName` setting. */
class OnlineName(folder: File) {
    private val file = File(folder, "online-name.txt")

    var saved: String? by mutableStateOf(read())
        private set

    /** What the other player sees. */
    val mine: String get() = OnlineLobby.myName(saved)

    /** Trimmed, and no longer than 24 characters; a blank name is not a name. */
    fun save(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val kept = trimmed.take(MAX_LENGTH)
        writeWhole(file, kept.toByteArray(Charsets.UTF_8))
        saved = kept
    }

    private fun read(): String? = try {
        file.takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
    } catch (_: IOException) {
        null
    }

    companion object {
        const val MAX_LENGTH = 24
    }
}

/**
 * Play online, with what goes round the lobby: the game saved from before the app was closed
 * (Rejoin), invitation links, and asking someone played before for another game. The twin of
 * the iOS `OnlinePlay`.
 *
 * @param saves where the game is kept so it survives the app closing; null keeps nothing (tests).
 * @param identity this phone's player number; null where nobody is asked again.
 * @param recent the people played online, on this phone only.
 */
class OnlinePlay(
    session: GameSession,
    private val network: OnlineNetwork,
    context: CoroutineContext,
    val saves: OnlineSaves? = null,
    identity: PlayerIdentity? = null,
    recent: RecentPlayers? = null,
    clock: RoomClock = SystemClock(),
) {
    val lobby = OnlineLobby(session, network, context, clock)

    /** Nobody is listed, or asked again, by a phone with no player number. */
    val recent: RecentPlayers? = if (identity != null) recent else null

    /** Going back to the saved game, from the Rejoin card or its invitation link. */
    sealed interface Rejoining {
        data object No : Rejoining
        data object Connecting : Rejoining

        /** It could not be rejoined, in words for the player. */
        data class Failed(val message: String) : Rejoining
    }

    var rejoining: Rejoining by mutableStateOf(Rejoining.No)
        private set

    /** Someone played before, asked to join the game just started (Play again). */
    data class Asked(
        /** Their player number. */
        val to: String,
        val name: String,
        /** The game they were asked to. */
        val code: String,
        val state: State,
    ) {
        enum class State {
            Asking,

            /** The notification is on its way. It does not say they have seen it. */
            Sent,

            /** They cannot be notified: invitations off, the app removed, or they blocked this phone. */
            Unreachable,

            /** They said Not now. */
            Declined,

            /** The relay would not or could not send it. */
            Failed,
        }
    }

    var asked: Asked? by mutableStateOf(null)
        private set

    init {
        session.onlineSaves = saves
        if (identity != null) {
            network.me = identity.forRelay
            lobby.myPlayer = identity.id
            this.recent?.me = identity.id
            lobby.onMet = { player, name -> this.recent?.played(player, name) }
        }
        network.onDeclined = { player ->
            val current = asked
            if (current != null && current.to == player && current.code == lobby.roomCode) asked = current.copy(state = Asked.State.Declined)
        }
    }

    // region Play again with someone played before

    /**
     * Starts a game and asks `player` to it: their phone gets a notification that opens the
     * game. The game waits like any other, so its link can be sent if they do not come.
     */
    fun playAgain(player: RecentPlayers.Entry, name: String, rules: RuleSet, pace: Double = AppSettings.AnimationSpeed.Normal.rawValue) {
        asked = null
        lobby.start(name, rules, pace) { code ->
            asked = Asked(player.id, player.name, code, Asked.State.Asking)
            lobby.link?.scope?.launch {
                val answer = network.invite(player.id, name)
                val current = asked
                if (current == null || current.code != code || current.to != player.id || current.state != Asked.State.Asking) return@launch
                asked = current.copy(
                    state = when {
                        answer is OnlineTransport.InviteAnswer.Sent -> Asked.State.Sent
                        answer is OnlineTransport.InviteAnswer.Refused && answer.reason == RelayEvent.Refusal.Unreachable -> Asked.State.Unreachable
                        else -> Asked.State.Failed
                    },
                )
            }
        }
    }

    /**
     * What the waiting screen says about the player who was asked; null when nobody was asked
     * to the game now waiting.
     */
    val askedNote: String?
        get() {
            val asked = asked ?: return null
            return if (lobby.phase == OnlineLobby.Phase.Waiting && asked.code == lobby.roomCode) note(asked) else null
        }

    // endregion
    // region A game from before the app was closed

    /**
     * The online game this phone can go back to: one was saved, and it is not the game on the
     * board now. Home shows it as the Rejoin card.
     */
    val saved: OnlineSave? get() = if (lobby.session.link == null) saves?.current else null

    /**
     * Rejoin: connects, takes this phone's seat back with its token, and carries on from the
     * saved match. The board opens once the relay has let the phone in. False if there is no
     * saved game, or one is being rejoined already.
     */
    fun rejoin(pace: Double = AppSettings.AnimationSpeed.Normal.rawValue): Boolean {
        val save = saved ?: return false
        if (rejoining == Rejoining.Connecting) return false
        rejoining = Rejoining.Connecting
        return lobby.resume(save, pace, opened = { rejoining = Rejoining.No }, refused = { reason ->
            val answer = rejoinRefused(reason)
            if (answer.ended) saves?.clear()
            rejoining = Rejoining.Failed(answer.message)
        })
    }

    /** The player has read why the game could not be rejoined. */
    fun dismissRejoinProblem() {
        if (rejoining is Rejoining.Failed) rejoining = Rejoining.No
    }

    /** Leave game, on the Rejoin card: the save goes at once, and the other player is told. */
    fun leaveSaved() {
        val save = saved ?: return
        if (rejoining == Rejoining.Connecting) lobby.cancel()
        rejoining = Rejoining.No
        saves?.clear()
        network.goodbye(save)
    }

    /** The link is the invitation to the game saved on this phone: it means Rejoin. */
    fun rejoins(link: String): Boolean {
        val code = RoomCode.fromLink(link) ?: return false
        return saved?.code == code.text
    }

    /** Following the link would take this phone out of a game with someone who is there: ask first. */
    fun interrupts(link: String): Boolean = RoomCode.fromLink(link) != null && !rejoins(link) && lobby.session.isPlayingWithSomeone

    /**
     * An invitation link was tapped: join that game. False when it is not an invitation, or a
     * game is being played here with someone who is there and the player has not agreed to leave
     * it (`leaving`). A game nobody is at (the other player reconnecting, gone, or it is over)
     * is left for the new one, and the other player told.
     */
    fun open(link: String, name: String, pace: Double = AppSettings.AnimationSpeed.Normal.rawValue, leaving: Boolean = false): Boolean {
        // The game this phone is already in: back to its own seat, not in as someone new.
        if (rejoins(link)) return rejoin(pace)
        val session = lobby.session
        val code = RoomCode.fromLink(link) ?: return false
        if (!leaving && session.isPlayingWithSomeone) return false
        if (session.link != null) session.leaveNearbyGame()
        lobby.prepare()
        return lobby.join(code.text, name, pace)
    }

    // endregion

    /** What the relay's no means for a game being rejoined. */
    data class RejoinAnswer(val message: String, val ended: Boolean)

    companion object {
        /** Honest about what is known: a notification was sent, not that it was seen. */
        fun note(asked: Asked): String = when (asked.state) {
            Asked.State.Asking -> "Asking ${asked.name}…"
            Asked.State.Sent -> "${asked.name} has been asked. The game starts when they join."
            Asked.State.Unreachable -> "${asked.name} could not be reached. Send them the link instead."
            Asked.State.Declined -> "${asked.name} said not now."
            Asked.State.Failed -> "${asked.name} could not be asked just now. Send them the link instead."
        }

        fun rejoinTitle(save: OnlineSave): String = "Your game with ${save.opponentName}"

        const val GAME_ENDED = "That game has ended."

        /**
         * `ended`: the game will not be there later either, so the save goes. That is `notFound`,
         * and any reason this app does not know (a newer relay's, which arrives as `other`) or
         * that makes no sense for a seat already held.
         */
        fun rejoinRefused(reason: RelayEvent.Refusal): RejoinAnswer = when (reason) {
            RelayEvent.Refusal.Paused, RelayEvent.Refusal.TooMany, RelayEvent.Refusal.NeedsUpdate, RelayEvent.Refusal.NeedsUnlock ->
                RejoinAnswer(OnlineNetwork.explain(reason), ended = false)
            else -> RejoinAnswer(GAME_ENDED, ended = true)
        }
    }
}
