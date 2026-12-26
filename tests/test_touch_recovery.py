from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest


class TouchRecoveryTest(unittest.TestCase):
    @unittest.skipUnless(shutil.which("javac") and shutil.which("java"), "requires JDK")
    def test_interruption_does_not_create_clicks(self):
        package = "org.guitargirlresuscitation.memorial"
        source = Path(__file__).resolve().parents[1] / "bootstrap/src/main/java" / package.replace(".", "/")
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "Window.java").write_text("""
package android.view;
public class Window {
    public interface Callback { boolean dispatchTouchEvent(MotionEvent event); }
}
""")
            (root / "MotionEvent.java").write_text("""
package android.view;
public class MotionEvent {
    public static final int ACTION_DOWN=0, ACTION_UP=1, ACTION_CANCEL=3, ACTION_POINTER_DOWN=5;
    public static int copies;
    private int action;
    private final long start;
    public MotionEvent(int action, long start) { this.action=action; this.start=start; }
    public static MotionEvent obtainNoHistory(MotionEvent e) {
        copies++;
        return new MotionEvent(e.action, e.start);
    }
    public void recycle() { copies--; }
    public void setAction(int a) { action=a; }
    public int getActionMasked() { return action; }
    public int getDeviceId() { return 1; }
    public long getDownTime() { return start; }
}
""")
            (root / "Run.java").write_text("""
package org.guitargirlresuscitation.memorial;
import android.view.MotionEvent;
public class Run {
    public static void main(String[] args) {
        StringBuilder seen = new StringBuilder();
        TouchRecovery input = new TouchRecovery(e -> {
            seen.append(e.getActionMasked());
            return e.getDownTime() != 6;
        });
        // Long drag and multiple fingers remain a single uninterrupted gesture.
        for (int a : new int[]{0,2,5,2,6,1}) input.dispatch(new MotionEvent(a,1));
        assert seen.toString().equals("025261") && !input.cancel();
        seen.setLength(0);
        MotionEvent down = new MotionEvent(0,2);
        input.dispatch(down);
        assert input.cancel() && !input.cancel() && down.getActionMasked()==0;
        input.dispatch(new MotionEvent(1,2));
        assert seen.toString().equals("03");
        // Missing release followed by a fresh tap and a late old UP.
        seen.setLength(0);
        input.dispatch(new MotionEvent(0,3));
        input.dispatch(new MotionEvent(0,4));
        input.dispatch(new MotionEvent(1,3));
        input.dispatch(new MotionEvent(1,4));
        assert seen.toString().equals("0301");
        input.dispatch(new MotionEvent(0,5));
        input.dispatch(new MotionEvent(3,5));
        assert !input.cancel();
        assert !input.dispatch(new MotionEvent(0,6)) && !input.cancel();
        assert MotionEvent.copies==0;
    }
}
""")
            subprocess.run(["javac", "--release", "8", "-d", tmp, str(source / "TouchRecovery.java"),
                            *map(str, root.glob("*.java"))], check=True)
            subprocess.run(["java", "-ea", "-cp", tmp, package + ".Run"], check=True)
