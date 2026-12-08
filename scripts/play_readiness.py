#!/usr/bin/env python3
"""Google Play readiness checks for an Android app in this repo: the twin of release_readiness.py.
Fast, no Android SDK needed (runs on Linux CI in seconds).

    python3 scripts/play_readiness.py lelu-oware
    python3 scripts/play_readiness.py lelu-oware --bundle path/to/app.aab     also looks inside a built bundle
    python3 scripts/play_readiness.py lelu-oware --public                      also what going public needs

It catches what gets a build refused or an app taken down: a target version older than Play
accepts, a permission nobody explained, a debuggable or unsigned build, test switches that work in
a release, a link that is not encrypted, native code not built for 16 KB pages, a privacy policy
that is not linked in the app or does not cover Android, store text that is too long. And the
three declarations ticked when the app was made in Play Console: Developer Program Policies (no
permission that needs a form, no rank or offer words in the name, no outside payment page, no
ads library), Play App Signing (a bundle is sent, signed with the upload key Play knows, and no
key is kept in the repository) and US export laws (only Android's own, exempt encryption).

Two kinds of finding. A FAILURE stops a build going to testers. A "before going public" item is
listed but only fails with --public: the store listing's pictures, and the like.

What it cannot check, because only Play Console knows: the data safety form, the content rating
questionnaire, the target audience, and the closed test a new personal account must run (12
testers for 14 days). Those are listed at the end as a reminder.
"""
from __future__ import annotations

import argparse
import os
import pathlib
import re
import shutil
import struct
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile

ROOT = pathlib.Path(__file__).resolve().parent.parent
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"

# Play's rule for new apps and updates (docs/ANDROID.md §6): target Android 16 (API 36) since
# 31 August 2026. Raise this when Play raises it, each August.
REQUIRED_TARGET_SDK = 36

# Every permission the app may ask for, with where it is explained. A new permission fails the
# check until it is added here on purpose, with its explanation on the privacy page.
ALLOWED_PERMISSIONS = {
    "android.permission.INTERNET": "Play online",
    "android.permission.POST_NOTIFICATIONS": "riddle reminder",
    "android.permission.RECEIVE_BOOT_COMPLETED": "riddle reminder",
    "android.permission.SCHEDULE_EXACT_ALARM": "riddle reminder",
    "android.permission.WAKE_LOCK": "riddle reminder",
    "android.permission.FOREGROUND_SERVICE": "riddle reminder",
    "android.permission.ACCESS_NETWORK_STATE": "Play online",
}

# Play's limits on the store text.
TEXT_LIMITS = {"title.txt": 30, "short_description.txt": 80, "full_description.txt": 4000}

PACKAGES = {"lelu-oware": "com.richardforjoe.oware", "lelu-ludo": "com.richardforjoe.leluludo"}


class Findings:
    def __init__(self) -> None:
        self.passes: list[str] = []
        self.failures: list[str] = []
        self.later: list[str] = []

    def check(self, ok: bool, message: str) -> bool:
        (self.passes if ok else self.failures).append(message)
        return ok

    def before_public(self, ok: bool, message: str) -> bool:
        (self.passes if ok else self.later).append(message)
        return ok


def gradle_number(gradle: str, name: str) -> int | None:
    match = re.search(rf"\b{name}\s*=\s*(\d+)", gradle)
    return int(match.group(1)) if match else None


def check_gradle(found: Findings, gradle: str, package: str) -> None:
    found.check(f'applicationId = "{package}"' in gradle, f"The package name is {package} (it can never change after the first upload)")
    target = gradle_number(gradle, "targetSdk")
    found.check(target is not None and target >= REQUIRED_TARGET_SDK, f"targetSdk is at least {REQUIRED_TARGET_SDK}, the oldest Play accepts (it is {target})")
    minimum = gradle_number(gradle, "minSdk")
    found.check(minimum is not None and minimum >= 23, f"minSdk is set and not older than Android 6 (it is {minimum})")
    found.check("VERSION_CODE" in gradle, "The version code comes from the build (VERSION_CODE), so each upload has a higher one")
    found.check(re.search(r'versionName\s*=\s*"\d+\.\d+\.\d+"', gradle) is not None, "The version name is three numbers (1.2.3)")
    found.check(not re.search(r"isDebuggable\s*=\s*true", gradle), "No build type is marked debuggable by hand")
    found.check("signingConfig" in gradle, "The release build has a signing key")


