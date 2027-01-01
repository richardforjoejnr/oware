import RealityKit
import RaceEngine
import simd

extension Ground {
    func at(_ height: Float) -> SIMD3<Float> { [Float(x), height, Float(z)] }
}

extension Track.Place {
    /// A point beside the centreline, `up` metres above the road surface there, flyover or not.
    func at(_ offset: Double, _ up: Float) -> SIMD3<Float> { self.offset(offset).at(up + Float(height)) }
}

/// Collects many shapes into one mesh, so a street of buildings costs one draw call per material
/// instead of one each. (GPU instancing needs iOS 26; this works from iOS 18.)
struct MeshBuilder {
    private var positions: [SIMD3<Float>] = [], normals: [SIMD3<Float>] = []
    private var uvs: [SIMD2<Float>] = [], indices: [UInt32] = []
    var triangles: Int { indices.count / 3 }

    /// Corners anticlockwise from the lower left as seen from the front. `uv` is the texture's repeat.
    mutating func quad(_ a: SIMD3<Float>, _ b: SIMD3<Float>, _ c: SIMD3<Float>, _ d: SIMD3<Float>, uv: SIMD2<Float> = [1, 1]) {
        let base = UInt32(positions.count)
        positions += [a, b, c, d]
        normals += Array(repeating: normalize(cross(b - a, d - a)), count: 4)
        uvs += [[0, 0], [uv.x, 0], uv, [0, uv.y]]
        indices += [base, base + 1, base + 2, base, base + 2, base + 3]
    }

    /// A box standing on `foot`, turned by `yaw`. `top` below 1 narrows the roof.
    mutating func box(foot: SIMD3<Float>, size: SIMD3<Float>, yaw: Float = 0, top: Float = 1, uv: SIMD2<Float> = [1, 1]) {
        let turn = simd_quatf(angle: yaw, axis: [0, 1, 0]), h = size / 2
        func p(_ x: Float, _ y: Float, _ z: Float) -> SIMD3<Float> {
            let k: Float = y > 0 ? top : 1
            return foot + turn.act([x * h.x * k, y * size.y, z * h.z * k])
        }
        let ring: [(Float, Float)] = [(-1, 1), (1, 1), (1, -1), (-1, -1)]
        for i in 0..<4 {
            let (a, b) = (ring[i], ring[(i + 1) % 4])
            quad(p(a.0, 0, a.1), p(b.0, 0, b.1), p(b.0, 1, b.1), p(a.0, 1, a.1), uv: uv)
        }
        quad(p(-1, 1, 1), p(1, 1, 1), p(1, 1, -1), p(-1, 1, -1))
    }

    /// A cone or drum with its base centred on `foot`: umbrellas, trunks, tree crowns.
    mutating func cone(foot: SIMD3<Float>, radius: Float, topRadius: Float = 0, height: Float, sides: Int = 8) {
        for i in 0..<sides {
            let a = Float(i) / Float(sides) * 2 * .pi, b = Float(i + 1) / Float(sides) * 2 * .pi
            func p(_ t: Float, _ r: Float, _ y: Float) -> SIMD3<Float> { foot + [sin(t) * r, y, cos(t) * r] }
            quad(p(a, radius, 0), p(b, radius, 0), p(b, max(topRadius, 0.01), height), p(a, max(topRadius, 0.01), height))
        }
    }

    /// Loose triangles, three corners each, flat-shaded.
    mutating func triangles(_ corners: [SIMD3<Float>]) {
        for i in stride(from: 0, to: corners.count - 2, by: 3) {
            let (a, b, c) = (corners[i], corners[i + 1], corners[i + 2]), n = cross(b - a, c - a), l = length(n)
            guard l > 1e-9 else { continue }
            let base = UInt32(positions.count)
            positions += [a, b, c]; normals += Array(repeating: n / l, count: 3); uvs += Array(repeating: .zero, count: 3)
            indices += [base, base + 1, base + 2]
        }
    }

    @MainActor func entity(_ material: any Material, name: String) -> ModelEntity {
        var d = MeshDescriptor(name: name)
        d.positions = .init(positions); d.normals = .init(normals)
        d.textureCoordinates = .init(uvs); d.primitives = .triangles(indices)
        // The mesh is built from our own numbers; failing here is a programming error.
        let entity = ModelEntity(mesh: try! .generate(from: [d]), materials: [material])
        entity.name = name
        return entity
    }
}
