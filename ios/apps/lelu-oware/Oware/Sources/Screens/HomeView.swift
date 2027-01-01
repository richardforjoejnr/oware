import SwiftUI
import OwareEngine
import OwareAI
import SupportKit

/// Home: dark wood, the title, one dominant Continue (or Play), then a 2×2 grid of flat wooden
/// tiles. Red · gold · green appear only as tiny inlays. Everything here vanishes once you play.
struct HomeView: View {
    @Environment(GameSession.self) private var session
    @Environment(PuzzleLibrary.self) private var library
    @Environment(JourneyProgress.self) private var progress
    @Environment(AppSettings.self) private var settings
    @Environment(OnlineHealth.self) private var health
    @Environment(TipJar.self) private var tipJar
    @Environment(OnlinePlay.self) private var online
    let startGame: () -> Void
    let openPuzzles: () -> Void
    let openHeritage: () -> Void
    let openJourney: () -> Void
    var openNearby: () -> Void = {}
    var openOnline: () -> Void = {}
    let openSettings: () -> Void

    @AppStorage("preferredDifficulty") private var preferredDifficulty: Int = Difficulty.beginner.rawValue
    @AppStorage("tutorialSeen") private var tutorialSeen = false
    @State private var showMore = false
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var showLevels = false
    @State private var showTipJar = false
    @State private var confirmLeaveSaved = false
    @Environment(\.openURL) private var openURL

    private var difficulty: Difficulty { (Difficulty(rawValue: preferredDifficulty) ?? .beginner).menuLevel }

    @State private var launchTime: (app: TimeInterval, total: TimeInterval)?

    var body: some View {
        ZStack {
            if LaunchOptions.reportLaunchTime, let launchTime {
                // Test launches only: read by LaunchTimeUITests ("app total", in seconds).
                Text(String(format: "%.3f %.3f", launchTime.app, launchTime.total))
                    .opacity(0.01)
                    .accessibilityIdentifier("launch-time")
            }
            GeometryReader { geo in
                Image("ground")
                    .resizable()
                    .scaledToFill()
                    .frame(width: geo.size.width, height: geo.size.height)
                    .clipped()
            }
            .ignoresSafeArea()
            .accessibilityHidden(true)
            .onAppear {
                LaunchClock.homeAppeared()
                launchTime = LaunchClock.reading
            }
            RadialGradient(colors: [.clear, Theme.night.opacity(0.7)], center: .center, startRadius: 120, endRadius: 620)
                .ignoresSafeArea()
                .accessibilityHidden(true)

            GeometryReader { geo in
                let landscape = geo.size.width > geo.size.height
                if !landscape {
                    portrait(geo)
                } else {
                    // Wide and short: title on the left, controls on the right.
                    ScrollView(showsIndicators: false) {
                        HStack(alignment: .center, spacing: 40) {
                            VStack(spacing: 18) {
                                titleBlock
                                Text("Oware · \(settings.variant == .namNam ? "Nam-Nam" : "Abapa") rules · a game of Ghana")
                                    .font(Theme.caption())
                                    .foregroundStyle(Theme.onPhoto)
                            }
                            .frame(width: min(geo.size.width * 0.38, 340))
                            controls
                                .frame(maxWidth: 480)
                        }
                        .padding(.horizontal, 32)
                        .padding(.vertical, 24)
                        .frame(maxWidth: .infinity)
                        .frame(minHeight: geo.size.height)
                    }
                }
            }
        }
        .animation(.easeInOut(duration: 0.25), value: showMore)
        .animation(.easeInOut(duration: 0.2), value: showLevels)
        .sheet(isPresented: $showTipJar) { OwareTipJar() }
    }

