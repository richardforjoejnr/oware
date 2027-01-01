import unittest

import os
import subprocess
import tempfile

from next_version import (APP_PATHS, BUILD_TAGS, RELEASE_TAGS, bump, current_app, last_build, last_release, next_build,
                          notes, store_notes, titles_since)


class NextVersionTests(unittest.TestCase):
    def test_first_release(self):
        self.assertEqual(bump(None, [("feat: anything", "")]), "1.0.0")

    def test_no_changes_keeps_the_version(self):
        self.assertEqual(bump("1.2.3", []), "1.2.3")

    def test_fix_is_a_patch(self):
        self.assertEqual(bump("1.2.3", [("fix: seeds stay in the store", ""), ("docs: tidy", "")]), "1.2.4")

    def test_docs_and_chores_alone_make_no_release(self):
        quiet = [("docs: what's new page", ""), ("chore: tidy", ""), ("ci: faster runs", ""), ("test: more cases", "")]
        self.assertEqual(bump("1.2.3", quiet), "1.2.3")
        self.assertEqual(notes(quiet), "")

    def test_a_beta_never_reuses_the_released_version(self):
        self.assertEqual(bump("1.2.3", [("chore: bump a package", "")], for_build=True), "1.2.4")
        self.assertEqual(bump("1.2.3", [], for_build=True), "1.2.3", "nothing new: nothing to build")

    def test_breaking_change_in_a_chore_still_counts(self):
        self.assertEqual(bump("1.2.3", [("chore!: drop iOS 17", "")]), "2.0.0")

    def test_feature_is_a_minor(self):
        self.assertEqual(bump("1.2.3", [("fix: x", ""), ("feat(journey): new chapter", "")]), "1.3.0")

    def test_breaking_is_a_major(self):
        self.assertEqual(bump("1.2.3", [("feat!: online play", "")]), "2.0.0")
        self.assertEqual(bump("1.2.3", [("refactor: saves", "BREAKING CHANGE: old saves reset")]), "2.0.0")

    def test_breaking_change_with_a_hyphen(self):
        self.assertEqual(bump("1.2.3", [("fix: saves", "BREAKING-CHANGE: old saves reset")]), "2.0.0")
        self.assertEqual(bump("1.2.3", [("docs: tidy", "BREAKING-CHANGE: links moved")]), "2.0.0")

    def test_titles_without_the_convention_count_as_a_patch(self):
        self.assertEqual(bump("1.2.3", [("Accessibility: VoiceOver", "")]), "1.2.4")

    def test_capitalised_types_from_before_the_convention(self):
        old = [("Docs: App Store text up to date", ""), ("CI signing: profile for the app target", "")]
        self.assertEqual(bump("1.2.3", old[:1]), "1.2.3", "Docs: is still docs")
        self.assertEqual(bump("1.2.3", [("Feat: journey", "")]), "1.3.0")
        text = notes(old + [("Accessibility: VoiceOver", ""), ("Fix: rings", "")])
        self.assertNotIn("App Store text", text)
        self.assertIn("Fixed:\n- Rings", text)
        self.assertIn("- CI signing: profile for the app target", text, "unknown types keep the whole title")
        self.assertIn("- Accessibility: VoiceOver", text)

    def test_notes_group_by_kind(self):
        text = notes([("feat: riddle streak", ""), ("fix(board): rings", ""), ("refactor: saves", ""), ("chore: tidy", "")])
        self.assertIn("New:\n- Riddle streak", text)
        self.assertIn("Fixed:\n- Rings", text)
        self.assertIn("Also:\n- Saves", text)
        self.assertNotIn("Tidy", text, "chores are not release notes")


    def test_notes_fit_testflight(self):
        text = notes([(f"fix: change number {i} with a fairly long description", "") for i in range(200)])
        self.assertLessEqual(len(text), 3600)
        self.assertTrue(text.endswith("…and more"))


    def test_store_notes_list_only_what_players_notice(self):
        text = store_notes([("feat: riddle streak", ""), ("fix(board): rings", ""), ("perf: faster AI", ""),
                            ("refactor: saves", ""), ("chore: tidy", ""), ("Milestone 2: core", "")])
        self.assertEqual(text, "- Riddle streak\n- Rings\n- Faster AI")

    def test_store_notes_are_never_empty(self):
        self.assertEqual(store_notes([("refactor: saves", ""), ("ci: cache", "")]), "Small fixes and improvements.")

    def test_store_notes_fit_the_app_store(self):
        text = store_notes([(f"fix: change number {i} with a fairly long description", "") for i in range(200)])
        self.assertLessEqual(len(text), 4000)
        self.assertTrue(text.endswith("…and more"))


