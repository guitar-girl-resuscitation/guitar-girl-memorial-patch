package org.guitargirlresuscitation.memorial;

import android.app.Activity;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.Gravity;
import android.view.WindowManager;
import java.util.ArrayDeque;

/** An application subwindow over Unity’s SurfaceView. No overlay permission or input channel. */
final class GameLog extends Drawable implements Runnable {
    private static final ArrayDeque<String> lines=new ArrayDeque<>();
    private static GameLog active;
    private static volatile boolean recording;
    private final View host;
    private final WindowManager wm;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private String[] visible=new String[0];
    private static int serial;
    private int rendered=-1;

    static boolean enabled(Activity a){
        return a.getSharedPreferences("ggfm_startup_options",Context.MODE_PRIVATE).getBoolean("game_log",false);
    }
    static void attach(Activity a){
        detach();
        recording=enabled(a);
        if(recording){
            final GameLog layer=new GameLog(a);
            active=layer;
            View decor=a.getWindow().getDecorView();
            decor.post(()->{
                if(active!=layer || decor.getWindowToken()==null || a.isFinishing() || a.isDestroyed())return;
                WindowManager.LayoutParams p=new WindowManager.LayoutParams(-1,Math.round(110*layer.dp),
                        WindowManager.LayoutParams.TYPE_APPLICATION_PANEL,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT);
                p.gravity=Gravity.TOP;p.token=decor.getWindowToken();
                p.setTitle("GGFM Live Log");
                try{layer.wm.addView(layer.host,p);layer.run();}
                catch(RuntimeException e){detach();RuntimeJournal.event("overlay error="+e.getClass().getSimpleName());}
            });
        }else synchronized(lines){lines.clear();}
    }
    static void detach(){
        if(active!=null){
            active.host.removeCallbacks(active);
            if(active.host.getParent()!=null)active.wm.removeViewImmediate(active.host);
            active=null;
        }
    }
    static void offer(String raw){
        if(!recording)return;
        if(raw.startsWith("diag save decoded")||raw.startsWith("admin GET"))return;
        String s=raw.replace('\n',' ');
        if(s.contains("capability")||s.contains("token")||s.contains("uuid")||s.contains("userId"))return;
        s=s.replaceAll("(?i)usn=[0-9]+","usn=*").replace("diag server ","").replace("diag ","");
        s=s.replace("seq=Some(","#").replace(") response_bytes="," bytes=").replace(" elapsed_ms="," ms=").replaceAll("#([0-9]+)\\)", "#$1");
        synchronized(lines){
            if(lines.size()>=6)lines.removeFirst();
            lines.addLast(s.substring(0,Math.min(s.length(),120)));serial++;
        }
    }
    private GameLog(Activity activity){
        wm=activity.getWindowManager();
        host=new View(activity);
        host.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        host.setBackground(this);
        dp=activity.getResources().getDisplayMetrics().density;
        paint.setTypeface(Typeface.MONOSPACE);paint.setTextSize(10.5f*dp);
    }
    public void run(){
        if(active!=this)return;

        synchronized(lines){
            if(serial!=rendered){visible=lines.toArray(new String[0]);rendered=serial;invalidateSelf();}
        }
        host.postDelayed(this,250);
    }
    public void draw(Canvas c){
        if(getBounds().width()<1)return;
        paint.clearShadowLayer();
        paint.setColor(0x71100e17);c.drawRect(0,8*dp,getBounds().width(),(28+visible.length*13)*dp,paint);
        paint.setShadowLayer(2*dp,0,0,0xff100e17);
        paint.setColor(0xff98ffd5);c.drawText("GGFM  /  LIVE",7*dp,21*dp,paint);
        int y=35;
        for(String line:visible){
            paint.setColor(line.contains("error")||line.contains("reject")?0xffff9aba:0xfff8f5ff);
            int n=paint.breakText(line,true,Math.max(1,getBounds().width()-14*dp),null);
            c.drawText(line,0,n,7*dp,y*dp,paint);y+=13;
        }
    }
    public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    public void setAlpha(int alpha){}
    public void setColorFilter(ColorFilter filter){}
}
