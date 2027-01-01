import RaceEngine
import RealityKit
import SwiftUI

/// The race. Hold the left or right side of the screen to steer; drive through water to go faster.
///
/// Flags for tests: `--race` skips the menu, `--autopilot`, `--laps=1`, `--fast=8`, `--keep`
/// (save the autopilot's time and run, to race against), `--light=1` (evening) or `2` (rain), `--mirror`.
struct RaceView: View {
    @Bindable var session: RaceSession
    let scene: RaceScene
    let goHome: () -> Void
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
            .scaleEffect(x: session.mirrored ? -1 : 1)
            .ignoresSafeArea()
            .accessibilityHidden(true)
            .onGeometryChange(for: Bool.self) { $0.size.height > $0.size.width } action: { scene.upright = $0 }

            if session.light == .rain && !reduceMotion && !session.paused { Rain() }
            if session.boosting != nil && !reduceMotion { SpeedLines().transition(.opacity) }
            if session.phase != .finished && !session.paused { SteeringPads(steering: $session.steering) }
            RaceHUD(session: session, goHome: goHome)
        }
        .sensoryFeedback(.impact(weight: .heavy), trigger: session.boosts)
        .sensoryFeedback(trigger: session.knocks) { _, _ in .impact(weight: .medium, intensity: session.knockStrength) }
        .sensoryFeedback(.success, trigger: session.phase) { _, now in now == .finished }
        .onChange(of: scenePhase) { _, now in if now != .active { session.interrupt() } }
        .onDisappear { scene.updates?.cancel(); scene.sound.stop() }
        .defersSystemGestures(on: .all)      // or iOS holds back touches near the edges, in case they are swipes
    }
}

@MainActor final class RaceScene {
    let root = Entity(), sound = RaceSound()
    var updates: EventSubscription?
    var upright = true
    private var stage: Stage?
    private var racers: [Racer] = [], treats: [Entity] = [], tyres: Tyres?, wake: Wake?
    // Made with the scene, because how they are painted depends on the road.
    private lazy var loader = Loader()
    private lazy var mate = Mate(shirt: 0xB8322C)
    private let ghost = Entity()
    private var tables = Entity(), sign = Entity(), bystanders: Bystanders?
    private(set) var mirrored = false
    private var rush = 0.0, clock = 0.0, lastTick = 0, jolt = 0.0, counted = 0
    private var ahead: [Bool] = []

    /// Builds the scene a little at a time, so the menu stays alive meanwhile.
    func prepare(_ session: RaceSession, mirrored: Bool) async {
        func rest() async { Paint.mirrored = false; try? await Task.sleep(for: .milliseconds(4)); Paint.mirrored = mirrored }
        Paint.mirrored = mirrored; defer { Paint.mirrored = false }
        let city = City(planning: session.race.track)
        while city.buildNext() { await rest() }
        for livery in Livery.all.prefix(session.race.cars.count) { racers.append(Racer(livery)); await rest() }
        sound.prepare(); await rest()
        build(session, mirrored: mirrored, city: city)
    }

    func build(_ session: RaceSession, mirrored: Bool? = nil, city: City? = nil) {
        guard stage == nil else { return }
        self.mirrored = mirrored ?? session.mirrored
        Paint.mirrored = self.mirrored; defer { Paint.mirrored = false }
        let stage = Stage(track: session.race.track, city: city)
        self.stage = stage
        root.addChild(stage.root)
        if racers.isEmpty { racers = Livery.all.prefix(session.race.cars.count).map { Racer($0) } }
        treats = session.race.treats.map { stage.treat($0) }
        tables = stage.laneTables(); sign = stage.laneSign()
        ghost.addChild(Racer(Livery.all[0]).root); ghost.name = "best-run"
        racers[0].root.addChild(mate.root)
        let bystanders = Bystanders(stage: stage); self.bystanders = bystanders; root.addChild(bystanders.root)
        for e in racers.map(\.root) + treats + [loader.root, tables, sign, ghost] { root.addChild(e) }
        let tyres = Tyres(vans: racers.map(\.root))
        self.tyres = tyres
        root.addChild(tyres.root)
        let wake = Wake(); self.wake = wake; root.addChild(wake.root)
        session.onEvent = { [weak self, weak session] event in
            self?.sound.play(event, lastLap: session?.totalLaps ?? 3)
            switch event {
            case .bump(let hard): self?.jolt = max(self?.jolt ?? 0, 0.4 + hard * 0.6)
            case .scrape, .hole: self?.jolt = max(self?.jolt ?? 0, 0.5)
            default: break
            }
        }
        frame(0, session, calm: true)
    }

