import RaceEngine
import RealityKit
import UIKit

/// The city around the track: Circle and its flyover, Makola, the fitters' yards, a stretch of red earth
/// and the festival straight. What is real and what is made up: docs/CULTURE_SOURCES.md. Everything stands beyond the kerb, off the road.
///
/// Shapes that share a material are merged, so all this is a few dozen draw calls.
@MainActor final class City {
    enum Stretch { case circle, makola, flyover, fitters, earth, festival }

    let root = Entity()
    private(set) var figures = 0
    var triangles: Int { meshes.values.reduce(0) { $0 + $1.triangles } }

    private let track: Track
    private var meshes: [String: MeshBuilder] = [:]
    private var materials: [String: any Material] = [:]
    /// Buildings stand behind the pavement: nothing solid comes nearer the centreline than this.
    private let frontage = 12.4
    private let street = Street.circleToMakola

    /// Everything still to be built, a little at a time.
    private var toDo: [() -> Void] = []

    /// All at once, for tests and pictures.
    convenience init(track: Track) { self.init(planning: track); while buildNext() {} }

    /// Nothing yet: call `buildNext` until it says false.
    init(planning track: Track) {
        self.track = track
        let crossing = track.crossing
        under = crossing?.under ?? -1000; over = crossing?.over ?? -1000
        root.addChild(span)
        toDo = [road, flyover, buildings, houses, traders, stalls, streetFurniture, parkedVehicles, landmarks, people, onTheRoad, drains, monument, skyline, merge]
    }

    /// Builds one more piece. False when the city is whole.
    func buildNext() -> Bool {
        guard !toDo.isEmpty else { return false }
        toDo.removeFirst()()
        return !toDo.isEmpty
    }

    private func merge() {
        for (name, mesh) in meshes.sorted(by: { $0.key < $1.key }) {
            toDo.append { [unowned self] in (name.hasPrefix("span-") ? self.span : self.root).addChild(mesh.entity(self.materials[name]!, name: name)) }
        }
        toDo += [sky, gatherCrowd]
    }

    static func stretch(at s: Double) -> Stretch {
        switch s { case ..<165: .circle; case ..<360: .makola; case ..<650: .flyover; case ..<745: .fitters; case ..<880: .earth; default: .festival }
    }

    /// The flyover's open span, in its own entity so it can turn to glass while the player is under it.
    let span = Entity()
    private let under: Double, over: Double
    private let spanHalf = 14.0
    /// True on the part of the flyover that turns to glass.
    func onSpan(_ s: Double) -> Bool { abs(s - over) < spanHalf + 8 }
    private var layer = ""
    private func setLayer(_ s: Double) { layer = abs(s - over) < spanHalf ? "span-" : "" }

    /// True where something may stand: flat ground, clear of every part of the road.
    func free(_ s: Double, _ offset: Double, reach: Double = 1) -> Bool {
        let p = track.place(at: s)
        if offset > 0, offset < 18, s > street.lane.from - 5, s < street.lane.to + 3 { return false }      // the market lane
        return p.height < 0.15 && track.clearance(of: p.offset(offset)) > abs(offset) - reach && abs(s - under) > 12
    }

    /// How far the lane's tarmac reaches to the right at this point; the road's own edge where there is no lane.
    private func laneEdge(_ s: Double) -> Double {
        let lane = street.lane, half = track.width / 2
        guard s > lane.from, s < lane.to else { return half }
        return half + (lane.outer - half) * min(1, (s - lane.from) / (lane.mouth / 2), max(0, lane.to - 1 - s) / lane.exit)
    }

    // MARK: Placing things

    /// A spot beside the road whose front (+z) faces the traffic. x runs along the pavement.
    private struct Spot {
        let origin: SIMD3<Float>, yaw: Float
        func p(_ x: Float, _ y: Float, _ z: Float) -> SIMD3<Float> { origin + simd_quatf(angle: yaw, axis: [0, 1, 0]).act([x, y, z]) }
    }

    private func spot(_ s: Double, _ offset: Double) -> Spot {
        let place = track.place(at: s), r = place.right, k = offset > 0 ? -1.0 : 1.0
        return Spot(origin: place.at(offset, 0), yaw: Float(atan2(r.x * k, r.z * k)))
    }

    private func paint(_ name: String, _ material: @autoclosure () -> any Material, _ draw: (inout MeshBuilder) -> Void) {
        let name = layer + name
        if materials[name] == nil { materials[name] = material() }
        draw(&meshes[name, default: MeshBuilder()])
    }
    private func flat(_ name: String, _ hex: Int, _ draw: (inout MeshBuilder) -> Void) { paint(name, Paint.flat(StreetPaint.rgb(hex)), draw) }
    private func dark(_ draw: (inout MeshBuilder) -> Void) { flat("dark", 0x26221F, draw) }
    private func timber(_ draw: (inout MeshBuilder) -> Void) { flat("timber", 0x7A4E2B, draw) }
    private func concrete(_ draw: (inout MeshBuilder) -> Void) { flat("concrete", 0xB5AB9C, draw) }

    // MARK: Road

    /// Four lanes of 3.5 m, one way: the lower of the two widths in the Ghana Road Design Guide. Grey
    /// bleached by the sun, white broken lane lines, plain concrete kerbs 15 cm high and sand drifting in.
    private func road() {
        let half = track.width / 2, step = 2.0, count = Int(track.length / step)
        for i in 0..<count {
            let s = Double(i) * step, a = track.place(at: s), b = track.place(at: s + step), raised = max(a.height, b.height) > 0.15
            setLayer(s + 1); defer { layer = "" }
            func strip(_ m: inout MeshBuilder, _ l: Double, _ r: Double, _ y: Float) { m.quad(a.at(l, y), a.at(r, y), b.at(r, y), b.at(l, y)) }
            flat("road", 0x6E6862) { strip(&$0, -half, half, 0.02) }
            if i % 5 < 2 { flat("lines", 0xF3EAD6) { m in for x in [-3.5, 0, 3.5] { strip(&m, x - 0.08, x + 0.08, 0.045) } } }
            for side in [-1.0, 1.0] {
                func both(_ m: inout MeshBuilder, _ near: Double, _ far: Double, _ y: Float) { strip(&m, min(side * near, side * far), max(side * near, side * far), y) }
                if raised { continue }
                if side > 0, s > street.lane.from - step, s < street.lane.to { lane(a, b, s, step); continue }
                // Sand lies against the kerb, deeper where there are no shops to sweep it.
                func drift(_ s: Double) -> Double { side * (half - (Self.stretch(at: s) == .earth ? 1.7 : 0.7) - 0.3 * sin(s * 0.21 + side) - 0.15 * sin(s * 0.57)) }
                flat("dust", 0x94795F) { m in
                    if side > 0 { m.quad(a.at(drift(s), 0.03), a.at(half, 0.03), b.at(half, 0.03), b.at(drift(s + step), 0.03)) }
                    else { m.quad(a.at(-half, 0.03), a.at(drift(s), 0.03), b.at(drift(s + step), 0.03), b.at(-half, 0.03)) }
                }
                let painted = Self.stretch(at: s) == .circle      // freshly painted round the interchange
                flat(painted ? (i % 2 == 0 ? "kerb-red" : "lines") : "kerb", painted ? (i % 2 == 0 ? 0xB3382C : 0xF3EAD6) : 0xA39A8C) { m in
                    both(&m, half, half + 0.3, 0.15)
                    let p = a.at(side * half, 0), q = b.at(side * half, 0), up = SIMD3<Float>(0, 0.15, 0)
                    if side > 0 { m.quad(q, p, p + up, q + up) } else { m.quad(p, q, q + up, p + up) }
                }
                if i % 5 == 0 { concrete { both(&$0, half + 0.3, half + 1.15, 0.14) } }    // slabs over the open gutter
                else { flat("gutter", 0x3A332C) { both(&$0, half + 0.3, half + 1.15, 0.05) } }
                if Self.stretch(at: s) != .earth { flat("pavement", 0xC9A27C) { both(&$0, half + 1.15, frontage + 0.4, 0.12) } }
            }
        }
        // Patches, cracks and tar: without something on the road to rush past, speed cannot be seen.
        for i in 0..<300 {
            let s = Double(i) * track.length / 300, x = Double((i * 47) % 113) / 113 * 11.4 - 5.7, long = 1.2 + Double(i * 31 % 17) / 5
            let a = track.place(at: s), b = track.place(at: s + long), wide = i % 2 == 0 ? 0.07 : 0.35 + Double(i * 13 % 7) / 12
            let l = max(-6.6, x - wide), r = min(6.6, x + wide)
            setLayer(s)
            flat(["crack", "patch-dark", "crack", "patch-light"][i % 4], [0x4C4743, 0x635D58, 0x4C4743, 0x767069][i % 4]) { $0.quad(a.at(l, 0.03), a.at(r, 0.03), b.at(r, 0.03), b.at(l, 0.03)) }
        }
        layer = ""
        flat("earth", 0xA0623E) { $0.quad([-900, 0, 800], [900, 0, 800], [900, 0, -1000], [-900, 0, -1000]) }
        flat("lines", 0xF3EAD6) { m in
            for i in 0..<14 { for row in 0..<2 where (i + row) % 2 == 0 {
                let a = track.place(at: 2 + Double(row)), b = track.place(at: 3 + Double(row)), l = -7 + Double(i)
                m.quad(a.at(l, 0.05), a.at(l + 1, 0.05), b.at(l + 1, 0.05), b.at(l, 0.05))
            } }
        }
    }

