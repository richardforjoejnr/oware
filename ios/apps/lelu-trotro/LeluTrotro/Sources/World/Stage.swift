import RaceEngine
import RealityKit
import UIKit

/// The scene every drive happens in: the city, the light and the camera that follows.
@MainActor final class Stage {
    let root = Entity()
    let track: Track
    let city: City
    private let camera = PerspectiveCamera()
    private let crossing: (under: Double, over: Double)?
    private var glass = 0.0

    init(track: Track) {
        self.track = track
        crossing = track.crossing
        city = City(track: track)
        root.addChild(city.root)
        light([40, 70, 35], 4200, shadow: true)
        // Bounced off the street, so walls and vans facing away from the sun keep their colour.
        for from: SIMD3<Float> in [[-40, 30, 60], [-50, 30, -40], [50, 25, -60]] { light(from, 1300, shadow: false) }
        camera.camera.fieldOfViewInDegrees = 62
        camera.camera.far = 2000
        root.addChild(camera)
    }

    private func light(_ from: SIMD3<Float>, _ intensity: Float, shadow: Bool) {
        let sun = DirectionalLight()
        sun.light.intensity = intensity
        sun.light.color = UIColor(red: 1, green: 0.94, blue: 0.85, alpha: 1)
        if shadow { sun.shadow = .init(maximumDistance: 90, depthBias: 2) }
        sun.look(at: .zero, from: from, relativeTo: nil)
        root.addChild(sun)
    }

    /// Puts a van on the road. `turn` points its nose to the right of the road, in radians.
    func place(_ van: Entity, at distance: Double, offset: Double, turn: Double = 0, lean: Double = 0) {
        let p = track.place(at: distance)
        let yaw = atan2(-p.forward.x, -p.forward.z) - turn
        van.position = p.at(offset, 0.02)
        van.orientation = simd_quatf(angle: Float(yaw), axis: [0, 1, 0]) * simd_quatf(angle: Float(atan(p.slope)), axis: [1, 0, 0]) * simd_quatf(angle: Float(lean), axis: [0, 0, 1])
    }

    /// The racing camera: raised, as in the old top-down racers, so the road ahead, the flyover and the
    /// roofs are all in view. It looks into the bend. `rush`, 0 to 1, widens the view and drops it lower.
    func chase(_ distance: Double, offset: Double, rush: Double, upright: Bool, shake: Double = 0) {
        let back = (upright ? 11.0 : 11.5) + rush * 0.6, ahead = upright ? 11.5 : 13.0, up: Float = (upright ? 10.2 : 8.2) - Float(rush) * 1.0
        camera.camera.fieldOfViewInDegrees = Float((upright ? 64 : 46) + rush * 9)
        let here = track.place(at: distance), behind = track.place(at: distance - back), front = track.place(at: distance + ahead)
        // Height follows the van's own piece of road, so climbing the ramp does not tip the view.
        let ground = Float(here.height * 0.7 + front.height * 0.3)
        camera.look(at: front.offset(offset * 0.55).at(ground + 0.6), from: behind.offset(offset * 0.8).at(ground + up), relativeTo: nil)
        if shake > 0.01 { camera.position += camera.orientation.act([Float(sin(distance * 9) * shake * 0.22), Float(cos(distance * 13) * shake * 0.16), 0]) }
        // Under the flyover the deck would hide everything, so it turns to glass.
        if let c = crossing {
            let s = track.wrap(distance), near = max(0, 1 - max(0, max(c.under - 15 - s, s - c.under - 25)) / 9)
            if abs(near - glass) > 0.02 || (near == 0 && glass != 0) { glass = near; city.span.components.set(OpacityComponent(opacity: Float(1 - 0.82 * near))) }
        }
    }

    /// A sachet of water to drive through, with an arrow painted on the road before it.
    func sachet(at distance: Double, offset: Double) -> Entity {
        let e = Entity(), p = track.place(at: distance), here = p.at(offset, 0.35)
        let across = SIMD3<Float>(Float(p.right.x), 0, Float(p.right.z))
        e.position = here
        var bag = MeshBuilder()
        bag.quad(-across * 1.05, across * 1.05, across * 1.05 + [0, 2.1, 0], -across * 1.05 + [0, 2.1, 0])
        e.addChild(bag.entity(Stage.water, name: "water"))
        var arrow = MeshBuilder()
        for k in 0..<3 {
            let tip = track.place(at: distance - 4 - Double(k) * 3), tail = track.place(at: distance - 5.6 - Double(k) * 3)
            for side in [-1.0, 1.0] {
                let a = tail.at(offset + side * 1.3, 0.06), b = tip.at(offset, 0.06), back = track.place(at: distance - 6.5 - Double(k) * 3)
                let c = tail.at(offset, 0.06), d = back.at(offset + side * 1.3, 0.06)
                if side > 0 { arrow.quad(d, a, b, c) } else { arrow.quad(d, c, b, a) }
            }
        }
        city.root.addChild(arrow.entity(Paint.flat(StreetPaint.rgb(0x4FC3E8)), name: "water-arrow"))
        return e
    }

    private static let water = Paint.painted(Paint.picture(256, 256) { c in
        Paint.fill(c, .white, 8, 8, 240, 240, round: 56)
        Paint.fill(c, StreetPaint.rgb(0x3AA7DC), 20, 20, 216, 216, round: 46)
        Paint.fill(c, StreetPaint.rgb(0x8FD8F4), 34, 34, 188, 60, round: 28)
        Paint.write("WATER", size: 54, color: .white, centre: .init(x: 128, y: 138))
        Paint.fill(c, StreetPaint.rgb(0xF2B21C), 60, 180, 136, 16, round: 8)
    }, cutOut: true)

    /// The pavement from the kerb, for judging the figures.
    func lookAtPavement(_ distance: Double) {
        camera.look(at: track.place(at: distance + 1).at(10.2, 1.5), from: track.place(at: distance - 5.5).at(4.6, 2), relativeTo: nil)
    }
}

/// Launch flags, for tests and screenshots.
enum Flags {
    static func number(_ name: String) -> Double? {
        CommandLine.arguments.first { $0.hasPrefix("--\(name)=") }.flatMap { Double($0.dropFirst(name.count + 3)) }
    }
    static func has(_ name: String) -> Bool { CommandLine.arguments.contains("--\(name)") }
}
