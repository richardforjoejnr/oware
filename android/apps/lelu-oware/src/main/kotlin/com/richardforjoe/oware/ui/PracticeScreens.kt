package com.richardforjoe.oware.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.richardforjoe.oware.ai.Puzzle
import com.richardforjoe.oware.board.BoardMotion
import com.richardforjoe.oware.board.BoardView
import com.richardforjoe.oware.engine.GameState
import com.richardforjoe.oware.engine.Move
import com.richardforjoe.oware.engine.MoveException
import com.richardforjoe.oware.engine.MoveResult
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.AppSettings
import com.richardforjoe.oware.game.BoardPicture
import com.richardforjoe.oware.game.BoardSteps
import com.richardforjoe.oware.game.BoardUse
import com.richardforjoe.oware.game.RiddleReminder
import com.richardforjoe.oware.game.PuzzleAttempt
import com.richardforjoe.oware.game.PuzzleLibrary
import com.richardforjoe.oware.game.Tutorial
import com.richardforjoe.oware.game.attempt
import com.richardforjoe.oware.game.turnDescription
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A word to tap, in the line under the board (Next, Reset): gold when it is the thing to do. */
@Composable
fun SmallButton(title: String, tag: String, prominent: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag(tag).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) { BasicText(title, style = Theme.body(17).copy(color = if (prominent) Theme.gold else Theme.ivoryDim)) }
}

/** The top of a screen you can leave: Back on the left, a title in the middle, something on the right. */
@Composable
fun TopBar(title: String, onBack: () -> Unit, titleTag: String? = null, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(48.dp).testTag(TestTags.BACK).semantics { contentDescription = "Back" }.clickable(role = Role.Button, onClick = onBack),
            contentAlignment = Alignment.Center,
        ) { BasicText("‹", style = Theme.title(28).copy(color = Theme.ivoryDim)) }
        BasicText(title, Modifier.weight(1f).padding(horizontal = 8.dp).then(if (titleTag != null) Modifier.testTag(titleTag) else Modifier), style = Theme.body(16).copy(color = Theme.ivoryDim, textAlign = TextAlign.Center))
        Box(Modifier.defaultMinSize(minWidth = 48.dp), contentAlignment = Alignment.CenterEnd) { trailing() }
    }
}

/**
 * The board for a position that is not an ordinary game (a riddle, a lesson step): it shows the
 * position, and the move just played seed by seed.
 */
/** The picture to draw, whether a move is still being shown, and what its seeds are doing. */
private data class Moving(val picture: BoardPicture, val busy: Boolean, val motion: BoardMotion?)

@Composable
private fun movePictures(state: GameState, lastResult: MoveResult?, settings: AppSettings): Moving {
    var picture by remember { mutableStateOf(BoardPicture.of(state)) }
    var motion by remember { mutableStateOf<BoardMotion?>(null) }
    var busy by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(state) }
    val speed = settings.effectiveSpeed
    val feedback = rememberMoveFeedback(settings)
    LaunchedEffect(state) {
        if (lastResult != null && lastResult.state == state && shown != state && !settings.instantMoves) {
            busy = true
            val pause = BoardSteps.pauses(lastResult)
            val sows = BoardSteps.sows(lastResult)
            for ((step, event) in BoardSteps.withEvents(shown, lastResult)) {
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
        picture = BoardPicture.of(state)
        shown = state
        busy = false
    }
    return Moving(picture, busy, motion)
}

private fun played(state: GameState, house: Int): MoveResult? = try {
    state.applying(Move(state.sideToMove, house))
} catch (_: MoveException) {
    null
}

/**
 * One riddle: a position with a single right answer. A wrong move is shown, then Reset puts the
 * position back; the right one offers the next riddle. The words are the iOS app's.
 */
@Composable
fun RiddleScreen(
    puzzle: Puzzle,
    library: PuzzleLibrary,
    settings: AppSettings,
    onNext: (Puzzle) -> Unit,
    onAll: () -> Unit,
    /** The morning note: told when the daily riddle is solved, and offered once under it. */
    reminder: RiddleReminder? = null,
) {
    BackHandler(onBack = onAll)
    val scope = rememberCoroutineScope()
    // A new riddle starts everything afresh.
    key(puzzle.id) {
        var state by remember { mutableStateOf(puzzle.state) }
        var result by remember { mutableStateOf<MoveResult?>(null) }
        var attempt by remember { mutableStateOf<PuzzleAttempt?>(null) }
        var note by remember { mutableStateOf<String?>(null) }
        val (picture, busy, motion) = movePictures(state, result, settings)
        val playable = if (attempt == null && !busy) state.legalMoves().map { it.absoluteIndex }.toSet() else emptySet()

        Column(Modifier.fillMaxSize().background(Theme.woodDark).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))) {
            TopBar("Ananse · ${puzzle.kind.title}", onAll)
            BoardView(picture, playable, busy, motion = motion, onHouse = { house ->
                if (attempt == null) {
                    val move = played(state, house)
                    if (move == null) {
                        note = if (state.owner(house) != state.sideToMove) "Not your house" else if (state.houses[house] == 0) "Empty house" else "Not allowed"
                    } else {
                        note = null
                        result = move
                        state = move.state
                        attempt = puzzle.attempt(move.move)
                        if (attempt == PuzzleAttempt.Solved) {
                            val daily = library.isDaily(puzzle)
                            library.markSolved(puzzle)
                            if (daily && reminder != null) {
                                reminder.dailySolved(PuzzleLibrary.dayNumber())
                                reminder.reschedule(solvedToday = true, streak = library.currentStreak())
                            }
                        }
                    }
                }
            }, modifier = Modifier.weight(1f).fillMaxWidth(), sideNames = listOf("You", "Ananse"),
                showCounts = settings.labelsHouses(BoardUse.Riddle.countsSeeds), showHouseNames = settings.labelsHouses(BoardUse.Riddle.namesHouses))
            Column(
                Modifier.fillMaxWidth().background(Theme.night.copy(alpha = 0.55f)).padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BasicText(
                    note ?: puzzle.turnDescription(attempt),
                    Modifier.testTag(TestTags.TURN_INDICATOR).semantics { liveRegion = LiveRegionMode.Polite },
                    style = Theme.body(17).copy(color = Theme.goldLight, textAlign = TextAlign.Center),
                )
                Row(Modifier.defaultMinSize(minHeight = 48.dp), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (attempt == PuzzleAttempt.Solved) {
                        // Offered once the answer has finished sowing.
                        if (!busy) {
                            library.next(puzzle)?.let { next -> SmallButton("Next riddle", "btn-next-puzzle", prominent = true) { onNext(next) } }
                            SmallButton("All riddles", "btn-all-puzzles", onClick = onAll)
                        }
                    } else {
                        BasicText("Goal: ${puzzle.target} seeds", Modifier.testTag("puzzle-goal"), style = Theme.caption())
                        if (attempt is PuzzleAttempt.Wrong) {
                            SmallButton("Reset", "btn-retry") {
                                state = puzzle.state
                                result = null
                                attempt = null
                                note = null
                            }
                        }
                    }
                }
                // Once, after daily riddles on two different days: a morning note, if they want one.
                if (reminder != null && attempt == PuzzleAttempt.Solved && !busy && library.isDaily(puzzle) && reminder.shouldOffer) {
                    SmallButton("Remind me each morning", "btn-riddle-reminder") {
                        scope.launch {
                            reminder.turnOn(solvedToday = true, streak = library.currentStreak())
                            if (reminder.isOn) {
                                note = "A note at 9 am when the next riddle is ready."
                                delay(3000)
                                note = null
                            }
                        }
                    }
                    // Offered once: when it goes (tapped, next riddle, or leaving), it is not offered again.
                    DisposableEffect(Unit) { onDispose { reminder.offerShown() } }
                }
            }
        }
    }
}