    /// The market lane's tarmac, the pavement with stalls between it and the road, and its own kerb.
    private func lane(_ a: Track.Place, _ b: Track.Place, _ s: Double, _ step: Double) {
        let half = track.width / 2, l = street.lane, e = laneEdge(s), f = laneEdge(s + step)
        func strip(_ m: inout MeshBuilder, _ p: Double, _ q: Double, _ p2: Double, _ q2: Double, _ y: Float) { m.quad(a.at(p, y), a.at(q, y), b.at(q2, y), b.at(p2, y)) }
        flat("patch-light", 0x767069) { strip(&$0, half, e, half, f, 0.025) }
        flat("kerb", 0xA39A8C) { m in
            strip(&m, e, e + 0.3, f, f + 0.3, 0.15)
            let up = SIMD3<Float>(0, 0.15, 0), p = a.at(e, 0), q = b.at(f, 0)
            m.quad(q, p, p + up, q + up)
        }
        flat("pavement", 0xC9A27C) { strip(&$0, e + 0.3, max(frontage + 0.4, e + 3.6), f + 0.3, max(frontage + 0.4, f + 3.6), 0.12) }
        guard s >= l.from + l.mouth, s + step <= l.to - l.exit else { return }
        flat("pavement", 0xC9A27C) { strip(&$0, half + 0.15, l.inner - 0.15, half + 0.15, l.inner - 0.15, 0.14) }
        flat("kerb", 0xA39A8C) { m in
            let up = SIMD3<Float>(0, 0.14, 0)
            m.quad(b.at(half + 0.15, 0), a.at(half + 0.15, 0), a.at(half + 0.15, 0) + up, b.at(half + 0.15, 0) + up)
            m.quad(a.at(l.inner - 0.15, 0), b.at(l.inner - 0.15, 0), b.at(l.inner - 0.15, 0) + up, a.at(l.inner - 0.15, 0) + up)
        }
        // Low tables of fruit, so a van in the lane is never hidden.
        guard Int(s) % 4 == 0 else { return }
        let at = spot(s + 1, 8), n = Int(s) / 4
        timber { $0.box(foot: at.p(0, 0.14, 0), size: [2.6, 0.75, 1.1], yaw: at.yaw) }
        let goods: [(String, Int)] = [("oranges", 0xF08A1D), ("tomatoes", 0xCF3524), ("plantain", 0x9DB02C)], g = goods[n % 3]
        flat(g.0, g.1) { m in for k in 0..<8 { m.cone(foot: at.p(-1 + Float(k % 4) * 0.66, 0.89, -0.28 + Float(k / 4) * 0.56), radius: 0.25, topRadius: 0.1, height: 0.27, sides: 7) } }
        if n % 3 == 0 { let hex = [0xB8322C, 0xF0B323][n / 3 % 2]; timber { $0.cone(foot: at.p(0, 0.14, 0), radius: 0.05, topRadius: 0.05, height: 2.5, sides: 5) }; flat("umbrella-\(hex)", hex) { $0.cone(foot: at.p(0, 2.4, 0), radius: 0.84, height: 0.4, sides: 9) } }
    }

    // MARK: On the road

    /// Holes in the red earth, the broken-down lorry with its leaves, and the market cart. Their places come
    /// from the engine, so what is seen is what is hit.
    private func onTheRoad() {
        for h in street.holes {
            let p = track.place(at: h.distance), c = p.at(h.offset, 0.035)
            flat("clay", 0x8C5233) { $0.cone(foot: c, radius: 1.5, topRadius: 1.1, height: 0.05, sides: 11) }
            dark { $0.cone(foot: c + [0, 0.045, 0], radius: 1.08, topRadius: 0.3, height: 0.012, sides: 11) }
        }
        for b in street.standing {
            let at = spot(b.distance, b.offset)
            switch b.kind {
            case .lorry: lorry(at)
            case .cart: cart(at)
            case .trotro: break
            }
        }
        let worst = street.standing.first { $0.kind == .lorry }!
        for i in 0..<9 {   // branches laid in the road: something has stopped ahead
            let s = street.leaves.lowerBound + Double(i) * (street.leaves.upperBound - street.leaves.lowerBound) / 8
            let c = track.place(at: s).at(worst.offset + Double(i * 5 % 7) * 0.4 - 1.2, 0.04)
            for k in 0..<5 {
                let a = Float(k) * 1.26 + Float(i), tip = c + [sin(a) * 0.95, 0.12, cos(a) * 0.95], wide = SIMD3<Float>(cos(a), 0, -sin(a)) * 0.24, mid = (c + tip) / 2 + [0, 0.05, 0]
                flat(k % 2 == 0 ? "leaves" : "leaves-light", k % 2 == 0 ? 0x3E6B2C : 0x55853A) { m in m.quad(c, mid + wide, tip, mid - wide); m.quad(c, mid - wide, tip, mid + wide) }
            }
        }
    }

    /// A market cart, loaded and left at the side: two wheels, a flat bed, sacks.
    private func cart(_ at: Spot) {
        timber { m in m.box(foot: at.p(0, 0.62, 0), size: [2.6, 0.14, 1.5], yaw: at.yaw); for z: Float in [-0.55, 0.55] { m.box(foot: at.p(1.7, 0.6, z), size: [1, 0.08, 0.08], yaw: at.yaw) } }
        paint("sacks", Paint.painted(StreetPaint.sacks())) { m in m.box(foot: at.p(-0.2, 0.76, 0), size: [2.1, 0.8, 1.4], yaw: at.yaw, top: 0.9); m.box(foot: at.p(-0.2, 1.56, 0), size: [1.5, 0.5, 1], yaw: at.yaw, top: 0.8) }
        dark { m in for z: Float in [-0.82, 0.82] { for t in 0..<3 { m.box(foot: at.p(-0.1, 0.02, z), size: [0.72 - Float(t) * 0.14, 0.72 - Float(2 - t) * 0.07, 0.12], yaw: at.yaw) } } }
    }

