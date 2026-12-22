package org.guitargirlresuscitation.memorial;

import android.app.Activity;
import android.os.*;
import android.content.Intent;
import android.view.Gravity;
import android.widget.TextView;

/** The transient handoff process never opens the game DB or initializes Unity. */
public final class MemorialRestartActivity extends Activity {
    private final Handler main=new Handler(Looper.getMainLooper());
    private boolean resumed, gone, launched;
    private IBinder owner;
    private final IBinder.DeathRecipient death=()->main.post(()->{gone=true;resumeGame();});

    static void begin(Activity game){ begin(game,true); }
    static void begin(Activity game,boolean autoStart){
        Intent intent=new Intent(game,MemorialRestartActivity.class);
        Messenger ready=new Messenger(new Handler(Looper.getMainLooper(),message->{
            if(message.what==1 && game==MemorialLifecycle.gameActivity() && !game.isFinishing()){
                RuntimeJournal.event("restart: save committed; finishing Unity");
                MemorialPanel.dismiss();
                game.finish();
            }
            return true;
        }));
        intent.putExtra("ready",ready);
        intent.putExtra("autoStart",autoStart);
        game.startActivity(intent);
    }

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        TextView text=new TextView(this);text.setBackgroundColor(0xfffbfaff);
        text.setTextColor(0xff9d3869);text.setGravity(Gravity.CENTER);text.setTextSize(18);
        text.setText("Lily  /  …");setContentView(text);
        Messenger ready=getIntent().getParcelableExtra("ready");
        if(ready==null){finish();return;}
        owner=ready.getBinder();
        try{
            owner.linkToDeath(death,0);
            text.post(()->{
                if(isFinishing()||isDestroyed())return;
                try{ready.send(Message.obtain(null,1));}
                catch(RemoteException dead){gone=true;resumeGame();}
            });
        }catch(RemoteException dead){gone=true;}
        main.postDelayed(()->{
            if(!gone&&!launched&&!isFinishing()){
                text.setText("Lily  /  "+LauncherText.get(LauncherText.HOME));
                text.setOnClickListener(v->finish());
            }
        },12000);
    }

    private void resumeGame(){
        if(!gone||!resumed||launched||isFinishing())return;
        launched=true;
        startActivity(new Intent(this,getIntent().getBooleanExtra("autoStart",false)
                ? Return.class : MemorialStartupActivity.class));
        finish();
    }
    @Override protected void onResume(){super.onResume();resumed=true;resumeGame();}
    @Override protected void onPause(){resumed=false;super.onPause();}
    @Override protected void onDestroy(){
        main.removeCallbacksAndMessages(null);
        if(owner!=null&&owner.isBinderAlive())owner.unlinkToDeath(death,0);
        super.onDestroy();
    }

    public static final class Return extends MemorialStartupActivity {}
}
