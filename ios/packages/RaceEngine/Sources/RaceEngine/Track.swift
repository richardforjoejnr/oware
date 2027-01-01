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
        /// Metres above the ground, and how much it climbs for each metre along.
        public let height, slope: Double
        public var right: Ground { Ground(-forward.z, forward.x) }
        public func offset(_ metres: Double) -> Ground {
            Ground(centre.x + right.x * metres, centre.z + right.z * metres)
        }
    }

    public let length: Double
    public let width: Double
    private let places: [Place]

    /// A smooth loop guided by `controls` (a uniform cubic B-spline, so bends join without a jerk),
    /// scaled to `length` metres. It starts at the point nearest the first control. `heights` lifts the
    /// road at each control, for a flyover; they are not scaled.
    public init(controls: [Ground], heights: [Double]? = nil, length: Double, width: Double, samples: Int = 2400) {
        let lifts = heights ?? controls.map { _ in 0 }
        precondition(controls.count >= 4 && lifts.count == controls.count && length > 0 && samples >= 100)
        let n = controls.count
        func spline(_ t: Double) -> (Ground, Double) {
            let i = Int(t.rounded(.down)), u = t - Double(i)
            let w = [(1 - u) * (1 - u) * (1 - u), 3 * u * u * u - 6 * u * u + 4,
                     -3 * u * u * u + 3 * u * u + 3 * u + 1, u * u * u]
            var p = Ground(0, 0), y = 0.0
            for k in 0..<4 {
                let c = controls[(i + k - 1 + n) % n]
                p.x += w[k] / 6 * c.x; p.z += w[k] / 6 * c.z; y += w[k] / 6 * lifts[(i + k - 1 + n) % n]
            }
            return (p, y)
        }
        // Fine points, then even spacing by arc length.
        let fineCount = samples * 8
        let fineBoth = (0...fineCount).map { spline(Double($0 % fineCount) / Double(fineCount) * Double(n)) }
        let fine = fineBoth.map(\.0), fineHeight = fineBoth.map(\.1)
        var along = [0.0]
        for i in 1...fineCount { along.append(along[i - 1] + fine[i].distance(to: fine[i - 1])) }
        let scale = length / along[fineCount]
        var points: [Ground] = [], ups: [Double] = [], j = 0
        for i in 0..<samples {
            let want = along[fineCount] * Double(i) / Double(samples)
            while along[j + 1] < want { j += 1 }
            let u = (want - along[j]) / (along[j + 1] - along[j])
            points.append(Ground((fine[j].x + (fine[j + 1].x - fine[j].x) * u) * scale,
                                 (fine[j].z + (fine[j + 1].z - fine[j].z) * u) * scale))
            ups.append(fineHeight[j] + (fineHeight[j + 1] - fineHeight[j]) * u)
        }
        let step = length / Double(samples)
        let forwards: [Ground] = points.indices.map { i in
            let a = points[(i + samples - 1) % samples], b = points[(i + 1) % samples], d = a.distance(to: b)
            return Ground((b.x - a.x) / d, (b.z - a.z) / d)
        }
        places = points.indices.map { i in
            let a = forwards[(i + samples - 2) % samples], b = forwards[(i + 2) % samples]
            let turn = atan2(a.x * b.z - a.z * b.x, a.x * b.x + a.z * b.z)
            return Place(centre: points[i], forward: forwards[i], curvature: turn / (4 * step),
                         height: ups[i], slope: (ups[(i + 1) % samples] - ups[(i + samples - 1) % samples]) / (2 * step))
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
                     forward: Ground(fx / d, fz / d), curvature: mix(a.curvature, b.curvature),
                     height: mix(a.height, b.height), slope: mix(a.slope, b.slope))
    }

    /// How far a point is from the nearest part of the centreline.
    public func clearance(of point: Ground) -> Double {
        places.lazy.map { $0.centre.distance(to: point) }.min()!
    }

    /// Where the road passes over itself: the distance along the lower road and along the upper one.
    public var crossing: (under: Double, over: Double)? {
        let n = places.count, every = 6
        var best = (gap: 4.0, a: 0, b: 0)
        for a in stride(from: 0, to: n, by: every) { for b in stride(from: a + every, to: n, by: every) where abs(places[a].height - places[b].height) > 3 {
            let d = places[a].centre.distance(to: places[b].centre)
            if d < best.gap { best = (d, a, b) }
        } }
        guard best.gap < 4 else { return nil }
        let (a, b) = places[best.a].height < places[best.b].height ? (best.a, best.b) : (best.b, best.a), step = length / Double(n)
        return (Double(a) * step, Double(b) * step)
    }
}

extension Track {
    /// Circle to Makola: a made-up figure of eight, not a map. Under the flyover, right-handed round the
    /// market, back over the flyover, then left-handed through the yards and the red earth. 1,000 m.
    public static let circleToMakola = Track(
        controls: [
            Ground(0, 0), Ground(0, -60), Ground(0, -130), Ground(0, -195),                 // festival straight, under the flyover
            Ground(25, -262), Ground(95, -290), Ground(165, -270), Ground(185, -200),       // right, round Makola
            Ground(140, -145), Ground(65, -130), Ground(0, -130), Ground(-65, -130),        // up, over, down
            Ground(-140, -125), Ground(-175, -70), Ground(-130, -15),                       // left at the fitters
            Ground(-145, 55), Ground(-95, 105), Ground(-20, 100), Ground(0, 50),            // the wiggle in the red earth
        ],
        heights: [0, 0, 0, 0, 0, 0, 0, 0, 2, 8, 8, 8, 2, 0, 0, 0, 0, 0, 0],
        length: 1000, width: 14)
}
