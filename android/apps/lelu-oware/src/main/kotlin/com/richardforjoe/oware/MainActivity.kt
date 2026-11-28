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
import com.richardforjoe.oware.ai.Difficulty
import com.richardforjoe.oware.game.Journey
import com.richardforjoe.oware.game.JourneyProgress
import com.richardforjoe.oware.game.ProgressStore
import com.richardforjoe.oware.game.PuzzleLibrary
import com.richardforjoe.oware.ui.HeritageScreen
import com.richardforjoe.oware.ui.JourneyScreen
import com.richardforjoe.oware.ui.LessonScreen
import com.richardforjoe.oware.ui.PuzzlesScreen
import com.richardforjoe.oware.ui.RiddleScreen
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
import com.richardforjoe.oware.ui.SplashScreen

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
        val progressStore = ProgressStore(filesDir)
        // Only on a fresh start: turning the phone must not wipe the game again.
        if (savedInstanceState == null && options.resetState) {
            store.reset()
            progressStore.reset()
            AppSettings(filesDir).reset()
        }
        val settings = AppSettings(filesDir, testMode = options.fastAnimations, variantOverride = options.variant)
        val progress = JourneyProgress(progressStore)
        val library = PuzzleLibrary(progressStore, PuzzleLibrary.assets(assets)).also { it.variant = settings.variant }
        // "Remove animations" in the phone's own settings: moves are then shown at once.
        val animationsRemoved = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

        /** A Journey game played to its end earns its stars, once. */
        fun finished(session: GameSession) {
            val mode = session.mode
            if (mode is GameMode.JourneyMatch) progress.recordResult(session.state, mode.chapter, mode.opponent)
        }

        /** The Journey match after `match`: the next opponent, or the first of the next chapter, as on iOS. */
        fun nextJourneyMatch(match: GameMode.JourneyMatch): GameMode.JourneyMatch? =
            listOf(match.copy(opponent = match.opponent + 1), GameMode.JourneyMatch(match.chapter + 1, 0)).firstOrNull { it.journeyOpponent != null }

        setContent {
            // Where the player is. Kept when the phone is turned; a riddle is kept by its id.
            // A fresh start opens on the splash; a test run and a turned phone do not.
            var screen by rememberSaveable { mutableStateOf(if (savedInstanceState == null && !settings.testMode && !options.resetState) "splash" else "home") }
            var riddleId by rememberSaveable { mutableStateOf<String?>(null) }
            // The game is saved after every move, so after the phone is turned, or the app is
            // closed and opened, it is read back as it was.
            var session by remember { mutableStateOf(store.load()?.let { GameSession(it, store::save, ::finished) }) }
            val version = "Test build ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

            fun start(mode: GameMode) {
                session = GameSession(SavedGame(OwareMatch(rules = settings.rules), mode, Random.nextLong().toULong()), store::save, ::finished)
                    .also { store.save(it.saved) }
                screen = "game"
            }

            // Test tags become resource ids, which is how Maestro and Appium find things on Android.
            Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
                val current = session
                val riddle = riddleId?.let { id -> library.puzzles.firstOrNull { it.id == id } }
                when {
                    screen == "game" && current != null -> GameScreen(
                        current, settings, onHome = { screen = "home" },
                        nextJourneyMatch = ::nextJourneyMatch, onJourney = { screen = "journey" },
                    )
                    screen == "splash" -> SplashScreen(calm = animationsRemoved) { if (screen == "splash") screen = "home" }
                    screen == "settings" -> SettingsScreen(
                        settings, animationsRemoved, version,
                        onLink = { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) },
                        onClose = {
                            library.variant = settings.variant
                            screen = "home"
                        },
                    )
                    screen == "journey" -> JourneyScreen(progress, onBack = { screen = "home" }) { chapter, opponent ->
                        start(GameMode.JourneyMatch(chapter, opponent))
                    }
                    screen == "puzzles" -> PuzzlesScreen(library, onBack = { screen = "home" }) {
                        riddleId = it.id
                        screen = "riddle"
                    }
                    screen == "riddle" && riddle != null -> RiddleScreen(riddle, library, settings, onNext = { riddleId = it.id }, onAll = { screen = "puzzles" })
                    screen == "lesson" -> LessonScreen(
                        settings.variant, settings,
                        // The lesson ends in a first game against the gentlest level, as on iOS.
                        onPlay = { start(GameMode.VersusAI(Difficulty.Beginner)) },
                        onBack = { screen = "home" },
                    )
                    screen == "heritage" -> HeritageScreen(settings.variant, onBack = { screen = "home" })
                    else -> HomeScreen(
                        variant = settings.variant,
                        difficulty = settings.difficulty,
                        continueTitle = current?.takeIf { !it.state.isOver }?.mode?.title,
                        versionLine = version,
                        onContinue = { screen = "game" },
                        onPlayComputer = { start(GameMode.VersusAI(settings.difficulty)) },
                        onPassPlay = { start(GameMode.PassAndPlay) },
                        onSettings = { screen = "settings" },
                        journeyLine = if (progress.totalStars == 0) "across Ghana" else "${progress.totalStars} stars",
                        riddlesLine = if (library.dailySolved) "today's solved" else "one a day",
                        onJourney = { screen = "journey" },
                        onPuzzles = { screen = "puzzles" },
                        onLearn = { screen = "lesson" },
                        onHeritage = { screen = "heritage" },
                        onDifficulty = settings::chooseDifficulty,
                    )
                }
            }
        }
    }
}
