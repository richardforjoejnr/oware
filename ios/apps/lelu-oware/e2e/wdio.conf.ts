import { execSync } from "node:child_process";
import path from "node:path";

// Which app the suite drives: the iPhone app on a simulator (the default) or the Android app on an
// emulator (`OWARE_PLATFORM=android`). The specs are the same; helpers/board.ts is the only place
// that knows how a control is found on each.
const ANDROID = (process.env.OWARE_PLATFORM ?? "ios").toLowerCase() === "android";

// Path to the simulator build produced by `make e2e-build` (or the CI job).
const APP_PATH =
  process.env.OWARE_APP_PATH ??
  path.resolve(__dirname, "../build/Build/Products/Debug-iphonesimulator/Oware.app");

// Android: the APK Gradle builds (`./gradlew :apps:lelu-oware:assembleRelease` in android/).
const APK_PATH =
  process.env.OWARE_APK_PATH ??
  path.resolve(__dirname, "../../../../android/apps/lelu-oware/build/outputs/apk/release/lelu-oware-release.apk");

// Reuse the same simulator-picking logic as the Makefile / CI. (Not asked on Android: that run is
// on Linux, where there is no Xcode.)
const DEVICE_NAME = ANDROID
  ? ""
  : (process.env.OWARE_SIM_NAME ??
    execSync(path.resolve(__dirname, "../../../../scripts/pick-simulator.sh")).toString().trim());

// Resolve the simulator UDID (booted one preferred). Passing `appium:udid` makes the
// XCUITest driver attach to exactly this simulator and skip its own
// `xcrun --sdk iphonesimulator --show-sdk-version` probe, which has a hard-coded 15 s
// timeout and is memoised on failure, so a cold xcrun cache on a busy CI runner makes
// every session attempt in that Appium process fail.
function resolveSimulatorUdid(name: string): string | undefined {
  if (process.env.OWARE_SIM_UDID) return process.env.OWARE_SIM_UDID;
  try {
    const json = JSON.parse(
      execSync("xcrun simctl list devices available -j", { stdio: ["ignore", "pipe", "ignore"] }).toString(),
    ) as { devices: Record<string, { name: string; udid: string; state: string; isAvailable: boolean }[]> };
    const matches = Object.entries(json.devices)
      .filter(([runtime]) => runtime.includes("iOS"))
      .flatMap(([, devs]) => devs)
      .filter((d) => d.name === name && d.isAvailable);
    return (matches.find((d) => d.state === "Booted") ?? matches[0])?.udid;
  } catch {
    return undefined;
  }
}
const DEVICE_UDID = ANDROID ? undefined : resolveSimulatorUdid(DEVICE_NAME);

// Where CI has already built WebDriverAgent, Appium's helper app on the simulator. Without it Appium
// builds the helper itself inside the first session request, which takes minutes on a hosted runner.
const WDA_PATH = process.env.OWARE_WDA_PATH;

const IOS_CAPABILITIES = {
  platformName: "iOS",
  "appium:automationName": "XCUITest",
  "appium:deviceName": DEVICE_NAME,
  ...(DEVICE_UDID ? { "appium:udid": DEVICE_UDID } : {}),
  "appium:app": APP_PATH,
  "appium:newCommandTimeout": 240,
  "appium:wdaLaunchTimeout": 240_000,
  "appium:wdaConnectionTimeout": 240_000,
  // The simulator is booted before the suite, but Appium checks again and gives up after 2 min
  // by default, which a busy hosted runner can exceed.
  "appium:simulatorStartupTimeout": 300_000,
  // CI boots the simulator without a window. Unless told that is fine, Appium shuts it down and
  // boots it again with one, which costs over two minutes of the first session request.
  "appium:isHeadless": Boolean(process.env.CI),
  ...(WDA_PATH ? { "appium:usePrebuiltWDA": true, "appium:derivedDataPath": WDA_PATH } : {}),
  "appium:showXcodeLog": Boolean(process.env.CI),
  "appium:autoAcceptAlerts": true,
  "appium:noReset": false,
  "appium:processArguments": { args: ["--reset-state", "--fast-animations", "--rules=abapa"] },
};

// The emulator is started before the suite (`OWARE_ANDROID_UDID`, e.g. emulator-5554; without it
// Appium takes the only device attached).
const ANDROID_CAPABILITIES = {
  platformName: "Android",
  "appium:automationName": "UiAutomator2",
  ...(process.env.OWARE_ANDROID_UDID ? { "appium:udid": process.env.OWARE_ANDROID_UDID } : {}),
  "appium:app": APK_PATH,
  "appium:appPackage": "com.richardforjoe.oware",
  "appium:appActivity": ".MainActivity",
  "appium:newCommandTimeout": 240,
  // A hosted runner's emulator can be slow to install the helper apps and to answer the first time.
  "appium:adbExecTimeout": 120_000,
  "appium:androidInstallTimeout": 180_000,
  "appium:uiautomator2ServerInstallTimeout": 120_000,
  "appium:uiautomator2ServerLaunchTimeout": 120_000,
  "appium:appWaitDuration": 60_000,
  "appium:autoGrantPermissions": true,
  // As on iOS: every spec file starts from a freshly cleared app.
  "appium:noReset": false,
  // The launch arguments, as the intent extras `LaunchOptions` reads (MainActivity.kt): the same
  // three as `processArguments` above.
  "appium:optionalIntentArguments": "--ez resetState true --ez fastAnimations true --es rules abapa",
  // Compose's test tags are resource ids without the package in front ("house-A1"); do not add it.
  "appium:settings[disableIdLocatorAutocompletion]": true,
};

export const config: WebdriverIO.Config = {
  runner: "local",
  // On Linux, WebdriverIO would wrap each worker in a virtual display (xvfb-run) for browsers.
  // A phone needs none, and the wrapper breaks the worker's line to the runner ("write EINVAL").
  autoXvfb: false,
  specs: ["./specs/**/*.spec.ts"],
  maxInstances: 1,
  logLevel: "info",
  waitforTimeout: 10_000,
  // Session creation includes building WebDriverAgent with xcodebuild, which can take
  // several minutes on hosted CI runners. (Android: installing the app and the driver's helpers.)
  connectionRetryTimeout: 600_000,
  connectionRetryCount: 1,
  // A spec file that fails is run once more on a fresh session. Tests are independent of each other,
  // so this only absorbs CI hiccups (a simulator or WebDriverAgent that starts too slowly); a real
  // failure fails both times.
  specFileRetries: 1,
  framework: "mocha",
  mochaOpts: { timeout: 120_000 },
  // spec for the log; JUnit XML next to this file (e2e/junit-<cid>.xml, gitignored), which CI uploads
  // and scripts/build-reports.py turns into the Pages test report.
  reporters: [
    "spec",
    ["junit", { outputDir: __dirname, outputFileFormat: (o: { cid: string }) => `junit-${o.cid}.xml` }],
  ],
  // On CI the full Appium log (with xcodebuild's own output for WebDriverAgent, see showXcodeLog)
  // goes to e2e/logs/wdio-appium.log; the workflow prints its errors and uploads it when a run fails.
  services: [
    [
      "appium",
      {
        args: { relaxedSecurity: true },
        ...(process.env.CI ? { logPath: path.resolve(__dirname, "logs") } : {}),
        // On a machine busy with an emulator or a simulator Appium can take longer than the default
        // half minute to start, and every spec then fails unstarted.
        appiumStartTimeout: 180_000,
      },
    ],
  ],
  capabilities: [ANDROID ? ANDROID_CAPABILITIES : IOS_CAPABILITIES],
};
