import SwiftUI

/// Home, then the race. The city is built behind the menu, a little at a time, and kept for every race.
struct RootView: View {
    @State private var race: (session: RaceSession, scene: RaceScene)?
    @State private var racing = false
    @State private var building = false
    /// Chosen before the city was ready. It starts as soon as it is.
    @State private var waiting: RaceMode?

    var body: some View {
        ZStack {
            if racing, let race {
                RaceView(session: race.session, scene: race.scene) { racing = false }
            } else {
                HomeView(loading: waiting != nil, start: start)
            }
        }
        .task { if Flags.has("race") { start(.free) } else { build(mirrored: RaceSession.wantsMirror()) } }
    }

    private func start(_ mode: RaceMode) {
        guard waiting == nil, !racing else { return }
        waiting = mode
        if !building { go() }
    }

    /// Starts the race that was asked for, if its road is standing; otherwise builds that road first.
    private func go() {
        guard let mode = waiting else { return }
        let mirrored = mode == .free && RaceSession.wantsMirror()
        guard let race, race.scene.mirrored == mirrored else { build(mirrored: mirrored); return }
        race.session.start(mode)
        waiting = nil; racing = true
    }

    private func build(mirrored: Bool) {
        guard !building else { return }
        building = true
        Task {
            try? await Task.sleep(for: .milliseconds(60))      // let the menu, or its new words, appear first
            let session = race?.session ?? RaceSession(laps: max(1, Int(Flags.number("laps") ?? 3)), autopilot: Flags.has("autopilot"), keeps: Flags.has("keep"), speedUp: Flags.number("fast") ?? 1)
            race = nil      // let the old city go before the new one is built
            let scene = RaceScene()
            await scene.prepare(session, mirrored: mirrored)
            race = (session, scene); building = false
            go()
        }
    }
}

struct HomeView: View {
    let loading: Bool
    let start: (RaceMode) -> Void
    @State private var passing = false
    @AppStorage(RaceSound.key) private var soundOn = true
    @AppStorage(RaceSession.wonKey) private var won = false
    @AppStorage(RaceSession.quickKey) private var quick = false
    @AppStorage(RaceSession.mirrorKey) private var mirror = false
    @State private var showHelp = false

    private var best: String? { RaceSession.savedBest().map { best in
        "Best \(RaceSession.clock(best))" + (RaceSession.Medal.next(after: best).map { " · \($0.rawValue) under \(RaceSession.clock($0.under, places: 1))" } ?? " · gold")
    } }

    var body: some View {
        GeometryReader { geo in
            let wide = geo.size.width > geo.size.height
            ZStack {
                Image("ground").resizable().scaledToFill().frame(width: geo.size.width, height: geo.size.height).clipped().ignoresSafeArea().accessibilityHidden(true)
                if wide {
                    HStack(spacing: 32) {
                        picture(width: geo.size.width * 0.42, height: geo.size.height + geo.safeAreaInsets.top + geo.safeAreaInsets.bottom, fade: .trailing)
                        ScrollView(showsIndicators: false) { VStack(spacing: 14) { title; controls }.padding(.vertical, 20).frame(minHeight: geo.size.height) }.frame(maxWidth: 420)
                        Spacer(minLength: 0)
                    }
                } else {
                    let tall = geo.size.height * 0.58 + geo.safeAreaInsets.top
                    VStack { picture(width: geo.size.width, height: tall, fade: .bottom); Spacer(minLength: 0) }.ignoresSafeArea()
                    ScrollView(showsIndicators: false) {
                        VStack(spacing: 14) {
                            Spacer(minLength: geo.size.height * 0.46)
                            title.padding(.bottom, 8)
                            controls
                        }
                        .padding(.horizontal, 24).padding(.bottom, 24).frame(maxWidth: 480).frame(maxWidth: .infinity, minHeight: geo.size.height)
                    }
                }
            }
        }
        .background(Look.night)
        .sheet(isPresented: $showHelp) { HelpView() }
    }

    private func picture(width: CGFloat, height: CGFloat, fade: UnitPoint) -> some View {
        Image("hero").resizable().scaledToFill().frame(width: width, height: height, alignment: .center).clipped()
            .mask(LinearGradient(stops: [.init(color: .black, location: 0.72), .init(color: .clear, location: 1)], startPoint: fade == .bottom ? .top : .leading, endPoint: fade))
            .ignoresSafeArea().accessibilityHidden(true)
    }

