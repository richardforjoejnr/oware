import RaceEngine
import RealityKit
import SwiftUI

/// The street with four vans driving themselves, to judge the look and measure the speed. The game
/// itself is `RaceView`; this opens only with one of these flags.
///
/// `--at=300` holds still 300 m along; `--close=1` looks at the pavement there instead; `--measure=60` reports after 60 seconds.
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

    @ObservationIgnored private var stage: Stage?
    @ObservationIgnored private var vans: [Entity] = []
    @ObservationIgnored private var distance = 0.0
    @ObservationIgnored private let hold = Flags.number("at")
    @ObservationIgnored private let closeUp = Flags.number("close") != nil
    @ObservationIgnored private var measureFor = Flags.number("measure")
    @ObservationIgnored private var frames = FrameTimes()
    @ObservationIgnored private var running = 0.0
    @ObservationIgnored private var sinceReport = 0.0
    @ObservationIgnored private var scenery = ""

    func build() {
        guard stage == nil else { return }
        let stage = Stage(track: .circleToMakola)
        self.stage = stage
        scenery = "\(stage.city.triangles / 1000)k triangles, \(stage.city.figures) figures"
        root.addChild(stage.root)
        vans = [makeVan(body: Paint.yellow, lower: Paint.teal, number: "23"),
                makeVan(body: Paint.cream, lower: Paint.red, number: "7"),
                makeVan(body: UIColor(red: 0.45, green: 0.70, blue: 0.83, alpha: 1), lower: UIColor(red: 0.12, green: 0.2, blue: 0.4, alpha: 1), number: "41"),
                makeVan(body: UIColor(red: 0.90, green: 0.45, blue: 0.20, alpha: 1), lower: UIColor(white: 0.2, alpha: 1), number: "58")]
        for van in vans { root.addChild(van); van.isEnabled = !closeUp }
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
        guard let stage else { return }
        let s = hold ?? distance
        for (van, line) in zip(vans, [(0.0, 0.8), (11, -2.6), (19, 3.0), (30, -0.8)]) { stage.place(van, at: s + line.0, offset: line.1) }
        if closeUp { stage.lookAtPavement(s) } else { stage.follow(s, offset: 0.8) }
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
