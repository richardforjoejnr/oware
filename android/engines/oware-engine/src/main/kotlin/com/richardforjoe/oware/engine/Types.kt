package com.richardforjoe.oware.engine

// The twin of ios/packages/OwareEngine (Player, RuleSet, GameOutcome, Move). Names follow the Swift
// ones so a change can be read across. Both engines are held to shared/vectors/oware.

/**
 * One of the two players. South sits nearest houses 0–5 (notation A1–A6), north nearest houses
 * 6–11 (B1–B6). Sowing runs in increasing house index, wrapping from 11 back to 0.
 */
enum class Player(val rawValue: Int) {
    South(0),
    North(1);

    val opponent: Player get() = if (this == South) North else South

    /** The houses of this player's row. Under Nam-Nam ownership is `GameState.territory` instead. */
    val houseRange: IntRange get() = if (this == South) 0..5 else 6..11

    fun owns(house: Int): Boolean = house in houseRange

    /** Notation prefix: "A" for south, "B" for north. */
    val label: String get() = if (this == South) "A" else "B"

    companion object {
        fun fromLabel(label: String): Player? = when (label.uppercase()) {
            "A" -> South
            "B" -> North
            else -> null
        }

        fun fromRawValue(value: Int): Player? = entries.firstOrNull { it.rawValue == value }
    }
}

/** Configurable rule variants. The default is Abapa, the tournament version of Oware. */
data class RuleSet(
    val variant: Variant = Variant.Abapa,
    val grandSlam: GrandSlamRule = GrandSlamRule.ForfeitCapture,
    /** If the opponent has no seeds, the mover must play a move that gives them seeds when possible. */
    val mustFeed: Boolean = true,
    /** Seeds needed to win outright (25 of 48). */
    val winningSeeds: Int = 25,
    /** When the same position (houses and side to move) occurs this many times, the game or round ends. */
    val repetitionLimit: Int = 3,
    /** Nam-Nam only: rounds are capped so a perfectly balanced pair cannot play for ever. */
    val maxRounds: Int = 20,
) {
    /** What happens when a move would capture every seed on the opponent's side. */
    enum class GrandSlamRule(val rawValue: String) {
        /** The move is legal but the capture is forfeited (international tournament rule; default). */
        ForfeitCapture("forfeitCapture"),

        /** The move is not allowed at all. */
        IllegalMove("illegalMove"),

        /** The capture stands and the game ends; the mover also keeps the seeds on their own side. */
        CaptureEndsGame("captureEndsGame");

        companion object {
            fun fromRawValue(value: String): GrandSlamRule? = entries.firstOrNull { it.rawValue == value }
        }
    }

    /** Which game is being played. */
    enum class Variant(val rawValue: String) {
        /** Tournament Oware: sow once, capture opponent houses brought to 2 or 3, first to 25 wins. */
        Abapa("abapa"),

        /**
         * Nam-Nam: relay sowing; a house brought to four is captured (your own territory at any
         * point, the opponent's only with your last seed); when a capture leaves four seeds on
         * the board the capturer takes them and the round ends; seeds won become territory for
         * the next round; the game ends when one player owns all twelve houses.
         */
        NamNam("namNam");

        companion object {
            fun fromRawValue(value: String): Variant? = entries.firstOrNull { it.rawValue == value }
        }
    }

    companion object {
        /** Abapa, "the proper version" used for adult and competition play. */
        val abapa = RuleSet()

        /** The children's game of Ghana's coast and the Caribbean. */
        val namNam = RuleSet(variant = Variant.NamNam)
    }
}

enum class GameEndReason(val rawValue: String) {
    /** A player reached the winning number of seeds. */
    ReachedWinningSeeds("reachedWinningSeeds"),

    /** All 48 seeds have been captured. The engine never gives this; kept to match the Swift engine. */
    BoardEmpty("boardEmpty"),

    /** The mover could not give the opponent any seeds; the mover kept their own side. */
    OpponentCouldNotBeFed("opponentCouldNotBeFed"),

    /** The position repeated; each player kept the seeds on their side. */
    Repetition("repetition"),

