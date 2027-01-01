import RealityKit
import UIKit

/// The four racers. The player is first.
struct Livery {
    let body: UIColor, lower: UIColor, number: String
    /// The saying on the back window, and a made-up plate in the real Greater Accra pattern.
    let words: String, plate: String
    @MainActor static let all = [
        Livery(body: Paint.yellow, lower: Paint.teal, number: "23", words: "NO HURRY", plate: "GR 2300-20"), Livery(body: Paint.cream, lower: Paint.red, number: "7", words: "STILL BLESSED", plate: "GT 7007-19"),
        Livery(body: StreetPaint.rgb(0x73B3D4), lower: StreetPaint.rgb(0x1F3366), number: "41", words: "TRY AND SEE", plate: "GW 4141-21"), Livery(body: StreetPaint.rgb(0xE67333), lower: StreetPaint.rgb(0x333333), number: "58", words: "ONE DAY", plate: "GE 5858-18"),
    ]
}

@MainActor func makeVan(_ l: Livery) -> Entity { makeVan(body: l.body, lower: l.lower, number: l.number) }

/// A tro-tro. Faces -z, stands on y = 0, about 4.6 m long. Number 23 is Uncle Kwame's.
@MainActor func makeVan(body: UIColor, lower: UIColor, number: String) -> Entity {
    let van = Entity()
    van.name = "van-\(number)"
    let w: Float = 1.95, l: Float = 4.6, low: Float = 0.45, high: Float = 2.35, r: Float = 0.86   // r: roof narrower

    func p(_ x: Float, _ y: Float, _ z: Float) -> SIMD3<Float> { [x * w / 2 * (y == high ? r : 1), y, z] }
    var back = MeshBuilder(), side = MeshBuilder(), roof = MeshBuilder(), dark = MeshBuilder(), gold = MeshBuilder(), glass = MeshBuilder()
    let b = l / 2, f = -l / 2
    back.quad(p(-1, low, b), p(1, low, b), p(1, high, b - 0.12), p(-1, high, b - 0.12))
    side.quad(p(1, low, b), p(1, low, f), p(1, high, f + 0.7), p(1, high, b - 0.12))
    side.quad(p(-1, low, f), p(-1, low, b), p(-1, high, b - 0.12), p(-1, high, f + 0.7))
    roof.quad(p(-1, high, b - 0.12), p(1, high, b - 0.12), p(1, high, f + 0.7), p(-1, high, f + 0.7))
    roof.quad(p(1, low, f), p(-1, low, f), p(-1, 1.35, f), p(1, 1.35, f))
    glass.quad(p(1, 1.35, f), p(-1, 1.35, f), p(-1, high, f + 0.7), p(1, high, f + 0.7))
    // Roof rack, bumper, wheels.
    for x: Float in [-0.72, 0.72] { dark.box(foot: [x, high + 0.16, 0.2], size: [0.07, 0.07, 3.1]) }
    for i in 0..<6 { dark.box(foot: [0, high + 0.12, -1.3 + Float(i) * 0.6], size: [1.5, 0.05, 0.07]) }
    for x: Float in [-0.72, 0.72] { for z: Float in [-1.3, 0.2, 1.7] { dark.box(foot: [x, high, z], size: [0.06, 0.2, 0.06]) } }
    dark.box(foot: [0, 0.36, b + 0.06], size: [w + 0.06, 0.2, 0.16])
    for x: Float in [-1, 1] { for z: Float in [-1.45, 1.45] {
        for i in 0..<12 {
            let a = Float(i) / 12 * 2 * .pi, n = Float(i + 1) / 12 * 2 * .pi, cx = x * 0.92
            func rim(_ t: Float, _ radius: Float, _ dx: Float) -> SIMD3<Float> { [cx + dx, 0.42 + cos(t) * radius, z + sin(t) * radius] }
            dark.quad(rim(a, 0.42, -0.17), rim(n, 0.42, -0.17), rim(n, 0.42, 0.17), rim(a, 0.42, 0.17))
            let out = x * 0.17
            let (s, e) = x > 0 ? (n, a) : (a, n)
            dark.quad(rim(s, 0, out), rim(s, 0.42, out), rim(e, 0.42, out), rim(e, 0, out))
            gold.quad(rim(s, 0, out + x * 0.01), rim(s, 0.24, out + x * 0.01), rim(e, 0.24, out + x * 0.01), rim(e, 0, out + x * 0.01))
        }
    } }
    van.addChild(back.entity(Paint.painted(Paint.vanBack(body: body, lower: lower, number: number)), name: "back"))
    van.addChild(side.entity(Paint.painted(Paint.vanSide(body: body, lower: lower, number: number)), name: "side"))
    van.addChild(roof.entity(Paint.flat(body), name: "roof"))
    van.addChild(dark.entity(Paint.flat(UIColor(white: 0.1, alpha: 1)), name: "dark"))
    van.addChild(gold.entity(Paint.flat(Paint.yellow), name: "hubs"))
    van.addChild(glass.entity(Paint.flat(UIColor(red: 0.2, green: 0.28, blue: 0.32, alpha: 1)), name: "glass"))
    return van
}