    /// Portrait: a photograph of a board on a table is pinned behind the top ~30 % of the screen,
    /// running under the status bar and fading into the dark wood. The title, the Akwaaba line and
    /// the whole menu scroll together over it, so nothing slides under an edge. Landscape keeps the
    /// side-by-side layout without the photograph.
    private func portrait(_ geo: GeometryProxy) -> some View {
        let heroHeight = geo.size.height * 0.30 + geo.safeAreaInsets.top
        return ZStack(alignment: .top) {
            Image("heroTable")
                .resizable()
                .scaledToFill()
                .frame(width: geo.size.width, height: heroHeight, alignment: .trailing)
                .clipped()
                .overlay(
                    LinearGradient(stops: [
                        .init(color: Theme.night.opacity(0.35), location: 0),
                        .init(color: .clear, location: 0.3),
                        .init(color: Theme.night.opacity(0.55), location: 0.72),
                        .init(color: Theme.night.opacity(0.0), location: 1),
                    ], startPoint: .top, endPoint: .bottom)
                )
                // Fade the photograph itself out at its bottom so it melts into the wood behind.
                .mask(LinearGradient(stops: [.init(color: .black, location: 0.7), .init(color: .clear, location: 1)],
                                     startPoint: .top, endPoint: .bottom))
                .ignoresSafeArea(edges: .top)
                .accessibilityHidden(true)
            ScrollView(showsIndicators: false) {
                VStack(spacing: 0) {
                    // Leave the upper part of the photograph clear; the title lands on its lower edge.
                    Spacer(minLength: max(0, heroHeight - geo.safeAreaInsets.top - 96))
                    titleBlock
                        .padding(.bottom, 26)
                    controls
                    Text("Oware · \(settings.variant == .namNam ? "Nam-Nam" : "Abapa") rules · a game of Ghana")
                        .font(Theme.caption())
                        .foregroundStyle(Theme.onPhoto)
                        .padding(.top, 30)
                        .padding(.bottom, 40)
                }
                .padding(.horizontal, 24)
                .frame(maxWidth: 480)
                .frame(maxWidth: .infinity)
            }
        }
    }

    /// Continue/Play, the 2×2 grid, the More rows and Support me (or Feedback) — shared by both orientations.
    private var controls: some View {
        VStack(spacing: 14) {
            rejoinCard
            primary
            grid
            if showMore {
                moreList
                    .transition(.opacity.combined(with: .move(edge: .top)))
            }
            if LaunchOptions.showsTips { supportPlank } else { feedbackPlank }
        }
    }

    /// The tip jar, always on the menu (not only in Settings). Tips are thanks and unlock nothing.
    private var supportPlank: some View {
        WoodPlank(title: "Support me",
                  subtitle: tipJar.hasTipped ? "medaase, thank you" : "a tip for the maker",
                  glyph: "star", height: 56) { showTipJar = true }
            .accessibilityIdentifier("btn-support")
            .accessibilityLabel(tipJar.hasTipped ? "Support me. Medaase, thank you" : "Support me. A tip for the maker; it unlocks nothing")
    }

    /// While tips are off (`LaunchOptions.showsTips`): a review on the App Store, in Support me's place.
    private var feedbackPlank: some View {
        WoodPlank(title: "Rate Lelu Oware", subtitle: "a review helps others find it",
                  glyph: "star", height: 56) { openURL(Links.feedback()) }
            .accessibilityIdentifier("btn-feedback")
            .accessibilityLabel("Rate Lelu Oware. A review on the App Store helps others find it")
    }

    private var titleBlock: some View {
        VStack(spacing: 10) {
            Text("Lelu Oware")
                .font(Theme.title(48))
                .foregroundStyle(Theme.bone)
                .shadow(color: Theme.night.opacity(0.8), radius: 12, y: 3)
                .accessibilityIdentifier("home-title")
            HStack(spacing: 10) {
                KenteRule()
                Text("Akwaaba · welcome")
                    .font(Theme.caption(14))
                    .tracking(1.6)
                    .foregroundStyle(Theme.onPhoto)
                    .fixedSize()
                KenteRule()
            }
        }
        .multilineTextAlignment(.center)
        // A soft shade behind the title so it stays readable over the bright parts of the photo.
        .background {
            Ellipse().fill(Theme.night.opacity(0.5)).blur(radius: 28).padding(-24)
                .accessibilityHidden(true)
        }
    }

    // MARK: - Rejoin

