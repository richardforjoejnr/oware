# App Review: what is checked automatically, and what is not

Apple's three sources, reviewed against Lelu Oware on 3 October 2026, and against the guidelines
revised on 16 October 2026 (new 2.3.14 and 2.5.19) on 21 October 2026:
[App Review Guidelines](https://developer.apple.com/app-store/review/guidelines/),
[Human Interface Guidelines](https://developer.apple.com/design/human-interface-guidelines) and
[App Review](https://developer.apple.com/distribute/app-review/) (over 40% of rejections are
guideline 2.1: crashes, placeholder content, incomplete information).

## Checked on every PR and before every release

Also checked (section 7 of the script, from App Review's 2.1 "Information Needed" request on Lelu
Ludo's first submission): review notes that answer purpose and audience, setup and features, paid
content, external services, regions and third-party material, and agree with the code (In-App
Purchase, Game Center, analytics); every tip sold is in the StoreKit configuration; the Game Center
entitlement matches GameKit use; screenshots are store sizes, three or more per device, iPad ones if
the app runs on iPad, and none is the splash.

`scripts/release_readiness.py` (CI job "App Store readiness", and the first step of App Store Release):

| Guideline | Check |
|---|---|
| 5.1.1 privacy manifest | Manifest present, no tracking, a reason for every required-reason API, tip purchases declared |
| 5.1.1(i) privacy policy | Linked inside the app (Settings), names TelemetryDeck and Game Center, says how long data is kept, how to have it deleted and how to withdraw consent; public pages have no placeholders and show a contact email |
| 5.1.1(ii) consent | Usage stats default to off (the player is asked once, after a finished game) |
| 2.1 completeness | No placeholder text on screen; a linked newsletter page has a live form; test switches compiled out of release builds; no plain-http links |
| 2.3.1(a) hidden features | Feature flags are compile-time constants, so nothing can be switched on without a new review |
| 2.5.19 hidden or dormant features | No code looked up, loaded or run at run time (`NSClassFromString`, `dlopen`, `JSContext`…) |
| Screenshot specs | No alpha channel (refused since July 2026); iPhone Duo screenshots (`iPhoneDuo-*`) are store sizes, and required from April 2027 |
| 2.5 / export | Export compliance answered; permission prompts described; only expected entitlements |
| HIG ratings | No button calls `requestReview` (it may show nothing); the Rate button opens the write-review page |
| HIG launching / icons | A launch screen is configured; the 1024 pt icon has no transparency |

`scripts/sdk_deadline.sh` (TestFlight workflows, after Xcode is chosen): warns while the build uses
an SDK older than iOS 27, and fails from 1 April 2027, when Apple requires the iOS 27 SDK. Builds and
tests run on GitHub's `xcode-27` runner, pinned to Xcode 27.0 (iOS 27.0 SDK). Moving to 27.1 or later
also brings the iPhone Duo screenshot requirement (apps built with the iOS 27.1 SDK or later), so add
`iPhoneDuo-*` screenshots in the same change.

Tests:

| Guideline | Test |
|---|---|
| 2.1 crashes | Unit, UI and E2E suites; engine fuzz tests (whole games under every rule set) |
| HIG accessibility | `AccessibilityAuditUITests`: Apple's audit (hit regions, labels, traits…) on Home, Game, Settings, the tip jar, Riddles, Journey and Rules. `ThemeContrastTests`: text colours meet WCAG AA (4.5:1) on every background |
| 5.1.1(ii) consent | `PlayerEventsTests` (off until agreed, asked once, old unasked "on" is not consent); `PrivacyConsentUITests` (asked after the first game, never twice; privacy and support links in Settings) |
| HIG colour | Nam-Nam territory rings are solid or dashed, never colour alone |

## Not automatable: check by hand before each submission

In App Store Connect:
- **Paid Apps Agreement** active (banking, tax), and new in-app purchases **attached to the version**.
- **App Privacy** label matches the privacy manifest (Usage Data ▸ Product Interaction, Identifiers ▸
  Device ID, Purchases; not linked, not tracking, Analytics).
- **Accessibility Nutrition Labels**: declare what the app supports (VoiceOver, Larger Text,
  Sufficient Contrast, Reduced Motion, Differentiate Without Color). See the HIG accessibility page.
- **Screenshots** show the app in use (2.3.3), match each device size, and fit a 4+ rating (2.3.8).
- **Review notes**: paste `ios/apps/<app>/fastlane/review_notes.md` into App Review Information ▸ Notes
  (the check keeps it complete and in line with the app), and describe anything new "with
  specificity" (2.3.1(a)); generic notes are rejected.
- **Category**: a primary category, and for Games at least one game sub-category (e.g. Board), saved.
- **Game Center** on the version page matches the app: switched **off** unless the app has the
  Game Center entitlement (the check prints which). On with no entitlement, "Add for Review" refuses.
- **Privacy Policy URL** under App Privacy, and the App Privacy answers published by an Admin.
- **Contact details** for App Review are current, with the phone number in international format
  (+44…), which App Store Connect requires since August 2026.
- **Agreements**: the Account Holder has accepted the latest Developer Program License Agreement
  (revised 13 October 2026) and the Paid Applications Schedule (Business). Without them, updates and
  new In-App Purchases can't be submitted.
- **Age rating**: the questionnaire is answered for this version, including the social media
  questions added in July 2026 (both games: no social features, no chat, no user content).
- **Creative assets** (2.3.14, product page header and search results), if used: about the app,
  suitable for all ages, no prices or discounts, no claims that can't be checked, no other apps.
- **Hidden features** (2.5.19): everything the build can do is on screen or in the review notes.
  Code behind a feature flag that is off (Lelu Oware: online play, the newsletter links) must stay
  unreachable, and switching one on is new functionality to describe in the next version's notes.

Outside App Store Connect:
- **A screen recording on a physical device** with the latest iOS, from launching the app through
  its main flow and any paid content (the tip jar). App Review asks newer developer accounts for it
  with the notes above (2.1 "Information Needed"); keep the latest one to hand.
- **Test on a real device** with the latest iOS (2.1). Simulators differ on sound, Reduce Motion and
  stored preferences.
- **TelemetryDeck**: delete usage statistics older than 12 months, as the privacy policy promises.
- **Cultural content** (1.1, HIG games: avoid stereotypes): Heritage, Journey names, Twi wording.
- **Third-party brands** (5.2.1) in any new text or art.

If a review is rejected: reply in App Store Connect's Resolution Center first; one appeal per
rejection; a bug-fix update with unrelated new issues can ship and fix those next time.

## Lelu Ludo (first submission)

The automatic checks above (`scripts/release_readiness.py ios/apps/lelu-ludo`) run for Lelu Ludo too,
through the shared workflow `reusable-app-readiness.yml`: on every Lelu Ludo PR (`ludo-ci.yml`) and
before every TestFlight upload (`testflight-ludo.yml`). By hand, before the first submission:

- **Binary:** icon 1024×1024 with no alpha; `PrivacyInfo.xcprivacy` (UserDefaults, CA92.1; nothing
  collected); `ITSAppUsesNonExemptEncryption` false; iPad allows all four orientations and
  `UIRequiresFullScreen` is false (ITMS-90474); debug launch flags only under `#if DEBUG`.
- **In the app:** Settings ▸ About links to the privacy policy and support (5.1.1(i)).
- **Website live first:** <https://leluoware.com/lelu-ludo/privacy> and
  <https://leluoware.com/lelu-ludo/support> must load before submitting (`docs/lelu-ludo/`,
  deployed by the Site workflow when merged to `main`).
- **App Store Connect:** App Privacy "Data Not Collected"; Privacy Policy URL and Support URL as
  above; age rating questionnaire all "None" (4+: "kick" is game slang, the die is not gambling).
- **Review notes (4.3(b), a crowded category):** what makes it different: Ghana house rules (back,
  side and home kicks, walls, the black-star 6), a seven-lesson tutorial on the real board, computer
  opponents at four levels, original art.
- **Cultural review (1.1):** confirm the four-loop knot used as an ornament (Mpatapo, the knot of
  reconciliation) before shipping; see `ios/apps/lelu-ludo/docs/GAME_PLAN.md`.
