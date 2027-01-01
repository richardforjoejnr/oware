import RaceEngine
import RealityKit
import UIKit

/// What is on the road and moves or comes and goes: treats, the tro-tro that pulls in, the tables that
/// shut the market lane, and the crowd on the last lap.
extension Stage {
    /// A treat to drive through, with arrows in its own colour painted on the road before it.
    func treat(_ t: Treat) -> Entity {
        let e = Entity(), p = track.place(at: t.distance), across = SIMD3<Float>(Float(p.right.x), 0, Float(p.right.z))
        e.position = p.at(t.offset, 0.35)
        var card = MeshBuilder()
        card.quad(-across * 1.05, across * 1.05, across * 1.05 + [0, 2.1, 0], -across * 1.05 + [0, 2.1, 0])
        e.addChild(card.entity(t.kind.picture, name: "treat"))
        var arrows = MeshBuilder()
        for k in 0..<3 {
            let tip = track.place(at: t.distance - 4 - Double(k) * 3), tail = track.place(at: t.distance - 5.6 - Double(k) * 3), back = track.place(at: t.distance - 6.5 - Double(k) * 3)
            for side in [-1.0, 1.0] {
                let a = tail.at(t.offset + side * 1.3, 0.06), b = tip.at(t.offset, 0.06), c = tail.at(t.offset, 0.06), d = back.at(t.offset + side * 1.3, 0.06)
                if side > 0 { arrows.quad(d, a, b, c) } else { arrows.quad(d, c, b, a) }
            }
        }
        let paint = arrows.entity(Paint.flat(StreetPaint.rgb(t.kind.hex)), name: "treat-arrow")
        paint.position = -e.position      // the arrows are already where they belong
        e.addChild(paint)
        return e
    }

    /// The tables across the market lane on the first lap. They are packed away when it opens.
    func laneTables() -> Entity {
        let e = Entity(), lane = Street.circleToMakola.lane
        e.name = "lane-tables"
        var wood = MeshBuilder(), cloth = MeshBuilder()
        for s in Array(stride(from: lane.from + 1, to: lane.from + lane.mouth, by: 2.6)) + Array(stride(from: lane.to - lane.exit + 1, to: lane.to, by: 2.6)) {
            let p = track.place(at: s), yaw = Float(atan2(p.forward.x, p.forward.z))
            wood.box(foot: p.at(7.5, 0), size: [0.7, 0.85, 2.1], yaw: yaw)
            cloth.box(foot: p.at(7.5, 0.85), size: [0.85, 0.16, 2.2], yaw: yaw)
        }
        e.addChild(wood.entity(Paint.flat(StreetPaint.rgb(0x7A4E2B)), name: "tables"))
        e.addChild(cloth.entity(Paint.flat(StreetPaint.rgb(0xF0AE1C)), name: "tablecloths"))
        return e
    }

    /// Arrows into the lane and its sign, there only once it is open.
    func laneSign() -> Entity {
        let e = Entity(), lane = Street.circleToMakola.lane
        e.name = "lane-sign"
        var arrows = MeshBuilder()
        for k in 0..<5 {
            let s = lane.from - 8 + Double(k) * 7, o = 4.2 + Double(k) * 1.7
            let tail = track.place(at: s), tip = track.place(at: s + 3.4), back = track.place(at: s - 1)
            arrows.quad(back.at(o - 1, 0.065), tail.at(o + 0.2, 0.065), tip.at(o + 1, 0.065), tail.at(o, 0.065)); arrows.quad(back.at(o + 1.4, 0.065), tip.at(o + 1, 0.065), tail.at(o + 0.2, 0.065), tail.at(o + 0.19, 0.065))
        }
        e.addChild(arrows.entity(Paint.flat(StreetPaint.rgb(0xF0AE1C)), name: "lane-arrows"))
        let p = track.place(at: lane.from + lane.mouth + 1), across = SIMD3<Float>(Float(p.right.x), 0, Float(p.right.z))
        var board = MeshBuilder()
        let foot = p.at(8, 1.5)
        board.quad(foot - across * 1.7, foot + across * 1.7, foot + across * 1.7 + [0, 1.3, 0], foot - across * 1.7 + [0, 1.3, 0])
        e.addChild(board.entity(Paint.painted(Paint.picture(512, 196) { c in
            Paint.fill(c, StreetPaint.rgb(0xFFF0CF), 0, 0, 512, 196); Paint.fill(c, StreetPaint.rgb(0x9E2A20), 8, 8, 496, 180)
            Paint.write("MARKET", size: 78, color: StreetPaint.rgb(0xFFF0CF), centre: .init(x: 256, y: 62)); Paint.write(Paint.mirrored ? "←  LANE" : "LANE  →", size: 78, color: StreetPaint.rgb(0xF2B21C), centre: .init(x: 256, y: 138))
        }), name: "lane-board"))
        return e
    }
}

