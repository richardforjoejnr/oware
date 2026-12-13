package com.richardforjoe.oware.ui

/**
 * The identifiers the end-to-end tests find things by: the same as the iOS app's accessibility
 * identifiers (ios/apps/lelu-oware/e2e/helpers/board.ts). `TestTagsTest` holds this list to that file.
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

    /**
     * Play online: the iOS app's identifiers (`NearbyView`, `GameView`, `HomeView`). Those that
     * say "nearby" are shared with nearby play on iOS, and kept so one test finds both apps.
     */
    object Online {
        // Home.
        const val OPEN = "btn-online"
        const val REJOIN = "btn-rejoin"
        const val REJOIN_STATUS = "rejoin-status"
        const val REJOIN_PROBLEM = "rejoin-problem"
        const val REJOIN_PROBLEM_OK = "btn-rejoin-problem-ok"
        const val LEAVE_SAVED = "btn-leave-saved"

        // The lobby.
        const val TITLE = "nearby-title"
        const val RULES = "nearby-rules"
        const val NAME_FIELD = "nearby-name-field"
        const val START = "btn-start-online"
        const val JOIN_WITH_CODE = "btn-join-with-code"
        const val CODE_FIELD = "online-code-field"
        const val JOIN = "btn-join-online"
        const val PASTE = "btn-paste-code"
        const val CODE = "online-code"
        const val SHARE = "btn-share-code"
        const val ASKED = "online-asked"
        const val WAITING = "nearby-waiting"
        const val CANCEL = "btn-cancel"
        const val REFUSED = "nearby-refused"
        const val PLAYER_ME = "nearby-player-me"
        const val PLAYER_OTHER = "nearby-player-other"
        const val GAME_NOTE = "nearby-game-note"
        const val RULES_HINT = "nearby-rules-hint"
        const val RULES_DIFFER = "nearby-rules-differ"
        const val READY = "btn-ready"
        const val NOT_NOW = "btn-not-now"
        const val RECENT_EMPTY = "recent-empty"
        fun recentPlayer(name: String) = "recent-player-$name"
        fun playAgain(name: String) = "btn-play-again-$name"

        /** Android only: iOS has Remove from list in a menu. */
        fun recentRemove(name: String) = "btn-recent-remove-$name"

        // The game.
        const val END_GAME = "btn-end-game"
        const val RECONNECT_BANNER = "reconnect-banner"
        const val LEAVE_RECONNECTING = "btn-leave-reconnecting"
        const val GONE = "nearby-gone"
        const val GONE_DETAIL = "nearby-gone-detail"
        const val KEEP_WAITING = "btn-keep-waiting"
        const val FINISH_COMPUTER = "btn-finish-computer"
        const val LEAVE = "btn-leave-nearby"
        const val REMATCH = "btn-rematch"
        const val REMATCH_NOT_NOW = "btn-rematch-not-now"
        const val REMATCH_STATUS = "rematch-status"
        const val REMATCH_REQUEST = "rematch-request"
        const val REMATCH_NOTE = "rematch-note"

        /** Android only: the questions iOS asks with its own dialogs (Leave the game? End the game?). */
        const val CONFIRM = "confirm-card"
        const val CONFIRM_MESSAGE = "confirm-message"
        const val CONFIRM_YES = "btn-confirm"
        const val CONFIRM_NO = "btn-confirm-cancel"
    }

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
