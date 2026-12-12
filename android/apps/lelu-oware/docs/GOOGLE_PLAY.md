# Lelu Oware on Google Play: what was done, and what is next

The record of putting the Android app on Google Play, and the checklist from here to a public
release. The twin of [APP_STORE.md](../../../../ios/apps/lelu-oware/docs/APP_STORE.md) for the iPhone. How the Android app itself is
built is in [ANDROID.md](ANDROID.md).

Last updated 2026-12-09.

## Where things stand

| | |
|---|---|
| **Internal testing** | Live. Build 1023 published; later builds arrive from CI as drafts. |
| **Closed testing (Alpha)** | Sent to Google for review on 2026-12-09, with every declaration and the store listing. Up to about 7 days. |
| **Production** | Not yet. Needs 12+ testers in the closed test for 14 days in a row, then *Apply for production*. |
| **Pipeline** | Working. Every merge to `main` that touches `android/` uploads a new build to internal testing. |

## Links

| What | Where |
|---|---|
| Play Console, the developer account | https://play.google.com/console/u/0/developers/6738204079878224066/home |
| Lelu Oware's dashboard | https://play.google.com/console/u/0/developers/6738204079878224066/app/4972762698427313674/app-dashboard |
| Publishing overview (what is in review) | https://play.google.com/console/u/0/developers/6738204079878224066/app/4972762698427313674/publishing |
| Internal testing track | https://play.google.com/console/u/0/developers/6738204079878224066/app/4972762698427313674/tracks/4701032528910627329 |
| Closed testing track (Alpha) | https://play.google.com/console/u/0/developers/6738204079878224066/app/4972762698427313674/tracks/4700625808538647935 |
| Store listing | https://play.google.com/console/u/0/developers/6738204079878224066/app/4972762698427313674/store-listings/default/edit |
| Users and permissions (the service account) | https://play.google.com/console/u/0/developers/6738204079878224066/users-and-permissions |
| Internal test join link (for testers on the list) | https://play.google.com/apps/internaltest/4701032528910627329 |
| Closed test join link | Closed testing ▸ Alpha ▸ Testers ▸ *Join on the web* (works once the review passes) |
| Google Cloud project `oware-517123` | https://console.cloud.google.com/home/dashboard?project=oware-517123 |
| The service account | https://console.cloud.google.com/iam-admin/serviceaccounts?project=oware-517123 |
| Google Play Android Developer API | https://console.cloud.google.com/apis/library/androidpublisher.googleapis.com?project=oware-517123 |
| The pipeline's runs | https://github.com/richardforjoejnr/oware/actions/workflows/play-oware.yml |
| Repository secrets and variables | https://github.com/richardforjoejnr/oware/settings/secrets/actions |
| Privacy policy (given to Play) | https://leluoware.com/lelu-oware/privacy |
| Website (given to Play) | https://leluoware.com |
| Google's rule on 12 testers for 14 days | https://support.google.com/googleplay/android-developer/answer/14151465 |

## The facts Play knows

| | |
|---|---|
| App name | Lelu Oware |
| Package | `com.richardforjoe.oware` (fixed for ever) |
| App ID in Play Console | 4972762698427313674 |
| Developer account | 6738204079878224066, a **personal** account, declared a **trader** (EU) |
| Type, price | Game, free, no ads, no in-app purchases |
| Category | Board |
| Contact email | the one the other apps use (entered by the owner) |
| Upload key | the friends key, `CN=Lelu Oware friends builds`. SHA-256 in [`android/apps/lelu-oware/upload-certificate.sha256`](../upload-certificate.sha256) |
| App signing | Play App Signing: Google holds the key that signs what users install |
| Version codes | Play pipeline: 2000 + run number. Friends' APKs from Android CI: 1000 + run number. Version name 0.1.0 |

## Done, in order

### 1. Developer account (owner)
- [x] Google Play developer account made and paid for.
- [x] Identity verified.
- [x] Contact phone and developer phone verified by SMS (2026-12-08; the console had been stuck on *Verify phone number*).
- [x] A real Android phone signed in to the Play Console app (Google asks for this on new accounts).

