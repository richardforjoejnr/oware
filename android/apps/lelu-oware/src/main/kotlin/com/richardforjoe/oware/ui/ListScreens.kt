package com.richardforjoe.oware.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import com.richardforjoe.oware.R
import androidx.compose.foundation.layout.size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.richardforjoe.oware.ai.Puzzle
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.HeritageContent
import com.richardforjoe.oware.game.Journey
import com.richardforjoe.oware.game.JourneyProgress
import com.richardforjoe.oware.game.PuzzleLibrary

/** A page you scroll and can leave: the dark ground, a top bar, and a column no wider than a phone. */
@Composable
private fun Page(onBack: () -> Unit, trailing: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Theme.ember, Theme.night))).windowInsetsPadding(WindowInsets.safeDrawing)) {
        TopBar("", onBack, trailing = trailing)
        Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopStart) {
            Column(Modifier.widthIn(max = 560.dp).padding(start = 32.dp, end = 32.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(26.dp)) { content() }
        }
    }
}

/** The Journey: chapters across Ghana, each with its opponents and the stars won from them. */
@Composable
fun JourneyScreen(progress: JourneyProgress, onBack: () -> Unit, onMatch: (chapter: Int, opponent: Int) -> Unit) {
    Page(onBack, trailing = {
        BasicText("${progress.totalStars} ★", Modifier.testTag("journey-stars").padding(end = 16.dp), style = Theme.caption(15).copy(color = Theme.gold))
    }) {
        BasicText("Journey", Modifier.testTag("journey-title").semantics { heading() }, style = Theme.title(34))
        Journey.chapters.forEachIndexed { index, chapter ->
            val unlocked = progress.isReached(index)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    ChapterMedallion(chapter.id, unlocked, finished = chapter.opponents.all { progress.stars(it) > 0 })
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        BasicText(chapter.title, style = Theme.body(22).copy(color = if (unlocked) Theme.ivory else Theme.ivoryDim.copy(alpha = 0.6f)))
                        BasicText(chapter.region, style = Theme.caption())
                    }
                }
                BasicText(chapter.blurb, style = Theme.caption(14))
                if (unlocked) {
                    chapter.opponents.forEachIndexed { oIndex, opponent ->
                        val stars = progress.stars(opponent)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("opponent-${opponent.id}")
                                .semantics(mergeDescendants = true) { contentDescription = "${opponent.name}, ${opponent.role}, $stars stars" }
                                .clickable(role = Role.Button) { onMatch(index, oIndex) },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                BasicText(opponent.name, style = Theme.body(18))
                                BasicText(opponent.role, style = Theme.caption())
                            }
                            BasicText("★".repeat(stars) + "☆".repeat(3 - stars), style = Theme.caption(14).copy(color = Theme.gold))
                        }
                    }
                }
            }
        }
    }
}