    private var title: some View {
        VStack(spacing: 6) {
            Text("Lelu TroTro").font(.system(size: 46, weight: .medium, design: .serif)).foregroundStyle(Look.ivory).accessibilityIdentifier("home-title")
            Text("Akwaaba · race through Accra").font(.system(.subheadline, design: .serif)).foregroundStyle(Look.ivory)
        }
        .shadow(color: Look.night, radius: 10, y: 2)
        .background { Ellipse().fill(Look.night.opacity(0.6)).blur(radius: 26).padding(-22).accessibilityHidden(true) }
    }

    /// Two planks side by side, or one above the other when the letters are large.
    @Environment(\.dynamicTypeSize) private var type
    private func pair(@ViewBuilder _ planks: () -> some View) -> some View {
        let layout = type.isAccessibilitySize ? AnyLayout(VStackLayout(spacing: 14)) : AnyLayout(HStackLayout(spacing: 12))
        return layout { planks() }.fixedSize(horizontal: false, vertical: true)
    }

    private var controls: some View {
        VStack(spacing: 14) {
            WoodPlank(title: loading ? "Getting Accra ready…" : "Race", subtitle: best ?? "three laps, three rivals", glyph: "play", height: 72) { start(.free) }
                .disabled(loading).accessibilityIdentifier("race")
            if won {
                pair {
                    WoodPlank(title: quick ? "Faster rivals: on" : "Faster rivals: off", glyph: "play", half: true) { quick.toggle() }.accessibilityIdentifier("quick")
                    WoodPlank(title: mirror ? "Mirrored road: on" : "Mirrored road: off", glyph: "play", half: true) { mirror.toggle() }.accessibilityIdentifier("mirror")
                }.disabled(loading)
            }
            pair {
            WoodPlank(title: "Race of the day", glyph: "play", half: true) { start(.today()) }.disabled(loading).accessibilityIdentifier("daily")
            WoodPlank(title: "Pass the phone", glyph: "play", half: true) { passing = true }.disabled(loading).accessibilityIdentifier("pass")
                .confirmationDialog("How many players?", isPresented: $passing, titleVisibility: .visible) { ForEach(2..<5) { n in Button("\(n) players") { start(.pass(n)) } } }
            }
            pair {
            WoodPlank(title: "How to play", glyph: "book", half: true) { showHelp = true }.accessibilityIdentifier("help")
            WoodPlank(title: soundOn ? "Sound is on" : "Sound is off", glyph: soundOn ? "round-sound" : "mute", half: true) { soundOn.toggle() }.accessibilityIdentifier("sound")
            }
        }
    }
}

private struct HelpView: View {
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                Text("How to play").font(.system(.largeTitle, design: .serif)).accessibilityAddTraits(.isHeader)
                row("hand.tap", "Hold the left or right side of the screen to steer. Your tro-tro drives itself.")
                row("drop.fill", "Drive through water to go faster. Sobolo is gentler and lasts longer.")
                row("flame.fill", "Kelewele is hot: very fast, and soon over.")
                row("wind", "Drive close behind another tro-tro, in its wind lines. They turn gold, then you shoot forward.")
                row("leaf.fill", "Leaves on the road mean something has broken down ahead.")
                row("arrow.turn.up.right", "Keep to the inside of a bend: it is shorter.")
                row("arrow.triangle.branch", "From the second lap the market lane is open. It is short, and narrow.")
                row("car.fill", "The faint van is your own best run.")
                row("arrow.left.arrow.right", "After your first win you can race faster rivals, or the same road mirrored.")
                row("sun.max", "Race of the day is the same for everyone until midnight. Passing the phone is two laps each, and the quickest wins.")
                row("flag.checkered", "Three laps. First over the line wins.")
                WoodPlank(title: "Done", glyph: "round-close") { dismiss() }.padding(.top, 8)
            }
            .foregroundStyle(Look.ivory).padding(24)
        }
        .background(Look.night).presentationDetents([.medium, .large])
    }
    private func row(_ symbol: String, _ text: LocalizedStringKey) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 14) { Image(systemName: symbol).foregroundStyle(Look.goldLight).frame(width: 28).accessibilityHidden(true); Text(text).font(.title3) }
    }
}
