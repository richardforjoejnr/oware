package com.richardforjoe.oware.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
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
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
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
        verticalArrangement = Arrangement.Center,
    ) {
        BasicText(title, style = Theme.body(20).copy(color = if (prominent) Theme.goldLight else Theme.bone))
        BasicText(subtitle, style = Theme.caption())
    }
}

/**
 * Home: the title, one dominant thing to do, and More. This first Android build has one way to
 * play (two players, one phone); the computer, the Journey, riddles and online play follow in
 * the order of docs/ANDROID.md §8.
 */
@Composable
fun HomeScreen(
    variant: RuleSet.Variant,
    canContinue: Boolean,
    versionLine: String,
    onContinue: () -> Unit,
    onPlay: () -> Unit,
    onVariant: (RuleSet.Variant) -> Unit,
) {
    var more by rememberSaveable { mutableStateOf(false) }
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Theme.ember, Theme.night)))
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        // A centred column no wider than a phone, on any screen.
        Column(
            Modifier
                .widthIn(max = 440.dp)
                .fillMaxSize()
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
            // The Kente line: a thin stripe, an accent and no more.
            Row(Modifier.padding(vertical = 10.dp).height(3.dp).widthIn(max = 120.dp).fillMaxWidth().clip(RoundedCornerShape(2.dp))) {
                for (colour in listOf(Theme.gold, Theme.kenteRed, Theme.kenteGreen)) Box(Modifier.weight(1f).fillMaxSize().background(colour))
            }
            BasicText(
                "Oware · ${if (variant == RuleSet.Variant.NamNam) "Nam-Nam" else "Abapa"} rules · a game of Ghana",
                style = Theme.caption().copy(textAlign = TextAlign.Center),
            )
            Spacer(Modifier.height(12.dp))

            if (canContinue) {
                WoodPlank("Continue", "Pass & Play", TestTags.CONTINUE, prominent = true, onClick = onContinue)
                WoodPlank("New game", "two players, one board", TestTags.PASS_PLAY, onClick = onPlay)
            } else {
                WoodPlank("Play", "two players, one board", TestTags.PASS_PLAY, prominent = true, onClick = onPlay)
            }
            WoodPlank("More", if (more) "hide the rules" else "choose the rules", TestTags.MORE) { more = !more }
            if (more) {
                WoodPlank(
                    "Abapa", "the tournament game: capture twos and threes, first to 25", TestTags.RULES_ABAPA,
                    selected = variant == RuleSet.Variant.Abapa,
                ) { onVariant(RuleSet.Variant.Abapa) }
                WoodPlank(
                    "Nam-Nam", "the roaming game: sow on from where you land, capture fours, win houses", TestTags.RULES_NAM_NAM,
                    selected = variant == RuleSet.Variant.NamNam,
                ) { onVariant(RuleSet.Variant.NamNam) }
            }
            Spacer(Modifier.height(20.dp))
            BasicText(versionLine, style = Theme.caption().copy(textAlign = TextAlign.Center))
        }
    }
}