extension Treat.Kind {
    var hex: Int { switch self { case .water: 0x4FC3E8; case .kelewele: 0xF08A1D; case .sobolo: 0xB0204F } }
    /// What the call on the screen says.
    var words: String { switch self { case .water: "Cold water!"; case .kelewele: "Kelewele!"; case .sobolo: "Sobolo!" } }

    @MainActor var picture: any Material { Self.pictures[self]! }
    @MainActor private static var pictures: [Treat.Kind: any Material] { [
        .water: Paint.painted(Paint.picture(256, 256) { c in
            Paint.fill(c, .white, 8, 8, 240, 240, round: 56); Paint.fill(c, StreetPaint.rgb(0x3AA7DC), 20, 20, 216, 216, round: 46)
            Paint.fill(c, StreetPaint.rgb(0x8FD8F4), 34, 34, 188, 60, round: 28)
            Paint.write("WATER", size: 54, color: .white, centre: .init(x: 128, y: 138)); Paint.fill(c, StreetPaint.rgb(0xF2B21C), 60, 180, 136, 16, round: 8)
        }, cutOut: true),
        // Cubes of plantain piled in a bowl.
        .kelewele: Paint.painted(Paint.picture(256, 256) { c in
            for (i, p) in [(70, 60), (112, 44), (154, 58), (52, 92), (94, 84), (138, 88), (178, 90), (76, 30), (126, 14)].enumerated() {
                Paint.fill(c, StreetPaint.rgb(0x6A2E10), CGFloat(p.0) - 4, CGFloat(p.1) - 4, 48, 44, round: 9); Paint.fill(c, StreetPaint.rgb([0xD9711C, 0xE88A24, 0xC25A14][i % 3]), CGFloat(p.0), CGFloat(p.1), 40, 36, round: 7)
            }
            Paint.fill(c, .white, 14, 122, 228, 120, round: 50); Paint.fill(c, StreetPaint.rgb(0xB3322A), 22, 130, 212, 104, round: 44)
            Paint.write("KELEWELE", size: 37, color: .white, centre: .init(x: 128, y: 178))
        }, cutOut: true),
        // A reused bottle of iced hibiscus.
        .sobolo: Paint.painted(Paint.picture(256, 256) { c in
            Paint.fill(c, StreetPaint.rgb(0xF2B21C), 98, 2, 60, 30, round: 8)
            Paint.fill(c, .white, 88, 26, 80, 70, round: 20); Paint.fill(c, .white, 52, 62, 152, 190, round: 40)
            Paint.fill(c, StreetPaint.rgb(0x8E1740), 98, 34, 60, 60, round: 14); Paint.fill(c, StreetPaint.rgb(0x8E1740), 62, 72, 132, 170, round: 32)
            Paint.fill(c, StreetPaint.rgb(0xC9366A), 76, 84, 20, 140, round: 10)
            Paint.fill(c, .white, 30, 128, 196, 60, round: 14); Paint.write("SOBOLO", size: 42, color: StreetPaint.rgb(0x8E1740), centre: .init(x: 128, y: 158))
        }, cutOut: true),
    ] }
}

/// The tro-tro that pulls in to load: plain white and gold, red lights when it slows, and its mate's arm out.
@MainActor final class Loader {
    let root = Entity()
    private let lights: Entity, mate = Mate(shirt: 0x2E7D4F)