### 2. The app in Play Console (2026-12-08)
- [x] App created: Lelu Oware, game, free; the three declarations ticked by the owner (Developer
  Program Policies, Play App Signing, US export laws).
- [x] First bundle uploaded by hand: the API cannot create an app or make its first upload.
- [x] Play App Signing accepted; the key that signed that bundle became the upload key.
- [x] Internal testing: release 1023 published to the testers list **Lelu Oware testers**.

### 3. Checks in the pipeline (PR #128)
`scripts/play_readiness.py` runs on every change and holds what the three declarations promise:
- [x] **Developer Program Policies:** no permission that needs a Play form, no ranking or offer
  words in the name, no outside payment page, no ads library.
- [x] **Play App Signing:** the bundle is signed by the upload key (fingerprint checked with
  `--bundle`), and no key or keystore is in the repository.
- [x] **US export laws:** encryption only where Android's own exempt kind is used (`ENCRYPTION_ALLOWED`).
- [x] `--public` also checks the store pictures and words (48 checks).

### 4. The API connection for CI (2026-12-08 to 09)
- [x] Google Cloud project **oware-517123** created.
- [x] **Google Play Android Developer API** turned on in it.
- [x] Service account **play-upload@oware-517123.iam.gserviceaccount.com** created, with a JSON key.
- [x] Invited in Play Console ▸ Users and permissions, for Lelu Oware only, with: *Release to
  testing tracks*, *Release to production*, *View app information*. Status Active.
- [x] GitHub secret `PLAY_JSON_KEY` set from the key; variable `PLAY_READY=true`.
- [x] Secrets already there from the friends' builds: `ANDROID_FRIENDS_KEYSTORE_BASE64`,
  `ANDROID_FRIENDS_KEYSTORE_PASSWORD`.
- [x] First pipeline run: build 2004 uploaded as a draft (a first try failed on a Maven Central
  rate limit and passed when run again).
- [ ] **Delete the downloaded key** `~/Downloads/oware-517123-8ae41ec3c3b0.json`. It is in GitHub now;
  a new one can be made in Google Cloud if ever needed.

### 5. App content (Policy ▸ App content), all submitted
- [x] Privacy policy: https://leluoware.com/lelu-oware/privacy
- [x] App access: everything open, no sign-in.
- [x] Ads: none. Advertising ID: not used.
- [x] Content rating (IARC questionnaire): done by the owner.
- [x] Target audience: all ages, including under 13, so the **Families policy** applies; COPPA certified by the owner.
- [x] Data safety:
  - Name: collected, optional, kept only while playing online (ephemeral), for app functionality.
  - Device or other IDs: collected, optional, for app functionality and fraud prevention.
  - Encrypted in transit; no accounts; deletion explained at the privacy URL.
- [x] Government, financial, health apps: none of these.
- [x] Trader status: yes, for this app.

### 6. Store settings and listing (PR #129)
- [x] Category Board, website https://leluoware.com, contact email.
- [x] Short and full descriptions (from the App Store text).
- [x] Icon 512 × 512, feature graphic 1024 × 500, four phone screenshots (home, game, journey,
  riddles). Kept in `android/fastlane/metadata/android/en-GB/images/`.
- [x] Every picture marked as made with AI (the art is Canva AI, see [ART_DIRECTION.md](../../../../ios/apps/lelu-oware/docs/ART_DIRECTION.md) §3).

### 7. Closed test (Alpha)
- [x] Track set up: 178 countries, testers list *Lelu Oware testers*, release 1023.
- [x] All 16 changes sent for review (2026-12-09): *Changes in review*.

## Next, in order

### A. While Google reviews the closed test (up to ~7 days)
- [ ] Collect **at least 12 testers' Gmail addresses**. Aim for 15–20, since people drop out.
- [ ] Add them: Closed testing ▸ Alpha ▸ Testers ▸ *Lelu Oware testers* (or send them to Claude to add).
- [ ] Roll out the waiting internal drafts: Internal testing ▸ the newest draft ▸ *Review release*
  ▸ *Start rollout*. Each merge to `main` makes another.