    /// Open drains, marked the way drivers do it: an old tyre with a stick and a rag in it.
    private func drains() {
        for (s, side) in [(24.0, 1.0), (140, -1), (206, -1), (330, -1), (722, 1), (744, 1), (930, -1)] where free(s, side * 7.9, reach: 1.4) {
            let at = spot(s, side * 7.75)
            dark { m in m.cone(foot: at.p(0, 0.14, 0), radius: 0.5, topRadius: 0.5, height: 0.22, sides: 10); m.box(foot: at.p(0, 0.33, 0), size: [0.75, 0.04, 0.75]) }
            timber { $0.cone(foot: at.p(0, 0.2, 0), radius: 0.05, topRadius: 0.03, height: 1.6, sides: 5) }
            flat("tomatoes", 0xCF3524) { m in m.quad(at.p(0, 1.45, 0), at.p(0.55, 1.35, 0.05), at.p(0.5, 1.75, 0.05), at.p(0, 1.8, 0)); m.quad(at.p(0.55, 1.35, 0.05), at.p(0, 1.45, 0), at.p(0, 1.8, 0), at.p(0.5, 1.75, 0.05)) }
        }
    }

    /// Circle's landmark, in our own simple shape: a round basin with jets, and a tall pale column with the
    /// black star. The real statue is a sculptor's work, so it is not copied.
    private func monument() {
        let c = Ground(44, -62).at(0)
        guard track.clearance(of: Ground(44, -62)) > 26 else { return }
        concrete { m in m.cone(foot: c, radius: 9, topRadius: 9, height: 0.8, sides: 24); m.cone(foot: c + [0, 0.8, 0], radius: 2.6, topRadius: 2.2, height: 2.2, sides: 12) }
        flat("glass", 0x40525B) { $0.cone(foot: c + [0, 0.82, 0], radius: 8.3, topRadius: 0.1, height: 0.04, sides: 24) }
        flat("lines", 0xF3EAD6) { m in
            m.box(foot: c + [0, 3, 0], size: [2.2, 15, 2.2], top: 0.55)
            for k in 0..<12 { let a = Float(k) / 12 * 2 * .pi; m.cone(foot: c + [sin(a) * 5.6, 0.85, cos(a) * 5.6], radius: 0.16, topRadius: 0.04, height: 2.6, sides: 5) }
        }
        dark { m in   // the star, on all four sides
            for side in 0..<4 { let turn = simd_quatf(angle: Float(side) * .pi / 2, axis: [0, 1, 0]), hub = SIMD3<Float>(0, 13, 0.86)
                func tip(_ i: Int) -> SIMD3<Float> { let a = Float(i) * .pi / 5, r: Float = i % 2 == 0 ? 1.5 : 0.6; return c + turn.act(hub + [-sin(a) * r, cos(a) * r, i % 2 == 0 ? 0 : 0]) }
                for i in stride(from: 0, to: 10, by: 2) { m.quad(c + turn.act(hub), tip(i + 9), tip(i), tip(i + 1)) }
            }
        }
    }

    /// People who come out for the last lap, two and three deep along the festival straight. Two halves, so
    /// they can jump in turn. Everyone stands on the pavement.
    private(set) var crowd: [Entity] = []
    private func gatherCrowd() {
        for half in 0..<2 {
            let group = Entity(); group.name = "crowd"; group.isEnabled = false
            for (c, (name, height)) in [("cable-seller", Float(2.3)), ("fabric-buyer", 2.15), ("market-shopper", 2.15)].enumerated() {
                guard let material = materials["people-\(name)"] else { continue }
                var m = MeshBuilder()
                for i in 0..<46 where i % 3 == c && (i / 3) % 2 == half {
                    for side in [-1.0, 1.0] {
                        let s = 884 + Double(i) * 2.4, row = i * 7 % 3, off = side * (8.75 + Double(row) * 0.75)
                        guard free(s, off, reach: 1.5) else { continue }
                        let p = track.place(at: s), back = SIMD3<Float>(Float(-p.forward.x), 0, Float(-p.forward.z)), inward = SIMD3<Float>(Float(p.right.x), 0, Float(p.right.z)) * Float(-side)
                        let front = normalize(back + inward * 0.5), across = cross([0, 1, 0], front) * height * 0.22, foot = p.at(off, 0.2 + Float(row) * 0.25)
                        m.quad(foot - across, foot + across, foot + across + [0, height, 0], foot - across + [0, height, 0])
                    }
                }
                if m.triangles > 0 { group.addChild(m.entity(material, name: "crowd-\(name)")) }
            }
            crowd.append(group); root.addChild(group)
        }
    }

    /// The Ring Road over Circle, from photographs of the Kwame Nkrumah Interchange: ramps between solid
    /// concrete walls, a low parapet with a dark steel rail on posts, and lamps with two arms.
    private func flyover() {
        let half = track.width / 2, step = 2.0
        for i in 0..<Int(track.length / step) {
            let s = Double(i) * step, a = track.place(at: s), b = track.place(at: s + step)
            guard max(a.height, b.height) > 0.15 else { continue }
            let open = abs(s + 1 - over) < spanHalf
            setLayer(s + 1); defer { layer = "" }
            for side in [-1.0, 1.0] {
                func wall(_ m: inout MeshBuilder, _ x: Double, _ low: (Track.Place) -> Float, _ high: (Track.Place) -> Float, outward: Bool) {
                    let p = a.offset(side * x), q = b.offset(side * x)
                    let (u, v) = (side > 0) == outward ? (a, b) : (b, a), (uu, vv) = (side > 0) == outward ? (p, q) : (q, p)
                    m.quad(uu.at(low(u)), vv.at(low(v)), vv.at(high(v)), uu.at(high(u)))
                }
                let top: (Track.Place) -> Float = { Float($0.height) + 0.6 }
                flat("parapet", 0xC2B8A6) { m in
                    wall(&m, half, { Float($0.height) }, top, outward: false)
                    let l = side > 0 ? half : -half - 0.35, r = side > 0 ? half + 0.35 : -half
                    m.quad(a.at(l, 0.6), a.at(r, 0.6), b.at(r, 0.6), b.at(l, 0.6))
                }
                flat("flyover-wall", 0xA99F8F) { m in wall(&m, half + 0.35, { open ? Float($0.height) - 1.3 : 0 }, top, outward: true) }
                dark { m in
                    for y: Float in [0.95, 1.25] { m.quad(a.at(side * (half + 0.17), y), b.at(side * (half + 0.17), y), b.at(side * (half + 0.17), y + 0.09), a.at(side * (half + 0.17), y + 0.09)); m.quad(b.at(side * (half + 0.17), y), a.at(side * (half + 0.17), y), a.at(side * (half + 0.17), y + 0.09), b.at(side * (half + 0.17), y + 0.09)) }
                    m.box(foot: a.at(side * (half + 0.17), 0.6), size: [0.12, 0.75, 0.12])
                }
            }
            if open {   // beams under the deck
                flat("road", 0x6E6862) { m in
                    m.quad(b.at(-half - 0.35, -1.3), b.at(half + 0.35, -1.3), a.at(half + 0.35, -1.3), a.at(-half - 0.35, -1.3))
                }
            }
        }
        for end in [-1.0, 1.0] {   // the walls facing the road below, and a row of columns beside its kerbs
            let p = track.place(at: over + end * spanHalf), l = p.at(-half - 0.35, 0), r = p.at(half + 0.35, 0)
            func low(_ v: SIMD3<Float>) -> SIMD3<Float> { [v.x, 0, v.z] }
            flat("flyover-wall", 0xA99F8F) { m in if end > 0 { m.quad(low(l), low(r), r, l) } else { m.quad(low(r), low(l), l, r) } }
            let q = track.place(at: over + end * 9)
            concrete { m in for x in [-5.0, 0, 5] { m.cone(foot: q.offset(x).at(0), radius: 0.6, topRadius: 0.6, height: Float(q.height) - 1.3, sides: 10) } }
        }
        for k in -4...4 where k != 0 { lamp(track.place(at: over + Double(k) * 24), side: k % 2 == 0 ? 1 : -1) }
    }

