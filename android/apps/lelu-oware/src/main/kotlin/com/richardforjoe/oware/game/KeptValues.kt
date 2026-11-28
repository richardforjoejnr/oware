package com.richardforjoe.oware.game

import java.io.File
import java.io.IOException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull

/**
 * A few small values kept in one file, under the names the iOS app keeps them in UserDefaults
 * (`riddleReminder.on`, `review.wins`, `splashFullShownOn`). Each thing that remembers has its
 * own file, so none writes over another's.
 *
 * A file that cannot be read is treated as no file, and a full disk loses the value, not the game.
 */
class KeptValues(private val folder: File, private val name: String) {
    private val file get() = File(folder, name)
    private var values: Map<String, JsonPrimitive> = read()

    fun long(key: String): Long? = values[key]?.takeIf { !it.isString }?.longOrNull
    fun int(key: String): Int = long(key)?.toInt() ?: 0
    fun bool(key: String): Boolean = values[key]?.takeIf { !it.isString }?.booleanOrNull ?: false
    fun string(key: String): String? = values[key]?.takeIf { it.isString }?.content

    operator fun set(key: String, value: Long) = put(key, JsonPrimitive(value))
    operator fun set(key: String, value: Int) = put(key, JsonPrimitive(value))
    operator fun set(key: String, value: Boolean) = put(key, JsonPrimitive(value))
    operator fun set(key: String, value: String) = put(key, JsonPrimitive(value))

    fun remove(key: String) {
        values = values - key
        write()
    }

    private fun put(key: String, value: JsonPrimitive) {
        values = values + (key to value)
        write()
    }

    private fun read(): Map<String, JsonPrimitive> = try {
        val json = if (file.isFile) Json.parseToJsonElement(file.readText()) as? JsonObject else null
        json.orEmpty().mapNotNull { (key, value) -> (value as? JsonPrimitive)?.let { key to it } }.toMap()
    } catch (_: IOException) {
        emptyMap()
    } catch (_: SerializationException) {
        emptyMap()
    }

    /** Written beside the file and moved into place, so a crash half-way never leaves half a file. */
    private fun write() {
        try {
            folder.mkdirs()
            val draft = File(folder, "$name.new")
            draft.writeText(JsonObject(values).toString())
            if (!draft.renameTo(file)) {
                file.delete()
                draft.renameTo(file)
            }
        } catch (_: IOException) {
            // A full disk loses the value, not the game.
        }
    }

    companion object {
        const val SPLASH = "splash.json"
        const val REMINDER = "reminder.json"
        const val REVIEW = "review.json"

        /** The riddle note waiting for its alarm (`AndroidReminderScheduling`). */
        const val REMINDER_NOTE = "reminder-note.json"

        /** Forget everything kept this way (`resetState`, for tests). */
        fun reset(folder: File) {
            for (name in listOf(SPLASH, REMINDER, REVIEW, REMINDER_NOTE)) File(folder, name).delete()
        }
    }
}
