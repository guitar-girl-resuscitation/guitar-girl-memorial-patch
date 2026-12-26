package org.guitargirlresuscitation.memorial;

import android.os.SystemClock;
import android.view.View;

/** Opt-in only. The game uses absolute taps, not a locked relative mouse. */
final class PointerCaptureGuard implements Runnable {
    private final View root;
    private final boolean logging;
    private boolean queued;
    private long nextAttempt;

    PointerCaptureGuard(View root, boolean logging) {
        this.root = root;
        this.logging = logging;
    }

    void check() {
        if (root.hasPointerCapture()) requestRelease();
    }

    void requestRelease() {
        if (queued) return;
        // Let the framework finish dispatching the capture change to Unity.
        // Coalesce callbacks if an emulator immediately captures again.
        queued = root.postDelayed(this, Math.max(0L, nextAttempt - SystemClock.uptimeMillis()));
    }

    @Override public void run() {
        queued = false;
        if (!root.hasWindowFocus() || !root.hasPointerCapture()) return;
        nextAttempt = SystemClock.uptimeMillis() + 1000;
        try {
            root.releasePointerCapture();
            if (logging) RuntimeJournal.event("input pointer release requested");
        } catch (RuntimeException e) {
            if (logging) RuntimeJournal.event("input pointer release failed " + e.getClass().getSimpleName());
        }
    }

    void stop() {
        root.removeCallbacks(this);
        queued = false;
    }
}
