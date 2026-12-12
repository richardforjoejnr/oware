# Lelu Oware on Android (plan)

Lelu Oware is the first of the two apps to go to Android. The plan shared with Lelu Ludo is
[docs/ANDROID.md](../../../../docs/ANDROID.md): what is shared, what Android cannot do the same way,
costs and the order of work. This file covers what is specific to Oware. Planned 2026-11-15,
brought up to date 2026-11-28; nothing is built yet.

## What ports, part by part

| iOS | Android | Notes |
|---|---|---|
| `ios/packages/OwareEngine` (`GameState`, `RuleSet`, `Move`, `OwareMatch`, `Fingerprint`) | `android/engines/oware-engine`, Kotlin, same names | Must pass `shared/vectors/oware`. The fingerprint is FNV-1a over a fixed text, so it ports exactly. |
| `OwareAI` (`Search`, `Evaluation`, `Difficulty`, `SeededGenerator`) | Same module | SplitMix64 gives the same numbers in Kotlin with `ULong`. The search is compared at a fixed depth with no clock. A level's random slips are not compared: they use Swift's own `Double.random` and `randomElement` (shared plan §5.1). |
| `puzzles.json`, `puzzles-namnam.json` | The same files, copied by the asset script | Still made by `oware puzzles` on the Swift side: one source. |
| `BoardLayout.swift` | Ported as it is | It is arithmetic on a rectangle. Its tests port with it. |
| `BoardScene.swift` (SpriteKit) | A Compose `Canvas` and one animation clock | The largest piece of new work. Same sprites: wood, trough, pit, seeds 1–8, rims, rings, plaques, Kente line. |
| `GameSession`, `GameStore`, `Journey`, `Tutorial`, `PuzzleLibrary` | Kotlin classes with the same names, tested without a phone | Saves are JSON. The two platforms do not need to read each other's saves. |
| `SoundPlayer.swift` (built in code) | The same sounds as files, `SoundPool` | Four detuned takes of each, as now. |
| `Haptics.swift` | One small class | See the shared plan §7.4. |
| `Analytics.swift`, `PlayerEvents.swift` | Same event names and parameters | So the TelemetryDeck dashboard reads both platforms together. |
| `RiddleReminder.swift` | Notification permission and a scheduled job | Same rule: 9 am, skips a day already done. |
| `GameCenter.swift` | Not ported | No longer wanted on iOS either. |
| `OwareTipJar`, SupportKit | Not in the first version | *Rate Lelu Oware* opens the Play listing. |
| `MatchKit`, `MatchKitOnline` (`Room`, `RoomMessage`, relay messages, `OnlineTransport`) | `android/kits/match-kit`, Kotlin, same names | Step 9a. Must read and write every example in `shared/vectors/room-v2` and `relay-v1`. Not `MatchKitNearby` or `Framer`. |
| `NearbyLobby`, `RemoteGame`, `NearbyView`, `OnlineNetwork`, `OnlineSave`, `OnlineHealth`, `PlayerIdentity`, `RecentPlayers` | Ported for online play only | Step 9b. About 3,400 lines on iOS, part of it nearby-only. No *Games nearby*, no Wi-Fi help. The player's secret goes in the Android Keystore. |
| `Invitations` (being asked to play again) | Later | Step 9c: the relay notifies through Apple's push service only today. |

## Identifiers the tests rely on

The Android app uses the identifiers listed at the top of `e2e/helpers/board.ts`, unchanged:
`home-title`, `btn-play-ai`, `btn-continue`, `btn-journey`, `btn-learn`, `btn-more`,
`btn-pass-play`, `btn-puzzles`, `btn-heritage`, `btn-settings`, `board`, `house-A1` … `house-B6`
(value "N seeds"), `store-A`, `store-B`, `turn-indicator`, `btn-undo`, `btn-home`, `hint`,
`game-over-title`, `game-over-score`, `btn-play-again`. Launch options keep the names the Maestro
flows already pass (`fastAnimations`, `rules`), read from intent extras by one `LaunchOptions`
class, as on iOS.

## Builds for friends (an APK installed by hand)

