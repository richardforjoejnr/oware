# Android: plan and designs

> **Changed 2027-01-01:** no Lelu app uses Adinkra or Kente designs any more (see "Protected designs" in
> [DESIGN_PRINCIPLES.md](DESIGN_PRINCIPLES.md)). Where this page plans or records them, that is history.

How Lelu Oware and Lelu Ludo get to Android phones, as planned. Lelu Oware's app is built
and on Google Play's test tracks; Lelu Ludo's is not started. Per-app notes: [Lelu Oware](../android/apps/lelu-oware/docs/ANDROID.md) and
[Lelu Ludo](../android/apps/lelu-ludo/docs/ANDROID.md). Planned 2026-11-15. Brought up to date on
2026-11-28, after online play was released on iOS: what changed is listed at the end of §1.

Owner decisions this plan starts from (not reopened here):

| Decision | Choice |
|---|---|
| Kind of app | A native iOS app and a native Android app. No cross-platform UI framework. |
| Sharing | As much as possible shared anyway |
| Cost | Cheap to build and to keep going; one developer |

## 1. Summary

- **Recommendation:** write the Android apps in Kotlin with Jetpack Compose, and **port the rules
  engines to Kotlin**. Keep the two engines honest with **one set of JSON test vectors** that both
  the Swift engine and the Kotlin engine must pass. The Swift apps do not change.
- **Why:** the engines are small (about 2,700 lines of Swift for both games and their computer
  players) and the rules are settled. A port is a few days of work. Every way of sharing the
  engine *code* either puts the shipped iOS app at risk (Kotlin Multiplatform) or adds young
  tooling and a bridge that one person then has to keep working (Swift on Android, Rust).
- **What is really shared:** the test vectors, the art and sounds, the colours and sizes, the
  nearby and online message format, the end-to-end tests, CI, the website and the privacy policy.
  The screens are written twice whatever we choose: that is what "native on both" means, and it is
  about three quarters of the code.
- **Nothing in the iOS apps is impossible on Android.** Five things do not carry across or behave
  differently (§3.1): Game Center (no longer wanted on iOS either), phone-to-phone play with no
  Wi-Fi network, the "founding player"
  check, Apple's serif typeface and symbols, and the Silent switch.
- **Cost:** US$25 once for Google Play. A new personal account must run a closed test with 12
  testers for 14 days before the app can be public. Friends can play before that through the
  internal testing track (§6).
- **Order:** Lelu Oware first, then Lelu Ludo. Small steps, tests first (§8). Friends can
  have a playable build after step 6, about three weeks of work in. An Android friend plays an
  iPhone friend after step 9, online.
- **Decided on 2026-11-15** (§9): the Kotlin port with shared vectors, Lelu Oware first, no nearby
  play on Android (mixed pairs wait for online play), package name `com.richardforjoe.oware`, and a
  top-level `android/` and `shared/` with CI arranged so macOS jobs start only for a change that
  touches the iOS apps.
- **Changed on 2026-11-28**, when the plan was read against the repository again:
  - Online play is released on iOS (2026-11-18), so the Android side of it is now a real step
    with an estimate (step 9), not "arrives with online play".
  - `shared/vectors/` exists and holds the wire examples; §5.1 and §5.5 follow what is there.
  - The rules vectors are specified more fully (§5.1): the whole state, the move events, and the
    computer player compared without its random slips.
  - The 14-day closed test starts at step 6, not step 10, so it runs while the app is finished.
  - CI: only the wire examples start Lelu Oware's CI now, so a rules vector change needs no Mac
    (§5.7).
  - This Mac has no Android tools yet (§6).

## 2. What exists today

Read from the repository on 2026-11-28.

| Part | Where | Size | Notes |
|---|---|---|---|
| Oware rules | `ios/packages/OwareEngine/Sources/OwareEngine` | 1,101 lines | Pure Swift, tested on Linux |
| Oware computer player and riddles | `ios/packages/OwareEngine/Sources/OwareAI` | 708 lines | Pure Swift; seeded random numbers (SplitMix64) |
| Ludo rules and computer player | `ios/packages/LudoEngine` | 873 lines | Pure Swift, tested on Linux |
| Rooms and messages | `ios/packages/MatchKit/Sources/MatchKit` | 1,321 lines | Pure Swift, tested on Linux. Room protocol version 2 and the relay's messages |
| Online transport | `ios/packages/MatchKit/Sources/MatchKitOnline` | 806 lines | A WebSocket to the relay on AWS (`URLSession`), and a relay in memory for tests |
| Finding phones nearby | `ios/packages/MatchKit/Sources/MatchKitNearby` | 303 lines | Apple's Network framework only |
| Tips, unlocks, feature switches | `ios/packages/SupportKit` | 592 lines | StoreKit 2 |
| Lelu Oware app | `ios/apps/lelu-oware/Oware/Sources` | 10,361 lines | SwiftUI; the board is a SpriteKit scene. About 3,400 lines are nearby and online play |
| Lelu Ludo app | `ios/apps/lelu-ludo/LeluLudo/Sources` | 3,731 lines | SwiftUI; the board is drawn with `Canvas` |

Things that matter for Android:

- **The engines import only Foundation.** No Apple-only framework is in the rules.
- **Engine tests are Swift code.** There are no rules data files another language could run.
  Step 1 of the plan makes them.
- **Online play is released on iOS** (2026-11-18, free): a friend joins with a 6-letter code or a
  link, through a small relay on AWS (`docs/ONLINE_PLAY.md`). The relay only passes messages;
  each phone replays every move through its own engine. It is how an Android phone will play an
  iPhone.
- **Art is all raster:** 104 PNG and 9 JPG files in the two asset catalogues; no SVG or PDF. The
  only vector art is the two Adinkra icons (Sankofa, Nyansapo), drawn as paths in
  `AdinkraIcons.swift`. 27 places use Apple's SF Symbols.
- **Sounds:** Lelu Ludo has 13 `.m4a` files made by `art/make_audio.py`. Lelu Oware has no sound
  files: `SoundPlayer.swift` builds its sounds in code.
- **Text is English, written inside the Swift views.** There is no strings file and no
  translation.
- **Colours** are Swift constants in `Theme.swift` (Oware) and `Palette.swift` (Ludo).
- **Messages between phones** are plain JSON, room protocol version 2, pinned by the examples in
  `shared/vectors/room-v2` and `shared/vectors/relay-v1` (§5.5). Position fingerprints are FNV-1a
  over a fixed text (`Fingerprint.swift`), written to be the same on every platform.
- **End-to-end tests:** Appium with WebdriverIO in TypeScript (`ios/apps/lelu-oware/e2e`) and two
  Maestro flows (`ios/apps/lelu-oware/.maestro`). Both find things by accessibility identifier.
- **CI:** pure-Swift packages are tested on Linux; app jobs run on macOS runners.
- **This Mac has no Android tools** (2026-11-28): no JDK, no Gradle, no Android Studio, no SDK.

## 3. What the iOS apps use, and Android's answer

**Same:** works the same way for the player. **Different:** can be done, but the player or the
code sees a difference. **Not carried:** has no Android counterpart; needs a replacement or is
left out.

