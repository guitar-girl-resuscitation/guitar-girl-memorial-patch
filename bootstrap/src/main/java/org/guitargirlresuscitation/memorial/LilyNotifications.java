package org.guitargirlresuscitation.memorial;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Build;
import android.util.Log;
import org.json.JSONObject;
import java.io.File;
import java.util.*;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Per-install opt-in. Android alarms deliver local messages without starting Unity or the server. */
public final class LilyNotifications extends BroadcastReceiver {
    private static final String CHANNEL = "ggfm.lily";
    private static final String ALARM = "ggfm.LILY";
    // Serialize preference and alarm changes, but release the thread between bursts.
    private static final ThreadPoolExecutor QUEUE = new ThreadPoolExecutor(
            0, 1, 10, TimeUnit.SECONDS, new LinkedBlockingQueue<Runnable>(),
            task -> new Thread(task, "ggfm-reminders"));
    private static volatile Context app;
    private static volatile boolean playing;

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences(CHANNEL,0); }
    static boolean enabled(Context c) { return prefs(c).getBoolean("on",false); }
    static boolean permitted(Context c) {
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        if (manager == null || !manager.areNotificationsEnabled()) return false;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
            if (channel != null && channel.getImportance() == NotificationManager.IMPORTANCE_NONE) return false;
        }
        return true;
    }

    static void enable(Context c, boolean on) {
        prefs(c).edit().putBoolean("on",on).apply();
        if (!on) clear(c);
    }
    static void clear(Context context) {
        Context c = context.getApplicationContext();
        QUEUE.execute(() -> cancelAll(c));
    }
    static void begin(Context context) {
        app = context.getApplicationContext();
        if (enabled(app)) clear(app);
    }
    static void foreground(boolean value) {
        if (value == playing) return;
        playing = value;
        Context c = app;
        if (value || c == null || !enabled(c)) return;
        QUEUE.execute(() -> {
            if (!enabled(c) || playing) return;
            long now = System.currentTimeMillis();
            for (Map.Entry<String, ?> entry : prefs(c).getAll().entrySet()) {
                if (entry.getKey().startsWith("at.3") && entry.getValue() instanceof Long
                        && (Long) entry.getValue() > now) return;
            }
            schedule(c,3030,LilySchedule.tomorrow(now),null);
        });
    }

    static void fromGame(int id, long delay, String json) {
        Context c = app;
        if (c == null || !enabled(c)) return;
        long at = System.currentTimeMillis() + delay;
        QUEUE.execute(() -> {
            if (!enabled(c)) return;
            if (id == 0) { cancelAll(c); return; }
            if (!LilySchedule.allowed(id)) return;
            cancel(c,id);
            if (delay > 0 && delay <= 31 * LilySchedule.DAY) schedule(c,id,at,json);
        });
    }

    private static PendingIntent alarm(Context c, int id, long at, int flags) {
        Intent intent = new Intent(c,LilyNotifications.class).setAction(ALARM)
                .putExtra("id",id).putExtra("at",at);
        return PendingIntent.getBroadcast(c,id,intent,flags | PendingIntent.FLAG_IMMUTABLE);
    }
    private static void cancel(Context c,int id) {
        prefs(c).edit().remove("at."+id).remove("body."+id).apply();
        PendingIntent p = alarm(c,id,0,PendingIntent.FLAG_NO_CREATE);
        if (p != null) p.cancel();
    }
    private static void cancelAll(Context c) {
        for (String key : prefs(c).getAll().keySet())
            if (key.startsWith("at.")) cancel(c,Integer.parseInt(key.substring(3)));
        c.getSystemService(NotificationManager.class).cancel(CHANNEL,1);
    }
    private static JSONObject choose(String raw) {
        if (raw == null) return null;
        List<JSONObject> messages = new ArrayList<>();
        for (String line : raw.split("\n")) {
            try {
                JSONObject m = new JSONObject(line);
                if (!m.optString("content").trim().isEmpty()) messages.add(m);
            } catch (org.json.JSONException ignored) { /* Some stock rows end mid-message. */ }
        }
        return messages.isEmpty() ? null : messages.get(new Random().nextInt(messages.size()));
    }
    private static JSONObject stock(Context c,int id) {
        File file = new File(c.getFilesDir(),"master.sqlite");
        String col = "s_JsonMessage_" + LilySchedule.language(Locale.getDefault());
        try (SQLiteDatabase db = SQLiteDatabase.openDatabase(file.getPath(),null,
                SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS,
                broken -> Log.w("GGFM","local message table not readable"));
             Cursor row = db.rawQuery("SELECT "+col+",s_JsonMessage_EN FROM LocalPush WHERE i_id=? AND b_IsActive=1",
                     new String[]{Integer.toString(id)})) {
            if (row.moveToFirst()) {
                JSONObject m = choose(row.getString(0));
                return m != null ? m : choose(row.getString(1));
            }
        }
        return null;
    }
    private static void schedule(Context c,int id,long at,String raw) {
        if (!enabled(c) || at <= System.currentTimeMillis() || LilySchedule.quiet(at)) return;
        try {
            JSONObject m = choose(raw);
            if (m == null) m = stock(c,id);
            if (m == null) return;
            prefs(c).edit().putLong("at."+id,at).putString("body."+id,m.toString()).apply();
            int type = LilySchedule.wakeDevice(id) ? AlarmManager.RTC_WAKEUP : AlarmManager.RTC;
            c.getSystemService(AlarmManager.class).set(type,at,
                    alarm(c,id,at,PendingIntent.FLAG_UPDATE_CURRENT));
            RuntimeJournal.event("local reminder scheduled id="+id+" at="+at);
        } catch (RuntimeException e) {
            cancel(c,id);
            Log.w("GGFM","local reminder not scheduled",e);
        }
    }

    @Override public void onReceive(Context context, Intent intent) {
        Context c = context.getApplicationContext();
        if (!enabled(c)) return;
        PendingResult pending = goAsync();
        QUEUE.execute(() -> {
            try {
                if (!enabled(c)) return;
                SharedPreferences p = prefs(c);
                if (!ALARM.equals(intent.getAction())) {
                    for (String key : p.getAll().keySet()) if (key.startsWith("at.")) {
                        int id = Integer.parseInt(key.substring(3));
                        long at = p.getLong(key,0);
                        String body = p.getString("body."+id,null);
                        cancel(c,id);
                        schedule(c,id,at,body);
                    }
                    return;
                }
                int id = intent.getIntExtra("id",0);
                long at = p.getLong("at."+id,0);
                if (!LilySchedule.allowed(id) || at == 0 || at != intent.getLongExtra("at",-1)) return;
                JSONObject m = choose(p.getString("body."+id,null));
                cancel(c,id);
                long now = System.currentTimeMillis();
                if (playing || m == null || LilySchedule.quiet(now) || !permitted(c) ||
                        now < at || now-at > 2*3600000L || !enabled(c)) return;
                NotificationManager nm = c.getSystemService(NotificationManager.class);
                Notification.Builder builder;
                if (Build.VERSION.SDK_INT >= 26) {
                    nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Lily",NotificationManager.IMPORTANCE_DEFAULT));
                    builder = new Notification.Builder(c,CHANNEL);
                } else builder = new Notification.Builder(c);
                Intent open = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
                if (open == null) return;
                nm.notify(CHANNEL,1,builder.setSmallIcon(android.R.drawable.ic_media_play)
                        .setContentTitle(m.optString("title","Guitar Girl")).setContentText(m.getString("content"))
                        .setStyle(new Notification.BigTextStyle().bigText(m.getString("content")))
                        .setAutoCancel(true).setContentIntent(PendingIntent.getActivity(c,0,open,
                                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)).build());
            } catch (Exception e) { Log.w("GGFM","local reminder failed",e); }
            finally { pending.finish(); }
        });
    }
}
