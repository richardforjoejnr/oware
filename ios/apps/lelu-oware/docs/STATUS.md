# Lelu Oware — Project status & handoff

> **Changed 2027-01-01:** no Lelu app uses Adinkra or Kente designs any more (see "Protected designs" in
> [DESIGN_PRINCIPLES.md](../../../../docs/DESIGN_PRINCIPLES.md)). Where this page plans or records them, that is history.

> **For a new Claude Code session:** read this file first, then `docs/GAME_PLAN.md` (this folder) and
> `../../../docs/PIPELINE.md` (repo root). Start from "Now" below. Paths in this file are relative to
> `ios/apps/lelu-oware/` unless they start with `../../`. Last updated: 2026-11-15.

## Now (2026-09-27)

- **Merged to main:** PRs #1–#40 (latest: #36 accessibility, #37 App Store readiness, #38 automatic
  versions from PR titles, #39 What's new page, #40 privacy manifest for tips and TestFlight only for
  app changes). No PRs open. The owner merges; PR titles must be Conventional Commits.
- **Code review (2026-09-27):** a review of the whole repo led to fixes in three PRs:
  `fix/app-game-flow` (app), `fix/engine-ai` (rules engine and AI) and `chore/ci-docs-cleanup`
  (Pages, release and E2E workflows; these docs). Stale remote branches were deleted; only `main` remains.
- **Next for the owner:** [ACTION_LIST.md](ACTION_LIST.md) (family testing now; Apple Developer
  Program next week; then TestFlight and submission). Services reference: [SERVICES.md](SERVICES.md).
- **Repo hygiene:** build output never goes in git (`ios/apps/*/build*/` is ignored); delete
  `ios/packages/*/.swiftpm` after `swift test`; run `make project` after pulling.

## Online play (released to everyone 2026-11-18: `Feature.online` is `.free`)

- **Released** (2026-11-18, plan stage 6): Play online is first under More in every build. An App
  Store build has no switches and is always on prod; Settings ▸ Play online and Settings ▸ Relay
  stay in TestFlight and Xcode builds only (the switch, on until a tester turns it off, takes Play
  online off Home). Settings ▸ Invitations is in every build, off by default.
- **Found playing with friends, fixed 2026-11-18:** a player who left was shown as *Reconnecting*
  (the room's goodbye raced the relay's `leave` and was lost: the relay's own `left` now counts,
  `TransportEvent.left`); the Reconnecting banner has a **Leave** button; an invitation link
  followed from a game nobody is at (reconnecting, left, or over) leaves it and joins, and from a
  game with someone there asks first; a friend named "Me" or "You" is shown as *Friend*.
- **A move sent twice** (2026-11-19, found by `testAGameOnWiFi5G4GAnd3G` failing in CI): after a
  break the joining phone sends its move again; when the first copy had arrived after all and the
  other player had answered, the second was played as the joiner's next move. Each move now says
  its turn (`ply`) and the phone in charge refuses one for another turn.
- **App Review** gets the notes (`fastlane/review_notes.md`) and the video with each release.
- **Is the relay there?** (2026-11-18) As the app opens and each time it comes to the front (at
  most every 30 s) it asks the relay (`OnlineHealth`: `ping {game}` → `pong {open}`). With no
  answer, or the game paused by the relay's off switch, Play online on Home is greyed out and says
  so; a tap asks again. Invitation links and Rejoin still try. Test launches never ask.
- **A video of it:** `./scripts/film-online.sh` plays a game between two simulators through the
  dev relay and joins the recordings side by side.