    /// A tall steel lamp with an arm each way.
    private func lamp(_ p: Track.Place, side: Double) {
        let foot = p.at(side * (p.height > 0.15 ? 7.2 : 8.75), 0), yaw = Float(atan2(p.forward.x, p.forward.z)) + .pi / 2
        flat("steel", 0x8B8C88) { m in
            m.cone(foot: foot, radius: 0.11, topRadius: 0.06, height: 8.6, sides: 6)
            m.box(foot: foot + [0, 8.5, 0], size: [0.09, 0.09, 3.6], yaw: yaw)
            for e: Float in [-1.9, 1.9] { m.box(foot: foot + [0, 8.42, 0] + simd_quatf(angle: yaw, axis: [0, 1, 0]).act([0, 0, e]), size: [0.28, 0.12, 0.7], yaw: yaw) }
        }
    }

    // MARK: The city behind the street

    private func nearest(_ g: Ground) -> Double {
        stride(from: 0, to: track.length, by: 10).min { track.place(at: $0).centre.distance(to: g) < track.place(at: $1).centre.distance(to: g) }!
    }

    /// Roofs to the horizon: low houses under rusting sheets, trees between them. From a raised camera
    /// this is most of what makes it Accra.
    private func houses() {
        var n = 0
        for gx in -20...20 { for gz in -25...18 {
            n += 1
            let h = (gx * 73 + gz * 151 + 9_001) % 997, j = Double(h % 13) - 6, k = Double(h % 17) - 8
            let g = Ground(Double(gx) * 17 + j, Double(gz) * 17 + k), gap = track.clearance(of: g)
            // Nearer where no shops face the road: beside the flyover and along the red earth.
            let s = nearest(g), open = track.place(at: s).height > 0.15 || Self.stretch(at: s) == .earth
            guard gap > (open ? 19 : 31), gap < 230 else { continue }
            if h % 6 == 0 { if gap < 130 { tree(g.at(0), 1.2 + Float(h % 5) * 0.15) }; continue }
            if h % 23 == 0 { palm(Spot(origin: g.at(0), yaw: Float(h)), 1.1); continue }
            let w = Float(8 + h % 6), d = Float(7 + h % 5), tall: Float = h % 5 == 0 ? 6 : 3.1, yaw = Float(h % 7) * 0.22 - 0.6, at = Spot(origin: g.at(0), yaw: yaw)
            let wall = [0xD9C6A0, 0xC7B79C, 0xCFA27C, 0xB9C2B4, 0xE2D6BE][h % 5]
            flat("house-\(wall)", wall) { $0.box(foot: at.p(0, 0, 0), size: [w, tall, d], yaw: yaw) }
            flat("glass", 0x40525B) { m in for x: Float in [-0.28, 0.28] { m.box(foot: at.p(w * x, tall - 1.9, 0), size: [1.3, 1.1, d + 0.08], yaw: yaw) } }
            if h % 7 == 0 {   // a flat roof waiting for its next floor
                concrete { $0.box(foot: at.p(0, tall, 0), size: [w + 0.4, 0.25, d + 0.4], yaw: yaw) }
                if gap < 110 { tank(at.p(w * 0.25, tall + 0.2, 0)) }
                continue
            }
            let ow = w / 2 + 0.7, od = d / 2 + 0.7, up = tall + 1.9, ridge = max(0.4, w / 2 - d / 2)
            iron(h) { m in
                m.quad(at.p(-ow, tall - 0.1, od), at.p(ow, tall - 0.1, od), at.p(ridge, up, 0), at.p(-ridge, up, 0), uv: [2, 1])
                m.quad(at.p(ow, tall - 0.1, -od), at.p(-ow, tall - 0.1, -od), at.p(-ridge, up, 0), at.p(ridge, up, 0), uv: [2, 1])
                m.quad(at.p(ow, tall - 0.1, od), at.p(ow, tall - 0.1, -od), at.p(ridge, up, 0), at.p(ridge, up, 0), uv: [2, 1])
                m.quad(at.p(-ow, tall - 0.1, -od), at.p(-ow, tall - 0.1, od), at.p(-ridge, up, 0), at.p(-ridge, up, 0), uv: [2, 1])
            }
        } }
        for i in 0..<150 {   // worn tracks, old grass and swept yards, so the ground is not one flat colour
            let g = Ground(Double(i * 97 % 600) - 300, Double(i * 211 % 620) - 400), gap = track.clearance(of: g), r = Float(6 + i % 9)
            guard gap > Double(r) + 9 else { continue }
            flat(["yard", "grass", "clay"][i % 3], [0xB98259, 0x85813F, 0x8C5233][i % 3]) { $0.cone(foot: g.at(0.02 + Float(i % 3) * 0.01), radius: r, height: 0.02, sides: 11) }
        }
        // Scrub and worn grass, thickest along the red earth stretch.
        for i in 0..<220 {
            let s = Double(i * 61 % 1000) * track.length / 1000, side = i % 2 == 0 ? 1.0 : -1, off = side * (13 + Double(i * 29 % 15))
            guard Self.stretch(at: s) == .earth || i % 3 == 0, free(s, off, reach: 2) else { continue }
            let c = track.place(at: s).offset(off).at(0)
            if i % 3 == 0 { flat("grass", 0x8E8A4C) { $0.cone(foot: c, radius: Float(2 + i % 4), topRadius: Float(1 + i % 3), height: 0.05, sides: 9) ; $0.cone(foot: c + [0, 0.05, 0], radius: Float(1 + i % 3), height: 0.02, sides: 9) } }
            else { flat("leaves", 0x3E6B2C) { $0.cone(foot: c, radius: 0.7, topRadius: 0.45, height: 0.55, sides: 6); $0.cone(foot: c + [0, 0.55, 0], radius: 0.45, height: 0.25, sides: 6) } }
        }
    }

    // MARK: The owner's models

    private var models: [String: Model] = [:]
    private func stamp(_ name: String, _ at: Spot, _ scale: Float = 1) {
        if models[name] == nil { models[name] = Model(name) }
        guard let model = models[name] else { return }
        for part in model.parts { flat("model-\(part.hex)", part.hex) { m in m.triangles(part.corners.map { at.p($0.x * scale, $0.y * scale, $0.z * scale) }) } }
    }
    private func palm(_ at: Spot, _ scale: Float) { stamp("Palm", at, scale) }

