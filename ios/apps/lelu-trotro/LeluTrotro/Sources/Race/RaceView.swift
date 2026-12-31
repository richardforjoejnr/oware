import RaceEngine
import RealityKit
import SwiftUI

/// The race. Hold the left or right side of the screen to steer; drive through water to go faster.
///
/// Flags for tests: `--autopilot`, `--laps=1`, `--fast=8`.
struct RaceView: View {
    @State private var session = RaceSession(laps: max(1, Int(Flags.number("laps") ?? 3)), autopilot: Flags.has("autopilot"), speedUp: Flags.number("fast") ?? 1)
    @State private var scene = RaceScene()
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        ZStack {
            RealityView { content in
                content.camera = .virtual
                scene.build(session)
                content.add(scene.root)
                scene.updates = content.subscribe(to: SceneEvents.Update.self) { event in
                    MainActor.assumeIsolated { scene.frame(event.deltaTime, session, calm: reduceMotion) }
                }
            }
            .ignoresSafeArea()
            .accessibilityHidden(true)

            if session.boosting && !reduceMotion { SpeedLines().transition(.opacity) }
            if session.phase != .finished && !session.paused { SteeringPads(steering: $session.steering) }
            RaceHUD(session: session)
        }
        .sensoryFeedback(.impact(weight: .medium), trigger: session.boosts)
        .sensoryFeedback(.impact(weight: .light, intensity: 0.6), trigger: session.knocks)
        .onChange(of: scenePhase) { _, now in if now != .active { session.interrupt() } }
        .onDisappear { scene.updates?.cancel(); scene.sound.stop() }
        .defersSystemGestures(on: .all)      // or iOS holds back touches near the edges, in case they are swipes
    }
}

@MainActor final class RaceScene {
    let root = Entity(), sound = RaceSound()
    var updates: EventSubscription?
    private var stage: Stage?
    private var vans: [Entity] = [], water: [Entity] = []
    private var rush = 0.0, clock = 0.0

    func build(_ session: RaceSession) {
        guard stage == nil else { return }
        let stage = Stage(track: session.race.track)
        self.stage = stage
        root.addChild(stage.root)
        vans = Livery.all.prefix(session.race.cars.count).map { makeVan($0) }
        water = session.race.water.map { stage.sachet(at: $0.distance, offset: $0.offset) }
        for e in vans + water { root.addChild(e) }
        session.onEvent = { [sound] in sound.play($0) }
        frame(0, session, calm: true)
    }

    func frame(_ seconds: Double, _ session: RaceSession, calm: Bool) {
        session.advance(seconds)
        guard let stage else { return }
        for (i, van) in vans.enumerated() {
            let car = session.shown(i)
            // The nose follows the wheel, even while waiting to start, and the body leans out of the turn.
            stage.place(van, at: car.distance, offset: car.offset, turn: car.drift * 0.026, lean: calm ? 0 : car.drift * 0.007)
            // A rival between the camera and the player would hide the road, so it fades while it is there.
            let back = session.shown(0).distance - car.distance
            if i > 0 { van.components.set(OpacityComponent(opacity: Float(min(1, max(0.15, max((4 - back) / 2, (back - 12) / 2)))))) }
        }
        clock += seconds
        for (n, w) in water.enumerated() {
            w.isEnabled = session.taken != n || stage.track.wrap(session.race.player.distance - session.race.water[n].distance) > 100
            if !calm { w.position.y = 0.35 + Float(sin(clock * 3 + Double(n))) * 0.15 }
        }
        let car = session.shown(0), want = calm ? 0 : min(1, max(0, (car.speed - 30) / 16))
        rush += (want - rush) * min(1, seconds * 5)
        stage.chase(car.distance, offset: car.offset, rush: rush)
        sound.engine(speed: car.speed, running: !session.paused && session.phase != .finished)
    }
}

/// White streaks from the edges while the water lasts.
struct SpeedLines: View {
    var body: some View {
        TimelineView(.animation) { time in
            Canvas { c, size in
                let t = time.date.timeIntervalSinceReferenceDate, middle = CGPoint(x: size.width / 2, y: size.height * 0.42)
                let reach = hypot(size.width, size.height) / 2
                for i in 0..<34 {
                    let a = Double(i) * 2.399963, go = (t * 2.6 + Double(i) * 0.37).truncatingRemainder(dividingBy: 1)
                    let near = reach * (0.55 + go * 0.5), far = near + reach * (0.08 + go * 0.14)
                    var p = Path()
                    p.move(to: .init(x: middle.x + cos(a) * near, y: middle.y + sin(a) * near))
                    p.addLine(to: .init(x: middle.x + cos(a) * far, y: middle.y + sin(a) * far))
                    c.stroke(p, with: .color(.white.opacity(0.55 * sin(go * .pi))), style: .init(lineWidth: 3, lineCap: .round))
                }
            }
        }
        .ignoresSafeArea().allowsHitTesting(false).accessibilityHidden(true)
    }
}

