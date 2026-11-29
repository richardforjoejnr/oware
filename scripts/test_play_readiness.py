"""Tests for play_readiness.py: each check passes on a sound app and fails on the fault it is for."""
import pathlib
import struct
import tempfile
import unittest
import xml.etree.ElementTree as ET
import zipfile

import play_readiness as pr

GRADLE = '''
android {
    defaultConfig {
        applicationId = "com.richardforjoe.oware"
        minSdk = 26
        targetSdk = 36
        versionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()
        versionName = "0.1.0"
    }
    buildTypes { release { signingConfig = signingConfigs.getByName("debug") } }
}
'''
MANIFEST = '''<manifest xmlns:android="http://schemas.android.com/apk/res/android">
  <uses-permission android:name="android.permission.INTERNET" />
  <application android:allowBackup="false" android:appCategory="game" android:icon="@mipmap/i" android:label="Lelu Oware">
    <activity android:name=".MainActivity" android:exported="true"><intent-filter/></activity>
  </application>
</manifest>'''
CODE = '''
val relayURL: String? = if (BuildConfig.DEBUG) extras?.getString("relayURL") else null
val link = "https://leluoware.com/lelu-oware/privacy"
val relay = "wss://example.execute-api.us-east-1.amazonaws.com/prod"
'''


def elf(alignment: int) -> bytes:
    """The smallest 64-bit ELF with one loadable segment of the given alignment."""
    header = bytearray(64)
    header[:6] = b"\x7fELF\x02\x01"
    struct.pack_into("<Q", header, 0x20, 64)        # where the segments are listed
    struct.pack_into("<HH", header, 0x36, 56, 1)    # one entry of 56 bytes
    segment = bytearray(56)
    struct.pack_into("<I", segment, 0, 1)           # PT_LOAD
    struct.pack_into("<Q", segment, 0x30, alignment)
    return bytes(header + segment)


class GradleChecks(unittest.TestCase):
    def failures(self, gradle: str) -> list[str]:
        found = pr.Findings()
        pr.check_gradle(found, gradle, "com.richardforjoe.oware")
        return found.failures

    def test_a_sound_build_file_passes(self):
        self.assertEqual([], self.failures(GRADLE))

    def test_an_old_target_version_fails(self):
        self.assertTrue(any("targetSdk" in f for f in self.failures(GRADLE.replace("targetSdk = 36", "targetSdk = 35"))))

    def test_another_package_name_fails(self):
        self.assertTrue(any("package name" in f for f in self.failures(GRADLE.replace("richardforjoe.oware", "example.app"))))

    def test_a_fixed_version_code_and_a_debuggable_release_fail(self):
        fixed = self.failures(GRADLE.replace('(System.getenv("VERSION_CODE") ?: "1").toInt()', "7"))
        self.assertTrue(any("version code" in f for f in fixed))
        self.assertTrue(any("debuggable" in f for f in self.failures(GRADLE + "\nisDebuggable = true")))


class ManifestChecks(unittest.TestCase):
    def failures(self, manifest: str, privacy: str = "## Play online\n") -> list[str]:
        found = pr.Findings()
        pr.check_manifest(found, ET.fromstring(manifest), privacy)
        return found.failures

    def test_a_sound_manifest_passes(self):
        self.assertEqual([], self.failures(MANIFEST))

    def test_a_permission_nobody_explained_fails(self):
        camera = MANIFEST.replace("permission.INTERNET", "permission.CAMERA")
        self.assertTrue(any("CAMERA" in f for f in self.failures(camera)))

    def test_using_the_internet_needs_the_privacy_policy_to_say_so(self):
        self.assertTrue(any("privacy policy" in f for f in self.failures(MANIFEST, privacy="nothing about it")))

    def test_backups_cleartext_and_an_unmarked_activity_fail(self):
        self.assertTrue(any("allowBackup" in f for f in self.failures(MANIFEST.replace('allowBackup="false"', 'allowBackup="true"'))))
        self.assertTrue(any("Unencrypted" in f for f in self.failures(MANIFEST.replace("<application ", '<application android:usesCleartextTraffic="true" '))))
        self.assertTrue(any("exported" in f for f in self.failures(MANIFEST.replace(' android:exported="true"', ""))))


