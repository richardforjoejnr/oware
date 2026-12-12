package com.richardforjoe.oware

import com.richardforjoe.oware.game.ProgressStore
import com.richardforjoe.oware.game.PuzzleLibrary
import com.richardforjoe.oware.engine.RuleSet
import java.io.File
import java.nio.file.Files

/**
 * Everything a test touches is its own: a fresh folder for what is saved. No test reads what
 * another wrote, so they pass in any order. The twin of the iOS `TestSupport`.
 */
object TestSupport {
    /** The top of the repository, found by walking up from wherever the tests run. */
    val repo: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "ios/apps/lelu-oware/Oware/Sources").isDirectory && File(it, "android").isDirectory }
            ?: error("the repository was not found above ${File("").absolutePath}")
    }

    /** A file of the iOS app, by its path under ios/apps/lelu-oware. */
    fun ios(path: String): File = File(repo, "ios/apps/lelu-oware/$path").also { check(it.isFile) { "no $it" } }

    /** The puzzle files as the Android app ships them. */
    val assets: File get() = File(repo, "android/apps/lelu-oware/src/main/assets/${PuzzleLibrary.ASSET_FOLDER}")

    fun folder(): File = Files.createTempDirectory("lelu-oware-test").toFile()

    fun store(): ProgressStore = ProgressStore(folder())

    /** A library of the shipped riddles with nothing solved, or one that shares `store`. */
    fun library(store: ProgressStore = store(), variant: RuleSet.Variant = RuleSet.Variant.Abapa): PuzzleLibrary =
        PuzzleLibrary(store, PuzzleLibrary.folder(assets)).also { it.variant = variant }
}