- [ ] Delete `~/Downloads/oware-517123-8ae41ec3c3b0.json`.
- [ ] Watch for email from Google Play about the review (it goes to the developer account's email).

### B. Once the closed test is approved
- [ ] Copy the closed test's join link (Alpha ▸ Testers ▸ *Join on the web*) and send it to the testers.
- [ ] Each tester opens it on their phone **signed in with the Gmail on the list**, taps *Become a
  tester*, then installs from the Play Store. Only accepted invitations count.
- [ ] Check the count under Alpha ▸ Testers.

### C. The 14 days
- [ ] Keep **12 or more testers opted in for 14 days in a row**. If the count drops below 12, the
  clock starts again.
- [ ] Ship updates during the test, and ask testers for feedback. Google asks about both when you
  apply. To send the newest build to the closed test, run the workflow by hand:
  Actions ▸ *Google Play (Lelu Oware)* ▸ *Run workflow* ▸ `promote_to` = `alpha`.
- [ ] Note what testers said and what you changed: the application asks.

### D. Apply for production
- [ ] Dashboard ▸ *Apply for production* (appears after the 14 days). Answer the questions about
  the test, the app and how it is ready. Google says it answers within about 7 days.

### E. The first public release
- [ ] Production ▸ *Countries/regions*: choose where it is sold (the closed test used 178).
- [ ] Production ▸ *Create new release*, pick the build (or run the workflow with `promote_to` =
  `production`), add release notes, *Send for review*. Review takes a few days.
- [ ] Once public: `gh variable set PLAY_RELEASE_STATUS --body completed`, so CI releases roll out
  without the draft click.
- [ ] Check *Rate Lelu Oware* opens the live listing (it already points at `play.google.com/store/apps/details?id=com.richardforjoe.oware`).
- [ ] Tell friends with the hand-installed APK to remove it once and install from Play (Play signs
  with its own key, so the two do not update each other).

## How the pipeline works

- **Workflow:** [`.github/workflows/play-oware.yml`](../../../../.github/workflows/play-oware.yml), with lanes
  in [`android/fastlane/Fastfile`](../../../fastlane/Fastfile).
- **Trigger:** a merge to `main` that changes `android/**` or `shared/vectors/**`, or *Run workflow* by hand.
- **Steps:** tests → `play_readiness.py --bundle` → signed `.aab` → fastlane `internal` lane → internal track.
- **Promoting:** *Run workflow* with `promote_to` = `alpha` (closed test) or `production`.
- **Drafts:** until the app is public, the API takes only draft releases, so each upload waits in
  Play Console for *Start rollout*. `PLAY_RELEASE_STATUS=completed` changes that afterwards.
- **Skipped** whenever `PLAY_READY` is not `true`, so it can be switched off with
  `gh variable set PLAY_READY --body false`.

| Secret or variable | What it is |
|---|---|
| `PLAY_JSON_KEY` (secret) | The service account's JSON key |
| `ANDROID_FRIENDS_KEYSTORE_BASE64`, `ANDROID_FRIENDS_KEYSTORE_PASSWORD` (secrets) | The upload key |
| `PLAY_READY` (variable) | `true` turns the workflow on |
| `PLAY_RELEASE_STATUS` (variable) | Unset = `draft`; `completed` after the first public release |

## Getting the app on your own phone

1. Be on *Lelu Oware testers* (you are).
2. Open https://play.google.com/apps/internaltest/4701032528910627329 on the phone, signed in with that Gmail.
3. *Become a tester*, then *download it on Google Play*.
4. A hand-installed APK must be removed first: it is signed with a different key.

## If something breaks

| Trouble | What to do |
|---|---|
| Pipeline fails with a 429 from Maven | Rate limit: *Re-run failed jobs*. |
| Upload refused: version code already used | A build with that number is on Play already; run the workflow again (a new run number). |
| Readiness check fails on a declaration | Something new needs a decision (a permission, a library, encryption): see `scripts/play_readiness.py`. |
| Upload refused: wrong key | The bundle was not signed by the upload key; check the two `ANDROID_FRIENDS_KEYSTORE_*` secrets. |
| Lost the upload key | Play Console ▸ App integrity ▸ *Request upload key reset* (Google can, because it holds the app-signing key). |
| Service account refused | Play Console ▸ Users and permissions: is it still Active with the three permissions? |
