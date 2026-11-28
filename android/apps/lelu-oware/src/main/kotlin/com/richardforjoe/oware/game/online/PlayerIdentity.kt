package com.richardforjoe.oware.game.online

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.richardforjoe.matchkit.online.RelayPlayer
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Who this phone is when it asks someone for another game (docs/ONLINE_PLAY.md §6). Not an
 * account, and it names nobody. The twin of the iOS `PlayerIdentity`.
 *
 * - `id` is the player number: the phones this one plays online are given it, so they can ask
 *   for another game. It stands for this copy of the app.
 * - `secret` goes only to the relay, to show that a later message comes from the phone that
 *   registered the number. Nobody who has the number can use it without the secret.
 */
data class PlayerIdentity(val id: String, val secret: String) {
    val forRelay: RelayPlayer get() = RelayPlayer(id, secret, OnlineConfig.game.name)

    companion object {
        const val KEY = "onlinePlayer"

        /**
         * This phone's, made the first time and kept with the phone's secrets. Null when it
         * cannot be kept there: a secret goes nowhere less safe, and the phone then has no
         * player number.
         */
        fun mine(secrets: SecretStore): PlayerIdentity? {
            secrets.read(KEY)?.let { kept ->
                runCatching {
                    val o = Json.parseToJsonElement(String(kept, Charsets.UTF_8)) as JsonObject
                    PlayerIdentity((o["id"] as JsonPrimitive).content, (o["secret"] as JsonPrimitive).content)
                }.getOrNull()?.takeIf { RecentPlayers.isPlayerNumber(it.id) && it.secret.isNotEmpty() }?.let { return it }
            }
            val made = new()
            val data = buildJsonObject {
                put("id", made.id)
                put("secret", made.secret)
            }.toString().toByteArray(Charsets.UTF_8)
            return if (secrets.write(data, KEY)) made else null
        }

        /** A new one: 128 random bits for the number, 256 for the secret. */
        fun new(): PlayerIdentity = PlayerIdentity(hex(16), hex(32))

        private fun hex(count: Int): String =
            ByteArray(count).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
    }
}

/**
 * Recent players: the last five people played online, newest first, so one of them can be asked
 * for another game without a new link. Kept on this phone only (docs/ONLINE_PLAY.md §6). The
 * twin of the iOS `RecentPlayers`.
 *
 * A player is known by their player number: 32 hex characters their phone made for itself and
 * gave this one during a game. It stands for their copy of the app, not for them.
 */
class RecentPlayers(folder: File, private val now: () -> Long = System::currentTimeMillis) {
    /** `id` is their player number; `lastPlayed` is in milliseconds since 1970. */
    data class Entry(val id: String, val name: String, val lastPlayed: Long)

    /** Someone whose invitations are refused. The name is kept so the block can be undone by name. */
    data class Blocked(val id: String, val name: String)

    private val file = File(folder, "recent-players.json")

    var players: List<Entry> by mutableStateOf(emptyList())
        private set
    var blocked: List<Blocked> by mutableStateOf(emptyList())
        private set

    /** This phone's own player number, so a game against yourself (two of your phones) lists nobody. */
    var me: String? = null

    init {
        read()
    }

    fun isBlocked(id: String): Boolean = blocked.any { it.id == id }

    /** A game with them has started. They go to the top; the sixth drops off. */
    fun played(with: String, name: String) {
        if (!isPlayerNumber(with) || with == me || isBlocked(with)) return
        val trimmed = name.trim()
        players = (listOf(Entry(with, trimmed.ifEmpty { UNNAMED }, now())) + players.filter { it.id != with }).take(LIMIT)
        save()
    }

    fun remove(id: String) {
        players = players.filter { it.id != id }
        save()
    }

    /** Off the list, and not listed again. */
    fun block(id: String) {
        if (!isPlayerNumber(id) || isBlocked(id)) return
        val name = players.firstOrNull { it.id == id }?.name ?: UNNAMED
        players = players.filter { it.id != id }
        blocked = blocked + Blocked(id, name)
        save()
    }

    fun unblock(id: String) {
        blocked = blocked.filter { it.id != id }
        save()
    }

    private fun save() {
        val text = buildJsonObject {
            put("players", buildJsonArray {
                players.forEach {
                    add(buildJsonObject {
                        put("id", it.id)
                        put("name", it.name)
                        put("lastPlayed", it.lastPlayed)
                    })
                }
            })
            put("blocked", buildJsonArray {
                blocked.forEach {
                    add(buildJsonObject {
                        put("id", it.id)
                        put("name", it.name)
                    })
                }
            })
        }.toString()
        writeWhole(file, text.toByteArray(Charsets.UTF_8))
    }

    /** A file that cannot be read is an empty list. */
    private fun read() {
        val root = try {
            if (file.isFile) Json.parseToJsonElement(file.readText()) as? JsonObject else null
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } ?: return
        fun rows(key: String) = (root[key] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
        players = rows("players").mapNotNull {
            Entry(it.text("id") ?: return@mapNotNull null, it.text("name") ?: UNNAMED, (it["lastPlayed"] as? JsonPrimitive)?.longOrNull ?: 0)
        }
        blocked = rows("blocked").mapNotNull { Blocked(it.text("id") ?: return@mapNotNull null, it.text("name") ?: UNNAMED) }
    }

    companion object {
        const val LIMIT = 5
        const val UNNAMED = "A friend"

        /** 32 lowercase hex characters, as the relay asks. */
        fun isPlayerNumber(text: String): Boolean = text.length == 32 && text.all { it in '0'..'9' || it in 'a'..'f' }
    }
}
