import RaceEngine
import RealityKit
import UIKit

/// The wind behind a tro-tro: lines streaming back in the air, just where its slipstream can be caught.
/// White while it is only there to be taken, and filling with gold from the front as the push builds.
@MainActor final class Wake {
    let root = Entity()
    /// To the side and up, in metres: clear of the road, so they are not taken for its markings, and round
    /// the outside of the van that is in them.
    private static let streams: [(side: Double, up: Float)] = [(-1.45, 0.7), (1.45, 0.7), (-1.35, 1.8), (1.35, 1.8), (-0.6, 2.6), (0.6, 2.6)], rows = 4
    private let pale = bright(UIColor(red: 0.95, green: 0.98, blue: 1, alpha: 1)), gold = bright(UIColor(red: 1, green: 0.80, blue: 0.10, alpha: 1))
    private var lines: [ModelEntity] = [], golden: [Bool] = []

    /// As bright as it is written, whatever the light on the street.
    private static func bright(_ color: UIColor) -> UnlitMaterial {
        var m = UnlitMaterial(applyPostProcessToneMap: false); m.color = .init(tint: color)
        return m
    }

    init() {
        root.name = "wake"
        let mesh = MeshResource.generateBox(size: [0.09, 0.09, 2.6], cornerRadius: 0.04)
        for _ in 0..<(Self.streams.count * Self.rows) { let e = ModelEntity(mesh: mesh, materials: [pale]); lines.append(e); golden.append(false); root.addChild(e) }
        root.isEnabled = false
    }

    func hide() { if root.isEnabled { root.isEnabled = false } }

    /// `tow` is how much has been gathered, 0 to 1. The lines stream back from the van as `clock` runs.
    func show(_ track: Track, behind distance: Double, offset: Double, length: Double, tow: Double, clock: Double) {
        root.isEnabled = true
        let first = 3.4, run = length - first
        for (n, line) in lines.enumerated() {
            let stream = Self.streams[n % Self.streams.count], row = Double(n / Self.streams.count)
            let part = ((row + [0, 0.5, 0.35, 0.85, 0.2, 0.7][n % Self.streams.count]) / Double(Self.rows) + clock * (0.7 + tow * 0.9)).truncatingRemainder(dividingBy: 1)
            let p = track.place(at: distance - first - part * run)
            line.position = p.at(offset + stream.side, stream.up)
            line.orientation = simd_quatf(angle: Float(atan2(-p.forward.x, -p.forward.z)), axis: [0, 1, 0]) * simd_quatf(angle: Float(atan(p.slope)), axis: [1, 0, 0])
            let now = tow > 0 && part < tow * 1.1
            if now != golden[n] { golden[n] = now; line.model?.materials = [now ? gold : pale] }
            line.scale = [now ? 1.6 : 1, now ? 1.6 : 1, Float(max(0.15, sin(part * .pi)))]
        }
        root.components.set(OpacityComponent(opacity: Float(0.6 + min(1, tow * 3) * 0.4)))
    }
}