The owner chose this first (2026-11-28): no Google Play account is needed, and friends can try the
app as soon as there is something to play. Google Play's testing tracks come later (shared plan §6).

**What the build is today (2026-11-28):** play against the computer at four levels, with hints and
undo; two players on one phone; the Journey with its chapters, opponents and stars; Ananse's
riddles with a new one each day; the five-minute lesson; rules and heritage; Settings. Abapa or
Nam-Nam. The carved board, seeds, icons and sounds of the iPhone app, and Source Serif 4 for the
text. The game is kept when the app is closed. Since then: Play online, the riddle reminder, house
names by the houses, and (2026-11-29) seeds that move as on the iPhone: a hand lifts a house's
seeds, carries them round and lets one fall into each house, and captured seeds fly to the store
(`board/SeedField.kt`, with the timings of `BoardScene.play`; the phone's "Remove animations"
setting calms it as Reduce Motion does on iOS). Not in it yet: the other board looks.

**Where the APK comes from:** every run of *Android CI* (a PR that touches `android/`, a push to
`main`, or Actions ▸ Android CI ▸ Run workflow) builds `lelu-oware-android-<number>.apk` and keeps
it for 30 days under the run's *Artifacts*. The number is the build number shown on Home, and a
higher number installs over a lower one.

**Sending it:** the repository is private, so friends cannot download from GitHub. Fetch the newest
build to `~/Downloads` with `scripts/android-friends-apk.sh` (or `scripts/android-friends-apk.sh
<branch>`), then send the file: WhatsApp, email or a shared folder all work.

**What a friend does:**

1. Open the `.apk` file on the phone (from WhatsApp or Files).
2. The phone asks to allow that app to install unknown apps: allow it, then go back.
3. Tap Install. If Play Protect asks, choose *Install anyway* (it does not know the app yet).
4. For a newer build, open the new file and tap Update. The game in progress is kept.

**The key:** builds are signed with the *friends key*, made on 2026-11-28 by
`scripts/android-friends-key.sh`. It is on the owner's Mac in `~/.lelu/android` and in two
repository secrets, so every build installs over the one before. Keep a copy of that folder: with
another key, friends would have to remove the app before installing a new build. It is also the
*upload key* for Google Play (below). Play signs what it hands out with its own key, so when the
app is on Play, a friend with a hand-installed build removes it once and installs from there.

**Not checked on a real phone yet.** Every build so far has run only in the emulator (Android 17,
a Pixel). The first friend to install it is the first real-phone test.

## Google Play from CI

The twin of TestFlight: *Google Play (Lelu Oware)* (`.github/workflows/play-oware.yml`,
`android/fastlane`) builds a signed bundle after a merge to `main` that changes the Android app,
runs the tests, and puts it on Play's **internal testing** track, where testers invited by email
get it as an update. Run by hand it can also promote that build to the closed test (`alpha`) or to
`production`. Set up and first run on 2026-12-09. What was done in Play Console and Google Cloud,
the links, and the checklist to a public release: [GOOGLE_PLAY.md](GOOGLE_PLAY.md).

The owner, once:

1. Finish the developer account's verifications (identity, a real Android phone, phone number).
2. In Play Console create the app (Lelu Oware, a game, free) and upload the first build by hand:
   `~/Downloads/lelu-oware-android-1000.aab`. The API cannot make an app or its first upload.
   Choose **Play App Signing** when asked; the key that signed this bundle becomes the upload key.
   Its fingerprint is kept in `android/apps/lelu-oware/upload-certificate.sha256` (the friends key,
   build 1023, 2026-12-08), and the readiness check refuses a bundle signed with any other.

The three declarations ticked when the app was made (Developer Program Policies, Play App Signing,
US export laws) are checked on every change by `scripts/play_readiness.py`: no permission that
needs a Play form, no rank or offer words in the name, no outside payment page, no ads library, a
bundle signed with the upload key and no key in the repository, and encryption only where Android's
own exempt kind is used (`ENCRYPTION_ALLOWED`). A new use of any of these fails until it is decided.
3. In Google Cloud make a service account and a JSON key for it; in Play Console ▸ Users and
   permissions invite that account with permission to release to testing tracks.
