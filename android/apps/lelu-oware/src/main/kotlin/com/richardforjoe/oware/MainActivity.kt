package com.richardforjoe.oware

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.AppSettings
import com.richardforjoe.oware.game.GameMode
import com.richardforjoe.oware.game.GameSession
import com.richardforjoe.oware.game.SavedGame
import kotlin.random.Random
import com.richardforjoe.oware.game.GameStore
import com.richardforjoe.oware.ui.GameScreen
import com.richardforjoe.oware.ui.HomeScreen
import com.richardforjoe.oware.ui.SettingsScreen

/**
 * Options a test passes when it starts the app, the same names as on iOS: `fastAnimations`
 * (moves are shown at once), `rules` (`abapa` or `namnam`) and `resetState` (start clean).
 * Maestro and Appium pass them as intent extras, as text or as true/false.
 */
class LaunchOptions(intent: Intent?) {
    private val extras = intent?.extras

    private fun flag(name: String): Boolean {
        @Suppress("DEPRECATION")
        val value = extras?.get(name) ?: return false
        return value == true || value.toString().lowercase() in setOf("true", "yes", "1")
    }

    val fastAnimations: Boolean = flag("fastAnimations")
    val resetState: Boolean = flag("resetState")
    val variant: RuleSet.Variant? = extras?.getString("rules")?.lowercase()?.let {
        if (it.startsWith("nam")) RuleSet.Variant.NamNam else if (it == "abapa") RuleSet.Variant.Abapa else null
    }
}

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        // The wood runs under the system bars; their icons are light, for a dark screen.
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        val options = LaunchOptions(intent)
        val store = GameStore(filesDir)
        // Only on a fresh start: turning the phone must not wipe the game again.
        if (savedInstanceState == null && options.resetState) {
            store.reset()
            AppSettings(filesDir).reset()
        }
        val settings = AppSettings(filesDir, testMode = options.fastAnimations, variantOverride = options.variant)
        // "Remove animations" in the phone's own settings: moves are then shown at once.
        val animationsRemoved = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

        setContent {
            var inGame by rememberSaveable { mutableStateOf(false) }
            var inSettings by rememberSaveable { mutableStateOf(false) }
            // The game is saved after every move, so after the phone is turned, or the app is
            // closed and opened, it is read back as it was.
            var session by remember { mutableStateOf(store.load()?.let { GameSession(it, store::save) }) }
            val version = "Test build ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

            // Test tags become resource ids, which is how Maestro and Appium find things on Android.
            Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
                val current = session
                if (inGame && current != null) {
                    GameScreen(current, settings, onHome = { inGame = false })
                } else if (inSettings) {
                    SettingsScreen(
                        settings, animationsRemoved, version,
                        onLink = { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) },
                        onClose = { inSettings = false },
                    )
                } else {
                    fun start(mode: GameMode) {
                        session = GameSession(SavedGame(OwareMatch(rules = settings.rules), mode, Random.nextLong().toULong()), store::save).also { store.save(it.saved) }
                        inGame = true
                    }
                    HomeScreen(
                        variant = settings.variant,
                        difficulty = settings.difficulty,
                        continueTitle = current?.takeIf { !it.state.isOver }?.mode?.title,
                        versionLine = version,
                        onContinue = { inGame = true },
                        onPlayComputer = { start(GameMode.VersusAI(settings.difficulty)) },
                        onPassPlay = { start(GameMode.PassAndPlay) },
                        onSettings = { inSettings = true },
                        onDifficulty = settings::chooseDifficulty,
                    )
                }
            }
        }
    }
}
