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
import com.richardforjoe.oware.game.AppChannel
import com.richardforjoe.oware.game.AppVersion
import com.richardforjoe.oware.game.GameResults
import com.richardforjoe.oware.game.KeptValues
import com.richardforjoe.oware.game.Links
import com.richardforjoe.oware.game.ReviewMoments
import com.richardforjoe.oware.game.RiddleReminder
import com.richardforjoe.oware.game.SplashSchedule
import com.richardforjoe.oware.reminder.AndroidReminderScheduling
import com.richardforjoe.oware.ui.GameScreen
import com.richardforjoe.oware.ui.HomeScreen
import com.richardforjoe.oware.ui.SettingsScreen
import com.richardforjoe.oware.ui.SplashScreen
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import com.richardforjoe.oware.game.online.DemoPlayer
import com.richardforjoe.oware.game.online.OnlineApp
import com.richardforjoe.oware.game.online.OnlineConfig
import com.richardforjoe.oware.game.online.OnlineHealth
import com.richardforjoe.oware.ui.ConfirmCard
import com.richardforjoe.oware.ui.OnlineScreen
import com.richardforjoe.oware.ui.RejoinCard
import com.richardforjoe.oware.ui.invitationIntent
import kotlinx.coroutines.launch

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

    // Online play, in debug builds only (as on iOS): no other app can point a released build at
    // another relay. `relayURL`: the relay to use (`ws://10.0.2.2:8787`). `onlineDemo`: play Ama
    // through a relay inside the app. `demoResignAfter`, `demoDropAfter`: what Ama then does.
    private fun number(name: String): Int? = extras?.let { @Suppress("DEPRECATION") it.get(name) }?.toString()?.toIntOrNull()
    val relayURL: String? = if (BuildConfig.DEBUG) extras?.getString("relayURL") else null
    val onlineDemo: Boolean = BuildConfig.DEBUG && flag("onlineDemo")
    val demoScript = DemoPlayer.Script(
        resignAfter = if (BuildConfig.DEBUG) number("demoResignAfter") else null,
        dropAfter = if (BuildConfig.DEBUG) number("demoDropAfter") else null,
    )
}

class MainActivity : ComponentActivity() {
    /** An invitation link that arrives while the app is open (`onNewIntent`). */
    private var openLink: ((String) -> Unit)? = null
    private var online: OnlineApp? = null

