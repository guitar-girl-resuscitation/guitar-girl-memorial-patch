package org.guitargirlresuscitation.memorial;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * The playlist screen, opened by holding the shuffle icon. Songs arrive from the game already filtered
 * to the unlocked ones. Nothing changes in the game until Play or Clear is pressed.
 * Sizes are for a 720 x 1280 screen and scale with the window.
 */
final class PlaylistPanel {
    private static final int PINK = Color.rgb(255, 74, 112);
    private static final int PINK_TEXT = Color.rgb(217, 35, 80);
    private static final int PINK_SOFT = Color.rgb(255, 225, 232);
    private static final int GREY = Color.rgb(241, 238, 241);
    private static final int LINE = Color.rgb(240, 237, 240);
    private static final int INK = Color.rgb(51, 51, 51);
    private static final int FEWEST = 2;
    private static final long PREVIEW_MILLIS = 7_000;
    private static PlaylistPanel open;

    private final Activity activity;
    private final Dialog dialog;
    private final JSONObject words;
    private final float unit;
    private final int channel;
    private final int[] ids;
    private final String[] titles;
    private final List<Integer> chosen = new ArrayList<>();
    private boolean saved;  // the game has a playlist to clear
    private boolean shuffle;
    private final boolean guided;  // opened from the tutorial: say what to do here
    private boolean editing;
    private int previewed;  // the song being previewed, or 0
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable previewEnded = () -> { previewed = 0; draw(false); };
    private LinearLayout rows;
    private ScrollView scroll;
    private TextView songsTab, playlistTab, inOrder, shuffled, clear, play;

