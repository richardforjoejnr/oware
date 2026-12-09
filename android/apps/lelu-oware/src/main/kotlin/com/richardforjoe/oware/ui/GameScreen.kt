package com.richardforjoe.oware.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.richardforjoe.oware.board.BoardMotion
import com.richardforjoe.oware.board.BoardView
import com.richardforjoe.oware.board.sideColor
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.AppSettings
import com.richardforjoe.oware.game.BoardPicture
import com.richardforjoe.oware.game.BoardSteps
import com.richardforjoe.oware.game.BoardUse
import com.richardforjoe.oware.game.ReviewMoments
import com.richardforjoe.oware.game.GameSession
import com.richardforjoe.oware.game.GameMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The computer never replies at once: the least time it seems to think, as on iOS. */
const val MINIMUM_THINK_MS = 650L

/** How long a hint stays lit. */
const val HINT_SHOWN_MS = 2200L

/** How long the words about a Nam-Nam round just ended stay up, as on iOS. */
const val ROUND_MESSAGE_MS = 6000L

/** How long after a result the rating question waits, as on iOS. */
const val REVIEW_ASK_MS = 1500L


/** A round chip with a word on it: Home and Undo. At least 48 dp, as Android asks. */
@Composable
private fun Chip(text: String, tag: String, label: String, enabled: Boolean = true, glyph: Adinkra? = null, onClick: () -> Unit) {
    Box(
        Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(CircleShape)
            .background(Theme.night.copy(alpha = 0.6f))
            .border(1.dp, Theme.barkLight, CircleShape)
            .testTag(tag)
            .semantics { contentDescription = label }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (glyph != null) 0.dp else 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        // An Adinkra symbol where one has that meaning (Sankofa for Undo, Nyansapo for Hint); a word otherwise.
        if (glyph != null) AdinkraGlyph(glyph, size = 22.dp, color = Theme.bone) else BasicText(text, style = Theme.body(15))
    }
}

@Composable
private fun PlayerStrip(player: Player, name: String, toMove: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(
        modifier.fillMaxWidth().background(Theme.night.copy(alpha = 0.55f)).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(14.dp).clip(CircleShape).background(sideColor(player).copy(alpha = if (toMove) 1f else 0.45f)))
        BasicText(
            "$name · ${if (player == Player.South) "gold" else "red"}",
            Modifier.weight(1f),
            style = Theme.body(16).copy(color = if (toMove) Theme.bone else Theme.ivoryDim),
            // One line beside the controls; a long name is cut with a dot-dot-dot, not wrapped.
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        content()
    }
}

/**
 * The game: the opponent's strip, the board filling what is left, your strip. The same structure
 * as the iOS `GameView`. Back and the Home chip both leave for Home; the game is already saved.
 */