4. `gh secret set PLAY_JSON_KEY < key.json`, then `gh variable set PLAY_READY --body true`.
5. When the app has been public once: `gh variable set PLAY_RELEASE_STATUS --body completed`.
   Before that, Play takes only *draft* releases from the API, and each one is rolled out with one
   click in Play Console (from memory; check when the first run happens).

Store listing, pictures and release notes are not sent by the pipeline yet; they are filled in
Play Console.

## Swift tests and their Kotlin twins

Every iOS test has an Android twin, or a reason it has none. Counts on 2026-11-29: engine 168,
rooms and relay 103, app 423 (unit, screen and whole-app tests on the JVM), ten Maestro flows and
the three Appium spec files on an emulator. Tests run in a new random order every time, none
depends on how fast or busy the machine is, and a wait is always an upper limit that says what it
saw when it runs out.

**Engine** (`ios/packages/OwareEngine/Tests` → `android/engines/oware-engine/src/test`)

| Swift | Kotlin | Not twinned |
|---|---|---|
| `RulesVectorTests` | `RulesVectorTest`, `ComputerPlayerTest` (`ai.json`) | |
| `GameStateTests` (33), `NamNamTests` (14), `NamNamRoundTests` (26) | `GameStateTest`, `NamNamTest`, `NamNamRoundTest`, same positions | The save tests save the match: Android never writes a position |
| `RuleInvariantTests` (11), `FuzzTests` (1) | `RuleInvariantTest`, `FuzzTest` | Random games are this engine's own (same seeds, counts and checks) |
| `AbapaReferenceTests` (2), `NamNamReferenceTests` (4) | The plain second implementations, ported from Swift | |
| `OwareMatchTests` (16), `CorruptSaveTests` (6), `FingerprintTests` (3), `MovePreviewTests` (3) | Same names with `Test` | Damaged territory, move number and round: Android replays the moves and never reads them |
| `AIPlayerTests` (10), `NamNamAITests` (4), `SearchTests` (4), `BalanceTests` (2) | `AIPlayerTest`, `NamNamAITest`, `SearchTest`, `ComputerPlayerTest` | Which move a slip picks (legal and repeatable is tested instead) |
| `PuzzleTests` (5) | `PuzzleTest`, on the shipped riddles (3) | The two tests of `PuzzleGenerator`, which is not ported |

**Rooms and the relay** (`ios/packages/MatchKit/Tests` → `android/kits/match-kit/src/test`): every
example in `shared/vectors/room-v2` and `relay-v1`, `RoomTests`, `RoomSaveTests`,
`OnlineTransportTests`. Not twinned: `FramerTests` and `NearbyTests` (nearby play is not on Android).

**App** (`ios/apps/lelu-oware/OwareTests` → `android/apps/lelu-oware/src/test`)

| Swift | Kotlin | Not twinned |
|---|---|---|
| `GameFlowTests`, `EndGameTests`, `RoundMessageTests`, `RulesFollowSettingsTests` | `GameFlowTest`, `GameFlowScreenTest`, `EndGameTest`, `RoundMessageTest`, `RulesFollowSettingsTest`, `GameSessionTest`, `ComputerGameTest` | Undoing the computer's own opening (not offered on Android yet) |
| `AppSettingsTests`, `AppVersionTests`, `LinksTests`, `SplashScheduleTests`, `OwareAppTests` | Same names with `Test`, `LaunchOptionsTest` | The iOS-only preferences repair; Game Center, tips |
| `AccessibilityTests`, `ThemeContrastTests`, `AdinkraIconsTests`, `BoardLayoutTests`, `BoardSceneTimingTests`, `SoundPlayerTests` | `AccessibilityTest`, `ThemeContrastTest`, `ThemeTokensTest`, `AdinkraIconsTest`, `BoardLayoutTest`, `SoundAndTouchTest`, and `SeedFieldTest` for the seeds' movement (iOS has no test of that) | "A board does not start the audio engine" (Android loads sounds with the game screen) |
| `LessonClarityTests`, `RiddleStreakTests`, `RiddleReminderTests`, `ReviewMomentsTests` | Same names with `Test`, `PuzzleLibraryTest`, `JourneyTest`, `WordsMatchIosTest` | |
| `RoomVectorTests`, `ReadyHandshakeTests`, `RematchTests`, `RemoteGameTests`, `OnlinePairTests`, `OnlineThoroughTests`, `OnlineRejoinTests`, `OnlineHealthTests`, `RecentPlayersTests`, `InvitationsTests` | `online/` tests, `OnlineScreensTest` | Being asked to play again and blocking (no push on Android); the Settings switches Android does not have; a few long-run cases listed in the test files |
| `PlayerEventsTests`, `TipStoreTests`, `FeatureTableTests`, `Nearby*Tests` | None | No analytics, tips, feature table or nearby play on Android |