    /// Detailed stalls at the spots a player passes closest, and the fitters' workshop.
    private func stalls() {
        for (name, s, side) in [("Adjoa", 34.0, -1.0), ("Fruit", 62, 1), ("Prints", 188, -1), ("Fruit", 214, -1), ("Prints", 243, 1), ("Adjoa", 268, -1), ("Prints", 296, -1), ("Fruit", 322, 1), ("Adjoa", 716, -1), ("Fruit", 905, 1), ("Adjoa", 938, -1), ("Prints", 962, 1)] {
            if free(s, side * 9.6) { stamp(name, spot(s, side * 9.6)) }
        }
        for (s, side) in [(700.0, 1.0), (728, 1)] where free(s, side * 13.5, reach: 2) { stamp("Workshop", spot(s, side * 13.5)) }
        for i in 0..<9 { let s = 765 + Double(i) * 27, side = i % 2 == 0 ? 1.0 : -1; if free(s, side * 12.5, reach: 2) { palm(spot(s, side * 12.5), 0.9 + Float(i % 4) * 0.1) } }
    }

    // MARK: Buildings

    private struct Look { let wall: Int, name: String, shops: [String], fabric: Bool, floors: Int }
    private let blocks = [
        Look(wall: 0xD8BF93, name: "MAKOLA MARKET", shops: ["AUNTIE ABENA FABRICS", "GOD'S TIME TEXTILES", "ADOM WAX PRINTS"], fabric: true, floors: 3),
        Look(wall: 0xE3D3B4, name: "UNITY HOUSE", shops: ["STILL BLESSED ELECTRICALS", "ADJOA COLD DRINKS", "NO HURRY CHOP BAR"], fabric: false, floors: 3),
        Look(wall: 0xC98F62, name: "NYAME ADOM STORES", shops: ["PHONE REPAIRS", "SWEET MOTHER BAKERY", "BARBERING SHOP"], fabric: false, floors: 2),
        Look(wall: 0xA9BDB0, name: "PATIENCE PLAZA", shops: ["LACE & CLOTH", "SEAMSTRESS", "BEADS & BAGS"], fabric: true, floors: 2),
    ]
    private let kiosks: [(String, Int, Int)] = [
        ("MOBILE MONEY", 0xF2C21A, 0x231208), ("PHONES & CHARGERS", 0x6A2C7A, 0xFFF0CF), ("NII & SONS FITTERS", 0x1D4E89, 0xFFF0CF), ("STILL BLESSED TYRES", 0xB3322A, 0xFFF0CF),
        ("COLD STORE", 0x2C8AA8, 0xFFF0CF), ("GOOD MORNING WAAKYE", 0xE57A2B, 0x231208),
    ]

    private func buildings() {
        for side in [-1.0, 1.0] {
            var s = side > 0 ? 4.0 : 9.0, n = side > 0 ? 0 : 3
            while s < track.length - 6 {
                let where_ = Self.stretch(at: s), roll = (n * 7 + 3) % 5
                let isKiosk = switch where_ { case .fitters: roll != 1; case .makola: roll == 4; default: roll < 3 }
                let width: Double = isKiosk ? 6.4 : 17
                // On the inside of a bend a metre of frontage takes more than a metre of track.
                let byLane = side > 0 && s > street.lane.from - 12 && s < street.lane.to, line = byLane ? frontage + 5.2 : frontage
                let bend = track.place(at: s + width / 2).curvature * side * line
                let along = width / max(0.35, 1 - bend), middle = s + along / 2
                s += along + (isKiosk ? 1.0 : 1.6); n += 1
                let flat = [middle - along / 2, middle, middle + along / 2].allSatisfy { track.place(at: $0).height < 0.15 }
                if !flat || where_ == .earth && roll != 1 { continue }
                let depth: Double = isKiosk ? 4 : 11, at = spot(middle, side * line)
                let clear = [(-width / 2, 0.0), (width / 2, 0), (-width / 2, -depth), (width / 2, -depth), (0, -depth)].allSatisfy { x, z in
                    let p = at.p(Float(x), 0, Float(z)); return track.clearance(of: Ground(Double(p.x), Double(p.z))) > frontage - 1.6
                }
                guard clear else { continue }
                if isKiosk { kiosk(at, n) } else { block(at, n, where_) }
            }
        }
    }

    private func block(_ at: Spot, _ n: Int, _ stretch: Stretch) {
        let i = stretch == .makola ? [0, 3, 0, 2][n % 4] : [1, 2, 3][n % 3], look = blocks[i]
        let w: Float = 8.4, d: Float = 11, ground: Float = 3.9, storey: Float = 2.9, h = ground + storey * Float(look.floors)
        paint("block-\(i)", Paint.painted(StreetPaint.block(wall: StreetPaint.rgb(look.wall), name: look.name, shops: look.shops, fabric: look.fabric, floors: look.floors, seed: i))) {
            $0.quad(at.p(-w, 0, 0), at.p(w, 0, 0), at.p(w, h, 0), at.p(-w, h, 0))
        }
        paint("wall-\(i)", Paint.painted(StreetPaint.wall(StreetPaint.rgb(look.wall), seed: i))) { m in
            m.quad(at.p(w, 0, 0), at.p(w, 0, -d), at.p(w, h, -d), at.p(w, h, 0))
            m.quad(at.p(-w, 0, -d), at.p(-w, 0, 0), at.p(-w, h, 0), at.p(-w, h, -d))
            m.quad(at.p(w, 0, -d), at.p(-w, 0, -d), at.p(-w, h, -d), at.p(w, h, -d))
        }
        concrete { m in   // floor slabs stand proud, then the roof and its parapet
            for f in 0...look.floors { m.box(foot: at.p(0, ground + storey * Float(f) - 0.12, 0.1), size: [w * 2 + 0.1, 0.24, 0.5], yaw: at.yaw) }
            m.quad(at.p(-w, h, 0), at.p(w, h, 0), at.p(w, h, -d), at.p(-w, h, -d))
        }
        tank(at.p(n % 2 == 0 ? -4 : 4, h, -3)); if n % 3 == 0 { tank(at.p(1, h, -4)) }
        dark { m in for k in 0..<4 { m.box(foot: at.p(-w + 0.4 + Float(k) * 0.4, h, -0.6), size: [0.05, 0.9 + Float(k % 2) * 0.4, 0.05]) } }   // the next floor, one day
        awning(at, width: w * 2 - 0.6, height: 3.1, reach: 2.6, n)
    }

    /// The black water tank on every roof, on its stand.
    private func tank(_ foot: SIMD3<Float>) {
        concrete { $0.box(foot: foot, size: [1.7, 0.7, 1.7]) }
        dark { m in
            m.cone(foot: foot + [0, 0.7, 0], radius: 0.85, topRadius: 0.85, height: 1.5, sides: 10)
            m.cone(foot: foot + [0, 2.2, 0], radius: 0.85, topRadius: 0.25, height: 0.35, sides: 10)
        }
    }

    private func kiosk(_ at: Spot, _ n: Int) {
        let i = n % kiosks.count, k = kiosks[i], w: Float = 3.1, h: Float = 2.9, d: Float = 3.2
        paint("kiosk-\(i)", Paint.painted(StreetPaint.kiosk(k.0, paint: StreetPaint.rgb(k.1), ink: StreetPaint.rgb(k.2), seed: i))) {
            $0.quad(at.p(-w, 0.15, 0), at.p(w, 0.15, 0), at.p(w, h, 0), at.p(-w, h, 0))
        }
        paint("kiosk-side-\(i)", Paint.painted(StreetPaint.corrugated(StreetPaint.rgb(k.1), seed: i))) { m in
            m.quad(at.p(w, 0, 0), at.p(w, 0, -d), at.p(w, h, -d), at.p(w, h, 0)); m.quad(at.p(-w, 0, -d), at.p(-w, 0, 0), at.p(-w, h, 0), at.p(-w, h, -d))
        }
        iron(n) { m in   // a low rusty roof sloping to the street
            m.quad(at.p(-w - 0.4, h - 0.1, 1.3), at.p(w + 0.4, h - 0.1, 1.3), at.p(w + 0.4, h + 0.75, -d - 0.3), at.p(-w - 0.4, h + 0.75, -d - 0.3), uv: [2, 1])
            m.quad(at.p(w + 0.4, h - 0.16, 1.3), at.p(-w - 0.4, h - 0.16, 1.3), at.p(-w - 0.4, h + 0.7, -d - 0.3), at.p(w + 0.4, h + 0.7, -d - 0.3), uv: [2, 1])
        }
        timber { m in for x in [-w, w] { m.box(foot: at.p(x, 0, 1.15), size: [0.09, h - 0.1, 0.09]) } }
    }

