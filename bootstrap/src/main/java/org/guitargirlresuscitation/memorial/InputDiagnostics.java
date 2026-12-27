package org.guitargirlresuscitation.memorial;

import android.app.Activity;
import android.os.Build;
import android.view.MotionEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/** Shared opt-in window callback. Logging alone never changes event delivery. */
final class InputDiagnostics implements InvocationHandler, View.OnLayoutChangeListener, Runnable {
    private final Activity activity;
    private final Window.Callback original;
    private final View root;
    private final boolean logging;
    private final TouchRecovery recovery;
    private final PointerCaptureGuard capture;
    private int downs, ups, cancels, rejectedDowns, mouseDowns, presses, releases, overlaps;
    private boolean pending, scheduled;

    private InputDiagnostics(Activity a, boolean logging, boolean compatibility) {
        activity = a;
        original = a.getWindow().getCallback();
        this.logging = logging;
        recovery = compatibility ? new TouchRecovery(original) : null;
        root = a.getWindow().getDecorView();
        capture = compatibility && Build.VERSION.SDK_INT >= 26 ? new PointerCaptureGuard(root, logging) : null;
    }

    static void attach(Activity a, boolean logging, boolean compatibility) {
        if (!logging && !compatibility) return;
        InputDiagnostics existing = current(a);
        if (existing != null) {
            if (existing.capture != null) existing.capture.check();
            return;
        }
        // Only wrap the stock activity once, never another library's callback.
        if (a.getWindow().getCallback() != a) return;
        try {
            InputDiagnostics trace = new InputDiagnostics(a, logging, compatibility);
            Window.Callback observer = (Window.Callback) Proxy.newProxyInstance(
                    InputDiagnostics.class.getClassLoader(), new Class<?>[]{Window.Callback.class}, trace);
            a.getWindow().setCallback(observer);
            trace.root.addOnLayoutChangeListener(trace);
            if (trace.capture != null) trace.capture.check();
            trace.schedule(250);
        } catch (RuntimeException e) {
            RuntimeJournal.event("input diagnostics unavailable " + e.getClass().getSimpleName());
        }
    }

    private static InputDiagnostics current(Activity a) {
        Window.Callback callback = a.getWindow().getCallback();
        if (callback == null || !Proxy.isProxyClass(callback.getClass())) return null;
        InvocationHandler handler = Proxy.getInvocationHandler(callback);
        return handler instanceof InputDiagnostics ? (InputDiagnostics) handler : null;
    }

    static void pause(Activity a) {
        InputDiagnostics trace = current(a);
        if (trace != null) {
            if (trace.capture != null) trace.capture.stop();
            trace.cancelInterrupted();
        }
    }

    static void detach(Activity a) {
        InputDiagnostics trace = current(a);
        if (trace == null) return;
        if (trace.capture != null) trace.capture.stop();
        if (trace.recovery != null) trace.recovery.close();
        trace.root.removeCallbacks(trace);
        trace.root.removeOnLayoutChangeListener(trace);
        a.getWindow().setCallback(trace.original);
    }

    private void cancelInterrupted() {
        if (recovery != null && recovery.cancel() && logging) {
            pending = false;
            cancels++;
        }
    }

    @Override public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        String name = method.getName();
        if (name.equals("onWindowFocusChanged") && Boolean.FALSE.equals(args[0])) cancelInterrupted();
        Object result;
        if (recovery != null && name.equals("dispatchTouchEvent")) {
            MotionEvent touch = (MotionEvent) args[0];
            if (capture != null && touch.getActionMasked() == MotionEvent.ACTION_DOWN) capture.check();
            result = recovery.dispatch(touch);
        } else {
            try {
                result = method.invoke(original, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }
        if (name.equals("onPointerCaptureChanged")) {
            if (logging) RuntimeJournal.event("input capture=" + args[0] + " pending=" + pending);
            if (capture != null) {
                if (Boolean.TRUE.equals(args[0])) capture.requestRelease();
                else capture.stop();
            }
        } else if (name.equals("onWindowFocusChanged") && capture != null && Boolean.TRUE.equals(args[0])) {
            capture.check();
        }
        if (!logging) return result;
        if (name.equals("onWindowFocusChanged")) {
            RuntimeJournal.event("input focus=" + args[0] + " pending=" + pending);
            schedule(250);
        } else if (name.equals("dispatchTouchEvent") || name.equals("dispatchGenericMotionEvent")) {
            MotionEvent event = (MotionEvent) args[0];
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downs++;
                    if (pending) overlaps++;
                    pending = true;
                    if (!Boolean.TRUE.equals(result)) rejectedDowns++;
                    if (event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE) mouseDowns++;
                    break;
                case MotionEvent.ACTION_UP: ups++; pending = false; break;
                case MotionEvent.ACTION_CANCEL: cancels++; pending = false; break;
                case MotionEvent.ACTION_BUTTON_PRESS: presses++; break;
                case MotionEvent.ACTION_BUTTON_RELEASE: releases++; break;
                default: return result;
            }
            schedule(downs <= 2 ? 350 : 3000);
        }
        return result;
    }

    @Override public void onLayoutChange(View v, int l, int t, int r, int b,
                                         int oldL, int oldT, int oldR, int oldB) {
        if (oldR > oldL && oldB > oldT && (r - l != oldR - oldL || b - t != oldB - oldT))
            cancelInterrupted();
        schedule(250);
    }

    private void schedule(int delay) {
        if (logging && !scheduled) scheduled = root.postDelayed(this, delay);
    }

    private static SurfaceView surface(View v) {
        if (v instanceof SurfaceView) return (SurfaceView) v;
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) {
                SurfaceView child = surface(group.getChildAt(i));
                if (child != null) return child;
            }
        }
        return null;
    }

    @Override public void run() {
        scheduled = false;
        SurfaceView s = surface(root);
        RuntimeJournal.event("input focus=" + root.hasWindowFocus() + " split=" + activity.isInMultiWindowMode()
                + " capture=" + (Build.VERSION.SDK_INT >= 26 && root.hasPointerCapture())
                + " window=" + root.getWidth() + "x" + root.getHeight()
                + " surface=" + (s == null ? "none" : s.getWidth() + "x" + s.getHeight()
                    + " valid=" + s.getHolder().getSurface().isValid())
                + " down/up/cancel=" + downs + "/" + ups + "/" + cancels
                + " pending=" + pending + " overlap=" + overlaps + " unhandledDown=" + rejectedDowns
                + " mouseDown=" + mouseDowns + " buttons=" + presses + "/" + releases);
    }
}
