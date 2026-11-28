package com.richardforjoe.oware.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.richardforjoe.oware.game.AppSettings
import com.richardforjoe.oware.sound.Haptics
import com.richardforjoe.oware.sound.MoveFeedback
import com.richardforjoe.oware.sound.SoundPlayer

/**
 * Sound and touch for a screen with a board: the seed clicks, the capture, the end of the game.
 * Each follows its switch in Settings as it is at that moment, and a test run is silent. The
 * sounds are loaded once for the screen and let go when it leaves.
 */
@Composable
fun rememberMoveFeedback(settings: AppSettings): MoveFeedback {
    val context = LocalContext.current.applicationContext
    val view = LocalView.current
    // A test run makes no sound at all, so it loads none.
    val sound = remember { if (settings.testMode) null else SoundPlayer(context) { settings.effectiveSound } }
    val haptics = remember(view) { Haptics(view) { settings.effectiveHaptics } }
    DisposableEffect(Unit) { onDispose { sound?.release() } }
    return remember(sound, haptics) { MoveFeedback(sound, haptics) }
}