    func frame(_ seconds: Double, _ session: RaceSession, calm: Bool) {
        session.advance(seconds)
        guard let stage else { return }
        stage.show(session.light)
        if session.race.ticks < lastTick { tyres?.clean() }
        lastTick = session.race.ticks
        let going = session.phase != .countdown && !session.paused && session.resuming == 0 && !session.showResult, player = session.shown(0)
        for (i, racer) in racers.enumerated() {
            let car = session.shown(i)
            // The nose follows the wheel, even while waiting to start, and swings into the bend in a slide.
            stage.place(racer.root, at: car.distance, offset: car.offset, turn: car.drift * 0.018 + car.slide * 0.1, lean: calm ? 0 : car.drift * 0.008 + car.slide * 0.05)
            racer.turnWheels(metres: going ? car.speed * min(seconds, 0.1) * session.speedUp : 0, steer: car.drift / session.race.handling.steering)
            tyres?.update(i, van: racer.root, slide: car.slide, moving: going, dusty: City.stretch(at: stage.track.wrap(car.distance)) == .earth && car.speed > 12)
            tyres?.scrape(i, side: going && session.race.cars[i].scrape > 0 ? (car.offset > 0 ? 1 : -1) : 0)
            // A rival between the camera and the player would hide the road, so it fades while it is there.
            let back = player.distance - car.distance
            if i > 0 { racer.root.components.set(OpacityComponent(opacity: Float(min(1, max(0.2, max((5 - back) / 2, (back - 13) / 2)))))) }
        }
        clock += seconds
        showWake(stage, session, player: player.distance, going: going, calm: calm)
        let open = session.race.laneOpen
        for (n, w) in treats.enumerated() {
            let treat = session.race.treats[n]
            w.isEnabled = (session.taken != n || stage.track.wrap(player.distance - treat.distance) > 100) && (!treat.inLane || open)
                && !(stage.glass > 0.05 && stage.city.onSpan(treat.distance))      // or it hangs before the camera, under the bridge
            if !calm { w.children.first?.position.y = Float(sin(clock * 3 + Double(n))) * 0.15 }
        }
        tables.isEnabled = !open; sign.isEnabled = open
        let bus = session.race.blocks.last!
        stage.place(loader.root, at: bus.distance, offset: bus.offset)
        loader.update(pulledIn: session.race.pulledIn, clock: clock, calm: calm)
        let point = Mate.sign(session.race)
        mate.update(!mirrored ? point : point == .left ? .right : point == .right ? .left : point, clock: clock, calm: calm)
        bystanders?.update(player: player.distance, track: stage.track, clock: clock, calm: calm)
        // The best run: faint, and fainter still when it is where the player is, so it never hides the road.
        if let g = session.ghostNow {
            stage.place(ghost, at: g.distance, offset: g.offset)
            let apart = hypot((g.distance - player.distance) / 7, (g.offset - player.offset) / 3)
            ghost.components.set(OpacityComponent(opacity: Float(min(0.42, max(0, apart - 0.5) * 0.5)))); ghost.isEnabled = apart > 0.5
        } else { ghost.isEnabled = false }
        let last = session.lap == session.totalLaps
        for (i, group) in stage.city.crowd.enumerated() {
            group.isEnabled = last
            if last, !calm { group.position.y = Float(max(0, sin(clock * 7 + Double(i) * .pi))) * 0.28 }
        }
        let want = calm ? 0 : min(1, max(0, (player.speed - 30) / 16))
        rush += (want - rush) * min(1, seconds * 5)
        stage.chase(player.distance, offset: player.offset, rush: rush, upright: upright, shake: calm ? 0 : jolt)
        jolt = max(0, jolt - seconds * 4)
        sound.engine(speed: player.speed, running: !session.paused && !session.showResult)
        sound.skid(going ? abs(player.slide) : 0)
        sound.tow(going ? session.race.player.tow : 0)
        sound.scrape(going && session.race.player.scrape > 0)
        let count = session.phase == .countdown ? session.countdown : session.resuming
        if count != counted { counted = count; if count > 0 { sound.count() } }
        let now = session.race.cars.dropFirst().map { $0.distance > session.race.player.distance }
        if session.phase == .racing, going, zip(now, ahead).contains(where: { $0 != $1 }) { sound.passing() }
        ahead = now
    }
}

