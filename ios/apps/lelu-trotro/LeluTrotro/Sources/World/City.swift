import RaceEngine
import RealityKit
import UIKit

/// The street around the track, in five stretches after the brief: Circle, the shops, Makola, the
/// fitters' yards, and the festival straight. Everything stands beyond the kerb, off the road.
///
/// Shapes that share a material are merged, so all this is a few dozen draw calls.
@MainActor final class City {
    enum Stretch { case circle, shops, makola, fitters, festival }

    let root = Entity()
    private(set) var figures = 0
    var triangles: Int { meshes.values.reduce(0) { $0 + $1.triangles } }

    private let track: Track
    private var meshes: [String: MeshBuilder] = [:]
    private var materials: [String: any Material] = [:]
    /// Buildings stand behind the pavement: nothing solid comes nearer the centreline than this.
    private let frontage = 12.4

    init(track: Track) {
        self.track = track
        road(); buildings(); traders(); streetFurniture(); parkedVehicles(); landmarks(); people(); skyline()
        for (name, mesh) in meshes.sorted(by: { $0.key < $1.key }) { root.addChild(mesh.entity(materials[name]!, name: name)) }
        sky()
    }

    static func stretch(at s: Double) -> Stretch {
        switch s { case ..<230: .circle; case ..<430: .shops; case ..<760: .makola; case ..<960: .fitters; default: .festival }
    }

    // MARK: Placing things

    /// A spot beside the road whose front (+z) faces the traffic. x runs along the pavement.
    private struct Spot {
        let origin: SIMD3<Float>, yaw: Float
        func p(_ x: Float, _ y: Float, _ z: Float) -> SIMD3<Float> { origin + simd_quatf(angle: yaw, axis: [0, 1, 0]).act([x, y, z]) }
    }

    private func spot(_ s: Double, _ offset: Double) -> Spot {
        let place = track.place(at: s), r = place.right, k = offset > 0 ? -1.0 : 1.0
        return Spot(origin: place.offset(offset).at(0), yaw: Float(atan2(r.x * k, r.z * k)))
    }

    private func paint(_ name: String, _ material: @autoclosure () -> any Material, _ draw: (inout MeshBuilder) -> Void) {
        if materials[name] == nil { materials[name] = material() }
        draw(&meshes[name, default: MeshBuilder()])
    }
    private func flat(_ name: String, _ hex: Int, _ draw: (inout MeshBuilder) -> Void) { paint(name, Paint.flat(StreetPaint.rgb(hex)), draw) }
    private func dark(_ draw: (inout MeshBuilder) -> Void) { flat("dark", 0x26221F, draw) }
    private func timber(_ draw: (inout MeshBuilder) -> Void) { flat("timber", 0x7A4E2B, draw) }
    private func concrete(_ draw: (inout MeshBuilder) -> Void) { flat("concrete", 0xB5AB9C, draw) }

    // MARK: Road