/// The whole screen is the wheel: hold the left half or the right half. The arrows only show it.
struct SteeringPads: View {
    @Binding var steering: Steering

    var body: some View {
        ZStack {
            TouchSurface(steering: $steering).ignoresSafeArea()
            HStack {
                arrow("arrowtriangle.left.fill", "Steer left", "steer-left", steering.left)
                Spacer()
                arrow("arrowtriangle.right.fill", "Steer right", "steer-right", steering.right)
            }
            .padding(.horizontal, 28).padding(.bottom, 18)
            .frame(maxHeight: .infinity, alignment: .bottom)
            .allowsHitTesting(false)
        }
    }

    private func arrow(_ symbol: String, _ label: LocalizedStringKey, _ id: String, _ held: Bool) -> some View {
        Image(systemName: symbol)
            .font(.system(size: 36)).foregroundStyle(held ? Look.night : Look.ivory)
            .frame(width: 96, height: 96)
            .background(held ? Look.goldLight : Look.night.opacity(0.5), in: Circle())
            .overlay(Circle().stroke(Look.brass, lineWidth: 2))
            .accessibilityElement().accessibilityLabel(label)
            .accessibilityAddTraits([.isButton, .allowsDirectInteraction]).accessibilityIdentifier(id)
    }
}

/// Raw touches, straight from the screen: no gesture to recognise first, so a press counts the moment
/// it lands. A thumb may slide from one half to the other.
private struct TouchSurface: UIViewRepresentable {
    @Binding var steering: Steering

    func makeUIView(context: Context) -> Surface { Surface() }
    func updateUIView(_ view: Surface, context: Context) { view.changed = { if steering != $0 { steering = $0 } } }
    static func dismantleUIView(_ view: Surface, coordinator: ()) { view.changed(Steering()) }

    final class Surface: UIView {
        var changed: (Steering) -> Void = { _ in }
        private var down: Set<UITouch> = []

        init() { super.init(frame: .zero); isMultipleTouchEnabled = true; backgroundColor = .clear }
        required init?(coder: NSCoder) { nil }

        private func report() {
            var s = Steering()
            for t in down { if t.location(in: self).x < bounds.midX { s.left = true } else { s.right = true } }
            changed(s)
        }
        override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) { down.formUnion(touches); report() }
        override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent?) { report() }
        override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) { down.subtract(touches); report() }
        override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent?) { down.subtract(touches); report() }
    }
}

/// Colours from Lelu Oware (shared/tokens/tokens.json).
enum Look {
    static let night = Color(red: 0.06, green: 0.04, blue: 0.03), wood = Color(red: 0.23, green: 0.14, blue: 0.09)
    static let ivory = Color(red: 0.92, green: 0.85, blue: 0.72), brass = Color(red: 0.77, green: 0.59, blue: 0.15)
    static let goldLight = Color(red: 0.96, green: 0.82, blue: 0.42), green = Color(red: 0.07, green: 0.30, blue: 0.19)
}

struct RaceHUD: View {
    @Bindable var session: RaceSession
    @AppStorage(RaceSound.key) private var soundOn = true

