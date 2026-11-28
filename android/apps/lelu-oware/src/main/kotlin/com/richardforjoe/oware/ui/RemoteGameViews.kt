package com.richardforjoe.oware.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.GameSession
import com.richardforjoe.oware.game.online.OnlinePlay

/**
 * A question over the screen, with its two answers: the one that does it, and the one that
 * leaves things as they are. Touches stop here. (iOS asks these with its own dialogs.)
 */
@Composable
fun ConfirmCard(title: String, message: String, confirm: String, cancel: String, onConfirm: () -> Unit, onCancel: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Theme.night.copy(alpha = 0.88f)).pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 360.dp).padding(28.dp).testTag(TestTags.Online.CONFIRM),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            BasicText(title, Modifier.semantics { heading() }, style = Theme.title(26).copy(textAlign = TextAlign.Center))
            BasicText(message, Modifier.testTag(TestTags.Online.CONFIRM_MESSAGE), style = Theme.caption(15).copy(textAlign = TextAlign.Center))
            OnlineButton(confirm, TestTags.Online.CONFIRM_YES, Modifier.fillMaxWidth(), onClick = onConfirm)
            OnlineButton(cancel, TestTags.Online.CONFIRM_NO, Modifier.fillMaxWidth(), primary = true, onClick = onCancel)
        }
    }
}

/**
 * A game on two phones, kept in step with the board: the session sows one move at a time and is
 * told when the board has shown it (`GameSession.showNext`).
 *
 * @param shown the position the board has finished showing.
 */
@Composable
fun RemoteBoardPace(session: GameSession, shown: GameState, busy: Boolean) {
    DisposableEffect(session) {
        session.boardKeepsPace = true
        onDispose { session.boardKeepsPace = false }
    }
    LaunchedEffect(shown, busy, session.isBehind) {
        if (!busy && shown == session.state && session.isBehind) session.showNext()
    }
}

/**
 * Over a game on two phones: the other phone has gone quiet (a banner), or gone for good (the
 * card with its choices), and the questions before leaving or resigning. The same words and
 * identifiers as the iOS `GameView`.
 *
 * @param onLeave leaves the game (saying goodbye to the other phone) and goes Home.
 */
@Composable
fun RemoteGameLayer(session: GameSession, confirmLeave: MutableState<Boolean>, confirmResign: MutableState<Boolean>, onLeave: () -> Unit) {
    val name = session.opponentName
    val over = session.state.isOver
    if (!over && session.offersComputer) {
        // Online a long silence does not end the game: the player may keep waiting.
        Box(
            Modifier.fillMaxSize().background(Theme.night.copy(alpha = 0.88f)).pointerInput(Unit) { detectTapGestures { } },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.widthIn(max = 356.dp).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                BasicText(
                    when {
                        session.gameEnded -> "This game has ended"
                        session.opponentLeft -> "$name left the game"
                        session.canKeepWaiting -> "Connection lost"
                        else -> "$name's phone has gone"
                    },
                    Modifier.testTag(TestTags.Online.GONE).semantics {
                        heading()
                        liveRegion = LiveRegionMode.Polite
                    },
                    style = Theme.title(26).copy(textAlign = TextAlign.Center),
                )
                BasicText(
                    if (session.canKeepWaiting) "Still trying to reach $name. Your game is kept, even if you close the app." else "Carry on against the computer from here.",
                    Modifier.testTag(TestTags.Online.GONE_DETAIL),
                    style = Theme.caption(15).copy(textAlign = TextAlign.Center),
                )
                if (session.canKeepWaiting) {
                    OnlineButton("Keep waiting", TestTags.Online.KEEP_WAITING, Modifier.fillMaxWidth(), primary = true) { session.keepWaiting() }
                }
                OnlineButton("Play the computer", TestTags.Online.FINISH_COMPUTER, Modifier.fillMaxWidth(), primary = !session.canKeepWaiting) {
                    session.finishAgainstComputer()
                }
                OnlineButton("Leave", TestTags.Online.LEAVE, Modifier.fillMaxWidth(), onClick = onLeave)
            }
        }
    } else if (!over && session.isReconnecting) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 58.dp), contentAlignment = Alignment.TopCenter) {
            Row(
                Modifier.clip(CircleShape).background(Theme.night.copy(alpha = 0.85f)).border(1.dp, Theme.barkLight, CircleShape).padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BasicText(
                    "Reconnecting to $name…",
                    Modifier.testTag(TestTags.Online.RECONNECT_BANNER).semantics { liveRegion = LiveRegionMode.Polite },
                    style = Theme.body(15),
                )
                // The way out, said here: the Home chip alone was easy to miss.
                Box(
                    Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag(TestTags.Online.LEAVE_RECONNECTING)
                        .semantics { contentDescription = "Leave the game" }
                        .clickable(role = Role.Button) { confirmLeave.value = true }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) { BasicText("Leave", style = Theme.body(15).copy(color = Theme.gold)) }
            }
        }
    }
    if (confirmResign.value && session.canEndGame) {
        ConfirmCard(
            if (session.state.rules.variant == RuleSet.Variant.NamNam) "End the game or the round?" else "End the game?",
            "Resigning gives the game to $name.",
            confirm = "Resign ($name wins)", cancel = "Keep playing",
            onConfirm = {
                confirmResign.value = false
                session.resign()
            },
            onCancel = { confirmResign.value = false },
        )
    } else if (confirmLeave.value && !over) {
        ConfirmCard(
            "Leave the game?",
            "$name will see that you have left. A game on two phones can't be picked up again later.",
            confirm = "Leave", cancel = "Keep playing",
            onConfirm = {
                confirmLeave.value = false
                onLeave()
            },
            onCancel = { confirmLeave.value = false },
        )
    }
}