    private func iron(_ n: Int, _ draw: (inout MeshBuilder) -> Void) {
        let i = n % 3, hex = [0xA0522D, 0x8D8A84, 0x7B3F28][i]
        paint("iron-\(i)", Paint.painted(StreetPaint.corrugated(StreetPaint.rgb(hex), seed: i + 9)), draw)
    }

    private func awning(_ at: Spot, width: Float, height: Float, reach: Float, _ n: Int) {
        let w = width / 2, hex = [0xA8322E, 0x1F5FA8, 0xD99A1E, 0xA8322E][n % 4]
        flat("awning-\(hex)", hex) { m in
            m.quad(at.p(-w, height - 0.5, reach), at.p(w, height - 0.5, reach), at.p(w, height + 0.5, 0.05), at.p(-w, height + 0.5, 0.05))
            m.quad(at.p(w, height - 0.55, reach), at.p(-w, height - 0.55, reach), at.p(-w, height + 0.45, 0.05), at.p(w, height + 0.45, 0.05))
            m.quad(at.p(-w, height - 0.85, reach), at.p(w, height - 0.85, reach), at.p(w, height - 0.5, reach), at.p(-w, height - 0.5, reach))
        }
        timber { m in for k in 0...3 { m.box(foot: at.p(-w + Float(k) * width / 3, 0, reach - 0.05), size: [0.08, height - 0.5, 0.08]) } }
    }

    // MARK: Street life

    /// How closely traders sit, in metres: shoulder to shoulder at Makola.
    private func gap(_ s: Double) -> Double { switch Self.stretch(at: s) { case .makola: 5.2; case .circle: 8; case .flyover: 12; case .fitters: 16; case .earth: 34; case .festival: 12 } }

    private func traders() {
        for side in [-1.0, 1.0] {
            var s = side > 0 ? 16.0 : 20.0, n = side > 0 ? 0 : 5
            while s < track.length - 8 {
                defer { s += gap(s); n += 1 }
                guard free(s, side * 10.5) else { continue }
                let at = spot(s, side * 10.5)
                timber { m in
                    m.box(foot: at.p(0, 0.14, 0), size: [2.2, 0.8, 1], yaw: at.yaw)
                    m.cone(foot: at.p(0, 0.14, -0.5), radius: 0.05, topRadius: 0.05, height: 2.9, sides: 5)
                }
                let hex = [0xB8322C, 0xF0B323, 0x2467B0, 0xB8322C, 0x2E7D4F][n % 5]
                flat("umbrella-\(hex)", hex) { $0.cone(foot: at.p(0, 2.7, -0.5), radius: 1.75, height: 0.6, sides: 9) }
                let goods: [(String, Int)] = [("oranges", 0xF08A1D), ("tomatoes", 0xCF3524), ("plantain", 0x9DB02C)], g = goods[n % 3]
                flat(g.0, g.1) { m in for k in 0..<10 {   // round fruit: a bowl below, a dome above
                    let foot = at.p(-0.88 + Float(k % 5) * 0.44, 0.94, -0.25 + Float(k / 5) * 0.45)
                    m.cone(foot: foot, radius: 0.11, topRadius: 0.21, height: 0.14, sides: 7); m.cone(foot: foot + [0, 0.14, 0], radius: 0.21, topRadius: 0.08, height: 0.17, sides: 7)
                } }
                if Self.stretch(at: s) == .makola {   // cloth hung out beside the stall
                    let c = n % 4
                    paint("cloth-\(c)", Paint.painted(Paint.picture(256, 256) { x in for k in 0..<4 { StreetPaint.cloth(x, .init(x: CGFloat(k) * 64, y: 0, width: 62, height: 256), c * 2 + k) } })) { m in
                        m.quad(at.p(1.3, 0.7, -0.5), at.p(3.7, 0.7, -0.5), at.p(3.7, 2.5, -0.5), at.p(1.3, 2.5, -0.5))
                        m.quad(at.p(3.7, 0.7, -0.52), at.p(1.3, 0.7, -0.52), at.p(1.3, 2.5, -0.52), at.p(3.7, 2.5, -0.52))
                    }
                    timber { $0.box(foot: at.p(2.5, 2.5, -0.5), size: [2.6, 0.07, 0.07], yaw: at.yaw) }
                }
                if Self.stretch(at: s) == .fitters {  // stacked tyres
                    dark { m in for k in 0..<4 { m.cone(foot: at.p(2.1, 0.14 + Float(k) * 0.27, 0), radius: 0.48, topRadius: 0.48, height: 0.23, sides: 10); m.cone(foot: at.p(3.2, 0.14 + Float(k % 3) * 0.27, 0.1), radius: 0.48, topRadius: 0.48, height: 0.23, sides: 10) } }
                }
            }
        }
    }

    private func streetFurniture() {
        // Leaning poles with a tangle of wires down the left, street lamps down the right.
        let every = 30.0, count = Int(track.length / every)
        func head(_ i: Int, _ wire: Int) -> SIMD3<Float> { spot(Double(i % count) * every + 12, -8.8).p(-0.9 + Float(wire % 3) * 0.9, 7.7 - Float(wire / 3) * 0.7, 0) }
        for i in 0..<count {
            let s = Double(i) * every + 12, pole = spot(s, -8.8)
            if i % 2 == 0, track.place(at: s + 15).height < 0.15, abs(s + 15 - under) > 14, free(s + 15, 8.75) { lamp(track.place(at: s + 15), side: 1) }
            let stands = free(s, -8.8), next = free(s + every, -8.8) && abs(s + every / 2 - under) > 16 && i + 1 < count
            if stands { timber { m in
                m.cone(foot: pole.p(0, 0, 0), radius: 0.16, topRadius: 0.1, height: 8.2, sides: 6)
                for y: Float in [7.6, 6.9] { m.box(foot: pole.p(0, y, 0), size: [2.2, 0.12, 0.12], yaw: pole.yaw) }
            } }
            if stands && next { dark { m in
                for w in 0..<6 {
                    let a = head(i, w), b = head(i + 1, w), sag: Float = 0.7 + Float((i + w) % 3) * 0.45
                    func at(_ t: Float) -> SIMD3<Float> { a + (b - a) * t - [0, sag * 4 * t * (1 - t), 0] }
                    for k in 0..<5 {
                        let p = at(Float(k) / 5), q = at(Float(k + 1) / 5), up = SIMD3<Float>(0, 0.035, 0)
                        m.quad(p, q, q + up, p + up); m.quad(q, p, p + up, q + up)
                    }
                }
            } }
            // Broad shade trees: neem and mango line these roads.
            let far = (i % 4 < 2 ? 1 : -1) * 12.2
            if Self.stretch(at: s + 7) != .makola, free(s + 7, far) { tree(spot(s + 7, far).origin, 0.9 + Float(i % 3) * 0.15) }
        }
        for (s, top, bottom, hex) in [(70.0, "AKWAABA", "WELCOME TO ACCRA", 0x0D5C3B), (312.0, "MAKOLA", "CLOTH, BEADS, EVERYTHING", 0x9E2A20), (778.0, "ACCRA CITY CUP", "CIRCLE TO MAKOLA", 0x9E2A20), (915.0, "DRINK WATER", "ADJOA'S IS THE COLDEST", 0x1D4E89)] {
            guard free(s, -11.6) else { continue }
            let b = spot(s, -11.6), turn = b.yaw - 0.9
            func p(_ x: Float, _ y: Float) -> SIMD3<Float> { b.origin + simd_quatf(angle: turn, axis: [0, 1, 0]).act([x, y, 0]) }
            paint("board-\(Int(s))", Paint.painted(StreetPaint.billboard(top, bottom, StreetPaint.rgb(hex)))) { $0.quad(p(-3.6, 6.4), p(3.6, 6.4), p(3.6, 10), p(-3.6, 10)) }
            dark { m in for x: Float in [-2, 2] { m.box(foot: p(x, 0), size: [0.22, 6.5, 0.22]) }; m.quad(p(3.6, 6.4), p(-3.6, 6.4), p(-3.6, 10), p(3.6, 10)) }
        }
    }

