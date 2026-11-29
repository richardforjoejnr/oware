package com.richardforjoe.oware.ui

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.richardforjoe.matchkit.RoomCode
import com.richardforjoe.oware.board.sideColor
import com.richardforjoe.oware.engine.Player
import com.richardforjoe.oware.engine.RuleSet
import com.richardforjoe.oware.game.AppSettings
import com.richardforjoe.oware.game.online.DemoPlayer
import com.richardforjoe.oware.game.online.OnlineConfig
import com.richardforjoe.oware.game.online.OnlineLobby
import com.richardforjoe.oware.game.online.OnlineName
import com.richardforjoe.oware.game.online.OnlinePlay
import com.richardforjoe.oware.game.online.RecentPlayers
import kotlinx.coroutines.launch

/**
 * What Android's share sheet is handed for an invitation: the words, then the link, as one
 * message. The same words and the same link as the iOS app shares.
 */
fun invitationText(code: String): String = OnlineConfig.invitation(code) + "\n" + OnlineConfig.joinLink(code)

/** Android's share sheet with the invitation in it. */
fun invitationIntent(code: String): Intent = Intent.createChooser(
    Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, invitationText(code)),
    null,
)

/** A button of the Play online screens: gold for the thing to do, wood for the others. At least 48 dp. */
@Composable
fun OnlineButton(
    title: String,
    tag: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    /** What TalkBack says, when the title alone is not enough ("Not now, Kofi"). */
    label: String? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 52.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(shape)
            .background(if (primary) Theme.gold else Theme.wood)
            .border(1.dp, if (primary) Theme.goldLight else Theme.gold.copy(alpha = 0.6f), shape)
            .testTag(tag)
            .semantics { if (label != null) contentDescription = label }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { BasicText(title, style = Theme.body(20).copy(color = if (primary) Theme.night else Theme.ivory, textAlign = TextAlign.Center)) }
}

@Composable
private fun SectionLabel(text: String) {
    BasicText(text.uppercase(), Modifier.semantics { heading() }, style = Theme.caption(13))
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Theme.ember).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) { content() }
}

@Composable
private fun Detail(title: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        BasicText(title, Modifier.weight(1f), style = Theme.body().copy(color = Theme.ivoryDim))
        BasicText(value, style = Theme.body())
    }
}

/** A box to type in, with the app's look. `hint` shows while it is empty. */
@Composable
private fun Field(
    value: String,
    hint: String,
    tag: String,
    label: String,
    modifier: Modifier = Modifier,
    code: Boolean = false,
    onDone: () -> Unit = {},
    onChange: (String) -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    val style = if (code) Theme.body(24).copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold) else Theme.body()
    // The whole box is the text field, so a tap anywhere in it (52 dp tall) puts the cursor there:
    // the hint and the typed text are drawn inside the field's own frame.
    BasicTextField(
        value, onChange,
        modifier
            .defaultMinSize(minHeight = 52.dp)
            .clip(shape)
            .background(Theme.night.copy(alpha = 0.6f))
            .border(1.dp, Theme.ivoryDim.copy(alpha = 0.35f), shape)
            .testTag(tag)
            .semantics { contentDescription = label },
        textStyle = style,
        singleLine = true,
        cursorBrush = SolidColor(Theme.gold),
        keyboardOptions = KeyboardOptions(
            capitalization = if (code) KeyboardCapitalization.Characters else KeyboardCapitalization.Words,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        decorationBox = { text ->
            Box(Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) BasicText(hint, style = style.copy(color = Theme.ivoryDim.copy(alpha = 0.5f)))
                text()
            }
        },
    )
}

/** What the phone's clipboard holds, as text. */
private fun pasted(context: Context): String? =
    context.getSystemService(ClipboardManager::class.java)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()

/**
 * Play online: invite a friend (a code and a link to send), or join with a code; then Ready to
 * play on both phones. The same structure, words and identifiers as the online side of the iOS
 * `NearbyView` (the identifiers say "nearby" because the iOS screen is shared with nearby play).
 *
 * @param onShare opens Android's share sheet with the invitation to the game with this code.
 */
