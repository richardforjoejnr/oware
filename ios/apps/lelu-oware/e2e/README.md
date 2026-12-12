# TypeScript end-to-end tests (Appium + WebdriverIO)

Black-box UI tests written in TypeScript against the iOS Simulator. They sit alongside the
Maestro YAML flows in `../.maestro` (quick smoke checks) and the XCUITest target (developer tests).

```bash
cd e2e
npm install                     # installs Appium 3, the XCUITest driver (from package.json) and WebdriverIO
make -C .. e2e-build            # builds the simulator app into ../build
npm test                        # runs specs/**/*.spec.ts
```

## On Android

The same specs drive the Android app (`android/apps/lelu-oware`) on an emulator, with Appium's
UiAutomator2 driver. Nothing here needs a Mac.

```bash
(cd ../../../../android && ./gradlew :apps:lelu-oware:assembleRelease)   # the APK
cd e2e
npm install                     # also installs the UiAutomator2 driver (from package.json)
OWARE_PLATFORM=android npm test # needs ANDROID_HOME, JAVA_HOME and a running emulator
```

Set `OWARE_ANDROID_UDID` (for example `emulator-5556`) when more than one device is attached, and
`OWARE_APK_PATH` for a different build. The launch arguments go in as intent extras
(`resetState`, `fastAnimations`, `rules`), and every spec file starts from a cleared app, as on iOS.

`./run-android-emulator.sh` runs everything CI runs on the emulator in one go (`android-ci.yml`):
the Maestro flows for Android (`../.maestro/run-android.sh`), these specs, and the online demo
flow on a debug build.

**`game.spec.ts` does not pass on Android yet**, and CI leaves it out there (`--exclude` in
`run-android-emulator.sh`): three of its four tests read how many seeds a house holds, and nothing
outside the Android app can read that today (see the second point below). `home.spec.ts` passes.

`helpers/board.ts` is the only place that knows the two platforms apart:

- A control is found by accessibility id on iOS and by resource id on Android (Compose makes it
  from the same `testTag`, with no package name in front).
- A house's value ("4 seeds") is the element's `value` on iOS and its `text` on Android. Compose's
  `stateDescription`, which is what TalkBack reads, has no attribute in UiAutomator2, so the
  value comes back empty on Android today. (Giving the seeds as the house's semantic text as well
  was tried and still read empty, with the content description in place.)
- A control scrolled out of view exists on iOS and does not on Android, so `openMore` and
  `tapBelow` scroll down to look for it there.

Selectors use accessibility identifiers (`$("~house-A1")`), never text or coordinates.
Set `OWARE_SIM_NAME` (or `OWARE_SIM_UDID`) to target a specific simulator, or `OWARE_APP_PATH` for a different build.
The config resolves the simulator's UDID and passes `appium:udid`, so Appium attaches to the booted
simulator instead of probing Xcode for an SDK version (a 15 s, non-configurable timeout that is flaky on CI).