    init() {
        root.name = "loader"
        root.addChild(makeVan(body: StreetPaint.rgb(0xE9E2D2), lower: StreetPaint.rgb(0xF0AE1C), number: ""))
        var red = MeshBuilder()
        for x: Float in [-0.8, 0.8] { red.quad([x - 0.24, 0.75, 2.34], [x + 0.24, 0.75, 2.34], [x + 0.24, 1.3, 2.34], [x - 0.24, 1.3, 2.34]) }
        lights = red.entity(UnlitMaterial(color: StreetPaint.rgb(0xFF2A1A)), name: "brake-lights")
        root.addChild(lights); root.addChild(mate.root)
    }

    func update(pulledIn: Double, clock: Double, calm: Bool) {
        lights.isEnabled = pulledIn > 0.3
        mate.update(pulledIn > 0.15 && pulledIn < 1 ? .slowDown : .rest, clock: clock, calm: calm)
    }
}

/// People beside the road who move: some wave at the vans, and the fitters work. They are adults, they stay
/// on the pavement, and only those near the player are drawn.
@MainActor final class Bystanders {
    let root = Entity()
    private(set) var people: [(mate: Mate, distance: Double, offset: Double, sign: Mate.Sign)] = []

    init(stage: Stage) {
        root.name = "bystanders"
        let wavers: [(Double, Double, Int)] = [(118, -9.1, 0x2E7D4F), (690, -9.1, 0xF0AE1C), (764, 9.1, 0x1D4E89), (812, -9.1, 0xB3322A), (852, 9.1, 0x2E7D4F), (872, -9.1, 0xF0AE1C)]
        let fitters: [(Double, Double, Int)] = [(703, 9.6, 0x1D4E89), (731, 9.6, 0x1D4E89)]
        for (spots, sign) in [(wavers, Mate.Sign.wave), (fitters, .work)] {
            for (s, offset, shirt) in spots where stage.city.free(s, offset, reach: 2) {
                let m = Mate(shirt: shirt, standing: true)
                // Wavers face the vans as they come; fitters face away from the road, into the engine.
                stage.place(m.root, at: s, offset: offset, turn: sign == .wave ? .pi : offset > 0 ? .pi / 2 : -.pi / 2)
                people.append((m, s, offset, sign)); root.addChild(m.root)
            }
        }
    }

    func update(player: Double, track: Track, clock: Double, calm: Bool) {
        for p in people {
            let ahead = track.wrap(p.distance - player + 15)
            p.mate.root.isEnabled = ahead < 125
            if ahead < 125 { p.mate.update(p.sign, clock: clock + p.distance, calm: calm) }
        }
    }
}

/// The mate: the van's conductor, leaning out of the door on the right. Every sign is made with the arm,
/// so it works without a word. What the signs mean: docs/CULTURE_SOURCES.md.
@MainActor final class Mate {
    enum Sign: Equatable { case rest, circle, left, right, slowDown, dance, wave, work }
    let root = Entity()
    private let body = Entity(), arm = Entity(), other = Entity()
    private var sign = Sign.rest
    private let hips: SIMD3<Float>, flipped = Paint.mirrored

    /// `standing`: on the pavement, not in the door of a van.
    init(shirt: Int, standing: Bool = false) {
        root.name = standing ? "person" : "mate"; hips = standing ? [0, 1.25, 0] : [1.42, 1.62, -0.55]
        let skin = 0x5A3825
        func piece(_ hex: Int, _ draw: (inout MeshBuilder) -> Void) -> Entity { var m = MeshBuilder(); draw(&m); return m.entity(Paint.flat(StreetPaint.rgb(hex)), name: "mate") }
        // Feet on the step, leaning out past the side of the van.
        body.addChild(piece(0x2B3A55) { $0.box(foot: [0, -1.05, 0], size: [0.34, 0.95, 0.3]) })
        body.addChild(piece(shirt) { $0.box(foot: [0, -0.15, 0], size: [0.56, 0.78, 0.36], top: 1.12) })
        body.addChild(piece(skin) { m in m.cone(foot: [0, 0.66, 0], radius: 0.17, topRadius: 0.24, height: 0.2, sides: 9); m.cone(foot: [0, 0.86, 0], radius: 0.24, topRadius: 0.17, height: 0.2, sides: 9) })
        body.addChild(piece(0xF0AE1C) { m in m.cone(foot: [0, 0.99, 0], radius: 0.25, topRadius: 0.14, height: 0.16, sides: 9); m.box(foot: [0, 1, -0.24], size: [0.34, 0.05, 0.26]) })      // a cap
        for (e, x) in [(arm, Float(0.34)), (other, -0.34)] {
            e.position = [x, 0.52, 0]
            e.addChild(piece(shirt) { $0.box(foot: .zero, size: [0.2, 0.3, 0.2]) }); e.addChild(piece(skin) { m in m.box(foot: [0, 0.3, 0], size: [0.14, 0.55, 0.14]); m.box(foot: [0, 0.85, 0], size: [0.18, 0.17, 0.12]) })
            body.addChild(e)
        }
        body.position = hips; root.addChild(body)
        if flipped { root.mirror() }
        update(.rest, clock: 0, calm: true)
    }

