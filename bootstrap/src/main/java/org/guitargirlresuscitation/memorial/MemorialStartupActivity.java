package org.guitargirlresuscitation.memorial;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.DisplayCutout;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.HorizontalScrollView;
import android.widget.TextView;
import android.widget.Switch;

import java.security.SecureRandom;
import java.io.File;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicBoolean;

/** Visible, fail-closed startup gate. Unity is not created until every line succeeds. */
public class MemorialStartupActivity extends Activity {
    private static final String TAG = "GGFM";
    // Preserve the game's original Firebase Unity lifecycle bridge. Remote
    // Firebase behavior is still retired by the native policy and local
    // transport; replacing this class with a bare UnityPlayerActivity
    // leaves Firebase C++ with a null Java host and crashes on Android 16.
    private static final String UNITY_ACTIVITY = "com.google.firebase.MessagingUnityPlayerActivity";
    private static final long MINIMUM_VISIBLE_MILLIS = 1_800L;
    private static final AtomicBoolean STARTED = new AtomicBoolean();
    private static volatile boolean UNITY_RELEASED;
    private static final int MAX_VISIBLE_LOG_CHARS = 24_000;

    private LauncherStyle ui;
    private TextView guidance;
    private TextView buildNumber;
    private Button failureHelp;
    private TextView logView;
    private TerminalBannerView bannerView;
    private HorizontalScrollView bannerScroll;
    private ScrollView logScroll;
    private View startupView;
    private Button startButton;
    private Switch fastStartSwitch;
    private Switch reminders;
    private LauncherSlots slots;
    private boolean syncingReminders;
    private static final int ALLOW_REMINDERS = 9741;
    private boolean fastStart;
    private SaveTransferController saveTransfer;
    private UpdateController updates;
    private final View[] launcherPages = new View[3];
    private final Button[] navigation = new Button[3];
    private Words words;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final SpannableStringBuilder visibleLog = new SpannableStringBuilder();
    private volatile boolean logPumpRunning;
    private long logEpochMillis;
    private String previousReport = "";
    private String pendingReport = "";
    private volatile String startupStage = "launcher";
    private boolean nativeLogsAvailable;
    private boolean diagnosticDrainFailed;
    private long lastHeartbeat;
    private static final int EXPORT_DIAGNOSTICS = 9042;
    private static final int EXPORT_CRASH = 9043;
    private String crashReport = "";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        DiagnosticJournal.install(this);
        // The launcher Activity is deliberately the diagnostic gate. If the
        // same process already released Unity, tapping the app icon must bring
        // the existing game Activity forward instead of recreating the gate
        // over the running game.
        if (UNITY_RELEASED) {
            bringUnityToFront();
            return;
        }
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        configureWindow();
        words = Words.forLocale(Locale.getDefault());
        previousReport = getSharedPreferences("ggfm_diagnostics", MODE_PRIVATE).getString("last_report", "");
        previousReport = RuntimeJournal.history(this, previousReport);
        String lastCrash = getSharedPreferences("ggfm_diagnostics", MODE_PRIVATE).getString("fatal_java", "");
        String session = getSharedPreferences("ggfm_diagnostics", MODE_PRIVATE).getString("last_session", "");
        String evidence = CrashNotice.take(this,lastCrash);
        if (!evidence.isEmpty()) {
            String latest = DiagnosticSessions.crashSession(previousReport,session);
            crashReport = TerminalText.diagnosticReport(evidence + "\nAndroid SDK " + Build.VERSION.SDK_INT
                    + " · " + Build.MANUFACTURER + " " + Build.MODEL + " · " + (android.os.Process.is64Bit()?"64":"32")
                    + " bit\n" + latest);
            previousReport += "\n" + evidence;
        }
        if (getLastNonConfigurationInstance() instanceof String)
            crashReport = (String) getLastNonConfigurationInstance();
        View launcher = buildView();
        boolean returning = this instanceof MemorialRestartActivity.Return;
        if (returning) {
            fastStart = true;
            TextView waiting = new TextView(this);
            waiting.setText("Lily  /  …");
            waiting.setGravity(Gravity.CENTER);
            waiting.setBackgroundColor(0xfffbfaff);
            waiting.setTextColor(0xff9d3869);
            setContentView(waiting);
            startupView = launcher;
        } else setContentView(launcher);
        append("bootstrap: diagnostic gate ready; waiting for Start");
        if (!lastCrash.isEmpty()) appendTerminal("[WARN] Previous Java crash recorded; use the previous diagnostics export on the Saves page.");
        append("device: sdk=" + Build.VERSION.SDK_INT + " model=" + Build.MANUFACTURER + "/" + Build.MODEL
                + " abis=" + java.util.Arrays.toString(Build.SUPPORTED_ABIS));
        try {
            android.content.pm.PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), 0);
            buildNumber.setText("#" + info.getLongVersionCode());
            append("package: " + getPackageName() + " version=" + info.versionName + " code=" + info.getLongVersionCode());
        } catch (Exception failure) { appendTerminal("[WARN] package.info: " + startupFailureDetails(failure)); }
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                android.app.ActivityManager manager = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
                java.util.List<android.app.ApplicationExitInfo> exits = manager.getHistoricalProcessExitReasons(getPackageName(), 0, 1);
                if (!exits.isEmpty()) {
                    android.app.ApplicationExitInfo exit = exits.get(0);
                    append("previous-process: androidReason=" + exit.getReason() + " status=" + exit.getStatus()
                            + " timestamp=" + exit.getTimestamp() + " pssKB=" + exit.getPss()
                            + " description=" + exit.getDescription());
                }
            } catch (Exception failure) { appendTerminal("[WARN] previous-process: " + startupFailureDetails(failure)); }
        }
        startButton.setOnClickListener(view -> startBootstrap());
        if (!crashReport.isEmpty() && (state == null || state.getBoolean("showCrash"))) {
            showCrashNotice(false);
            return;
        }
        if (returning) { mainHandler.post(this::startBootstrap); return; }
        updates.reportUpgrade();
        if (state == null && !getSharedPreferences("ggfm_startup_options", MODE_PRIVATE).getBoolean("hide_community", false))
            community(true);
        else automaticCheck();
        // Request document access only after an explicit Import/Export action.
    }

    @Override public Object onRetainNonConfigurationInstance() { return crashReport; }

    private boolean crashPromptVisible;
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("showCrash",crashPromptVisible);
    }

    private void showCrashNotice(boolean saved) {
        if (isFinishing() || isDestroyed()) return;
        String[] copy = CrashNotice.words();
        android.app.AlertDialog.Builder dialog = new android.app.AlertDialog.Builder(this)
                .setTitle(saved ? DiagnosticText.get(3) : copy[0])
                .setMessage(saved ? copy[3] : copy[1])
                .setNegativeButton(android.R.string.cancel,null)
                .setNeutralButton("Discord",(d,w) -> UpdateController.openLink(this,
                        "https://ggm-patcher.xuetao.host/discord"));
        if (!saved) dialog.setPositiveButton(copy[2], (d,w) -> {
            try {
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(Intent.EXTRA_TITLE,"ggfm-crash-"+System.currentTimeMillis()+".zip"),EXPORT_CRASH);
            } catch (RuntimeException failure) {
                appendTerminal("[ERROR] diagnostics.document-picker: "+startupFailureDetails(failure));
            }
        });
        crashPromptVisible = !saved;
        dialog.setOnDismissListener(d -> crashPromptVisible = false).show();
    }

    private void automaticCheck() {
        if (!isFinishing() && !isDestroyed() &&
                getSharedPreferences("ggfm_startup_options", MODE_PRIVATE).getBoolean("check_updates",true))
            updates.check(true);
    }

    private void community(boolean initial) {
        android.widget.CheckBox hide = new android.widget.CheckBox(this);
        hide.setText(LauncherGuide.text(LauncherGuide.HIDE));
        android.content.SharedPreferences prefs=getSharedPreferences("ggfm_startup_options", MODE_PRIVATE);
        hide.setChecked(prefs.getBoolean("hide_community",false));
        hide.setOnCheckedChangeListener((button,checked) -> prefs.edit().putBoolean("hide_community",checked).apply());
        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this)
                .setTitle(LauncherGuide.text(LauncherGuide.COMMUNITY))
                .setMessage(LauncherGuide.text(LauncherGuide.INVITE))
                .setView(hide)
                .setPositiveButton("Discord",(d,w) -> UpdateController.openLink(this,"https://ggm-patcher.xuetao.host/discord"))
                .setNeutralButton("GitHub",(d,w) -> UpdateController.openLink(this,
                        "https://github.com/guitar-girl-resuscitation/.github/issues/new"))
                .setNegativeButton(DiagnosticText.get(6),null).create();
        if (initial) dialog.setOnDismissListener(d -> automaticCheck());
        dialog.show();
    }

    private void notificationSettings() {
        new android.app.AlertDialog.Builder(this)
                .setMessage(LauncherGuide.text(LauncherGuide.PERMISSION))
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(android.R.string.ok,(d,w) -> {
                    Intent settings=new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:"+getPackageName()));
                    if (Build.VERSION.SDK_INT >= 26)
                        settings=new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName());
                    if (settings.resolveActivity(getPackageManager())!=null) startActivity(settings);
                }).show();
    }

    private void syncReminders() {
        if (reminders == null) return;
        syncingReminders=true;
        reminders.setChecked(LilyNotifications.enabled(this) && LilyNotifications.permitted(this));
        syncingReminders=false;
    }

    @Override protected void onResume() {
        super.onResume();
        syncReminders();
    }

    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results) {
        super.onRequestPermissionsResult(code,permissions,results);
        if (code!=ALLOW_REMINDERS) return;
        boolean granted=results.length>0 && results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED;
        LilyNotifications.enable(this,granted);
        syncReminders();
        if (!granted && !shouldShowRequestPermissionRationale("android.permission.POST_NOTIFICATIONS"))
            notificationSettings();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == EXPORT_CRASH) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null && !crashReport.isEmpty()) {
                android.net.Uri destination=data.getData();
                final String report=crashReport;
                new Thread(()->{
                    try {
                        try (java.io.OutputStream stream=getContentResolver().openOutputStream(destination,"wt")) {
                            if(stream==null)throw new java.io.IOException("no output stream");
                            try(java.util.zip.ZipOutputStream zip=new java.util.zip.ZipOutputStream(stream)){
                                zip.putNextEntry(new java.util.zip.ZipEntry("diagnostics.txt"));
                                zip.write(report.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                                zip.closeEntry();
                            }
                        }
                        runOnUiThread(()->showCrashNotice(true));
                    } catch(Exception failure){
                        runOnUiThread(()->appendTerminal("[ERROR] diagnostics.export: "+startupFailureDetails(failure)));
                    }
                },"ggfm-crash-export").start();
            }
            return;
        }
        if (requestCode == EXPORT_DIAGNOSTICS) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                final android.net.Uri destination = data.getData();
                final String report = pendingReport;
                new Thread(() -> {
                    try (java.io.OutputStream stream = getContentResolver().openOutputStream(destination, "wt")) {
                        if (stream == null) throw new java.io.IOException("document provider returned no stream");
                        stream.write(report.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        runOnUiThread(() -> android.widget.Toast.makeText(this, DiagnosticText.get(3), android.widget.Toast.LENGTH_LONG).show());
                    } catch (Exception failure) {
                        appendTerminal("[ERROR] diagnostics.export: " + startupFailureDetails(failure));
                    }
                }, "ggfm-diagnostic-export").start();
            }
            pendingReport = "";
            return;
        }
        if (saveTransfer != null && saveTransfer.onResult(requestCode, resultCode, data)) return;
        super.onActivityResult(requestCode, resultCode, data);
    }

    private void configureWindow() {
        final int background = Color.rgb(20, 17, 24);
        Window window = getWindow();
        window.setBackgroundDrawable(new ColorDrawable(background));
        window.setStatusBarColor(background);
        window.setNavigationBarColor(background);
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        window.getDecorView().setBackgroundColor(background);
        window.getDecorView().setSystemUiVisibility(ViewGroup.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private View buildView() {
        ui = new LauncherStyle(this);
        android.content.res.Configuration cfg = getResources().getConfiguration();
        boolean compact = cfg.screenHeightDp < 620 || cfg.screenWidthDp < 350 || cfg.fontScale > 1.25f;
        int pad = ui.dp(compact ? 12 : 18);
        int smallPad = ui.dp(compact ? 6 : 10);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, smallPad, pad, smallPad);
        root.setBackgroundColor(LauncherStyle.BG);
        if (cfg.screenHeightDp >= 480) root.addView(ui.masthead(compact));

        LinearLayout pageHost = new LinearLayout(this);
        pageHost.setOrientation(LinearLayout.VERTICAL);
        root.addView(pageHost, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        LinearLayout home = new LinearLayout(this);
        home.setOrientation(LinearLayout.VERTICAL);
        launcherPages[0] = home;
        pageHost.addView(home, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), ui.dp(8));
        bar.setBackgroundColor(LauncherStyle.PANEL);
        TextView logTitle = ui.label(">_  " + LauncherText.get(LauncherText.LOG), 13, LauncherStyle.MINT);
        logTitle.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        bar.addView(logTitle, new LinearLayout.LayoutParams(0, -2, 1));
        buildNumber = ui.label("", 12, LauncherStyle.MUTED);
        buildNumber.setTypeface(Typeface.MONOSPACE);
        bar.addView(buildNumber);
        home.addView(bar);
        logScroll = new ScrollView(this);
        logScroll.setFillViewport(true);
        logScroll.setBackgroundColor(Color.rgb(10, 9, 13));
        logView = new TextView(this);
        logView.setTextColor(Color.rgb(218, 238, 220));
        logView.setTextSize(compact ? 10 : 11);
        logView.setTextIsSelectable(true);
        logView.setTypeface(terminalTypeface());
        logView.setLetterSpacing(0.0f);
        logView.setTextScaleX(1.0f);
        logView.setFontFeatureSettings("'liga' 0, 'calt' 0");
        logView.setLineSpacing(1.5f * getResources().getDisplayMetrics().density, 1.05f);
        logView.setPadding(smallPad, smallPad, smallPad, smallPad);
        LinearLayout logContent = new LinearLayout(this);
        logContent.setOrientation(LinearLayout.VERTICAL);
        bannerScroll = new HorizontalScrollView(this);
        bannerScroll.setVisibility(View.GONE);
        bannerView = new TerminalBannerView(this, logView.getTypeface());
        bannerScroll.addView(bannerView, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        logContent.addView(bannerScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        logContent.addView(logView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        logScroll.addView(logContent, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams logParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        logParams.bottomMargin = smallPad;
        home.addView(logScroll, logParams);

        // Save tools are a separate page; controller and storage semantics stay unchanged.
        LinearLayout extensionArea = new LinearLayout(this);
        extensionArea.setOrientation(LinearLayout.VERTICAL);
        extensionArea.addView(ui.heading(LauncherText.get(LauncherText.MANAGE)));
        Button exportButton = ui.action("", null);
        Button importButton = ui.action("", null);
        LinearLayout slotRows = new LinearLayout(this);
        slotRows.setOrientation(LinearLayout.VERTICAL);
        extensionArea.addView(slotRows);
        LinearLayout exportRow = new LinearLayout(this);
        exportRow.setGravity(Gravity.CENTER_VERTICAL);
        exportRow.addView(exportButton, new LinearLayout.LayoutParams(0,-2,1));
        Button help = ui.action("?", v -> new android.app.AlertDialog.Builder(this)
                .setTitle(LauncherGuide.text(LauncherGuide.EXPORT))
                .setMessage(LauncherGuide.text(LauncherGuide.MOVE))
                .setPositiveButton(android.R.string.ok,null).show());
        help.setContentDescription(LauncherGuide.text(LauncherGuide.MOVE));
        help.setGravity(Gravity.CENTER);
        exportRow.addView(help,ui.dp(52),-2);
        extensionArea.addView(exportRow);
        TextView savePath = launcherLabel("Documents/" + getPackageName() + "/saves", smallPad);
        savePath.setTextIsSelectable(true);
        savePath.setTextSize(12);
        extensionArea.addView(savePath);
        extensionArea.addView(importButton);
        TextView caution = launcherLabel(LauncherText.get(LauncherText.IMPORT_WARNING), smallPad);
        caution.setTextColor(0xffffca93);
        extensionArea.addView(caution);
        extensionArea.addView(ui.heading(LauncherText.get(LauncherText.DIAGNOSTICS)));
        extensionArea.addView(ui.action(DiagnosticText.get(0), view -> exportDiagnostics(false)));
        extensionArea.addView(ui.action(DiagnosticText.get(1), view -> exportDiagnostics(true)));
        extensionArea.addView(ui.action(DiagnosticText.get(4), view -> copyDiagnostics()));

        guidance = ui.label(LauncherText.get(LauncherText.INTRO), 14, LauncherStyle.MUTED);
        guidance.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        if (cfg.fontScale > 1.4f && cfg.screenHeightDp < 660) guidance.setVisibility(View.GONE);
        home.addView(guidance);
        fastStart = getSharedPreferences("ggfm_startup_options", MODE_PRIVATE).getBoolean("fast_start", false);
        fastStartSwitch = new Switch(this);
        fastStartSwitch.setText(TerminalText.fastStartLabel(Locale.getDefault()));
        fastStartSwitch.setTextColor(Color.rgb(218, 238, 220));
        fastStartSwitch.setTextSize(13);
        fastStartSwitch.setMinHeight(ui.dp(48));
        fastStartSwitch.setSwitchPadding(smallPad);
        fastStartSwitch.setThumbTintList(new android.content.res.ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{LauncherStyle.PINK, LauncherStyle.MUTED}));
        fastStartSwitch.setTrackTintList(android.content.res.ColorStateList.valueOf(0xff5d5068));
        fastStartSwitch.setChecked(fastStart);
        fastStartSwitch.setOnCheckedChangeListener((button, checked) -> {
            fastStart = checked;
            getSharedPreferences("ggfm_startup_options", MODE_PRIVATE).edit().putBoolean("fast_start", checked).apply();
        });
        reminders = new Switch(this);
        reminders.setText(LauncherGuide.text(LauncherGuide.NOTIFY));
        reminders.setTextColor(LauncherStyle.INK);
        reminders.setTextSize(13);
        reminders.setMinHeight(ui.dp(48));
        reminders.setSwitchPadding(smallPad);
        reminders.setThumbTintList(fastStartSwitch.getThumbTintList());
        reminders.setTrackTintList(fastStartSwitch.getTrackTintList());
        reminders.setOnCheckedChangeListener((v,on) -> {
            if (syncingReminders) return;
            if (!on || LilyNotifications.permitted(this)) {
                LilyNotifications.enable(this,on);
            } else if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, ALLOW_REMINDERS);
            } else notificationSettings();
            syncReminders();
        });
        if (cfg.screenWidthDp >= 360 && cfg.fontScale <= 1.1f &&
                (Locale.getDefault().getLanguage().matches("zh|ko|ja|en"))) {
            LinearLayout options = new LinearLayout(this);
            options.setGravity(Gravity.CENTER_VERTICAL);
            fastStartSwitch.setPadding(0,0,smallPad,0);
            options.addView(fastStartSwitch,new LinearLayout.LayoutParams(0,-2,1));
            options.addView(reminders,new LinearLayout.LayoutParams(0,-2,1));
            home.addView(options);
        } else {
            home.addView(fastStartSwitch);
            home.addView(reminders);
        }
        Switch liveLog = new Switch(this);
        Locale system = Locale.getDefault();
        String locale = system.getLanguage();
        if ("zh".equals(locale)) locale = ("Hant".equals(system.getScript()) ||
                java.util.Arrays.asList("TW","HK","MO").contains(system.getCountry())) ? "zh-Hant" : "zh-Hans";
        if ("in".equals(locale)) locale="id";
        try {
            org.json.JSONObject copy = new org.json.JSONObject(PanelStrings.get(locale));
            liveLog.setText(copy.getString("logs"));
            liveLog.setContentDescription(copy.getString("logs")+" · "+copy.getString("logHint"));
        } catch (org.json.JSONException invalid) { liveLog.setText("Live log"); }
        liveLog.setTextColor(LauncherStyle.INK);
        liveLog.setMinHeight(ui.dp(48));
        liveLog.setThumbTintList(fastStartSwitch.getThumbTintList());
        liveLog.setTrackTintList(fastStartSwitch.getTrackTintList());
        liveLog.setSwitchPadding(smallPad);
        liveLog.setChecked(GameLog.enabled(this));
        liveLog.setOnCheckedChangeListener((button,enabled)->getSharedPreferences("ggfm_startup_options",
                MODE_PRIVATE).edit().putBoolean("game_log",enabled).apply());
        home.addView(liveLog);
        ScrollView extensionScroll = new ScrollView(this);
        extensionScroll.addView(extensionArea);
        LinearLayout.LayoutParams extensionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f);
        extensionParams.topMargin = smallPad;
        launcherPages[1] = extensionScroll;
        extensionScroll.setVisibility(View.GONE);
        pageHost.addView(extensionScroll, extensionParams);

        TextView homeUpdate = new TextView(this);
        homeUpdate.setTextColor(Color.rgb(255, 190, 105));
        homeUpdate.setTextSize(14);
        homeUpdate.setGravity(Gravity.CENTER_VERTICAL);
        homeUpdate.setMinHeight(ui.dp(48));
        homeUpdate.setVisibility(View.GONE);
        homeUpdate.setOnClickListener(view -> selectLauncherPage(2));
        home.addView(homeUpdate);

        startButton = ui.action(startAction(Locale.getDefault()), null);
        ui.surface(startButton, LauncherStyle.PINK, LauncherStyle.BG);
        startButton.setGravity(Gravity.CENTER);
        startButton.setTypeface(Typeface.DEFAULT_BOLD);
        startButton.setTextSize(17);
        startButton.setMinHeight(ui.dp(54));
        home.addView(startButton);
        failureHelp = ui.action(LauncherText.get(LauncherText.SUPPORT), view -> updates.openSupport());
        failureHelp.setVisibility(View.GONE);
        home.addView(failureHelp);
        saveTransfer = new SaveTransferController(this, startButton, exportButton, importButton);

        slots = new LauncherSlots(this,ui,saveTransfer,slotRows,guidance);
        LinearLayout about = new LinearLayout(this);
        about.setOrientation(LinearLayout.VERTICAL);
        ScrollView aboutScroll = new ScrollView(this);
        aboutScroll.addView(about);
        launcherPages[2] = aboutScroll;
        aboutScroll.setVisibility(View.GONE);
        pageHost.addView(aboutScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TextView updateStatus = launcherLabel("", smallPad);
        updates = new UpdateController(this, (message, available) -> {
            updateStatus.setText(message);
            updateStatus.setVisibility(View.VISIBLE);
            homeUpdate.setText(message);
            homeUpdate.setVisibility(available ? View.VISIBLE : View.GONE);
        }, this::appendTerminal);
        about.addView(ui.heading(LauncherText.get(LauncherText.ABOUT)));
        about.addView(launcherLabel(updates.description(), smallPad));
        updateStatus.setVisibility(View.GONE);
        about.addView(updateStatus);
        about.addView(ui.action(LauncherText.get(LauncherText.CHECK), view -> updates.check(false)));
        Button website = ui.action(LauncherText.get(LauncherText.WEBSITE), view -> updates.openWebsite());
        website.setEnabled(updates.hasSource());

        Button support = ui.action(LauncherText.get(LauncherText.SUPPORT), view -> updates.openSupport());
        support.setEnabled(updates.hasSource());

        about.addView(launcherLabel(LauncherGuide.text(LauncherGuide.UPDATE), smallPad));
        Switch automatic = new Switch(this);
        automatic.setText(LauncherText.get(LauncherText.AUTO));
        automatic.setTextColor(Color.rgb(218, 238, 220));
        automatic.setChecked(getSharedPreferences("ggfm_startup_options", MODE_PRIVATE).getBoolean("check_updates", true));
        automatic.setOnCheckedChangeListener((button, checked) ->
            getSharedPreferences("ggfm_startup_options", MODE_PRIVATE).edit().putBoolean("check_updates", checked).apply());
        automatic.setMinHeight(ui.dp(48));
        automatic.setSwitchPadding(smallPad);
        about.addView(automatic);
        Switch counts = new Switch(this);
        counts.setText(LauncherGuide.text(LauncherGuide.DAILY));
        counts.setTextColor(LauncherStyle.INK);
        counts.setMinHeight(ui.dp(48));
        counts.setSwitchPadding(smallPad);
        counts.setEnabled(updates.hasSource());
        counts.setChecked(updates.hasSource() && getSharedPreferences("ggfm_startup_options", MODE_PRIVATE)
                .getBoolean("daily_starts",true));
        counts.setOnCheckedChangeListener((button,checked) -> getSharedPreferences("ggfm_startup_options", MODE_PRIVATE)
                .edit().putBoolean("daily_starts",checked).apply());
        about.addView(counts);
        automatic.setPadding(0, 0, 0, smallPad);
        about.addView(ui.heading(LauncherGuide.text(LauncherGuide.COMMUNITY)));
        about.addView(ui.action("Discord   /   GitHub",v -> community(false)));
        about.addView(support);
        about.addView(website);
        about.addView(ui.heading(LauncherText.get(LauncherText.REPOSITORIES)));
        about.addView(ui.action("Guitar Girl Resuscitation", view -> UpdateController.openLink(this, "https://github.com/guitar-girl-resuscitation")));
        for (String repo : new String[]{"server", "patch", "patcher"}) {
            about.addView(ui.action("memorial-" + repo, view -> UpdateController.openLink(this,
                    "https://github.com/guitar-girl-resuscitation/guitar-girl-memorial-" + repo)));
        }
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 3; i++) {
            final int page = i;
            navigation[i] = ui.action(LauncherText.get(i == 2 ? LauncherText.SHORT_ABOUT : i),
                    view -> selectLauncherPage(page));
            navigation[i].setGravity(Gravity.CENTER);
            navigation[i].setPadding(0, ui.dp(8), 0, ui.dp(8));
            navigation[i].setTextSize(12);
            tabs.addView(navigation[i], new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        tabs.setPadding(0, smallPad, 0, 0);
        root.addView(tabs);
        selectLauncherPage(0);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            int top = insets.getSystemWindowInsetTop();
            int bottom = insets.getSystemWindowInsetBottom();
            if (Build.VERSION.SDK_INT >= 28) {
                DisplayCutout cutout = insets.getDisplayCutout();
                if (cutout != null) top = Math.max(top, cutout.getSafeInsetTop());
            }
            view.setPadding(pad + insets.getSystemWindowInsetLeft(), smallPad + top,
                    pad + insets.getSystemWindowInsetRight(), smallPad + bottom);
            return insets;
        });
        root.requestApplyInsets();
        return root;
    }

    private TextView launcherLabel(String text, int padding) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(13);
        label.setTextColor(LauncherStyle.MUTED);
        label.setPadding(padding, padding, padding, padding);
        return label;
    }

    private void selectLauncherPage(int selected) {
        if (selected==1 && slots!=null) slots.refresh();
        for (int i = 0; i < launcherPages.length; i++) {
            launcherPages[i].setVisibility(i == selected ? View.VISIBLE : View.GONE);
            boolean active = selected == i;
            navigation[i].setSelected(active);
            navigation[i].setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            ui.surface(navigation[i], active ? 0xff402536 : LauncherStyle.PANEL,
                    active ? LauncherStyle.PINK : LauncherStyle.MUTED);
        }
    }

    private void startBootstrap() {
        if (!saveTransfer.freezeForStartup()) return;
        if (!STARTED.compareAndSet(false, true)) {
            appendTerminal("[WARN] bootstrap: startup already running");
            return;
        }
        updates.reportStart();
        RuntimeJournal.start(visibleLog.toString());
        String diagnosticPath = RuntimeJournal.startupPath();
        if (!diagnosticPath.isEmpty()) getSharedPreferences("ggfm_diagnostics", MODE_PRIVATE).edit()
                .putString("last_session", new java.io.File(diagnosticPath).getParentFile().getName()).apply();
        StringBuilder splits = new StringBuilder();
        if (getApplicationInfo().splitSourceDirs != null)
            for (String path : getApplicationInfo().splitSourceDirs)
                splits.append(new java.io.File(path).getName()).append(' ');
        RuntimeJournal.event("process bits=" + (android.os.Process.is64Bit() ? 64 : 32)
                + " android=" + Build.VERSION.RELEASE + " quick=" + fastStart + " splits=" + splits);
        getSharedPreferences("ggfm_diagnostics", MODE_PRIVATE).edit().remove("fatal_java").apply();
        logEpochMillis = System.currentTimeMillis();
        startButton.setEnabled(false);
        fastStartSwitch.setEnabled(false);
        fastStartSwitch.setVisibility(View.GONE);
        reminders.setVisibility(View.GONE);
        guidance.setVisibility(View.GONE);
        ui.surface(startButton, LauncherStyle.PANEL, LauncherStyle.MINT);
        startButton.setTextColor(LauncherStyle.MINT);
        startButton.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        startButton.setText(words.startingServer);
        try {
            startupStage = "native.banner.load";
            appendBanner();
            nativeLogsAvailable = true;
            append("native.banner: library and entry point ready");
            mainHandler.postDelayed(() -> {
                logPumpRunning = true;
                lastHeartbeat = android.os.SystemClock.elapsedRealtime();
                mainHandler.post(logPump);
                new Thread(this::bootstrap, "ggfm-visible-bootstrap").start();
            }, cosmeticDelay(900L));
        } catch (Throwable failure) {
            Log.e(TAG, "bootstrap: native banner initialization failed", failure);
            // This can fail before the Rust logger exists. Keep the linker
            // message (missing library/symbol/ABI) visible in user screenshots.
            appendTerminal("[INFO] android: sdk=" + Build.VERSION.SDK_INT
                    + " abis=" + java.util.Arrays.toString(Build.SUPPORTED_ABIS));
            appendTerminal("[INFO] package: " + getPackageName()
                    + " nativeLibraryDir=" + getApplicationInfo().nativeLibraryDir
                    + " splits=" + java.util.Arrays.toString(getApplicationInfo().splitSourceDirs));
            appendError("bootstrap: " + startupFailureDetails(failure));
        }
    }

    static String startupFailureDetails(Throwable failure) {
        StringBuilder details = new StringBuilder();
        // Bound the cause chain, including malformed/cyclic third-party errors.
        for (int depth = 0; failure != null && depth < 4; depth++) {
            if (depth != 0) details.append("\ncaused by: ");
            details.append(failure.getClass().getSimpleName()).append(": ")
                    .append(String.valueOf(failure.getMessage()));
            StackTraceElement[] trace = failure.getStackTrace();
            for (int frame = 0; frame < Math.min(trace.length, 8); frame++)
                details.append("\n  at ").append(trace[frame]);
            Throwable cause = failure.getCause();
            if (cause == failure) break;
            failure = cause;
        }
        return details.toString();
    }

    private void bootstrap() {
        long visibleSince = System.currentTimeMillis();
        try {
            Application app = (Application) getApplicationContext();
            long nowMillis = System.currentTimeMillis();
            long nowSeconds = nowMillis / 1_000L;
            int offsetMinutes = TimeZone.getDefault().getOffset(nowMillis) / 60_000;
            String capability = newCapability();
            updates.restrictLegacyNetworking();
            append("transport: game RPC stays in process");
            append("server: startup requested before Unity initialization");
            Log.i(TAG, "bootstrap: starting embedded server before Unity");
            startupStage = "server.start/database/login";
            append("storage: filesDir=" + app.getFilesDir() + " usableBytes=" + app.getFilesDir().getUsableSpace());
            int result = MemorialNative.startServer(
                    app.getFilesDir().getAbsolutePath(), app.getAssets(), nowSeconds,
                    offsetMinutes, capability, RuntimeJournal.startupPath());
            RuntimeJournal.event("native.startServer returned " + result);
            drainServerLogs();
            if (result != 0) {
                throw new IllegalStateException("native startup result " + result + ": " + startupCodeHint(result));
            }
            drainServerLogs();
            appendBlankLine();
            pauseMilestone("link    ...... ok");
            pauseMilestone("[INFO] AIRISUTEK TRANSPORT ON / local router ready");
            appendBlankLine();
            pauseMilestone("asset   ...... ok");
            pauseMilestone("table   ...... ok");
            pauseMilestone("[INFO] AIRISUTEK MEMORY ONLINE / master mounted");
            appendBlankLine();
            pauseMilestone("server  ...... ok");
            pauseMilestone("save    ...... ok");
            pauseMilestone("");
            pauseMilestone("FOUND");
            append("server: startServer returned success; database, identity and local router ready");
            Log.i(TAG, "bootstrap: server, database, login and USN are ready");

            runOnUiThread(() -> startButton.setText(words.loadingRuntime));
            startupStage = "native.sdk.compatibility";
            append("sdk: loading retired native compatibility library");
            int sdkResult = MemorialNative.prepareRetiredNativeSdks();
            if (sdkResult != 0) {
                throw new IllegalStateException("retired native SDK Hook result " + sdkResult);
            }
            append("sdk: retired native SDK compatibility installed");
            Log.i(TAG, "bootstrap: retired native SDK compatibility is ready");

            startupStage = "admin/lifecycle";
            append("admin: initializing authenticated local client and lifecycle");
            String passReply = MemorialAdminClient.request("GET", "/memorial/v1/star-pass", "", 0);
            if (passReply.startsWith("200\n")) {
                org.json.JSONObject pass = new org.json.JSONObject(passReply.substring(4));
                int active = pass.getInt("activeSeason");
                MemorialPanel.rememberPass(active);
                long loginDay = Math.floorDiv(nowSeconds + offsetMinutes * 60L, 86400L);
                boolean hasAnchor = pass.has("anchorSeason") && pass.has("anchorDay");
                MemorialNative.setPassAnchor(hasAnchor ? pass.getLong("anchorDay") : loginDay,
                        hasAnchor ? pass.getInt("anchorSeason") : active);
                append("pass: server selected season " + active);
            } else {
                append("[WARN] pass: season lookup failed; using original subscription windows");
            }
            RuntimeJournal.event("pass lookup and admin initialization complete");
            LilyNotifications.begin(app);
            MemorialLifecycle.register(app);
            runOnUiThread(() -> patchRuntimeAndLaunch(visibleSince));
        } catch (Throwable failure) {
            Log.e(TAG, "bootstrap failed", failure);
            appendError(startupFailureDetails(failure));
        }
    }

    private void patchRuntimeAndLaunch(long visibleSince) {
        try {
            startupStage = "runtime.unity.load";
            append("runtime: loading Unity and IL2CPP through Unity NativeLoader");
            MemorialNative.loadGameRuntime(getApplicationInfo().nativeLibraryDir);
            startupStage = "runtime.hooks.install";
            append("runtime: Unity libraries ready, verifying game methods");
            int result = MemorialNative.installRuntimeHooks(false);
            if (result != 0) {
                throw new IllegalStateException("game Hook installation result " + result);
            }
            append("runtime: gameplay Hooks ready");
            appendTerminal("[SCENE] AIRISUTEK PATCH LINK ... READY");
            drainServerLogs();
            logPumpRunning = false;
            mainHandler.removeCallbacks(logPump);
            appendBlankLine();
            mainHandler.postDelayed(() -> runFinalRitual(visibleSince, 0), cosmeticDelay(650L));
        } catch (Throwable failure) {
            Log.e(TAG, "runtime patch failed", failure);
            appendError(startupFailureDetails(failure));
        }
    }

    private void scheduleUnityLaunch(long visibleSince) {
        long remaining = cosmeticDelay(MINIMUM_VISIBLE_MILLIS)
                - (System.currentTimeMillis() - visibleSince);
        // Always leave the final welcome line visible for a full second.
        getWindow().getDecorView().postDelayed(this::launchUnity,
                fastStart ? 0L : Math.max(cosmeticDelay(1_000L), remaining));
    }

    private void launchUnity() {
        if (updates != null && updates.isPromptShowing()) {
            mainHandler.postDelayed(this::launchUnity, 300L);
            return;
        }
        logPumpRunning = false;
        try {
            startButton.setText(words.launching);
            startupStage = "unity.activity.launch";
            append("scene: launching " + UNITY_ACTIVITY + "; runtime Hooks ready");
            bringUnityToFront();
            UNITY_RELEASED = true;
        } catch (Throwable failure) {
            UNITY_RELEASED = false;
            appendError(startupFailureDetails(failure));
        }
    }

    private void bringUnityToFront() {
        Intent intent = new Intent();
        intent.setClassName(this, UNITY_ACTIVITY);
        intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION
                | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        RuntimeJournal.event("Unity activity launch requested");
        startActivity(intent);
        RuntimeJournal.event("Unity activity launch dispatched");
        overridePendingTransition(0, 0);
        finish();
    }

    private void append(String line) {
        Log.i(TAG, line);
        appendTerminal("[INFO] " + line);
    }

    private void appendError(String line) {
        if (startupView != null) { setContentView(startupView); startupView = null; }
        RuntimeJournal.event("startup failure " + startupStage + " " + line);
        Log.e(TAG, line);
        drainServerLogs();
        logPumpRunning = false;
        mainHandler.removeCallbacks(logPump);
        appendTerminal("[ERROR] stage=" + startupStage + "\n" + line);
        runOnUiThread(() -> {
            selectLauncherPage(0);
            startButton.setVisibility(View.GONE);
            guidance.setTextColor(LauncherStyle.PINK);
            guidance.setText(words.failed);
            guidance.setVisibility(View.VISIBLE);
            if (updates.hasSource()) failureHelp.setVisibility(View.VISIBLE);
            startButton.setEnabled(false);
        });
    }

    private void pauseMilestone(String line) throws InterruptedException {
        if (line.isEmpty()) {
            appendBlankLine();
        } else {
            appendTerminal(line);
        }
        if (!fastStart) Thread.sleep(cosmeticDelay(400L));
    }

    private long cosmeticDelay(long millis) { return TerminalText.cosmeticDelay(millis, fastStart); }

    private void runFinalRitual(long visibleSince, int stage) {
        final String[][] ritual = TerminalText.RITUAL;
        if (fastStart) {
            // This branch is reached only after all real readiness checks succeed.
            for (String[] command : ritual) {
                appendTerminal(command[0]);
                appendTerminal(command[1]);
                appendBlankLine();
            }
            drainServerLogs();
            appendTerminal("Welcome home, Lily!");
            scheduleUnityLaunch(visibleSince);
            return;
        }
        if (stage < ritual.length) {
            typeCommand(visibleSince, stage, visibleLog.length(), 0);
            return;
        }
        drainServerLogs();
        logPumpRunning = false;
        mainHandler.removeCallbacks(logPump);
        appendBlankLine();
        animateWelcomeDivider(visibleSince, visibleLog.length(), 0);
    }

    private void replaceStreamLine(int start, String line) {
        visibleLog.replace(start, visibleLog.length(), line);
        visibleLog.setSpan(new ForegroundColorSpan(Color.rgb(203, 166, 247)),
                start, visibleLog.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        logView.setText(visibleLog);
        logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
    }

    private void typeCommand(long since, int stage, int start, int count) {
        String command = TerminalText.RITUAL[stage][0];
        int end = Math.min(command.length(), count + 2);
        replaceStreamLine(start, command.substring(0, end));
        if (end < command.length()) {
            mainHandler.postDelayed(() -> typeCommand(since, stage, start, end), cosmeticDelay(TerminalText.TYPE_FRAME_MS));
        } else {
            appendBlankLine();
            mainHandler.postDelayed(() -> spinCommand(since, stage, visibleLog.length(), 0),
                    cosmeticDelay(TerminalText.COMMAND_OUTPUT_DELAY_MS));
        }
    }

    private void spinCommand(long since, int stage, int start, int frame) {
        if (frame < TerminalText.SPINNER_FRAMES) {
            replaceStreamLine(start, "  " + TerminalText.spinner(frame) + " ...");
            mainHandler.postDelayed(() -> spinCommand(since, stage, start, frame + 1),
                    cosmeticDelay(TerminalText.SPINNER_FRAME_MS));
            return;
        }
        replaceStreamLine(start, TerminalText.RITUAL[stage][1] + "\n\n");
        mainHandler.postDelayed(() -> runFinalRitual(since, stage + 1), cosmeticDelay(TerminalText.NEXT_COMMAND_DELAY_MS));
    }

    private void animateWelcomeDivider(long visibleSince, int start, int step) {
        // Ceremony only, after real readiness checks; never a fabricated server percentage.
        replaceStreamLine(start, TerminalText.progress(step));
        if (step < TerminalText.PROGRESS_STEPS) {
            mainHandler.postDelayed(() -> animateWelcomeDivider(visibleSince, start, step + 1), cosmeticDelay(65L));
        } else {
            mainHandler.postDelayed(() -> {
                appendBlankLine(); appendBlankLine();
                appendTerminal("Welcome home, Lily!");
                scheduleUnityLaunch(visibleSince);
            }, cosmeticDelay(350L));
        }
    }

    private void appendBlankLine() {
        runOnUiThread(() -> {
            visibleLog.append('\n');
            logView.setText(visibleLog);
            logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
        });
    }

    private final Runnable logPump = new Runnable() {
        @Override public void run() {
            drainServerLogs();
            long now = android.os.SystemClock.elapsedRealtime();
            if (logPumpRunning && now - lastHeartbeat >= 10000L) {
                lastHeartbeat = now;
                append("startup.wait: stage=" + startupStage + "; still waiting, no failure assumed");
            }
            if (logPumpRunning) mainHandler.postDelayed(this, 100L);
        }
    };

    private void drainServerLogs() {
        if (!nativeLogsAvailable || diagnosticDrainFailed) return;
        String batch;
        try { batch = MemorialNative.drainServerLogs(); }
        catch (Throwable failure) {
            diagnosticDrainFailed = true;
            logPumpRunning = false;
            appendTerminal("[ERROR] diagnostics.native-drain: " + startupFailureDetails(failure));
            return;
        }
        if (batch == null || batch.isEmpty()) return;
        for (String line : batch.split("\\n")) {
            if (!line.isEmpty()) appendTerminal("│ " + line);
        }
    }

    private void appendTerminal(String line) {
        long elapsed = logEpochMillis == 0L
                ? 0L : Math.max(0L, System.currentTimeMillis() - logEpochMillis);
        String timestamp = String.format(Locale.ROOT, "[%02d:%02d.%03d] ",
                elapsed / 60_000L, (elapsed / 1_000L) % 60L, elapsed % 1_000L);
        runOnUiThread(() -> {
            int start = visibleLog.length();
            visibleLog.append(timestamp).append(line).append('\n');
            String severity = TerminalText.severity(line);
            int color = "ERROR".equals(severity) ? Color.rgb(255, 116, 116)
                    : "WARN".equals(severity) ? Color.rgb(255, 203, 107)
                    : "INFO".equals(severity) ? Color.rgb(156, 220, 254)
                    : "WELCOME".equals(severity) ? Color.rgb(203, 166, 247)
                    : Color.rgb(195, 232, 174);
            visibleLog.setSpan(new ForegroundColorSpan(color), start, visibleLog.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (visibleLog.length() > MAX_VISIBLE_LOG_CHARS) {
                int trim = visibleLog.toString().indexOf("\n", visibleLog.length() - MAX_VISIBLE_LOG_CHARS);
                if (trim > 0) visibleLog.delete(0, trim + 1);
            }
            logView.setText(visibleLog);
            RuntimeJournal.startupLine(timestamp + line);
            logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
        });
    }

    private void appendBanner() {
        int columns = bannerView.availableColumns(logScroll.getWidth());
        bannerView.setBanner(MemorialNative.startupBanner(columns));
        bannerScroll.setVisibility(View.VISIBLE);
        // Keep pre-banner environment/update diagnostics in the exported report.
        Log.i(TAG, "terminal: Rust ANSI Shadow banner; columns=" + columns
                + " layout=" + (columns >= 66 ? "66-single" : "46-split"));
    }

    private void exportDiagnostics(boolean previous) {
        pendingReport = TerminalText.diagnosticReport(previous ? previousReport : visibleLog.toString() + "\n" + RuntimeJournal.current());
        if (pendingReport.isEmpty()) {
            android.widget.Toast.makeText(this, DiagnosticText.get(2), android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/plain")
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(Intent.EXTRA_TITLE, previous ? "ggfm-previous-diagnostics.txt" : "ggfm-diagnostics.txt");
            startActivityForResult(intent, EXPORT_DIAGNOSTICS);
        } catch (Exception failure) {
            appendTerminal("[ERROR] diagnostics.document-picker: " + startupFailureDetails(failure));
        }
    }

    private void copyDiagnostics() {
        try {
            android.content.ClipboardManager clipboard = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (clipboard == null) throw new IllegalStateException("clipboard service unavailable");
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("GGFM diagnostics", visibleLog.toString()));
            android.widget.Toast.makeText(this, DiagnosticText.get(5), android.widget.Toast.LENGTH_SHORT).show();
        } catch (Exception failure) {
            appendTerminal("[ERROR] diagnostics.clipboard: " + startupFailureDetails(failure));
        }
    }

    static String startupCodeHint(int result) {
        switch (result) {
            case -5: return "server thread could not start; see native diagnostics";
            case -6: return "server readiness failed; see preceding catalog/database/runtime error";
            case -7: return "master asset materialization failed; source asset/storage details above";
            case -10: return "Patch/Server ABI mismatch; matched runtime artifacts required";
            case -11: return "native loader/Hook preparation failed; not a network connectivity error";
            case -12: return "Java VM/admin bridge initialization failed";
            case -13: return "Patch/Server policy mismatch; matched runtime artifacts required";
            case -14: return "login returned no valid active USN";
            case -15: return "active USN could not be bound; process identity cannot change during play";
            default: return "startup or login rejected; consult stage and native diagnostics above";
        }
    }

    private Typeface terminalTypeface() {
        // Some OEM theme engines replace the named MONOSPACE family with a
        // proportional user font. An explicit system font is a custom typeface
        // and does not require bundling a font or any original game resources.
        File font = new File("/system/fonts/DroidSansMono.ttf");
        if (font.isFile() && font.canRead()) {
            try {
                Typeface face = Typeface.createFromFile(font);
                Log.i(TAG, "terminal: explicit DroidSansMono loaded");
                return face;
            } catch (RuntimeException failure) {
                Log.w(TAG, "terminal: explicit monospace unavailable; using platform family", failure);
            }
        }
        return Typeface.MONOSPACE;
    }

    private static String startAction(Locale locale) {
        String language = locale.getLanguage();
        if ("zh".equals(language)) {
            boolean traditional = "TW".equals(locale.getCountry())
                    || "HK".equals(locale.getCountry()) || "MO".equals(locale.getCountry())
                    || "Hant".equals(locale.getScript());
            return traditional ? "啟動紀念版" : "启动纪念版";
        }
        if ("ko".equals(language)) return "메모리얼 에디션 시작";
        if ("ja".equals(language)) return "メモリアル版を起動";
        if ("vi".equals(language)) return "Khởi động bản lưu niệm";
        if ("es".equals(language)) return "Iniciar edición memorial";
        if ("it".equals(language)) return "Avvia edizione memoriale";
        if ("id".equals(language)) return "Mulai edisi memorial";
        if ("th".equals(language)) return "เริ่มฉบับอนุสรณ์";
        if ("pt".equals(language)) return "Iniciar edição memorial";
        if ("hi".equals(language)) return "स्मारक संस्करण शुरू करें";
        return "Start memorial build";
    }

    private static String newCapability() {
        byte[] random = new byte[32];
        new SecureRandom().nextBytes(random);
        StringBuilder value = new StringBuilder(64);
        for (byte item : random) value.append(String.format(Locale.ROOT, "%02x", item & 0xff));
        return value.toString();
    }

    private static final class Words {
        final String title;
        final String preparing;
        final String startingServer;
        final String databaseReady;
        final String loadingRuntime;
        final String hooksReady;
        final String launching;
        final String failed;
        final String alreadyRunning;

        Words(String title, String preparing, String startingServer, String databaseReady,
              String loadingRuntime, String hooksReady, String launching, String failed,
              String alreadyRunning) {
            this.title = title;
            this.preparing = preparing;
            this.startingServer = startingServer;
            this.databaseReady = databaseReady;
            this.loadingRuntime = loadingRuntime;
            this.hooksReady = hooksReady;
            this.launching = launching;
            this.failed = failed;
            this.alreadyRunning = alreadyRunning;
        }

        static Words forLocale(Locale locale) {
            String language = locale.getLanguage();
            if ("zh".equals(language)) {
                boolean traditional = "TW".equals(locale.getCountry())
                        || "HK".equals(locale.getCountry()) || "MO".equals(locale.getCountry());
                return traditional
                    ? new Words("Guitar Girl Fan Memorial Build", "正在準備紀念版環境…",
                        "正在啟動內建伺服器…", "資料庫、存檔身份與本機連接埠已就緒",
                        "正在載入遊戲執行環境…", "客戶端補丁與網路邊界已就緒", "正在進入 Guitar Girl…",
                        "啟動失敗；已停止進入遊戲", "啟動流程已在執行")
                    : new Words("Guitar Girl Fan Memorial Build", "正在准备纪念版环境…",
                        "正在启动内建服务端…", "数据库、存档身份与本机端口已就绪",
                        "正在加载游戏运行环境…", "客户端补丁与网络边界已就绪", "正在进入 Guitar Girl…",
                        "启动失败；已停止进入游戏", "启动流程已在运行");
            }
            if ("ko".equals(language)) return new Words("Guitar Girl Fan Memorial Build",
                "메모리얼 환경 준비 중…", "내장 서버 시작 중…", "데이터베이스와 저장 ID 준비 완료",
                "게임 런타임 로드 중…", "클라이언트 패치와 네트워크 경계 준비 완료", "Guitar Girl 시작 중…",
                "시작 실패; 게임 실행을 중단했습니다", "시작 절차가 이미 실행 중입니다");
            if ("ja".equals(language)) return new Words("Guitar Girl Fan Memorial Build",
                "メモリアル環境を準備中…", "内蔵サーバーを起動中…", "データベースとセーブIDの準備完了",
                "ゲームランタイムを読み込み中…", "クライアントパッチと通信境界の準備完了", "Guitar Girlを起動中…",
                "起動に失敗したためゲームを停止しました", "起動処理は既に実行中です");
            if ("vi".equals(language)) return new Words("Guitar Girl Fan Memorial Build",
                "Đang chuẩn bị bản lưu niệm…", "Đang khởi động máy chủ tích hợp…",
                "Cơ sở dữ liệu và danh tính bản lưu đã sẵn sàng", "Đang tải môi trường trò chơi…", "Bản vá và giới hạn mạng đã sẵn sàng",
                "Đang mở Guitar Girl…", "Khởi động thất bại; trò chơi chưa được mở", "Đang khởi động");
            if ("es".equals(language)) return new Words("Guitar Girl Fan Memorial Build",
                "Preparando la edición memorial…", "Iniciando el servidor integrado…",
                "Base de datos e identidad de guardado listas", "Cargando el entorno del juego…", "Parche y límite de red listos",
                "Iniciando Guitar Girl…", "Error de inicio; el juego no se abrió", "El inicio ya está en curso");
            if ("it".equals(language)) return new Words("Guitar Girl Fan Memorial Build",
                "Preparazione dell'edizione memoriale…", "Avvio del server integrato…",
                "Database e identità di salvataggio pronti", "Caricamento dell'ambiente di gioco…", "Patch e limite di rete pronti",
                "Avvio di Guitar Girl…", "Avvio non riuscito; gioco non aperto", "Avvio già in corso");
            if ("id".equals(language)) return new Words("Guitar Girl Fan Memorial Build",
                "Menyiapkan edisi memorial…", "Memulai server bawaan…",
                "Basis data dan identitas simpanan siap", "Memuat runtime game…", "Patch dan batas jaringan siap",
                "Membuka Guitar Girl…", "Gagal memulai; game tidak dibuka", "Proses mulai sedang berjalan");
            if ("th".equals(language)) return new Words("Guitar Girl Fan Memorial Build",
                "กำลังเตรียมฉบับอนุสรณ์…", "กำลังเริ่มเซิร์ฟเวอร์ในตัว…",
                "ฐานข้อมูลและตัวตนเซฟพร้อมแล้ว", "กำลังโหลดระบบเกม…", "แพตช์และขอบเขตเครือข่ายพร้อมแล้ว",
                "กำลังเปิด Guitar Girl…", "เริ่มไม่สำเร็จ; ยังไม่เปิดเกม", "กำลังเริ่มระบบอยู่");
            if ("pt".equals(language)) return new Words("Guitar Girl Fan Memorial Build",
                "Preparando a edição memorial…", "Iniciando o servidor integrado…",
                "Banco de dados e identidade do save prontos", "Carregando o ambiente do jogo…", "Patch e limite de rede prontos",
                "Abrindo Guitar Girl…", "Falha na inicialização; jogo não aberto", "Inicialização em andamento");
            if ("hi".equals(language)) return new Words("Guitar Girl Fan Memorial Build",
                "स्मारक संस्करण तैयार हो रहा है…", "अंतर्निहित सर्वर शुरू हो रहा है…",
                "डेटाबेस और सेव पहचान तैयार हैं", "गेम रनटाइम लोड हो रहा है…", "क्लाइंट पैच और नेटवर्क सीमा तैयार हैं",
                "Guitar Girl शुरू हो रहा है…", "शुरुआत विफल; गेम नहीं खोला गया", "शुरुआत पहले से चल रही है");
            return new Words("Guitar Girl Fan Memorial Build", "Preparing the memorial runtime…",
                "Starting the embedded server…", "Database, save identity and local port are ready", "Loading the game runtime…",
                "Client patches and network boundary are ready", "Starting Guitar Girl…",
                "Startup failed; the game was not opened", "Startup is already in progress");
        }
    }
}