extension RaceScene {
    /// Wind lines behind the van ahead, wherever its slipstream can be caught. Away while a push lasts.
    private func showWake(_ stage: Stage, _ session: RaceSession, player: Double, going: Bool, calm: Bool) {
        let race = session.race, h = race.handling
        let ahead = race.leading(0) ?? race.cars.indices.dropFirst().filter { race.cars[$0].distance > race.player.distance && race.cars[$0].distance < race.player.distance + h.wakeLength + 16 && race.cars[$0].speed >= h.wakeSpeed }
            .min { race.cars[$0].distance < race.cars[$1].distance }
        guard session.phase == .racing, !session.showResult, race.player.boost == 0, let ahead else { wake?.hide(); return }
        let van = session.shown(ahead)
        wake?.show(stage.track, behind: van.distance, offset: van.offset, length: h.wakeLength, tow: race.player.tow, clock: going && !calm ? clock : 0)
    }
}

/// Rain in front of the camera, while it rains.
struct Rain: View {
    var body: some View {
        TimelineView(.animation) { time in
            Canvas { c, size in
                let t = time.date.timeIntervalSinceReferenceDate
                var p = Path()
                for i in 0..<70 {
                    let x = (Double(i) * 0.6180339).truncatingRemainder(dividingBy: 1) * size.width * 1.1, y = ((t * (1.5 + Double(i % 5) * 0.16) + Double(i) * 0.377).truncatingRemainder(dividingBy: 1)) * (size.height + 60) - 60
                    p.move(to: .init(x: x, y: y)); p.addLine(to: .init(x: x - 4, y: y + 26))
                }
                c.stroke(p, with: .color(Color(red: 0.86, green: 0.93, blue: 1).opacity(0.34)), lineWidth: 1.5)
            }
        }
        .ignoresSafeArea().allowsHitTesting(false).accessibilityHidden(true)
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
            .padding(.horizontal, 16).padding(.bottom, 8)
            .frame(maxHeight: .infinity, alignment: .bottom)
            .allowsHitTesting(false)
        }
    }

    private func arrow(_ symbol: String, _ label: LocalizedStringKey, _ id: String, _ held: Bool) -> some View {
        Image(systemName: symbol)
            .font(.system(size: 28)).foregroundStyle(held ? Look.night : Look.ivory)
            .frame(width: 72, height: 72)
            .background(held ? Look.goldLight.opacity(0.85) : Look.night.opacity(0.28), in: Circle())
            .overlay(Circle().stroke(Look.ivory.opacity(0.5), lineWidth: 1.5))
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
    static let red = Color(red: 0.70, green: 0.15, blue: 0.12), leaf = Color(red: 0.12, green: 0.44, blue: 0.29)
}

struct MedalBadge: View {
    let medal: RaceSession.Medal
    private var color: Color { switch medal { case .gold: Look.goldLight; case .silver: Color(white: 0.8); case .bronze: Color(red: 0.72, green: 0.45, blue: 0.24) } }
    var body: some View {
        Label(medal.rawValue.capitalized, systemImage: "medal.fill").font(.title2.weight(.semibold)).foregroundStyle(color).accessibilityIdentifier("medal")
    }
}

struct RaceHUD: View {
    @Bindable var session: RaceSession
    let goHome: () -> Void
    @AppStorage(RaceSound.key) private var soundOn = true
    @AppStorage(RaceSession.quickKey) private var quick = false

