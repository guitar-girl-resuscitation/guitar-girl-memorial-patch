package org.guitargirlresuscitation.memorial;

import android.content.Context;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Handler;
import android.os.HandlerThread;
import java.util.TreeSet;

/** Observe media state without requesting focus, changing routing or reading device names. */
final class AudioDiagnostics extends AudioDeviceCallback {
    private static AudioDiagnostics instance;
    private final AudioManager audio;
    private final Handler worker;
    private boolean active, registered;
    private final Runnable changed = () -> snapshot("devices");
    private static final int[] SECONDS = {2, 10, 20, 25, 45, 60};
    private int step, sequence;
    private static native int requestSample(int sequence);

    private final Runnable sample = new Runnable() {
        @Override public void run() {
            if (!active) return;
            int elapsed = SECONDS[step++];
            snapshot("resume+" + elapsed + "s");
            if (step < SECONDS.length) worker.postDelayed(this, (SECONDS[step] - elapsed) * 1000L);
        }
    };

    private AudioDiagnostics(Context context) {
        audio = (AudioManager) context.getApplicationContext().getSystemService(Context.AUDIO_SERVICE);
        HandlerThread thread = new HandlerThread("ggfm-audio", android.os.Process.THREAD_PRIORITY_BACKGROUND);
        thread.start();
        worker = new Handler(thread.getLooper());
    }

    // Called from the main thread. Binder calls and file writes stay off the UI thread.
    static void resume(Context context) {
        try {
            if (instance == null) instance = new AudioDiagnostics(context);
            instance.worker.post(instance::begin);
        } catch (RuntimeException e) { unavailable(e); }
    }

    static void pause() {
        if (instance != null) instance.worker.post(instance::end);
    }

    private void begin() {
        if (active || audio == null) return;
        active = true;
        if (!registered) {
            try {
                audio.registerAudioDeviceCallback(this, worker);
                registered = true;
            } catch (RuntimeException e) { unavailable(e); }
        }
        snapshot("resume");
        step = 0;
        worker.postDelayed(sample, SECONDS[0] * 1000L);
    }

    private void end() {
        active = false;
        worker.removeCallbacks(changed);
        worker.removeCallbacks(sample);
        if (registered) {
            try {
                audio.unregisterAudioDeviceCallback(this);
                registered = false;
            } catch (RuntimeException e) { unavailable(e); }
        }
        snapshot("pause");
    }

    @Override public void onAudioDevicesAdded(AudioDeviceInfo[] devices) { schedule(); }
    @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] devices) { schedule(); }

    private void schedule() {
        if (!active) return;
        worker.removeCallbacks(changed);
        worker.postDelayed(changed, 500);
    }

    private void snapshot(String stage) {
        int id = ++sequence;
        try {
            // A paused player cannot process a Unity-thread request. Cancel
            // outstanding work instead of mislabelling it as a later sample.
            int pending = requestSample(active ? id : 0);
            if (pending != 0) RuntimeJournal.event("audio #" + pending + " Unity sample missed");
        } catch (UnsatisfiedLinkError e) {
            RuntimeJournal.event("audio Unity bridge unavailable");
        }
        try {
            if (audio == null) return;
            int stream = AudioManager.STREAM_MUSIC;
            TreeSet<Integer> types = new TreeSet<>();
            for (AudioDeviceInfo device : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS))
                types.add(device.getType());
            // These are system indicators, not Unity's playback state or selected route.
            RuntimeJournal.event("audio #" + id + " " + stage + " media=" + audio.getStreamVolume(stream)
                    + "/" + audio.getStreamMaxVolume(stream) + " muted=" + audio.isStreamMute(stream)
                    + " systemMusicActive=" + audio.isMusicActive() + " mode=" + audio.getMode()
                    + " availableOutputTypes=" + types);
        } catch (RuntimeException e) { unavailable(e); }
    }

    private static void unavailable(RuntimeException e) {
        RuntimeJournal.event("audio unavailable=" + e.getClass().getSimpleName());
    }
}
