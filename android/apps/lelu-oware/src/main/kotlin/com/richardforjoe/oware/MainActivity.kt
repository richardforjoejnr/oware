package com.richardforjoe.oware

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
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
import com.richardforjoe.oware.game.GameMode
import com.richardforjoe.oware.game.GameSession
import com.richardforjoe.oware.game.SavedGame
import kotlin.random.Random
import com.richardforjoe.oware.game.GameStore
import com.richardforjoe.oware.ui.GameScreen
import com.richardforjoe.oware.ui.HomeScreen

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
        if (savedInstanceState == null) {
            if (options.resetState) store.reset()
            options.variant?.let { store.variant = it }
        }

        setContent {
            var variant by remember { mutableStateOf(store.variant) }
            var inGame by rememberSaveable { mutableStateOf(false) }
            // The game is saved after every move, so after the phone is turned, or the app is
            // closed and opened, it is read back as it was.
            var difficulty by remember { mutableStateOf(store.difficulty) }
            var session by remember { mutableStateOf(store.load()?.let { GameSession(it, store::save) }) }

            // Test tags become resource ids, which is how Maestro and Appium find things on Android.
            Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
                val current = session
                if (inGame && current != null) {
                    GameScreen(current, options.fastAnimations, onHome = { inGame = false })
                } else {
                    fun start(mode: GameMode) {
                        val rules = if (variant == RuleSet.Variant.NamNam) RuleSet.namNam else RuleSet.abapa
                        session = GameSession(SavedGame(OwareMatch(rules = rules), mode, Random.nextLong().toULong()), store::save).also { store.save(it.saved) }
                        inGame = true
                    }
                    HomeScreen(
                        variant = variant,
                        difficulty = difficulty,
                        continueTitle = current?.takeIf { !it.state.isOver }?.mode?.title,
                        versionLine = "Test build ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        onContinue = { inGame = true },
                        onPlayComputer = { start(GameMode.VersusAI(difficulty)) },
                        onPassPlay = { start(GameMode.PassAndPlay) },
                        onVariant = {
                            variant = it
                            store.variant = it
                        },
                        onDifficulty = {
                            difficulty = it
                            store.difficulty = it
                        },
                    )
                }
            }
        }
    }
}