@Composable
fun GameScreen(
    session: GameSession,
    settings: AppSettings,
    onHome: () -> Unit,
    /** Journey: the match after this one, if there is one to go on to. */
    nextJourneyMatch: (GameMode.JourneyMatch) -> GameMode.JourneyMatch? = { null },
    onJourney: () -> Unit = onHome,
    /** The high points worth asking for a rating at; with [onRate], the game-over card offers Rate Lelu Oware at one. */
    review: ReviewMoments? = null,
    /** Opens the app's page on Google Play; null while it has none. */
    onRate: (() -> Unit)? = null,
) {
    // On two phones both sow at the slower phone's speed, so the boards stay together.
    // A faster setting shortens every pause; Normal is the iOS board's own pace.
    val speed = session.sharedPace ?: settings.effectiveSpeed
    val fastAnimations = speed >= AppSettings.AnimationSpeed.Instant.rawValue
    // Leaving a game on two phones says goodbye to the other phone, so it is asked first.
    val confirmLeave = remember { mutableStateOf(false) }
    val confirmResign = remember { mutableStateOf(false) }
    val view = LocalView.current
    val leaveGame = {
        session.leaveNearbyGame()
        onHome()
    }
    val goHome: () -> Unit = {
        if (session.remoteGame != null && !session.state.isOver) {
            confirmLeave.value = true
        } else {
            leaveGame()
        }
    }
    BackHandler(onBack = goHome)

    val feedback = rememberMoveFeedback(settings)
    // What the board shows: the position, or the steps of the move just played, one at a time.
    var picture by remember { mutableStateOf(BoardPicture.of(session.state)) }
    // What that step is doing, for the seeds to act out.
    var motion by remember { mutableStateOf<BoardMotion?>(null) }
    var busy by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(session.state) }
    LaunchedEffect(session.state) {
        val result = session.lastResult
        // The move this effect is about to show, if the position changed by one.
        val moved = result?.takeIf { it.state == session.state && shown != session.state }
        if (result != null && result.state == session.state && shown != session.state && !fastAnimations) {
            busy = true
            val pause = BoardSteps.pauses(result)
            val sows = BoardSteps.sows(result)
            for ((step, event) in BoardSteps.withEvents(shown, result)) {
                picture = step
                motion = event?.let { BoardMotion(it, speed, sows) }
                // The sound and the touch come when the thing happens: a seed lands, the seeds leave.
                val whole = (pause(event) / speed).toLong()
                val before = minOf((BoardSteps.feedbackAfter(event, sows) / speed).toLong(), whole)
                delay(before)
                if (event != null) feedback.on(event)
                delay(whole - before)
            }
        }
        motion = null
        // The end of a game sounds whether or not the move was shown step by step, as on iOS.
        val ended = session.state.outcome
        if (ended != null && shown != session.state) feedback.gameOver(ended, session.mode.humanSide)
        picture = BoardPicture.of(session.state)
        shown = session.state
        busy = false
        // TalkBack is told what the move did once it has been shown, in the iOS app's words.
        if (moved != null) {
            @Suppress("DEPRECATION")
            view.announceForAccessibility(GameSession.announcement(moved.move, moved.events, moved.state, session.mode, session.opponentName))
        }
    }
    if (session.remoteGame != null) RemoteBoardPace(session, shown, busy)

    // Nam-Nam: what the round just ended did to the houses, shown for six seconds as on iOS.
    val roundAtStart = remember { session.roundMessage }
    var roundShown by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(session.roundMessage) {
        val said = session.roundMessage
        if (said != null && said != roundAtStart) {
            roundShown = said
            delay(ROUND_MESSAGE_MS)
        }
        roundShown = null
    }

    // The computer's turn: once the board has caught up with the position, it thinks off the
    // main thread, never for less than a moment, and plays.
    LaunchedEffect(shown, session.mode) {
        val thinking = if (shown == session.state) session.computerThinking(if (fastAnimations) 60L else (session.mode as? GameMode.VersusAI)?.difficulty?.timeBudgetMs) else null
        if (thinking != null) {
            session.isThinking = true
            val started = System.nanoTime()
            val move = withContext(Dispatchers.Default) { thinking() }
            val spent = (System.nanoTime() - started) / 1_000_000
            if (!fastAnimations && spent < MINIMUM_THINK_MS) delay(MINIMUM_THINK_MS - spent)
            session.isThinking = false
            if (move != null) session.playComputer(move)
        }
    }

    val scope = rememberCoroutineScope()
    var levels by remember { mutableStateOf(false) }
    val state = session.state
    val mode = session.mode
    val playable = if (busy || state.isOver || !session.humanToMove) emptySet() else state.legalMoves().map { it.absoluteIndex }.toSet()
    // The turn line follows the board, as on iOS: while a move is still being sown it keeps what it
    // said, and says "Your move" only once the board is still and a house can be played. (It used
    // to change the moment the move was made, so a tap during the computer's sowing did nothing.)
    val turnNow = session.turnText
    var turnLine by remember { mutableStateOf(turnNow) }
    val settled = !busy && shown == session.state
    // Only an invitation to move (or the result) waits for the board; "…" for the other side shows at once.
    val waitsForBoard = session.humanToMove || state.isOver
    LaunchedEffect(turnNow, settled, waitsForBoard) { if (settled || !waitsForBoard) turnLine = turnNow }
    val (northName, southName) = when (mode) {
        GameMode.PassAndPlay -> "Player B" to "Player A"
        is GameMode.VersusAI -> if (mode.humanPlays == Player.South) mode.title to "You" else "You" to mode.title
        is GameMode.JourneyMatch -> mode.title to "You"
        // Whoever made the game is gold (south) on both phones; the plates say You on this phone's side.
        is GameMode.Remote -> if (mode.game.mySide == Player.South) mode.game.opponentName to "You" else "You" to mode.game.opponentName
    }

    Box(Modifier.fillMaxSize().background(Theme.woodDark)) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))) {
            // The far strip is the other player's, the near one yours: turned round when you play North on two phones.
            val near = session.bottomSide
            val far = near.opponent
            PlayerStrip(
                far, if (far == Player.North) northName else southName, toMove = !state.isOver && state.sideToMove == far,
                // Against the computer the opponent's strip opens the levels, as on iOS.
                modifier = if (session.canChangeDifficulty) {
                    Modifier
                        .testTag(TestTags.MODE_TITLE_BUTTON)
                        .semantics { contentDescription = "Opponent level, ${mode.title}. Tap to change" }
                        .clickable(role = Role.Button) { levels = !levels }
                } else {
                    Modifier.testTag(TestTags.MODE_TITLE)
                },
            ) {
                Chip("Home", TestTags.HOME, "Home", onClick = goHome)
            }
            if (levels && mode is GameMode.VersusAI) {
                LevelRow(mode.difficulty, TestTags::gameLevel, Modifier.fillMaxWidth().background(Theme.night.copy(alpha = 0.55f)).padding(horizontal = 12.dp)) {
                    session.changeDifficulty(it)
                    levels = false
                }
            }
            BoardView(
                if (session.hintHouse != null && !busy) picture.copy(active = session.hintHouse) else picture,
                playable, busy, onHouse = { session.play(it) }, modifier = Modifier.weight(1f).fillMaxWidth(),
                highlight = session.hintHouse.takeIf { !busy },
                sideNames = when (mode) {
                    GameMode.PassAndPlay -> listOf("Player A", "Player B")
                    is GameMode.VersusAI -> if (mode.humanPlays == Player.South) listOf("You", "Computer") else listOf("Computer", "You")
                    is GameMode.JourneyMatch -> listOf("You", mode.journeyOpponent?.name ?: "Them")
                    is GameMode.Remote -> if (mode.game.mySide == Player.South) listOf("You", mode.game.opponentName) else listOf(mode.game.opponentName, "You")
                },
                // On your own phone your row is the near one, whichever side you play.
                bottomSide = session.bottomSide,
                countsHouses = state.rules.variant == RuleSet.Variant.NamNam,
                showCounts = settings.labelsHouses(BoardUse.Game.countsSeeds),
                showHouseNames = settings.labelsHouses(BoardUse.Game.namesHouses),
                motion = motion,
                onPreview = { house -> session.previewDescription(house)?.let { @Suppress("DEPRECATION") view.announceForAccessibility(it) } },
            )
            PlayerStrip(near, if (near == Player.South) southName else northName, toMove = !state.isOver && state.sideToMove == near) {
                Column(horizontalAlignment = Alignment.End) {
                    BasicText(
                        turnLine,
                        Modifier.testTag(TestTags.TURN_INDICATOR).semantics { liveRegion = LiveRegionMode.Polite },
                        style = Theme.body(17).copy(color = Theme.goldLight),
                    )
                    val note = session.message ?: roundShown ?: roundNote(session)
                    if (note != null) BasicText(note, Modifier.testTag(TestTags.HINT), style = Theme.caption())
                }
                // On two phones there is no hint and no undo: Resign instead.
                if (mode is GameMode.Remote) {
                    Chip("Resign", TestTags.Online.END_GAME, "End game", enabled = session.canEndGame && !busy) { confirmResign.value = true }
                }
                // End the game or the round: beside your name, as on iOS. A flag, for Resign and Stop.
                if (mode !is GameMode.Remote && !state.isOver) {
                    Chip("⚑", TestTags.Online.END_GAME, "End game", enabled = session.canEndGame && !busy) { confirmResign.value = true }
                }
                // Nyansapo, the wisdom knot: what the strong engine would play, lit for a moment.
                if (mode !is GameMode.Remote) Chip("Hint", TestTags.HINT_BUTTON, "Hint", enabled = session.canHint && !busy, glyph = Adinkra.Nyansapo) {
                    val position = session.state
                    val thinking = session.hintThinking()
                    if (thinking != null) {
                        scope.launch {
                            val move = withContext(Dispatchers.Default) { thinking() } ?: return@launch
                            session.showHint(move, position)
                            delay(HINT_SHOWN_MS)
                            if (session.hintHouse == move.absoluteIndex && session.state == position) session.hintHouse = null
                        }
                    }
                }
                // Sankofa, go back and fetch it: take the move back.
                if (mode !is GameMode.Remote) Chip("Undo", TestTags.UNDO, "Undo", enabled = session.canUndo && !busy, glyph = Adinkra.Sankofa) { session.undo() }
            }
        }
        if (mode is GameMode.Remote) RemoteGameLayer(session, confirmLeave, confirmResign, onLeave = leaveGame)
        if (mode !is GameMode.Remote) {
            val canEnd = session.canEndGame && !busy
            // The computer started sowing (or the game ended) while the question was open: it closes.
            LaunchedEffect(canEnd) { if (!canEnd) confirmResign.value = false }
            if (confirmResign.value && canEnd) EndGameCard(session) { confirmResign.value = false }
        }

        val title = session.gameOverTitle
        if (title != null && !busy) {
            // Touches stop here, so the board under the card cannot be played. (Not `clickable`: that
            // would fold the title and score into one unnamed control for TalkBack.)
            Box(
                Modifier.fillMaxSize().background(Theme.night.copy(alpha = 0.82f)).pointerInput(Unit) { detectTapGestures { } },
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    // Scrolls when the card is taller than the screen (a phone on its side, large text).
                    Modifier.widthIn(max = 360.dp).verticalScroll(rememberScrollState()).padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    BasicText(title, Modifier.testTag(TestTags.GAME_OVER_TITLE).semantics { heading() }, style = Theme.title(34).copy(textAlign = TextAlign.Center))
                    BasicText(session.gameOverScore, Modifier.testTag(TestTags.GAME_OVER_SCORE), style = Theme.body(22).copy(color = Theme.gold))
                    Spacer(Modifier.size(4.dp))
                    if (mode is GameMode.JourneyMatch) {
                        val stars = session.journeyStars ?: 0
                        BasicText(
                            "★".repeat(stars) + "☆".repeat(3 - stars),
                            Modifier.testTag("journey-result-stars").semantics { contentDescription = "$stars stars" },
                            style = Theme.title(30).copy(color = Theme.gold),
                        )
                        val next = if (stars > 0) nextJourneyMatch(mode) else null
                        val opponent = next?.journeyOpponent
                        if (next != null && opponent != null) {
                            WoodPlank("Next: ${opponent.name}", opponent.role, "btn-next-opponent", prominent = true) { session.newGame(next) }
                        }
                        WoodPlank("Play again", mode.title, TestTags.PLAY_AGAIN, prominent = stars == 0) { session.playAgain() }
                        WoodPlank("Journey", "the map", "btn-journey-overlay", onClick = onJourney)
                    } else if (mode is GameMode.Remote) {
                        RematchCard(session, onHome = leaveGame)
                    } else {
                        WoodPlank(
                            "Play again", if (mode is GameMode.VersusAI) "against ${mode.difficulty.displayName}" else "the other player starts",
                            TestTags.PLAY_AGAIN, prominent = true,
                        ) { session.playAgain() }
                        WoodPlank("Home", "back to the start", TestTags.HOME_OVERLAY, onClick = onHome)
                    }
                    // A high point (3rd win, a finished chapter): ask for a rating, once the result
                    // has sunk in. Never in a test run.
                    var rate by remember { mutableStateOf(false) }
                    LaunchedEffect(Unit) {
                        if (review == null || onRate == null || settings.testMode || !review.takePending()) return@LaunchedEffect
                        delay(REVIEW_ASK_MS)
                        rate = true
                        review.asked()
                    }
                    if (rate && onRate != null) WoodPlank("Rate Lelu Oware", "a review helps others find it", "btn-rate", onClick = onRate)
                }
            }
        }
    }
}

/** Nam-Nam: which round it is and how many houses each player holds. */
private fun roundNote(session: GameSession): String? {
    val state = session.state
    if (state.rules.variant != RuleSet.Variant.NamNam || state.isOver) return null
    return "Round ${state.round} · A holds ${state.housesOf(Player.South).size}, B holds ${state.housesOf(Player.North).size}"
}