/** Ananse's riddles: today's, then every riddle by kind, the solved ones in gold. */
@Composable
fun PuzzlesScreen(library: PuzzleLibrary, onBack: () -> Unit, onPuzzle: (Puzzle) -> Unit) {
    Page(onBack) {
        BasicText("Ananse's riddles", Modifier.testTag("puzzles-title").semantics { heading() }, style = Theme.title(34))
        library.daily?.let { daily ->
            WoodPlank("Today's riddle", if (library.dailySolved) "solved" else daily.kind.title, "btn-daily", prominent = !library.dailySolved) { onPuzzle(daily) }
        }
        for (kind in Puzzle.Kind.entries) {
            val list = library.puzzles(kind)
            if (list.isEmpty()) continue
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                    BasicText(kind.title, style = Theme.body(20))
                    BasicText("${library.solvedCount(kind)} of ${list.size}", style = Theme.caption())
                }
                BasicText(kind.instruction, style = Theme.caption())
                // Six to a row, as on iOS; each at least 48 dp tall.
                for (row in list.withIndex().chunked(6)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for ((i, puzzle) in row) {
                            val solved = library.isSolved(puzzle)
                            Box(
                                Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (solved) Theme.gold else Theme.ember)
                                    .testTag("puzzle-${puzzle.id}")
                                    .semantics { contentDescription = "${kind.title} ${i + 1}${if (solved) ", solved" else ""}" }
                                    .clickable(role = Role.Button) { onPuzzle(puzzle) },
                                contentAlignment = Alignment.Center,
                            ) { BasicText("${i + 1}", style = Theme.caption(15).copy(color = if (solved) Theme.night else Theme.ivory)) }
                        }
                        repeat(6 - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

/** Rules & heritage: how the game is played under the chosen rules, and where it comes from. */
@Composable
fun HeritageScreen(variant: RuleSet.Variant, onBack: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(HeritageContent.Tab.Rules) }
    Page(onBack) {
        val shape = RoundedCornerShape(10.dp)
        Row(Modifier.fillMaxWidth().selectableGroup().clip(shape).background(Theme.ember)) {
            for (option in HeritageContent.Tab.entries) {
                val selected = option == tab
                Box(
                    Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .background(if (selected) Theme.bark else Theme.ember)
                        .testTag("tab-${option.rawValue.lowercase()}")
                        .selectable(selected = selected, role = Role.Tab) { tab = option },
                    contentAlignment = Alignment.Center,
                ) { BasicText(option.rawValue, style = Theme.caption(15).copy(color = if (selected) Theme.goldLight else Theme.ivoryDim)) }
            }
        }
        val blocks = if (tab == HeritageContent.Tab.Rules) HeritageContent.rules(variant) else HeritageContent.heritage
        Column(Modifier.testTag("heritage-text"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (block in blocks) {
                when (block) {
                    // The page's title carries the iOS identifier: rules-title or heritage-title.
                    is HeritageContent.Block.Heading -> BasicText(
                        block.text,
                        (if (block === blocks.firstOrNull { it is HeritageContent.Block.Heading }) Modifier.testTag(if (tab == HeritageContent.Tab.Rules) "rules-title" else "heritage-title") else Modifier).semantics { heading() },
                        style = Theme.title(30),
                    )
                    is HeritageContent.Block.Sub -> BasicText(block.text, Modifier.padding(top = 8.dp).semantics { heading() }, style = Theme.body(20).copy(color = Theme.goldLight))
                    is HeritageContent.Block.Para -> BasicText(block.text, style = Theme.body(16))
                    is HeritageContent.Block.Note -> BasicText(block.text, style = Theme.caption())
                    // The pictures arrive with the shared art; until then their place is kept by their description.
                    is HeritageContent.Block.Picture -> HeritagePicture(block)
                }
            }
        }
    }
}

/** A picture in the heritage text, when the app has it (the shared art); its description either way. */
@Composable
private fun HeritagePicture(block: HeritageContent.Block.Picture) {
    val context = LocalContext.current
    val name = block.name.lowercase().replace('-', '_')
    val id = listOf(name, "heritage_$name").firstNotNullOfOrNull { candidate ->
        context.resources.getIdentifier(candidate, "drawable", context.packageName).takeIf { it != 0 }
    }
    if (id != null) {
        Image(painterResource(id), contentDescription = block.text, Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.FillWidth)
    }
}

/** A chapter's carved medallion: grey and faint until the chapter is reached, with a lock; a mark when it is won. */
@Composable
private fun ChapterMedallion(id: String, unlocked: Boolean, finished: Boolean) {
    val context = LocalContext.current
    val picture = context.resources.getIdentifier("chapter_${id.lowercase().replace('-', '_')}", "drawable", context.packageName)
    Box(Modifier.size(84.dp), contentAlignment = Alignment.BottomEnd) {
        if (picture != 0) {
            Image(
                painterResource(picture), contentDescription = null, Modifier.fillMaxSize(),
                alpha = if (unlocked) 1f else 0.55f,
                colorFilter = if (unlocked) null else ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.15f) }),
            )
        }
        val mark = if (!unlocked) R.drawable.chapter_locked else if (finished) R.drawable.chapter_done else null
        if (mark != null) Image(painterResource(mark), contentDescription = null, Modifier.size(30.dp))
    }
}
