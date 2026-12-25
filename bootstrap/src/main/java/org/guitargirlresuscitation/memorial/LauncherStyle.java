package org.guitargirlresuscitation.memorial;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Resource-free styling for the pre-Unity activity. */
final class LauncherStyle {
    static final int BG=0xff141118, PANEL=0xff25202c, INK=0xfff8f2f6,
            MUTED=0xffc5bbcd, PINK=0xffff90b2, MINT=0xff90e0cb;
    private final Context context;
    LauncherStyle(Context context) { this.context=context; }
    int dp(int v) { return Math.round(v * context.getResources().getDisplayMetrics().density); }

    TextView label(String text, int size, int color) {
        TextView v=new TextView(context);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color);
        return v;
    }

    TextView heading(String text) {
        TextView v=label(text,15,PINK);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setPadding(0,dp(16),0,dp(8));
        if (android.os.Build.VERSION.SDK_INT >= 28) v.setAccessibilityHeading(true);
        return v;
    }

    void surface(Button b, int fill, int color) {
        GradientDrawable background=new GradientDrawable();
        background.setColor(fill);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff), background, null));
        b.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled},{}},
                new int[]{fill == PINK ? BG : 0xffaca2b7,color}));
        b.setStateListAnimator(null);
        b.setElevation(0);
    }

    Button action(String text, View.OnClickListener click) {
        Button b=new Button(context);
        surface(b,PANEL,INK);
        b.setAllCaps(false);
        b.setText(text);
        b.setTextSize(14);
        b.setMinHeight(dp(48));
        b.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        b.setPadding(dp(14),dp(10),dp(14),dp(10));
        b.setOnClickListener(click);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.bottomMargin=dp(3);
        b.setLayoutParams(p);
        return b;
    }

    android.widget.Switch option(String title, String hint, boolean checked) {
        android.widget.Switch control = new android.widget.Switch(context);
        control.setSingleLine(false);
        control.setTextSize(15);
        control.setTextColor(INK);
        control.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        control.setMinHeight(dp(64));
        control.setPadding(dp(14),dp(11),dp(14),dp(11));
        control.setSwitchPadding(dp(12));
        control.setThumbTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}}, new int[]{PINK, MUTED}));
        control.setTrackTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}}, new int[]{0xff9c4767,0xff5d5068}));
        control.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),
                new android.graphics.drawable.ColorDrawable(PANEL), null));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1,-2);
        params.bottomMargin=dp(2);
        control.setLayoutParams(params);
        optionText(control,title,hint);
        control.setChecked(checked);
        return control;
    }

    void optionText(android.widget.Switch control, String title, String hint) {
        android.text.SpannableString text = new android.text.SpannableString(title+"\n"+hint);
        int flag = android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;
        text.setSpan(new android.text.style.StyleSpan(Typeface.BOLD),0,title.length(),flag);
        text.setSpan(new android.text.style.RelativeSizeSpan(0.84f),title.length()+1,text.length(),flag);
        text.setSpan(new android.text.style.ForegroundColorSpan(MUTED),title.length()+1,text.length(),flag);
        control.setText(text);
    }

    View masthead(boolean compact) {
        LinearLayout row=new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout title=new LinearLayout(context);
        title.setOrientation(LinearLayout.VERTICAL);
        TextView wordmark=label("Guitar Girl",compact?20:28,INK);
        wordmark.setTypeface(Typeface.DEFAULT_BOLD);
        wordmark.setLetterSpacing(-0.035f);
        title.addView(wordmark);
        TextView edition=label("FAN MEMORIAL BUILD",11,PINK);
        edition.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        edition.setLetterSpacing(0.12f);
        title.addView(edition);
        row.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        row.setPadding(0,0,0,dp(compact?6:14));
        return row;
    }
}
