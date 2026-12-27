package org.guitargirlresuscitation.memorial;

import android.content.Context;
import android.os.Process;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;

/** Bounded, app-private operation history. Keep only structured events or error identifiers. */
final class RuntimeJournal {
    private static DiagnosticSessions sessions;
    private static boolean running;

    static synchronized String history(Context context, String legacy) {
        if (sessions == null)
            sessions = new DiagnosticSessions(new File(context.getFilesDir(), "diagnostic-sessions"));
        try { return sessions.history(legacy); }
        catch (IOException error) { return legacy + "\njournal read failed: " + error.getClass().getSimpleName(); }
    }

    static synchronized void start(String initial) {
        if (sessions == null || running) return;
        try { sessions.start(initial, System.currentTimeMillis()); }
        catch (IOException error) { android.util.Log.w("GGFM", "journal start failed", error); }
        running = true;
        Thread reader = new Thread(RuntimeJournal::collect, "ggfm-diagnostics");
        reader.setDaemon(true);
        reader.start();
    }

    static synchronized String startupPath() {
        return sessions == null ? "" : sessions.startupPath();
    }

    static synchronized String current() {
        if (sessions == null) return "";
        try { return sessions.current(); }
        catch (IOException error) { return "journal read failed: " + error.getClass().getSimpleName(); }
    }

    static synchronized void startupLine(String message) {
        if (!running) return;
        try { sessions.startupLine(message); }
        catch (IOException error) { android.util.Log.w("GGFM", "journal write failed", error); }
    }

    static synchronized void event(String message) {
        if (!running) return;
        GameLog.offer(message);
        try { sessions.event(message); }
        catch (IOException error) { android.util.Log.w("GGFM", "journal write failed", error); }
    }

    private static void collect() {
        // Some vendor logcat builds exit before Unity starts. Retry once without
        // --pid, still checking the PID on every line before recording anything.
        JournalFilter filter = new JournalFilter(Process.myPid());
        for (boolean scoped : new boolean[]{true, false}) {
            String mode = scoped ? "pid" : "brief";
            try {
                collect(filter, scoped, mode);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (IOException | RuntimeException e) {
                event("collector " + mode + " unavailable=" + e.getClass().getSimpleName());
            }
        }
        event("collector stopped; direct diagnostics remain active");
    }

    private static void collect(JournalFilter filter, boolean scoped, String mode)
            throws IOException, InterruptedException {
        ArrayList<String> args = new ArrayList<>(Arrays.asList("logcat", "-v", "brief", "-T", "1"));
        if (scoped) args.add("--pid=" + Process.myPid());
        args.addAll(Arrays.asList("GGFM:I", "GGFM-SERVER:I", "Unity:V", "FMOD:I",
                "SoundPool:W", "MediaPlayer:W", "AudioSystem:W",
                "AudioTrack:W", "AudioFlinger:W", "libOpenSLES:W", "OpenSLES:W",
                "AAudio:W", "AudioManager:W", "*:S"));
        java.lang.Process child = null;
        try {
            child = new ProcessBuilder(args).redirectErrorStream(true).start();
            event("collector started mode=" + mode);
            String reason = "eof";
            try (BufferedReader lines = new BufferedReader(new InputStreamReader(child.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = lines.readLine()) != null) {
                    if (line.startsWith("logcat:") || line.startsWith("Usage: logcat")
                            || line.startsWith("Unrecognized Option") || line.startsWith("usage: logcat"))
                        reason = JournalFilter.failure(line);
                    String entry = filter.parse(line);
                    if (entry != null) event(entry);
                }
            }
            event("collector exit mode=" + mode + " code=" + child.waitFor() + " reason=" + reason);
        } finally { if (child != null) child.destroy(); }
    }
}