Two phones anywhere, through a small relay on AWS. Plan: `../../../docs/ONLINE_PLAY.md` (PR #113).
Built so far, in the plan's stages:
- **Stage 1** (PR #114): room protocol **version 2** in plain JSON, pinned by `../../../shared/vectors/room-v2`
  (a phone refuses every version but its own, so new and old apps cannot play nearby together);
  the relay's wire format in `../../../shared/vectors/relay-v1`; `RoomTiming`.
- **Stage 2** (AWS repo, `apps/lelu-play`, its PR #29): the relay. Its tests read a copy of `relay-v1`.
- **Stages 4–5, enough to try it** (PR #115): `MatchKitOnline` (`OnlineTransport`, `LocalRelay`); Play
  online is the nearby lobby and screen with `kind == .online` and `OnlineNetwork`. **Invite a friend**
  shares `leluoware.com/lelu-oware/join?c=CODE` (the query form, not the plan's `/join/CODE`; the app
  opens both, and `leluoware://join?c=CODE`). The waiting screen shows the code and **Send the
  invitation** (no QR code since 2026-11-18: the link does that job); typing a code is behind **Join
  with code**, and its box takes a pasted message. The joining phone sows its own move at once, on nearby play too.
- **A game that survives the app closing** (2026-11-18, plan §5): each phone saves the online game
  after every snapshot (`OnlineSaves`: the code, seat, match and other player's name in
  `online-game.json`, the seat tokens in the Keychain). Home shows a **Rejoin** card (*Your game with
  Kofi* · Rejoin · Leave game); Rejoin, or the game's own invitation link, sends `rejoin(code, token)`
  and carries on from the saved match, for the creator (in charge again, `Room(resuming:)`) and the
  guest. The save goes when the game ends, the player leaves, the other player leaves, or the relay
  no longer has the game (*That game has ended.*). Online, 90 s of silence no longer ends a game:
  the seat is kept (`RoomTiming.keepsSeats`) and the sheet asks **Keep waiting / Play the computer /
  Leave**, again every 90 s. The install ID is in the Keychain too (one from an earlier build moves
  there). Not built: comparing both phones' saved matches when both were closed (the creator's
  save is the one used; it is never behind the guest's), and telling "left" from "lost" when the
  other player went while this phone was away.
- **Rematch: Not now, and a minute to answer** (2026-11-18, nearby and online): asked by the other
  player you see *Kofi wants a rematch* with **Rematch** and **Not now**; Not now tells them (*Kofi
  said not now*) and they may ask again. A request nobody answers lapses after 60 s
  (`MatchLink.rematchWait`, timed on the phone in charge). No Rematch while the other player is
  reconnecting or gone. On the wire: intent `declineRematch` and three optional table values
  (`../../../shared/vectors/room-v2` ▸ Rematch), added to version 2, which no App Store build has
  spoken; TestFlight builds 1.0.10–1.0.12 play on with newer ones but know nothing of Not now.
- **Recent players and Play again** (2026-11-18, plan §6 ▸ *Players who can be invited again*): the
  last five people played online are listed under Play online (`RecentPlayers`, on the phone only),
  each with **Play again**, **Remove from list** and **Block**. Play again starts a game and the
  relay notifies that player (`OnlinePlay.playAgain` → `OnlineTransport.invite`); the waiting screen
  says what is known (*Kofi has been asked…*, *could not be reached. Send them the link instead.*,
  *said not now.*) and never whether they are online. Being asked is off until the player turns on
  **Settings ▸ Invitations** (or *Let them ask you too*), which asks for notifications and registers
  the phone's player number and push token with the relay (`Invitations`, `PlayerIdentity` in the
  Keychain). An invitation arriving with the app open shows *Ama wants to play* · Join · Not now.
  Phones learn each other's player number from a new room message, `player` (still version 2; an
  older app drops it and is simply not listed). **Not proven on a phone:** a real notification end
  to end. It needs the APNs key on the relay and Push switched on for the App ID (below); the tests
  use the relay inside the app, which records the notification instead of sending it.

Try it: **Settings ▸ Play online**, a switch in builds from Xcode and TestFlight builds, never in
an App Store build (`AppSettings.offersOnlineSwitch`). App Review's builds cannot be told from
TestFlight's, so a reviewer sees the switch too: before a build with it is submitted, the privacy
page and review notes for online play (stage 6) must be in, or the switch limited to Xcode builds.
A build knows its relay (`RELAY_URL` in `project.yml`): the relay's `dev` stage from Xcode, `prod`
for TestFlight and the App Store. **Settings ▸ Relay** (Dev / Prod, under the Play online switch)
changes it in the same test builds, from the next game on; an App Store build has neither switch
and is always on prod (`Feature.offersTesterSwitches`, `Feature.relayStage`). Debug builds can also take `-onlinePlay YES -relayURL <address>` (kept between
launches) or `--online-demo` for Ama with no network; a relay on the Mac is `npm run dev` in the
AWS repo's `apps/lelu-play` (`ws://localhost:8787`).

For the owner:
- **Associated Domains and Push Notifications** for the App ID (developer portal), then refresh the
  signing profiles (`fastlane match`). Both entitlements are in `project.yml` since 2026-11-18
  (`com.apple.developer.associated-domains: [applinks:leluoware.com]` and `aps-environment`), so **a
  signed build fails until this is done**. Unsigned simulator builds and the tests are not affected.
- **An APNs key** (developer portal ▸ Keys ▸ Apple Push Notifications service), put into the relay's
  parameter `/lelu-play/<stage>/apns` as the AWS repo's `apps/lelu-play/README.md` ▸ *Play again*
  says. Without it every Play again answers *could not be reached*.
- The relay's `dev` and `prod` stages are deployed (2026-11-15). Deploy or destroy either from the
  AWS repo: Actions ▸ *Lelu Play — Deploy* / *Destroy*. A destroyed stage gets a new address when it
  is made again: put it in `RELAY_URL`.

The relay's limits, alarms and off switch (stage 3) are built and on its `dev` stage (2026-11-18);
`prod` still runs the first relay until the AWS branch is merged. The privacy page has its Play
online section. Still to do before it is turned on: `play.leluoware.com`; the paid path's tests;
the App Privacy label (now also a device ID and a push token, not linked to identity) and review
notes; Quick Match is investigated and not built (plan §14).
## Android (being built, 2026-11-28)

A native Android app (Kotlin, Jetpack Compose) in `android/`, held to the same rules vectors and
wire examples as the iOS app (`shared/vectors`). Plan: [docs/ANDROID.md](../../../../docs/ANDROID.md);
what is specific to Oware, what the build has today, how friends install it, and the table of Swift
tests and their Kotlin twins: [ANDROID.md](../../../../android/apps/lelu-oware/docs/ANDROID.md).

- **Built:** the rules and the computer player in Kotlin (same answers as Swift on every shared
  case); the app with play against the computer, Pass & Play, the Journey, riddles, the lesson,
  rules and heritage, Settings, the carved board, sounds and haptics; the room and relay kit.
- **Being built:** Play online on Android.
- **Builds for friends:** *Android CI* keeps a signed APK with each run; `scripts/android-friends-apk.sh`
  fetches it. No Google Play account yet.
- **Not done:** nothing has run on a real Android phone; TalkBack has not been tried; the riddle
  reminder, tips, analytics and the other board looks are not ported.
- Tools on the owner's Mac: JDK and Gradle from Homebrew (`JAVA_HOME=/opt/homebrew/opt/openjdk`),
  the Android SDK at `/opt/homebrew/share/android-commandlinetools`, an Android 17 emulator
  (`lelu_latest`).


## App Review rejection of 1.0.0 (30 Oct 2026, branch `fix/oware-app-review-iap`)

Build 202610102016 was rejected on an iPad Air (iPadOS 27.2) for 2.1(b) tips failed to load, 2.1(b)
in-app purchases not submitted, and 2.2 "pre-release, test or trial version". Causes found in code:
- **Tips did not load:** the app asks only for the three tips (`Tips.productIDs`), but the App Store
  returns no products while the Paid Apps Agreement is not active and the tips are not submitted. The
  old jar then showed one grey line, "Tips are not available right now.", and nothing else.
- **Not submitted:** the three tips were never attached to the version. Owner's job in App Store Connect.
- **2.2:** Settings showed "Version 1.0.0 (…) · Beta" in App Review, because review builds run in
  StoreKit's sandbox like TestFlight (`AppChannel`); plus the empty tip jar and the Support me line
  "tips … bring new features".
Fixes: SupportKit `TipJar` has a load state (loading, loaded, failed), a 20 s timeout, Try again, a
pending/failed message and one purchase at a time; Support me is on the home menu (`btn-support`,
`OwareTipJar`); sandbox builds show no channel label; "Play online" removed from `Tips.storekit`.
Nearby play is not on main at all (only on the `feat/oware-nearby-*` branches). Steps for the owner:
[APP_STORE.md](APP_STORE.md) ▸ In-app purchases.

## Nearby play (planned 2026-10-28)

Two phones, no router, free, behind a feature switch that can become paid later. Plan, tests first:
[NEARBY_PLAY.md](NEARBY_PLAY.md); shared design with Lelu Ludo: [MULTIPLAYER.md](../../../../docs/MULTIPLAYER.md).
Step 0 (a two-phone spike) is next.

## App Review readiness (2026-10-02, branch `fix/review-readiness`)

Version 1.0 was submitted to App Review on 2026-10-02. A check against the guidelines found three risks, fixed here
(ship with the next build, either after a rejection or as 1.0.1):
- **Rate button:** `requestReview` may show nothing when tapped, which can read as a broken button. It now opens
  `https://apps.apple.com/app/id<APP_STORE_ID>?action=write-review` (`Links.writeReview`, `LinksTests`). Set
  `APP_STORE_ID` in `project.yml` to the numeric Apple ID (App Store Connect ▸ App Information); while it is
  empty the Rate button is hidden.
- **Newsletter links** (Settings and the end of the Journey) are hidden behind `FeatureFlags.newsletter = false`
  until the Kit form is on `docs/lelu-oware/newsletter.md`; a "sign-ups open soon" page reads as unfinished.
- **Tip label** "A cold Fanta" is now "A cold drink" (no third-party brand in the app).

## Nam-Nam everywhere (2026-09-27, PR #24, merged)

The owner played Journey with Nam-Nam set and got Abapa. Now every way into a game follows Settings ▸ Rules:
Journey (start, Next opponent, Play again), Riddles, the "New here?" lesson, Pass & Play and quick play.
`GameSession.newGame(_:rules:)` with `rules: nil` keeps the rules on the board (so replays never fall back
to Abapa). Riddles: `PuzzleLibrary` loads `puzzles.json` (Abapa) and `puzzles-namnam.json` (43 Nam-Nam
riddles, `oware puzzles --rules namnam`; ids prefixed `namNam-`) and shows the set for `library.variant`,
kept in sync from Settings in `RootView`. Lesson: `Tutorial.namNamSteps` (9 steps: sowing, roaming, making
four, four on their side, careful, feeding, the last four, winning), chosen by `startTutorial(step:variant:)`;
`RulesFollowSettingsTests` plays each lesson move through the engine. Journey stars in Nam-Nam: win in
≤3 rounds ★★★, ≤5 ★★, otherwise ★ (Abapa unchanged: win ★, 28+ ★★, 32+ ★★★).
Also: tap the riddle or lesson line under the board (gold ⓘ) for the whole text (`RiddleCard`,
`LessonCard`, `btn-riddle-info` / `btn-lesson-info`). Settings now scrolls (the longer rules note had pushed
the tip row off small screens) and its footer names the chosen rules. Tip jar renamed "Support me": personal
note, tier lines (A cold drink / A plate of waakye / A feast), a "Rate Lelu Oware" button
(`requestReview`), and a thank-you with the tip count. SupportKit's `TipJarView` gained `details:` and
`appName:` (both optional, so the template still compiles).

## Game Center, analytics, newsletter, online plumbing (2026-09-27, PR #25, merged)

Full reference: **[SERVICES.md](SERVICES.md)** (decisions, ids, events, privacy label, setup steps).

Decisions (owner): free plus tips, no ads; online play later as a paid one-time unlock where the host
pays and invited friends play free. The audience is anyone who likes Oware, worldwide.

Built:
- **Game Center** (`Support/GameCenter.swift`, entitlement in `Oware/Oware.entitlements`): signs in at
  launch (never in test launches), Settings ▸ "Leaderboards & achievements" opens Apple's dashboard.
- **Analytics** (`Support/Analytics.swift`): one facade, TelemetryDeck backend, 7 events, Settings ▸
  "Share anonymous usage stats" (default on). Off when `TELEMETRYDECK_APP_ID` is empty (it is today).
- **PlayerEvents** (`Game/PlayerEvents.swift`): maps game moments to events and Game Center.
- **Daily riddle streak** in `PuzzleLibrary` (feeds the streak leaderboard).
- **Newsletter**: `../../../docs/lelu-oware/newsletter.md` (Kit embed via front matter); linked from
  Settings ▸ "News by email" and from the end of the Journey. No email field in the app.
- **Online plumbing, hidden** (`FeatureFlags.onlinePlay = false`): `OnlineMatch` in the engine
  (match data validated by replay, versioned, < 64 KB), SupportKit `Unlock` (non-consumable) and
  `FoundingPlayer` (AppTransaction original build), app `OnlinePolicy`/`OnlineAccess` ("host pays";
  founding players can be included with one switch). `Play online` added to Tips.storekit for local tests.
- Privacy policy rewritten for analytics, Game Center and newsletter. Research doc excluded from Pages.

Owner to do:
1. **Small Business Program**: free; enrol as Account Holder at developer.apple.com/app-store/small-business-program
   once the paid Developer Program membership is active (15% commission; applies from the fiscal month after approval).
2. **App Store Connect ▸ Game Center**: enable it for the app and create these (ids must match exactly):
   leaderboards `com.richardforjoe.oware.leaderboard.riddleStreak` (best, integer),
   `…leaderboard.journeyStars` (best, integer), `…leaderboard.grandmasterWins` (best, integer);
   achievements `com.richardforjoe.oware.achievement.firstWin`, `…lessonDone`, `…firstRiddle`,
   `…firstChapter`, `…beatGrandmaster`, `…allTwelveHouses`.
3. **TelemetryDeck**: create a free account and an app; put its App ID in `project.yml`
   (`TELEMETRYDECK_APP_ID`). It is not a secret.
4. **App Privacy label** (App Store Connect): Usage Data ▸ Product Interaction, and Identifiers ▸
   Device ID (TelemetryDeck's own privacy manifest declares a hashed device id); both *not linked to
   you*, *not used for tracking*, purpose *Analytics*. Game Center data is Apple's and is
   not declared by the app.
5. **Kit** (free up to 10,000 subscribers): create a form, paste its `data-uid` and script URL into
   the newsletter page's front matter.
6. Keep build numbers plain increasing integers (see project.yml comment).

## Rules tests and ring fixes (2026-09-27, PR #24, merged)

Test pyramid: the rules are guarded by fast engine unit tests (91 in `OwareEngineTests`, ~30 s).
- `NamNamReferenceTests`: an independent plain Nam-Nam; thousands of random games (from the opening,
  from shifted territory, with a round cap, and by agreement) must match the engine move for move.
- `NamNamRoundTests`: hand-checked seeds → houses, spare house, ring scenarios, territory across the row,
  feeding, last four with seeds in hand, round starter, round cap, saves.
- `RuleInvariantTests` (Abapa ×3 grand-slam options + Nam-Nam): seed conservation, events account for
  every seed, exact legality with the right error, previews match play, determinism, saves resume, results
  match scores, Nam-Nam round invariants, Abapa capture shape.
- App unit tests: `RoundMessageTests`, `RulesFollowSettingsTests`. UI tests stay few.

The owner saw rings not added after a win, extra rings, and a ring taken after a win. Rings were drawn
correctly; the causes were (1) one colour for both players, (2) the spare house going to the larger
remainder (so 25–23 gave nothing), (3) houses are refilled from each round's seeds, so winning 26–22
from 8 houses drops to 7, which the banner never said. Now: spare house to whoever won more seeds;
rings gold for South, terracotta for North; strips show "· N houses"; the banner says gain/lose/keep.
Relay sowing can loop for ever (~1 random game in 160); the engine now ends the turn when a relay
position repeats (longest chain seen: 60 laps), with the 500-lap backstop kept.

Research: `../../../docs/research/free-vs-paid.md` (free vs paid, analytics, sign-ups).

## Battery review (2026-09-27, PR #23, merged)

Idle board redrew every frame (SpriteKit render loop at up to 120 fps) and the audio engine stayed
running after the first sound. Now `BoardScene` pauses its SKView ~0.7 s after the last action
(`wake()` on render / animate / preview / highlight / press / resize; a lesson's pulsing ring keeps it
awake), frames are capped at 60 fps, and `SoundPlayer` pauses the engine 4 s after the last sound.
Simulator measurement, app process CPU while the player thinks on the board: ~1.1 % → ~0.3 %
(menu ~0 %). AI search is already time-boxed (0.1–3 s) and only runs on the computer's turn.
On device, check with Xcode ▸ Debug navigator ▸ Energy Impact during play.

## Nam-Nam rules (2026-09-27, PR #21, merged)

Splash: 2.8 s, tap to skip; Reduce Motion no longer shortens it (the owner has Reduce Motion on and found it too fast).


The owner plays Nam-Nam and asked for it as the **default**. `RuleSet.Variant` = `.namNam` (default for
new AI and Pass & Play games) or `.abapa` (Settings ▸ Rules; since `feat/namnam-everywhere` Journey, riddles and the lesson
follow it too). Nam-Nam in `GameState`: relay sowing (last seed in a non-empty house → scoop and carry on, each
lap skipping its own origin); a house reaching four is captured by its owner at any point, or by the
sower on the opponent's side only with the last seed; when a capture leaves four seeds (board + hand)
the capturer takes them and the round ends; seeds won become houses next round (contiguous from A1;
spare house to whoever won more seeds that round, changed 2026-09-27 after the owner saw round winners gain nothing); one player holding all twelve
wins (cap 20 rounds). Ownership is per-house `territory`; `Move` carries an absolute house. Board rings
houses held across the row; a banner reports each round; Heritage has the rules and Twi etymology.
Tests: `NamNamTests` (13) plus the Abapa suites; count-asserting e2e/XCUI/Maestro pin `--rules=abapa`.
PRs #15–#20 are merged (#20 fixed the Pages build: `_site` was root-owned after the Jekyll container).

## Where things are

- **Branch:** `chore/scaffold-project` → **PR #1** https://github.com/richardforjoejnr/oware/pull/1
  (not yet merged; owner merges). `main` is protected: PR + three required checks.
- **Plan:** `docs/GAME_PLAN.md` v0.2. Owner decisions recorded in §7. The plan as a whole still
  needs the owner's explicit "approved" before Milestone 1 (rules engine) starts.
- **Owner decisions so far:** title *Lelu Oware*; free, no ads, **no IAP** (purchase removed 2026-09-26); online play deferred
  to v1.1; Swift app with TypeScript for tests/tools; concept art via connected Adobe/Canva tools;
  owner has a paid Apple Developer account; owner reviews cultural content himself.

## Done (all verified green in CI unless noted)

| Area | What exists |
|---|---|
| Project | `project.yml` (XcodeGen) → SwiftUI app `Oware`, iOS 17+, iPhone+iPad, bundle `com.richardforjoe.oware`, display name "Lelu Oware". `Oware.xcodeproj` is generated, not committed (`make project`). |
| Engine | `../../packages/OwareEngine` — stub `GameState` (initial 4×12 = 48 seeds) + Swift Testing test. `swift test` works with Command Line Tools only. |
| App | Placeholder home screen with accessibility ids `home-title`, `home-seed-count`. |
| Tests | `OwareTests` (unit), `OwareUITests` (XCUITest), `.maestro/flows/smoke.yaml` (Maestro), `e2e/` (TypeScript Appium + WebdriverIO v9, spec `specs/home.spec.ts`, helpers `helpers/board.ts`). |
| CI | `.github/workflows/ci.yml` (engine + app build/test), `e2e.yml` (Maestro job + Appium/TS job), `testflight.yml` (merge to main), `release-oware.yml` (App Store Release (Lelu Oware): a TestFlight build → App Review). Signed workflows skipped until repo variable `SIGNING_READY=true`. |
| Signing/upload | fastlane lanes `test`, `beta`, `release` with match (private cert repo) + App Store Connect API key. `Gemfile` present. |
| GitHub | Branch protection on `main` (checks: "Engine (swift test)", "iOS app (build + test)", "Maestro flows on simulator"). Environments `testflight` and `production` (production requires owner approval). Variable `SIGNING_READY=false`. |
| Docs | `GAME_PLAN.md` (design + culture + compliance), `PIPELINE.md` (what credentials are needed), `CULTURE_SOURCES.md` (source log), this file. |
| Local Mac | Xcode 27.0 (licence accepted), XcodeGen, xcbeautify, mas installed. Maestro CLI at `~/.maestro/bin` (PATH added in `~/.zshrc`) but **needs Java**. Node 22 + npm present; `e2e/node_modules` installed (Appium 3, xcuitest driver 12). |

## Verified locally on the owner's Mac (2026-09-23, 21:45)

- Xcode 27.0 licence accepted. `make engine-test`, `make test` (unit + XCUITest on iPhone 18 Pro Max
  simulator) and the TypeScript Appium suite (`make e2e-build` then `cd e2e && npm test`) all pass.
- Maestro still needs Java locally (`brew install --cask temurin`).

## In progress (as of last session)

- CI fixes pushed: Appium/TS job uses `npm install`; Maestro job has a 300 s driver-startup timeout,
  warm-up launch and one retry; the TS job's real root cause (Appium's 15 s `xcrun` SDK probe timing
  out on cold runners, and Appium 2 / driver 9 predating Xcode 26) was fixed in commit 2b8f280 by
  passing the simulator UDID explicitly, warming Xcode tool caches, and upgrading to Appium 3 +
  xcuitest driver 12. **First thing to do: check `gh pr checks 1 -R richardforjoejnr/oware`.**
  If a job is red, read its log with `gh api repos/richardforjoejnr/oware/actions/jobs/<job-id>/logs`.
- Once both E2E jobs are stable, add "Appium + WebdriverIO (TypeScript)" to the required checks on
  `main` (`gh api -X PATCH repos/richardforjoejnr/oware/branches/main/protection/required_status_checks`).

## Blocked on the owner (needs a password or Apple account)

1. ~~Accept the Xcode licence~~ — done 2026-09-23; normal `git`/`python3`/`xcodebuild` work again.
2. Java for Maestro: `brew install --cask temurin`
3. Apple credentials → GitHub secrets, exactly as listed in `docs/PIPELINE.md` §A–B, then set
   repo variable `SIGNING_READY=true`.
4. Merge PR #1.
5. Confirm the meaning/origin of "Lelu" for the Heritage text and store description.
6. Say "plan approved" (or request changes) so Milestone 1 can begin.

## Milestone 1 — DONE (2026-09-23, PR #2 merged)

- `../../packages/OwareEngine` now holds three targets: **OwareEngine** (rules), **OwareAI** (search),
  **oware** CLI (`swift run oware selfplay|play|replay`). 42 tests, all green locally.
- Engine: `Player`, `RuleSet` (Abapa default; grand-slam variants forfeit/illegal/captureEndsGame;
  mustFeed; winningSeeds; repetitionLimit), `Move` + notation (A1…B6), `GameState.legalMoves()`,
  `apply(_:) -> [MoveEvent]` (pickUp, sow, skipOrigin, capture, grandSlamForfeited, sweep, gameOver),
  `GameOutcome` / `GameEndReason`, `GameRecord` (notation, replay, states), `endByAgreement()`.
- AI: iterative-deepening alpha-beta negamax, transposition table, captures-first ordering,
  six `Difficulty` levels (depth 1–12, 0.1–3 s budgets, blunder rate at low levels), five
  `Personality` weight sets (balanced, aggressive, hoarder, cautious, trickster), seeded RNG.
  `AIPlayer.analyse` returns move, score, depth, nodes and principal variation (for hints).

## Milestone 2 — DONE (PR #3 merged 2026-09-23)

Verified locally: XCUITest 4/4, TypeScript suite 6/6 (incl. opt-in screenshots), engine 45/45.
- `Oware/Sources/Game/GameSession.swift` — @Observable session: applies moves, awaits the board
  animation, runs the AI on a detached task with a minimum think time, undo (two plies vs AI),
  resign/agreement, JSON persistence via `GameStore` (Application Support/LeluOware/current-game.json).
- `Oware/Sources/Board/BoardLayout.swift` — shared geometry; **horizontal** (landscape/iPad: north store, A1…A6 / B6…B1, south store) and **vertical** (portrait phones: two columns, A up the right, B down the left, south's store on top).
- `Oware/Sources/Board/BoardScene.swift` — SpriteKit: procedural board/houses/seeds, per-seed arc sowing
  with tick sound + haptic, capture pulse + fly-to-store, sweeps, grand-slam red pulse, long-press
  preview (ghost seeds, landing ring, capture tint). `animationSpeed >= 100` = instant (UI tests).
- `Oware/Sources/Board/BoardView.swift` — SwiftUI overlay owning touch + accessibility
  (`house-A1…B6` value "N seeds", `store-A/B`, `board`).
- Screens: `RootView` (home ⇄ game fade), `HomeView` (Continue / Play + level picker / Pass & Play /
  Settings), `GameView` (top bar home+undo, board, `turn-indicator`, transient `hint`), `GameOverOverlay`,
  `SettingsView` (speed, sound, haptics, counts). `Theme` = quiet palette + serif type (§3.2b).
- Support: `Haptics`, synthesised `SoundPlayer` (placeholder until real drum samples in M5), `AppSettings`,
  launch options `--reset-state` / `--fast-animations` (also `-resetState YES` / `-fastAnimations YES`).
- Engine: added `GameState.preview(_:)` → `MovePreview` (path, landing house, captures) + 3 tests.
- Tests rewritten for the real game: XCUITest (4 cases), Maestro smoke (pass & play, sow, undo),
  TypeScript `home.spec.ts` + `game.spec.ts` (sow, empty-house hint, undo).

## Milestone 0 — art direction: first pass DONE (merged with PR #3)

- Research on Ghanaian carvers (Ahwiaa; osese wood; adze/knife/gouge; dye + wax finish;
  hinged boards; "redwood and black dye"; nickernut seeds) is in `docs/ART_DIRECTION.md`.
- Generated with Canva (media IDs recorded in ART_DIRECTION.md §3), processed by
  `scratchpad/assets/process.py` (difference matting for seed alpha, tileable wood, masked pit):
  `Oware/Resources/Assets.xcassets/Board/{wood,pit,rim,hero,seed1…seed8}`.
- `BoardTexture.swift` bakes the slab; `BoardScene` now draws textured board, pits, stores,
  seeds and Adinkra rim. Screenshot verified on iPhone portrait.
- Still to do in art: journey backdrops, app icon, Adinkra UI icon set (vector), lighting pass
  (SKLightNode + normal maps), reduce visible wood tile repeat, real drum audio.
- **Owner:** confirm the Canva AI-content licence position before App Store submission.

## Milestone 3 — DONE (PR #4 merged 2026-09-23)

- Riddles: `Puzzle`/`PuzzleSet`/`PuzzleGenerator` in OwareAI; 60 shipped puzzles in
  `Oware/Resources/Puzzles/puzzles.json` (regenerate with `swift run -c release oware puzzles …`);
  `PuzzleLibrary` (solved tracking in UserDefaults, daily pick); `PuzzlesView` ("Ananse's riddles");
  puzzle mode in `GameSession` (only the solution counts; wrong taps leave the board unchanged).
- Learn: `Tutorial.steps` (7 steps: welcome, sowing, capturing, chains, grand slam, feeding, winning),
  tutorial mode restricts the learner to the required move; Next / Play controls under the board.
- Rules & heritage: `HeritageView` with Rules and Heritage tabs (hero image, "it is said" phrasing).
- Home rows: Learn, Riddles, Rules & heritage. Tests: 5 puzzle tests, 6 XCUITests, screenshot spec
  covers home, board, riddles, puzzle, tutorial, rules, heritage.
- Open polish: seed-count labels touch the rim band in portrait; store labels could sit inside the
  store; puzzle hints (Nyansapo) not yet implemented; Journey (M4) next.

## Milestone 4 — DONE pending review (branch `feat/journey`, PR #5)

- `Journey.swift`: 8 chapters (Kumasi, Bonwire, Lake Bosomtwe, Techiman, Cape Coast, Makola/Accra,
  Ho/Volta, Tamale) × 3 opponents with region-appropriate names, roles, greetings, difficulty ramp
  Beginner→Grandmaster and a personality each. Stars: win 1★, ≥28 seeds 2★, ≥32 seeds 3★.
  `JourneyProgress` persists stars; a chapter unlocks when every opponent in the previous one is beaten.
- `GameMode.journey(chapter:opponent:)`; greeting shown as a hint at match start; game-over overlay
  shows stars and "Next: <opponent>". `JourneyView` lists chapters/opponents. Home row "Journey".
- One-time purchase (StoreKit 2): `StoreManager` (product `com.richardforjoe.oware.fulljourney`,
  entitlement check, restore), `UnlockView`, chapters 3–8 gated (`JourneyProgress.requiresPurchase`),
  local `Oware/Resources/Products.storekit` wired into the scheme for simulator testing, `--unlock-all`
  launch flag for tests/screenshots. **Owner:** create the same product ID in App Store Connect.
- App icon in `AppIcon.appiconset` (1024², from Canva media `MAHWDmM5VRg`). `docs/PRIVACY.md` drafted
  (needs a support email and hosting, e.g. GitHub Pages).
- Hint button (`btn-hint`, lightbulb for now; Nyansapo icon later): `AIPlayer.analyse` depth 8 / 0.9 s
  shown as the landing preview for ~2 s. Board polish: store counts behind seeds, thinner rim,
  larger wood tile, Reduce Motion → instant sowing, grand-slam convention in Settings.
- `docs/APP_STORE.md`: listing copy, keywords, IAP metadata, privacy label answer, screenshot plan.
- Not yet: cosmetic unlocks (boards, seed sets, Kente borders), chapter establishing shots, achievements,
  real drum audio, Nyansapo/Sankofa vector icons, localisation, App Store screenshots at required sizes.

## All PRs merged (2026-09-26 ~21:55) — next: `feat/pages-reports` (PR #19)

#15–#18 are in main. The Pages report workflow commit (469159c) landed on `feat/design-brief` after
#18 was merged, so PR #19 cherry-picks it onto main, tweaks the rules wording for portrait and
records this state. Site is live: https://richardforjoejnr.github.io/oware/ (index, privacy,
support); `/reports/lelu-oware/` appears once #19 merges **and** Settings ▸ Pages ▸ Source is
switched to "GitHub Actions". Remaining owner items: support email in `docs/lelu-oware/*.md`,
Apple team/App ID, secrets + `SIGNING_READY`, three tip consumables, Ghanaian cultural review,
meaning of "Lelu". Remaining polish backlog: real drum/pebble samples, kalimba loop (off by default),
retro numerals option, Journey map as backdrop, App Store screenshots.

## Pages and test reports (2026-09-26 night)

Owner asked where the published test reports were; there never were any (results were only Actions
artifacts). Now `pages.yml` deploys the docs site plus `/reports/lelu-oware/` (built by
`scripts/build-reports.py` from the latest main CI + E2E artifacts; `ci.yml` exports the xcresult
summary as JSON). **Owner: switch Settings ▸ Pages ▸ Source to "GitHub Actions".**

## Rules review (2026-09-26, owner asked "are the rules actually correct?")

Read `GameState` against Abapa and found it faithful: anticlockwise sowing skipping the origin on
every lap; capture only when the last seed lands on the opponent's row making 2 or 3, walking back
through contiguous 2s/3s and stopping at the row edge; grand slam allowed but forfeited (default),
with illegal / capture-ends-game variants; feeding obligation when the opponent's row is empty and,
if nothing can feed, the mover keeps their own seeds; 25 wins at once, empty board ends, 24–24 draws;
threefold repetition ends with each side keeping its seeds. The in-app rules text (Heritage ▸ Rules)
says the same. Added `AbapaReferenceTests`: an independent plain implementation plays 2,000 random
games against the engine and every position, store and result must agree (plus a hand-checked
capture). Existing coverage: 45 engine tests including random-playout conservation.

## Restraint pass (2026-09-26 evening, branch `feat/design-brief`, PR #18)

Owner supplied an asset pack and a direction change: wood is the identity, symbols only where they
belong, small quiet controls, 120–160 ms sow steps, a 3 % press lift instead of colour. Applied:
`wood`/`ground` from the hardwood texture, `pit` and `trough` sprites, `heroHome` (carver's bench),
darker seeds; Heritage has no carved frame and no faint carvings; HUD chips smaller and bone-coloured;
`BoardScene.press(house:)`. Later the same evening he sent the seed (now `seed1…8`), Journey chapter medallions (`Journey/chapter-*`, used in `JourneyView`), a carved icon set (`Icons/wood-*`, used on the Home menu) and panel/board sheets (reference). `--screen=journey|puzzles|heritage` opens a screen directly for screenshots. He then pointed out misalignment (bowl-like pits, store seeds spilling onto the rim under the count) and chose the board sheet: `pit`/`trough`/`seed1…8` now come from it, `BoardLayout.storeRect` is the bowl (`troughBowlFraction`), seeds pack in rows clear of the count at the bowl's end, and `BoardLayoutTests` pins seeds inside pits and bowls in both orientations. Then the opening and menu: `SplashView` (carved Ghana map `splashMap`, title, thin brass loading line, 1.5 s, skipped for test launches and cut to 0.5 s under Reduce Motion) → `HomeView` rebuilt as dark wood, title, one dominant Continue/Play plank (64 pt), a 2×2 grid of matte `WoodTile`s (New game or Riddles / Journey / New here? or Learn / More) and `WoodPlank` rows under More; red·gold·green only as tiny `Inlay` dots; `PressLift` sinks a pressed control 2 %. The map was regenerated text-free through Canva (`journey_ghana_map_clean.png`) so the splash carries no garbled labels. Landscape: the menu gets a side-by-side layout (title left, controls right) and the trough sprite is rotated for the horizontal board so the stores are the same size as in portrait; `LandscapeUITests` rotates the device, asserts houses/stores/tiles are present and tappable, and keeps screenshots. Compiler warnings cleared (BoardTexture is `@MainActor`, TipJar's task is `@ObservationIgnored` with an `isolated deinit`, PuzzleGenerator's unused `try?` discarded).

## Tip jar (2026-09-26, branch `feat/tip-jar`, stacked on #16)

The owner chose a tip jar as the only monetisation. `ios/packages/SupportKit` (shared across apps) holds
`TipJar` (StoreKit 2 consumables, remembers only a tip count) and `TipJarView` (styled by the host via
`TipJarStyle`). Lelu Oware wires it in `OwareApp` (`Tips.productIDs`), shows a "Support the maker"
row at the bottom of Settings and tests it in `testTipJarOpensFromSettingsAndUnlocksNothing`. Local
products: `Oware/Resources/Tips.storekit`. **Owner:** create the three consumables in App Store Connect
(`docs/APP_STORE.md`).

## Purchase removed (2026-09-26, branch `feat/remove-purchase`, stacked on #15)

The owner asked for the payment capability to go. `StoreManager`, `UnlockView`, `Products.storekit`, the
StoreKit scheme config, `--unlock-all`, `JourneyProgress.requiresPurchase` and `BoardTheme.requiresPurchase`
are gone; every Journey chapter is gated by play only and every board look is free. Release steps no
longer include creating an IAP product; the privacy label has no purchase line.

## Monorepo (2026-09-26, branch `chore/monorepo`, stacked on PR #14)

The repo is now a monorepo so more iOS apps can live beside this one. Layout: `ios/apps/lelu-oware/` (this
app: `project.yml`, `Oware*`, `e2e`, `.maestro`, `fastlane`, `art`, `docs`, `Makefile`),
`ios/packages/OwareEngine/` (shared rules + AI), `ios/templates/app/` + `scripts/new-app.sh`
(`make new-app NAME=… DISPLAY="…"` scaffolds a new app), root `Makefile` forwarding to `APP=lelu-oware`,
repo docs in `docs/` (`PIPELINE.md`, `MONOREPO.md`). Workflows run inside `ios/apps/lelu-oware` via
`defaults.run.working-directory`; job names (the required checks) are unchanged. `*.xcodeproj` is still
generated: `make project` at the root or in the app folder. Everything else in this file predates the
move; read old paths as relative to `ios/apps/lelu-oware/`.

## In flight on 2026-09-24 (read this first after a restart)

- **Merged today:** #6 art-rights docs, #7 Xcode automatic signing (Product ▸ Archive works), #8 simpler
  home menu (Play / Journey / New here? / More), #10 mid-game level change (tap "vs Level" above the board).
- **PR #11 merged 2026-09-24:** hero board image on Home; opponent badge/name/seeds
  strip above the board + "You" strip below; five board looks (`BoardTheme.swift`: Heritage, Evening free;
  Ebony, Cape Coast, Kente with the purchase) picked in Settings; lesson highlights the house to tap
  (pulsing gold ring) and shows step dots. Fixed a double-parent SKNode crash in `BoardScene.highlight`.
  XCUITests 10/10 locally and all four CI checks (incl. the TypeScript suite) green on merge.
  No open PRs. Next: Milestone 5 polish items below, or whatever the owner asks for.
- **PR #13 merged 2026-09-24** (Adinkra icons). **PR #14 `feat/authentic-look` (open):** the owner shared a
  mock-up and asked for a more authentic, Ghanaian, realistic look. Home now has a carved-bowl hero
  (`bowl`), gold title with Kente rules, Kente edge bands (`kenteLine`) and pill buttons (`MenuPill`:
  green Play, brown Journey / New here? / More). Board: mahogany slab (`wood`, one tile, no repeat),
  carved Kente relief frame on all four sides (`rimCarved`, tiled by `BoardTexture.band`), new hollow
  (`pit`), brown-and-cream seed sprites (`seed1…8`, 27 % larger), soft double shadow, table backdrop
  (`table`) under the theme tint, player cards with a seed glyph, and a labelled Undo / Hint / Settings
  toolbar under the board. Portrait board is wider (`BoardLayout` 3.7 cells). `--start-game` launch flag
  opens straight onto a Learner game for screenshots. Assets and Canva ids: `docs/ART_DIRECTION.md` §3b.
  Kept out on purpose (owner ruled them out earlier): coins, tab bar, friends, tournaments, online.
  **Evening update (same PR):** the owner shared reference photos of real village boards, so Heritage and
  Evening now draw a pale hand-hewn slab with fire-blackened edges, gouged hollows, grey-green nickernuts,
  two iron hinges and scratched hatch marks, on red laterite earth; Home hero is a village at sunset
  (`village`). Purchase looks (Ebony, Cape Coast, Kente) keep the carved Kente frame via
  `BoardTheme.carvedFrame` / `rustic`. Play pill lost its green fill (read as "selected" on touch).
  Assets: `docs/ART_DIRECTION.md` §3c.
  **Night update (same PR):** owner feedback — "feels like a web app", seeds "just show up", fill the
  screen with the board, drop the bottom toolbar. Done: `BoardLayout` fills its area (row pitch stretches);
  `GameView` is board + two floating glass bars (`hudChrome`: Liquid Glass on iOS 26, material before)
  with Home / opponent chip / Hint / Undo on top and You / turn text below; no bottom toolbar. Sowing is
  re-animated: seeds lift into a hovering hand (`handNode`), the hand carries them house to house and one
  seed falls per house with tumble, settle, ring puff, tick and haptic (`BoardScene.animate`). Home menu
  uses system button styles (`.glass` / `.glassProminent`, bordered before iOS 26) and system type.
  Heritage = carved amber board with Adinkra frame (`rimAdinkra`); Village = hewn scorched board.
  Assets: `docs/ART_DIRECTION.md` §3d. Apple guidance followed: immediate feedback on every tap, haptics
  tied to physical events, Reduce Motion honoured, controls kept to 44 pt, chrome hidden while playing.
- **Owner report 2026-09-26 (iPhone 16e): sowing perfect on the simulator, seeds "just appear" on the phone.** Two device-only causes fixed: Reduce Motion used to force Instant (now it only calms motion — `AppSettings.calmMotion` → `BoardScene.calmMotion`: no tumble/lift/puff, seeds still travel), and the first preference repair only fired if speed, sound *and* haptics were all in the test state, so a phone where sound had been switched back on kept Instant (repair v2, marker `preferencesRepaired.2026-09-26`, resets each independently). His phone showed Sowing speed = Slow, so the leak was not it; Reduce Motion remains the likely cause. Also added: a note under the speed picker when Reduce Motion is on, and `BoardScene.animate` un-pauses a paused SKView/scene before deciding to animate (a paused view would otherwise snap every move). Xcode's "update to recommended settings" nag quieted via `LastUpgradeCheck` in project.yml. He also reports **no sound on the phone**: `SoundPlayer` uses the `.ambient` session category, which obeys the Silent switch / Silent mode (correct for a game), and it permanently disabled itself if the first `engine.start()` failed and never restarted after an interruption — Cause confirmed: the phone was on Silent. Fixed anyway: the engine retries on each play and restarts after interruptions/route changes; Settings says sounds follow Silent mode. Then, at his request, the sounds were resynthesised as pebble-on-wood impacts: a 3 ms noise burst plus decaying wood modes (520/790/1240/2650 Hz) for a seed on bare wood (`tick`), a brighter stone-on-stone `clack` when a seed lands on others (the scene picks by house count), a scooped-handful `pickUp`, and a trough `capture` thud with a scatter of clacks; four detuned takes of each so no two drops sound identical. Real recorded samples remain the Milestone 5 upgrade path (same `Sound` cases). Pre-release tidy-ups done: `LaunchOptions` compile to no-ops outside Debug, the heritage credit names all three generators, Game Center dropped from the release checklist until v1.1, splash lengthened to 2.2 s at the owner's request.
- **Root cause of "seeds just show up" (fixed 2026-09-24 night):** `--fast-animations` was being *saved*
  into the player's real preferences (sowing speed Instant, sound and haptics off) because `@Observable`
  routes assignments in `AppSettings.init` through the observed setters. Any UI-test or screenshot run on a
  device/simulator left the app instant and silent. Now `AppSettings.testMode` overrides at read time
  (`effectiveSpeed` / `effectiveSound` / `effectiveHaptics`) and a one-time repair clears the leaked values.
  Covered by `AppSettingsTests` and `BoardSceneTimingTests` (a four-seed sowing must take over a second).
  Debug aids: `--start-game --demo-move` sows A1 two seconds after launch for screenshot bursts; `--start-game --demo-stores=N` loads a position with N seeds in each store (checked at 16 and 24: seeds stay inside the bowls, count clear at the end); `--screen=journey|puzzles|heritage` opens a screen.
- **Gotcha (2026-09-26):** running `swift test` inside a package leaves `ios/packages/<Pkg>/.swiftpm` and Xcode then
  reports "Couldn't load project … .swiftpm" / "Missing package product". Fix: `rm -rf ios/packages/*/.swiftpm`,
  regenerate the project, reopen. `make engine-test` now cleans up after itself.
- **Local gotchas learned today:** macOS has no `timeout` command; Appium hangs at session creation
  when several simulators are booted or a stale WebDriverAgent is left — shut extra sims down and
  reboot "iPhone 18 Pro Max". GitHub closes a PR whose base branch was deleted, so base PRs on main.
  If Appium then fails with `UND_ERR_HEADERS_TIMEOUT` / "Unable to start WebDriverAgent", kill
  `wdio`, `appium` and any `WebDriverAgent` xcodebuild, `xcrun simctl uninstall <udid>
  com.facebook.WebDriverAgentRunner.xctrunner`, reboot the simulator and rerun (CI is unaffected).
  Two Claude sessions were open in this checkout on 2026-09-24; use a `git worktree` for parallel work.
- **Owner's Apple ID situation:** developer.apple.com rejected Team ID 9MGS6Q2S9Q; the Xcode dev cert on
  this Mac is for rforjoe@live.co.uk / team 6YH7H8GC4R. He needs to sign in with the Apple ID that
  holds the paid membership and use that Team ID. The app runs on his iPhone from Xcode after trusting
  the developer certificate in Settings ▸ General ▸ VPN & Device Management.
- **Owner ideas from a mock-up he shared (not done, by design):** tab bar, coins, online matches,
  leaderboards, friends — online is v1.1; coins ruled out; he asked for a simple menu.

## Next steps (in order)

1. ~~Merge PR #5~~ (merged long ago; the owner merges PRs).
2. **Milestone 5 — polish & ship v1** (new branch `feat/polish`):
   - Real drum audio to replace `SoundPlayer`'s synthesised buffers (owner to source/record CC0 atumpan,
     fontomfrom samples, or approve keeping the synthesised set for v1).
   - ~~Adinkra vector icons for Undo (Sankofa) and Hint (Nyansapo)~~ — done 2026-09-24 in
     `Oware/Sources/Support/AdinkraIcons.swift` (stroked SwiftUI `Shape`s, `AdinkraGlyph` view; 3 unit tests).
     Owner to eyeball them on device; refine the bird if it reads badly.
   - ~~Cosmetic unlocks that the purchase promises~~ (no purchase any more; extra looks are optional polish).
   - App Store screenshots: iPhone 6.9" set is produced by `e2e/specs/screenshots.spec.ts` at 1320×2868;
     iPad 13" (2064×2752) captures are made locally and not committed (`e2e/screenshots-*/` is ignored,
     except the `e2e/screenshots-ipad/` reference shots). Add captions in Canva if wanted.
   - Accessibility sweep with VoiceOver on device; Dynamic Type check for the Heritage text.
3. ~~Owner decision on art rights~~ — **decided 2026-09-24: keep the Canva-generated art** (see
   `docs/ART_DIRECTION.md` §3 for the terms, obligations and provenance record).
4. **Owner-gated release steps** (`../../../docs/PIPELINE.md`): Apple secrets → `SIGNING_READY=true` → first
   TestFlight build on the next merge that changes the app; create the three tip consumables; host the
   privacy policy and add the support email; fill App Store Connect from `docs/APP_STORE.md`.
5. **v1.1 — Online** via Game Center turn-based matches (GAME_PLAN §3.1), leaderboards, achievements.

## Useful commands

```bash
make project        # regenerate Oware.xcodeproj
make engine-test    # swift test for the rules engine
make test           # app unit + XCUITest on simulator
make e2e            # Maestro flows on simulator
make e2e-ts         # TypeScript Appium suite (cd e2e && npm install first)
gh pr checks 1 -R richardforjoejnr/oware --watch
```
