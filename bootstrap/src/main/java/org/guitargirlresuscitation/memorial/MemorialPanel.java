package org.guitargirlresuscitation.memorial;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.EditText;
import android.text.InputFilter;
import android.text.InputType;

/** Independent, resource-free memorial panel hosted by the existing Unity Activity. */
final class MemorialPanel {
    private static Dialog panel;
    private static AlertDialog inputDialog;
    private static AlertDialog confirmation;
    private static Runnable pendingHelp;
    private static Activity owner;
    private static final String[] ACTIONS = {
        "OnUIEventLogin_GooglePlay", "OnUIEventRestoreProducts",
        "OnUIEventHelp", "OnUIEventPrivacy_GDPR"
    };
    private static final int INK = Color.rgb(82, 48, 61);
    private static final int ACCENT = Color.rgb(218, 67, 113);

    private static void game(String method) {
        try {
            Class.forName("com.unity3d.player.UnityPlayer")
                .getMethod("UnitySendMessage", String.class, String.class, String.class)
                .invoke(null, "GgUIInGameSettingManager", method, "");
        } catch (ReflectiveOperationException error) {
            Log.e("GGFM", "ui: cannot dispatch memorial action " + method, error);
        }
    }

    private static int dp(Activity activity, int value) {
        return Math.round(activity.getResources().getDisplayMetrics().density * value);
    }

    private static GradientDrawable background(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    static void show(String title, String[] labels, String close, String supportLocale, long generation) {
        render(title, labels, close, null, null, generation, supportLocale);
    }

    static void showList(String title, String[] labels, boolean[] enabled,
                         String back, String close, long generation) {
        if (enabled.length != labels.length || generation <= 0) return;
        render(title, labels, close, enabled, back, generation, null);
    }

    private static void render(String title, String[] labels, String close,
                               boolean[] enabled, String back, long generation, String supportLocale) {
        Activity activity = MemorialLifecycle.gameActivity();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        activity.runOnUiThread(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            // Reuse one window across pages; no Activity launch/pause/resume cycle.
            if (panel == null || owner != activity) {
                if (panel != null) panel.dismiss();
                panel = new Dialog(activity);
                owner = activity;
                panel.requestWindowFeature(Window.FEATURE_NO_TITLE);
                panel.setCanceledOnTouchOutside(false);
                panel.setOnCancelListener(ignored -> game("OnUIEventClose"));
            }
            LinearLayout content = new LinearLayout(activity);
            content.setOrientation(LinearLayout.VERTICAL);
            int pad = dp(activity, 20);
            content.setPadding(pad, pad, pad, pad);
            content.setBackground(background(Color.rgb(255, 247, 250), dp(activity, 20)));
            TextView heading = new TextView(activity);
            heading.setText(title);
            heading.setTextColor(ACCENT);
            heading.setTextSize(22);
            heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            content.addView(heading);
            TextView brand = new TextView(activity);
            brand.setText("Guitar Girl · Fan Memorial Build");
            brand.setTextColor(INK);
            brand.setTextSize(12);
            brand.setPadding(0, dp(activity, 6), 0, dp(activity, 18));
            content.addView(brand);
            if (enabled != null) {
                Button previous = button(activity, "‹  " + back);
                previous.setOnClickListener(view -> game(ACTIONS[0]));
                content.addView(previous, new LinearLayout.LayoutParams(-1, -2));
            }
            ScrollView scroll = new ScrollView(activity);
            LinearLayout rows = new LinearLayout(activity);
            rows.setOrientation(LinearLayout.VERTICAL);
            for (int i = 0; i < labels.length && (generation > 0 || i < ACTIONS.length); ++i) {
                // The independent panel already has one persistent close button.
                if (labels[i].equals(close)) continue;
                final int index = i;
                final String method = generation > 0 ? ACTIONS[2] : ACTIONS[i];
                Button button = button(activity, labels[i]);
                button.setEnabled(enabled == null || enabled[i]);
                button.setAlpha(enabled == null || enabled[i] ? 1.0f : 0.5f);
                button.setOnClickListener(view -> {
                    if (generation > 0 && !MemorialNative.queueLegacySelection(generation, index)) return;
                    // Block duplicate submissions while Unity is handling this action.
                    for (int j = 0; j < rows.getChildCount(); ++j) rows.getChildAt(j).setEnabled(false);
                    game(method);
                    rows.postDelayed(() -> {
                        for (int j = 0; j < rows.getChildCount(); ++j)
                            rows.getChildAt(j).setEnabled(enabled == null || enabled[j]);
                    }, 1000);
                });
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
                params.bottomMargin = dp(activity, 10);
                rows.addView(button, params);
            }
            if (supportLocale != null) {
                String url = new UpdateController.InstalledBuild(activity, message -> Log.w("GGFM", message)).supportUrl();
                if (url != null) {
                    Button support = button(activity, LauncherText.get(LauncherText.SUPPORT,
                            java.util.Locale.forLanguageTag(supportLocale)));
                    support.setOnClickListener(view -> {
                        if (pendingHelp != null || owner != activity) return;
                        view.setEnabled(false);
                        // Let Unity regain focus and close Settings before Android
                        // pauses it for the browser. Never wait on either thread.
                        dismiss();
                        Runnable open = new Runnable() {
                            @Override public void run() {
                                if (pendingHelp != this) return;
                                if (activity != MemorialLifecycle.gameActivity() || activity.isFinishing()
                                        || activity.isDestroyed() || panel != null) { pendingHelp = null; return; }
                                if (!activity.hasWindowFocus()) {
                                    // Dialog removal and the Unity callback can finish in either order.
                                    activity.getWindow().getDecorView().postDelayed(this, 50);
                                    return;
                                }
                                pendingHelp = null;
                                RuntimeJournal.event("support: opening browser after settings closed");
                                UpdateController.openLink(activity, url);
                            }
                        };
                        pendingHelp = open;
                        RuntimeJournal.event("support: requesting settings close");
                        game("OnUIEventClose");
                        activity.getWindow().getDecorView().postDelayed(() -> {
                            if (pendingHelp != open) return;
                            pendingHelp = null;
                            RuntimeJournal.event("support: settings close or window focus timed out");
                            if (activity == MemorialLifecycle.gameActivity() && activity.hasWindowFocus()
                                    && !activity.isFinishing() && !activity.isDestroyed())
                                UpdateController.showLink(activity, url);
                        }, 3000);
                    });
                    rows.addView(support, new LinearLayout.LayoutParams(-1, -2));
                }
            }
            scroll.addView(rows);
            content.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
            Button exit = button(activity, "×  " + close);
            exit.setOnClickListener(view -> { dismiss(); game("OnUIEventClose"); });
            content.addView(exit, new LinearLayout.LayoutParams(-1, -2));
            panel.setContentView(content);
            panel.show();
            Window window = panel.getWindow();
            if (window != null) {
                window.setBackgroundDrawableResource(android.R.color.transparent);
                window.setGravity(Gravity.CENTER);
                window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                window.setDimAmount(0.5f);
                int width = Math.min(dp(activity, 500), activity.getResources().getDisplayMetrics().widthPixels - dp(activity, 32));
                int height = (int)(activity.getResources().getDisplayMetrics().heightPixels * 0.56f);
                window.setLayout(width, height);
            }
            Log.i("GGFM", "ui: independent memorial page visible");
        });
    }