    private func tree(_ foot: SIMD3<Float>, _ k: Float) {
        timber { $0.cone(foot: foot, radius: 0.3 * k, topRadius: 0.2 * k, height: 3.6 * k, sides: 7) }
        for (i, b) in [SIMD3<Float>(0, 3, 0), [1.4, 3.4, 0.6], [-1.3, 3.3, 0.8], [0.3, 3.6, -1.4], [0, 4.5, 0]].enumerated() {
            flat(i % 2 == 0 ? "leaves" : "leaves-light", i % 2 == 0 ? 0x3E6B2C : 0x55853A) { m in
                let r: Float = 1.75 * k
                m.cone(foot: foot + b * k, radius: r * 0.55, topRadius: r, height: r * 0.45, sides: 8)
                m.cone(foot: foot + b * k + [0, r * 0.45, 0], radius: r, topRadius: r * 0.6, height: r * 0.6, sides: 8)
                m.cone(foot: foot + b * k + [0, r * 1.05, 0], radius: r * 0.6, topRadius: 0, height: r * 0.3, sides: 8)
            }
        }
    }

    // MARK: Parked vehicles (in side bays beyond the kerb, never on the course)

    private func parkedVehicles() {
        for (i, s) in [22.0, 48, 78, 84, 128, 134, 140, 226, 284, 340, 692, 738, 812, 872, 894, 926, 950, 984].enumerated() {
            guard free(s, (i % 2 == 0 ? 1 : -1) * 10.6) else { continue }
            let at = spot(s, (i % 2 == 0 ? 1 : -1) * 10.6)
            if i % 3 == 1 { waitingTrotro(at) } else { taxi(at) }
        }
        for (s, o) in [(255.0, 10.9), (710, -10.9), (846, 10.9)] where free(s, o) { lorry(spot(s, o)) }
    }

    private func taxi(_ at: Spot) {
        let l: Float = 2.1, w: Float = 0.85
        paint("taxi", Paint.painted(StreetPaint.taxiSide())) { m in
            m.quad(at.p(-l, 0.4, w), at.p(l, 0.4, w), at.p(l, 1, w), at.p(-l, 1, w)); m.quad(at.p(l, 0.4, -w), at.p(-l, 0.4, -w), at.p(-l, 1, -w), at.p(l, 1, -w))
        }
        flat("trotro-stripe", 0xF0AE1C) { m in
            m.quad(at.p(l, 0.4, w), at.p(l, 0.4, -w), at.p(l, 1, -w), at.p(l, 1, w)); m.quad(at.p(-l, 0.4, -w), at.p(-l, 0.4, w), at.p(-l, 1, w), at.p(-l, 1, -w))
            m.quad(at.p(-l, 1, w), at.p(l, 1, w), at.p(l, 1, -w), at.p(-l, 1, -w))
            m.box(foot: at.p(0, 1.62, 0), size: [0.7, 0.22, 0.3], yaw: at.yaw)
        }
        flat("glass", 0x40525B) { $0.box(foot: at.p(-0.1, 1, 0), size: [2.3, 0.6, 1.55], yaw: at.yaw, top: 0.78) }
        wheels(at, [-1.3, 1.3], w)
    }

    private func waitingTrotro(_ at: Spot) {
        flat("trotro-white", 0xE9E2D2) { m in m.box(foot: at.p(0, 0.45, 0), size: [4.8, 1, 1.9], yaw: at.yaw); m.box(foot: at.p(0.1, 2.05, 0), size: [4.3, 0.3, 1.7], yaw: at.yaw, top: 0.92) }
        flat("glass", 0x40525B) { $0.box(foot: at.p(0.05, 1.45, 0), size: [4.6, 0.62, 1.8], yaw: at.yaw, top: 0.95) }
        flat("trotro-stripe", 0xF0AE1C) { $0.box(foot: at.p(0, 0.95, 0), size: [4.84, 0.2, 1.94], yaw: at.yaw) }
        // Luggage on the roof.
        for k in 0..<4 { flat(["umbrella-\(0xB8322C)", "timber"][k % 2], [0xB8322C, 0x7A4E2B][k % 2]) { $0.box(foot: at.p(-1.5 + Float(k) * 0.95, 2.35, 0), size: [0.8, 0.35 + Float(k % 3) * 0.15, 1.1], yaw: at.yaw) } }
        wheels(at, [-1.5, 1.5], 0.95)
    }

    private func lorry(_ at: Spot) {
        flat("lorry", 0x2B5C8E) { m in m.box(foot: at.p(-3.1, 0.7, 0), size: [1.7, 2.1, 2.1], yaw: at.yaw); m.box(foot: at.p(0.9, 0.9, 0), size: [6, 1.1, 2.2], yaw: at.yaw) }
        paint("sacks", Paint.painted(StreetPaint.sacks())) { m in m.box(foot: at.p(0.9, 2, 0), size: [6.1, 1.6, 2.4], yaw: at.yaw, top: 1.08); m.box(foot: at.p(0.9, 3.6, 0), size: [6.5, 1.3, 2.5], yaw: at.yaw, top: 0.7) }
        flat("oranges", 0xF08A1D) { $0.box(foot: at.p(0.9, 4.8, 0), size: [5, 0.35, 2], yaw: at.yaw, top: 0.8) }
        wheels(at, [-2.9, 0.6, 2.9], 1.05)
    }

    private func wheels(_ at: Spot, _ xs: [Float], _ w: Float) {
        dark { m in for x in xs { for z in [-w, w] { for t in 0..<3 { m.box(foot: at.p(x, 0.02, z), size: [0.62 - Float(t) * 0.12, 0.6 - Float(2 - t) * 0.06, 0.2], yaw: at.yaw) } } } }
    }

    // MARK: Landmarks