/**
 * After a game on two phones: both tap Rematch, and the other player starts the next game. Asked
 * by the other player, you answer Rematch or Not now; told not now, or not answered, you may ask
 * again. The same words and identifiers as the iOS game-over card.
 */
@Composable
fun RematchCard(session: GameSession, onHome: () -> Unit) {
    val game = session.remoteGame ?: return
    val name = game.opponentName
    val request = session.rematchRequest
    @Composable
    fun status(text: String) = BasicText(
        text,
        Modifier.defaultMinSize(minHeight = 48.dp).padding(vertical = 12.dp).testTag(TestTags.Online.REMATCH_STATUS).semantics { liveRegion = LiveRegionMode.Polite },
        style = Theme.body().copy(color = Theme.ivoryDim, textAlign = TextAlign.Center),
    )
    when {
        session.opponentGone -> status("$name has left")
        // No rematch with someone who is not there just now.
        session.isReconnecting -> status("Reconnecting to $name…")
        game.mySide in session.rematchAsked -> status("Waiting for $name…")
        request != null -> {
            BasicText(
                request,
                Modifier.testTag(TestTags.Online.REMATCH_REQUEST).semantics { liveRegion = LiveRegionMode.Polite },
                style = Theme.body().copy(textAlign = TextAlign.Center),
            )
            OnlineButton("Rematch", TestTags.Online.REMATCH, Modifier.fillMaxWidth(), primary = true) { session.requestRematch() }
            OnlineButton("Not now", TestTags.Online.REMATCH_NOT_NOW, Modifier.fillMaxWidth()) { session.declineRematch() }
        }
        session.canAskRematch -> {
            session.rematchNote?.let {
                BasicText(
                    it,
                    Modifier.testTag(TestTags.Online.REMATCH_NOTE).semantics { liveRegion = LiveRegionMode.Polite },
                    style = Theme.body().copy(color = Theme.ivoryDim, textAlign = TextAlign.Center),
                )
            }
            OnlineButton("Rematch", TestTags.Online.REMATCH, Modifier.fillMaxWidth(), primary = true) { session.requestRematch() }
        }
    }
    OnlineButton("Home", TestTags.HOME_OVERLAY, Modifier.fillMaxWidth(), onClick = onHome)
}

/**
 * On Home: an online game from before the app was closed (docs/ONLINE_PLAY.md §5). Back to it,
 * or leave it for good. If it cannot be rejoined, why, in its place. The same words and
 * identifiers as the iOS Home.
 */
@Composable
fun RejoinCard(online: OnlinePlay, pace: Double) {
    val saved = online.saved
    val rejoining = online.rejoining
    var confirmLeave by rememberSaveable { mutableStateOf(false) }

    @Composable
    fun problem() {
        if (rejoining is OnlinePlay.Rejoining.Failed) {
            BasicText(
                rejoining.message,
                Modifier.testTag(TestTags.Online.REJOIN_PROBLEM).semantics { liveRegion = LiveRegionMode.Polite },
                style = Theme.body(15).copy(color = Theme.bone, textAlign = TextAlign.Center),
            )
        }
    }

    @Composable
    fun word(text: String, tag: String, onClick: () -> Unit) = Box(
        Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag(tag).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { BasicText(text, style = Theme.body(15).copy(color = Theme.brass)) }

    if (saved != null) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            WoodPlank("Rejoin", OnlinePlay.rejoinTitle(saved), TestTags.Online.REJOIN, prominent = true) {
                if (rejoining != OnlinePlay.Rejoining.Connecting) online.rejoin(pace)
            }
            if (rejoining == OnlinePlay.Rejoining.Connecting) {
                BasicText("Rejoining…", Modifier.testTag(TestTags.Online.REJOIN_STATUS).semantics { liveRegion = LiveRegionMode.Polite }, style = Theme.body(15))
            }
            problem()
            if (!confirmLeave) {
                word("Leave game", TestTags.Online.LEAVE_SAVED) { confirmLeave = true }
            } else {
                // Asked first: it cannot be undone.
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Theme.night.copy(alpha = 0.6f)).padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BasicText("Leave the game?", Modifier.semantics { heading() }, style = Theme.body())
                    BasicText(
                        "${saved.opponentName} will see that you have left. The game can't be picked up again.",
                        Modifier.testTag(TestTags.Online.CONFIRM_MESSAGE), style = Theme.caption(14).copy(textAlign = TextAlign.Center),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        word("Leave game", TestTags.Online.CONFIRM_YES) {
                            confirmLeave = false
                            online.leaveSaved()
                        }
                        word("Keep it", TestTags.Online.CONFIRM_NO) { confirmLeave = false }
                    }
                }
            }
        }
    } else if (rejoining is OnlinePlay.Rejoining.Failed) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            problem()
            word("OK", TestTags.Online.REJOIN_PROBLEM_OK) { online.dismissRejoinProblem() }
        }
    }
}