def check_manifest(found: Findings, manifest: ET.Element, privacy: str) -> None:
    permissions = [p.get(ANDROID_NS + "name", "") for p in manifest.iter("uses-permission")]
    unknown = [p for p in permissions if p not in ALLOWED_PERMISSIONS]
    found.check(not unknown, f"Every permission is one the app is known to need (not known: {', '.join(unknown) or 'none'})")
    if "android.permission.INTERNET" in permissions:
        found.check("Play online" in privacy, "The privacy policy explains what Play online sends (the app uses the internet)")
    application = manifest.find("application")
    if not found.check(application is not None, "The manifest has an application"):
        return
    found.check(application.get(ANDROID_NS + "allowBackup") == "false", "allowBackup is false: saved games are not copied to another phone's cloud backup without a decision")
    found.check(application.get(ANDROID_NS + "usesCleartextTraffic") != "true", "Unencrypted (http, ws) traffic is not allowed")
    found.check(application.get(ANDROID_NS + "debuggable") is None, "The manifest does not set debuggable")
    found.check(application.get(ANDROID_NS + "icon") is not None and application.get(ANDROID_NS + "label") is not None, "The app has an icon and a name")
    found.check(application.get(ANDROID_NS + "appCategory") == "game", "The app is marked as a game")
    for kind in ("activity", "service", "receiver", "provider"):
        for component in application.iter(kind):
            name = component.get(ANDROID_NS + "name", "?")
            exported = component.get(ANDROID_NS + "exported")
            if component.find("intent-filter") is not None:
                found.check(exported is not None, f"{name} has an intent filter and says whether it is exported (Android 12 refuses to install otherwise)")
            elif kind != "activity":
                found.check(exported != "true", f"{name} is not open to other apps without an intent filter")


def check_sources(found: Findings, code: str, gradle: str, privacy_url: str) -> None:
    found.check(privacy_url in code, f"The privacy policy is linked in the app ({privacy_url})")
    # Switches for tests must not work in a build people install: any app could send them.
    for switch in ("relayURL", "onlineDemo", "demoResignAfter", "demoDropAfter"):
        reads = [line for line in code.splitlines() if re.search(rf'["\']{switch}["\']', line)]
        found.check(all("BuildConfig.DEBUG" in line for line in reads), f"The test switch {switch} is read only in debug builds")
    addresses = re.findall(r'"((?:ws|http)s?://[^"\s]+)"', code + gradle)
    plain = [a for a in addresses if a.startswith(("ws://", "http://")) and not re.search(r"//(localhost|127\.0\.0\.1|10\.0\.2\.2)", a)]
    found.check(not plain, f"Every address the app talks to is encrypted (not: {', '.join(plain) or 'none'})")
    found.check(not re.search(r"\bprintln\(", code), "No println left in the app's code")
    found.check(not re.search(r"(?i)\b(lorem ipsum|TODO: remove|FIXME before release)\b", code), "No placeholder text in the app's code")


# The three declarations ticked when the app was made in Play Console (2026-12-08): each is a
# promise in the owner's name, and each check below fails on a change that would break one.

# Developer Program Policies. Permissions Play lets an app use only after a declaration form in
# Play Console; the app uses none, and one added must wait until that form is filed.
DECLARED_PERMISSIONS = (
    "QUERY_ALL_PACKAGES", "REQUEST_INSTALL_PACKAGES", "MANAGE_EXTERNAL_STORAGE", "SCHEDULE_EXACT_ALARM",
    "USE_EXACT_ALARM", "USE_FULL_SCREEN_INTENT", "ACCESS_BACKGROUND_LOCATION", "READ_SMS", "SEND_SMS",
    "READ_CALL_LOG", "BIND_ACCESSIBILITY_SERVICE", "BIND_VPN_SERVICE", "READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO",
)
# Words Play does not allow in an app's name: rankings, prices and offers.
TITLE_BANNED = r"(?i)(#\s*1\b|\bno\.?\s*1\b|\bnumber one\b|\bbest\b|\btop\b|\bfree\b|\bnew\b|\bsale\b|\bdiscount\b|\bbonus\b|\bhot\b)"
# Claims of rank anywhere in the store text.
RANKING_CLAIMS = r"(?i)(#\s*1\b|\bnumber one\b|\bbest (oware|game|app)\b|\btop[- ]rated\b|\bmost popular\b|\baward[- ]winning\b)"
# Tips and anything else digital must go through Play's billing: no outside payment pages.
PAYMENT_PAGES = r"(?i)(paypal\.(me|com)|ko-fi\.com|buymeacoffee\.com|patreon\.com|(buy|checkout|donate)\.stripe\.com|cash\.app/|venmo\.com)"
# The store says "no ads": no advertising library may be built in.
AD_LIBRARIES = r"(?i)(play-services-ads|com\.google\.ads|applovin|unity3d\.ads|com\.unity3d\.services|ironsource|audience-network|mopub|vungle|chartboost|inmobi|admob|appodeal)"