    private func landmarks() {
        // The brown office tower with masts on its roof that stands beside Circle.
        let tower: SIMD3<Float> = [-46, 0, -152]
        for f in 0..<12 {
            flat("tower", 0x8B6A52) { $0.box(foot: tower + [0, Float(f) * 3.3, 0], size: [17, 1.7, 15]) }
            flat("glass", 0x40525B) { $0.box(foot: tower + [0, Float(f) * 3.3 + 1.7, 0], size: [16.2, 1.6, 14.2]) }
        }
        dark { m in for x: Float in [-4, -1, 3] { m.cone(foot: tower + [x, 39.6, 0], radius: 0.2, topRadius: 0.05, height: 9, sides: 5) } }
        roadSign(at: 62, "CIRCLE"); roadSign(at: 172, "MAKOLA"); roadSign(at: 384, "RING ROAD")
        for s in [900.0, 922, 944] { bunting(at: s) }      // well before the arch, so its words stay clear
        // Finish arch in festival white.
        let a = track.place(at: track.length - 1)
        flat("lines", 0xF3EAD6) { m in for o in [-8.0, 8] { m.box(foot: a.at(o, 0), size: [0.5, 13.6, 0.5]) } }
        paint("arch", Paint.painted(Paint.banner("ACCRA CITY CUP"))) { m in
            m.quad(a.at(-8, 11.6), a.at(8, 11.6), a.at(8, 13.6), a.at(-8, 13.6)); m.quad(a.at(8, 11.6), a.at(-8, 11.6), a.at(-8, 13.6), a.at(8, 13.6))   // above the camera
        }
    }

    /// The big green gantry signs over the road.
    private func roadSign(at s: Double, _ text: String) {
        let p = track.place(at: s)
        concrete { m in for o in [-8.4, 8.4] { m.box(foot: p.at(o, 0), size: [0.3, 14, 0.3]) }; for y: Float in [12.6, 13.4] { m.quad(p.at(-8.4, y), p.at(8.4, y), p.at(8.4, y + 0.16), p.at(-8.4, y + 0.16)) } }   // above the camera
        paint("sign-\(text)", Paint.painted(Paint.picture(768, 256) { c in
            Paint.fill(c, StreetPaint.rgb(0xFFF0CF), 0, 0, 768, 256); Paint.fill(c, StreetPaint.rgb(0x0F5A3C), 10, 10, 748, 236)
            Paint.write(text + "  ↑", size: 120, color: StreetPaint.rgb(0xFFF0CF), centre: .init(x: 384, y: 128))
        })) { m in
            let f = track.place(at: s - 0.5)   // hung in front of the gantry
            m.quad(f.at(0.4, 11.8), f.at(6.6, 11.8), f.at(6.6, 13.85), f.at(0.4, 13.85))
        }
    }

    private func bunting(at s: Double) {
        let p = track.place(at: s), n = 22
        for i in 0..<n {
            func at(_ k: Int) -> SIMD3<Float> { let t = Double(k) / Double(n); return p.at(-8.6 + 17.2 * t, Float(14 - 1.4 * 4 * t * (1 - t))) }
            let a = at(i), b = at(i + 1), tip = (a + b) / 2 - [0, 0.75, 0], hex = [0xC1272D, 0xF2B21C, 0x1E7A4C][i % 3]
            flat("flag-\(hex)", hex) { m in m.quad(tip, tip, b, a); m.quad(tip, tip, a, b) }
        }
        timber { m in for o in [-8.6, 8.6] { m.box(foot: p.at(o, 0), size: [0.14, 14, 0.14]) } }
    }

    // MARK: People

    /// The painted figures. A little larger than life, so faces read on a phone.
    private func people() {
        let cast: [(String, Float)] = [("water-seller", 2.75), ("cable-seller", 2.3), ("fabric-buyer", 2.15), ("market-shopper", 2.15), ("banana-porter", 2.1)]
        var pictures: [String: CGFloat] = [:]
        for (name, _) in cast {
            guard let url = Bundle.main.url(forResource: name, withExtension: "png"), let image = UIImage(contentsOfFile: url.path) else { assertionFailure("missing cut-out \(name)"); continue }
            pictures[name] = image.size.width / image.size.height
            materials["people-\(name)"] = Paint.painted(image, cutOut: true)
        }
        for side in [-1.0, 1.0] {
            var s = side > 0 ? 11.0 : 13.5, n = side > 0 ? 0 : 2
            while s < track.length - 8 {
                defer { s += gap(s) * 0.55; n += 1 }
                var (name, height) = cast[n % 5]
                let behindStall = name == "banana-porter"      // painted from the waist up: she stands at a table
                if behindStall && Self.stretch(at: s) != .makola { (name, height) = cast[(n + 1) % 4] }
                let p = track.place(at: s), near = 8.9 + Double(n * 5 % 4) * 0.14
                guard let shape = pictures[name], free(s, side * near) else { continue }
                let back = SIMD3<Float>(Float(-p.forward.x), 0, Float(-p.forward.z)), inward = SIMD3<Float>(Float(p.right.x), 0, Float(p.right.z)) * Float(-side)
                let front = normalize(back + inward * 0.4), half = height * Float(shape) / 2, across = cross([0, 1, 0], front) * half
                let low: Float = name == "banana-porter" ? 0.5 : 0.2, foot = p.at(side * near, low)
                paint("people-\(name)", Paint.flat(.magenta)) { $0.quad(foot - across, foot + across, foot + across + [0, height, 0], foot - across + [0, height, 0]) }
                timber { m in
                    if name == "banana-porter" { m.box(foot: p.at(side * near, 0.14) + front * 0.32, size: [half * 2, 0.95, 0.55], yaw: atan2(front.x, front.z)) }
                    else { m.box(foot: p.at(side * near, 0.14), size: [half * 1.4, 0.1, 0.5], yaw: atan2(front.x, front.z)) }
                }
                figures += 1
            }
        }
    }

    // MARK: Beyond the street

    /// Accra's low skyline: pale office blocks, a round one, and a red and white mast.
    private func skyline() {
        for i in 0..<26 {
            let a = Double(i) / 26 * 2 * .pi, r = 330.0 + Double(i * 37 % 60)
            let foot = Ground(cos(a) * r, -80 + sin(a) * r).at(0), h = Float(10 + i * 13 % 17)
            flat("skyline-\(i % 2)", [0xCFCBBE, 0xC3C6C0][i % 2]) { $0.box(foot: foot, size: [Float(20 + i * 7 % 16), h, 18], yaw: Float(a)) }
        }
        concrete { m in for k in 0..<5 { m.cone(foot: [90, Float(k) * 7, -430], radius: 24, topRadius: 26, height: 4.5, sides: 18) } }
        dark { m in for k in 0..<5 { m.cone(foot: [90, Float(k) * 7 + 4.5, -430], radius: 22, topRadius: 22, height: 2.5, sides: 18) } }
        for k in 0..<8 { flat(k % 2 == 0 ? "umbrella-\(0xB8322C)" : "lines", k % 2 == 0 ? 0xB8322C : 0xF3EAD6) { $0.cone(foot: [-60, Float(k) * 9, -420], radius: 1.8 - Float(k) * 0.2, topRadius: 1.6 - Float(k) * 0.2, height: 9, sides: 5) } }
    }

    private func sky() {
        guard let cg = Paint.sky.cgImage, let t = try? TextureResource(image: cg, options: .init(semantic: .color)) else { return }
        var m = UnlitMaterial(applyPostProcessToneMap: false)
        m.color = .init(texture: .init(t)); m.faceCulling = .none
        let dome = ModelEntity(mesh: .generateSphere(radius: 900), materials: [m])
        dome.name = "sky"; dome.position = [0, 0, -80]
        root.addChild(dome); self.dome = dome
    }

    private var dome: ModelEntity?
    func tintSky(_ color: UIColor) {
        guard var m = dome?.model?.materials.first as? UnlitMaterial else { return }
        m.color.tint = color; dome?.model?.materials = [m]
    }
}
