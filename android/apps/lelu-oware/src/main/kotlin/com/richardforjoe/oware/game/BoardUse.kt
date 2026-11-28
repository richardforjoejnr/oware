package com.richardforjoe.oware.game

/**
 * What a board is being used for, which decides what is written on it whatever Settings says
 * (`AppSettings.labelsHouses(required)`). On iOS these are `GameSession.namesHouses` and
 * `countsSeeds`; here the lesson and the riddles have screens of their own, so each says which it is.
 *
 * @property namesHouses the lesson talks about houses by name (A3, B1), so the board shows the
 *   names. Riddles never do: the rings say which houses are yours.
 * @property countsSeeds lessons and riddles are worked out by counting (where does the last seed
 *   land?), and a pile of thirteen seeds is hard to count by eye, so the board shows each count.
 */
enum class BoardUse(val namesHouses: Boolean, val countsSeeds: Boolean) {
    /** Pass & Play, against the computer, the Journey, two phones: nothing unless Settings asks. */
    Game(namesHouses = false, countsSeeds = false),
    Lesson(namesHouses = true, countsSeeds = true),
    Riddle(namesHouses = false, countsSeeds = true),
}
