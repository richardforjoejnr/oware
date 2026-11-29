package com.richardforjoe.oware.engine

/** What a move would do, without playing it. The twin of `MovePreview.swift`. */
data class MovePreview(
    val move: Move,
    /** Houses that receive a seed, in sowing order (repeats on laps). */
    val path: List<Int>,
    /** Where the last seed lands. */
    val landingHouse: Int,
    /** Houses the mover would capture (empty if none, or if the capture is forfeited). */
    val captures: List<Int>,
    /** Seeds that would be captured in total. */
    val capturedSeeds: Int,
    /** True when the move would take every opponent seed and the rules forfeit that capture. */
    val grandSlamForfeited: Boolean,
    /** Board after sowing and capturing. */
    val resultingHouses: List<Int>,
)

/**
 * Preview a move, legal or not, from a non-empty house of the player to move. Null if the house
 * is empty, is not the mover's, it is not their turn, or the game is over.
 */
fun GameState.preview(move: Move): MovePreview? {
    if (isOver || houses[move.absoluteIndex] <= 0 || move.player != sideToMove || territory[move.absoluteIndex] != move.player) return null
    if (rules.variant == RuleSet.Variant.NamNam) {
        val sim = simulateNamNam(move)
        val mine = sim.steps.filterIsInstance<GameState.SowStep.Captured>().filter { it.by == move.player }
        return MovePreview(
            move = move,
            path = sim.steps.filterIsInstance<GameState.SowStep.Dropped>().map { it.house },
            landingHouse = sim.lastHouse,
            captures = mine.map { it.house },
            capturedSeeds = mine.sumOf { it.seeds },
            grandSlamForfeited = false,
            resultingHouses = sim.houses,
        )
    }
    val sowing = simulateSowing(move)
    val forfeited = isGrandSlam(sowing) && rules.grandSlam == RuleSet.GrandSlamRule.ForfeitCapture
    val captures = if (forfeited) emptyList() else sowing.captured
    return MovePreview(
        move = move,
        path = sowing.steps.filterIsInstance<GameState.SowStep.Dropped>().map { it.house },
        landingHouse = sowing.lastHouse,
        captures = captures,
        capturedSeeds = captures.sumOf { sowing.houses[it] },
        grandSlamForfeited = forfeited,
        resultingHouses = sowing.houses.mapIndexed { house, seeds -> if (house in captures) 0 else seeds },
    )
}