# US export laws: only the encryption Android itself provides, which is standard and exempt:
# TLS (https, wss) through OkHttp, and the Keystore's AES for what the phone keeps. A new place
# that encrypts, or an encryption library, fails until someone decides it is still exempt.
ENCRYPTION_ALLOWED = {
    "apps/lelu-oware/src/main/kotlin/com/richardforjoe/oware/game/online/KeystoreSecrets.kt":
        "the online identity kept on the phone, with the Android Keystore's AES",
}
ENCRYPTION_USE = r"\bjavax\.crypto\b|\bCipher\.getInstance\b|\bjava\.security\.(KeyPairGenerator|Signature)\b"
CRYPTO_LIBRARIES = r"(?i)(bouncycastle|spongycastle|com\.google\.crypto\.tink|libsodium|lazysodium|sqlcipher|jasypt|wolfssl|openssl)"


def check_policies(found: Findings, permissions: list[str], code: str, build: str, title: str, text: str) -> None:
    declared = [p for p in permissions if p.rsplit(".", 1)[-1] in DECLARED_PERMISSIONS]
    found.check(not declared, f"Policies: no permission that needs a declaration form in Play Console (has: {', '.join(declared) or 'none'})")
    found.check(not re.search(TITLE_BANNED, title), f"Policies: the store name has no ranking, price or offer words ({title!r})")
    claims = re.findall(RANKING_CLAIMS, text)
    found.check(not claims, f"Policies: the store text claims no rank or award (found: {', '.join(c[0] for c in claims) or 'none'})")
    pages = sorted({m.group(0) for m in re.finditer(PAYMENT_PAGES, code)})
    found.check(not pages, f"Policies: no payment page outside Play's billing in the app (found: {', '.join(pages) or 'none'})")
    ads = sorted({m.group(0) for m in re.finditer(AD_LIBRARIES, build)})
    found.check(not ads, f"Policies: no advertising library, as the store says no ads (found: {', '.join(ads) or 'none'})")


def check_app_signing(found: Findings, fastfile: str, gradle: str, tracked: list[str]) -> None:
    found.check(re.search(r'\baab:\s*"', fastfile) is not None and not re.search(r'\bapks?(_paths)?:\s*[\["]', fastfile),"App signing: Play is sent a bundle (.aab), which Play App Signing signs for phones")
    keys = [f for f in tracked if f.lower().endswith((".jks", ".keystore", ".p12", ".pk8", ".pfx"))]
    found.check(not keys, f"App signing: no key store is kept in the repository (found: {', '.join(keys) or 'none'})")
    found.check(not re.search(r'(storePassword|keyPassword)\s*=\s*"', gradle), "App signing: key passwords come from the environment, never written in the build")


def check_export(found: Findings, sources: dict[str, str], build: str) -> None:
    using = sorted(path for path, text in sources.items() if re.search(ENCRYPTION_USE, text))
    unexplained = [p for p in using if p not in ENCRYPTION_ALLOWED]
    found.check(not unexplained, "Export: encryption only where it is known to be Android's own, exempt kind "
                                 f"(not known: {', '.join(unexplained) or 'none'})")
    libraries = sorted({m.group(0) for m in re.finditer(CRYPTO_LIBRARIES, build)})
    found.check(not libraries, f"Export: no encryption library is built in (found: {', '.join(libraries) or 'none'})")


def bundle_certificate(bundle: pathlib.Path) -> tuple[str, str] | None:
    """The owner and SHA-256 fingerprint of the key a bundle is signed with, read by keytool."""
    keytool = shutil.which("keytool") or (os.environ.get("JAVA_HOME") and str(pathlib.Path(os.environ["JAVA_HOME"]) / "bin" / "keytool"))
    if not keytool or not pathlib.Path(keytool).exists():
        return None
    out = subprocess.run([keytool, "-printcert", "-jarfile", str(bundle)], capture_output=True, text=True).stdout
    owner = re.search(r"Owner:\s*(.+)", out)
    sha = re.search(r"SHA256:\s*([0-9A-F:]+)", out)
    return (owner.group(1).strip(), sha.group(1)) if owner and sha else None


