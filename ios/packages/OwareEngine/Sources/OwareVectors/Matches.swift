import Foundation
import OwareEngine

/// `matches.json`: `OwareMatch` as it travels between phones (the same JSON as inside a room
/// snapshot, shared/vectors/room-v2), what reading it must give, what each request does to it,
/// and when one copy of a match replaces another.
enum Matches {
    static let id = UUID(uuidString: "6F1E2D3C-4B5A-4978-8A69-5B4C3D2E1F00")!
    static let otherID = UUID(uuidString: "0A1B2C3D-4E5F-4A6B-8C7D-9E0F1A2B3C4D")!

    /// The match as it is on the wire. `resignedBy` is left out when nobody has resigned.
    static func wire(_ match: OwareMatch, version: Int? = nil) -> JSON {
        var members: [(String, JSON)] = [
            ("version", .int(version ?? match.version)),
            ("rules", match.rules.json),
            ("starter", .int(match.starter.rawValue)),
            ("matchID", .string(match.matchID.uuidString)),
            ("game", .int(match.game)),
            ("houses", .ints(match.houses)),
        ]
        if let resigned = match.resignedBy { members.append(("resignedBy", .int(resigned.rawValue))) }
        return .object(pairs: members)
    }

    static func refusal(_ failure: OwareMatch.Failure) -> JSON {
        switch failure {
        case let .newerFormat(version): ["refused": "newerFormat", "version": .int(version)]
        case let .illegalMove(ply, house): ["refused": "illegalMove", "ply": .int(ply), "house": .int(house)]
        case .tooLarge: ["refused": "tooLarge"]
        case .gameIsOver: ["refused": "gameIsOver"]
        case .notYourTurn: ["refused": "notYourTurn"]
        case let .notThisTurn(expected, got): ["refused": "notThisTurn", "expected": .int(expected), "got": .int(got)]
        case .gameNotOver: ["refused": "gameNotOver"]
        }
    }

    static func failure(_ body: () throws -> Void) -> OwareMatch.Failure? {
        do { try body(); return nil } catch let failure as OwareMatch.Failure { return failure } catch {
            preconditionFailure("OwareMatch throws only its own failures: \(error)")
        }
    }

    // MARK: - Reading a match

    /// What reading `json` must give: the position, or the refusal.
    static func reading(_ name: String, _ json: JSON) -> JSON {
        let data = Data(json.text().utf8)
        var expect: JSON = .null
        if let refused = failure({
            let match = try OwareMatch.decode(data)
            let state = try match.state()
            expect = [
                "starter": .string(match.starter.vectorName),
                "game": .int(match.game),
                "state": state.json,
                "fingerprint": .string(state.fingerprint),
            ]
        }) { expect = refusal(refused) }
        return ["name": .string(name), "match": json, "expect": expect]
    }

    static func readings() -> [JSON] {
        let abapa = OwareMatch(rules: .abapa, matchID: id)
        let played = OwareMatch(rules: .abapa, matchID: id, houses: [2, 9, 0, 7])
        let namNam = OwareMatch(rules: .namNam, starter: .north, matchID: id, game: 2, houses: [7, 2, 9])
        var resigned = played
        resigned.resignedBy = .north
        return [
            reading("a new match", wire(abapa)),
            reading("four moves in", wire(played)),
            reading("nam-nam, the first rematch, north starts", wire(namNam)),
            reading("a player resigned: the other wins", wire(resigned)),
            reading("version 1, from before rematches: south starts, game 1", [
                "version": 1, "rules": RuleSet.abapa.json, "houses": [2, 9],
            ]),
            reading("a house that is empty when its turn comes", wire(OwareMatch(rules: .abapa, matchID: id, houses: [2, 9, 2]))),
            reading("a house that belongs to the other player", wire(OwareMatch(rules: .abapa, matchID: id, houses: [2, 3]))),
            reading("a house that is not on the board", wire(OwareMatch(rules: .abapa, matchID: id, houses: [2, 12]))),
            reading("a newer format than this engine knows", wire(played, version: OwareMatch.formatVersion + 1)),
        ]
    }

    // MARK: - Requests

    static func intentJSON(_ intent: OwareIntent) -> JSON {
        switch intent {
        case let .play(house, ply):
            if let ply { return ["type": "play", "house": .int(house), "ply": .int(ply)] }
            return ["type": "play", "house": .int(house)]
        case .resign: return ["type": "resign"]
        case .rematch: return ["type": "rematch"]
        }
    }

