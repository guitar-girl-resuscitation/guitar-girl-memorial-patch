package org.guitargirlresuscitation.memorial;

import android.app.Activity;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.File;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONObject;

/** Only the optional signed APK has the marker, SDK classes and JNI bridge. */
final class DiscordPresence implements Runnable {
    private static native long sample(boolean active);
    private static native void start(long app);
    private static native void update(byte[] details, byte[] state, long since, byte[] logo);
    private static native int pump();
    private static native void stop();

    static final String KEY = "discord_presence";
    // Only the optional APK carries the marker. A saved off choice wins on updates.
    static final boolean DEFAULT_ENABLED = true;
    private static DiscordPresence current;
    private static long since;
    private static byte[] logo = new byte[0];
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<Integer,String> songs = new HashMap<>(), chapters = new HashMap<>();
    private final Activity activity;
    private final long id;
    private long nextSample, nextPublish;
    private boolean running;
    private String[] last;

    static long applicationId(Activity context) {
        try (InputStream stream = context.getAssets().open("ggfm/discord.json")) {
            byte[] data = new byte[stream.available()];
            if (data.length > 256) return 0;
            new java.io.DataInputStream(stream).readFully(data);
            JSONObject config = new JSONObject(new String(data, java.nio.charset.StandardCharsets.UTF_8));
            long id = Long.parseLong(config.getString("applicationId"));
            logo = PresenceText.utf8(config.optString("largeImage",""));
            return id > 0 ? id : 0;
        } catch (Exception absent) { return 0; }
    }

    static void resume(Activity activity) {
        if (current != null || !activity.getSharedPreferences("ggfm_startup_options",0)
                .getBoolean(KEY, DEFAULT_ENABLED)) return;
        long id = applicationId(activity);
        if (id == 0) return;
        try {
            activity.getPackageManager().getApplicationInfo("com.discord", 0);
            current = new DiscordPresence(activity,id);
            current.handler.postDelayed(current, 3000);
        } catch (Exception unavailable) {
            RuntimeJournal.event("Discord presence unavailable on this device");
        }
    }

    static void pause(Activity activity) {
        if (current == null || current.activity != activity) return;
        DiscordPresence old = current;
        current = null;
        old.handler.removeCallbacks(old);
        try {
            sample(false);
            if (old.running) stop();
        } catch (LinkageError | RuntimeException error) {
            RuntimeJournal.event("Discord cleanup: " + error.getClass().getSimpleName());
        }
    }

    private DiscordPresence(Activity host, long applicationId) {
        activity = host;
        id = applicationId;
    }

    private void readTitles() {
        File master = new File(activity.getFilesDir(),"master.sqlite");
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(master.getPath(), null,
                SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
             Cursor music = db.rawQuery("SELECT i_Id,s_Title_EN FROM Music",null);
             Cursor chapter = db.rawQuery("SELECT i_Id,s_Name_EN FROM ChThirdChapter",null)) {
            while (music.moveToNext()) songs.put(music.getInt(0), music.getString(1));
            while (chapter.moveToNext()) chapters.put(chapter.getInt(0), chapter.getString(1));
        } catch (RuntimeException ignored) { RuntimeJournal.event("Discord titles unavailable"); }
    }

    @Override public void run() {
        if (current != this) return;
        try {
            long now = SystemClock.elapsedRealtime();
            if (running && pump() < 0) {
                last = null;
                nextPublish = now + 60000;
                RuntimeJournal.event("Discord presence unavailable, retry in 60s");
            }
            if (now >= nextSample) {
                nextSample = now + 3000;
                long value = sample(true);
                if (value != 0 && !running && PresenceText.lines(value,songs,chapters) != null) {
                    Class.forName("com.discord.socialsdk.DiscordSocialSdkInit")
                            .getMethod("setEngineActivity", Activity.class).invoke(null, activity);
                    System.loadLibrary("discord_partner_sdk");
                    System.loadLibrary("ggfm_discord");
                    start(id);
                    running = true;
                    if (since == 0) since = System.currentTimeMillis() / 1000;
                    readTitles();
                }
                String[] lines = PresenceText.lines(value,songs,chapters);
                if (running && lines != null && !Arrays.equals(last,lines) && now >= nextPublish) {
                    update(PresenceText.utf8(lines[0]), PresenceText.utf8(lines[1]), since, logo);
                    last = lines;
                    nextPublish = now + 15000;
                }
            }
            handler.postDelayed(this, running ? 250 : 3000);
        } catch (Exception | LinkageError error) {
            RuntimeJournal.event("Discord presence disabled: " + error.getClass().getSimpleName());
            pause(activity);
        }
    }
}