    var body: some View {
        ZStack {
            VStack {
                HStack(alignment: .top) {
                    Text(Self.place(session.position)).font(.system(size: 32, weight: .heavy, design: .serif)).fixedSize().frame(minWidth: 66, minHeight: 44).padding(.horizontal, 8).foregroundStyle(Look.goldLight)
                        .background(WoodSurface(cornerRadius: 12)).contentTransition(.numericText())
                        .animation(.snappy, value: session.position).accessibilityIdentifier("position")
                    chip("Lap \(session.lap)/\(session.totalLaps)").accessibilityLabel("Lap \(session.lap) of \(session.totalLaps)").accessibilityIdentifier("lap")
                    Spacer()
                    chip(RaceSession.clock(session.time, places: 1)).monospacedDigit().accessibilityIdentifier("time")
                    if session.phase != .finished {
                        Button { session.interrupt() } label: {
                            Image(systemName: "pause.fill").foregroundStyle(Look.ivory).frame(width: 48, height: 48)
                                .background(WoodSurface(cornerRadius: 12))
                        }
                        .buttonStyle(.plain).accessibilityLabel("Pause").accessibilityIdentifier("pause")
                    }
                }
                if session.phase == .racing && !session.paused {
                    HStack(alignment: .firstTextBaseline, spacing: 4) {
                        Text("\(session.speed)").font(.title2.weight(.heavy)).monospacedDigit()
                        Text("km/h").font(.footnote.weight(.semibold))
                    }
                    .foregroundStyle(session.boosting != nil ? Look.goldLight : Look.ivory).padding(.horizontal, 12).frame(minWidth: 104, minHeight: 36).background(WoodSurface(cornerRadius: 10))
                    .frame(maxWidth: .infinity, alignment: .trailing).accessibilityElement(children: .combine).allowsHitTesting(false)
                }
                if session.phase == .finished && !session.showResult || session.lastLapCall {
                    Text(session.lastLapCall ? "Last lap!" : session.position == 1 ? "You won!" : "Finish!")
                        .font(.system(size: 52, weight: .bold, design: .serif)).foregroundStyle(Look.goldLight).shadow(color: .black.opacity(0.8), radius: 5, y: 2)
                        .transition(.scale.combined(with: .opacity)).allowsHitTesting(false).accessibilityIdentifier("call")
                } else if let treat = session.boosting, !session.paused {
                    Label(treat.words, systemImage: treat.symbol).font(.title2.weight(.bold)).foregroundStyle(Look.night)
                        .padding(.horizontal, 18).frame(height: 44).background(Look.goldLight, in: Capsule())
                        .transition(.scale.combined(with: .opacity)).allowsHitTesting(false)
                }
                if let split = session.split, !session.paused, session.phase == .racing {
                    Text("\(abs(split), format: .number.precision(.fractionLength(1))) s \(split >= 0 ? "ahead of" : "behind") \(session.turns.isEmpty ? "your" : "the") best").font(.headline).monospacedDigit()
                        .foregroundStyle(split >= 0 ? Look.goldLight : Look.ivory).padding(.horizontal, 14).frame(minHeight: 36).background(WoodSurface(cornerRadius: 10))
                        .transition(.opacity).allowsHitTesting(false).accessibilityIdentifier("split")
                }
                Spacer()
            }
            .padding(.horizontal, 20).padding(.top, 10)
            .animation(.snappy(duration: 0.2), value: session.boosting).animation(.bouncy(duration: 0.35), value: session.lastLapCall).animation(.bouncy(duration: 0.35), value: session.phase)

            if (session.phase == .countdown || session.resuming > 0) && !session.paused {
                VStack {
                    Text("\(session.resuming > 0 ? session.resuming : session.countdown)").font(.system(size: 110, weight: .bold, design: .serif)).foregroundStyle(Look.goldLight).padding(.top, 48)
                    if session.resuming == 0 { VStack(spacing: 4) {
                        if case .pass = session.mode { Text("Player \(session.turns.count + 1)").font(.title2.weight(.bold)).foregroundStyle(Look.goldLight) }
                        Text("Hold left or right to steer")
                        Label("Drive through the water", systemImage: "drop.fill")
                        if session.race.quick { Text("Faster rivals") }
                    }
                    .font(.headline).multilineTextAlignment(.center).foregroundStyle(Look.ivory)
                    .padding(.horizontal, 16).padding(.vertical, 10).background(WoodSurface(cornerRadius: 12)) }
                    Spacer()
                }
                .shadow(color: .black.opacity(0.5), radius: 5).allowsHitTesting(false)
            }
            if session.showResult { if case .pass(let players) = session.mode { passed(players) } else { finished } } else if session.paused { pausedCard }
        }
        .dynamicTypeSize(...DynamicTypeSize.accessibility2)
    }

