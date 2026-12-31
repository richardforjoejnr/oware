import RaceEngine
import RealityKit
import SwiftUI

/// Stage 1 (docs/TROTRO_TURBO.md): the street and four vans driving themselves, to judge the look
/// and measure the speed before any racing is built on it.
///
/// Launch flags: `--at=300` holds still 300 m along; `--close=1` looks at the pavement there instead; `--measure=60` reports after 60 seconds.
struct RideView: View {
    @State private var ride = Ride()

    var body: some View {
        RealityView { content in
            content.camera = .virtual
            ride.build()
            content.add(ride.root)
            ride.updates = content.subscribe(to: SceneEvents.Update.self) { event in
                MainActor.assumeIsolated { ride.step(event.deltaTime) }
            }
        }
        .ignoresSafeArea()
        .accessibilityLabel("A yellow tro-tro, number 23, driving through a market street in Accra")
        .accessibilityIdentifier("ride")
        .overlay(alignment: .topLeading) {
            Text(ride.report).font(.caption.monospacedDigit()).padding(8)
                .background(.black.opacity(0.55), in: .rect(cornerRadius: 8)).foregroundStyle(.white).padding()
                .accessibilityIdentifier("speed-report")
        }
        .onDisappear { ride.updates?.cancel() }
    }
}

@MainActor @Observable final class Ride {
    @ObservationIgnored let root = Entity()
    @ObservationIgnored var updates: EventSubscription?
    private(set) var report = "Loading"

    @ObservationIgnored private let track = Track.circleToMakola
    @ObservationIgnored private let camera = PerspectiveCamera()
    @ObservationIgnored private var vans: [Entity] = []
    @ObservationIgnored private var distance = 0.0
    @ObservationIgnored private var hold: Double?
    @ObservationIgnored private var frames = FrameTimes()
    @ObservationIgnored private var running = 0.0
    @ObservationIgnored private var sinceReport = 0.0
    @ObservationIgnored private var measureFor: Double?
    @ObservationIgnored private var closeUp = false
    @ObservationIgnored private var scenery = ""

    func build() {
        guard root.children.isEmpty else { return }
        func flag(_ name: String) -> Double? {
            CommandLine.arguments.first { $0.hasPrefix("--\(name)=") }.flatMap { Double($0.dropFirst(name.count + 3)) }
        }
        hold = flag("at"); closeUp = flag("close") != nil; measureFor = flag("measure")
        let city = City(track: track)
        scenery = "\(city.triangles / 1000)k triangles, \(city.figures) figures"
        root.addChild(city.root)
        vans = [makeVan(body: Paint.yellow, lower: Paint.teal, number: "23"),
                makeVan(body: Paint.cream, lower: Paint.red, number: "7"),
                makeVan(body: UIColor(red: 0.45, green: 0.70, blue: 0.83, alpha: 1), lower: UIColor(red: 0.12, green: 0.2, blue: 0.4, alpha: 1), number: "41"),
                makeVan(body: UIColor(red: 0.90, green: 0.45, blue: 0.20, alpha: 1), lower: UIColor(white: 0.2, alpha: 1), number: "58")]
        for van in vans { root.addChild(van) }

        let sun = DirectionalLight()
        sun.light.intensity = 4200
        sun.light.color = UIColor(red: 1, green: 0.95, blue: 0.85, alpha: 1)
        sun.shadow = .init(maximumDistance: 70, depthBias: 2)
        sun.look(at: .zero, from: [40, 70, 35], relativeTo: nil)
        root.addChild(sun)
        // Light bounced off the street, so walls and vans facing away from the sun keep their colour.
        for from: SIMD3<Float> in [[-40, 30, 60], [-50, 30, -40], [50, 25, -60]] {
            let fill = DirectionalLight()
            fill.light.intensity = 1300
            fill.light.color = UIColor(red: 1, green: 0.93, blue: 0.84, alpha: 1)
            fill.look(at: .zero, from: from, relativeTo: nil)
            root.addChild(fill)
        }
        camera.camera.fieldOfViewInDegrees = 62
        camera.camera.far = 2000
        root.addChild(camera)
        place()
    }

    func step(_ seconds: Double) {
        running += seconds; sinceReport += seconds
        // The first seconds are the scene loading, not the game running; they are not counted.
        if running > 3 { frames.add(seconds) }
        distance += 25 * min(seconds, 0.1)
        place()
        if sinceReport > 1 {
            sinceReport = 0
            report = "\(frames.summary) · \(scenery)"
            if let limit = measureFor, frames.total >= limit {
                measureFor = nil
                print("SPEED \(report) thermal=\(ProcessInfo.processInfo.thermalState.rawValue)")
            }
        }
    }

    private func place() {
        let s = hold ?? distance
        let lines: [(ahead: Double, offset: Double)] = [(0, 0.8), (11, -2.6), (19, 3.0), (30, -0.8)]
        for (van, line) in zip(vans, lines) {
            let p = track.place(at: s + line.ahead), at = p.offset(line.offset).at(0.02)
            van.look(at: at + SIMD3(Float(p.forward.x), 0, Float(p.forward.z)), from: at, relativeTo: nil)
        }
        if closeUp {
            let from = track.place(at: s - 5.5).offset(4.6).at(2.0), to = track.place(at: s + 1).offset(10.2).at(1.5)
            for van in vans { van.isEnabled = false }
            return camera.look(at: to, from: from, relativeTo: nil)
        }
        let behind = track.place(at: s - 10.5), ahead = track.place(at: s + 14)
        camera.look(at: ahead.offset(0.4).at(1.2), from: behind.offset(0.6).at(4.6), relativeTo: nil)
    }
}

/// Frame times, with the worst one in a hundred: an average hides stutter.
struct FrameTimes {
    private var times: [Double] = []
    var total: Double { times.reduce(0, +) }
    mutating func add(_ t: Double) { if t > 0 { times.append(t) } }
    var averageFPS: Double { times.isEmpty ? 0 : Double(times.count) / total }
    var slowestFPS: Double {
        let worst = times.sorted(by: >).prefix(max(1, times.count / 100))
        return worst.isEmpty ? 0 : Double(worst.count) / worst.reduce(0, +)
    }
    var summary: String { String(format: "%.0f fps, slowest 1%% %.0f", averageFPS, slowestFPS) }
}