def check_upload_key(found: Findings, certificate: tuple[str, str] | None, expected: str | None) -> None:
    if not found.check(certificate is not None, "App signing: the bundle's key can be read (keytool, from a JDK)"):
        return
    owner, sha = certificate
    found.check("Android Debug" not in owner, f"App signing: the bundle is not signed with a debug key ({owner})")
    if expected:
        found.check(sha == expected, "App signing: the bundle is signed with the upload key Play knows "
                                     f"({sha[:23]}…, Play expects {expected[:23]}…)")


def elf_page_alignment(data: bytes) -> int | None:
    """The smallest alignment of a native library's loadable segments, or None if it is not ELF."""
    if data[:4] != b"\x7fELF":
        return None
    is_64, little = data[4] == 2, data[5] == 1
    order = "<" if little else ">"
    if is_64:
        phoff, = struct.unpack_from(order + "Q", data, 0x20)
        phentsize, phnum = struct.unpack_from(order + "HH", data, 0x36)
    else:
        phoff, = struct.unpack_from(order + "I", data, 0x1C)
        phentsize, phnum = struct.unpack_from(order + "HH", data, 0x2A)
    alignments = []
    for i in range(phnum):
        at = phoff + i * phentsize
        kind, = struct.unpack_from(order + "I", data, at)
        if kind != 1:   # PT_LOAD
            continue
        align, = struct.unpack_from(order + ("Q" if is_64 else "I"), data, at + (0x30 if is_64 else 0x1C))
        alignments.append(align)
    return min(alignments) if alignments else None


def check_bundle(found: Findings, bundle: pathlib.Path) -> None:
    if not found.check(bundle.is_file() and zipfile.is_zipfile(bundle), f"The bundle {bundle.name} is there and is a bundle"):
        return
    with zipfile.ZipFile(bundle) as archive:
        names = archive.namelist()
        found.check(any(n.startswith("META-INF/") and n.endswith((".RSA", ".EC", ".DSA")) for n in names), "The bundle is signed")
        found.check("base/manifest/AndroidManifest.xml" in names, "The bundle has its manifest")
        megabytes = bundle.stat().st_size / 1_000_000
        found.check(megabytes < 150, f"The bundle is well under Play's size limit ({megabytes:.1f} MB)")
        libraries = [n for n in names if n.startswith("base/lib/") and n.endswith(".so")]
        if libraries:
            abis = {n.split("/")[2] for n in libraries}
            found.check("arm64-v8a" in abis, f"Native code includes 64-bit ARM, which Play requires (has: {', '.join(sorted(abis))})")
            small = []
            for name in libraries:
                if "/arm64-v8a/" not in name and "/x86_64/" not in name:
                    continue   # the 16 KB rule is for 64-bit devices
                alignment = elf_page_alignment(archive.read(name))
                if alignment is not None and alignment < 16384:
                    small.append(f"{name} ({alignment})")
            found.check(not small, f"Every 64-bit native library is built for 16 KB memory pages (not: {', '.join(small) or 'none'})")


def tracked_files(root: pathlib.Path) -> list[str]:
    """Every file git keeps, or every file there when it is not a git checkout."""
    result = subprocess.run(["git", "-C", str(root), "ls-files"], capture_output=True, text=True)
    if result.returncode == 0:
        return result.stdout.splitlines()
    return [str(p.relative_to(root)) for p in root.rglob("*") if p.is_file() and ".git" not in p.parts]


def png_size(path: pathlib.Path) -> tuple[int, int] | None:
    data = path.read_bytes()[:24]
    return struct.unpack(">II", data[16:24]) if data[:8] == b"\x89PNG\r\n\x1a\n" else None


def check_listing(found: Findings, listing: pathlib.Path) -> None:
    for name, limit in TEXT_LIMITS.items():
        file = listing / name
        if found.check(file.is_file(), f"Store text {name} exists"):
            length = len(file.read_text().strip())
            found.check(0 < length <= limit, f"{name} is within Play's {limit} characters ({length})")
    images = listing / "images"
    icon = images / "icon.png"
    found.before_public(icon.is_file() and png_size(icon) == (512, 512), "Store icon: images/icon.png, 512 by 512")
    feature = images / "featureGraphic.png"
    found.before_public(feature.is_file() and png_size(feature) == (1024, 500), "Feature graphic: images/featureGraphic.png, 1024 by 500")
    shots = sorted((images / "phoneScreenshots").glob("*.png")) if (images / "phoneScreenshots").is_dir() else []
    found.before_public(len(shots) >= 2, f"At least two phone screenshots in images/phoneScreenshots ({len(shots)} there)")