    /** The riddle reminder is scheduled again each time the app comes to the front, so it skips a day already done. */
    private var rescheduleReminder: (() -> Unit)? = null

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.dataString?.let { openLink?.invoke(it) }
    }

    /** Is online play there? Asked as the app opens and each time it comes to the front. */
    override fun onResume() {
        super.onResume()
        online?.let { it.scope.launch { it.health.check() } }
        rescheduleReminder?.invoke()
    }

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
            KeptValues.reset(filesDir)
            OnlineApp.reset(filesDir)
        }
        // Play online: made once for the app, so a game goes on when Android makes this screen again.
        val online = OnlineApp.shared {
            OnlineApp(
                filesDir, OnlineConfig.relayURL(options.relayURL, BuildConfig.RELAY_URL), options.onlineDemo, options.demoScript,
                quiet = options.fastAnimations && options.relayURL == null, onChange = store::save,
            )
        }
        this.online = online
        // An invitation link that opened the app (not again when the phone is turned).
        val firstLink = if (savedInstanceState == null) intent?.dataString else null
        val settings = AppSettings(filesDir, testMode = options.fastAnimations, variantOverride = options.variant)
        val progress = JourneyProgress(progressStore)
        val library = PuzzleLibrary(progressStore, PuzzleLibrary.assets(assets)).also { it.variant = settings.variant }
        // "Remove animations" in the phone's own settings: moves are then shown at once.
        val animationsRemoved = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

        // The morning riddle note, the high points worth asking for a rating at, and where to rate.
        val reminder = RiddleReminder(KeptValues(filesDir, KeptValues.REMINDER), AndroidReminderScheduling(this), settings.testMode)
        rescheduleReminder = { reminder.reschedule(library.dailySolved, library.currentStreak()) }
        val results = GameResults(progress, ReviewMoments(KeptValues(filesDir, KeptValues.REVIEW), BuildConfig.VERSION_NAME))
        val playListing = Links.writeReview(BuildConfig.PLAY_STORE_ID)

        /** Opens a web page, Google Play or an email; a phone with nothing to open it with stays where it is. */
        fun open(link: String) {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }
        }
        // Decided once per launch: the full opening on the first launch of the day, a short one after.
        val splashMs = if (savedInstanceState == null && !settings.testMode && !options.resetState) {
            SplashSchedule.durationForThisLaunch(KeptValues(filesDir, KeptValues.SPLASH))
        } else {
            SplashSchedule.SHORT_MS
        }

        /** A game played to its end earns its Journey stars and counts towards a rating question, once. */
        fun finished(session: GameSession) = results.finished(session)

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
            var session by remember {
                // A game on two phones still going on is the game to show.
                mutableStateOf(online.session.takeIf { it.link != null } ?: store.load()?.let { GameSession(it, store::save, ::finished) })
            }
            val version = AppVersion.label(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toString(), AppChannel.current(BuildConfig.DEBUG))

            // An invitation whose game would take this phone out of one with someone who is there.
            var invitationToConfirm by remember { mutableStateOf<String?>(null) }

            /** Straight to Ready to play in the game the link is for, as on iOS (`RootView.openInvitation`). */
            fun openInvitation(link: String, leaving: Boolean = false) {
                // The game saved on this phone: the same as Rejoin on Home, where it says how it goes.
                if (online.play.rejoins(link)) {
                    online.play.rejoin(settings.effectiveSpeed)
                    screen = "home"
                    return
                }
                // In a game with someone who is there: ask before walking out of it.
                if (!leaving && online.play.interrupts(link)) {
                    invitationToConfirm = link
                    return
                }
                if (online.play.open(link, online.name.mine, settings.effectiveSpeed, leaving)) screen = "online"
            }
            DisposableEffect(Unit) {
                openLink = { openInvitation(it) }
                // Both ready, or back in a saved game: the board.
                online.play.lobby.onStart = {
                    session = online.session
                    screen = "game"
                }
                onDispose { openLink = null }
            }
            LaunchedEffect(Unit) { firstLink?.let { openInvitation(it) } }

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
                        current, settings,
                        onHome = {
                            // A game on two phones is over once it is left: back to the game kept before it.
                            if (current.mode is GameMode.Remote) session = store.load()?.let { GameSession(it, store::save, ::finished) }
                            screen = "home"
                        },
                        nextJourneyMatch = ::nextJourneyMatch, onJourney = { screen = "journey" },
                        review = results.review, onRate = playListing?.let { link -> { open(link) } },
                    )
                    screen == "splash" -> SplashScreen(calm = animationsRemoved, durationMs = splashMs) { if (screen == "splash") screen = "home" }
                    screen == "online" -> OnlineScreen(
                        online.play, settings, online.name,
                        onShare = { startActivity(invitationIntent(it)) },
                        onBack = { screen = "home" },
                    )
                    screen == "settings" -> SettingsScreen(
                        settings, animationsRemoved, version,
                        onLink = { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) },
                        onClose = {
                            library.variant = settings.variant
                            screen = "home"
                        },
                        reminder = reminder, riddleToday = { library.dailySolved to library.currentStreak() },
                    )
                    screen == "journey" -> JourneyScreen(progress, onBack = { screen = "home" }) { chapter, opponent ->
                        start(GameMode.JourneyMatch(chapter, opponent))
                    }
                    screen == "puzzles" -> PuzzlesScreen(library, onBack = { screen = "home" }) {
                        riddleId = it.id
                        screen = "riddle"
                    }
                    screen == "riddle" && riddle != null -> RiddleScreen(riddle, library, settings, onNext = { riddleId = it.id }, onAll = { screen = "puzzles" }, reminder = reminder)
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
                        continueTitle = current?.takeIf { !it.state.isOver && it.mode.isResumable }?.mode?.title,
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
                        onOnline = {
                            fun open() {
                                online.play.lobby.prepare()
                                screen = "online"
                            }
                            // Greyed out: the tap asks the relay again, and opens if it is there now.
                            if (!online.health.isDown) open() else online.scope.launch { if (online.health.check(force = true) == OnlineHealth.State.Up) open() }
                        },
                        onlineNote = online.health.note,
                        rejoinCard = { RejoinCard(online.play, settings.effectiveSpeed) },
                        onFeedback = {
                            open(Links.feedback(BuildConfig.PLAY_STORE_ID, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE.toString(), "Android ${android.os.Build.VERSION.RELEASE}", android.os.Build.MODEL))
                        },
                        onDifficulty = settings::chooseDifficulty,
                    )
                }
                invitationToConfirm?.let { link ->
                    ConfirmCard(
                        "Leave the game?",
                        "${online.session.opponentName} will see that you have left. This game can't be picked up again later.",
                        confirm = "Leave and join", cancel = "Keep playing",
                        onConfirm = {
                            invitationToConfirm = null
                            openInvitation(link, leaving = true)
                        },
                        onCancel = { invitationToConfirm = null },
                    )
                }
            }
        }
    }
}