/**
 * The five-minute lesson: a step's words, a glowing house to tap, what happened, then Next. The
 * steps and words are `Tutorial`'s, which are the iOS app's.
 */
@Composable
fun LessonScreen(variant: RuleSet.Variant, settings: AppSettings, onPlay: () -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val steps = remember(variant) { Tutorial.steps(variant) }
    var index by remember { mutableIntStateOf(0) }
    key(index) {
        val step = steps[index]
        var state by remember { mutableStateOf(Tutorial.position(step, variant)) }
        var result by remember { mutableStateOf<MoveResult?>(null) }
        var done by remember { mutableStateOf(Tutorial.startsDone(step)) }
        var note by remember { mutableStateOf<String?>(null) }
        val (moving, busy, motion) = movePictures(state, result, settings)
        val glowing = Tutorial.highlightedHouse(step, done)
        val picture = if (glowing != null && !busy) moving.copy(active = glowing) else moving

        Column(Modifier.fillMaxSize().background(Theme.woodDark).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))) {
            // The step's name is the lesson's turn line, as on iOS ("Step 2 of 7 · Sowing").
            TopBar(Tutorial.turnDescription(index, variant) ?: "Learn", onBack, titleTag = TestTags.TURN_INDICATOR)
            BoardView(picture, if (done || busy) emptySet() else setOfNotNull(glowing), busy, motion = motion, onHouse = { house ->
                val blocked = Tutorial.reasonHouseIsBlocked(house, state, index, done, variant)
                if (blocked != null) {
                    note = blocked
                } else {
                    played(state, house)?.let {
                        note = null
                        result = it
                        state = it.state
                        done = true
                    }
                }
            }, modifier = Modifier.weight(1f).fillMaxWidth(), sideNames = listOf("You", "Nana"),
                showCounts = settings.labelsHouses(BoardUse.Lesson.countsSeeds), showHouseNames = settings.labelsHouses(BoardUse.Lesson.namesHouses))
            Column(
                Modifier.fillMaxWidth().background(Theme.night.copy(alpha = 0.55f)).padding(horizontal = 24.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // The lesson's words in full: what to do, then what happened.
                val after = step.afterText
                if (done && !busy && after != null) {
                    BasicText(after, Modifier.testTag("tutorial-after").semantics { liveRegion = LiveRegionMode.Polite }, style = Theme.body(16).copy(color = Theme.gold, textAlign = TextAlign.Center))
                } else {
                    BasicText(step.prompt, Modifier.testTag("lesson-prompt"), style = Theme.body(16).copy(textAlign = TextAlign.Center))
                }
                note?.let { BasicText(it, Modifier.testTag(TestTags.HINT).semantics { liveRegion = LiveRegionMode.Polite }, style = Theme.caption()) }
                Row(Modifier.defaultMinSize(minHeight = 48.dp), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.testTag("tutorial-progress").semantics(mergeDescendants = true) { contentDescription = "Step ${index + 1} of ${steps.size}" },
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (i in steps.indices) Box(Modifier.size(6.dp).clip(CircleShape).background(if (i <= index) Theme.gold else Theme.ivoryDim.copy(alpha = 0.3f)))
                    }
                    if (done && !busy) {
                        if (index + 1 < steps.size) {
                            SmallButton("Next", "btn-next-step", prominent = true) { index += 1 }
                        } else {
                            SmallButton("Play", "btn-tutorial-play", prominent = true, onClick = onPlay)
                        }
                    }
                }
            }
        }
    }
}
