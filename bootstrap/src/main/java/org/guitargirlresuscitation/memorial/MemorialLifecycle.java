package org.guitargirlresuscitation.memorial;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

import java.util.concurrent.atomic.AtomicBoolean;
import java.lang.ref.WeakReference;

/** Flushes the transactional store whenever the app leaves the foreground. */
final class MemorialLifecycle implements Application.ActivityLifecycleCallbacks {
    private static final MemorialLifecycle INSTANCE = new MemorialLifecycle();
    private final AtomicBoolean registered = new AtomicBoolean();
    private int startedActivities;
    private static WeakReference<Activity> gameActivity = new WeakReference<>(null);

    static Activity gameActivity() { return gameActivity.get(); }

    static void register(Application application) {
        if (INSTANCE.registered.compareAndSet(false, true)) {
            application.registerActivityLifecycleCallbacks(INSTANCE);
        }
    }

    @Override public synchronized void onActivityStarted(Activity activity) {
        startedActivities += 1;
    }

    @Override public synchronized void onActivityStopped(Activity activity) {
        if (activity == gameActivity.get() && !activity.isChangingConfigurations()) {
            LilyNotifications.foreground(false);
        }
        startedActivities = Math.max(0, startedActivities - 1);
        if (startedActivities == 0 && !activity.isChangingConfigurations()) {
            new Thread(MemorialNative::prepareShutdown, "ggfm-flush").start();
        }
    }

    @Override public void onActivityCreated(Activity activity, Bundle state) {
        RuntimeJournal.event("activity created " + activity.getClass().getSimpleName());
    }
    @Override public void onActivityResumed(Activity activity) {
        RuntimeJournal.event("activity resumed " + activity.getClass().getSimpleName());
        if (activity.getClass().getName().equals("com.google.firebase.MessagingUnityPlayerActivity")) {
            // Opening the launcher or failing bootstrap must not skip the first intro.
            // Keep this separate from fast_start so a manual choice always wins.
            android.content.SharedPreferences prefs = activity.getSharedPreferences("ggfm_startup_options", 0);
            if (!prefs.getBoolean("unity_started", false)) {
                prefs.edit().putBoolean("unity_started", true).apply();
            }
            gameActivity = new WeakReference<>(activity);
            AudioDiagnostics.resume(activity);
            LilyNotifications.foreground(true);
            GameLog.attach(activity);
            InputDiagnostics.attach(activity, GameLog.enabled(activity), prefs.getBoolean("emulator_touch", false));
            DiscordPresence.resume(activity);
        }
    }
    @Override public void onActivityPaused(Activity activity) {
        if (activity == gameActivity.get()) AudioDiagnostics.pause();
        if (activity == gameActivity.get()) InputDiagnostics.pause(activity);
        DiscordPresence.pause(activity);
        if (gameActivity.get()==activity) GameLog.detach();
        RuntimeJournal.event("activity paused " + activity.getClass().getSimpleName());
    }
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
    @Override public void onActivityDestroyed(Activity activity) {
        DiscordPresence.pause(activity);
        RuntimeJournal.event("activity destroyed " + activity.getClass().getSimpleName());
        if (gameActivity.get() == activity) {
            InputDiagnostics.detach(activity);
            MemorialPanel.dismiss();
            PlaylistPanel.dismissOpen();
            gameActivity.clear();
        }
    }

    private MemorialLifecycle() {}
}
