import Foundation
@testable import OwareVectors

/// JSON as the tests read it: a small parser of our own, so a file is read the same way on macOS
/// and Linux (Foundation's decoders differ on whether 0 and 1 may be read as false and true).
enum Value: Equatable, Sendable {
    case null
    case bool(Bool)
    case int(Int)
    case string(String)
    case array([Value])
    case object([String: Value])

    struct Malformed: Error, CustomStringConvertible {
        let description: String
    }

    init(text: String) throws {
        var parser = Parser(bytes: Array(text.utf8))
        self = try parser.value()
        parser.skipSpace()
        guard parser.at == parser.bytes.count else { throw Malformed(description: "text after the value") }
    }

    /// What the vectors' writer gives, read back.
    init(_ json: JSON) throws { try self.init(text: json.text()) }

    subscript(key: String) -> Value {
        if case let .object(members) = self, let value = members[key] { return value }
        return .null
    }

    var int: Int { if case let .int(n) = self { return n } else { preconditionFailure("not a number: \(self)") } }
    var bool: Bool { if case let .bool(b) = self { return b } else { preconditionFailure("not true or false: \(self)") } }
    var string: String { if case let .string(s) = self { return s } else { preconditionFailure("not text: \(self)") } }
    var array: [Value] { if case let .array(a) = self { return a } else { preconditionFailure("not a list: \(self)") } }
    var members: [String: Value] { if case let .object(o) = self { return o } else { preconditionFailure("not an object: \(self)") } }
    var ints: [Int] { array.map(\.int) }
    var isNull: Bool { self == .null }

    /// Back to the writer's form, to hand a part of a file to the engine as JSON text.
    var json: JSON {
        switch self {
        case .null: .null
        case let .bool(b): .bool(b)
        case let .int(n): .int(n)
        case let .string(s): .string(s)
        case let .array(a): .array(a.map(\.json))
        case let .object(o): .object(pairs: o.sorted { $0.key < $1.key }.map { ($0.key, $0.value.json) })
        }
    }

    private struct Parser {
        let bytes: [UInt8]
        var at = 0

        mutating func skipSpace() {
            while at < bytes.count, [0x20, 0x0A, 0x0D, 0x09].contains(bytes[at]) { at += 1 }
        }

        mutating func expect(_ word: String) throws {
            let wanted = Array(word.utf8)
            guard at + wanted.count <= bytes.count, Array(bytes[at..<at + wanted.count]) == wanted else {
                throw Malformed(description: "expected \(word) at byte \(at)")
            }
            at += wanted.count
        }

        mutating func value() throws -> Value {
            skipSpace()
            guard at < bytes.count else { throw Malformed(description: "the text ends early") }
            switch bytes[at] {
            case UInt8(ascii: "n"): try expect("null"); return .null
            case UInt8(ascii: "t"): try expect("true"); return .bool(true)
            case UInt8(ascii: "f"): try expect("false"); return .bool(false)
            case UInt8(ascii: "\""): return .string(try string())
            case UInt8(ascii: "["):
                at += 1
                var items: [Value] = []
                skipSpace()
                if bytes[at] == UInt8(ascii: "]") { at += 1; return .array(items) }
                while true {
                    items.append(try value())
                    skipSpace()
                    if bytes[at] == UInt8(ascii: ",") { at += 1; continue }
                    try expect("]")
                    return .array(items)
                }
            case UInt8(ascii: "{"):
                at += 1
                var members: [String: Value] = [:]
                skipSpace()
                if bytes[at] == UInt8(ascii: "}") { at += 1; return .object(members) }
                while true {
                    skipSpace()
                    let key = try string()
                    skipSpace()
                    try expect(":")
                    guard members.updateValue(try value(), forKey: key) == nil else {
                        throw Malformed(description: "the key \(key) is given twice")
                    }
                    skipSpace()
                    if bytes[at] == UInt8(ascii: ",") { at += 1; continue }
                    try expect("}")
                    return .object(members)
                }
            default:
                let start = at
                if bytes[at] == UInt8(ascii: "-") { at += 1 }
                while at < bytes.count, (UInt8(ascii: "0")...UInt8(ascii: "9")).contains(bytes[at]) { at += 1 }
                guard let number = Int(String(decoding: bytes[start..<at], as: UTF8.self)) else {
                    throw Malformed(description: "not a whole number at byte \(start)")
                }
                return .int(number)
            }
        }

        mutating func string() throws -> String {
            try expect("\"")
            var out: [UInt8] = []
            while at < bytes.count, bytes[at] != UInt8(ascii: "\"") {
                if bytes[at] == UInt8(ascii: "\\") {
                    at += 1
                    switch bytes[at] {
                    case UInt8(ascii: "n"): out.append(0x0A)
                    case UInt8(ascii: "t"): out.append(0x09)
                    case UInt8(ascii: "\""), UInt8(ascii: "\\"): out.append(bytes[at])
                    default: throw Malformed(description: "an escape the vectors do not use, at byte \(at)")
                    }
                } else {
                    out.append(bytes[at])
                }
                at += 1
            }
            try expect("\"")
            return String(decoding: out, as: UTF8.self)
        }
    }
}

/// The committed files in shared/vectors/oware.
enum VectorFiles {
    static let folder = URL(fileURLWithPath: #filePath)   // …/packages/OwareEngine/Tests/OwareVectorsTests/VectorFiles.swift
        .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
        .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
        .appendingPathComponent("shared/vectors/oware", isDirectory: true)

    static let names = ["positions.json", "games.json", "matches.json", "ai.json"]

    static func data(_ name: String) throws -> Data { try Data(contentsOf: folder.appendingPathComponent(name)) }

    static func read(_ name: String) throws -> Value {
        try Value(text: String(decoding: data(name), as: UTF8.self))
    }
}
