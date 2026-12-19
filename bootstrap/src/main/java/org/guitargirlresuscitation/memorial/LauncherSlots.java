package org.guitargirlresuscitation.memorial;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputFilter;
import android.widget.*;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;
import static org.guitargirlresuscitation.memorial.LauncherGuide.*;

/** Uses the same single-writer gate as export. No live Unity identity changes. */
final class LauncherSlots {
    private final Activity activity;
    private final LauncherStyle ui;
    private final SaveTransferController gate;
    private final LinearLayout rows;
    private final TextView selected;

    LauncherSlots(Activity a, LauncherStyle style, SaveTransferController transfer,
                  LinearLayout host, TextView selected) {
        this.activity=a; ui=style; gate=transfer; rows=host; this.selected=selected;
        gate.onChanged = this::refresh;
        gate.onLock = locked -> {
            for (int i=0; i<rows.getChildCount(); i++) rows.getChildAt(i).setEnabled(!locked);
        };
    }

    void refresh() { run(0,0,""); }

    private void run(int op, long id, String name) {
        if (!gate.lockSlots()) return;
        new Thread(() -> {
            JSONArray data=null;
            try {
                String dir = activity.getFilesDir().getAbsolutePath();
                if (op != 0 && MemorialNative.slots(dir,op,id,name.getBytes(StandardCharsets.UTF_8)) == null)
                    throw new IllegalStateException("slot operation failed");
                byte[] raw = MemorialNative.slots(dir,0,0,new byte[0]);
                if (raw == null) throw new IllegalStateException("slot listing failed");
                data = new JSONArray(new String(raw,StandardCharsets.UTF_8));
            } catch (Exception | LinkageError e) {
                RuntimeJournal.event("launcher slots: "+e.getClass().getSimpleName());
            }
            JSONArray result=data;
            activity.runOnUiThread(() -> {
                gate.unlockSlots();
                if (activity.isFinishing() || activity.isDestroyed()) return;
                rows.removeAllViews();
                selected.setText(LauncherText.get(LauncherText.INTRO));
                if (result == null) {
                    rows.addView(ui.label(text(ERROR),14,LauncherStyle.PINK));
                    return;
                }
                boolean pending=false;
                for (int i=0;i<result.length();i++) pending |= result.optJSONObject(i).optBoolean("pending");
                for (int i=0;i<result.length();i++) {
                    JSONObject item=result.optJSONObject(i);
                    long usn=item.optLong("usn");
                    String alias=item.optString("displayName");
                    String title=alias+"   ·   Lily Lv."+item.optLong("lilyLevel",1);
                    boolean next=item.optBoolean(pending?"pending":"active");
                    if (next) selected.setText(title);
                    Button row=ui.action((next?"✓  ":"")+title+(next?"   /   "+text(NEXT):""),v -> {
                        String[] actions=next ? new String[]{text(RENAME)} : new String[]{text(RENAME),text(SELECT)};
                        new AlertDialog.Builder(activity).setTitle(title).setItems(actions,(dialog,index) -> {
                            if (index==0) edit(usn,alias);
                            else run(3,usn,"");
                        }).setNegativeButton(android.R.string.cancel,null).show();
                    });
                    if (next) ui.surface(row,LauncherStyle.PANEL,LauncherStyle.MINT);
                    rows.addView(row);
                }
                if (result.length()==0) rows.addView(ui.label(text(EMPTY),14,LauncherStyle.MUTED));
                rows.addView(ui.action("+   "+text(NEW),v -> edit(0,"")));
            });
        },"ggfm-offline-slots").start();
    }

    private void edit(long id,String name) {
        EditText input=new EditText(activity);
        input.setSingleLine();
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32)});
        input.setHint(text(NAME));
        input.setText(name);
        input.selectAll();
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle(text(id==0?NEW:RENAME))
                .setView(input).setPositiveButton(android.R.string.ok,null)
                .setNegativeButton(android.R.string.cancel,null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String alias=input.getText().toString().trim();
            if (alias.isEmpty() || alias.matches(".*[\\p{Cntrl}].*")) { input.setError(text(NAME)); return; }
            dialog.dismiss();
            run(id==0?1:2,id,alias);
        });
    }
}