    static void show(JSONObject words, int channel, int[] ids, String[] titles, int[] playlist, boolean shuffle,
                     boolean guided) {
        Activity activity = MemorialLifecycle.gameActivity();
        if (activity == null) return;
        activity.runOnUiThread(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            dismissOpen();
            open = new PlaylistPanel(activity, words, channel, ids, titles, playlist, shuffle, guided);
            open.start();
        });
    }

    /** On the Android UI thread only. */
    static void dismissOpen() {
        if (open != null) open.dialog.dismiss();
        open = null;
    }

    private PlaylistPanel(Activity activity, JSONObject words, int channel, int[] ids, String[] titles, int[] playlist,
                          boolean shuffle, boolean guided) {
        this.activity = activity;
        this.words = words;
        this.guided = guided;
        this.channel = channel;
        this.ids = ids;
        this.titles = titles;
        this.shuffle = shuffle;
        for (int id : playlist) chosen.add(id);
        saved = !chosen.isEmpty();
        editing = saved;
        dialog = new Dialog(activity);
        View screen = activity.getWindow().getDecorView();
        // The game fits its own screen by height, so a wide window must not blow the sizes up.
        unit = Math.min(screen.getWidth() / 720f, screen.getHeight() / 1280f);
    }

    private String word(String key) { return words.optString(key, key); }

    private int px(float size) { return Math.round(size * unit); }

    private static GradientDrawable shape(int colour, float radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(colour);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private static Drawable pressable(Drawable base) {
        return new RippleDrawable(ColorStateList.valueOf(0x22000000), base, shape(Color.WHITE, 0));
    }

    private TextView text(String value, float size, int colour, boolean bold) {
        TextView view = new TextView(activity);
        view.setText(value);
        view.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size * unit);
        view.setTextColor(colour);
        view.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL);
        view.setIncludeFontPadding(false);
        return view;
    }

    private TextView button(String value, float size, View.OnClickListener action) {
        TextView view = text(value, size, INK, false);
        view.setGravity(Gravity.CENTER);
        view.setMaxLines(1);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setOnClickListener(action);
        return view;
    }

    private void paint(TextView view, int background, int colour, boolean bold) {
        view.setBackground(pressable(shape(background, px(16))));
        view.setTextColor(colour);
        view.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL);
    }

    private void select(TextView view, boolean selected) {
        paint(view, selected ? PINK_SOFT : GREY, selected ? PINK_TEXT : INK, selected);
        view.setSelected(selected);
    }

    private void usable(TextView view, boolean enabled) {
        view.setEnabled(enabled);
        view.setAlpha(enabled ? 1f : 0.4f);
    }

    private LinearLayout row(int left, int top, int right, int bottom) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(left), px(top), px(right), px(bottom));
        return row;
    }

    private LinearLayout.LayoutParams share(float weight, int height, int leftMargin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, px(height), weight);
        params.leftMargin = px(leftMargin);
        return params;
    }

    private LinearLayout.LayoutParams size(int width, int height, int leftMargin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(px(width), px(height));
        params.leftMargin = px(leftMargin);
        return params;
    }

    /** As wide as its words, but not narrower than the short ones need. */
    private LinearLayout.LayoutParams wide(int leftMargin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, px(58));
        params.leftMargin = px(leftMargin);
        return params;
    }

    private void start() {
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setBackground(shape(Color.WHITE, px(26)));
        content.setClipToOutline(true);

        LinearLayout header = row(76, 0, 8, 0);
        header.setBackgroundColor(PINK);
        TextView title = text(word("playlistTitle"), 31, Color.WHITE, true);
        title.setGravity(Gravity.CENTER);
        header.addView(title, share(1, 80, 0));
        TextView close = button("✕", 34, view -> dismissOpen());
        close.setTextColor(Color.WHITE);
        close.setContentDescription(word("close"));
        header.addView(close, size(68, 80, 0));
        content.addView(header);

        if (guided) {
            TextView guide = text(word("playlistGuide"), 23, PINK_TEXT, true);
            guide.setGravity(Gravity.CENTER);
            guide.setBackgroundColor(PINK_SOFT);
            guide.setMinHeight(px(58));
            guide.setPadding(px(16), px(10), px(16), px(10));
            content.addView(guide, new LinearLayout.LayoutParams(-1, -2));
        }
        LinearLayout tabs = row(24, 18, 24, 10);
        songsTab = button(word("playlistSongs"), 25, view -> { editing = false; draw(true); });
        playlistTab = button("", 25, view -> { editing = true; draw(true); });
        tabs.addView(songsTab, share(1, 62, 0));
        tabs.addView(playlistTab, share(1, 62, 12));
        content.addView(tabs);

        scroll = new ScrollView(activity);
        rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(px(24), 0, px(24), 0);
        scroll.addView(rows);
        content.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        View line = new View(activity);
        line.setBackgroundColor(LINE);
        content.addView(line, new LinearLayout.LayoutParams(-1, Math.max(1, px(2))));
        LinearLayout order = row(24, 16, 24, 6);
        order.addView(text(word("playlistOrder"), 25, INK, false), share(1, 34, 0));
        inOrder = button(word("playlistInOrder"), 25, view -> { shuffle = false; draw(false); });
        shuffled = button(word("playlistShuffle"), 25, view -> { shuffle = true; draw(false); });
        for (TextView view : new TextView[] {inOrder, shuffled}) {
            view.setMinWidth(px(140));
            view.setPadding(px(16), 0, px(16), 0);
        }
        order.addView(inOrder, wide(0));
        order.addView(shuffled, wide(12));
        content.addView(order);

        LinearLayout footer = row(24, 14, 24, 24);
        clear = button(word("playlistClear"), 25, view -> clear());
        play = button("", 25, view -> send(true));
        footer.addView(clear, share(1, 74, 0));
        footer.addView(play, share(2, 74, 14));
        content.addView(footer);
        draw(true);

        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);
        dialog.setOnDismissListener(ignored -> {
            stopPreview();
            if (open == this) open = null;
        });
        dialog.setContentView(content);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setGravity(Gravity.CENTER);
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(0.6f);
            // Keep the game's full-screen state. A focused window would bring the system bars back.
            window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            window.getDecorView().setSystemUiVisibility(activity.getWindow().getDecorView().getSystemUiVisibility());
        }
        dialog.show();
        if (window != null) {
            window.setLayout(px(652), px(1010));
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);  // the back key closes the screen
        }
        Log.i("GGFM", "playlist: screen open, " + ids.length + " songs, " + chosen.size() + " in the playlist");
    }

    private void clear() {
        chosen.clear();
        send(false);
        saved = false;
        editing = false;
        draw(true);
    }

    /** Starts the song's preview, or stops it when it is the one playing. */
    private void preview(int id) {
        boolean start = previewed != id;
        stopPreview();
        if (!start) return;
        previewed = id;
        MemorialNative.previewSong(channel, id);
        handler.postDelayed(previewEnded, PREVIEW_MILLIS);
    }

    private void stopPreview() {
        handler.removeCallbacks(previewEnded);
        if (previewed != 0) MemorialNative.previewSong(channel, 0);
        previewed = 0;
    }

    private void send(boolean close) {
        stopPreview();
        int[] songs = new int[chosen.size()];
        for (int i = 0; i < songs.length; ++i) songs[i] = chosen.get(i);
        MemorialNative.queuePlaylist(channel, songs, shuffle);
        if (close) dismissOpen();
    }

    private String titleOf(int id) {
        for (int i = 0; i < ids.length; ++i) if (ids[i] == id) return titles[i];
        return "";
    }

    private void draw(boolean fromTop) {
        int position = fromTop ? 0 : scroll.getScrollY();
        select(songsTab, !editing);
        select(playlistTab, editing);
        playlistTab.setText(word("playlistTitle") + " (" + chosen.size() + ")");
        select(inOrder, !shuffle);
        select(shuffled, shuffle);
        paint(clear, GREY, INK, true);
        usable(clear, saved || !chosen.isEmpty());
        boolean enough = chosen.size() >= FEWEST;
        paint(play, PINK, Color.WHITE, true);
        play.setText(word(enough ? "playlistPlay" : "playlistChoose"));
        usable(play, enough);

        rows.removeAllViews();
        if (editing) for (int i = 0; i < chosen.size(); ++i) addChosen(i);
        else for (int i = 0; i < ids.length; ++i) addSong(i);
        if (editing && chosen.isEmpty()) message(word("playlistEmpty"));
        if (!editing && ids.length < FEWEST) message(word("playlistLocked"));
        scroll.post(() -> scroll.scrollTo(0, position));
    }

    private void message(String value) {
        TextView view = text(value, 25, Color.GRAY, false);
        view.setGravity(Gravity.CENTER);
        view.setPadding(px(20), px(60), px(20), px(60));
        rows.addView(view, new LinearLayout.LayoutParams(-1, -2));
    }

    private LinearLayout line(String title, int number) {
        LinearLayout line = row(0, 0, 0, 0);
        TextView mark = text(number > 0 ? String.valueOf(number) : "", 21, Color.WHITE, false);
        mark.setGravity(Gravity.CENTER);
        GradientDrawable circle = shape(number > 0 ? PINK : Color.WHITE, px(21));
        circle.setStroke(px(3), number > 0 ? PINK : Color.rgb(201, 195, 201));
        mark.setBackground(circle);
        line.addView(mark, size(42, 42, 0));
        TextView name = text(title, 25, INK, false);
        name.setMaxLines(1);
        name.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.leftMargin = px(14);
        line.addView(name, params);
        rows.addView(line, new LinearLayout.LayoutParams(-1, px(74)));
        View under = new View(activity);
        under.setBackgroundColor(LINE);
        rows.addView(under, new LinearLayout.LayoutParams(-1, Math.max(1, px(2))));
        return line;
    }

    private void addSong(int index) {
        Integer id = ids[index];
        int place = chosen.indexOf(id);
        LinearLayout line = line(titles[index], place + 1);
        line.setBackground(pressable(shape(Color.WHITE, 0)));
        line.setContentDescription(titles[index] + (place < 0 ? "" : ", " + (place + 1)));
        line.setOnClickListener(view -> {
            if (!chosen.remove(id)) chosen.add(id);
            draw(false);
        });
        boolean playing = previewed == id;
        TextView listen = small(line, playing ? "■" : "▶", word(playing ? "playlistStop" : "playlistListen"), true,
                () -> preview(id));
        if (playing) select(listen, true);
    }

    private void addChosen(int place) {
        LinearLayout line = line(titleOf(chosen.get(place)), place + 1);
        small(line, "▲", word("playlistUp"), place > 0, () -> move(place, place - 1));
        small(line, "▼", word("playlistDown"), place < chosen.size() - 1, () -> move(place, place + 1));
        small(line, "✕", word("playlistRemove"), true, () -> chosen.remove(place));
    }

    private void move(int from, int to) {
        chosen.add(to, chosen.remove(from));
    }

    private TextView small(LinearLayout line, String sign, String description, boolean enabled, Runnable action) {
        TextView view = button(sign, 24, ignored -> { action.run(); draw(false); });
        view.setContentDescription(description);
        paint(view, GREY, INK, false);
        usable(view, enabled);
        line.addView(view, size(54, 58, 12));
        return view;
    }
}
