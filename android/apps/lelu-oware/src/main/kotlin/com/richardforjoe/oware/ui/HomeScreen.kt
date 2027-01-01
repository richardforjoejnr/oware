package com.richardforjoe.oware.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import com.richardforjoe.oware.R
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.richardforjoe.oware.ai.Difficulty
import com.richardforjoe.oware.engine.RuleSet

/** A wooden plank with a title and a line under it: the app's button, as on iOS (`WoodPlank`). */
@Composable
fun WoodPlank(
    title: String,
    subtitle: String,
    tag: String,
    modifier: Modifier = Modifier,
    prominent: Boolean = false,
    selected: Boolean? = null,
    /** A carved icon from the shared art (`R.drawable.wood_…`), shown before the words. */
    icon: Int? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier

            .fillMaxWidth()
            .heightIn(min = if (prominent) 64.dp else 56.dp)
            .clip(shape)
            .background(Brush.verticalGradient(if (prominent) listOf(Theme.barkLight, Theme.bark) else listOf(Theme.emberLight, Theme.ember)))
            .border(1.dp, if (prominent || selected == true) Theme.brass else Theme.barkLight, shape)
            .testTag(tag)
            .semantics { if (selected != null) this.selected = selected }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon != null) Image(painterResource(icon), contentDescription = null, Modifier.size(30.dp))
        Column(verticalArrangement = Arrangement.Center) {
            BasicText(title, style = Theme.body(20).copy(color = if (prominent) Theme.goldLight else Theme.bone))
            BasicText(subtitle, style = Theme.caption())
        }
    }
}

/** The four levels in a row, the chosen one in gold and underlined, as on iOS. */
@Composable
fun LevelRow(current: Difficulty, tag: (String) -> String, modifier: Modifier = Modifier, onPick: (Difficulty) -> Unit) {
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (level in Difficulty.menuLevels) {
            val chosen = level == current.menuLevel
            Box(
                Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag(tag(level.displayName))
                    .semantics { selected = chosen }
                    .clickable(role = Role.Button) { onPick(level) }
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    level.displayName,
                    style = Theme.caption(14).copy(
                        color = if (chosen) Theme.gold else Theme.ivoryDim,
                        textDecoration = if (chosen) TextDecoration.Underline else null,
                    ),
                )
            }
        }
    }
}

/**
 * Home: the title, one dominant thing to do (Continue, or Play against the computer), and More.
 * The same order as the iOS Home. The Journey, riddles, the lesson and online play follow in the
 * order of docs/ANDROID.md §8.
 */
