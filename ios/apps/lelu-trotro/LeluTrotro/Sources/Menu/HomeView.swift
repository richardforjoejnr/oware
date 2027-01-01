import SwiftUI

/// Home, then the race. The city is built once, the first time, and kept for the next race.
struct RootView: View {
    @State private var race: (session: RaceSession, scene: RaceScene)?
    @State private var racing = false
    @State private var loading = false

    var body: some View {
        ZStack {
            if racing, let race {
                RaceView(session: race.session, scene: race.scene) { racing = false }
            } else {
                HomeView(loading: loading, start: start)
            }
        }
        .onAppear { if Flags.has("race") { start() } }
    }

    private func start() {
        guard !loading, !racing else { return }
        if let race { race.session.restart(); racing = true; return }
        loading = true
        Task {
            try? await Task.sleep(for: .milliseconds(60))      // let the words appear before the city is built
            let session = RaceSession(laps: max(1, Int(Flags.number("laps") ?? 3)), autopilot: Flags.has("autopilot"), speedUp: Flags.number("fast") ?? 1)
            let scene = RaceScene()
            scene.build(session)
            race = (session, scene); loading = false; racing = true
        }
    }
}

struct HomeView: View {
    let loading: Bool
    let start: () -> Void
    @AppStorage(RaceSound.key) private var soundOn = true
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

    private var controls: some View {
        VStack(spacing: 14) {
            WoodPlank(title: loading ? "Getting Accra ready…" : "Race", subtitle: best ?? "three laps, three rivals", glyph: "play", height: 72, action: start)
                .disabled(loading).accessibilityIdentifier("race")
            WoodPlank(title: "How to play", glyph: "book") { showHelp = true }.accessibilityIdentifier("help")
            WoodPlank(title: soundOn ? "Sound is on" : "Sound is off", glyph: soundOn ? "round-sound" : "mute") { soundOn.toggle() }.accessibilityIdentifier("sound")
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
                row("drop.fill", "Drive through the water to go faster.")
                row("arrow.turn.up.right", "Keep to the inside of a bend: it is shorter.")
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
