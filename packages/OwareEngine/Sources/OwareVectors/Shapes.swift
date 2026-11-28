import OwareAI
import OwareEngine

// How the engine's values are written in the vectors (shared/vectors/oware/README.md). These
// shapes are the vectors' own. They are not the saved-game format and not Swift's automatic
// `Codable` one: players are "south" and "north", and every field has a name.

extension Player {
    var vectorName: String { self == .south ? "south" : "north" }
}

extension RuleSet {
    var json: JSON {
        [
            "variant": .string(variant.rawValue),
            "grandSlam": .string(grandSlam.rawValue),
            "mustFeed": .bool(mustFeed),
            "winningSeeds": .int(winningSeeds),
            "repetitionLimit": .int(repetitionLimit),
            "maxRounds": .int(maxRounds),
        ]
    }
}

extension GameOutcome {
    /// `winner` is null for a draw.
    var json: JSON {
        ["winner": winner.map { .string($0.vectorName) } ?? .null, "reason": .string(reason.rawValue)]
    }
}

extension RoundResult {
    var json: JSON {
        [
            "round": .int(round),
            "southSeeds": .int(southSeeds),
            "northSeeds": .int(northSeeds),
            "southHouses": .int(southHouses),
            "northHouses": .int(northHouses),
        ]
    }
}

extension GameState {
    /// Everything a move's result depends on. `lastMove` is left out: no rule reads it.
    var json: JSON {
        [
            "houses": .ints(houses),
            "stores": .ints(stores),
            "toMove": .string(sideToMove.vectorName),
            "moveNumber": .int(moveNumber),
            "territory": .string(territory.map(\.label).joined()),
            "round": .int(round),
            "roundHistory": .array(roundHistory.map(\.json)),
            "positionCounts": .object(pairs: positionCounts.sorted { $0.key < $1.key }.map { ($0.key, .int($0.value)) }),
            "outcome": outcome?.json ?? .null,
        ]
    }
}

extension MoveEvent {
    var json: JSON {
        switch self {
        case let .pickUp(house, seeds): ["type": "pickUp", "house": .int(house), "seeds": .int(seeds)]
        case let .sow(house, count): ["type": "sow", "house": .int(house), "count": .int(count)]
        case let .skipOrigin(house): ["type": "skipOrigin", "house": .int(house)]
        case let .relay(house, seeds): ["type": "relay", "house": .int(house), "seeds": .int(seeds)]
        case let .capture(house, seeds, by):
            ["type": "capture", "house": .int(house), "seeds": .int(seeds), "by": .string(by.vectorName)]
        case let .grandSlamForfeited(by, houses):
            ["type": "grandSlamForfeited", "by": .string(by.vectorName), "houses": .ints(houses)]
        case let .sweep(player, seeds): ["type": "sweep", "player": .string(player.vectorName), "seeds": .int(seeds)]
        case let .roundOver(result): ["type": "roundOver", "result": result.json]
        case let .gameOver(outcome): ["type": "gameOver", "outcome": outcome.json]
        }
    }
}

extension MoveError {
    var vectorName: String {
        switch self {
        case .gameIsOver: "gameIsOver"
        case .notYourTurn: "notYourTurn"
        case .notYourHouse: "notYourHouse"
        case .emptyHouse: "emptyHouse"
        case .mustFeedOpponent: "mustFeedOpponent"
        case .grandSlamNotAllowed: "grandSlamNotAllowed"
        }
    }
}

extension EvaluationWeights {
    var json: JSON {
        [
            "store": .int(store), "material": .int(material), "mobility": .int(mobility),
            "vulnerability": .int(vulnerability), "kroo": .int(kroo), "emptyHouses": .int(emptyHouses),
        ]
    }
}

/// The vectors' own random numbers: the engine's `SeededGenerator`, used so that the same games
/// are made on every machine. Nothing here uses Swift's `random` functions.
struct Dice {
    private var generator: SeededGenerator
    init(seed: UInt64) { generator = SeededGenerator(seed: seed) }

    /// A number from 0 up to, not including, `count`.
    mutating func below(_ count: Int) -> Int { Int(generator.next() % UInt64(count)) }
    mutating func pick<T>(_ items: [T]) -> T { items[below(items.count)] }
}

extension GameState {
    /// The move from `house` by whoever is to move, with what it leads to, or why it is refused.
    func playing(house: Int) -> Result<MoveResult, MoveError> {
        do {
            return .success(try applying(Move(player: sideToMove, absoluteHouse: house)))
        } catch let error as MoveError {
            return .failure(error)
        } catch {
            preconditionFailure("the engine throws only MoveError")
        }
    }
}
