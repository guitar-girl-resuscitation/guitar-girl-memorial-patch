package org.guitargirlresuscitation.memorial;

import android.view.MotionEvent;
import android.view.Window;

/** UI thread only. End an interrupted gesture without turning it into a click. */
final class TouchRecovery {
    private final Window.Callback target;
    private MotionEvent active;
    private long cancelledAt = -1;
    private int cancelledDevice;

    TouchRecovery(Window.Callback target) { this.target = target; }

    boolean dispatch(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            cancel();
            if (event.getDownTime() == cancelledAt) cancelledAt = -1;
        } else if (event.getDownTime() == cancelledAt && event.getDeviceId() == cancelledDevice) {
            // A late UP after our CANCEL must not activate a control.
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            close();
        } else if (action == MotionEvent.ACTION_DOWN ||
                (active != null && action == MotionEvent.ACTION_POINTER_DOWN)) {
            // Keep a private snapshot for CANCEL, never allocate on every MOVE.
            close();
            active = MotionEvent.obtainNoHistory(event);
        }
        boolean handled = target.dispatchTouchEvent(event);
        if (!handled && action == MotionEvent.ACTION_DOWN) close();
        return handled;
    }

    boolean cancel() {
        MotionEvent event = active;
        if (event == null) return false;
        active = null;
        cancelledAt = event.getDownTime();
        cancelledDevice = event.getDeviceId();
        try {
            event.setAction(MotionEvent.ACTION_CANCEL);
            target.dispatchTouchEvent(event);
        } finally {
            event.recycle();
        }
        return true;
    }

    void close() {
        if (active != null) active.recycle();
        active = null;
    }
}