    private func road() {
        let half = track.width / 2, step = 2.0, count = Int(track.length / step)
        for i in 0..<count {
            let a = track.place(at: Double(i) * step), b = track.place(at: Double(i + 1) * step)
            func strip(_ m: inout MeshBuilder, _ l: Double, _ r: Double, _ y: Float) { m.quad(a.offset(l).at(y), a.offset(r).at(y), b.offset(r).at(y), b.offset(l).at(y)) }
            flat("road", 0x55504E) { strip(&$0, -half, half, 0.02) }
            if i % 4 < 2 { flat("lines", 0xF3EAD6) { strip(&$0, -0.1, 0.1, 0.045) } }
            for side in [-1.0, 1.0] {
                func both(_ m: inout MeshBuilder, _ near: Double, _ far: Double, _ y: Float) { strip(&m, min(side * near, side * far), max(side * near, side * far), y) }
                flat("dust", 0x8E6A50) { both(&$0, half - 0.9, half, 0.03) }              // red dust drifts in from the edge
                flat(i % 2 == 0 ? "kerb-black" : "kerb-white", i % 2 == 0 ? 0x2A2726 : 0xF1EBDD) { m in   // painted kerbs
                    both(&m, half, half + 0.45, 0.2)
                    let p = a.offset(side * half), q = b.offset(side * half)
                    if side > 0 { m.quad(q.at(0), p.at(0), p.at(0.2), q.at(0.2)) } else { m.quad(p.at(0), q.at(0), q.at(0.2), p.at(0.2)) }
                }
                if i % 5 == 0 { concrete { both(&$0, half + 0.45, half + 1.25, 0.19) } }    // slabs over the open gutter
                else { flat("gutter", 0x3A332C) { both(&$0, half + 0.45, half + 1.25, 0.06) } }
                flat("pavement", 0xC9A27C) { both(&$0, half + 1.25, frontage + 0.4, 0.14) }
            }
        }
        // Patches, cracks and skid marks: without something on the road to rush past, speed cannot be seen.
        for i in 0..<430 {
            let s = Double(i) * track.length / 430, x = Double((i * 47) % 113) / 113 * 11.4 - 5.7, long = 1.2 + Double(i * 31 % 17) / 5
            let a = track.place(at: s), b = track.place(at: s + long), wide = i % 4 == 0 ? 0.13 : 0.5 + Double(i * 13 % 7) / 7
            let l = max(-6.6, x - wide), r = min(6.6, x + wide)
            flat(["patch-dark", "patch-light", "patch-dark", "patch-dust"][i % 4], [0x403C3B, 0x6B6462, 0x403C3B, 0x7A6353][i % 4]) { $0.quad(a.offset(l).at(0.03), a.offset(r).at(0.03), b.offset(r).at(0.03), b.offset(l).at(0.03)) }
        }
        flat("earth", 0xB4683F) { $0.quad([-600, 0, 600], [900, 0, 600], [900, 0, -800], [-600, 0, -800]) }
        flat("lines", 0xF3EAD6) { m in
            for i in 0..<14 { for row in 0..<2 where (i + row) % 2 == 0 {
                let a = track.place(at: 2 + Double(row)), b = track.place(at: 3 + Double(row)), l = -7 + Double(i)
                m.quad(a.offset(l).at(0.05), a.offset(l + 1).at(0.05), b.offset(l + 1).at(0.05), b.offset(l).at(0.05))
            } }
        }
    }

    // MARK: Buildings

    private struct Look { let wall: Int, name: String, shops: [String], fabric: Bool, floors: Int }
    private let blocks = [
        Look(wall: 0xD8BF93, name: "MAKOLA MARKET", shops: ["AUNTIE ABENA FABRICS", "GOD'S TIME TEXTILES", "ADOM WAX PRINTS"], fabric: true, floors: 3),
        Look(wall: 0xE3D3B4, name: "UNITY HOUSE", shops: ["STILL BLESSED ELECTRICALS", "ADJOA COLD DRINKS", "NO HURRY CHOP BAR"], fabric: false, floors: 3),
        Look(wall: 0xC98F62, name: "NYAME ADOM STORES", shops: ["PHONE REPAIRS", "SWEET MOTHER BAKERY", "BARBERING SHOP"], fabric: false, floors: 2),
        Look(wall: 0xA9BDB0, name: "PATIENCE PLAZA", shops: ["LACE & KENTE", "SEAMSTRESS", "BEADS & BAGS"], fabric: true, floors: 2),
    ]
    private let kiosks: [(String, Int, Int)] = [
        ("MOBILE MONEY", 0xF2C21A, 0x231208), ("NII & SONS FITTERS", 0x1D4E89, 0xFFF0CF), ("STILL BLESSED TYRES", 0xB3322A, 0xFFF0CF),
        ("COLD STORE", 0x2C8AA8, 0xFFF0CF), ("SPARE PARTS", 0x2E7D4F, 0xFFF0CF), ("GOOD MORNING WAAKYE", 0xE57A2B, 0x231208),
    ]

