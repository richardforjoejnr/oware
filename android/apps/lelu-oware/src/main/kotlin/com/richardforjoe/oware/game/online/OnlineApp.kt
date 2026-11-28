package com.richardforjoe.oware.game.online

import com.richardforjoe.matchkit.online.OkHttpRelaySocket
import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.GameSession
import com.richardforjoe.oware.game.SavedGame
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Everything Play online needs in the app, made once and kept as long as the app is: a game on
 * two phones outlives the screen that started it, and the activity when Android makes it again.
 * On iOS these are made in `OwareApp` and handed down the views.
 *
 * Everything here lives on the main thread.
 *
 * @param folder the app's own folder (`filesDir`).
 * @param relayURL where the relay is (`OnlineConfig.relayURL`).
 * @param demo play against Ama through a relay inside the app (`onlineDemo`); nothing leaves the phone.
 * @param quiet a test launch: the relay is not asked whether it is there.
 * @param onChange keeps a game carried on against the computer, as any other game is kept.
 */
class OnlineApp(
    folder: File,
    relayURL: String,
    demo: Boolean = false,
    script: DemoPlayer.Script = DemoPlayer.Script(),
    quiet: Boolean = false,
    onChange: (SavedGame) -> Unit = {},
) {
    private val context = Dispatchers.Main

    /** For work that belongs to no one game: asking whether the relay is there. */
    val scope = CoroutineScope(context + SupervisorJob())

    /** The board for games on two phones. */
    val session = GameSession(SavedGame(OwareMatch(rules = RuleSet.abapa)), onChange)

    /** The name this phone plays under. */
    val name = OnlineName(folder)

    /** The demo player's game keeps its tokens apart, in plain files: its relay is inside the app. */
    private val secrets: SecretStore = if (demo) DemoSecrets(File(folder, DEMO_FOLDER)) else KeystoreSecrets(File(folder, SECRETS_FOLDER))
    private val dial = OkHttpRelaySocket.dial(relayURL)
    private val network =
        if (demo) OnlineNetwork.demo(context, script) else OnlineNetwork(dial, OnlineConfig.installID(secrets, DemoSecrets(File(folder, PLAIN_FOLDER))), context)

    val health = OnlineHealth(dial, fixed = if (demo || quiet) OnlineHealth.State.Up else null)

    val play = OnlinePlay(
        session, network, context,
        saves = OnlineSaves(folder, secrets),
        identity = PlayerIdentity.mine(secrets),
        recent = RecentPlayers(folder),
    )

    companion object {
        private const val SECRETS_FOLDER = "online-secrets"
        private const val DEMO_FOLDER = "online-demo"
        private const val PLAIN_FOLDER = "online"

        private var made: OnlineApp? = null

        /** The app's own, made the first time it is asked for. */
        fun shared(make: () -> OnlineApp): OnlineApp = made ?: make().also { made = it }

        /** Forget everything online play has kept on this phone (`resetState`, for tests). */
        fun reset(folder: File) {
            made = null
            File(folder, OnlineSaves.FILE_NAME).delete()
            File(folder, "recent-players.json").delete()
            File(folder, "online-name.txt").delete()
            for (name in listOf(SECRETS_FOLDER, DEMO_FOLDER, PLAIN_FOLDER)) File(folder, name).deleteRecursively()
        }
    }
}
