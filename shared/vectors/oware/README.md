# Oware rules vectors

What the Oware rules do, as JSON that an engine in any language can be held to. The Swift engine
(`ios/packages/OwareEngine`) writes these files and is tested against them; the Kotlin engine for
Android will read the same files (plan: [docs/ANDROID.md](../../../docs/ANDROID.md) §5.1).

| File | Holds | An engine must |
|---|---|---|
| `positions.json` | 35 named positions, one for each rule, with every move from each | Give the same legal houses, events, position after, fingerprint and refusals |
| `games.json` | 132 whole games as the houses played, with the fingerprint after every move | Replay each from the opening and agree at every move and at the end |
| `matches.json` | `OwareMatch` as it travels between phones: reading it, requests made of it, and which copy replaces which | Read or refuse each match, and answer each request, as written |
| `ai.json` | 32 positions with the computer player's choice at fixed depths, and the seeded generator's first numbers | Choose the same house with the same score |

## Rules for these files

- **Never edit a file by hand, and never to make a test pass.** After a rule change that is meant,
  write them again and commit them with the change:
  `cd ios/packages/OwareEngine && swift run -c release oware vectors`.
- A change to these files is a change to the rules. Two phones playing each other each replay the
  game through their own engine, so a rule change also needs both apps updated together.
- Tested by `ios/packages/OwareEngine/Tests/OwareVectorsTests`: the engine still writes every file, and
  each file is read back the way another engine must read it.

## Shapes

Houses are numbered 0 to 11: 0–5 is the south row (A1–A6) and 6–11 the north row (B1–B6), in the
order seeds are sown. Players are `"south"` and `"north"`. Every object's keys are listed here;
none is optional unless it says so.

**Rules:** `variant` (`abapa` or `namNam`), `grandSlam` (`forfeitCapture`, `illegalMove`,
`captureEndsGame`), `mustFeed`, `winningSeeds`, `repetitionLimit`, `maxRounds`.

**State**, everything a move's result depends on:

| Key | Meaning |
|---|---|
| `houses` | Seeds in each of the 12 houses |
| `stores` | Seeds won: south, then north |
| `toMove` | Who sows next |
| `moveNumber` | Moves played so far, across rounds |
| `territory` | Who owns each house, 12 letters, `A` for south and `B` for north. Always `AAAAAABBBBBB` under Abapa |
| `round` | 1 under Abapa; counts up under Nam-Nam |
| `roundHistory` | Nam-Nam: each finished round's `round`, `southSeeds`, `northSeeds`, `southHouses`, `northHouses` |
| `positionCounts` | How often each position has been reached this round. The key is the houses joined by commas, `\|`, then `A` or `B` for who is to move. It decides when a repetition ends the game |
| `outcome` | `null` while the game goes on; otherwise `winner` (`null` for a draw) and `reason` |

To set a position up, an engine needs all of these. The fingerprint does not cover
`positionCounts` or `roundHistory`, so compare the state after a move field by field as well.

**Events**, in the order they happen. Each has a `type`:

| `type` | Other keys |
|---|---|
| `pickUp` | `house`, `seeds` |
| `sow` | `house`, `count` (seeds in the house after the drop) |
| `skipOrigin` | `house` (the house being skipped) |
| `relay` | `house`, `seeds` (Nam-Nam: lifted and sown on) |
| `capture` | `house`, `seeds`, `by` |
| `grandSlamForfeited` | `by`, `houses` |
| `sweep` | `player`, `seeds` |
| `roundOver` | `result` (as in `roundHistory`) |
| `gameOver` | `outcome` |

**`positions.json`**, each case: `name`; `see` (optional: the house whose move shows what the name
says); `rules`; `state`; `fingerprint`; `legalHouses`; `after`, with for each legal house its
`events`, `state` and `fingerprint`; and `refused`, with for every other house why it cannot be
played (`gameIsOver`, `notYourHouse`, `emptyHouse`, `mustFeedOpponent`, `grandSlamNotAllowed`).
The move is always made by the player to move. The Abapa positions are set up by hand. The
Nam-Nam ones are found by playing seeded random games until a position shows the rule wanted.

**`games.json`**, each game: `name`, `rules`, `starter`, `houses`, `fingerprints` (one after each
move) and `final` (the state at the end). A game starts with four seeds in every house and
`starter` to move. Half the games are random; half mostly follow a two-move search, so they end
the way real games do. 60 Abapa, 24 Nam-Nam (about 600 moves each), and 12 for each of four other
rule sets.

**`matches.json`**: `match` is the JSON a phone sends (the same as inside a snapshot in
[`room-v2`](../room-v2/README.md)): `version`, `rules`, `starter` (0 south, 1 north), `matchID`,
`game`, `houses`, and `resignedBy` only when a player has resigned.

- `reading`: `match` and `expect`. `expect` is `starter`, `game`, `state` and `fingerprint`, or a
  refusal: `refused` (`newerFormat`, `illegalMove`) with its details.
- `requests`: `match`, `from`, `intent` (`play` with `house` and an optional `ply`, `resign`,
  `rematch`) and `expect`: the new `game`, `starter`, `houses`, `sameMatchID` and `resignedBy` when
  set, or a refusal (`notYourTurn`, `notThisTurn`, `illegalMove`, `gameIsOver`, `gameNotOver`). A
  rematch gets a new random `matchID`, so only `sameMatchID: false` is given.
- `replacing`: `candidate`, `current` and `supersedes`: whether a phone holding `current` takes
  `candidate` in its place.

**`ai.json`**: `weights` names each style of play's six weights. Each case has `rules`, `state`,
`evaluation` (the score of the position for the player to move, by style) and `searches`: for a
style and a `depth`, the `house` chosen, its `score`, the depth `reached` (less than asked when a
forced win is found), the `nodes` looked at and the `line` of play expected. The search runs with
no clock. A port that gives the same house and score but other `nodes` searches in a different
order somewhere: worth finding, because with a clock it would then choose differently.

A level's random slips are not here. They use Swift's own `random` functions, which another
language cannot be held to, and nothing needs two platforms to slip on the same move.
`seededGenerator` gives the first five numbers of `SeededGenerator` (SplitMix64) for five seeds,
as text because they do not fit in a JSON number.