class SourceChecks(unittest.TestCase):
    def failures(self, code: str) -> list[str]:
        found = pr.Findings()
        pr.check_sources(found, code, GRADLE, "https://leluoware.com/lelu-oware/privacy")
        return found.failures

    def test_sound_code_passes(self):
        self.assertEqual([], self.failures(CODE))

    def test_a_test_switch_read_in_a_release_fails(self):
        self.assertTrue(any("relayURL" in f for f in self.failures(CODE.replace("if (BuildConfig.DEBUG) ", ""))))

    def test_an_unencrypted_address_fails_but_the_emulators_own_does_not(self):
        self.assertTrue(any("encrypted" in f for f in self.failures(CODE + 'val a = "ws://relay.example.com"')))
        self.assertEqual([], self.failures(CODE + 'val a = "ws://10.0.2.2:8787"'))

    def test_a_missing_privacy_link_and_a_println_fail(self):
        self.assertTrue(any("privacy policy is linked" in f for f in self.failures(CODE.replace("/privacy", "/other"))))
        self.assertTrue(any("println" in f for f in self.failures(CODE + "\nprintln(1)")))


class BundleChecks(unittest.TestCase):
    def bundle(self, libraries: dict[str, bytes], signed: bool = True) -> pathlib.Path:
        path = pathlib.Path(tempfile.mkdtemp()) / "app.aab"
        with zipfile.ZipFile(path, "w") as archive:
            archive.writestr("base/manifest/AndroidManifest.xml", b"x")
            if signed:
                archive.writestr("META-INF/KEY.RSA", b"x")
            for name, data in libraries.items():
                archive.writestr(name, data)
        return path

    def failures(self, path: pathlib.Path) -> list[str]:
        found = pr.Findings()
        pr.check_bundle(found, path)
        return found.failures

    def test_the_page_alignment_is_read_from_a_library(self):
        self.assertEqual(16384, pr.elf_page_alignment(elf(16384)))
        self.assertEqual(4096, pr.elf_page_alignment(elf(4096)))
        self.assertIsNone(pr.elf_page_alignment(b"not a library"))

    def test_a_signed_bundle_with_16_kb_libraries_passes(self):
        self.assertEqual([], self.failures(self.bundle({"base/lib/arm64-v8a/libx.so": elf(16384), "base/lib/armeabi-v7a/libx.so": elf(4096)})))

    def test_a_4_kb_library_an_unsigned_bundle_and_a_missing_file_fail(self):
        self.assertTrue(any("16 KB" in f for f in self.failures(self.bundle({"base/lib/arm64-v8a/libx.so": elf(4096)}))))
        self.assertTrue(any("signed" in f for f in self.failures(self.bundle({}, signed=False))))
        self.assertTrue(any("is there" in f for f in self.failures(pathlib.Path("/nowhere/app.aab"))))

    def test_32_bit_only_native_code_fails(self):
        self.assertTrue(any("64-bit" in f for f in self.failures(self.bundle({"base/lib/armeabi-v7a/libx.so": elf(4096)}))))


class ListingChecks(unittest.TestCase):
    def listing(self, title: str = "Lelu Oware") -> pathlib.Path:
        folder = pathlib.Path(tempfile.mkdtemp())
        (folder / "title.txt").write_text(title)
        (folder / "short_description.txt").write_text("The seed game of Ghana")
        (folder / "full_description.txt").write_text("Oware.")
        return folder

    def test_text_within_the_limits_passes_and_pictures_wait_for_going_public(self):
        found = pr.Findings()
        pr.check_listing(found, self.listing())
        self.assertEqual([], found.failures)
        self.assertEqual(3, len(found.later), "the icon, the feature graphic and the screenshots")

    def test_a_title_over_30_characters_fails(self):
        found = pr.Findings()
        pr.check_listing(found, self.listing("Lelu Oware, the seed game of all Ghana"))
        self.assertTrue(any("title.txt is within" in f for f in found.failures))


class TheAppItself(unittest.TestCase):
    def test_lelu_oware_is_ready_for_testers(self):
        found = pr.run("lelu-oware", None, public=False)
        self.assertEqual([], found.failures)

    def test_going_public_asks_for_what_is_still_missing(self):
        found = pr.run("lelu-oware", None, public=True)
        self.assertEqual([], found.later)


if __name__ == "__main__":
    unittest.main()
