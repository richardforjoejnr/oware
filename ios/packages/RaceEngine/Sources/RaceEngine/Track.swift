import Foundation

/// A point on the ground, in metres. `x` is right and `z` is towards the viewer, as RealityKit has them.
public struct Ground: Equatable, Sendable {
    public var x, z: Double
    public init(_ x: Double, _ z: Double) { self.x = x; self.z = z }
    public func distance(to o: Ground) -> Double { hypot(x - o.x, z - o.z) }
}

/// A closed race course. Everything on it is placed by distance along the centreline and offset to
/// the right of it, so laps, barriers and ranking are plain arithmetic.
public struct Track: Sendable {
    public struct Place: Sendable {
        public let centre: Ground
        /// Unit vector along the direction of racing.
        public let forward: Ground
        /// Bend per metre: positive turns right, negative left. Its inverse is the radius.
        public let curvature: Double
        public var right: Ground { Ground(-forward.z, forward.x) }
        public func offset(_ metres: Double) -> Ground {
            Ground(centre.x + right.x * metres, centre.z + right.z * metres)
        }
    }

    public let length: Double
    public let width: Double
    private let places: [Place]

    /// A smooth loop guided by `controls` (a uniform cubic B-spline, so bends join without a jerk),
    /// scaled to `length` metres. It starts at the point nearest the first control.
    public init(controls: [Ground], length: Double, width: Double, samples: Int = 2400) {
        precondition(controls.count >= 4 && length > 0 && samples >= 100)
        let n = controls.count
        func spline(_ t: Double) -> Ground {
            let i = Int(t.rounded(.down)), u = t - Double(i)
            let w = [(1 - u) * (1 - u) * (1 - u), 3 * u * u * u - 6 * u * u + 4,
                     -3 * u * u * u + 3 * u * u + 3 * u + 1, u * u * u]
            var p = Ground(0, 0)
            for k in 0..<4 {
                let c = controls[(i + k - 1 + n) % n]
                p.x += w[k] / 6 * c.x; p.z += w[k] / 6 * c.z
            }
            return p
        }
        // Fine points, then even spacing by arc length.
        let fineCount = samples * 8
        let fine = (0...fineCount).map { spline(Double($0 % fineCount) / Double(fineCount) * Double(n)) }
        var along = [0.0]
        for i in 1...fineCount { along.append(along[i - 1] + fine[i].distance(to: fine[i - 1])) }
        let scale = length / along[fineCount]
        var points: [Ground] = [], j = 0
        for i in 0..<samples {
            let want = along[fineCount] * Double(i) / Double(samples)
            while along[j + 1] < want { j += 1 }
            let u = (want - along[j]) / (along[j + 1] - along[j])
            points.append(Ground((fine[j].x + (fine[j + 1].x - fine[j].x) * u) * scale,
                                 (fine[j].z + (fine[j + 1].z - fine[j].z) * u) * scale))
        }
        let step = length / Double(samples)
        let forwards: [Ground] = points.indices.map { i in
            let a = points[(i + samples - 1) % samples], b = points[(i + 1) % samples], d = a.distance(to: b)
            return Ground((b.x - a.x) / d, (b.z - a.z) / d)
        }
        places = points.indices.map { i in
            let a = forwards[(i + samples - 2) % samples], b = forwards[(i + 2) % samples]
            let turn = atan2(a.x * b.z - a.z * b.x, a.x * b.x + a.z * b.z)
            return Place(centre: points[i], forward: forwards[i], curvature: turn / (4 * step))
        }
        self.length = length
        self.width = width
    }

    /// Distance brought into 0..<length, so callers can run past the line or behind it.
    public func wrap(_ distance: Double) -> Double {
        let r = distance.truncatingRemainder(dividingBy: length)
        let positive = r < 0 ? r + length : r
        return positive >= length ? 0 : positive
    }

    public func place(at distance: Double) -> Place {
        let t = wrap(distance) / length * Double(places.count)
        let i = Int(t) % places.count, u = t - t.rounded(.down)
        let a = places[i], b = places[(i + 1) % places.count]
        func mix(_ p: Double, _ q: Double) -> Double { p + (q - p) * u }
        let fx = mix(a.forward.x, b.forward.x), fz = mix(a.forward.z, b.forward.z), d = hypot(fx, fz)
        return Place(centre: Ground(mix(a.centre.x, b.centre.x), mix(a.centre.z, b.centre.z)),
                     forward: Ground(fx / d, fz / d), curvature: mix(a.curvature, b.curvature))
    }

    /// How far a point is from the nearest part of the centreline.
    public func clearance(of point: Ground) -> Double {
        places.lazy.map { $0.centre.distance(to: point) }.min()!
    }
}

extension Track {
    /// Circle to Makola: a made-up festival loop, not a map. 1,200 m, so two laps take about 95 s.
    public static let circleToMakola = Track(
        controls: [
            Ground(0, 0), Ground(0, -70), Ground(0, -140), Ground(0, -215),       // Circle, flyover straight
            Ground(45, -290), Ground(130, -320), Ground(210, -315),               // long right bend
            Ground(285, -315), Ground(350, -350), Ground(430, -350),              // partner lanes, Makola left…
            Ground(485, -290), Ground(480, -205), Ground(435, -130),              // …then right
            Ground(370, -65), Ground(300, 0), Ground(225, 65),                    // workshop
            Ground(135, 115), Ground(45, 110), Ground(0, 60),                     // back to the festival straight
        ],
        length: 1200, width: 14)
}