| iOS capability | Used for | Android | Mark |
|---|---|---|---|
| SwiftUI | All screens | Jetpack Compose | Same |
| SpriteKit (`BoardScene`) | Oware board, seeds, sowing | Compose `Canvas` with the same sprites and Compose animation. No game engine needed for twelve pits. | Different (rewritten; same look) |
| SwiftUI `Canvas` | Ludo board and dice | Compose `Canvas` | Same |
| UserDefaults, saved games as JSON | Settings, saves | DataStore and a JSON file | Same |
| Haptics (`UIImpactFeedbackGenerator`) | Seed drop, pick-up, capture, game over | `HapticFeedbackConstants` / `VibrationEffect` | Different: quality depends on the phone. Cheap phones have a plain buzz, so the default may need to be gentler or off there. |
| AVAudioEngine, sounds built in code (Oware) | Seed clicks, capture, win, lose | Render the same sounds to files once and play them with `SoundPool` | Different (files instead of code; same sounds) |
| Sound files (Ludo `.m4a`) | Dice, steps, kicks | `SoundPool`; export as `.ogg` from the same script | Same |
| Sounds follow the Silent switch | Design principle | Android has no Silent switch for games. Game sounds follow the media volume. | Different: the Settings sound switch matters more; the app can also stay quiet when the ringer is on silent |
| VoiceOver labels, values, announcements | Every control; connection changes spoken | TalkBack: `contentDescription`, `stateDescription`, live regions | Same |
| Dynamic Type | Text grows with the reader's setting | `sp` units and the system font scale | Same |
| Reduce Motion | Fewer animations | "Remove animations" (animator scale 0) | Same |
| Accessibility identifiers | Tests find controls | Compose `testTag`, exposed as resource ids | Same (see §5.6) |
| New York serif and SF sans | Titles and body | Apple's fonts may not ship on Android. Bundle an open-licence serif for titles; body in the system sans. | Not carried: titles in Source Serif 4 (§9) |
| SF Symbols (27 uses) | Chevrons, small icons | Not available. Use the planned carved icons, or plain vector icons in the wood colours. | Not carried: replaced |
| Liquid Glass / system button styles | Floating chips | Android has no such style. Draw the chips ourselves (dark translucent wood). | Different |
| Game Center (`GameKit`): 3 leaderboards, 6 achievements, player name | Scores; default nearby name | **No Android version.** Google's Play Games Services has leaderboards and achievements, but it is a separate system and Google ended its iOS support in 2017. Scores and achievements cannot be shared between iPhone and Android players. | Not carried, and not missed: the owner no longer wants Game Center on iOS either (§3.1) |
| StoreKit 2 tips (`TipJar`), off today | Support me | Play Billing, consumable products | Different: a second set of products, prices and tax forms. Leave off at first, as on iOS today. |
| StoreKit `Unlock` (one-time purchase) | Paid features later | Play Billing one-time product | Different: a purchase on one store does not unlock the other. Sharing it needs an account system, which the apps do not have. |
| `AppTransaction.originalAppVersion` (`FoundingPlayer`) | Who installed before something became paid | **No counterpart.** Play does not tell an app which version a person first installed. | Not carried (§3.1) |
| App Store review link (Rate Lelu Oware) | Home | Play in-app review, or a link to the Play listing | Same |
| Network framework + Bonjour + Apple's phone-to-phone Wi-Fi | Nearby play | `NsdManager` (Bonjour-compatible) on a shared Wi-Fi network. Apple's phone-to-phone Wi-Fi is Apple-only. | Different (§3.2) |
| Local Network permission prompt | Nearby play | No prompt when targeting Android 16. A new "local network" permission is enforced for apps targeting Android 17. | Different |
| `NWPathMonitor` (is Wi-Fi on?) | Nearby play checks | `ConnectivityManager` | Same |
| Local notifications (`RiddleReminder`) | Optional morning riddle note | Notification permission (Android 13+) and a scheduled job | Different: must be scheduled again after the phone restarts; some makers' battery savers delay it |
| TelemetryDeck | Anonymous usage counts | TelemetryDeck has a Kotlin SDK | Same |
| Open web links (newsletter, privacy) | Settings | Custom Tabs or the browser | Same |
| Privacy manifest, App Privacy label | App Store | Data safety form in Play Console | Different (a form, not a file) |
| Launch arguments (`--reset-state`, `--fast-animations`) | Tests | Intent extras, read by one `LaunchOptions` class | Same |
| iPad layouts, landscape | Both apps | Tablets and foldables. Android 16 ignores a fixed orientation on large screens, but apps marked as games are exempt. | Different: more screen shapes to check |
| Widgets, Live Activities, iCloud, Sign in with Apple, push notifications | Not used | n/a | n/a |

### 3.1 What does not carry across

1. **Game Center.** There is nothing to connect it to on Android. Choices: no leaderboards on
   Android (decided: the owner no longer wants Game Center on iOS either, 2026-11-15); or Play Games
   Services later, as a separate Android-only board; or, much later, our own leaderboard on the
   online backend that both platforms share. The nearby "default name" falls back to *Oware
   Player*, which is already the second choice on iOS.
2. **Phone-to-phone play with no Wi-Fi network.** See §3.2.
3. **Founding players.** `FoundingPlayer` depends on a StoreKit fact that Play does not have.
   Android can only remember the first version it ran on that phone, which is lost when the app is
   removed. If a feature becomes paid later, founding players on Android need a different rule (for
   example a date, or none).
4. **Purchases do not cross stores.** A tip or unlock bought on iPhone is not known on Android.
   With "host pays" for online play this matters little: whoever hosts needs the unlock on their
   own phone.
5. **Apple's typefaces and symbols.** Replaced, not shared (§7.1).
6. **The Silent switch.** Android games follow the media volume.

### 3.2 Nearby play between iPhone and Android

Today (`MatchKitNearby`): the host advertises the Bonjour service `_leluoware._tcp` and guests
browse for it, with `includePeerToPeer` on. Messages are length-prefixed JSON over TCP.

