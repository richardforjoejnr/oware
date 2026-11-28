package com.richardforjoe.oware.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.richardforjoe.oware.R
import com.richardforjoe.oware.game.SplashSchedule
import kotlinx.coroutines.delay

/** How long the carved map is shown on the first start of the day: inside the 1.2–1.8 s the design allows. */
const val SPLASH_MS = SplashSchedule.FULL_MS

/**
 * The carved map of Ghana with the game's name, for a moment on a fresh start, as on iOS. With
 * the phone's animations removed the name is simply there.
 */
@Composable
fun SplashScreen(calm: Boolean, durationMs: Long = SPLASH_MS, onFinished: () -> Unit) {
    var titleShown by remember { mutableStateOf(calm) }
    val titleAlpha by animateFloatAsState(if (titleShown) 1f else 0f, tween(if (calm) 0 else 500), label = "splash title")
    LaunchedEffect(Unit) {
        titleShown = true
        delay(durationMs)
        onFinished()
    }
    Box(Modifier.fillMaxSize().background(Theme.night)) {
        Image(painterResource(R.drawable.splash_map), contentDescription = null, Modifier.fillMaxSize().clearAndSetSemantics { }, contentScale = ContentScale.Crop)
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Theme.night.copy(alpha = 0.35f), 0.25f to Color.Transparent, 0.6f to Color.Transparent, 1f to Theme.night.copy(alpha = 0.92f)),
            ),
        )
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(bottom = 56.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText("Lelu Oware", Modifier.testTag("splash-title").alpha(titleAlpha), style = Theme.title(46).copy(color = Theme.bone))
            BasicText("Ghana's game", Modifier.alpha(titleAlpha), style = Theme.caption(15))
        }
    }
}
