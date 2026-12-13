#!/usr/bin/env python3
"""App Store readiness checks for an app in this repo. Fast, no Xcode needed (runs on Linux CI).

    python3 scripts/release_readiness.py ios/apps/lelu-oware
    python3 scripts/release_readiness.py ios/apps/lelu-ludo

Catches the things that get builds rejected or pulled: a missing or incomplete privacy manifest,
debug switches in release builds, an icon with transparency, placeholder text on the public
support and privacy pages, and so on. Exit code 1 lists every failure.
"""
import datetime
import pathlib
import plistlib
import re
import struct
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
failures: list[str] = []
passes: list[str] = []


def check(ok: bool, message: str) -> None:
    (passes if ok else failures).append(message)


def main(app_dir: str) -> int:
    app = ROOT / app_dir
    slug = app.name
    project = (app / "project.yml").read_text()
    # The app's own folder (Oware/, LeluLudo/): the one with the sources and the Info.plist.
    src = next(d for d in sorted(app.iterdir()) if (d / "Sources").is_dir() and (d / "Info.plist").exists())
    # Its code and the code of the local packages it is built from (as listed in project.yml), so one
    # app's checks never depend on another app's packages.
    packages = [(app / m).resolve() for m in re.findall(r"path:\s*(\S*packages/\w+)", project)]
    sources = list((src / "Sources").rglob("*.swift")) + [p for pkg in packages for p in (pkg / "Sources").rglob("*.swift")]
    code = "\n".join(p.read_text() for p in sources)
    collects_data = "TelemetryDeck" in project

    # 1. Privacy manifest: present, valid, no tracking, and a reason for every required-reason API used.
    manifest_path = src / "Resources" / "PrivacyInfo.xcprivacy"
    check(manifest_path.exists(), "App privacy manifest (PrivacyInfo.xcprivacy) exists")
    if manifest_path.exists():
        manifest = plistlib.loads(manifest_path.read_bytes())
        check(manifest.get("NSPrivacyTracking") is False, "Privacy manifest declares no tracking")
        declared = {d.get("NSPrivacyAccessedAPIType") for d in manifest.get("NSPrivacyAccessedAPITypes", [])}
        required = {
            "NSPrivacyAccessedAPICategoryUserDefaults": r"\bUserDefaults\b|@AppStorage",
            "NSPrivacyAccessedAPICategoryFileTimestamp": r"creationDate|modificationDate|attributesOfItem",
            "NSPrivacyAccessedAPICategorySystemBootTime": r"systemUptime|mach_absolute_time",
            "NSPrivacyAccessedAPICategoryDiskSpace": r"volumeAvailableCapacity|systemFreeSize",
            "NSPrivacyAccessedAPICategoryActiveKeyboards": r"activeInputModes",
        }
        for category, pattern in required.items():
            if re.search(pattern, code):
                check(category in declared, f"Privacy manifest gives a reason for {category.split('Category')[-1]}")
        uses_analytics = "TelemetryDeck" in project
        collected = {d.get("NSPrivacyCollectedDataType") for d in manifest.get("NSPrivacyCollectedDataTypes", [])}
        if uses_analytics:
            check("NSPrivacyCollectedDataTypeProductInteraction" in collected,
                  "Privacy manifest declares the analytics data collected")
            if re.search(r"tipPurchased|tipJar\.purchased", code):
                check("NSPrivacyCollectedDataTypePurchaseHistory" in collected,
                      "Privacy manifest declares purchase history (tip events are sent to analytics)")
    check('excludes: ["Tips.storekit"]' in project or ".storekit" not in project,
          "StoreKit test configuration is not shipped in the app")

    # 2. Info.plist and entitlements.
    info = plistlib.loads((src / "Info.plist").read_bytes())
    check(info.get("ITSAppUsesNonExemptEncryption") is False, "Export compliance answered (ITSAppUsesNonExemptEncryption = NO)")
    usage_keys = [k for k in info if k.endswith("UsageDescription")]
    check(all(str(info[k]).strip() for k in usage_keys), "Every permission prompt has a description")
    for ent_path in src.glob("*.entitlements"):
        ents = set(plistlib.loads(ent_path.read_bytes()))
        allowed = {"com.apple.developer.game-center", "com.apple.developer.associated-domains", "aps-environment"}
        check(ents <= allowed, f"Entitlements are only the expected ones ({', '.join(sorted(ents)) or 'none'})")

    # 3. Version and icon.
    m = re.search(r'MARKETING_VERSION:\s*"([^"]+)"', project)
    check(bool(m and re.fullmatch(r"\d+(\.\d+){1,2}", m.group(1))), f"Version number is valid ({m.group(1) if m else 'missing'})")
    icons = list((src / "Resources" / "Assets.xcassets" / "AppIcon.appiconset").glob("*.png"))
    check(bool(icons), "The app has an icon")
    for icon in icons:
        head = icon.read_bytes()[:33]
        width, height, _, color_type = struct.unpack(">IIBB", head[16:26])
        check(width == height == 1024, f"App icon {icon.name} is 1024×1024")
        check(color_type not in (4, 6), f"App icon {icon.name} has no transparency")

    # 4. Release builds carry no test switches, no plain-http links.
    launch = re.search(r"enum LaunchOptions \{.*?#if DEBUG\s*private static let enabled = true\s*#else\s*private static let enabled = false", code, re.S)
    check(bool(launch), "Test launch options are compiled out of release builds")
    check(not re.search(r'"http://(?!www\.apple\.com/DTDs)', code), "No plain-http links in the app")

    # 5. Public pages App Review reads.
    for page in ("privacy", "support"):
        path = ROOT / "docs" / slug / f"{page}.md"
        text = path.read_text() if path.exists() else ""
        check(bool(text), f"Public {page} page exists")
        check(not re.search(r"owner to fill|TODO|TBD|lorem", text, re.I), f"Public {page} page has no placeholders")
        check(bool(re.search(r"[\w.+-]+@[\w-]+\.[\w.]+", text)), f"Public {page} page shows a contact email")
    privacy = (ROOT / "docs" / slug / "privacy.md").read_text() if (ROOT / "docs" / slug / "privacy.md").exists() else ""
    if "TelemetryDeck" in project:
        check("TelemetryDeck" in privacy, "Privacy policy names the analytics service")
    if "game-center" in project:
        check("Game Center" in privacy, "Privacy policy covers Game Center")
    # 5.1.1(i): what nearby play sends, and to whom (the other phone, not us).
    if "NSLocalNetworkUsageDescription" in project:
        check(bool(re.search(r"nearby", privacy, re.I)) and bool(re.search(r"local network", privacy, re.I)),
              "Privacy policy covers nearby play and Local Network")
    if re.search(r'"nearby\.', code):
        check(bool(re.search(r"nearby game", privacy, re.I)), "Privacy policy lists the nearby play usage events")

    # 6. App Review guidelines that can be read from the code (see docs/APP_REVIEW.md for the rest).
    # 5.1.1(i): the privacy policy is linked inside the app, not only on the store page.
    check(bool(re.search(rf'"https://[^"]+/{slug}/privacy"', code)), "Privacy policy is linked inside the app (5.1.1(i))")
    check(bool(re.search(rf'"https://[^"]+/{slug}/support"', code)), "Support page is linked inside the app")
    # 5.1.1(i): retention, deletion and withdrawing consent are explained.
    check(bool(re.search(r"\bkeep\b.*\bmonths?\b|retain|retention", privacy, re.I)), "Privacy policy says how long data is kept (5.1.1(i))")
    check(bool(re.search(r"delet", privacy, re.I)), "Privacy policy says how to have data deleted (5.1.1(i))")
    if collects_data:   # nothing to consent to (or withdraw) when nothing is collected
        check(bool(re.search(r"switch(ing)? (it |the setting |the switch )?off|change your answer|turn the switch off", privacy, re.I)),
              "Privacy policy says how to withdraw consent (5.1.1(i))")
    else:
        check(bool(re.search(r"collects no data|does not collect|no data", privacy, re.I)), "Privacy policy says no data is collected")
        check(not re.search(r"URLSession|NWConnection|TelemetryDeck", code), "No network code, as the policy says")
    # 2.5.1: public APIs only. Apps may open their own page in Settings, never a system pane.
    check(not re.search(r'"(App-Prefs|prefs):', code), "No private Settings URLs (2.5.1)")
    # 5.1.1(ii): usage data needs consent, even when anonymous: analytics must default to off.
    if "TelemetryDeck" in project:
        check(not re.search(r'"shareUsageStats"\)\s*as\?\s*Bool\s*\?\?\s*true', code), "Usage stats are off until the player agrees (5.1.1(ii))")
    # HIG ratings: requestReview from a button may show nothing (looks broken, 2.1); link to write-review instead.
    check(not re.search(r"Button\([^)]*\)\s*\{\s*requestReview\(\)", code), "No button calls requestReview (a write-review link is used)")
    # 2.3.1(a): no hidden features that can be switched on without review: feature flags are compile-time constants.
    flags = re.search(r"enum FeatureFlags \{(.*?)\n\}", code, re.S)
    if flags:
        body = "\n".join(l for l in flags.group(1).splitlines() if not l.strip().startswith("//"))
        check(bool(re.fullmatch(r"(\s*static let \w+ = (true|false)\s*)*", body)),
              "Feature flags are compile-time constants, not remotely switchable (2.3.1)")
    # 2.5.19 (2026-10-16): no hidden, dormant or undocumented features, and nothing obfuscated or
    # loaded at run time that App Review can't see in the binary.
    hidden = re.findall(r"\b(NSClassFromString|NSSelectorFromString|dlopen|dlsym|JSContext|evaluateJavaScript)\b", code)
    check(not hidden, "No code is looked up, loaded or run at run time (2.5.19)"
          + (f": {', '.join(sorted(set(hidden)))}" if hidden else ""))
    # 2.1: no placeholder text on screen.
    shown = re.findall(r'Text\("([^"]*)"\)|Button\("([^"]*)"\)|title: "([^"]*)"', code)
    words = " ".join(w for t in shown for w in t)
    check(not re.search(r"\b(lorem|TODO|TBD|coming soon|placeholder)\b", words, re.I), "No placeholder text in the app's screens (2.1)")
    # 2.1: a linked newsletter page must not be a "sign-ups open soon" placeholder.
    if re.search(r"static let newsletter = true", code):
        news = (ROOT / "docs" / slug / "newsletter.md")
        check(news.exists() and not re.search(r'kit_form_uid:\s*""', news.read_text()), "Linked newsletter page has a live sign-up form (2.1)")
    # Launch screen (HIG launching; required for iOS apps).
    check("UILaunchScreen" in info or "UILaunchStoryboardName" in info, "A launch screen is configured")

    # 7. What App Review asks a new developer for (guideline 2.1 "Information Needed", 2026-10-09),
    #    and the store setup that has to match the binary.
    tip_ids = re.findall(r'"(com\.[\w.]+\.tip\.\w+)"', code)
    uses_gamekit = bool(re.search(r"^import GameKit", code, re.M))
    # Review notes: the answers App Review asked for, kept with the app and sent with every version.
    notes_path = app / "fastlane" / "review_notes.md"
    notes = notes_path.read_text() if notes_path.exists() else ""
    check(bool(notes), "Review notes exist (fastlane/review_notes.md)")
    for topic in ("Purpose and audience", "Setup and main features", "External services",
                  "Regional differences", "Regulated industry or third-party material"):
        check(f"**{topic}." in notes, f"Review notes answer: {topic}")
    check(not re.search(r"owner to fill|TODO|TBD|lorem", notes, re.I), "Review notes have no placeholders")
    if tip_ids:
        check("**Paid content." in notes and "In-App Purchase" in notes, "Review notes describe the In-App Purchases")
    if uses_gamekit:
        check("Game Center" in notes, "Review notes mention Game Center")
    if "TelemetryDeck" in project:
        check("TelemetryDeck" in notes, "Review notes name the analytics service")
    # 3.1.1: every tip the app sells is set up in its StoreKit configuration (and so in App Store
    # Connect, which the configuration mirrors), to be submitted with the version.
    storekit = "\n".join(p.read_text() for p in (src / "Resources").glob("*.storekit"))
    for pid in tip_ids:
        check(f'"{pid}"' in storekit, f"Tip {pid.rsplit('.', 1)[-1]} is in the StoreKit configuration")
    # Game Center: the entitlement and the code agree. A store record expecting Game Center from a
    # binary without the key is refused ("You must add the com.apple.developer.game-center key").
    ents = set().union(*(plistlib.loads(e.read_bytes()) for e in src.glob("*.entitlements")))
    check(uses_gamekit == ("com.apple.developer.game-center" in ents),
          "Game Center entitlement matches the code" + ("" if uses_gamekit else
          " (none: keep Game Center switched off on the App Store Connect version page)"))
    # 2.3.3: screenshots show the app in use, in sizes the store takes, for every device it runs on.
    shots = sorted((app / "fastlane" / "screenshots").glob("*/*.png"))
    if shots:
        # iPhone Duo (outer and inner display) screenshots are named iPhoneDuo-*; Apple requires them
        # from April 2027 (App Store Connect release notes, 2026-10-15).
        sizes = {"iPhoneDuo": {(1398, 2034), (2007, 2853)},
                 "iPhone": {(1320, 2868), (1290, 2796), (1284, 2778), (1242, 2688)},
                 "iPad": {(2064, 2752), (2048, 2732)}}
        duo_required = datetime.date.today() >= datetime.date(2027, 4, 1)
        for device, ok_sizes in sizes.items():
            mine = [p for p in shots if p.name.startswith(device + "-")]
            if device == "iPad" and '"1,2"' not in project:
                continue
            if device == "iPhoneDuo" and not (mine or duo_required):
                continue
            check(len(mine) >= 3, f"At least 3 {device} screenshots ({len(mine)})")
            for shot in mine:
                w, h = struct.unpack(">II", shot.read_bytes()[16:24])
                check((w, h) in ok_sizes or (h, w) in ok_sizes, f"Screenshot {shot.name} is a store size ({w}×{h})")
        # App Store Connect refuses screenshots with an alpha channel (2026-07-08).
        for shot in shots:
            check(shot.read_bytes()[25] not in (4, 6), f"Screenshot {shot.name} has no transparency")
        check(not any(re.search(r"splash|launch", p.name, re.I) for p in shots), "No screenshot is just the splash (2.3.3)")

    for p in passes:
        print(f"  ✓ {p}")
    for f in failures:
        print(f"  ✗ {f}")
    print(f"\n{len(passes)} passed, {len(failures)} failed")
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1] if len(sys.argv) > 1 else "ios/apps/lelu-oware"))
