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
    private(set) var glass = 0.0
    private var suns: [DirectionalLight] = []
    private(set) var showing = Light.day

    /// Give it a city that is already built, or it builds one now.
    init(track: Track, city: City? = nil) {
        self.track = track
        crossing = track.crossing
        self.city = city ?? City(track: track)
        root.addChild(self.city.root)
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
        root.addChild(sun); suns.append(sun)
    }

    /// Day, evening or rain. Only the look changes: the road drives the same.
    func show(_ light: Light) {
        guard light != showing else { return }
        showing = light
        let (sun, fill, tint, sky): (Float, Float, UIColor, UIColor) = switch light {
        case .day: (4200, 1300, UIColor(red: 1, green: 0.94, blue: 0.85, alpha: 1), .white)
        case .evening: (3600, 1000, UIColor(red: 1, green: 0.68, blue: 0.42, alpha: 1), UIColor(red: 1, green: 0.70, blue: 0.52, alpha: 1))
        case .rain: (1700, 1150, UIColor(red: 0.80, green: 0.88, blue: 0.96, alpha: 1), UIColor(red: 0.60, green: 0.66, blue: 0.71, alpha: 1))
        }
        for (i, s) in suns.enumerated() { s.light.intensity = i == 0 ? sun : fill; s.light.color = tint }
        suns[0].look(at: .zero, from: light == .evening ? [75, 32, 30] : [40, 70, 35], relativeTo: nil)
        city.tintSky(sky)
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
        // Upright the picture is narrow, so the camera moves across with the van, or the van leaves the side of it.
        let (look, follow) = Self.across(upright)
        camera.look(at: front.offset(offset * look).at(ground + 0.6), from: behind.offset(offset * follow).at(ground + up), relativeTo: nil)
        if shake > 0.01 { camera.position += camera.orientation.act([Float(sin(distance * 9) * shake * 0.22), Float(cos(distance * 13) * shake * 0.16), 0]) }
        // Under the flyover the deck would hide everything, so it turns to glass.
        if let c = crossing {
            let s = track.wrap(distance), near = max(0, 1 - max(0, max(c.under - 15 - s, s - c.under - 25)) / 9)
            if abs(near - glass) > 0.02 || (near == 0 && glass != 0) { glass = near; city.span.components.set(OpacityComponent(opacity: Float(1 - 0.82 * near))) }
        }
    }

    /// How much of the van's way across the road the camera looks at, and moves.
    static func across(_ upright: Bool) -> (look: Double, follow: Double) { upright ? (0.8, 0.9) : (0.55, 0.8) }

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