    private func buildings() {
        for side in [-1.0, 1.0] {
            var s = side > 0 ? 4.0 : 9.0, n = side > 0 ? 0 : 3
            while s < track.length - 6 {
                let where_ = Self.stretch(at: s), roll = (n * 7 + 3) % 5
                let isKiosk = switch where_ { case .fitters: roll != 1; case .makola: roll == 4; case .shops: roll < 2; default: roll < 3 }
                let width: Double = isKiosk ? 6.4 : 17
                // On the inside of a bend a metre of frontage takes more than a metre of track.
                let bend = track.place(at: s + width / 2).curvature * side * frontage
                let along = width / max(0.35, 1 - bend), middle = s + along / 2
                s += along + (isKiosk ? 1.0 : 1.6); n += 1
                if abs(middle - 105) < 9 { continue }                       // the flyover crosses here
                let depth: Double = isKiosk ? 4 : 11, at = spot(middle, side * frontage)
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
    private func gap(_ s: Double) -> Double { switch Self.stretch(at: s) { case .makola: 5.2; case .circle: 11; case .shops: 14; case .fitters: 22; case .festival: 17 } }

    private func traders() {
        for side in [-1.0, 1.0] {
            var s = side > 0 ? 16.0 : 20.0, n = side > 0 ? 0 : 5
            while s < track.length - 8 {
                defer { s += gap(s); n += 1 }
                if abs(s - 105) < 7 { continue }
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
            let pole = spot(Double(i) * every + 12, -8.8), s = Double(i) * every + 12
            timber { m in
                m.cone(foot: pole.p(0, 0, 0), radius: 0.16, topRadius: 0.1, height: 8.2, sides: 6)
                for y: Float in [7.6, 6.9] { m.box(foot: pole.p(0, y, 0), size: [2.2, 0.12, 0.12], yaw: pole.yaw) }
            }
            dark { m in
                for w in 0..<6 {
                    let a = head(i, w), b = head(i + 1, w), sag: Float = 0.7 + Float((i + w) % 3) * 0.45
                    func at(_ t: Float) -> SIMD3<Float> { a + (b - a) * t - [0, sag * 4 * t * (1 - t), 0] }
                    for k in 0..<5 {
                        let p = at(Float(k) / 5), q = at(Float(k + 1) / 5), up = SIMD3<Float>(0, 0.035, 0)
                        m.quad(p, q, q + up, p + up); m.quad(q, p, p + up, q + up)
                    }
                }
            }
            let lamp = spot(s + 15, 8.7)
            concrete { m in m.cone(foot: lamp.p(0, 0, 0), radius: 0.11, topRadius: 0.07, height: 8, sides: 6); m.box(foot: lamp.p(0, 7.9, 1), size: [0.12, 0.1, 2.2], yaw: lamp.yaw) }
            // Broad shade trees, not palms: neem and mango line these roads.
            if i % 2 == 0, Self.stretch(at: s + 7) != .makola { tree(spot(s + 7, (i % 4 == 0 ? 1 : -1) * 11.3).origin, 0.9 + Float(i % 3) * 0.15) }
        }
        for (s, top, bottom, hex) in [(185.0, "AKWAABA", "WELCOME TO ACCRA", 0x0D5C3B), (420.0, "ACCRA CITY CUP", "CIRCLE TO MAKOLA", 0x9E2A20), (905.0, "DRINK WATER", "ADJOA'S IS THE COLDEST", 0x1D4E89)] {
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
        for (i, s) in [28.0, 50, 72, 140, 162, 245, 290, 335, 380, 985, 1020, 1100, 1150].enumerated() {
            let at = spot(s, (i % 2 == 0 ? 1 : -1) * 10.6)
            if i % 3 == 1 { waitingTrotro(at) } else { taxi(at) }
        }
        lorry(spot(436, 10.9)); lorry(spot(705, -10.9))
    }

    private func taxi(_ at: Spot) {
        let l: Float = 2.1, w: Float = 0.85
        paint("taxi", Paint.painted(StreetPaint.taxiSide())) { m in
            m.quad(at.p(-l, 0.4, w), at.p(l, 0.4, w), at.p(l, 1, w), at.p(-l, 1, w)); m.quad(at.p(l, 0.4, -w), at.p(-l, 0.4, -w), at.p(-l, 1, -w), at.p(l, 1, -w))
        }
        flat("taxi-orange", 0xF08A1D) { m in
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
        flat("trotro-stripe", 0x1D4E89) { $0.box(foot: at.p(0, 0.95, 0), size: [4.84, 0.2, 1.94], yaw: at.yaw) }
        // Luggage on the roof.
        for k in 0..<4 { flat(["umbrella-\(0xB8322C)", "timber"][k % 2], [0xB8322C, 0x7A4E2B][k % 2]) { $0.box(foot: at.p(-1.5 + Float(k) * 0.95, 2.35, 0), size: [0.8, 0.35 + Float(k % 3) * 0.15, 1.1], yaw: at.yaw) } }
        wheels(at, [-1.5, 1.5], 0.95)
    }

    private func lorry(_ at: Spot) {
        flat("lorry", 0x2B5C8E) { m in m.box(foot: at.p(-3.1, 0.7, 0), size: [1.7, 2.1, 2.1], yaw: at.yaw); m.box(foot: at.p(0.9, 0.9, 0), size: [6, 1.1, 2.2], yaw: at.yaw) }
        paint("sacks", Paint.painted(StreetPaint.sacks())) { m in m.box(foot: at.p(0.9, 2, 0), size: [6.1, 1.6, 2.4], yaw: at.yaw, top: 1.08); m.box(foot: at.p(0.9, 3.6, 0), size: [6.5, 1.3, 2.5], yaw: at.yaw, top: 0.7) }
        flat("tarpaulin", 0xE06A20) { $0.box(foot: at.p(0.9, 4.8, 0), size: [5, 0.35, 2], yaw: at.yaw, top: 0.8) }
        wheels(at, [-2.9, 0.6, 2.9], 1.05)
    }

    private func wheels(_ at: Spot, _ xs: [Float], _ w: Float) {
        dark { m in for x in xs { for z in [-w, w] { for t in 0..<3 { m.box(foot: at.p(x, 0.02, z), size: [0.62 - Float(t) * 0.12, 0.6 - Float(2 - t) * 0.06, 0.2], yaw: at.yaw) } } } }
    }

    // MARK: Landmarks

    private func landmarks() {
        // The interchange at Circle: two decks at different heights, one crossing at a slant.
        let p = track.place(at: 105), turn = spot(105, -1).yaw
        concrete { m in
            m.box(foot: p.centre.at(7), size: [10, 1.2, 110], yaw: turn)
            m.box(foot: p.centre.at(12.2), size: [8, 1.1, 170], yaw: turn + 0.5)
            for x: Float in [-4.8, 4.8] { m.box(foot: Spot(origin: p.centre.at(0), yaw: turn).p(x, 8.2, 0), size: [0.3, 0.9, 110], yaw: turn) }
            for o in [-34.0, -10.8, 10.8, 34] { m.cone(foot: p.offset(o).at(0), radius: 0.95, topRadius: 0.95, height: 7, sides: 10) }
            for o in [-24.0, 24] { m.cone(foot: p.offset(o).at(0), radius: 0.8, topRadius: 0.8, height: 12.2, sides: 10) }
        }
        roadSign(at: 72, "CIRCLE"); roadSign(at: 470, "MAKOLA")
        for s in stride(from: 1000.0, through: 1190, by: 19) { bunting(at: s) }
        // Finish arch in festival white.
        let a = track.place(at: 1198)
        flat("lines", 0xF3EAD6) { m in for o in [-8.0, 8] { m.box(foot: a.offset(o).at(0), size: [0.7, 7.6, 0.7]) } }
        paint("arch", Paint.painted(Paint.banner("ACCRA CITY CUP"))) { m in
            m.quad(a.offset(-8).at(5.4), a.offset(8).at(5.4), a.offset(8).at(7.4), a.offset(-8).at(7.4)); m.quad(a.offset(8).at(5.4), a.offset(-8).at(5.4), a.offset(-8).at(7.4), a.offset(8).at(7.4))
        }
    }

    /// The big green gantry signs over the road.
    private func roadSign(at s: Double, _ text: String) {
        let p = track.place(at: s)
        concrete { m in for o in [-8.4, 8.4] { m.box(foot: p.offset(o).at(0), size: [0.35, 6.9, 0.35]) }; for y: Float in [6.1, 6.8] { m.quad(p.offset(-8.4).at(y), p.offset(8.4).at(y), p.offset(8.4).at(y + 0.16), p.offset(-8.4).at(y + 0.16)) } }
        paint("sign-\(text)", Paint.painted(Paint.picture(768, 256) { c in
            Paint.fill(c, StreetPaint.rgb(0xFFF0CF), 0, 0, 768, 256); Paint.fill(c, StreetPaint.rgb(0x0F5A3C), 10, 10, 748, 236)
            Paint.write(text + "  ↑", size: 120, color: StreetPaint.rgb(0xFFF0CF), centre: .init(x: 384, y: 128))
        })) { m in
            let f = track.place(at: s - 0.5)   // hung in front of the gantry
            m.quad(f.offset(-0.5).at(5.4), f.offset(6.5).at(5.4), f.offset(6.5).at(7.7), f.offset(-0.5).at(7.7))
        }
    }

    private func bunting(at s: Double) {
        let p = track.place(at: s), n = 22
        for i in 0..<n {
            func at(_ k: Int) -> SIMD3<Float> { let t = Double(k) / Double(n); return p.offset(-8.6 + 17.2 * t).at(Float(7 - 1.6 * 4 * t * (1 - t))) }
            let a = at(i), b = at(i + 1), tip = (a + b) / 2 - [0, 0.75, 0], hex = [0xC1272D, 0xF2B21C, 0x1E7A4C][i % 3]
            flat("flag-\(hex)", hex) { m in m.quad(tip, tip, b, a); m.quad(tip, tip, a, b) }
        }
        timber { m in for o in [-8.6, 8.6] { m.box(foot: p.offset(o).at(0), size: [0.12, 7, 0.12]) } }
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
                guard let shape = pictures[name] else { continue }
                let p = track.place(at: s), near = 8.75 + Double(n * 5 % 4) * 0.14
                let back = SIMD3<Float>(Float(-p.forward.x), 0, Float(-p.forward.z)), inward = SIMD3<Float>(Float(p.right.x), 0, Float(p.right.z)) * Float(-side)
                let front = normalize(back + inward * 0.4), half = height * Float(shape) / 2, across = cross([0, 1, 0], front) * half
                let low: Float = name == "banana-porter" ? 0.5 : 0.2, foot = p.offset(side * near).at(low)
                paint("people-\(name)", Paint.flat(.magenta)) { $0.quad(foot - across, foot + across, foot + across + [0, height, 0], foot - across + [0, height, 0]) }
                timber { m in
                    if name == "banana-porter" { m.box(foot: p.offset(side * near).at(0.14) + front * 0.32, size: [half * 2, 0.95, 0.55], yaw: atan2(front.x, front.z)) }
                    else { m.box(foot: p.offset(side * near).at(0.14), size: [half * 1.4, 0.1, 0.5], yaw: atan2(front.x, front.z)) }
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
            let foot = Ground(170 + cos(a) * r, -85 + sin(a) * r).at(0), h = Float(16 + i * 13 % 26)
            flat("skyline-\(i % 2)", [0xD9CFBD, 0xC2BFB4][i % 2]) { $0.box(foot: foot, size: [Float(20 + i * 7 % 16), h, 18], yaw: Float(a)) }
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
        dome.name = "sky"; dome.position = [150, 0, -80]
        root.addChild(dome)
    }
}
