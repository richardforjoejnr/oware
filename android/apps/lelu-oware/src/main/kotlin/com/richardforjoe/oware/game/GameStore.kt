package com.richardforjoe.oware.game

import com.richardforjoe.oware.engine.OwareMatch
import com.richardforjoe.oware.engine.RuleSet
import java.io.File
import java.io.IOException

/**
 * The game in progress and the chosen rules, kept as small files in the app's own folder. A file
 * that cannot be read (damaged, or written by a newer version) is treated as no file: the app
 * opens on Home instead of failing.
 */
class GameStore(private val folder: File) {
    private val gameFile get() = File(folder, "game.json")
    private val rulesFile get() = File(folder, "rules.txt")

    fun save(match: OwareMatch) = write(gameFile, match.encoded())

    /** The saved game, whether or not it has ended. */
    fun load(): OwareMatch? {
        val text = read(gameFile) ?: return null
        return try {
            OwareMatch.decode(text)
        } catch (_: OwareMatch.Refused) {
            null
        }
    }

    fun clear() {
        gameFile.delete()
    }

    var variant: RuleSet.Variant
        get() = read(rulesFile)?.trim()?.let { RuleSet.Variant.fromRawValue(it) } ?: RuleSet.Variant.Abapa
        set(value) = write(rulesFile, value.rawValue)

    /** Everything this app has saved (`resetState`, for tests). */
    fun reset() {
        gameFile.delete()
        rulesFile.delete()
    }

    private fun read(file: File): String? = try {
        if (file.isFile) file.readText() else null
    } catch (_: IOException) {
        null
    }

    /** Written beside the file and moved into place, so a crash half-way never leaves half a file. */
    private fun write(file: File, text: String) {
        try {
            folder.mkdirs()
            val draft = File(folder, file.name + ".new")
            draft.writeText(text)
            if (!draft.renameTo(file)) {
                file.delete()
                draft.renameTo(file)
            }
        } catch (_: IOException) {
            // A full disk loses the save, not the game being played.
        }
    }
}
