# Lelu games: iOS and Android monorepo

Native apps for iPhone and Android, with one set of tooling, CI and release lanes.

| Folder | Platform | What is in it |
|---|---|---|
| [`ios/`](ios) | **iPhone and iPad** | Swift: the apps, the Swift packages they share, the template for a new app |
| [`android/`](android) | **Android** | Kotlin: one Gradle build with the app, its rules engine and its kits |
| [`shared/`](shared/vectors/README.md) | Both | Test vectors that keep the Swift and Kotlin versions in step |
| [`docs/`](docs) | Both | Repo-wide docs, and the website's source pages |
| [`infra/`](infra) | Website | CDK app for leluoware.com (S3 + CloudFront + domain) |
| [`scripts/`](scripts) | Both | Helpers for versions, release checks and assets |

| App | iOS | Android |
|---|---|---|
| **Lelu Oware**: Ghana's game of Oware | [`ios/apps/lelu-oware`](ios/apps/lelu-oware/README.md) | [`android/apps/lelu-oware`](android/apps/lelu-oware/docs/ANDROID.md) |
| **Lelu Ludo**: Ludo as it is played in Ghana | [`ios/apps/lelu-ludo`](ios/apps/lelu-ludo/README.md) | Not started ([notes](android/apps/lelu-ludo/docs/ANDROID.md)) |
| **Lelu TroTro**: a race through Accra (in development) | [`ios/apps/lelu-trotro`](ios/apps/lelu-trotro/README.md) | Not planned yet |

## Folder structure
```
ios/
  apps/
    lelu-oware/        Lelu Oware for iPhone and iPad
    lelu-ludo/         Lelu Ludo for iPhone and iPad
  packages/            Swift code the iOS apps share
  templates/app/       Starting point for a new iOS app
android/
  apps/
    lelu-oware/        Lelu Oware for Android
    lelu-ludo/         Notes only, no app yet
  engines/             Game rules in Kotlin
  kits/                Other Kotlin code the Android apps can share
  fastlane/            Google Play upload steps
shared/                Files both platforms read
docs/                  Repo-wide docs and the website's pages
infra/site/            The website's hosting, as code
scripts/               Helper scripts
.github/workflows/     Automated tests, builds and releases
```

### Inside an iOS app (`ios/apps/lelu-oware`)
| Folder | What is in it |
|---|---|
| `Oware/Sources/` | The app's code: `App` (start-up), `Screens`, `Board` (drawing), `Game` (play, online, nearby), `Support` |
| `Oware/Resources/` | Pictures, the app icon and the riddles |
| `OwareTests/`, `OwareUITests/` | Unit tests and UI tests |
| `.maestro/`, `e2e/` | End-to-end tests (Maestro and Appium). **Android runs these too** |
| `art/` | Original artwork. **Android's pictures are made from the iOS ones** |
| `docs/` | Game plan, design, culture sources and status. Start with [STATUS.md](ios/apps/lelu-oware/docs/STATUS.md) |
| `project.yml` | Describes the Xcode project, which is generated from it |

Lelu Ludo follows the same pattern, with `LeluLudo` in place of `Oware`. It has no end-to-end tests yet.

### Inside the Android app (`android/apps/lelu-oware`)
| Folder | What is in it |
|---|---|
| `src/main/kotlin/` | The app's code: `ui` (screens), `board` (drawing), `game` (play, online), `sound`, `reminder` |
| `src/main/res/` | Pictures, sounds and fonts |
| `src/test/` | Unit and screen tests |
| `docs/` | [ANDROID.md](android/apps/lelu-oware/docs/ANDROID.md) (how it is built) and [GOOGLE_PLAY.md](android/apps/lelu-oware/docs/GOOGLE_PLAY.md) (release checklist) |

### The same thing on each platform
The two apps are written separately. The Kotlin modules mirror the Swift packages, so a change on one
side is easy to find on the other.

| What | iOS (Swift) | Android (Kotlin) |
|---|---|---|
| Oware rules and computer player | `ios/packages/OwareEngine` | `android/engines/oware-engine` |
| Ludo rules and computer player | `ios/packages/LudoEngine` | Not yet |
| Playing together (rooms, online) | `ios/packages/MatchKit` (nearby play too) | `android/kits/match-kit` |
| Tip jar | `ios/packages/SupportKit` | Not yet |

`shared/vectors` holds example games and messages with their expected results. Both platforms' tests
read them, so the rules cannot drift apart. More in [its README](shared/vectors/README.md).

### Where to look
| I want to… | Go to |
|---|---|
| Change a screen on iPhone | `ios/apps/<app>/<Name>/Sources/Screens` |
| Change a screen on Android | `android/apps/lelu-oware/src/main/kotlin/…/ui` |
| Change the rules of Oware | Both engines above, and `shared/vectors/oware` |
| Change the website, privacy or support pages | `docs/lelu-oware`, `docs/lelu-ludo` |
| See the design principles | [docs/DESIGN_PRINCIPLES.md](docs/DESIGN_PRINCIPLES.md) |
| See how online and nearby play work | [docs/ONLINE_PLAY.md](docs/ONLINE_PLAY.md), [docs/MULTIPLAYER.md](docs/MULTIPLAYER.md) |
| See the plan for Android | [docs/ANDROID.md](docs/ANDROID.md) |
| See the repo's conventions | [docs/MONOREPO.md](docs/MONOREPO.md) |

## Everyday commands

**iOS** (from the repo root)
```bash
./scripts/bootstrap.sh          # tools + generate every app's .xcodeproj
make open                       # Xcode for the default app (APP=lelu-oware)
make test                       # unit + UI tests on a simulator
make engine-test                # shared package tests
make new-app NAME=my-app DISPLAY="My App"   # start a new iOS app
```
Each app also has its own Makefile, so `cd ios/apps/lelu-oware && make test` works too.
`*.xcodeproj` files are generated, never committed: after pulling, run `make project`.

**Android** (from `android/`; needs a JDK and the Android SDK)
```bash
./gradlew test                              # every unit test
./gradlew :apps:lelu-oware:installDebug     # the app on a phone or emulator
```

## Adding an iOS app
See [docs/MONOREPO.md](docs/MONOREPO.md): scaffold, bundle id, a copy of `ci.yml` with its own job
names.

Its website (privacy, support, What's new): [docs/WEBSITE_ON_AWS.md](docs/WEBSITE_ON_AWS.md).