    /// An online game from before the app was closed (docs/ONLINE_PLAY.md §5): back to it, or
    /// leave it for good. If it cannot be rejoined, why, in its place.
    @ViewBuilder
    private var rejoinCard: some View {
        if settings.showsOnlinePlay {
            if let saved = online.saved {
                VStack(spacing: 6) {
                    WoodPlank(title: "Rejoin", subtitle: OnlinePlay.rejoinTitle(saved), glyph: "people", height: 64) {
                        online.rejoin(pace: settings.effectiveSpeed)
                    }
                    .disabled(online.rejoining == .connecting)
                    .accessibilityIdentifier("btn-rejoin")
                    if online.rejoining == .connecting {
                        HStack(spacing: 8) {
                            WaitingMark()
                            Text("Rejoining…")
                        }
                        .font(.subheadline)
                        .foregroundStyle(Theme.onPhoto)
                        .frame(minHeight: 32)
                        .accessibilityElement(children: .combine)
                        .accessibilityIdentifier("rejoin-status")
                    }
                    rejoinProblem
                    Button("Leave game") { confirmLeaveSaved = true }
                        .buttonStyle(.plain)
                        .font(.subheadline)
                        .foregroundStyle(Theme.onPhoto)
                        .frame(minWidth: 44, minHeight: 44)
                        .contentShape(Rectangle())
                        .accessibilityIdentifier("btn-leave-saved")
                }
                .confirmationDialog("Leave the game?", isPresented: $confirmLeaveSaved, titleVisibility: .visible) {
                    Button("Leave game", role: .destructive) { online.leaveSaved() }
                    Button("Keep it", role: .cancel) {}
                } message: {
                    Text("\(saved.opponentName) will see that you have left. The game can't be picked up again.")
                }
            } else if case .failed = online.rejoining {
                VStack(spacing: 4) {
                    rejoinProblem
                    Button("OK") { online.dismissRejoinProblem() }
                        .buttonStyle(.plain)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(Theme.brass)
                        .frame(minWidth: 44, minHeight: 44)
                        .contentShape(Rectangle())
                        .accessibilityIdentifier("btn-rejoin-problem-ok")
                }
            }
        }
    }

