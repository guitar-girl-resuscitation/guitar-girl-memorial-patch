import hashlib
import importlib.util
import json
import re
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SPEC = importlib.util.spec_from_file_location("generate_hook_targets", ROOT / "tools/generate_hook_targets.py")
GENERATOR = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(GENERATOR)


def manifest(name="8.0.0.json"):
    return json.loads((ROOT / "compatibility" / name).read_text(encoding="utf-8"))


def source(path):
    return (ROOT / path).read_text(encoding="utf-8")


class PlaylistTests(unittest.TestCase):
    def test_client_functions_are_arm64_only_and_all_used(self):
        digests = manifest()["il2cppDigests"]
        code = source("native-core/src/playlist.cpp") + source("native-core/src/song_preview.cpp")
        hooks = {item["name"] for item in digests["hooks"]}
        self.assertEqual(hooks, set(re.findall(r'name == "(ui\.playlist\.[^"]+)"', code)))
        asked = set(re.findall(r'Function\("([^"]+)"', code))
        known = {item["name"] for key in ("il2cppHooks", "il2cppDependencies") for item in manifest()[key]}
        dependencies = {item["name"] for item in digests["dependencies"]}
        self.assertEqual({name for name in asked if name.startswith("ui.playlist.")}, dependencies)
        self.assertLessEqual({name for name in asked if "." in name} - dependencies, known)
        self.assertNotIn("ui.playlist.", source("compatibility/8.0.0-armv7.json"))
        runtime = source("native-core/src/runtime_hooks.cpp")
        self.assertIn('name.starts_with("ui.playlist.")', runtime)
        self.assertIn("InitializePlaylist(il2cpp_handle, il2cpp_base)", runtime)

    def test_digest_targets_do_not_quote_client_bytes(self):
        for group in manifest()["il2cppDigests"].values():
            for item in group:
                self.assertEqual(set(item), {"name", "rva", "sha256"})
                self.assertEqual(len(bytes.fromhex(item["sha256"])), 32)

    def test_generator_accepts_a_prologue_or_a_digest_but_not_both(self):
        digest = hashlib.sha256(bytes(16)).hexdigest()
        entry = {"name": "synthetic", "rva": "0x10"}

        def generate(hooks, digests):
            with tempfile.TemporaryDirectory() as temp:
                path = Path(temp) / "manifest.json"
                path.write_text(json.dumps({"il2cppHooks": hooks, "il2cppDigests": {"hooks": digests}}))
                return GENERATOR.generate(path)

        self.assertIn("Sha256Digest{0x" + digest[:2].upper(), generate([], [{**entry, "sha256": digest}]))
        with self.assertRaises(ValueError):
            generate([], [{**entry, "sha256": "00"}])
        with self.assertRaises(ValueError):
            generate([], [{**entry, "prologue": "00" * 16}])
        with self.assertRaises(ValueError):
            generate([], [{**entry, "prologue": "00" * 16, "sha256": digest}])
        with self.assertRaises(ValueError):
            generate([{**entry, "prologue": "00" * 16}], [{**entry, "sha256": digest}])

    def test_every_text_exists_and_keeps_its_markup(self):
        panel = json.loads(source("localization/panel.json"))
        java = source("bootstrap/src/main/java/org/guitargirlresuscitation/memorial/PlaylistPanel.java")
        code = source("native-core/src/playlist.cpp")
        used = set(re.findall(r'"(playlist[A-Z]\w*)"', java + code))
        for locale, words in panel.items():
            with self.subTest(locale=locale):
                self.assertEqual(used, {key for key in words if key.startswith("playlist")})
                self.assertEqual(words["playlistCount"].count("%d"), 1)
                for key in ("playlistWelcome", "playlistHold"):
                    self.assertEqual(words[key].count("[fc4c72]"), 1)
                    self.assertEqual(words[key].count("[-]"), 1)
                    self.assertNotIn("[#img]", words[key])  # a token the game looks up; never translated
        locales = re.search(r"kLocales = \{(.*?)\};", code, re.S).group(1)
        self.assertEqual(set(re.findall(r'"([^"]+)"', locales)), set(panel))

    def test_tutorial_is_for_channel_one_with_five_songs(self):
        code = source("native-core/src/playlist.cpp")
        self.assertIn("kTutorialChannel = 1;", code)
        self.assertIn("if (channel == kTutorialChannel) StartTutorial(table, now);", code)
        self.assertIn("kTutorialSongs = 5;", source("native-core/include/ggfm/playlist_rules.hpp"))

    def test_screen_and_player_agree_on_the_preview_length(self):
        java = source("bootstrap/src/main/java/org/guitargirlresuscitation/memorial/PlaylistPanel.java")
        self.assertIn("PREVIEW_MILLIS = 7_000;", java)
        self.assertIn("kPreviewSeconds = 7.0;", source("native-core/src/song_preview.cpp"))

    def test_song_rules(self):
        compiler = shutil.which("clang++") or shutil.which("g++")
        if not compiler:
            self.skipTest("host compiler unavailable; CI runs this test")
        with tempfile.TemporaryDirectory(prefix="ggfm-playlist-") as temp:
            exe = Path(temp) / "playlist-test.exe"
            subprocess.run([compiler, "-std=c++20", "-Wall", "-Wextra", "-Werror",
                            "-I", str(ROOT / "native-core/include"),
                            str(ROOT / "native-core/tests/playlist_rules_test.cpp"), "-o", str(exe)], check=True)
            subprocess.run([str(exe)], check=True)


if __name__ == "__main__":
    unittest.main()