    private static Button button(Activity activity, String label) {
        Button button = new Button(activity);
        button.setText(label);
        button.setAllCaps(false);
        button.setTextSize(16);
        button.setTextColor(INK);
        button.setMinHeight(dp(activity, 54));
        button.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10));
        button.setBackground(background(Color.WHITE, dp(activity, 12)));
        return button;
    }

    static void currencyInput(String currency, CurrencyText text, long generation) {
        Activity activity = MemorialLifecycle.gameActivity();
        int index = CurrencyText.index(currency);
        if (activity == null || index < 0 || generation <= 0) return;
        activity.runOnUiThread(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            if (inputDialog != null) inputDialog.dismiss();
            EditText input = new EditText(activity);
            input.setSingleLine(true);
            input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(64)});
            input.setInputType(InputType.TYPE_CLASS_NUMBER);
            input.setHint(CurrencyText.isMultiplier(currency) ? "1" : "100");
            LinearLayout content = new LinearLayout(activity);
            content.setOrientation(LinearLayout.VERTICAL);
            int pad = dp(activity, 20);
            content.setPadding(pad, pad, pad, pad);
            TextView description = new TextView(activity);
            boolean removal = CurrencyText.isRemoval(currency);
            description.setText(removal ? text.warning : CurrencyText.isMultiplier(currency)
                    ? text.multiplier + "\n0 < × ≤ 1,000,000" : text.count);
            content.addView(description);
            content.addView(input);
            AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(text.names[index]).setView(content)
                .setPositiveButton(removal ? text.remove : text.send, null)
                .setNegativeButton(text.back, (ignored, which) -> game(ACTIONS[0]))
                .create();
            inputDialog = dialog;
            dialog.setCanceledOnTouchOutside(false);
            dialog.setOnCancelListener(ignored -> game(ACTIONS[0]));
            dialog.setOnDismissListener(ignored -> { if (inputDialog == dialog) inputDialog = null; });
            dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                String amount = input.getText().toString().trim();
                if (!CurrencyText.validSyntax(currency, amount)) { input.setError(text.invalid); return; }
                Runnable submit = () -> {
                    if (dialog != inputDialog || !dialog.isShowing()) return;
                    if (!MemorialNative.queueCurrencyAmount(generation, amount)) { input.setError(text.invalid); return; }
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                    dialog.dismiss();
                    game(ACTIONS[2]);
                };
                if (!removal) { submit.run(); return; }
                if (confirmation != null) return;
                AlertDialog confirm = new AlertDialog.Builder(activity)
                    .setTitle(text.names[index] + " × " + Long.parseLong(amount))
                    .setMessage(text.warning)
                    .setNegativeButton(text.back, null)
                    .setPositiveButton(text.remove, (d, which) -> submit.run()).create();
                confirmation = confirm;
                confirm.setOnDismissListener(d -> { if (confirmation == confirm) confirmation = null; });
                confirm.show();
            }));
            dialog.show();
        });
    }

    static void message(String title, String body, String close) {
        Activity activity = MemorialLifecycle.gameActivity();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        activity.runOnUiThread(() -> new AlertDialog.Builder(activity)
            .setTitle(title).setMessage(body).setPositiveButton(close, null).show());
    }

    static void settingsClosed() {
        Activity activity = MemorialLifecycle.gameActivity();
        if (activity == null) return;
        activity.runOnUiThread(() -> {
            Runnable open = pendingHelp;
            dismiss();
            if (open != null && activity == MemorialLifecycle.gameActivity()) {
                RuntimeJournal.event("support: settings closed");
                pendingHelp = open;
                activity.getWindow().getDecorView().postOnAnimation(open);
            }
        });
    }

    static void dismiss() {
        Activity activity = MemorialLifecycle.gameActivity();
        if (activity != null) activity.runOnUiThread(() -> {
            pendingHelp = null;
            if (confirmation != null) { confirmation.dismiss(); confirmation = null; }
            if (inputDialog != null) { inputDialog.dismiss(); inputDialog = null; }
            if (panel != null) { panel.dismiss(); panel = null; owner = null; }
        });
    }

    private MemorialPanel() {}
}
