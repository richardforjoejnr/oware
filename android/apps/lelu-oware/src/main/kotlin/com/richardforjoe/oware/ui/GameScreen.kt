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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.richardforjoe.oware.board.BoardView
import com.richardforjoe.oware.board.sideColor
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.BoardPicture
import com.richardforjoe.oware.game.BoardSteps
import com.richardforjoe.oware.game.GameSession
import kotlinx.coroutines.delay

/** How long each seed takes to drop: 140 ms, inside the 120–160 ms the design asks for. */
const val SOW_STEP_MS = 140L

/** A round chip with a word on it: Home and Undo. At least 48 dp, as Android asks. */
@Composable
private fun Chip(text: String, tag: String, label: String, enabled: Boolean = true, onClick: () -> Unit) {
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
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { BasicText(text, style = Theme.body(15)) }
}

@Composable
private fun PlayerStrip(player: Player, toMove: Boolean, content: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Theme.night.copy(alpha = 0.55f)).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(14.dp).clip(CircleShape).background(sideColor(player).copy(alpha = if (toMove) 1f else 0.45f)))
        BasicText(
            "Player ${player.label} · ${if (player == Player.South) "gold" else "red"}",
            Modifier.weight(1f),
            style = Theme.body(16).copy(color = if (toMove) Theme.bone else Theme.ivoryDim),
        )
        content()
    }
}

/**
 * The game: the opponent's strip, the board filling what is left, your strip. The same structure
 * as the iOS `GameView`. Back and the Home chip both leave for Home; the game is already saved.
 */
@Composable
fun GameScreen(session: GameSession, fastAnimations: Boolean, onHome: () -> Unit) {
    BackHandler(onBack = onHome)

    // What the board shows: the position, or the steps of the move just played, one at a time.
    var picture by remember { mutableStateOf(BoardPicture.of(session.state)) }
    var busy by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(session.state) }
    LaunchedEffect(session.state) {
        val result = session.lastResult
        if (result != null && result.state == session.state && shown != session.state && !fastAnimations) {
            busy = true
            for (step in BoardSteps.of(shown, result)) {
                picture = step
                delay(SOW_STEP_MS)
            }
        }
        picture = BoardPicture.of(session.state)
        shown = session.state
        busy = false
    }

    val state = session.state
    val playable = if (busy || state.isOver) emptySet() else state.legalMoves().map { it.absoluteIndex }.toSet()

    Box(Modifier.fillMaxSize().background(Theme.woodDark)) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))) {
            PlayerStrip(Player.North, toMove = !state.isOver && state.sideToMove == Player.North) {
                Chip("Home", TestTags.HOME, "Home", onClick = onHome)
            }
            BoardView(picture, playable, busy, onHouse = { session.play(it) }, modifier = Modifier.weight(1f).fillMaxWidth())
            PlayerStrip(Player.South, toMove = !state.isOver && state.sideToMove == Player.South) {
                Column(horizontalAlignment = Alignment.End) {
                    BasicText(
                        session.turnText,
                        Modifier.testTag(TestTags.TURN_INDICATOR).semantics { liveRegion = LiveRegionMode.Polite },
                        style = Theme.body(17).copy(color = Theme.goldLight),
                    )
                    val note = session.message ?: roundNote(session)
                    if (note != null) BasicText(note, Modifier.testTag(TestTags.HINT), style = Theme.caption())
                }
                Chip("Undo", TestTags.UNDO, "Undo", enabled = session.canUndo && !busy) { session.undo() }
            }
        }

        val title = session.gameOverTitle
        if (title != null && !busy) {
            Box(Modifier.fillMaxSize().background(Theme.night.copy(alpha = 0.82f)).clickable(enabled = false) {}, contentAlignment = Alignment.Center) {
                Column(
                    Modifier.widthIn(max = 360.dp).padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    BasicText(title, Modifier.testTag(TestTags.GAME_OVER_TITLE).semantics { heading() }, style = Theme.title(34).copy(textAlign = TextAlign.Center))
                    BasicText(session.gameOverScore, Modifier.testTag(TestTags.GAME_OVER_SCORE), style = Theme.body(22).copy(color = Theme.gold))
                    Spacer(Modifier.size(4.dp))
                    WoodPlank("Play again", "the other player starts", TestTags.PLAY_AGAIN, prominent = true) { session.playAgain() }
                    WoodPlank("Home", "back to the start", TestTags.HOME_OVERLAY, onClick = onHome)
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
