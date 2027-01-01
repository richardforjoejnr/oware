import Foundation

/// What is on the road, always in the same places, so a course can be learned. Everything here is seen
/// well before it is reached and works the same every time.

/// Something good to drive through. Every van can take every one, every lap.
public struct Treat: Equatable, Sendable {
    public enum Kind: CaseIterable, Sendable {
        /// Cold water: the everyday push.
        case water
        /// Hot spiced plantain: short and fierce.
        case kelewele
        /// Iced hibiscus drink: gentle, and it lasts.
        case sobolo

        /// Metres a second on top of cruising, and for how many seconds.
        public var push: Double { switch self { case .water: 13; case .kelewele: 20; case .sobolo: 9 } }
        public var time: Double { switch self { case .water: 1.5; case .kelewele: 0.95; case .sobolo: 3 } }
    }
    public let kind: Kind
    public let distance, offset: Double
    /// In the market lane, so only there when the lane is open.
    public var inLane = false
}

/// A hole in the red earth. It jolts and slows; it never stops a van.
public struct Hole: Equatable, Sendable {
    public let distance, offset: Double
    public static let reach = 1.45
}

/// Something solid standing on the road.
public struct Block: Equatable, Sendable {
    public enum Kind: Sendable { case trotro, cart, lorry }
    public let kind: Kind
    public var distance, offset: Double
    public var halfLength: Double { switch kind { case .trotro: 2.4; case .cart: 1.3; case .lorry: 4.2 } }
    public var halfWidth: Double { switch kind { case .trotro: 1.05; case .cart: 0.8; case .lorry: 1.25 } }
}

/// The market lane inside the Makola bend: shorter than the road, and only just wide enough. It is shut
/// on the first lap.
public struct Lane: Equatable, Sendable {
    public let from, to: Double
    /// Its edges, to the right of the centreline, and where the way in ends and the way out begins.
    public let inner, outer: Double
    public let mouth, exit: Double
    public var middle: Double { (inner + outer) / 2 }
}

public struct Street: Sendable {
    public let treats: [Treat]
    public let holes: [Hole]
    /// The lorry and the cart. The tro-tro that pulls in moves, so ask `Race.blocks`.
    public let standing: [Block]
    public let lane: Lane
    /// Where the tro-tro stops to load, and how far back it starts.
    public let stop: (distance: Double, offset: Double, run: Double)
    /// Leaves lie on the road from here to the lorry: the Ghanaian driver's warning triangle.
    public let leaves: ClosedRange<Double>

    public static let circleToMakola = Street(
        treats: [
            Treat(kind: .water, distance: 60, offset: -3.6), Treat(kind: .kelewele, distance: 180, offset: 3.8),
            Treat(kind: .water, distance: 236, offset: -1.6), Treat(kind: .kelewele, distance: 276, offset: 11.3, inLane: true),
            Treat(kind: .sobolo, distance: 384, offset: -4.2), Treat(kind: .water, distance: 480, offset: 3.4),
            Treat(kind: .kelewele, distance: 560, offset: 4.6), Treat(kind: .water, distance: 628, offset: -3.4),
            Treat(kind: .water, distance: 778, offset: 3.8), Treat(kind: .sobolo, distance: 832, offset: -4.8),
            Treat(kind: .water, distance: 906, offset: 2.6),
            Treat(kind: .kelewele, distance: 974, offset: -3.2),
        ],
        holes: [(798, 1.2), (806, -2.6), (822, 4.2), (845, 0.4), (858, -3.9), (866, 2.6)].map { Hole(distance: $0.0, offset: $0.1) },
        standing: [Block(kind: .cart, distance: 272, offset: -5.3), Block(kind: .lorry, distance: 748, offset: -4.9)],
        lane: Lane(from: 204, to: 340, inner: 9, outer: 13.6, mouth: 36, exit: 42),
        stop: (152, 5.3, 42),
        leaves: 704...738)

    /// How far right a van's middle may go at this point, and the gap it may not stand in (the stalls
    /// between the road and the lane). `edge` is the limit on the road itself.
    func bounds(at s: Double, offset: Double, open: Bool, edge: Double, half: Double) -> ClosedRange<Double> {
        guard open, s > lane.from, s < lane.to else { return -edge...edge }
        let wide = lane.outer - half
        if s < lane.from + lane.mouth { return -edge...(edge + (wide - edge) * min(1, (s - lane.from) / (lane.mouth * 0.5))) }
        if s > lane.to - lane.exit { return -edge...(edge + (wide - edge) * max(0, lane.to - 1 - s) / lane.exit) }
        return offset > (track(edge, half) + lane.inner) / 2 ? (lane.inner + half)...wide : -edge...edge
    }
    private func track(_ edge: Double, _ half: Double) -> Double { edge + half }
}

/// A run to race against: where the van was, ten times a second. It touches nothing.
public struct Ghost: Codable, Equatable, Sendable {
    public static let every = 6      // engine steps between two samples
    public private(set) var distances: [Float] = [], offsets: [Float] = []
    public init() {}

    public var isEmpty: Bool { distances.isEmpty }

    /// Call once per racing step, with the number of steps since "go".
    public mutating func record(_ car: Car, step: Int) {
        guard step == distances.count * Self.every else { return }
        distances.append(Float(car.distance)); offsets.append(Float(car.offset))
    }

    /// Where it was this long after "go". At the end it drives on at the speed it had.
    public func place(at time: Double) -> (distance: Double, offset: Double)? {
        guard distances.count > 1, time >= 0 else { return nil }
        let t = time * 60 / Double(Self.every), i = min(Int(t), distances.count - 2), u = t - Double(i)
        func mix(_ a: [Float], _ u: Double) -> Double { Double(a[i]) + Double(a[i + 1] - a[i]) * u }
        return (mix(distances, u), mix(offsets, min(1, u)))
    }

    /// When it passed this point, for "0.4 s ahead of your best". Nil if it never did.
    public func time(at distance: Double) -> Double? {
        guard let i = distances.firstIndex(where: { Double($0) >= distance }), i > 0 else { return nil }
        let a = Double(distances[i - 1]), b = Double(distances[i])
        return (Double(i - 1) + (b > a ? (distance - a) / (b - a) : 0)) * Double(Self.every) / 60
    }
}
