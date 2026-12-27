"""Resource-free startup presentation regression checks."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "bootstrap/src/main/java/org/guitargirlresuscitation/memorial"


class StartupReleaseTests(unittest.TestCase):
    @unittest.skipUnless(shutil.which("javac") and shutil.which("java"), "requires JDK")
    def test_version_code_without_android_p_method(self):
        for name in ("MemorialStartupActivity.java", "UpdateController.java"):
            source = (JAVA / name).read_text(encoding="utf-8")
            self.assertIn("PackageVersion.code(info)", source)
            self.assertNotIn("getLongVersionCode(", source)
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "Build.java").write_text("""
package android.os;
public class Build { public static class VERSION { public static int SDK_INT; } }
""")
            info = root / "PackageInfo.java"
            stub = "package android.content.pm; public class PackageInfo { public int versionCode=800084;"
            info.write_text(stub + "public long getLongVersionCode(){ return 4294967300L; } }")
            (root / "Run.java").write_text("""
package org.guitargirlresuscitation.memorial;
public class Run {
    public static void main(String[] args) {
        android.os.Build.VERSION.SDK_INT = Integer.parseInt(args[0]);
        long code = PackageVersion.code(new android.content.pm.PackageInfo());
        if (code != Long.parseLong(args[1])) throw new AssertionError(code);
    }
}
""")
            compile_java = ["javac", "--release", "8", "-d", tmp]
            subprocess.run([*compile_java, str(JAVA / "PackageVersion.java"),
                            *map(str, root.glob("*.java"))], check=True)
            run = ["java", "-cp", tmp, "org.guitargirlresuscitation.memorial.Run"]
            subprocess.run([*run, "28", "4294967300"], check=True)
            # Keep the same compiled launcher helper, but remove the method
            # from the runtime class just as on an actual API 27 device.
            info.write_text(stub + "}")
            subprocess.run([*compile_java, str(info)], check=True)
            for sdk in ("24", "26", "27"):
                subprocess.run([*run, sdk, "800084"], check=True)

    def test_client_uses_unity_loader_and_process_local_transport(self):
        loader = (ROOT / "native-core/src/standalone_loader.cpp").read_text(encoding="utf-8")
        for symbol in ('"connect"', '"dlopen"', 'SystemHook(', 'SO_BINDTODEVICE'):
            self.assertNotIn(symbol, loader)
        native = (JAVA / "MemorialNative.java").read_text(encoding="utf-8")
        self.assertIn("com.unity3d.player.NativeLoader", native)
        self.assertNotIn('loadLibrary("il2cpp")', native)
        admin = (JAVA / "MemorialAdminClient.java").read_text(encoding="utf-8")
        self.assertNotIn("HttpURLConnection", admin)
        bridge = (ROOT / "native-core/src/bootstrap_jni.cpp").read_text(encoding="utf-8")
        self.assertIn("ggfm_server_start_local(", bridge)
        self.assertNotIn("ggfm_server_start(", bridge)

    def test_failure_drains_native_logs_and_keeps_export_available(self):
        startup = (JAVA / "MemorialStartupActivity.java").read_text(encoding="utf-8")
        error = startup.split('private void appendError(String line)', 1)[1].split('private void pauseMilestone', 1)[0]
        self.assertLess(error.index('drainServerLogs()'), error.index('logPumpRunning = false'))
        self.assertIn('Intent.ACTION_CREATE_DOCUMENT', startup)
        self.assertIn('exportDiagnostics(true)', startup)
        self.assertIn('diagnostics.native-drain', startup)
        self.assertIn('stage=" + startupStage', startup)

    def test_update_prompt_is_optional_and_uses_only_verified_availability(self):
        source = (JAVA / "UpdateController.java").read_text(encoding="utf-8")
        self.assertIn('if (!available || promptShown) return;', source)
        self.assertIn('.setNegativeButton(DiagnosticText.get(6), null)', source)
        self.assertIn('-> openWebsite()', source)
        self.assertIn('UpdateRules.compatible', source)
        self.assertIn('UpdateRules.gameChanged', source)
        self.assertNotIn('elapsed < 24', source)
        self.assertIn('setInstanceFollowRedirects(false)', source)

    def test_copy_uses_visible_diagnostics_and_update_failure_is_only_informational(self):
        startup = (JAVA / "MemorialStartupActivity.java").read_text(encoding="utf-8")
        self.assertIn('view -> copyDiagnostics()', startup)
        self.assertIn('newPlainText("GGFM diagnostics", visibleLog.toString())', startup)
        self.assertIn('logView.setTextIsSelectable(true)', startup)
        updates = (JAVA / "UpdateController.java").read_text(encoding="utf-8")
        self.assertIn('diagnostic.accept("[INFO] update.check: " + failure.getClass()', updates)

    def test_java_fatal_journal_preserves_platform_handler(self):
        source = (JAVA / "DiagnosticJournal.java").read_text(encoding="utf-8")
        self.assertIn('previous.uncaughtException(thread, failure)', source)
        self.assertIn('.putString("fatal_java", report).commit()', source)
        self.assertIn('report.length() > 12000', source)

    def test_banner_linker_failure_retains_actionable_diagnostics(self):
        startup = (JAVA / "MemorialStartupActivity.java").read_text(encoding="utf-8")
        self.assertIn('startupFailureDetails(failure)', startup)
        self.assertIn('failure.getMessage()', startup)
        self.assertIn('failure.getCause()', startup)
        self.assertIn('Build.SUPPORTED_ABIS', startup)
        self.assertIn('getApplicationInfo().splitSourceDirs', startup)
        self.assertNotIn('appendError("bootstrap: " + failure.getClass().getSimpleName())', startup)

    def test_guitar_is_tuned_only_by_the_final_ritual(self):
        startup = (JAVA / "MemorialStartupActivity.java").read_text(encoding="utf-8")
        terminal = (JAVA / "TerminalText.java").read_text(encoding="utf-8")
        self.assertNotIn("SIX STRINGS", startup)
        self.assertIn("AIRISUTEK PATCH LINK", startup)
        self.assertEqual(terminal.count("> tune guitar"), 1)


if __name__ == "__main__":
    unittest.main()