@Composable
fun OnlineScreen(online: OnlinePlay, settings: AppSettings, name: OnlineName, onShare: (String) -> Unit, onBack: () -> Unit) {
    val lobby = online.lobby
    val scope = rememberCoroutineScope()
    val back = {
        lobby.cancel()
        onBack()
    }
    BackHandler(onBack = back)
    var variant by rememberSaveable { mutableStateOf(settings.variant) }
    val rules = RuleSet(variant = variant)
    var typedName by rememberSaveable { mutableStateOf(name.saved ?: "") }
    // The code being typed, and whether Join with code was tapped, so its box is showing.
    var typedCode by rememberSaveable { mutableStateOf("") }
    var enteringCode by rememberSaveable { mutableStateOf(false) }
    // Invite a friend was tapped, so the share sheet opens as soon as there is a code.
    var inviting by remember { mutableStateOf(false) }
    val phase = lobby.phase

    // The share sheet, the moment the game has its code. Not for the demo player, who needs no
    // invitation (and a test could not put the sheet away).
    LaunchedEffect(lobby.roomCode, phase) {
        val code = lobby.roomCode
        if (phase != OnlineLobby.Phase.Waiting) {
            inviting = false
        } else if (inviting && code != null) {
            inviting = false
            if (!lobby.isDemo) onShare(code)
        }
    }

    fun joinTyped() {
        if (lobby.join(typedCode, name.mine, settings.effectiveSpeed)) typedCode = ""
    }

    Column(Modifier.fillMaxSize().background(Theme.night).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            Box(
                Modifier.size(48.dp).testTag(TestTags.BACK).semantics { contentDescription = "Back" }.clickable(role = Role.Button, onClick = back),
                contentAlignment = Alignment.Center,
            ) { BasicText("‹", style = Theme.title(28).copy(color = Theme.ivoryDim)) }
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BasicText(
                        when (phase) {
                            OnlineLobby.Phase.Waiting -> "Your game is ready"
                            OnlineLobby.Phase.Ready -> "Ready to play"
                            else -> "Play online"
                        },
                        Modifier.testTag(TestTags.Online.TITLE).semantics { heading() },
                        style = Theme.title(34),
                    )
                    if (phase == OnlineLobby.Phase.Lobby) {
                        BasicText("Two phones, anywhere. Invite a friend with a link; they tap it and they are in.", style = Theme.caption(15))
                    }
                }
                if (lobby.isDemo) {
                    BasicText(
                        "Demo: ${DemoPlayer.NAME} joins the game you start, on a pretend phone inside this one. Nothing leaves this phone.",
                        style = Theme.caption(14),
                    )
                }
                when (phase) {
                    OnlineLobby.Phase.Lobby, OnlineLobby.Phase.Playing -> {
                        // A. Start a game.
                        Card {
                            SectionLabel("Start a game")
                            SettingChoice(
                                "Rules", TestTags.Online.RULES,
                                listOf(RuleSet.Variant.Abapa to "Abapa", RuleSet.Variant.NamNam to "Nam-Nam"), variant,
                            ) { variant = it }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                BasicText("Your name", Modifier.weight(1f), style = Theme.body())
                                Field(typedName, OnlineLobby.DEFAULT_NAME, TestTags.Online.NAME_FIELD, "Your name", Modifier.width(190.dp)) {
                                    typedName = it.take(OnlineName.MAX_LENGTH)
                                    name.save(it)
                                }
                            }
                            BasicText("You move first. Your name is shown only to the friend who joins.", style = Theme.caption(13))
                            OnlineButton("Invite a friend", TestTags.Online.START, Modifier.fillMaxWidth(), primary = true) {
                                // One tap makes the game and opens the share sheet with its link.
                                inviting = true
                                lobby.start(name.mine, rules, settings.effectiveSpeed)
                            }
                        }
                        online.recent?.let { RecentPlayersList(it) { player -> online.playAgain(player, name.mine, rules, settings.effectiveSpeed) } }
                        // The link is how a friend gets in; typing a code is the fallback, one tap away.
                        if (!enteringCode) {
                            OnlineButton("Join with code", TestTags.Online.JOIN_WITH_CODE, Modifier.fillMaxWidth()) { enteringCode = true }
                        } else {
                            val context = LocalContext.current
                            Card {
                                SectionLabel("Join with code")
                                BasicText("If they sent you a link, tap it. Or enter their code, or paste their message here.", style = Theme.caption(13))
                                Field(
                                    typedCode, "Their code", TestTags.Online.CODE_FIELD, "Their code, six letters and numbers",
                                    Modifier.fillMaxWidth(), code = true, onDone = ::joinTyped,
                                ) { typedCode = it }
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    OnlineButton(
                                        "Join game", TestTags.Online.JOIN, Modifier.weight(1f), primary = true,
                                        enabled = RoomCode.fromPasted(typedCode) != null, onClick = ::joinTyped,
                                    )
                                    OnlineButton("Paste", TestTags.Online.PASTE) {
                                        pasted(context)?.let { typedCode = RoomCode.fromPasted(it)?.text ?: it }
                                    }
                                }
                            }
                        }
                    }
                    OnlineLobby.Phase.Waiting -> {
                        online.askedNote?.let {
                            BasicText(
                                it,
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Theme.wood).padding(16.dp)
                                    .testTag(TestTags.Online.ASKED).semantics { liveRegion = LiveRegionMode.Polite },
                                style = Theme.body(),
                            )
                        }
                        // The code in large letters, with the invitation to send, once the relay has made the room.
                        val code = lobby.roomCode
                        val spelled = code?.let { RoomCode(it)?.spelledOut }
                        if (code != null && spelled != null) {
                            Card {
                                BasicText("Your code", style = Theme.caption(13))
                                BasicText(
                                    code,
                                    Modifier.testTag(TestTags.Online.CODE).semantics { contentDescription = "Your code: $spelled" },
                                    style = Theme.title(40).copy(color = Theme.gold, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, letterSpacing = 6.sp),
                                )
                                OnlineButton("Send the invitation", TestTags.Online.SHARE, Modifier.fillMaxWidth(), primary = true) { onShare(code) }
                            }
                        }
                        BasicText(
                            if (code == null) "Getting a code…" else "Waiting for your friend to join…",
                            Modifier.testTag(TestTags.Online.WAITING).semantics { liveRegion = LiveRegionMode.Polite },
                            style = Theme.body(),
                        )
                        Card {
                            Detail("Rules", OnlineLobby.rulesName(rules))
                            Detail("Who starts", "You")
                            Detail("Your name", name.mine)
                        }
                        OnlineButton("Cancel", TestTags.Online.CANCEL, Modifier.fillMaxWidth()) { lobby.cancel() }
                    }
                    OnlineLobby.Phase.Ready -> {
                        // D. Ready to play.
                        val mine = if (lobby.isCreator) Player.South else Player.North
                        val opponent = lobby.opponent
                        PlayerTile(name.mine, mine, if (lobby.iAmReady) "Ready" else "Connected", lobby.iAmReady, isMe = true)
                        if (opponent != null) {
                            val status = when {
                                opponent.isReady -> "Ready"
                                !opponent.isConnected -> "Connecting…"
                                lobby.isCreator && !lobby.iAmReady -> "Wants to play"
                                else -> "Connected"
                            }
                            PlayerTile(opponent.name, mine.opponent, status, opponent.isReady, isMe = false)
                        }
                        if (lobby.gameNote.isNotEmpty()) {
                            // Which game this is, where nobody can miss it: the two phones may be set to
                            // different rules, and the game follows whoever started it.
                            Card {
                                BasicText(lobby.gameNote, Modifier.testTag(TestTags.Online.GAME_NOTE), style = Theme.body())
                                lobby.gameVariant?.let { game ->
                                    BasicText(OnlineLobby.rulesHint(game), Modifier.testTag(TestTags.Online.RULES_HINT), style = Theme.caption(14))
                                    OnlineLobby.rulesDiffer(game, settings.variant, opponent?.name, lobby.isCreator)?.let {
                                        BasicText(it, Modifier.testTag(TestTags.Online.RULES_DIFFER), style = Theme.caption(14).copy(color = Theme.gold))
                                    }
                                }
                            }
                        }
                        if (lobby.iAmReady) {
                            BasicText(
                                "Waiting for ${opponent?.name ?: OnlineLobby.OTHER_PLAYER}…",
                                Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = Theme.body(),
                            )
                        }
                        OnlineButton("Ready", TestTags.Online.READY, Modifier.fillMaxWidth(), primary = true, enabled = lobby.canPressReady) {
                            scope.launch { lobby.ready() }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (lobby.canSayNotNow && opponent != null) {
                                OnlineButton("Not now", TestTags.Online.NOT_NOW, Modifier.weight(1f), label = "Not now, ${opponent.name}") {
                                    scope.launch { lobby.notNow() }
                                }
                            }
                            OnlineButton("Cancel", TestTags.Online.CANCEL, Modifier.weight(1f)) { lobby.cancel() }
                        }
                    }
                    is OnlineLobby.Phase.Refused -> {
                        BasicText(phase.reason, Modifier.testTag(TestTags.Online.REFUSED).semantics { liveRegion = LiveRegionMode.Polite }, style = Theme.body())
                        OnlineButton("Back", TestTags.Online.CANCEL, Modifier.fillMaxWidth()) { lobby.cancel() }
                    }
                }
            }
        }
    }
}