@Composable
fun HomeScreen(
    variant: RuleSet.Variant,
    difficulty: Difficulty,
    /** The line under Continue ("vs Novice", "Pass & Play"), or null when there is no game to go back to. */
    continueTitle: String?,
    versionLine: String,
    onContinue: () -> Unit,
    onPlayComputer: () -> Unit,
    onPassPlay: () -> Unit,
    onSettings: () -> Unit,
    /** The lines under Journey and Riddles ("12 stars", "today's solved"). */
    journeyLine: String = "across Ghana",
    riddlesLine: String = "one a day",
    onJourney: () -> Unit = {},
    onPuzzles: () -> Unit = {},
    onLearn: () -> Unit = {},
    onHeritage: () -> Unit = {},
    /** Play online, first under More; null leaves it out. */
    onOnline: (() -> Unit)? = null,
    /** Under Play online while it cannot be used ("resting just now · tap to check again"). */
    onlineNote: String? = null,
    /** An online game from before the app was closed: the Rejoin card (`RejoinCard`). */
    rejoinCard: @Composable () -> Unit = {},
    /** Rate Lelu Oware, last under More; null leaves it out. */
    onFeedback: (() -> Unit)? = null,
    onDifficulty: (Difficulty) -> Unit,
) {
    var more by rememberSaveable { mutableStateOf(false) }
    var levels by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Theme.night), contentAlignment = Alignment.TopCenter) {
        // The ground the board sits on, as on iOS, darkened so the words read.
        Image(painterResource(R.drawable.ground), contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Theme.night.copy(alpha = 0.55f), Theme.night.copy(alpha = 0.88f)))))
        // A centred column no wider than a phone, on any screen.
        Column(
            Modifier
                .widthIn(max = 440.dp)
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(24.dp))
            BasicText(
                "Lelu Oware",
                Modifier.testTag(TestTags.HOME_TITLE).semantics { heading() },
                style = Theme.title().copy(textAlign = TextAlign.Center),
            )
            BasicText("Akwaaba · welcome", style = Theme.body().copy(color = Theme.ivoryDim))
            // Three colours: a thin stripe, an accent and no more.
            Row(Modifier.padding(vertical = 10.dp).height(3.dp).widthIn(max = 120.dp).fillMaxWidth().clip(RoundedCornerShape(2.dp))) {
                for (colour in listOf(Theme.gold, Theme.kenteRed, Theme.kenteGreen)) Box(Modifier.weight(1f).fillMaxSize().background(colour))
            }
            BasicText(
                "Oware · ${if (variant == RuleSet.Variant.NamNam) "Nam-Nam" else "Abapa"} rules · a game of Ghana",
                style = Theme.caption().copy(textAlign = TextAlign.Center),
            )
            Spacer(Modifier.height(12.dp))

            rejoinCard()
            if (continueTitle != null) {
                WoodPlank("Continue", continueTitle, TestTags.CONTINUE, prominent = true, icon = R.drawable.wood_play, onClick = onContinue)
                WoodPlank("New game", "against ${difficulty.displayName}", TestTags.PLAY_AI, icon = R.drawable.wood_plus, onClick = onPlayComputer)
            } else {
                WoodPlank("Play", "against ${difficulty.displayName}", TestTags.PLAY_AI, prominent = true, icon = R.drawable.wood_play, onClick = onPlayComputer)
            }
            Box(
                Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag(TestTags.LEVEL)
                    .semantics { contentDescription = "Opponent level, ${difficulty.displayName}" }
                    .clickable(role = Role.Button) { levels = !levels }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) { BasicText(if (levels) "Change level ▴" else "Change level ▾", style = Theme.caption(14)) }
            if (levels) {
                LevelRow(difficulty, TestTags::level) {
                    onDifficulty(it)
                    levels = false
                }
            }

            WoodPlank("Journey", journeyLine, TestTags.JOURNEY, icon = R.drawable.wood_map, onClick = onJourney)
            WoodPlank("Riddles", riddlesLine, TestTags.PUZZLES, icon = R.drawable.wood_riddle, onClick = onPuzzles)
            WoodPlank("Learn", "the five-minute lesson", TestTags.LEARN, icon = R.drawable.wood_book, onClick = onLearn)

            val moreLine = if (onOnline != null) "online, two players, rules" else "two players, the rules, settings"
            WoodPlank("More", if (more) "show less" else moreLine, TestTags.MORE, icon = R.drawable.wood_more) { more = !more }
            if (more) {
                if (onOnline != null) {
                    // Greyed out while the relay is down or resting; a tap asks again.
                    WoodPlank(
                        "Play online", onlineNote ?: "a friend, anywhere", TestTags.Online.OPEN,
                        Modifier.alpha(if (onlineNote != null) 0.55f else 1f), icon = R.drawable.wood_people, onClick = onOnline,
                    )
                }
                WoodPlank("Pass & Play", "two players, one board", TestTags.PASS_PLAY, icon = R.drawable.wood_people, onClick = onPassPlay)
                WoodPlank("Rules & heritage", "how it is played", TestTags.HERITAGE, icon = R.drawable.wood_info, onClick = onHeritage)
                WoodPlank("Settings", "sound, speed, board", TestTags.SETTINGS, icon = R.drawable.wood_gear, onClick = onSettings)
                if (onFeedback != null) WoodPlank("Rate Lelu Oware", "a review helps others find it", "btn-feedback", icon = R.drawable.wood_star, onClick = onFeedback)
            }
            Spacer(Modifier.height(20.dp))
            BasicText(versionLine, style = Theme.caption().copy(textAlign = TextAlign.Center))
        }
    }
}
