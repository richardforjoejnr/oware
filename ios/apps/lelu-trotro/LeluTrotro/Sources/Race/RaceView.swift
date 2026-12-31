import RaceEngine
import RealityKit
import SwiftUI

/// The race. Hold the left or right side of the screen to steer; the van does the rest.
///
/// Flags for tests: `--autopilot`, `--laps=1`, `--fast=8`.
struct RaceView: View {
    @State private var session = RaceSession(laps: max(1, Int(Flags.number("laps") ?? 2)), autopilot: Flags.has("autopilot"), speedUp: Flags.number("fast") ?? 1)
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

            if session.phase != .finished && !session.paused { SteeringPads(steering: $session.steering) }
            RaceHUD(session: session)
        }
        .sensoryFeedback(.impact(weight: .medium), trigger: session.boosts)
        .sensoryFeedback(.impact(weight: .light, intensity: 0.6), trigger: session.scrapes)
        .onChange(of: scenePhase) { _, now in if now != .active { session.interrupt() } }
        .onDisappear { scene.updates?.cancel() }
    }
}

@MainActor final class RaceScene {
    let root = Entity()
    var updates: EventSubscription?
    private var stage: Stage?
    private var van: Entity?
    private var back = 10.5

    func build(_ session: RaceSession) {
        guard stage == nil else { return }
        let stage = Stage(track: session.race.track), van = makeVan(body: Paint.yellow, lower: Paint.teal, number: "23")
        self.stage = stage; self.van = van
        root.addChild(stage.root); root.addChild(van)
        frame(0, session, calm: true)
    }

    func frame(_ seconds: Double, _ session: RaceSession, calm: Bool) {
        session.advance(seconds)
        guard let stage, let van else { return }
        let car = session.shown
        // The nose follows the wheel, and the body leans a touch out of the turn.
        stage.place(van, at: car.distance, offset: car.offset, turn: car.drift * 0.035, lean: calm ? 0 : car.drift * 0.007)
        let want = calm ? 10.5 : 10.5 + max(0, car.speed - 25) * 0.3        // a boost pulls away from the camera
        back += (want - back) * min(1, seconds * 4)
        stage.follow(car.distance, offset: car.offset, back: back)
    }
}

/// Two halves of the screen, each held with a thumb. Lifting, a call, or the system taking the touch
/// all let go, because gesture state resets itself.
struct SteeringPads: View {
    @Binding var steering: Steering

    var body: some View {
        HStack(spacing: 0) {
            Pad(symbol: "arrowtriangle.left.fill", label: "Steer left", held: $steering.left, side: .leading)
            Pad(symbol: "arrowtriangle.right.fill", label: "Steer right", held: $steering.right, side: .trailing)
        }
        .ignoresSafeArea(edges: .horizontal)
    }

    private struct Pad: View {
        let symbol: String, label: LocalizedStringKey
        @Binding var held: Bool
        let side: HorizontalAlignment
        @GestureState private var touching = false

        var body: some View {
            Color.clear.contentShape(Rectangle())
                .overlay(alignment: side == .leading ? .bottomLeading : .bottomTrailing) {
                    Image(systemName: symbol)
                        .font(.system(size: 34)).foregroundStyle(Look.ivory)
                        .frame(width: 92, height: 92)
                        .background(Look.night.opacity(touching ? 0.8 : 0.5), in: Circle())
                        .overlay(Circle().stroke(Look.brass, lineWidth: touching ? 4 : 2))
                        .scaleEffect(touching ? 0.95 : 1)
                        .padding(.horizontal, 44).padding(.bottom, 18)
                }
                .gesture(DragGesture(minimumDistance: 0).updating($touching) { _, state, _ in state = true })
                .onChange(of: touching) { _, now in held = now }
                .onDisappear { held = false }
                .accessibilityElement()
                .accessibilityLabel(label)
                .accessibilityAddTraits([.isButton, .allowsDirectInteraction])
                .accessibilityIdentifier(side == .leading ? "steer-left" : "steer-right")
        }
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

    var body: some View {
        ZStack {
            VStack {
                HStack(alignment: .top) {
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
                if session.phase == .racing && !session.paused { boost }
                Spacer()
            }
            .padding(.horizontal, 20).padding(.top, 10)

            if session.phase == .countdown && !session.paused {
                VStack(spacing: 8) {
                    Text("\(session.countdown)").font(.system(size: 120, weight: .bold, design: .serif)).foregroundStyle(Look.goldLight)
                    Text("Hold left or right to steer").font(.title3.weight(.semibold)).foregroundStyle(Look.ivory)
                        .padding(.horizontal, 16).padding(.vertical, 8).background(Look.night.opacity(0.6), in: Capsule())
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

    /// Fills while you steer into a bend; full, it fires as you come out.
    private var boost: some View {
        let full = session.charge >= 1
        return HStack(spacing: 8) {
            Image(systemName: "bolt.fill")
            if session.boosting || full { Text(session.boosting ? "Boost!" : "Ready") }
            else {
                Capsule().fill(Look.ivory.opacity(0.25)).frame(width: 110, height: 8)
                    .overlay(alignment: .leading) { Capsule().fill(Look.goldLight).frame(width: 110 * session.charge) }
            }
        }
        .font(.headline).foregroundStyle(session.boosting || full ? Look.night : Look.goldLight)
        .padding(.horizontal, 14).frame(height: 36)
        .background(session.boosting || full ? AnyShapeStyle(Look.goldLight) : AnyShapeStyle(Look.night.opacity(0.6)), in: Capsule())
        .accessibilityElement(children: .ignore).accessibilityLabel("Boost").accessibilityValue(full ? "Ready" : "\(Int(session.charge * 100)) percent")
        .allowsHitTesting(false)
    }

    private var finished: some View {
        card {
            Text("Finished!").font(.system(.largeTitle, design: .serif).weight(.bold)).foregroundStyle(Look.goldLight)
            Text(RaceSession.clock(session.time)).font(.system(.title, design: .serif)).monospacedDigit().accessibilityIdentifier("result-time")
            if session.isNewBest { Text("Your best yet") } else if let best = session.best { Text("Best \(RaceSession.clock(best))").monospacedDigit() }
            primary("Race again", id: "race-again") { session.restart() }
        }
    }

    private var pausedCard: some View {
        card {
            Text("Paused").font(.system(.largeTitle, design: .serif).weight(.bold)).foregroundStyle(Look.goldLight)
            primary("Carry on", id: "resume") { session.paused = false }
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