    /** The side to move had no legal move. */
    NoLegalMoves("noLegalMoves"),

    /** A grand-slam capture ended the game (only under `CaptureEndsGame`). */
    GrandSlam("grandSlam"),

    /** Both players agreed to stop, or one resigned. */
    Agreement("agreement"),

    /** Nam-Nam: one player owns every house. */
    Territory("territory"),

    /** Nam-Nam: the round cap was reached; more houses wins. */
    RoundLimit("roundLimit");

    companion object {
        fun fromRawValue(value: String): GameEndReason? = entries.firstOrNull { it.rawValue == value }
    }
}

sealed interface GameOutcome {
    val reason: GameEndReason

    data class Win(val player: Player, override val reason: GameEndReason) : GameOutcome
    data class Draw(override val reason: GameEndReason) : GameOutcome

    val winner: Player? get() = (this as? Win)?.player
}

/**
 * A move: which player sows, and from which of the twelve houses. Under Nam-Nam a player may own
 * houses on either row, so the mover is stored separately from the house.
 */
data class Move(val player: Player, val absoluteIndex: Int) {
    init {
        require(absoluteIndex in 0 until GameState.HOUSE_COUNT) { "house must be 0...11" }
    }

    /** Position within the physical row (0–5). */
    val house: Int get() = absoluteIndex % 6

    /** Physical notation: A1–A6 for the south row, B1–B6 for the north row. */
    val notation: String get() = "${if (absoluteIndex < 6) "A" else "B"}${house + 1}"

    override fun toString(): String = notation

    companion object {
        /** Abapa-style: `house` 0–5 within the player's own row. */
        fun inRow(player: Player, house: Int): Move {
            require(house in 0..5) { "house must be 0...5" }
            return Move(player, player.houseRange.first + house)
        }

        /** Parses physical notation; the player is the row's usual owner. */
        fun fromNotation(notation: String): Move? {
            val text = notation.trim().uppercase()
            if (text.length != 2) return null
            val player = Player.fromLabel(text.substring(0, 1)) ?: return null
            val n = text.substring(1).toIntOrNull() ?: return null
            if (n !in 1..6) return null
            return inRow(player, n - 1)
        }
    }
}

enum class MoveError(val rawValue: String) {
    GameIsOver("gameIsOver"),
    NotYourTurn("notYourTurn"),
    NotYourHouse("notYourHouse"),
    EmptyHouse("emptyHouse"),
    MustFeedOpponent("mustFeedOpponent"),
    GrandSlamNotAllowed("grandSlamNotAllowed"),
}

/** Thrown when a move is refused. */
class MoveException(val error: MoveError) : Exception(error.rawValue)

/** What one round of Nam-Nam settled. */
data class RoundResult(
    val round: Int,
    val southSeeds: Int,
    val northSeeds: Int,
    val southHouses: Int,
    val northHouses: Int,
) {
    val winner: Player?
        get() = when {
            southSeeds == northSeeds -> null
            southSeeds > northSeeds -> Player.South
            else -> Player.North
        }
}

/** What happened during a move, in order. The board animates from these. */
sealed interface MoveEvent {
    data class PickUp(val house: Int, val seeds: Int) : MoveEvent
    data class Sow(val house: Int, val count: Int) : MoveEvent
    data class SkipOrigin(val house: Int) : MoveEvent

    /** Relay sowing: the last seed landed in a non-empty house, which is scooped up and sown on. */
    data class Relay(val house: Int, val seeds: Int) : MoveEvent
    data class Capture(val house: Int, val seeds: Int, val by: Player) : MoveEvent
    data class GrandSlamForfeited(val by: Player, val houses: List<Int>) : MoveEvent
    data class Sweep(val player: Player, val seeds: Int) : MoveEvent

    /** Nam-Nam: a round ended; the board is reset with the new territory (unless the game is over). */
    data class RoundOver(val result: RoundResult) : MoveEvent
    data class GameOver(val outcome: GameOutcome) : MoveEvent
}

data class MoveResult(val move: Move, val events: List<MoveEvent>, val state: GameState)
