package com.richardforjoe.oware.ui

/**
 * The identifiers the end-to-end tests find things by: the same as the iOS app's accessibility
 * identifiers (apps/lelu-oware/e2e/helpers/board.ts). `TestTagsTest` holds this list to that file.
 */
object TestTags {
    const val HOME_TITLE = "home-title"
    const val CONTINUE = "btn-continue"
    const val PASS_PLAY = "btn-pass-play"
    const val PLAY_AI = "btn-play-ai"
    const val LEVEL = "btn-level"
    const val HINT_BUTTON = "btn-hint"
    const val MODE_TITLE = "mode-title"
    const val MODE_TITLE_BUTTON = "btn-mode-title"
    const val MORE = "btn-more"
    const val SETTINGS = "btn-settings"
    const val JOURNEY = "btn-journey"
    const val LEARN = "btn-learn"
    const val PUZZLES = "btn-puzzles"
    const val HERITAGE = "btn-heritage"
    const val BACK = "btn-back"
    const val BOARD = "board"
    const val TURN_INDICATOR = "turn-indicator"
    const val HINT = "hint"
    const val UNDO = "btn-undo"
    const val HOME = "btn-home"
    const val GAME_OVER_TITLE = "game-over-title"
    const val GAME_OVER_SCORE = "game-over-score"
    const val PLAY_AGAIN = "btn-play-again"
    const val HOME_OVERLAY = "btn-home-overlay"

    /** house-A1 … house-A6, house-B1 … house-B6. */
    fun house(index: Int) = "house-${if (index < 6) "A" else "B"}${index % 6 + 1}"

    /** store-A, store-B. */
    fun store(label: String) = "store-$label"

    /** level-novice … level-grandmaster on Home; game-level-novice … in a game. */
    fun level(name: String) = "level-${name.lowercase()}"
    fun gameLevel(name: String) = "game-level-${name.lowercase()}"

    /** Every identifier this build has, for the test that compares it with the iOS list. */
    val all: Set<String> = setOf(
        HOME_TITLE, CONTINUE, PASS_PLAY, PLAY_AI, LEVEL, HINT_BUTTON, MODE_TITLE, MODE_TITLE_BUTTON, MORE, SETTINGS, JOURNEY, LEARN, PUZZLES, HERITAGE, BACK, BOARD, TURN_INDICATOR, HINT, UNDO, HOME,
        GAME_OVER_TITLE, GAME_OVER_SCORE, PLAY_AGAIN, HOME_OVERLAY, store("A"), store("B"),
    ) + (0 until 12).map { house(it) }
}
