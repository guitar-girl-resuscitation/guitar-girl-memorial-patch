from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest


class JournalFilterTest(unittest.TestCase):
    @unittest.skipUnless(shutil.which("javac") and shutil.which("java"), "requires JDK")
    def test_pid_filter_redaction_and_audio_budget(self):
        package = "org.guitargirlresuscitation.memorial"
        src = Path(__file__).resolve().parents[1] / "bootstrap/src/main/java" / package.replace(".", "/")
        with tempfile.TemporaryDirectory() as tmp:
            test = Path(tmp) / "Run.java"
            test.write_text("""
package org.guitargirlresuscitation.memorial;
class Run {
    static JournalFilter filter = new JournalFilter(123);
    static void check(String line, String expected) {
        String actual = filter.parse(line);
        if (!java.util.Objects.equals(expected, actual)) throw new AssertionError(actual);
    }
    public static void main(String[] args) {
        check("I/GGFM    (  123): diag hello", "diag hello");
        check("I/GGFM    ( 1123): diag unrelated", null);
        check("I/GGFM: diag missing pid", null);
        check("I/GGFM-SERVER( 123): request dispatch: category=user call=userLoad",
                "request dispatch: category=user call=userLoad");
        check("E/Unity   (  123): FMOD failed to initialize output /private/file", "audio E/Unity init error");
        check("W/AudioTrack(123): failed status=-12 PRIVATE", "audio W/AudioTrack output error status=-12");
        check("E/Unity(123): Can't Find BGM Sound Resource~!! : private", "audio E/Unity resource error");
        check("E/Unity(456): audio failed", null);
        check("I/Other(123): diag hidden", null);
        if (!JournalFilter.failure("Usage: logcat [options]").equals("arguments")) throw new AssertionError();
        for (int i = 0; i < 80; i++) filter.parse("I/Unity(123): FMOD info");
        check("I/Unity(123): FMOD info", null);
        check("W/SoundPool(123): load failed", "audio W/SoundPool output error");
        for (int i = 0; i < 80; i++) filter.parse("W/AudioTrack(123): underrun");
        check("W/AudioTrack(123): underrun", null);
        check("E/Unity   (  123): error 90007", "unity error=90007");
    }
}
""", encoding="utf-8")
            subprocess.run(["javac", "--release", "8", "-d", tmp, src / "JournalFilter.java", test], check=True)
            subprocess.run(["java", "-cp", tmp, package + ".Run"], check=True)