/**
 * A player on the Ready screen, in their side's colour (gold for whoever made the game, red for
 * whoever joined, on both phones). Not a control. Read as one: who, which side (said, not only
 * shown in colour), and where they are.
 */
@Composable
private fun PlayerTile(name: String, side: Player, status: String, ready: Boolean, isMe: Boolean) {
    val colour = sideColor(side)
    Row(
        Modifier
            .fillMaxWidth()
            .height(72.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Theme.ember)
            .testTag(if (isMe) TestTags.Online.PLAYER_ME else TestTags.Online.PLAYER_OTHER)
            .clearAndSetSemantics { contentDescription = tileLabel(name, side, status, isMe) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.width(5.dp).fillMaxHeight().background(colour))
        Box(Modifier.size(34.dp).clip(CircleShape).background(colour), contentAlignment = Alignment.Center) {
            BasicText(name.take(1), style = Theme.body().copy(color = Theme.night))
        }
        Column(Modifier.weight(1f)) {
            BasicText(name, style = Theme.body(20))
            BasicText(if (isMe) "You · $status" else status, style = Theme.caption(14))
        }
        BasicText(if (ready) "✓" else "", Modifier.padding(end = 16.dp), style = Theme.title(24).copy(color = Theme.goldLight))
    }
}

/** "You, Ama, gold side, Ready". */
fun tileLabel(name: String, side: Player, status: String, isMe: Boolean): String =
    "${if (isMe) "You, " else ""}$name, ${if (side == Player.South) "gold" else "red"} side, $status"

/**
 * The last few people played online, each with Play again. Nothing here says whether they are
 * online now: the app does not know.
 */
@Composable
private fun RecentPlayersList(recent: RecentPlayers, onPlayAgain: (RecentPlayers.Entry) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Recent players")
        if (recent.players.isEmpty()) {
            BasicText(
                "People you play online are listed here, so you can ask them again without a new link.",
                Modifier.testTag(TestTags.Online.RECENT_EMPTY), style = Theme.caption(13),
            )
        } else {
            for (player in recent.players) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Theme.wood).padding(start = 14.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BasicText(player.name, Modifier.weight(1f).testTag(TestTags.Online.recentPlayer(player.name)), style = Theme.body())
                    OnlineButton("Play again", TestTags.Online.playAgain(player.name), label = "Play ${player.name} again") { onPlayAgain(player) }
                    OnlineButton("Remove", TestTags.Online.recentRemove(player.name), label = "Remove ${player.name} from list") { recent.remove(player.id) }
                }
            }
            BasicText(
                "Play again sends them a notification. It reaches them only if they have turned invitations on; if they do not join, send the link.",
                style = Theme.caption(13),
            )
        }
    }
}
