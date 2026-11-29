package com.richardforjoe.oware.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.GameMode
import com.richardforjoe.oware.game.GameSession

/** The identifiers of the answers on [EndGameCard]. Android only: iOS asks with its own dialog, whose buttons have none. */
object EndGameTags {
    const val RESIGN = "btn-resign"
    const val RESIGN_A = "btn-resign-A"
    const val RESIGN_B = "btn-resign-B"
    const val STOP = "btn-stop-here"
}

/**
 * The question behind the End game flag in an ordinary game (Pass & Play, against the computer,
 * the Journey): resign, stop by agreement, or keep playing. The words are the iOS `GameView`'s
 * (`endGameTitle`, `endGameMessage`, `endGameButtons`). On two phones `RemoteGameLayer` asks.
 */
@Composable
fun EndGameCard(session: GameSession, onClose: () -> Unit) {
    val namNam = session.state.rules.variant == RuleSet.Variant.NamNam
    val stop = if (namNam) {
        "Ending the round: each player keeps the seeds on their own side and houses are shared out."
    } else {
        "Stopping here: each player keeps the seeds on their own side and the scores decide."
    }
    Box(
        Modifier.fillMaxSize().background(Theme.night.copy(alpha = 0.88f)).pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 360.dp).verticalScroll(rememberScrollState()).padding(28.dp).testTag(TestTags.Online.CONFIRM),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            BasicText(
                if (namNam) "End the game or the round?" else "End the game?",
                Modifier.semantics { heading() }, style = Theme.title(26).copy(textAlign = TextAlign.Center),
            )
            BasicText(
                "Resigning gives the game to the other side. $stop",
                Modifier.testTag(TestTags.Online.CONFIRM_MESSAGE), style = Theme.caption(15).copy(textAlign = TextAlign.Center),
            )
            if (session.mode == GameMode.PassAndPlay) {
                OnlineButton("A resigns (B wins)", EndGameTags.RESIGN_A, Modifier.fillMaxWidth()) {
                    onClose()
                    session.resign(Player.South)
                }
                OnlineButton("B resigns (A wins)", EndGameTags.RESIGN_B, Modifier.fillMaxWidth()) {
                    onClose()
                    session.resign(Player.North)
                }
            } else {
                OnlineButton("Resign (${session.opponentName} wins)", EndGameTags.RESIGN, Modifier.fillMaxWidth()) {
                    onClose()
                    session.resign()
                }
            }
            if (session.canAgreeToStop) {
                OnlineButton(if (namNam) "End this round" else "Stop here and count", EndGameTags.STOP, Modifier.fillMaxWidth()) {
                    onClose()
                    session.agreeToStop()
                }
            }
            OnlineButton("Keep playing", TestTags.Online.CONFIRM_NO, Modifier.fillMaxWidth(), primary = true, onClick = onClose)
        }
    }
}