    /// Why the saved game could not be rejoined.
    @ViewBuilder
    private var rejoinProblem: some View {
        if case let .failed(message) = online.rejoining {
            Text(message)
                .font(.subheadline)
                .foregroundStyle(Theme.bone)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: false, vertical: true)
                .frame(minHeight: 32)
                .accessibilityIdentifier("rejoin-problem")
        }
    }

    // MARK: - Primary

    @ViewBuilder
    private var primary: some View {
        if session.hasResumableGame {
            WoodPlank(title: "Continue", subtitle: session.mode.title, glyph: "play", height: 64) { startGame() }
                .accessibilityIdentifier("btn-continue")
        } else {
            VStack(spacing: 8) {
                WoodPlank(title: "Play", subtitle: "against \(difficulty.displayName)", glyph: "play", height: 64) { startNewGame() }
                    .accessibilityIdentifier("btn-play-ai")
                levelChooser
            }
        }
    }

    private var levelChooser: some View {
        VStack(spacing: 6) {
            Button {
                showLevels.toggle()
            } label: {
                HStack(spacing: 6) {
                    Text("Change level")
                    Image(systemName: showLevels ? "chevron.up" : "chevron.down")
                        .font(.system(size: 10, weight: .medium))
                }
                .font(.subheadline)
                .foregroundStyle(Theme.onPhoto)
                .frame(minHeight: 32)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("btn-level")
            .accessibilityLabel("Opponent level, \(difficulty.displayName)")
            if showLevels {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 18) {
                        ForEach(Difficulty.menuLevels, id: \.rawValue) { level in
                            Button {
                                preferredDifficulty = level.rawValue
                                showLevels = false
                            } label: {
                                Text(level.displayName)
                        .lineLimit(1)
                        .fixedSize()
                                    .font(.subheadline.weight(level == difficulty ? .semibold : .regular))
                                    .foregroundStyle(level == difficulty ? Theme.brass : Theme.ivoryDim)
                                    .frame(minHeight: 32)
                            }
                            .buttonStyle(.plain)
                            .accessibilityIdentifier("level-\(level.displayName.lowercased())")
                            .accessibilityAddTraits(level == difficulty ? .isSelected : [])
                        }
                    }
                    .padding(.horizontal, 4)
                }
                .accessibilityIdentifier("level-picker")
                .transition(.opacity)
            }
        }
    }

    private func startNewGame() {
        session.newGame(.versusAI(difficulty: difficulty, personality: .balanced, humanPlays: .south), rules: settings.rules)
        startGame()
    }

    // MARK: - Grid

    private var grid: some View {
        // Two tiles a row, or one when the reader uses the largest text sizes (so words are not split).
        let columns = typeSize.isAccessibilitySize
            ? [GridItem(.flexible())]
            : [GridItem(.flexible(), spacing: 14), GridItem(.flexible(), spacing: 14)]
        return LazyVGrid(columns: columns, spacing: 14) {
            if session.hasResumableGame {
                WoodTile(title: "New game", subtitle: "against \(difficulty.displayName)", glyph: "plus") { startNewGame() }
                    .accessibilityIdentifier("btn-play-ai")
            } else {
                WoodTile(title: "Riddles", subtitle: library.dailySolved ? "today's solved" : "one a day", glyph: "riddle") { openPuzzles() }
                    .accessibilityIdentifier("btn-puzzles")
            }
            WoodTile(title: "Journey", subtitle: progress.totalStars == 0 ? "across Ghana" : "\(progress.totalStars) stars", glyph: "map") { openJourney() }
                .accessibilityIdentifier("btn-journey")
            if tutorialSeen {
                WoodTile(title: "Learn", subtitle: "the five-minute lesson", glyph: "book") {
                    session.startTutorial(step: 0, variant: settings.rules.variant)
                    startGame()
                }
                .accessibilityIdentifier("btn-learn")
            } else {
                WoodTile(title: "New here?", subtitle: "learn in five minutes", glyph: "book") {
                    tutorialSeen = true
                    session.startTutorial(step: 0, variant: settings.rules.variant)
                    startGame()
                }
                .accessibilityIdentifier("btn-learn")
            }
            WoodTile(title: showMore ? "Less" : "More", subtitle: showMore ? "" : Self.moreSubtitle(online: settings.showsOnlinePlay, nearby: Feature.showsNearbyPlay), glyph: "more") { showMore.toggle() }
                .accessibilityIdentifier("btn-more")
                .accessibilityLabel(showMore ? "Fewer options" : "More options")
        }
    }

    /// What More holds, in the order it lists them.
    static func moreSubtitle(online: Bool, nearby: Bool) -> String {
        if online { return "online, two players, rules" }
        return nearby ? "two players, nearby, rules" : "two players, riddles, rules"
    }

    private var moreList: some View {
        VStack(spacing: 8) {
            if settings.showsOnlinePlay {
                // Down or paused at the relay: greyed out, and a tap asks again instead of opening.
                WoodPlank(title: "Play online", subtitle: health.note ?? "a friend, anywhere", glyph: "people", height: 56) {
                    guard health.isDown else { return openOnline() }
                    Task { if await health.check(force: true) == .up { openOnline() } }
                }
                .opacity(health.isDown ? 0.55 : 1)
                .accessibilityIdentifier("btn-online")
                .accessibilityHint(health.isDown ? "Online play is not available just now. Double tap to check again." : "")
            }
            WoodPlank(title: "Pass & Play", subtitle: "two players, one board", glyph: "people", height: 56) {
                session.newGame(.passAndPlay, rules: settings.rules)
                startGame()
            }
            .accessibilityIdentifier("btn-pass-play")
            if Feature.showsNearbyPlay {
                WoodPlank(title: "Play nearby", subtitle: "two phones, one game", glyph: "people", height: 56) { openNearby() }
                    .accessibilityIdentifier("btn-nearby")
            }
            if session.hasResumableGame {
                WoodPlank(title: "Riddles", subtitle: library.dailySolved ? "today's solved · \(library.solvedIDs.count) of \(library.puzzles.count)" : "a new one every day", glyph: "riddle", height: 56) { openPuzzles() }
                    .accessibilityIdentifier("btn-puzzles")
            }
            WoodPlank(title: "Rules & heritage", subtitle: "how it is played", glyph: "info", height: 56) { openHeritage() }
                .accessibilityIdentifier("btn-heritage")
            WoodPlank(title: "Settings", subtitle: "sound, speed, board", glyph: "gear", height: 56) { openSettings() }
                .accessibilityIdentifier("btn-settings")
        }
    }
}

// MARK: - Wooden controls

