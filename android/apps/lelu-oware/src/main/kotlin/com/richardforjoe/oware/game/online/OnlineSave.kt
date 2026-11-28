package com.richardforjoe.oware.game.online

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.richardforjoe.matchkit.PeerID
import com.richardforjoe.matchkit.RoomSave
import com.richardforjoe.matchkit.online.OnlineTransport
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * Small secrets kept on this phone: behind the Android Keystore in the app (`KeystoreSecrets`),
 * memory in tests. The twin of the iOS `SecretStore`.
 */
interface SecretStore {
    fun read(key: String): ByteArray?

    /** False if it could not be kept. */
    fun write(data: ByteArray, key: String): Boolean

    fun remove(key: String)
}

/** Secrets in memory, for tests. */
class MemorySecrets : SecretStore {
    private val kept = mutableMapOf<String, ByteArray>()

    /** As when the Keystore cannot be used. */
    @Volatile
    var refusesWrites = false

    override fun read(key: String): ByteArray? = synchronized(kept) { kept[key] }

    override fun write(data: ByteArray, key: String): Boolean = synchronized(kept) {
        if (refusesWrites) return false
        kept[key] = data
        true
    }

    override fun remove(key: String) {
        synchronized(kept) { kept.remove(key) }
    }
}

/**
 * Secrets in plain files, for the demo player only (`onlineDemo`). Its relay is inside the app,
 * so its tokens open nothing. The twin of the iOS `DemoSecrets`.
 */
class DemoSecrets(private val folder: File) : SecretStore {
    private fun file(key: String) = File(folder, key)

    override fun read(key: String): ByteArray? = try {
        file(key).takeIf { it.isFile }?.readBytes()
    } catch (_: IOException) {
        null
    }

    override fun write(data: ByteArray, key: String): Boolean = writeWhole(file(key), data)

    override fun remove(key: String) {
        file(key).delete()
    }
}

/** Written beside the file and moved into place, so a crash half-way never leaves half a file. */
internal fun writeWhole(file: File, data: ByteArray): Boolean = try {
    file.parentFile?.mkdirs()
    val draft = File(file.parentFile, file.name + ".new")
    draft.writeBytes(data)
    if (draft.renameTo(file)) {
        true
    } else {
        file.delete()
        draft.renameTo(file)
    }
} catch (_: IOException) {
    false
}

/**
 * An online game as a phone keeps it, to come back to after the app was closed
 * (docs/ONLINE_PLAY.md §5): where it is, this phone's seat in it, the match so far and who the
 * other player is. The tokens in `relay` and `room` are secrets: whoever holds them is this seat.
 */
data class OnlineSave(
    /** The game's code, and this phone's place in it at the relay. */
    val relay: OnlineTransport.Seat,
    /** This phone's seat among the phones, and the names. */
    val room: RoomSave,
    val table: OwareTable,
    val opponentName: String,
) {
    val code: String get() = relay.code

    /** 0 made the game (its phone is in charge and plays South), 1 joined it. */
    val seat: Int get() = room.seat
}

/**
 * Where the online game is kept: the game in a file, its tokens with the phone's secrets. One
 * game at a time, as there is one board. The twin of the iOS `OnlineSaves`.
 */
class OnlineSaves(folder: File, private val secrets: SecretStore) {
    private val file = File(folder, FILE_NAME)

    /** The game to come back to, if there is one. */
    var current: OnlineSave? by mutableStateOf(load())
        private set

    /** For the relay (`rejoin(code, token)`), and for the other phone (the room's seat tokens). */
    private data class Tokens(val relay: String, val room: Map<Int, UUID>) {
        fun encoded(): ByteArray = buildJsonObject {
            put("relay", relay)
            put("room", buildJsonObject { room.forEach { (seat, token) -> put(seat.toString(), token.toString().uppercase()) } })
        }.toString().toByteArray(Charsets.UTF_8)

        companion object {
            fun decode(data: ByteArray): Tokens? = runCatching {
                val o = Json.parseToJsonElement(String(data, Charsets.UTF_8)) as JsonObject
                val room = o["room"] as JsonObject
                Tokens((o["relay"] as JsonPrimitive).content, room.entries.associate { it.key.toInt() to UUID.fromString((it.value as JsonPrimitive).content) })
            }.getOrNull()
        }
    }

    private fun tokens(game: OnlineSave) = Tokens(game.relay.token, game.room.tokens)

    private fun load(): OnlineSave? {
        val tokens = secrets.read(SECRETS_KEY)?.let(Tokens::decode) ?: return null
        return runCatching {
            val o = Json.parseToJsonElement(file.readText()) as JsonObject
            fun text(key: String) = (o[key] as JsonPrimitive).content
            fun int(key: String) = (o[key] as JsonPrimitive).intOrNull!!
            val names = (o["names"] as JsonObject).entries.associate { it.key.toInt() to (it.value as JsonPrimitive).content }
            OnlineSave(
                relay = OnlineTransport.Seat(text("code"), PeerID(text("peer")), tokens.relay),
                room = RoomSave(int("seat"), names, tokens.room, int("sequence")),
                table = OwareTableCoder.decode(o.getValue("table")),
                opponentName = text("opponentName"),
            )
        }.getOrNull()
    }

    /**
     * Keeps the game as it now stands. Where the secrets cannot be kept nothing is kept: a game
     * without its tokens cannot be gone back to.
     */
    fun save(game: OnlineSave) {
        if (game == current) return
        val tokens = tokens(game)
        if (tokens != current?.let(::tokens) && !secrets.write(tokens.encoded(), SECRETS_KEY)) return
        // Everything but the tokens.
        val kept = buildJsonObject {
            put("code", game.relay.code)
            put("peer", game.relay.peer.raw)
            put("seat", game.room.seat)
            put("names", buildJsonObject { game.room.names.forEach { (seat, name) -> put(seat.toString(), name) } })
            put("sequence", game.room.sequence)
            put("table", OwareTableCoder.encode(game.table))
            put("opponentName", game.opponentName)
        }.toString()
        if (!writeWhole(file, kept.toByteArray(Charsets.UTF_8))) return
        current = game
    }

    /** The game is over, or left, or gone: nothing to come back to. */
    fun clear() {
        file.delete()
        secrets.remove(SECRETS_KEY)
        current = null
    }

    companion object {
        const val FILE_NAME = "online-game.json"

        /** The secret that holds the saved game's tokens. */
        const val SECRETS_KEY = "onlineGame"
    }
}