def run(app: str, bundle: pathlib.Path | None, public: bool, root: pathlib.Path = ROOT) -> Findings:
    found = Findings()
    module = root / "android" / "apps" / app
    package = PACKAGES.get(app, "")
    gradle = (module / "build.gradle.kts").read_text()
    code = "\n".join(p.read_text() for p in sorted((module / "src" / "main").rglob("*.kt")))
    privacy_page = root / "docs" / app / "privacy.md"
    privacy = privacy_page.read_text() if privacy_page.is_file() else ""

    check_gradle(found, gradle, package)
    check_manifest(found, ET.parse(module / "src" / "main" / "AndroidManifest.xml").getroot(), privacy)
    check_sources(found, code, gradle, f"https://leluoware.com/{app}/privacy")

    found.check(bool(privacy), f"The public privacy policy exists (docs/{app}/privacy.md)")
    found.before_public("Android" in privacy, "The privacy policy says what the Android app does (it names Android)")
    resources = module / "src" / "main" / "res"
    adaptive = list(resources.glob("mipmap-anydpi*/ic_launcher.xml"))
    found.check(bool(adaptive) and "<monochrome" in adaptive[0].read_text() and "<foreground" in adaptive[0].read_text(),
                "The launcher icon is adaptive, with a foreground and a one-colour layer")
    fonts = list((resources / "font").glob("*")) if (resources / "font").is_dir() else []
    licences = list((module / "src" / "main" / "assets").rglob("*OFL*")) if fonts else ["none needed"]
    found.check(bool(licences), "A bundled font ships with its licence text")

    listing = root / "android" / "fastlane" / "metadata" / "android" / "en-GB"
    check_listing(found, listing)

    # The three declarations: every module's code and build files, as they all go into the app.
    android = root / "android"
    sources = {str(p.relative_to(android)): p.read_text() for p in sorted(android.rglob("src/main/**/*.kt"))}
    build = "\n".join(p.read_text() for p in [*android.rglob("*.gradle.kts"), *android.rglob("*.versions.toml")]
                      if "/build/" not in str(p))
    manifest = ET.parse(module / "src" / "main" / "AndroidManifest.xml").getroot()
    permissions = [p.get(ANDROID_NS + "name", "") for p in manifest.iter("uses-permission")]
    text = "\n".join((listing / n).read_text() for n in TEXT_LIMITS if (listing / n).is_file())
    title = (listing / "title.txt").read_text().strip() if (listing / "title.txt").is_file() else ""
    check_policies(found, permissions, "\n".join(sources.values()), build, title, text)
    fastfile = android / "fastlane" / "Fastfile"
    check_app_signing(found, fastfile.read_text() if fastfile.is_file() else "", gradle, tracked_files(root))
    check_export(found, sources, build)

    if bundle is not None:
        check_bundle(found, bundle)
        if bundle.is_file():
            recorded = module / "upload-certificate.sha256"
            check_upload_key(found, bundle_certificate(bundle), recorded.read_text().split()[0] if recorded.is_file() else None)
    if public:
        found.failures += found.later
        found.later = []
    return found


REMINDERS = [
    "Data safety form in Play Console (what Play online sends; no data sold; no account)",
    "Content rating questionnaire, target audience, ads declaration (no ads), app access (nothing is behind a sign-in)",
    "A new personal account: a closed test with 12 testers for 14 days in a row before production",
]


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("app", help="the app's folder name under android/apps (lelu-oware)")
    parser.add_argument("--bundle", type=pathlib.Path, help="a built .aab to look inside as well")
    parser.add_argument("--public", action="store_true", help="also fail on what going public needs")
    arguments = parser.parse_args(argv)
    found = run(arguments.app, arguments.bundle, arguments.public)
    for message in found.passes:
        print(f"  ok    {message}")
    for message in found.later:
        print(f"  later {message}  (before going public)")
    for message in found.failures:
        print(f"  FAIL  {message}")
    print("\nOnly Play Console can check:")
    for reminder in REMINDERS:
        print(f"  -     {reminder}")
    print(f"\n{len(found.passes)} passed, {len(found.later)} for later, {len(found.failures)} failed")
    return 1 if found.failures else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