**UI and end to end**

| iOS | Android | Not twinned |
|---|---|---|
| `HomeScreenUITests` (15), `LandscapeUITests` (3), `FeedbackUITests` (2), `PrivacyConsentUITests` (2), `OnlineUITests` (9), the accessibility audit (4) | `WholeApp*Test`: the real activity, launched with the same options and driven by identifier | The riddle card, the tip jar, the usage-stats question, the Settings ▸ Play online switch |
| `LaunchTimeUITests` | `.maestro/launch-time-android.sh`, on the emulator | |
| `SupportMeUITests`, `Nearby*UITests` | None | Tips and nearby play |
| Maestro `smoke.yaml` | The same file, unchanged | |
| | Nine more flows (computer game, Journey, riddles, lesson, rules and heritage, settings kept, game kept, rotation, online demo), tagged `android` | They could run on iOS once its identifiers for Settings rows and the confirm card match |
| Appium `game.spec.ts`, `home.spec.ts` | The same specs, `OWARE_PLATFORM=android` | |

Run everything on an emulator with `ios/apps/lelu-oware/e2e/run-android-emulator.sh`; CI runs it on
Linux in the *Lelu Oware on an emulator* job, each flow and spec retried once.

## The board on Android

```
 ┌──────────────────────────────────────────────┐  status bar hidden; wood runs to every edge
 │  opponent strip (~7 %)      North · red      │
 ├──────────────────────────────────────────────┤
 │ ╭───╮  ◯   ◯   ◯   ◯   ◯   ◯   ╭───╮         │
 │ │ N │                          │ S │  board (~78 %), built from parts as on iOS:
 │ ╰───╯  ◯   ◯   ◯   ◯   ◯   ◯   ╰───╯  wood · troughs · twelve pits · seeds
 ├──────────────────────────────────────────────┤
 │  player strip (~7 %)   South · gold   ⟲  ⓘ   │  Sankofa (Undo), Nyansapo (Hint): chips
 └──────────────────────────────────────────────┘  kept above the gesture area
```

- Upright phones keep the side strips and owner rings from #82, so it is clear whose side is
  whose.
- In landscape the troughs sit near the left and right edges, where the back gesture starts. They
  are not tappable. Houses keep at least 24 dp from each edge.
- A press on a house: 2–3 % lift and warmer light. No Material ripple.
- TalkBack reads each house with the same label and value as VoiceOver ("4 seeds").

## Real-phone checklist (before each build for friends)

1. Small phone and large phone: the board fills the screen, nothing under the camera cut-out.
2. Back gesture from every screen does what the plan says; in a game the game is saved.
3. A full game against the computer at the top level: no stalls, the phone does not get hot.
4. Sound at low media volume and at zero; haptics on and off.
5. Largest text size: nothing cut off on Home, Settings and the result card.
6. TalkBack: start a game, play a house, hear the turn change.
7. Rotate during a sow: the move finishes and the board is right.
8. Leave the app mid-game, return an hour later: the game is there.
9. From step 9: a game against an iPhone on another network; Wi-Fi to mobile data in the middle;
   close the app and come back to the Rejoin card.

## Still to decide

In the shared plan §9: friends' phones, whether the public release waits for online play, and
being asked to play again on Android.