    private func chip(_ text: String) -> some View {
        Text(text).font(.headline).lineLimit(1).foregroundStyle(Look.ivory).padding(.horizontal, 12).frame(minHeight: 48)
            .background(WoodSurface(cornerRadius: 12))
    }

    static func place(_ n: Int) -> String { ["1st", "2nd", "3rd", "4th"][min(3, max(0, n - 1))] }

    private var finished: some View {
        card {
            Text(session.position == 1 ? "You won!" : "You came \(Self.place(session.position))").font(.system(.largeTitle, design: .serif).weight(.bold)).foregroundStyle(Look.goldLight)
            Text(RaceSession.clock(session.time)).font(.system(.title, design: .serif)).monospacedDigit().accessibilityIdentifier("result-time")
            if let medal = RaceSession.Medal.earned(session.time), session.totalLaps == 3 { MedalBadge(medal: medal) }
            if case .daily = session.mode, let today = session.dailyBest { Text("Race of the day. Your best today: \(RaceSession.clock(today))").font(.callout).monospacedDigit().multilineTextAlignment(.center) }
            if session.isNewBest { Text("Your best yet") } else if session.isFirstFinish { Text("Your first finish. Well driven!") } else if let best = session.best { Text("Best \(RaceSession.clock(best))").monospacedDigit() }
            if let (car, gap) = session.beatenBy { Text("Number \(Livery.all[car].number) was \(gap, format: .number.precision(.fractionLength(1))) s ahead").font(.callout) }
            if session.totalLaps == 3, let next = RaceSession.Medal.next(after: session.best) { Text("For \(next.rawValue): under \(RaceSession.clock(next.under, places: 1))").font(.callout).foregroundStyle(Look.goldLight) }
            WoodPlank(title: "Race again", glyph: "play", height: 64) { session.restart() }.accessibilityIdentifier("race-again")
            if session.position == 1, !session.race.quick, session.mode == .free { quiet("Race faster rivals", id: "faster") { quick = true; session.restart() } }
            quiet("Home", id: "home", goHome)
        }
    }

    /// Between turns, and at the end of a round of passing the phone.
    private func passed(_ players: Int) -> some View {
        let over = session.turns.count >= players, quickest = session.turns.min()
        return card {
            Text(!over ? "Pass the phone" : session.turns.count { $0 == quickest } > 1 ? "A draw!" : "Player \((session.turns.firstIndex { $0 == quickest } ?? 0) + 1) wins!").font(.system(.largeTitle, design: .serif).weight(.bold)).foregroundStyle(Look.goldLight).multilineTextAlignment(.center)
            ForEach(Array(session.turns.enumerated()), id: \.offset) { i, t in
                HStack { Text("Player \(i + 1)"); Spacer(); Text(RaceSession.clock(t)).monospacedDigit() }
                    .font(.title3.weight(t == quickest ? .bold : .regular)).foregroundStyle(t == quickest ? Look.goldLight : Look.ivory).accessibilityElement(children: .combine)
            }
            WoodPlank(title: over ? "Play again" : "Player \(session.turns.count + 1), ready", glyph: "play", height: 64) { session.restart() }.accessibilityIdentifier("next-turn")
            quiet("Home", id: "home", goHome)
        }
    }

    private var pausedCard: some View {
        card {
            Text("Paused").font(.system(.largeTitle, design: .serif).weight(.bold)).foregroundStyle(Look.goldLight)
            WoodPlank(title: "Carry on", glyph: "play", height: 64) { session.resume() }.accessibilityIdentifier("resume")
            Toggle("Sound", isOn: $soundOn).tint(Look.green).font(.title3).frame(width: 200)
            HStack(spacing: 28) { quiet("Start again", id: "restart") { session.restart() }; quiet("Home", id: "home", goHome) }
        }
    }

    private func card(@ViewBuilder _ content: () -> some View) -> some View {
        VStack(spacing: 12, content: content).foregroundStyle(Look.ivory).padding(28)
            .frame(maxWidth: 380).background(WoodSurface(cornerRadius: 20)).padding()
    }

    private func quiet(_ title: LocalizedStringKey, id: String, _ action: @escaping () -> Void) -> some View {
        Button(title, action: action).buttonStyle(.plain).font(.title3).foregroundStyle(Look.goldLight).frame(minHeight: 48).accessibilityIdentifier(id)
    }
}