/// Matte wood surface with a dark inset edge: the material, not a glossy button.
private struct WoodSurface: View {
    var cornerRadius: CGFloat = 16
    var body: some View {
        let shape = RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
        ZStack {
            GeometryReader { geo in
                Image("wood")
                    .resizable()
                    .scaledToFill()
                    .frame(width: geo.size.width, height: geo.size.height)
                    .clipped()
            }
            // Deep enough that the lettering keeps 4.5:1 contrast on the lightest grain.
            LinearGradient(colors: [Theme.night.opacity(0.38), Theme.night.opacity(0.58)], startPoint: .top, endPoint: .bottom)
        }
        .clipShape(shape)
        .overlay(shape.strokeBorder(Theme.night.opacity(0.7), lineWidth: 1))
        .overlay(shape.inset(by: 1).strokeBorder(Theme.bone.opacity(0.08), lineWidth: 1))
        .shadow(color: Theme.night.opacity(0.55), radius: 6, y: 3)
    }
}

/// Three tiny inlaid dots — red, gold, green — the only colour on the menu.
private struct Inlay: View {
    var body: some View {
        HStack(spacing: 4) {
            Circle().fill(Theme.kenteRed)
            Circle().fill(Theme.gold)
            Circle().fill(Theme.kenteGreen)
        }
        .frame(width: 22, height: 4)
        .opacity(0.85)
        .accessibilityHidden(true)
    }
}

/// A wide wooden control: glyph, title, subtitle, inlay at the end.
struct WoodPlank: View {
    let title: String
    var subtitle: String? = nil
    let glyph: String
    var height: CGFloat = 56
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 14) {
                Image("wood-\(glyph)")
                    .resizable()
                    .scaledToFit()
                    .frame(width: 30, height: 30)
                    .accessibilityHidden(true)
                // Title and subtitle stack when text is large, instead of being cut off.
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 14) { plankTitle; plankSubtitle }
                    VStack(alignment: .leading, spacing: 2) { plankTitle; plankSubtitle }
                }
                Spacer(minLength: 8)
                Inlay()
            }
            .padding(.horizontal, 18)
            .padding(.vertical, 8)
            .frame(minHeight: height)
            .frame(maxWidth: .infinity)
            .background(WoodSurface())
            .contentShape(Rectangle())
        }
        .buttonStyle(PressLift())
    }
}

extension WoodPlank {
    fileprivate var plankTitle: some View {
        Text(title)
            .font(Theme.sans(height >= 64 ? 22 : 18, weight: .semibold, relativeTo: height >= 64 ? .title2 : .headline))
            .foregroundStyle(Theme.bone)
            .fixedSize(horizontal: false, vertical: true)
    }
    @ViewBuilder fileprivate var plankSubtitle: some View {
        if let subtitle, !subtitle.isEmpty {
            Text(subtitle)
                .font(.footnote)
                .foregroundStyle(Theme.onPhoto)
                .fixedSize(horizontal: false, vertical: true)
        }
    }
}

/// A square-ish wooden tile for the 2×2 grid.
struct WoodTile: View {
    let title: String
    var subtitle: String = ""
    let glyph: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Image("wood-\(glyph)")
                        .resizable()
                        .scaledToFit()
                        .frame(width: 30, height: 30)
                        .accessibilityHidden(true)
                    Spacer()
                    Inlay()
                }
                Spacer(minLength: 0)
                Text(title)
                    .font(Theme.sans(18, weight: .semibold, relativeTo: .headline))
                    .foregroundStyle(Theme.bone)
                    .fixedSize(horizontal: false, vertical: true)
                if !subtitle.isEmpty {
                    Text(subtitle)
                        .font(.footnote)
                        .foregroundStyle(Theme.onPhoto)
                        .lineLimit(3)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
            .padding(16)
            .frame(maxWidth: .infinity, minHeight: 96, alignment: .leading)
            .background(WoodSurface())
            .contentShape(Rectangle())
        }
        .buttonStyle(PressLift())
    }
}

/// A pressed wooden control sinks by 2 % and darkens a touch, like wood under a finger.
private struct PressLift: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.98 : 1)
            .brightness(configuration.isPressed ? -0.06 : 0)
            .animation(.easeOut(duration: 0.12), value: configuration.isPressed)
    }
}

/// A short rule in red, gold and green either side of a caption.
struct KenteRule: View {
    var body: some View {
        Rectangle()
            .fill(LinearGradient(colors: [Theme.kenteRed, Theme.gold, Theme.kenteGreen], startPoint: .leading, endPoint: .trailing))
            .frame(height: 2)
            .frame(maxWidth: 70)
            .opacity(0.85)
    }
}
