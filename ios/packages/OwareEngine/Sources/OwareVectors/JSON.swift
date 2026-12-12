/// JSON built by hand, with keys kept in the order they are written. The vectors are read by
/// people and by engines in other languages, so the text is ours and the same on every machine;
/// Foundation's encoder is not used (its text differs between macOS and Linux).
public enum JSON: Sendable, Equatable {
    case null
    case bool(Bool)
    case int(Int)
    case string(String)
    case array([JSON])
    case object([Member])

    public struct Member: Sendable, Equatable {
        public let key: String
        public let value: JSON
    }

    /// The text of this value. Anything that fits in `width` columns stays on one line.
    public func text(width: Int = 110) -> String {
        var out = ""
        write(into: &out, indent: 0, width: width)
        return out + "\n"
    }

    private var isScalar: Bool {
        switch self {
        case .array, .object: false
        default: true
        }
    }

    private var compact: String {
        switch self {
        case .null: return "null"
        case let .bool(b): return b ? "true" : "false"
        case let .int(n): return String(n)
        case let .string(s): return Self.quoted(s)
        case let .array(items): return "[" + items.map(\.compact).joined(separator: ", ") + "]"
        case let .object(members):
            if members.isEmpty { return "{}" }
            return "{ " + members.map { Self.quoted($0.key) + ": " + $0.value.compact }.joined(separator: ", ") + " }"
        }
    }

    /// Whether the one-line form is at most `limit` characters, without building it for a large value.
    private func fits(_ limit: Int) -> Bool {
        var budget = limit
        return spend(&budget)
    }

    private func spend(_ budget: inout Int) -> Bool {
        switch self {
        case .null, .bool, .int, .string:
            budget -= compact.count
        case let .array(items):
            budget -= 2 + 2 * max(items.count - 1, 0)
            for item in items where budget >= 0 { if !item.spend(&budget) { return false } }
        case let .object(members):
            budget -= 4 + 2 * max(members.count - 1, 0)
            for member in members where budget >= 0 {
                budget -= member.key.count + 4
                if !member.value.spend(&budget) { return false }
            }
        }
        return budget >= 0
    }

    private func write(into out: inout String, indent: Int, width: Int) {
        if fits(width - indent) {
            out += compact
            return
        }
        let pad = String(repeating: " ", count: indent + 2)
        let close = String(repeating: " ", count: indent)
        switch self {
        case let .array(items) where items.allSatisfy(\.isScalar):
            // A long list of numbers or short texts fills each line, as a paragraph does.
            out += "[\n" + pad
            var column = pad.count
            for (i, item) in items.enumerated() {
                let text = item.compact + (i + 1 < items.count ? "," : "")
                if column > pad.count, column + 1 + text.count > width {
                    out += "\n" + pad
                    column = pad.count
                } else if column > pad.count {
                    out += " "
                    column += 1
                }
                out += text
                column += text.count
            }
            out += "\n" + close + "]"
        case let .array(items):
            out += "[\n"
            for (i, item) in items.enumerated() {
                out += pad
                item.write(into: &out, indent: indent + 2, width: width)
                out += i + 1 < items.count ? ",\n" : "\n"
            }
            out += close + "]"
        case let .object(members):
            out += "{\n"
            for (i, member) in members.enumerated() {
                let key = Self.quoted(member.key) + ": "
                out += pad + key
                member.value.write(into: &out, indent: indent + 2, width: width)
                out += i + 1 < members.count ? ",\n" : "\n"
            }
            out += close + "}"
        default:
            out += compact
        }
    }

    private static func quoted(_ s: String) -> String {
        var out = "\""
        for scalar in s.unicodeScalars {
            switch scalar {
            case "\"": out += "\\\""
            case "\\": out += "\\\\"
            case "\n": out += "\\n"
            case "\t": out += "\\t"
            default:
                precondition(scalar.value >= 0x20, "control characters are not used in the vectors")
                out.unicodeScalars.append(scalar)
            }
        }
        return out + "\""
    }
}

extension JSON: ExpressibleByNilLiteral, ExpressibleByBooleanLiteral, ExpressibleByIntegerLiteral,
    ExpressibleByStringLiteral, ExpressibleByArrayLiteral, ExpressibleByDictionaryLiteral {
    public init(nilLiteral: ()) { self = .null }
    public init(booleanLiteral value: Bool) { self = .bool(value) }
    public init(integerLiteral value: Int) { self = .int(value) }
    public init(stringLiteral value: String) { self = .string(value) }
    public init(arrayLiteral elements: JSON...) { self = .array(elements) }
    public init(dictionaryLiteral elements: (String, JSON)...) {
        self = .object(elements.map { Member(key: $0.0, value: $0.1) })
    }

    static func ints(_ values: [Int]) -> JSON { .array(values.map(JSON.int)) }
    static func strings(_ values: [String]) -> JSON { .array(values.map(JSON.string)) }

    /// An object from pairs made in code (a dictionary literal cannot be built in a loop).
    static func object(pairs: [(String, JSON)]) -> JSON { .object(pairs.map { Member(key: $0.0, value: $0.1) }) }
}