| Pair | No router, no hotspot | Same Wi-Fi network, or one phone's hotspot |
|---|---|---|
| iPhone and iPhone | Works today (Apple's phone-to-phone Wi-Fi, AWDL) | Works today |
| Android and Android | Not in the first version. Possible later with Wi-Fi Aware or Wi-Fi Direct. | Should work: `NsdManager` and TCP |
| iPhone and Android | **Does not work.** AWDL is Apple's own and Android phones cannot join it. | **Should work**: Bonjour is a standard (mDNS/DNS-SD) and `NsdManager` speaks it. The iPhone side needs no change if the Android app speaks the same messages. |

- "Should work" is **unverified**: it follows from the standards and the documentation, and step 9
  starts with a spike on a real iPhone and a real Android phone before anything is built.
- MultipeerConnectivity would not help: it is Apple-only, and the repo already chose Network
  framework over it (MULTIPLAYER.md §1).
- **Wi-Fi Aware** is the standard both sides now have (Android 8 and later on phones with the
  hardware; iOS 26 on iPhone 12 and later). In principle it gives iPhone-to-Android with no
  router. Developers on Apple's forums report that pairing an iPhone with an Android phone did not
  complete in 2025 and I found no report of it working. Treat it as a later experiment, not a plan.
- What the player is told on Android: *Join the same Wi-Fi, or turn on one phone's hotspot and
  join it from the other.* The hotspot needs no internet and no data.
- **The certain route for mixed pairs is online play,** and it now exists: released on iOS on
  2026-11-18, through a relay on AWS that only passes messages (`docs/ONLINE_PLAY.md`). The
  Android side is step 9.

**The wire format is pinned.** When this plan was first written the JSON was whatever Swift's
automatic `Codable` produced, and nothing tested its shape. Online play replaced it with room
protocol version 2, plain JSON with an example file for every message (§5.5). The Swift apps and
the relay are tested against those files, and the Kotlin side will be too.

## 4. How to share while both screens stay native

Weighed for one developer, with a shipped iOS app.

| | (a) Kotlin Multiplatform | (b) Swift engine on Android | (c) Kotlin port + shared vectors | (d) C or Rust core |
|---|---|---|---|---|
| What it is | Move the engines to Kotlin; iOS uses them as a framework | Keep the Swift engines; build them for Android with the Swift SDK; call them from Kotlin through JNI | Write the engines again in Kotlin; both must pass the same JSON vectors | Write the engines a third time in C or Rust; bridge to both |
| Engine code written | Once (Kotlin) | Once (Swift, as now) | Twice | Once (new language) |
| Risk to the shipped iOS app | **High.** The tested Swift engine is replaced. Kotlin types reach Swift through an Objective-C bridge (Swift export is Alpha), so `GameState` stops being a Swift value type, which the SwiftUI screens and saves rely on. Xcode builds then need Gradle and a JDK. | None | None | **High.** Same replacement as (a), in a language new to the repo |
| Work for one person | Large: rewrite, then rework every iOS call site and the Linux Swift tests | Medium: no rewrite, but a JNI bridge for every type that crosses, and a Swift toolchain in the Android build | Small to medium: about 2,700 lines to port, plus the vectors | Largest |
| Tooling | Mature on Android; iOS side workable but adds a second build system | Official since Swift 6.3 (March 2026), eight months old. The Java bridge (swift-java) is before 1.0. | Plain Kotlin and Gradle: the most ordinary Android project there is | Mature, but two bridges to keep up |
| App size | Small | Adds the Swift runtime and Foundation to the app: reports range from about 18 MB to far more if Foundation's language data is pulled in. No official figure. | Smallest | Small |
| Finding bugs | Good on Android; awkward from Xcode | Hard across the bridge: two debuggers, crashes in native code | Best: each engine in its own language and tools | Hard on both |
| Google Play rules for native code | n/a | Native libraries must support 16 KB memory pages; one more thing to check each release | n/a (Kotlin-only apps already comply) | Same as (b) |
| Online play (a server that checks moves) | Kotlin on the server | Swift on the server (the engines already pass on Linux) | Either engine can run on the server; the vectors also check a server | Rust or C on the server |
| What it really shares | Rules, computer player, match format, rooms | The same, plus nothing to keep in step | Rules *behaviour*, proven by tests; code is doubled | The same as (a) |

### Recommendation: (c), a Kotlin port kept honest by shared test vectors

1. **It cannot hurt the iOS app.** Lelu Oware is going through App Review and Lelu Ludo is releasing. Options
   (a) and (d) replace the engine under a shipped app to make a second platform easier. That is the
   wrong trade.
2. **The shared part is small.** Both engines, both computer players and the room logic are about
   3,300 lines. The two apps' screens are about 11,400 lines, and they are written again under
   every option. Option (b) saves a few days of porting and then costs a bridge, a second
   toolchain, a bigger download and harder debugging for as long as the apps live.
3. **The rules are settled.** Oware and Ludo are old games. Rule changes here have been additions
   (Nam-Nam, Ghana Classic kicks), each of which would be: add vectors, change Swift, change
   Kotlin, both green. That is a known, bounded cost.
4. **The vectors are worth having anyway.** They are the one description of the rules that is not
   tied to a language. The online server can be checked against them too, in whatever it is
   written in.
5. **It is the cheapest to run.** Kotlin engine tests run on a Linux runner in seconds. No Swift
   toolchain in the Android build, no native code checks on Play.

**What we give up, plainly:** two copies of the rules. A rule change is done twice, and a bug
missed by the vectors could exist in one engine only. The guard is the vectors plus the
"independent reference" tests the repo already has (random games played by both engines must end
in the same fingerprint).

**The option to look at again: (b).** If the Swift SDK for Android matures (a 1.0 bridge, a
published size, a year of other people's apps), the Kotlin engine could be swapped for the Swift
one behind the same Kotlin interface, and the vectors would prove the swap. Nothing in this plan
blocks that. I do not recommend starting there: the developer would be an early adopter on the
platform they know least.

**Not recommended: (a) and (d),** for the risk to the shipped app.

### What is kept apart, and what is not

Asked by the owner on 2026-11-28: is it best to keep the code for both apps completely separate?

**Between iPhone and Android: yes for the code, no for everything else.** No Swift file is used
by the Android app and no Kotlin file by the iOS app. That is what keeps the released iOS app
safe and lets each side use its own ordinary tools. What stops two separate copies drifting
apart is that both are held to the same files: the rules vectors, the wire examples, the
colours and sizes, the art and sounds, the riddles, the identifiers the end-to-end tests use,
and the same names for types and functions so a change can be read across (§5, §7.3).
"Completely separate" would mean dropping those too, and then the two apps would slowly become
two different games.

**Between Lelu Oware and Lelu Ludo on Android: no.** They are two apps in one Gradle build that
share `match-kit`, `akan-kit` and later `support-kit`, exactly as the two iOS apps share
`MatchKit` and `SupportKit` today. Only each game's engine and screens are its own.

**One repository for all of it.** A second repository for Android would put the vectors, tokens
and art in two places, or need a third repository for them. The cost of one repository was
macOS jobs starting for Android changes, and the path filters deal with that (§5.7).

## 5. What is shared whatever the engine

### 5.1 Rules test vectors (new, `shared/vectors/oware/`)

`shared/vectors/` already exists: online play put the wire examples there (`room-v2/`,
`relay-v1/`, §5.5), with a README per folder, a `Vectors` helper in the MatchKit tests that finds
the files, and the rule that an example is never edited to make a test pass. The rules vectors
join them and follow the same habits.

JSON files written by the Swift engine (a new `oware vectors` command in the existing `OwareCLI`,
and the same for Ludo), committed, and read by tests on both sides.

| File | Holds | Proves |
|---|---|---|
| `oware/positions.json` | Named cases. Each has the rules, the **whole state** (below), the legal houses, and for each legal house the events of the move and the whole state after it, with its fingerprint | Sowing, capture, feeding, grand slam, repetition, Nam-Nam relay, rounds and territory |
| `oware/games.json` | Whole games: rules, who starts, the houses played, the fingerprint after every move, the final state. 132 games: 60 Abapa, 24 Nam-Nam and 12 for each of four other rule sets | Replay |
| `oware/matches.json` | `OwareMatch` JSON, good and bad (illegal move, newer format, wrong turn, a move for another turn), with what must happen | The match format and its refusals |
| `oware/ai.json` | Position, weights, a fixed depth, and the house and score the search gives. Also the first numbers `SeededGenerator` gives for a few seeds | The computer players agree |
| `ludo/…` | The same shapes for Ludo: rolls, legal moves, kicks, walls, three sixes | Ludo rules |

What step 1 must get right (found reading the engine on 2026-11-28):

- **A position is the whole state, not only the board.** The result of a move also depends on
  `territory`, `round`, `roundHistory` and `positionCounts` (how often each position has been
  seen, which is what ends a game by repetition). The fingerprint does not cover
  `positionCounts`, so the state after a move is compared field by field as well as by
  fingerprint.
- **The events are part of the answer.** `MoveEvent` (pick up, sow, skip, relay, capture, grand
  slam forfeited, sweep, round over, game over) is what the board animates from, so the Kotlin
  engine must give the same list in the same order.
- **The writer has its own JSON shape**, written out field by field. It does not reuse Swift's
  automatic `Codable` shape (`_0`, numbers for players), which is awkward to read from Kotlin and
  would tie the vectors to the saved-game format.
- **The computer player is compared without its slips.** `ai.json` uses
  `AIPlayer.analyse(_:depth:timeBudget: nil)`: a fixed depth and no clock, so the answer depends
  only on the position. A level's slips (`blunderRate`) are not compared: they use Swift's own
  `Double.random` and `randomElement`, whose workings Swift does not promise to keep, and nothing
  needs the two platforms to slip on the same move. Strength on a real phone is checked by the
  balance tests each platform already runs.
- **Compared as JSON values, not as bytes.** The Swift test is: *what the engine writes today,
  read back as JSON, equals the committed file read as JSON*. Swift's JSON text is not the same
  byte for byte on macOS and in the Linux container; `RoomVectorTests` already compares this way.
- **The writer builds with Swift 6.0 on Linux**, because that is where the engine's tests run.
- **132 games, not thousands.** With a fingerprint after every move the file is 1.2 MB as built:
  a Nam-Nam game runs to about 600 moves, so there are 24 of those.
- **Step 1 is built** (PR #123, 2026-11-28). `shared/vectors/oware/README.md` is now the
  authority on the shapes; the sketch below is close but not exact (events are flat, with a
  `type`).

One entry of `positions.json`, to show the shape (a sketch: step 1 settles the field names; `after`
is cut to one house and its lists are shortened here):

```json
{
  "name": "abapa: capture three, then the two behind it",
  "rules": { "variant": "abapa", "grandSlam": "forfeitCapture", "mustFeed": true,
             "winningSeeds": 25, "repetitionLimit": 3, "maxRounds": 20 },
  "state": { "houses": [1,0,0,0,0,2, 1,2,0,0,4,0], "stores": [20,18], "toMove": "south",
             "moveNumber": 21, "territory": "AAAAAABBBBBB", "round": 1, "roundHistory": [],
             "positionCounts": { "1,0,0,0,0,2,1,2,0,0,4,0|A": 1 }, "outcome": null },
  "legalHouses": [0, 5],
  "after": {
    "5": { "events": [ { "pickUp": { "house": 5, "seeds": 2 } }, { "sow": { "house": 6, "count": 2 } }, "…" ],
           "state": { "houses": [1,0,0,0,0,0, 0,0,0,0,4,0], "stores": [25,18], "toMove": "north", "…": "…" },
           "fingerprint": "…" }
  }
}
```

The Swift tests keep everything they have and gain one: *the engine still gives what these files
say*. The Kotlin tests read the same files.

Two things the Kotlin port must copy exactly, both caught by `ai.json` if they are missed:

- The search orders moves with a sort and takes the first of equal scores. The Kotlin sort must
  keep equal moves in their original order (Kotlin's `sortedBy` does).
- Swift's `Int` is 64 bits and Kotlin's is 32. Scores fit in 32. The table key (`PositionKey`) and
  the random numbers (`SeededGenerator`, and the seed mixed with the move number) need `Long` or
  `ULong`.

### 5.2 Art and sounds

- **Source stays where it is** (`ios/apps/*/art`, the asset catalogues). A script,
  `scripts/export-android-assets.py`, copies each image set into the Android app as WebP or PNG.
- Textures and sprites (wood, pits, seeds, plaques, the Journey map) go in `drawable-nodpi` at
  their largest size and are scaled when drawn, as SpriteKit does today. Small fixed-size pieces
  get the density folders (`mdpi` to `xxxhdpi`) from the 1x/2x/3x files.
- The Adinkra icons are redrawn as Compose paths from the same numbers in `AdinkraIcons.swift`
  (they are a few curves each). The meanings and sources in `CULTURE_SOURCES.md` apply unchanged.
- App icon: Android needs an adaptive icon (a foreground and a background layer, and a
  one-colour version for themed icons). Made from the existing icon art; the owner approves it.
- Ludo sounds: `make_audio.py` gains an `.ogg` export. Oware sounds: a small macOS-only tool
  renders the buffers `SoundPlayer.swift` builds into files, so both phones play the same clicks.
  When recorded sounds replace them, both platforms take the same files.

### 5.3 Colours, type and spacing (`shared/tokens/tokens.json`)

One file with the palette (bark, barkLight, bone, brass, olive, the Kente three, and the working
colours in `Theme.swift` such as night, ember, wood, ivory, gold), type sizes, corner radii,
minimum control sizes and motion timings (120–160 ms per sow step). A script writes
`Tokens.kt` from it. On iOS, to avoid touching shipped code, the first step is only a test that
`Theme.swift` and `Palette.swift` match the file. Generating the Swift from it can come later.

### 5.4 Words

There is nothing to share yet: the English text lives inside the Swift views. Android will use
`strings.xml` from the start (it is the normal way and costs nothing). When translation is wanted,
moving iOS to a String Catalog and filling both from one sheet is a separate piece of work. Until
then the end-to-end tests check the few phrases that matter (`A to move`) on both.

Shared *content* that is data, not prose, can move to JSON as it is ported: the riddles already
are (`puzzles.json`, `puzzles-namnam.json`), and the Journey chapters and lesson steps could
follow. Not required for the first version.

### 5.5 The message format

Built and pinned since this plan was first written (online play, PR #114):

- **Room protocol, version 2** (`shared/vectors/room-v2/`): what the phones in one game send each
  other. `Envelope`, `RoomMessage` (hello, welcome, refused, intent, snapshot, ping, bye, player),
  and inside them `OwareMatch` and `OwareIntent`. A phone refuses every version but its own.
- **Relay protocol, version 1** (`shared/vectors/relay-v1/`): what a phone and the relay on AWS
  send each other (register, create, join, rejoin, data, invite, leave, ping, and the relay's
  answers).
- Position fingerprints (`Fingerprint.swift`), compared by both phones at Ready and after a
  reconnect.

Swift reads and writes every example (`RoomVectorTests`, `RelayMessageTests`), and so does the
relay. The Kotlin `match-kit` (step 9) gets the same two tests against the same files. The 4-byte
frame (`Framer`) is used only by nearby play, which Android does not have.

### 5.6 End-to-end tests

- **Appium (TypeScript):** the specs stay as they are. `wdio.conf.ts` gains an Android capability
  set (the UiAutomator2 driver, an emulator, the APK). `helpers/board.ts` is the only place that
  knows how a control is found: on iOS `~house-A1` (accessibility id), on Android the resource id
  that Compose makes from the same `testTag`. Reading a value ("4 seeds") also differs by
  platform and is likewise one helper. Launch arguments become intent extras.
- **Maestro:** the flows already use `id:`. They need the app id as a variable and the same ids
  on Android. Maestro's launch arguments should arrive on Android as intent extras (*from
  memory, not checked today*).
- **Rule:** the Android app uses the **same identifiers** as iOS (`home-title`, `btn-play-ai`,
  `house-A1`, `turn-indicator`, …). The list in `helpers/board.ts` is the contract.
- Android UI tests run on a Linux runner with an emulator, which is about a tenth of the price of
  the macOS runner the iOS ones need.

### 5.7 CI, website, privacy

- **CI:** macOS minutes cost about ten times Linux minutes, so the rule (owner, 2026-11-15) is:
  **a macOS job starts only when the change touches something the iOS apps are built from.** The
  existing workflows already filter by path (`ios/apps/lelu-oware/**`, `ios/packages/...`), so a change
  under `android/` starts none of them today. What the Android work adds:

  | Change under | Starts | Runner |
  |---|---|---|
  | `android/**` | `android-ci.yml`: engine tests, lint, unit tests, build, emulator tests | Linux |
  | `shared/vectors/oware/**`, `shared/vectors/ludo/**` | `shared-vectors.yml`: the Swift engine tests (in the `swift` container, as `reusable-swift-package.yml` already does) and the Kotlin engine tests, against the same files | Linux |
  | `shared/vectors/room-v2/**`, `shared/vectors/relay-v1/**` | Lelu Oware's CI as today (the iOS app has a test that reads them), and from step 9 `android-ci.yml` for the Kotlin `match-kit` | Linux + macOS |
  | `shared/tokens/**` | `android-ci.yml`, and the iOS app job, because the iOS `Theme` test reads the file. This is the one shared change that reaches both apps. | Linux + macOS |
  | `ios/apps/lelu-oware/**`, `ios/packages/**` | The iOS workflows, as today. `android-ci.yml` does not start. | as today |

  The iOS workflows do **not** list the rules vectors in their path filters: that test lives in
  the engine package, which runs on Linux, so a rules vector change never needs a Mac. `ci.yml`
  had listed all of `shared/vectors/**` since online play added the wire examples; on 2026-11-28
  it was narrowed to the two wire folders, which the iOS app's own tests do read. Only the app
  job gains `shared/tokens/**`. A docs-only change (`ios/apps/*/docs/**`) still starts the
  macOS jobs today because it sits under `ios/apps/lelu-oware/**`; step 2 narrows that filter at the
  same time, so a plan like this one costs no macOS minutes.

  PR titles, release tags (`android-oware-vX.Y.Z`) and What's new follow the existing scripts.
- **Website:** the same support and What's new pages. The privacy policy gains a short Android
  section (same data: anonymous usage counts through TelemetryDeck, nothing else). Play requires a
  privacy policy link; `leluoware.com/lelu-oware/privacy` serves.

## 6. Android practicalities and costs

| Item | Detail | Cost |
|---|---|---|
| Google Play developer account | One-off registration. Identity check (ID document). One account covers both apps. | **US$25 once** |
| Closed test before going public | For personal accounts created after 13 November 2023: at least **12 testers opted in for 14 days in a row**, then apply for production access (Google says review usually takes 7 days or less). **Start it at step 6**, with the first build for friends, so the 14 days pass while steps 7–9 are built. | Time: about three weeks, running alongside the work; 12 willing people |
| Internal testing | Not subject to that rule. Up to 100 testers by email address, builds available within minutes. **This is how friends play first.** | Free |
| Sideloaded APK | Also possible: CI attaches an APK to each build and friends install it by hand. Good as a stopgap before the Play account exists. Google is bringing in developer verification for installs outside Play (enforced in Brazil, Indonesia, Singapore and Thailand from 30 September 2026, everywhere in 2027), so do not rely on it long term; a Play account covers the verification. | Free |
| Android Studio, emulator, JDK | On the existing Mac. **None is installed yet** (2026-11-28). Steps 1–3 need only a JDK (17 or newer; the Gradle wrapper fetches the rest). Step 4 onwards needs Android Studio, which brings the SDK and the emulator. | Free |
| A real Android phone | Needed for haptics and sound latency. The owner has none yet (2026-11-15). Steps 1–5 need only the emulator; friends' phones cover step 6; buy or borrow one before step 7. A mid-range phone a few years old is the right test device, not a flagship. | About £100–150 used |
| CI minutes | Linux about US$0.006 a minute against about US$0.062 for macOS (third-party figures, 2026). All Android jobs are Linux. | Small |
| Play's cut of tips, later | Depends on the buyer's country; Google changed its fees in 2026. Read the current table before turning tips on. | Later |
| Yearly fee | None (Apple's is US$99 a year) | 0 |

Choices to make in the project:

- **Target SDK 36** (Android 16): required by Play for new apps since 31 August 2026.
- **Minimum SDK 26** (Android 8.0), recommended. It covers nearly every phone in use (versions
  below 8 are a few percent together), gives adaptive icons and Wi-Fi Aware without special cases,
  and drops the oldest phones where sound and animation are hardest to get right. Going down to 23
  is possible if friends' phones need it. *Exact share for API 26 not verified.*
- **Kotlin and Compose only; no native code.** Then the 16 KB page rule needs nothing from us.
- **Marked as a game** (`appCategory="game"`), so Android 16 respects the orientation each screen
  asks for on tablets.
- **Edge to edge is compulsory** for apps targeting Android 16, and the back gesture's preview
  animation is on by default: both are designed for in §7.
- **Many screen shapes.** Check a small phone (360 dp wide), a tall phone, a foldable open, and a
  tablet. The Oware board layout is already computed from the space it is given
  (`BoardLayout.swift`), which ports directly.
- **Signing:** Play App Signing holds the real key. We keep an upload key in GitHub secrets, as
  `PIPELINE.md` does for Apple. If the upload key is lost Google can reset it.
- **Releases:** fastlane is already in the repo (`Gemfile`); its `supply` action uploads to Play
  tracks, so the Android lanes look like the iOS ones.
- **Data safety form:** the same answers as the App Privacy label (anonymous analytics, no data
  linked to the person, nothing sold).
- **Nearby play permissions:** none to ask for when targeting Android 16; a "local network"
  permission must be requested when the target moves to Android 17.
- **Tips later:** Play Billing (Google now requires library version 8 or newer). Needs a payments
  profile and tax details in Play Console: the same kind of paperwork as Apple's Paid Apps
  agreement. Leave off until the iOS tips are on.

## 7. Designs

### 7.1 What is shared and what is per platform

```mermaid
flowchart TB
    subgraph shared["Shared (one copy, in the repo)"]
        V["Test vectors<br/>shared/vectors"]
        T["Colours, type, spacing<br/>shared/tokens"]
        A["Art and sounds<br/>ios/apps/*/art, asset catalogues"]
        P["Message format<br/>MULTIPLAYER.md + vectors"]
        E["End-to-end tests<br/>Appium specs, Maestro flows"]
        W["Website, privacy, What's new"]
    end
    subgraph ios["iOS (unchanged)"]
        SE["OwareEngine / LudoEngine<br/>Swift"]
        SM["MatchKit<br/>Swift"]
        SU["SwiftUI screens, SpriteKit board"]
        SP["StoreKit, Game Center, Network framework"]
    end
    subgraph android["Android (new)"]
        KE["oware-engine / ludo-engine<br/>Kotlin"]
        KM["match-kit<br/>Kotlin"]
        KU["Compose screens, Canvas board"]
        KP["Play Billing later, WebSocket to the relay"]
    end
    V --> SE
    V --> KE
    P --> SM
    P --> KM
    T --> SU
    T --> KU
    A --> SU
    A --> KU
    E --> SU
    E --> KU
    SE --> SU
    KE --> KU
    SM --> SU
    KM --> KU
```

The layers inside the Android app mirror MULTIPLAYER.md §2, so the two apps can be read side by
side:

```
 Screens        Home / Game / Journey / Riddles / Heritage / Settings / Nearby     Compose
 Session        GameSession: seats, computer turns, saves, a "remote" seat         Kotlin, tested without a phone
 Match          OwareMatch: rules + moves, replayed by the engine                  oware-engine (pure Kotlin)
 Room           match-kit Room: seats, host checks, snapshots, rejoin              match-kit (pure Kotlin)
 Transport      MatchTransport
                ├── OnlineTransport    a WebSocket to the relay on AWS             step 9
                └── LoopbackTransport  in memory, for tests and the demo           pure Kotlin
```

### 7.2 Nearby play across platforms

```mermaid
sequenceDiagram
    participant I as iPhone (host)<br/>NWListener
    participant N as Same Wi-Fi or hotspot<br/>mDNS / DNS-SD
    participant A as Android (guest)<br/>NsdManager
    I->>N: advertise _leluoware._tcp "Kofi's game" (rules in TXT record)
    A->>N: browse _leluoware._tcp
    N-->>A: Kofi's game, address and port
    A->>I: TCP connect
    A->>I: frame{ envelope v1: hello(name: "Ama") }
    I-->>A: frame{ welcome(seat 1, token, names, snapshot: OwareMatch) }
    A->>I: frame{ ready, with the fingerprint of the opening }
    I-->>A: frame{ snapshot } after each legal move
    Note over I,A: Each side replays the snapshot through its own engine.<br/>Fingerprints must match, whichever language computed them.
```

### 7.3 Where things live

```
android/                          one Gradle build, opened as one project in Android Studio
  settings.gradle.kts
  gradle/libs.versions.toml       every version in one file
  engines/oware-engine/           pure Kotlin: rules, computer player, OwareMatch, fingerprint
  engines/ludo-engine/            pure Kotlin
  kits/match-kit/                 pure Kotlin: Envelope, Room, relay messages, OnlineTransport (step 9)
  kits/akan-kit/                  Compose: tokens, wood surfaces, chips, Adinkra icons
  kits/support-kit/               later: tips, feature switches
  apps/lelu-oware/                the app (applicationId com.richardforjoe.oware)
  apps/lelu-ludo/
  fastlane/                       Play lanes
shared/
  vectors/oware/  vectors/ludo/  vectors/matchkit/
  tokens/tokens.json
ios/apps/lelu-oware/               the iOS app, its art, its e2e tests, its docs
ios/apps/lelu-ludo/
ios/packages/                     Swift packages
scripts/export-android-assets.py  asset catalogues → android/apps/*/src/main/res
.github/workflows/android-ci.yml       Linux only
.github/workflows/shared-vectors.yml   Linux only: Swift and Kotlin engines against shared/vectors
```

Why a top-level `android/` and not `ios/apps/lelu-oware/android/`: MONOREPO.md says one folder per
app, but the iOS workflows are filtered on `ios/apps/lelu-oware/**`. Android files inside that folder
would start the macOS jobs on every Android change, at ten times the price (the CI rule is in
§5.7). One Gradle build is
also what Android Studio expects. Android docs are in
`android/apps/<app>/docs`; game and design docs stay in `ios/apps/<app>/docs`. The Kotlin modules
mirror the Swift packages one for one, with the same type and function names, so a change can be
read across.

### 7.4 Screens on Android

What stays exactly as DESIGN_PRINCIPLES.md says: the object is the screen; dark wood, bone text,
one brass accent, one olive; Adinkra only where it has meaning (Sankofa for Undo, Nyansapo for
Hint; Gye Nyame only on the heritage screen); Kente as a thin stripe; no timers, streaks, pop-ups
or paywalls; 120–160 ms per sow step with a small lift.

What Android asks for, and how the apps answer:

| Android convention | What we do |
|---|---|
| **Back gesture** (swipe from either edge) | It always does what the on-screen back or Home chip does. Home → leaves the app. Journey, Riddles, Heritage, Nearby → Home. Settings and sheets → close. In a game → Home, and the game is saved, as on iOS. In a nearby game it asks first (*Leave game?*), because leaving ends it for the other player. The preview animation is the system's. |
| **System bars, edge to edge** | The wood runs under the status and navigation bars. On the game screen the status bar is hidden, as on iOS (`UIStatusBarHidden`), and swiping shows it briefly. Controls keep clear of the gesture area at the bottom and of camera cut-outs. |
| **Side edges belong to the back gesture** | Nothing draggable within about 24 dp of the left and right edges. In landscape the end troughs of the Oware board sit there: they are not tappable, so this is safe, but houses A1 and A6 must stay clear. |
| **Material** | Used where it is invisible or expected: bottom sheets' behaviour, switches' and sliders' behaviour, ripple replaced by the "2–3 % lift and warmer light" press. Not used for looks: no Material colours from the wallpaper, no floating action button, no top app bar, no navigation bar, no elevation shadows. One fixed dark theme. |
| **Touch targets** | 48 dp minimum (iOS: 44 pt). Menu tiles 56–64 dp, as now. |
| **Type** | Titles in **Source Serif 4**, bundled with the app (§9); body and controls in the system sans. Sizes in `sp` so they follow the reader's setting; never below 13 sp; bone on wood at 4.5:1 or better. Android can scale text to 200 %, so each screen is checked at the largest size, as the iOS ones are. |
| **Icons** | The carved icons from `art/nearby` and the two Adinkra paths. Where iOS uses an SF Symbol (a chevron, a close mark), a plain line icon in bone. |
| **Haptics** | The same four moments (seed drop, pick-up, capture, game over), with the lightest effect the phone offers. A phone that can only buzz gets none for seed drops. Settings ▸ Sound and touch as on iOS. |
| **Sound** | Follows the media volume. First launch does not blare: the first sound is a seed click at modest level. |
| **Launch** | Android's own splash shows the icon on the launch colour for a moment, then the carved-map splash as on iOS (1.2–1.8 s at most). |
| **Tablets, foldables, split screen** | The board scales to the space it is given. Menus keep a centred column no wider than a phone. Split screen is allowed and the board simply gets smaller. |
| **Notifications** | Only the optional riddle note, asked for at the same moment as on iOS (after two daily riddles, or from Settings). Never at first launch. |

Screen by screen, Lelu Oware:

| Screen (iOS file) | On Android |
|---|---|
| Splash (`SplashView`) | Same art and timing, after the system splash. |
| Home (`HomeView`) | Same: title, one dominant Continue or Play, the 2×2 matte wooden tiles, More. Back leaves the app. |
| Game (`GameView`, `BoardScene`) | Same structure: opponent strip, board at about 78 % of the height, player strip. Board drawn on a Compose `Canvas` from the same sprites, laid out by a port of `BoardLayout`. Undo (Sankofa) and Hint (Nyansapo) as floating chips. Side strips and owner rings (#82) kept. |
| Journey (`JourneyView`) | Same map and medallions. Scrolls vertically. |
| Riddles (`PuzzlesView`, `RiddleCard`) | Same. The riddle text opens as a bottom sheet. |
| Heritage (`HeritageView`) | Same. The one place Gye Nyame may appear. |
| Settings (`SettingsView`) | A sheet over Home, as on iOS, not a separate Material settings screen. No Game Center row. |
| Nearby (`NearbyView`) | The redesigned screens (NEARBY_PLAY_REDESIGN.md) as they are, with the help text changed to say *same Wi-Fi or hotspot*. Not planned for Android (§9). |
| Play online (`NearbyView` with `kind == .online`, `NearbyLobby`, `OnlineNetwork`) | Step 9. The same lobby: start a game and share the code or link, or enter a code; Ready; the Rejoin card on Home. No *Games nearby* list. Being asked to play again waits for step 9c. |
| Support me (`OwareTipJar`) | Hidden until tips are on; *Rate Lelu Oware* opens the Play listing. |

Lelu Ludo is covered in its own note; the board and dice are already drawn in code, which ports
more directly than Oware's sprites.

## 8. Order of work

Lelu Oware first: its design is finished and reviewed, it is the app friends know, and it is where
nearby play already exists. Lelu Ludo follows and reuses everything except its own engine and
screens.

Each step is one PR with a Conventional Commit title. Tests are written, and fail, before the
code, as in NEARBY_PLAY.md. Effort is working days for one developer with this way of working;
treat the numbers as rough.

| # | PR | What | Tests first | Days |
|---|---|---|---|---|
| 0 | `docs: plan for native Android apps` | This document | n/a | done |
| 1 | `test(engine): rules vectors any language can run` | `oware vectors` writes `shared/vectors/oware/*.json`; a Swift test fails if the engine and the files differ. `shared-vectors.yml` runs it on Linux. No app change. | The vectors are the tests | 1–2 |
| 2 | `feat(android): Oware rules in Kotlin` | `android/` Gradle build, `engines/oware-engine`, `android-ci.yml` on Linux; the Kotlin job joins `shared-vectors.yml`; iOS path filters narrowed as in §5.7 | Kotlin tests read the vectors and fail until the port is right; random games must match fingerprints | 2–3 |
| 3 | `feat(android): Oware computer player in Kotlin` | `OwareAI` port, levels, riddles check | `ai.json`; the balance test ported | 2 |
| 4 | `feat(android): colours, type and art from one source` | `shared/tokens/tokens.json`, `Tokens.kt`, `export-android-assets.py`, `akan-kit` wood surfaces | iOS test: `Theme` matches the file. Android: token and asset-presence tests | 1–2 |
| 5 | `feat(android): play Oware on one phone` | Home, Game (pass and play), saves, launch options, same identifiers | Session unit tests; Compose UI tests; Maestro smoke flow on an emulator | 4–6 |
| 6 | `ci(android): builds for friends` | Signing, fastlane lanes to the internal testing track and the closed track (the 14 days start here), APK attached to CI runs | Release-readiness checks for Android | 1–2 (+ owner: account) |
| 7 | `feat(android): computer opponents, sound, touch, TalkBack` | Levels, Settings, sounds as files, haptics, accessibility pass | Unit tests; accessibility checks in UI tests; Appium specs run on Android | 3–4 |
| 8 | `feat(android): Journey, riddles, lesson, heritage` | The rest of the single-player game; riddle reminder | Ported `RulesFollowSettings` and Journey tests | 4–5 |
| 9a | `feat(android): rooms and the relay in Kotlin` | `kits/match-kit`: `Envelope`, `RoomMessage`, `Room`, `RelayRequest`/`RelayEvent`, `LoopbackTransport`, and `OnlineTransport` over a WebSocket. No screens. | Kotlin tests read `shared/vectors/room-v2` and `relay-v1` and write each example back the same; the `Room` tests ported; one test against the relay's `dev` stage | 3–4 |
| 9b | `feat(android): play online with a friend` | Play online on Home: start a game and share the code or link, enter a code, Ready, the game with a remote seat, reconnect, the saved game and the Rejoin card, Resign, Rematch. The player's ID and secret kept in the Android Keystore. Links: `assetlinks.json` beside the Apple file in `docs/.well-known`, and the join page gains a Google Play button. | Session and lobby unit tests with `LoopbackTransport`; a UI test with the demo player (Ama); an iPhone simulator and an Android emulator play one game through the `dev` relay | 5–7 |
| 9c | Later: being asked to *Play again* on Android | The relay notifies a player through Apple's push service only. Android needs Firebase Cloud Messaging: a Firebase project, a change to the relay in the AWS repo, and one more `relay-v1` example. Until then the Android app registers without a push token (`register-without-push.json`), so it can ask an iPhone friend to play again but cannot be asked. | n/a | not counted |
| 10 | `chore(android): Lelu Oware on Google Play` | Store listing, data safety, production. The 14-day closed test starts at step 6, not here. | The real-phone checklist | 2 |
| n/a | Not planned: nearby play on Android | Dropped on 2026-11-15. §3.2 and §7.2 stay as the record of what it would take. | n/a | 0 |
| 11 | Lelu Ludo: steps 1–8 again for Ludo | Vectors, engine, app. Reuses the Gradle build, kits, CI, signing and account. | As above | 10–14 |

- **Friends can play after step 6:** about 11–17 working days from the start, pass and play only.
  After step 7 they can play the computer.
- **Whole of Lelu Oware on Android,** through step 10, with online play and without nearby
  play: about 28–39 working days. The 14-day closed test runs from step 6, so it adds no waiting
  if 12 testers are found by then.
- **The public release waits for step 9.** Friends get every build from step 6 on the internal
  track. The Play listing goes public only once an Android phone can play an iPhone, because
  that is what the Android app is for (recommended; the owner can release earlier, §9).
- Steps 1–4 can be reviewed without an Android phone. Step 1 is worth doing even if Android were
  dropped.

### Tests for the Android app

The owner asked on 2026-11-28 for thorough tests. This is what "thorough" means here, layer by
layer, cheapest first. Everything except the last two rows runs on Linux in `android-ci.yml`, on
every PR that touches `android/`.

| Layer | What is tested | How | From step |
|---|---|---|---|
| Rules | Every case in `shared/vectors/oware`: positions, events, whole games, matches, refusals | Kotlin unit tests reading the same files as Swift | 2 |
| Rules, a second way | The ports of the Swift engine's own tests: the plain second implementations of Abapa and Nam-Nam played against the engine over random games, the rule invariants (48 seeds, no negative house), damaged saves | Kotlin unit tests | 2 |
| Computer player | `ai.json` (house, score, positions looked at); the search tests; the balance test, so each level is as hard as on iPhone; a full game at the top level inside a time limit | Kotlin unit tests | 3 |
| Colours, type, art | `Tokens.kt` matches `tokens.json`; every image and sound the app names exists; pictures of each `akan-kit` part compared with stored ones | Unit tests and screenshot tests on the JVM | 4 |
| Game logic outside the engine | `GameSession` (seats, computer turns, undo, hints), saves and loading an old or damaged save, `Journey`, `Tutorial`, `PuzzleLibrary`, settings, the riddle reminder's rule | Kotlin unit tests, no phone; ported from `OwareTests` | 5, 7, 8 |
| Screens | Every screen: it shows what its state says, every identifier in `e2e/helpers/board.ts` exists, every control has a TalkBack label and is at least 48 dp, nothing is cut off at the largest text size, back does what §7.4 says, rotation keeps the game | Compose UI tests | 5, 7, 8 |
| Whole app | The Maestro flows and the Appium specs the iOS app already passes, unchanged | An emulator of the newest Pixel on the newest Android; one run on Android 8.0, the oldest supported | 5, 7 |
| Online play | Every example in `room-v2` and `relay-v1` read and written back; the `Room` tests ported; the lobby and a whole game over `LoopbackTransport`; reconnect, rejoin and the saved game; a game against the relay's `dev` stage | Kotlin unit tests; one test with the network | 9a, 9b |
| iPhone against Android | One whole game between an iPhone simulator and an Android emulator through the `dev` relay, checked by fingerprint on both | A script, as `film-online.sh` does for two simulators. Needs a Mac, so it runs by hand before a release, not on every PR | 9b |
| Before a release | Version, package name, signing, the data safety answers, no test switches in a release build | `release_readiness.py`, extended for Android | 6 |
| Real phone | The checklist in the Oware note: sound, touch, heat, TalkBack, the back gesture | By hand, on the latest Android phone | 7 onwards |

Rules that keep it thorough:

- **Tests first.** Each PR's tests are written and seen to fail before the code, and the PR says
  what was run and what was not.
- **Every Swift test has a Kotlin twin, or a reason.** `android/apps/lelu-oware/docs/ANDROID.md` keeps a
  table of the iOS test files with the Kotlin test that matches each, or why there is none
  (nearby play, StoreKit). A step is not done while its rows are empty.
- **One list of identifiers.** A test reads the identifiers from `e2e/helpers/board.ts` and fails
  if the Android app lacks one, so the end-to-end tests cannot quietly stop covering a screen.
- **No test that only passes on a fast machine.** Nothing compares against the clock except the
  one top-level-game time limit, which has wide room.
- **A failed emulator test is retried once**, as the iOS simulator tests are, and a second failure
  fails the PR.

What the owner does by hand:

| When | What |
|---|---|
| Before step 2 | Install a JDK (17 or newer) on the Mac. Claude can do this with Homebrew if asked. |
| Now, or at the latest before step 4 | Install Android Studio (it brings the SDK and the emulator). Create the Google Play developer account (US$25, ID check): the identity check can take days, so it is worth starting early. |
| Before step 6 | Create the two apps in Play Console. Add friends' Google account emails to the internal testing list. Ask 12 people to join the closed test. |
| Before step 6 | Create the upload key with the script the PR provides; put it in GitHub secrets. |
| Step 4 | Approve the adaptive icon, and look at the titles in Source Serif 4 on the Home screen. |
| Steps 5–6 | Try each build in the emulator; friends try the step 6 build on their own phones. |
| Before step 7 | Buy or borrow an Android phone (sound and haptics cannot be judged in the emulator). Then try each build on it, as with TestFlight. |
| Step 9 | Play one game from a real Android phone against your iPhone, on different networks. |
| Step 10 | Fill in the store listing, content rating and data safety forms; apply for production once the 14 days are done. |
| Step 9c, later | A Firebase project, if Android players are to be asked to play again. |
| Later | Payments profile and tax details, when tips are turned on. |

## 9. Decisions and open questions

Decided by the owner on 2026-11-15:

| Question | Decision |
|---|---|
| Engine | Kotlin port, kept honest by shared vectors (§4 c). |
| Which game first | Lelu Oware, then Lelu Ludo. |
| Android phone to test on | **The latest Android phone** (owner, 2026-11-28): the newest Pixel in the emulator, on the newest Android, is what every build is tried on first. The owner has no phone yet; a real one is needed before step 7. |
| Minimum version | Stays at Android 8.0 (API 26), §6: it costs nothing while the app has no native code, and older phones can still install. Only the newest is tested by hand; the oldest gets one emulator run in CI. |
| Nearby play on Android | Not needed. Play with a friend comes through online play, which is released on iOS; the Android side is step 9. |
| Package name | `com.richardforjoe.oware` for Lelu Oware and `com.richardforjoe.leluludo` for Lelu Ludo, the same as the iOS bundle ids. Neither can be changed after the first upload. |
| Google Play account | Personal. It is all a solo developer needs; the price is the 12-tester, 14-day closed test before going public (§6). |
| Title typeface | **Source Serif 4** (Adobe, SIL Open Font License), bundled as one variable font file. Chosen because, like New York, it is a warm transitional serif with optical sizes, so large titles and small labels each get the right cut, and it has the semibold and bold weights the titles use. The licence allows shipping it inside an app; its text goes in the app's acknowledgements. Body text stays in the system sans. |
| Leaderboards on Android | None. The owner no longer wants Game Center on iOS either. |
| Repo layout | Top-level `android/` and `shared/`, with CI arranged so macOS jobs start only for a change that touches the iOS apps (§5.7). |

Still open:

1. **Public on Google Play before online play works on Android, or after?** Recommended: after
   (step 9), with friends on the internal track from step 6. Releasing after step 8 instead would
   put a single-player Android app in the shop three weeks sooner.
2. **Being asked to play again on Android (step 9c):** wanted in the first public version, or
   later? It needs a Firebase project and a change to the relay. Recommended: later.
3. **`docs/ONLINE_PLAY.md` §15, play in your own time (PR #121, open):** if it is built, step 9
   ports it too, and step 9c stops being optional, because a move made while the other player is
   away needs a notification.

## 10. Checked and not checked

Checked against current pages on 2026-11-15:

- Swift 6.3 (24 March 2026) includes "the first official release of the Swift SDK for Android"
  (swift.org release post).
- Play closed test: 12 testers, 14 days in a row, personal accounts created after 13 November
  2023; internal testing exempt (Play Console Help, answer 14151465).
- Developer verification dates and the 20-device hobbyist account
  (developer.android.com/developer-verification).
- Target API 36 for new apps and updates since 31 August 2026 (Play target API page).
- Android 16: no opt-out from edge to edge, predictive back on by default, orientation ignored on
  large screens except for games (Android 16 behaviour changes).
- 16 KB pages apply only to apps with native code (Android page-size guide).
- Play Games Services: iOS support ended 2017; its multiplayer APIs ended 31 March 2020.
- Kotlin's Swift export is Alpha (Kotlin documentation).
- TelemetryDeck has a Kotlin SDK. Android's local network permission is enforced for apps
  targeting Android 17.

Checked against the repository on 2026-11-28:

- The sizes in §2; that `Feature.online` is `.free`; the folders in `shared/vectors`; the path
  filters in `ci.yml`; that this Mac has no JDK, Gradle or Android Studio.
- In the engine: what a move's result depends on, `MoveEvent`, the fixed-depth `analyse`, and
  where the computer player uses Swift's own random functions (§5.1).
- Step 1 as built: its tests pass on macOS and in the `swift:6.0` Linux container, which writes
  the same bytes for all four files.
- Nothing in §10's web list was looked up again on 2026-11-28.

Not verified, or only from third-party sources:

- **The test tools for the Android app** (§8): Compose UI tests on the JVM, screenshot tests, and
  running Maestro and Appium on an emulator in CI are the usual ways; none was set up or read up
  on 2026-11-28, and step 2 onwards settles which tools.
- **Step 9's parts on Android:** a WebSocket client (OkHttp is the usual one), the Android
  Keystore for the player's secret, App Links with `assetlinks.json`, and Firebase Cloud
  Messaging for step 9c. Named from memory; none was tried or read up on 2026-11-28.
- **That Swift's sort keeps equal moves in order.** It does in practice and the search relies on
  it, but Swift's documentation does not promise it. `ai.json` would show a change.

- **iPhone and Android finding each other over Bonjour on the same Wi-Fi with this app's code.**
  Expected from the standards; never tried, and no longer planned (§9).
- **Wi-Fi Aware between iPhone and Android:** forum reports of failures in 2025; no later result
  found.
- **Size added by the Swift runtime on Android:** forum figures only.
- **How far along swift-java is** (reported as 0.x in mid-2026).
- **Share of phones on each Android version below 9:** the October 2026 figures found did not
  list them one by one.
- **GitHub Actions prices** and **Play's current fee table:** secondary sources; Play's fees
  changed in 2026 and differ by region.
- **US$25 Play fee:** consistent across sources, not read on Google's own page today.
- **From memory, not looked up today:** the 100-tester limit of the internal testing track, the
  D-U-N-S requirement for organisation accounts, Maestro's launch arguments on Android, fastlane
  `supply`, and Play Billing's minimum library version.
- **Effort figures** are estimates, not measurements.