class PerAppTests(unittest.TestCase):
    """Two apps in one repository: each counts only the changes to its own files."""

    def test_the_app_comes_from_the_folder_or_the_flag(self):
        self.assertEqual(current_app([], "/repo/ios/apps/lelu-oware"), "lelu-oware")
        self.assertEqual(current_app([], "/repo/ios/apps/lelu-ludo/fastlane"), "lelu-ludo")
        self.assertEqual(current_app(["--app=lelu-ludo"], "/repo"), "lelu-ludo")
        self.assertIsNone(current_app([], "/repo"), "the whole repository, as before")
        self.assertIsNone(current_app([], "/repo/ios/apps/unknown"))

    def test_a_ludo_change_never_counts_for_oware(self):
        with tempfile.TemporaryDirectory() as repo:
            def run(*args):
                subprocess.run(["git", *args], cwd=repo, check=True, capture_output=True)
            run("init", "-q", "-b", "main")
            run("config", "user.email", "t@example.com"); run("config", "user.name", "T")
            for path, title in [("ios/apps/lelu-oware/a.txt", "fix: oware board"),
                                ("ios/apps/lelu-ludo/b.txt", "feat: ludo dice"),
                                ("ios/packages/SupportKit/c.txt", "fix: tip jar"),
                                ("docs/d.txt", "docs: readme")]:
                os.makedirs(os.path.join(repo, os.path.dirname(path)), exist_ok=True)
                with open(os.path.join(repo, path), "w") as f:
                    f.write(title)
                run("add", path); run("commit", "-q", "-m", title)
            here = os.getcwd()
            os.chdir(repo)
            try:
                oware = [t for t, _ in titles_since(None, APP_PATHS["lelu-oware"])]
                ludo = [t for t, _ in titles_since(None, APP_PATHS["lelu-ludo"])]
                everything = [t for t, _ in titles_since(None)]
            finally:
                os.chdir(here)
            self.assertEqual(oware, ["fix: tip jar", "fix: oware board"])
            # SupportKit is Lelu Oware's until Lelu Ludo uses it: its changes stay out of Ludo's notes.
            self.assertEqual(ludo, ["feat: ludo dice"], "an Oware-only package does not count for Ludo")
            self.assertEqual(len(everything), 4)
            self.assertEqual(bump("1.0.0", [(t, "") for t in oware]), "1.0.1", "Ludo's feat does not make Oware 1.1.0")

    def test_another_apps_feature_that_tidies_our_makefile_does_not_count(self):
        with tempfile.TemporaryDirectory() as repo:
            def run(*args):
                subprocess.run(["git", *args], cwd=repo, check=True, capture_output=True)
            run("init", "-q", "-b", "main")
            run("config", "user.email", "t@example.com"); run("config", "user.name", "T")
            run("commit", "-q", "--allow-empty", "-m", "chore: first")
            # Merged the way GitHub does it: the PR title is the merge commit's body.
            for branch, title, files in [
                ("trotro", "feat(trotro): a third game", ["ios/apps/lelu-trotro/App.swift", "ios/apps/lelu-oware/Makefile"]),
                ("board", "fix: oware board", ["ios/apps/lelu-oware/Board.swift", "ios/apps/lelu-oware/Makefile"]),
            ]:
                run("switch", "-q", "-c", branch)
                for f in files:
                    path = os.path.join(repo, f)
                    os.makedirs(os.path.dirname(path), exist_ok=True)
                    with open(path, "a") as out:
                        out.write(title)
                run("add", "."); run("commit", "-q", "-m", "work")
                run("switch", "-q", "main")
                run("merge", "-q", "--no-ff", branch, "-m", f"Merge pull request #1 from x/{branch}", "-m", title)
            here = os.getcwd()
            os.chdir(repo)
            try:
                oware = [t for t, _ in titles_since(None, APP_PATHS["lelu-oware"])]
            finally:
                os.chdir(here)
            self.assertEqual(oware, ["fix: oware board"])

    def test_changes_from_before_the_move_under_ios_still_count(self):
        for app, paths in APP_PATHS.items():
            self.assertIn(f"ios/apps/{app}", paths)
            self.assertIn(f"apps/{app}", paths, "PRs merged before the move are in the history under the old path")

    def test_each_app_counts_from_its_own_release_tags(self):
        with tempfile.TemporaryDirectory() as repo:
            def run(*args):
                subprocess.run(["git", *args], cwd=repo, check=True, capture_output=True)
            run("init", "-q", "-b", "main")
            run("config", "user.email", "t@example.com"); run("config", "user.name", "T")
            run("commit", "-q", "--allow-empty", "-m", "first")
            for tag in ["oware-v1.2.0", "oware-v1.10.0", "ludo-v1.0.0", "build/ludo-1.0.0-202610051920", "oware-vnext", "v9.0.0"]:
                run("tag", tag)
            here = os.getcwd()
            os.chdir(repo)
            try:
                self.assertEqual(last_release(RELEASE_TAGS["lelu-oware"]), "oware-v1.10.0", "newest by version, not by text")
                self.assertEqual(last_release(RELEASE_TAGS["lelu-ludo"]), "ludo-v1.0.0")
                self.assertIsNone(last_release("other-v"))
            finally:
                os.chdir(here)

    def test_every_build_gets_a_version_of_its_own(self):
        self.assertEqual(next_build("1.1.0", None), "1.1.0", "the first build of a release")
        self.assertEqual(next_build("1.1.0", "1.1.0"), "1.1.1", "1.1.0 is taken: the next patch")
        self.assertEqual(next_build("1.1.0", "1.1.4"), "1.1.5")
        self.assertEqual(next_build("2.0.0", "1.1.4"), "2.0.0", "a breaking change still jumps")
        self.assertEqual(next_build("1.2.0", "1.1.10"), "1.2.0", "compared as numbers, not text")

    def test_the_newest_build_per_app_old_and_new_tags(self):
        with tempfile.TemporaryDirectory() as repo:
            def run(*args):
                subprocess.run(["git", *args], cwd=repo, check=True, capture_output=True)
            run("init", "-q", "-b", "main")
            run("config", "user.email", "t@example.com"); run("config", "user.name", "T")
            run("commit", "-q", "--allow-empty", "-m", "first")
            for tag in ["build/1.0.0-202610102016", "build/1.0.8", "build/oware-1.0.9", "build/oware-1.0.10",
                        "build/ludo-1.0.0-202610051920", "build/ludo-1.1.0-202610251429", "build/ludo-oops"]:
                run("tag", tag)
            here = os.getcwd()
            os.chdir(repo)
            try:
                self.assertEqual(last_build(BUILD_TAGS["lelu-oware"]), "1.0.10", "Ludo's tags never count for Oware")
                self.assertEqual(last_build(BUILD_TAGS["lelu-ludo"]), "1.1.0")
                self.assertIsNone(last_build(("build/other-",)))
                subprocess.run(["git", "tag", "-d", "build/oware-1.0.9", "build/oware-1.0.10"], check=True, capture_output=True)
                self.assertEqual(last_build(BUILD_TAGS["lelu-oware"]), "1.0.8", "builds from before the app name was in the tag")
            finally:
                os.chdir(here)


if __name__ == "__main__":
    unittest.main()
