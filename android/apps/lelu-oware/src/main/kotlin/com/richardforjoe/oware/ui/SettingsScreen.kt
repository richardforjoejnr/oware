package com.richardforjoe.oware.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.richardforjoe.oware.engine.RuleSet
import androidx.compose.runtime.rememberCoroutineScope
import com.richardforjoe.oware.game.AppSettings
import com.richardforjoe.oware.game.Links
import com.richardforjoe.oware.game.RiddleReminder
import kotlinx.coroutines.launch

/** A switch drawn in the house style: brass when on. The whole row is the control. */
@Composable
fun SettingToggle(title: String, tag: String, on: Boolean, note: String? = null, onChange: (Boolean) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag(tag)
                .toggleable(value = on, role = Role.Switch, onValueChange = onChange),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(title, Modifier.weight(1f), style = Theme.body())
            Box(
                Modifier.size(width = 50.dp, height = 30.dp).clip(CircleShape)
                    .background(if (on) Theme.brass else Theme.emberLight)
                    .border(1.dp, Theme.barkLight, CircleShape),
            ) {
                Box(Modifier.offset(x = if (on) 22.dp else 2.dp, y = 2.dp).size(26.dp).clip(CircleShape).background(Theme.bone))
            }
        }
        if (note != null) BasicText(note, style = Theme.caption())
    }
}

/** One choice from a few, side by side: the chosen one in brass. */
@Composable
fun <T> SettingChoice(title: String, tag: String, options: List<Pair<T, String>>, chosen: T, onChoose: (T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BasicText(title, style = Theme.body())
        val shape = RoundedCornerShape(10.dp)
        Row(Modifier.fillMaxWidth().testTag(tag).selectableGroup().clip(shape).background(Theme.ember).border(1.dp, Theme.barkLight, shape)) {
            for ((value, label) in options) {
                val selected = value == chosen
                Box(
                    Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .background(if (selected) Theme.bark else Theme.ember)
                        .testTag("$tag-${label.lowercase()}")
                        .selectable(selected = selected, role = Role.RadioButton) { onChoose(value) },
                    contentAlignment = Alignment.Center,
                ) { BasicText(label, style = Theme.caption(15).copy(color = if (selected) Theme.goldLight else Theme.ivoryDim)) }
            }
        }
    }
}

/**
 * Settings, over Home, as on iOS: the same rows with the same words, less the ones Android does
 * not have yet (board themes, online play, usage stats).
 */
@Composable
fun SettingsScreen(
    settings: AppSettings,
    /** True when the phone's own "Remove animations" is on. */
    animationsRemoved: Boolean,
    versionLine: String,
    onLink: (String) -> Unit,
    onClose: () -> Unit,
    /** The morning riddle note; null leaves its switch out. */
    reminder: RiddleReminder? = null,
    /** Whether today's riddle is solved, and the streak, for the note that is scheduled when the switch goes on. */
    riddleToday: () -> Pair<Boolean, Int> = { false to 0 },
) {
    BackHandler(onBack = onClose)
    val scope = rememberCoroutineScope()
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Theme.ember, Theme.night))).windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier.widthIn(max = 440.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText("Settings", Modifier.weight(1f).semantics { heading() }, style = Theme.title(30))
                Box(
                    Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag("btn-settings-done").clickable(role = Role.Button, onClick = onClose).padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) { BasicText("Done", style = Theme.body().copy(color = Theme.goldLight)) }
            }

            SettingChoice(
                "Rules for new games", "setting-rules",
                listOf(RuleSet.Variant.NamNam to "Nam-Nam", RuleSet.Variant.Abapa to "Abapa"), settings.variant, settings::chooseVariant,
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SettingChoice(
                    "Sowing speed", "setting-speed",
                    AppSettings.AnimationSpeed.entries.map { it to it.label }, settings.animationSpeed, settings::chooseAnimationSpeed,
                )
                if (animationsRemoved) {
                    BasicText(
                        "Remove animations is on in Android Settings: moves are shown at once.",
                        Modifier.testTag("setting-speed-note"), style = Theme.caption(),
                    )
                }
            }
            SettingToggle("Sound", "setting-sound", settings.soundEnabled, "Sounds follow your phone's media volume.", settings::chooseSound)
            SettingToggle("Haptics", "setting-haptics", settings.hapticsEnabled, onChange = settings::chooseHaptics)
            SettingToggle(
                "House names and seed counts", "setting-house-labels", settings.showHouseLabels,
                "A1…B6 and the number by each house. Always shown in the lesson and riddles; the stores always show the score.",
                settings::chooseHouseLabels,
            )
            if (reminder != null) {
                SettingToggle(
                    "Daily riddle reminder", "setting-riddle-reminder", reminder.isOn,
                    if (reminder.denied) {
                        "Notifications are off for Lelu Oware. Turn them on in the phone's Settings app, under Notifications."
                    } else {
                        "A note at 9 am when today's riddle is ready, skipped once you've solved it."
                    },
                ) { on ->
                    if (on) {
                        val (solved, streak) = riddleToday()
                        scope.launch { reminder.turnOn(solvedToday = solved, streak = streak) }
                    } else {
                        reminder.turnOff()
                    }
                }
            }

            BasicText("Lelu Oware · ${if (settings.variant == RuleSet.Variant.NamNam) "Nam-Nam" else "Abapa"} rules", style = Theme.caption())
            BasicText(versionLine, Modifier.testTag("app-version"), style = Theme.caption(12))
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                for ((label, tag, url) in listOf(
                    Triple("Privacy policy", "link-privacy", Links.PRIVACY),
                    Triple("Support", "link-support", Links.SUPPORT),
                )) {
                    Box(
                        Modifier.defaultMinSize(minHeight = 48.dp).testTag(tag).clickable(role = Role.Button) { onLink(url) },
                        contentAlignment = Alignment.Center,
                    ) { BasicText(label, style = Theme.caption(14).copy(color = Theme.goldLight)) }
                }
            }
        }
    }
}