    var body: some View {
        ZStack {
            VStack {
                HStack(alignment: .top) {
                    Text(Self.place(session.position)).font(.system(size: 44, weight: .heavy, design: .serif)).foregroundStyle(Look.goldLight)
                        .shadow(color: .black.opacity(0.7), radius: 3, y: 1).contentTransition(.numericText())
                        .animation(.snappy, value: session.position).accessibilityIdentifier("position")
                    chip("Lap \(session.lap) of \(session.totalLaps)").accessibilityIdentifier("lap")
                    Spacer()
                    chip(RaceSession.clock(session.time, places: 1)).monospacedDigit().accessibilityIdentifier("time")
                    if session.phase != .finished {
                        Button { session.interrupt() } label: {
                            Image(systemName: "pause.fill").foregroundStyle(Look.ivory).frame(width: 48, height: 48)
                                .background(Look.night.opacity(0.6), in: Circle()).overlay(Circle().stroke(Look.brass, lineWidth: 1.5))
                        }
                        .buttonStyle(.plain).accessibilityLabel("Pause").accessibilityIdentifier("pause")
                    }
                }
                if session.boosting && !session.paused {
                    Label("Cold water!", systemImage: "drop.fill").font(.title2.weight(.bold)).foregroundStyle(Look.night)
                        .padding(.horizontal, 18).frame(height: 44).background(Look.goldLight, in: Capsule())
                        .transition(.scale.combined(with: .opacity)).allowsHitTesting(false)
                }
                Spacer()
                if session.phase == .racing && !session.paused {
                    HStack(alignment: .firstTextBaseline, spacing: 4) {
                        Text("\(session.speed)").font(.system(size: 34, weight: .heavy)).monospacedDigit()
                        Text("km/h").font(.subheadline.weight(.semibold))
                    }
                    .foregroundStyle(session.boosting ? Look.goldLight : Look.ivory).shadow(color: .black.opacity(0.7), radius: 3, y: 1)
                    .padding(.bottom, 14).accessibilityElement(children: .combine).allowsHitTesting(false)
                }
            }
            .padding(.horizontal, 20).padding(.top, 10)
            .animation(.snappy(duration: 0.2), value: session.boosting)

            if session.phase == .countdown && !session.paused {
                VStack(spacing: 8) {
                    Text("\(session.countdown)").font(.system(size: 120, weight: .bold, design: .serif)).foregroundStyle(Look.goldLight)
                    VStack(spacing: 4) {
                        Text("Hold left or right to steer")
                        Label("Drive through the water to go faster", systemImage: "drop.fill")
                    }
                    .font(.title3.weight(.semibold)).multilineTextAlignment(.center).foregroundStyle(Look.ivory)
                        .padding(.horizontal, 16).padding(.vertical, 10).background(Look.night.opacity(0.7), in: RoundedRectangle(cornerRadius: 16))
                }
                .shadow(color: .black.opacity(0.6), radius: 6).allowsHitTesting(false)
            }
            if session.phase == .finished { finished } else if session.paused { pausedCard }
        }
        .dynamicTypeSize(...DynamicTypeSize.accessibility2)
    }

    private func chip(_ text: String) -> some View {
        Text(text).font(.headline).foregroundStyle(Look.ivory).padding(.horizontal, 14).frame(minHeight: 48)
            .background(Look.night.opacity(0.6), in: Capsule()).overlay(Capsule().stroke(Look.brass, lineWidth: 1.5))
    }

    static func place(_ n: Int) -> String { ["1st", "2nd", "3rd", "4th"][min(3, max(0, n - 1))] }

    private var finished: some View {
        card {
            Text(session.position == 1 ? "You won!" : "You came \(Self.place(session.position))").font(.system(.largeTitle, design: .serif).weight(.bold)).foregroundStyle(Look.goldLight)
            Text(RaceSession.clock(session.time)).font(.system(.title, design: .serif)).monospacedDigit().accessibilityIdentifier("result-time")
            if session.isNewBest { Text("Your best yet") } else if let best = session.best { Text("Best \(RaceSession.clock(best))").monospacedDigit() }
            primary("Race again", id: "race-again") { session.restart() }
        }
    }

    private var pausedCard: some View {
        card {
            Text("Paused").font(.system(.largeTitle, design: .serif).weight(.bold)).foregroundStyle(Look.goldLight)
            primary("Carry on", id: "resume") { session.paused = false }
            Toggle("Sound", isOn: $soundOn).tint(Look.green).font(.title3).frame(width: 200)
            Button("Start again") { session.restart() }.font(.title3).frame(minHeight: 48).accessibilityIdentifier("restart")
        }
    }

    private func card(@ViewBuilder _ content: () -> some View) -> some View {
        VStack(spacing: 12, content: content).foregroundStyle(Look.ivory).padding(28)
            .background(Look.wood.opacity(0.96), in: RoundedRectangle(cornerRadius: 20))
            .overlay(RoundedRectangle(cornerRadius: 20).stroke(Look.brass, lineWidth: 2)).padding()
    }

    private func primary(_ title: LocalizedStringKey, id: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title).font(.title2.weight(.semibold)).frame(minWidth: 200, minHeight: 56).background(Look.green, in: RoundedRectangle(cornerRadius: 14))
        }
        .buttonStyle(.plain).accessibilityIdentifier(id)
    }
}
