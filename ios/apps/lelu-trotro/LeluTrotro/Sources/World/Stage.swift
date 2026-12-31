import RaceEngine
import RealityKit
import UIKit

/// The scene every drive happens in: the city, the light and the camera that follows.
@MainActor final class Stage {
    let root = Entity()
    let track: Track
    let city: City
    private let camera = PerspectiveCamera()

    init(track: Track) {
        self.track = track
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
        if shadow { sun.shadow = .init(maximumDistance: 70, depthBias: 2) }
        sun.look(at: .zero, from: from, relativeTo: nil)
        root.addChild(sun)
    }

    /// Puts a van on the road. `turn` points its nose to the right of the road, in radians.
    func place(_ van: Entity, at distance: Double, offset: Double, turn: Double = 0, lean: Double = 0) {
        let p = track.place(at: distance)
        let yaw = atan2(-p.forward.x, -p.forward.z) - turn
        van.position = p.offset(offset).at(0.02)
        van.orientation = simd_quatf(angle: Float(yaw), axis: [0, 1, 0]) * simd_quatf(angle: Float(lean), axis: [0, 0, 1])
    }

    /// Follows from behind, looking through the bend.
    func follow(_ distance: Double, offset: Double, back: Double = 10.5) {
        let behind = track.place(at: distance - back), ahead = track.place(at: distance + 14)
        camera.look(at: ahead.offset(offset * 0.45).at(1.2), from: behind.offset(offset * 0.75).at(4.6), relativeTo: nil)
    }

    /// The pavement from the kerb, for judging the figures.
    func lookAtPavement(_ distance: Double) {
        camera.look(at: track.place(at: distance + 1).offset(10.2).at(1.5), from: track.place(at: distance - 5.5).offset(4.6).at(2), relativeTo: nil)
    }
}

/// Launch flags, for tests and screenshots.
enum Flags {
    static func number(_ name: String) -> Double? {
        CommandLine.arguments.first { $0.hasPrefix("--\(name)=") }.flatMap { Double($0.dropFirst(name.count + 3)) }
    }
    static func has(_ name: String) -> Bool { CommandLine.arguments.contains("--\(name)") }
}