    /// What `match` becomes when `player` asks for `intent`. A rematch gets a new `matchID`, which
    /// is made at random, so the expected match is given without one.
    static func asking(_ name: String, _ match: OwareMatch, _ intent: OwareIntent, from player: Player) -> JSON {
        var expect: JSON = .null
        if let refused = failure({
            let next = try match.applying(intent, from: player)
            var members: [(String, JSON)] = [
                ("game", .int(next.game)),
                ("starter", .int(next.starter.rawValue)),
                ("houses", .ints(next.houses)),
                ("sameMatchID", .bool(next.matchID == match.matchID)),
            ]
            if let resigned = next.resignedBy { members.append(("resignedBy", .int(resigned.rawValue))) }
            expect = .object(pairs: members)
        }) { expect = refusal(refused) }
        return [
            "name": .string(name), "match": wire(match), "from": .string(player.vectorName),
            "intent": intentJSON(intent), "expect": expect,
        ]
    }

    /// A short finished game: a seeded random game played to its end.
    static func finished() -> OwareMatch {
        var dice = Dice(seed: 0xF1A15)
        let game = Games.play(name: "", rules: .abapa, starter: .south, searching: true, dice: &dice)
        return OwareMatch(rules: .abapa, matchID: id, houses: game.houses)
    }

    static func requests() -> [JSON] {
        let played = OwareMatch(rules: .abapa, matchID: id, houses: [2, 9])
        var resigned = played
        resigned.resignedBy = .south
        let over = finished()
        return [
            asking("south plays a legal house on their turn", played, .play(house: 0, ply: 2), from: .south),
            asking("an older app sends no turn number: the move is played", played, .play(house: 0), from: .south),
            asking("north plays when it is south's turn", played, .play(house: 7, ply: 2), from: .north),
            asking("a move made for an earlier turn (a copy that arrived late)", played, .play(house: 0, ply: 1), from: .south),
            asking("an empty house", played, .play(house: 2, ply: 2), from: .south),
            asking("a house that is not on the board", played, .play(house: 12, ply: 2), from: .south),
            asking("south resigns", played, .resign, from: .south),
            asking("north resigns when it is south's turn", played, .resign, from: .north),
            asking("a move after a player resigned", resigned, .play(house: 0, ply: 2), from: .south),
            asking("resigning a game that is over", resigned, .resign, from: .north),
            asking("a rematch asked for before the game ended", played, .rematch, from: .south),
            asking("a rematch after a player resigned: the other player starts game 2", resigned, .rematch, from: .north),
            asking("a rematch after a game played to its end", over, .rematch, from: .south),
            asking("a move after a game played to its end", over, .play(house: 0, ply: over.houses.count), from: .south),
        ]
    }

    // MARK: - Which copy to keep

    static func replacing(_ name: String, candidate: OwareMatch, current: OwareMatch) -> JSON {
        [
            "name": .string(name), "candidate": wire(candidate), "current": wire(current),
            "supersedes": .bool(candidate.supersedes(current)),
        ]
    }

    static func replacements() -> [JSON] {
        let two = OwareMatch(rules: .abapa, matchID: id, houses: [2, 9])
        let three = OwareMatch(rules: .abapa, matchID: id, houses: [2, 9, 0])
        var resigned = two
        resigned.resignedBy = .north
        return [
            replacing("the same game, one move further", candidate: three, current: two),
            replacing("the same copy again", candidate: two, current: two),
            replacing("an older copy", candidate: two, current: three),
            replacing("the same moves with a resignation", candidate: resigned, current: two),
            replacing("a move after the copy held says a player resigned", candidate: three, current: resigned),
            replacing("another line of play from the same start", candidate: OwareMatch(rules: .abapa, matchID: id, houses: [2, 8, 0]), current: two),
            replacing("another match with the same game number", candidate: OwareMatch(rules: .abapa, matchID: otherID, houses: [2, 9, 0]), current: two),
            replacing("the rematch", candidate: OwareMatch(rules: .abapa, starter: .north, matchID: otherID, game: 2), current: three),
            replacing("an earlier game, after the rematch began", candidate: three, current: OwareMatch(rules: .abapa, starter: .north, matchID: otherID, game: 2)),
            replacing("other rules", candidate: OwareMatch(rules: .namNam, matchID: id, houses: [2, 9, 0]), current: two),
        ]
    }

    static func json() -> JSON {
        [
            "about": "OwareMatch as it travels between phones. See README.md in this folder.",
            "reading": .array(readings()),
            "requests": .array(requests()),
            "replacing": .array(replacements()),
        ]
    }
}