    /// Arms are built pointing up; `out` tips one away from the body, `forward` towards the nose.
    private func set(_ e: Entity, out: Float, forward: Float) {
        let q = simd_quatf(angle: -out, axis: [0, 0, 1]) * simd_quatf(angle: -forward, axis: [1, 0, 0])
        e.orientation = flipped ? q.mirrored : q
    }

    func update(_ sign: Sign, clock: Double, calm: Bool) {
        self.sign = sign
        let t = Float(clock), swing: Float = calm ? 0 : 1
        var lean: Float = -0.3, lift: Float = 0, turn: Float = 0, bend: Float = 0
        set(other, out: -2.7, forward: 0)      // holding on
        switch sign {
        case .rest: set(arm, out: 2.5, forward: 0.3 + sin(t * 1.5) * 0.06 * swing)
        case .circle: set(arm, out: 0.1 + cos(t * 7) * 0.34, forward: sin(t * 7) * 0.34)      // a finger drawing a ring: Circle!
        case .right: lean = -0.42; set(arm, out: 1.45 + sin(t * 9) * 0.12 * swing, forward: 0)
        case .left: lean = -0.1; set(arm, out: -0.95 + sin(t * 9) * 0.12 * swing, forward: 0)
        case .slowDown: lean = -0.45; set(arm, out: 1.75 + sin(t * 8) * 0.3, forward: 0)
        case .wave: lean = 0; lift = abs(sin(t * 5)) * 0.07 * swing; set(arm, out: 0.25 + sin(t * 10) * 0.35 * swing, forward: 0); set(other, out: -2.9, forward: 0)
        case .work: lean = 0; bend = -0.75; set(arm, out: 2.9, forward: -1.0 + sin(t * 8) * 0.25 * swing); set(other, out: -2.9, forward: -1.0)      // bent over an engine
        case .dance:
            lean = -0.15 + sin(t * 6) * 0.22 * swing; lift = abs(sin(t * 6)) * 0.16 * swing; turn = sin(t * 3) * 0.5 * swing
            set(arm, out: 0.4 + sin(t * 12) * 0.3 * swing, forward: 0); set(other, out: -0.4 + sin(t * 12) * 0.3 * swing, forward: 0)
        }
        body.position = hips * [flipped ? -1 : 1, 1, 1] + [0, lift, 0]
        let q = simd_quatf(angle: lean, axis: [0, 0, 1]) * simd_quatf(angle: turn, axis: [0, 1, 0]) * simd_quatf(angle: bend, axis: [1, 0, 0])
        body.orientation = flipped ? q.mirrored : q
    }

    /// What to show at this point of a race.
    static func sign(_ race: Race) -> Sign {
        if race.phase == .countdown || race.ticks < 4 * 60 { return .circle }
        if race.phase == .finished { return race.position == 1 ? .dance : .rest }
        let here = race.track.place(at: race.player.distance).curvature, next = race.track.place(at: race.player.distance + 42).curvature
        guard abs(next) > 0.011, here * next <= 0 || abs(here) < 0.008 else { return .rest }
        return next > 0 ? .right : .left
    }
}

extension Boost {
    var words: String { switch self { case .treat(let t): t.words; case .slipstream: "Slipstream!" } }
    var symbol: String { switch self { case .treat(.kelewele): "flame.fill"; case .treat: "drop.fill"; case .slipstream: "wind" } }
}
