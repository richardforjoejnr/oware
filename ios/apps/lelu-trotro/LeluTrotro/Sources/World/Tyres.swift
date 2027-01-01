import RaceEngine
import RealityKit
import UIKit

/// Smoke from sliding tyres and the black marks they leave.
@MainActor final class Tyres {
    let root = Entity()
    private var smoke: [Entity] = [], sparks: [Entity] = []
    private var last: [[SIMD3<Float>?]]
    private let marks: LowLevelMesh?
    private var next = 0
    private var dust: [Bool]
    private static let white = UIColor(red: 0.93, green: 0.9, blue: 0.86, alpha: 0.85)
    private static let capacity = 900

    init(vans: [Entity]) {
        last = vans.map { _ in [nil, nil] }; dust = vans.map { _ in false }
        var d = LowLevelMesh.Descriptor()
        d.vertexCapacity = Self.capacity * 4; d.indexCapacity = Self.capacity * 6; d.indexType = .uint32
        d.vertexAttributes = [.init(semantic: .position, format: .float3, offset: 0)]
        d.vertexLayouts = [.init(bufferIndex: 0, bufferStride: 12)]
        marks = try? LowLevelMesh(descriptor: d)
        if let marks {
            marks.withUnsafeMutableBytes(bufferIndex: 0) { $0.initializeMemory(as: UInt8.self, repeating: 0) }
            marks.withUnsafeMutableIndices { raw in
                let out = raw.bindMemory(to: UInt32.self)
                for i in 0..<Self.capacity { let b = UInt32(i * 4); for (k, v) in [b, b + 1, b + 2, b, b + 2, b + 3].enumerated() { out[i * 6 + k] = v } }
            }
            marks.parts.replaceAll([.init(indexCount: Self.capacity * 6, topology: .triangle, bounds: .init(min: [-600, -5, -600], max: [600, 30, 600]))])
            if let mesh = try? MeshResource(from: marks) {
                var m = UnlitMaterial(color: UIColor(white: 0.06, alpha: 1)); m.blending = .transparent(opacity: 0.5)
                let e = ModelEntity(mesh: mesh, materials: [m]); e.name = "marks"; root.addChild(e)
            }
        }
        for van in vans {
            let puff = Entity(); puff.position = [0, 0.25, 1.7]; puff.components.set(Self.emitter()); van.addChild(puff); smoke.append(puff)
            let spark = Entity(); spark.components.set(Self.sparkler()); van.addChild(spark); sparks.append(spark)
        }
    }

    private static func emitter() -> ParticleEmitterComponent {
        var p = ParticleEmitterComponent()
        p.emitterShape = .box; p.emitterShapeSize = [1.9, 0.1, 0.3]; p.birthLocation = .volume
        p.speed = 0.9; p.speedVariation = 0.5
        p.mainEmitter.birthRate = 0
        p.mainEmitter.lifeSpan = 0.85; p.mainEmitter.lifeSpanVariation = 0.3
        p.mainEmitter.size = 0.85; p.mainEmitter.sizeVariation = 0.2; p.mainEmitter.sizeMultiplierAtEndOfLifespan = 3.2
        p.mainEmitter.acceleration = [0, 1.1, 0]; p.mainEmitter.spreadingAngle = 0.9
        p.mainEmitter.opacityCurve = .linearFadeOut; p.mainEmitter.blendMode = .alpha
        p.mainEmitter.color = .constant(.single(white))
        return p
    }

    private static func sparkler() -> ParticleEmitterComponent {
        var p = ParticleEmitterComponent()
        p.emitterShape = .box; p.emitterShapeSize = [0.1, 0.5, 2.6]; p.birthLocation = .volume
        p.speed = 5; p.speedVariation = 3
        p.mainEmitter.birthRate = 0
        p.mainEmitter.lifeSpan = 0.35; p.mainEmitter.size = 0.07; p.mainEmitter.sizeVariation = 0.03
        p.mainEmitter.acceleration = [0, -9, 0]; p.mainEmitter.spreadingAngle = 1.2
        p.mainEmitter.blendMode = .additive
        p.mainEmitter.color = .constant(.single(UIColor(red: 1, green: 0.72, blue: 0.25, alpha: 1)))
        return p
    }

    /// Sparks along the side that is rubbing the barrier: -1 left, 1 right, 0 none.
    func scrape(_ i: Int, side: Float) {
        sparks[i].position = [side * 1.15, 0.8, 0]
        let rate: Float = side == 0 ? 0 : 140
        if var p = sparks[i].components[ParticleEmitterComponent.self], p.mainEmitter.birthRate != rate { p.mainEmitter.birthRate = rate; sparks[i].components.set(p) }
    }

    /// Each frame for each van: `slide` from 0 to 1, or nothing under it at all when `slide` is 0.
    func update(_ i: Int, van: Entity, slide: Double, moving: Bool, dusty: Bool = false) {
        let amount = abs(slide), sliding = moving && amount > 0.3
        let rate: Float = sliding ? Float(25 + amount * 60) : moving && dusty ? 26 : 0
        if dusty != dust[i], var p = smoke[i].components[ParticleEmitterComponent.self] {      // red earth flies up behind every van
            dust[i] = dusty; p.mainEmitter.color = .constant(.single(dusty ? UIColor(red: 0.72, green: 0.45, blue: 0.29, alpha: 0.8) : Self.white)); smoke[i].components.set(p)
        }
        if var p = smoke[i].components[ParticleEmitterComponent.self], abs(p.mainEmitter.birthRate - rate) > 4 || (rate == 0 && p.mainEmitter.birthRate != 0) {
            p.mainEmitter.birthRate = rate; smoke[i].components.set(p)
        }
        for (k, x) in [Float(-0.94), 0.94].enumerated() {
            let here = van.position + van.orientation.act([x, 0.045, 1.38])
            guard sliding else { last[i][k] = nil; continue }
            if let from = last[i][k] {
                let along = here - from, length = simd_length(along)
                guard length > 0.9 else { continue }
                if length < 8 { stamp(from, here, simd_normalize(simd_cross(along, [0, 1, 0])) * 0.13) }
            }
            last[i][k] = here
        }
    }

    private func stamp(_ a: SIMD3<Float>, _ b: SIMD3<Float>, _ side: SIMD3<Float>) {
        guard let marks else { return }
        let corners = [a - side, a + side, b + side, b - side], at = next
        next = (next + 1) % Self.capacity
        marks.withUnsafeMutableBytes(bufferIndex: 0) { raw in
            let f = raw.bindMemory(to: Float.self)
            for (k, c) in corners.enumerated() { f[at * 12 + k * 3] = c.x; f[at * 12 + k * 3 + 1] = c.y; f[at * 12 + k * 3 + 2] = c.z }
        }
    }

    /// A new race starts on a clean road.
    func clean() {
        last = last.map { _ in [nil, nil] }; next = 0
        marks?.withUnsafeMutableBytes(bufferIndex: 0) { $0.initializeMemory(as: UInt8.self, repeating: 0) }
    }
}
