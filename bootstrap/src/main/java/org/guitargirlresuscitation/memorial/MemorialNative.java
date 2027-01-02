package org.guitargirlresuscitation.memorial;

import android.content.res.AssetManager;

final class MemorialNative {
    static {
        RuntimeJournal.event("loader ggfm_bootstrap begin");
        System.loadLibrary("ggfm_bootstrap");
        RuntimeJournal.event("loader ggfm_bootstrap ready");
    }

    static native int startServer(
            String dataDir,
            AssetManager assets,
            long unixSeconds,
            int utcOffsetMinutes,
            String capability, String startupPath);
    static void loadGameRuntime(String nativeDir) throws ReflectiveOperationException {
        // Invoke the same idempotent loader UnityPlayer uses. It owns both
        // handles and calls Unity's JNI_OnLoad before loading IL2CPP.
        System.loadLibrary("main");
        Class<?> loader = Class.forName("com.unity3d.player.NativeLoader");
        if (!Boolean.TRUE.equals(loader.getMethod("load", String.class).invoke(null, nativeDir))) {
            throw new IllegalStateException("Unity NativeLoader.load failed");
        }
    }
    static int prepareRetiredNativeSdks() {
        // Loading the original library does not create a Firebase App; it only
        // exposes the pinned Messaging entry points for deterministic Hooks.
        RuntimeJournal.event("loader retired SDK begin");
        System.loadLibrary("FirebaseCppApp-13_4_0");
        RuntimeJournal.event("loader retired SDK ready");
        return installRetiredNativeSdkHooks();
    }
    private static native int installRetiredNativeSdkHooks();
    static native int installRuntimeHooks(boolean firebaseOnlyDiagnostic);
    static native boolean configureEvents(boolean enabled, int story);
    static native void setPassAnchor(long day, int season);
    static native String drainServerLogs();
    static native String startupBanner(int columns);
    static native byte[] slots(String directory, int action, long id, byte[] alias);
    static native int transferSave(String dataDir, String stagingPath, boolean importing);
    static native int prepareShutdown();
    static native int stop();
    static native boolean queueLegacySelection(long generation, int index);
    /** A few seconds of a song; 0 stops it. */
    static native void previewSong(int channel, int song);
    static native void queuePlaylist(int channel, int[] songs, boolean shuffle);

    private MemorialNative() {}
}
