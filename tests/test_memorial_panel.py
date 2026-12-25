from pathlib import Path
import json
import unittest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "bootstrap/src/main/java/org/guitargirlresuscitation/memorial"


class MemorialPanelTest(unittest.TestCase):
    def test_all_game_languages_have_complete_panel_copy(self):
        locales = json.loads((ROOT / "localization/strings.json").read_text("utf8"))["locales"]
        def unique(pairs):
            self.assertEqual(len(pairs), len(dict(pairs)), "duplicate localization key")
            return dict(pairs)

        panel = json.loads((ROOT / "localization/panel.json").read_text("utf8"), object_pairs_hook=unique)
        self.assertEqual(set(locales), set(panel))
        for key, row in panel.items():
            with self.subTest(language=key):
                self.assertEqual(set(row), set(panel["en"]))
                self.assertTrue(all(v.strip() for v in row.values()))

    def test_log_belongs_to_launcher_and_never_captures_input(self):
        activity = (JAVA / "MemorialStartupActivity.java").read_text("utf8")
        self.assertIn("home.addView(fastStartSwitch)", activity)
        self.assertIn("launcherPages[SETTINGS] = settingsScroll", activity)
        self.assertIn("settings.addView(reminders)", activity)
        for key in ("gameSettings", "networkSettings", "diagnosticsSettings", "logHint"):
            self.assertIn('copy.optString("' + key + '")', activity)
        self.assertNotIn('t("logs")', (JAVA / "MemorialPanel.java").read_text("utf8"))
        log = (JAVA / "GameLog.java").read_text("utf8")
        for flag in ("FLAG_NOT_FOCUSABLE", "FLAG_NOT_TOUCHABLE", "TYPE_APPLICATION_PANEL"):
            self.assertIn(flag, log)
        self.assertNotIn("TYPE_APPLICATION_OVERLAY", log)
        self.assertNotIn("SYSTEM_ALERT_WINDOW", (ROOT / "tools/transform_manifest.py").read_text("utf8"))

    def test_pending_and_owned_are_distinct_and_disabled(self):
        panel = (JAVA / "MemorialPanel.java").read_text("utf8")
        self.assertIn('optBoolean("canSend")', panel)
        self.assertIn('optBoolean("pendingMail")', panel)
        self.assertIn('pending?mark(t("sentMail")', panel)
        self.assertIn('t("collected")', panel)
