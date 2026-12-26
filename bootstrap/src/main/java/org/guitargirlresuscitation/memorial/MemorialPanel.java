package org.guitargirlresuscitation.memorial;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.InputStream;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicReference;

/** One window. Navigation is local, commands are serialized on Unity's thread. */
final class MemorialPanel {
    private static final int MAIL=0, REMOVE=1, CANDY=2, CHOCOLATE=3, MANAGE=4, SAVE=5, MASTER_PACK=6;
    private static final int INK=0xff352e43, SOFT=0xff665f74, ROSE=0xff9d3869, RULE=0xffded9e3,
            PAPER=0xfffbfaff, BAR=0xfff2edf6, WHITE=0xffffffff, MINT=0xff167356, PINK=0xfffaeaf1;
    private static final String[] TYPES={"costume","guitar","music"};
    private static final int[] COINS={4,3,0,1,2,5};
    private static final ExecutorService reader=Executors.newSingleThreadExecutor();
    private static final Handler main=new Handler(Looper.getMainLooper());
    private static volatile MemorialPanel current;
    private static Runnable pendingHelp;
    private static volatile int initialPass;
    private final Activity a;
    private final Dialog dialog;
    private final long generation;
    private final String lang;
    private final JSONObject words;
    private final CurrencyText money;
    private final LinearLayout root, tools, rows, footer, nav;
    private final ScrollView scroll;
    private final TextView identity, status;
    private final java.util.Map<String,Bitmap> icons=new java.util.HashMap<>();
    private final AtomicReference<Job> job=new AtomicReference<>();
    private JSONArray items=new JSONArray(), slots=new JSONArray(), seasons=new JSONArray();
    private JSONObject wallet=new JSONObject(),calendar=new JSONObject();
    private long activeUsn;
    private int tab, area=1, category, mode, coin=4, selectedPass;
    private boolean only, help, busy, loading, pendingSlot;
    private String notice="";
    private AlertDialog confirm;
    private final int[] positions=new int[5];

    static void rememberPass(int pass){ initialPass=pass; }

    static void show(String lang,long generation) {
        Activity owner=MemorialLifecycle.gameActivity();
        if(owner==null)return;
        main.post(()->{
            if(owner!=MemorialLifecycle.gameActivity() || owner.isDestroyed() || owner.isFinishing())return;
            dismiss();
            try {
                GameLog.detach();
                current=new MemorialPanel(owner,lang,generation);
                current.open();
            } catch(Exception e) {
                RuntimeJournal.event("panel open error="+e.getClass().getSimpleName());
                dismiss();
            }
        });
    }

    private MemorialPanel(Activity activity,String locale,long token) throws JSONException {
        a=activity;lang=locale;generation=token;
        words=new JSONObject(PanelStrings.get(lang));
        money=CurrencyText.forLocale(lang);
        dialog=new Dialog(a,android.R.style.Theme_Material_Light_NoActionBar);
        nav=box(true);root=box(false);tools=box(false);rows=box(false);footer=box(true);
        scroll=new ScrollView(a);identity=text("",12,SOFT);status=text("",13,SOFT);
    }

    private String t(String key){return words.optString(key,key);}
    private int dp(int n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
    private LinearLayout box(boolean horizontal){
        LinearLayout v=new LinearLayout(a);
        v.setOrientation(horizontal?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        if(horizontal)v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }
    private void pad(View v,int x,int y){v.setPadding(dp(x),dp(y),dp(x),dp(y));}
    private void flex(LinearLayout parent, View view){
        parent.addView(view,new LinearLayout.LayoutParams(0,-2,1));
    }
    private TextView text(String s,int size,int color){
        TextView v=new TextView(a);
        v.setText(s);v.setTextSize(size);v.setTextColor(color);v.setIncludeFontPadding(false);
        return v;
    }
    private void surface(View v,int bg,int line){
        GradientDrawable d=new GradientDrawable();d.setColor(bg);
        if(line!=0)d.setStroke(dp(1),line);
        v.setBackground(d);
    }
    private TextView key(String name,Runnable action){
        TextView v=text(name,14,ROSE);
        v.setGravity(Gravity.CENTER);v.setMinHeight(dp(45));v.setMinWidth(dp(44));pad(v,7,5);
        v.setFocusable(true);v.setClickable(true);
        v.setAccessibilityDelegate(new View.AccessibilityDelegate(){
            @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info){
                super.onInitializeAccessibilityNodeInfo(host,info);info.setClassName(Button.class.getName());
            }
        });
        v.setOnClickListener(x->{if(!busy && current==this)action.run();});
        v.setForeground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33ab5079),null,new android.graphics.drawable.ColorDrawable(WHITE)));
        return v;
    }
    private TextView button(String label,Runnable action){
        TextView v=key(label,action);surface(v,0xfffff6fa,0xffe0adc6);v.setMinWidth(dp(78));return v;
    }
    private void line(LinearLayout parent){
        View rule=new View(a);rule.setBackgroundColor(RULE);parent.addView(rule,-1,dp(1));
    }
    private TextView label(String title){
        TextView v=text(title,16,INK);v.setTypeface(Typeface.DEFAULT_BOLD);return v;
    }
    private void heading(String s){TextView v=label(s);pad(v,0,12);rows.addView(v);}
    private void note(String s){TextView v=text(s,14,SOFT);pad(v,0,9);rows.addView(v);}
    private void open(){
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnKeyListener((d,k,e)->{
            if(k!=KeyEvent.KEYCODE_BACK)return false;
            if(e.getAction()==KeyEvent.ACTION_UP && !busy){if(help){help=false;draw(true);}else close();}
            return true;
        });
        root.setBackgroundColor(PAPER);
        TextView path=text("",12,SOFT);
        SpannableString bar=new SpannableString("● ● ●    lily@home ~/memorial");
        int[] accents={0xffc95885,0xffd79953,0xff549c85};
        for(int i=0;i<3;i++)bar.setSpan(new android.text.style.ForegroundColorSpan(accents[i]),2*i,2*i+1,0);
        path.setText(bar);
        path.setTypeface(Typeface.MONOSPACE);path.setBackgroundColor(BAR);pad(path,15,7);
        root.addView(path);line(root);
        LinearLayout header=box(true), title=box(false);pad(header,12,5);header.setBackgroundColor(WHITE);
        TextView h=label(t("menu"));h.setTextSize(19);title.addView(h);title.addView(identity);flex(header,title);
        TextView info=key("?",()->{help=!help;draw(true);});
        info.setTextSize(21);info.setContentDescription(t("about"));header.addView(info);
        TextView x=key("×",this::close);x.setTextSize(25);x.setContentDescription(t("close"));header.addView(x);
        root.addView(header);tools.setBackgroundColor(WHITE);pad(tools,12,0);root.addView(tools);line(root);
        scroll.addOnLayoutChangeListener((v,l,top,r,b,ol,ot,or,ob)->{
            if(ob-ot > b-top && dialog.getCurrentFocus() instanceof EditText && tab==1)
                scroll.post(()->scroll.smoothScrollTo(0,rows.getHeight()));
        });
        pad(rows,14,0);scroll.addView(rows);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        footer.setBackgroundColor(BAR);pad(footer,12,4);footer.setMinimumHeight(dp(40));
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        flex(footer,status);root.addView(footer);line(root);
        root.addView(nav);
        dialog.setContentView(root);dialog.show();
        Window window=dialog.getWindow();
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        window.setStatusBarColor(BAR);window.setNavigationBarColor(INK);
        window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        window.setLayout(Math.min(dp(560),a.getResources().getDisplayMetrics().widthPixels),-1);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());return insets;
        });
        root.requestApplyInsets();
        load(true);
    }

    private static String read(String route)throws JSONException {
        String s=MemorialAdminClient.request("GET","/memorial/v1/"+route,"",0);
        if(!s.startsWith("200\n"))throw new JSONException(route);
        return s.substring(4);
    }
    private void icon(String key){
        if(icons.containsKey(key))return;
        try(InputStream input=a.getAssets().open("ggfm/icons/"+key+".png")){
            icons.put(key,BitmapFactory.decodeStream(input));
        }catch(java.io.IOException absent){RuntimeJournal.event("panel icon missing "+key);}
    }
    private String iconKey(JSONObject item){
        return item.optString("kind")+"_"+item.optInt("area")+"_"+item.optLong("id");
    }
    private void load(boolean first){
        loading=true;status.setText("> …");
        reader.execute(()->{
            try {
                JSONArray list=new JSONArray(read("legacy-items")), saves=new JSONArray(read("slots"));
                JSONObject pass=new JSONObject(read("star-pass")), funds=new JSONObject(read("balances"));
                JSONObject schedule=new JSONObject(read("calendar"));
                if(first){
                    for(int i=0;i<list.length();i++)icon(iconKey(list.getJSONObject(i)));
                    for(int i=0;i<6;i++)icon(CurrencyText.KEYS[i]);
                }
                main.post(()->{
                    if(current!=this)return;
                    loading=false;busy=false;items=list;slots=saves;wallet=funds;calendar=schedule;
                    seasons=pass.optJSONArray("seasons");if(seasons==null)seasons=new JSONArray();
                    selectedPass=pass.optInt("activeSeason");
                    if(initialPass==0)initialPass=selectedPass;
                    pendingSlot=false;
                    for(int i=0;i<slots.length();i++){
                        JSONObject slot=slots.optJSONObject(i);
                        if(slot.optBoolean("active"))activeUsn=slot.optLong("usn");
                        if(slot.optBoolean("active"))identity.setText(slot.optString("displayName")+" · Lily Lv."+slot.optLong("lilyLevel"));
                        pendingSlot|=slot.optBoolean("pending");
                    }
                    draw(!first);
                });
            }catch(Exception error){
                RuntimeJournal.event("panel load error="+error);
                main.post(()->{if(current==this){busy=false;loading=false;status.setText(t("error"));
                    rows.removeAllViews();rows.addView(button("↻  "+t("menu"),()->load(true)));}});
            }
        });
    }

    private LinearLayout choices(String[] labels,int active,java.util.function.IntConsumer choose){
        LinearLayout group=box(true);group.setBaselineAligned(false);
        for(int i=0;i<labels.length;i++){
            int n=i;
            TextView v=key(labels[i],()->choose.accept(n));pad(v,2,6);
            v.setSelected(i==active);
            v.setTextColor(i==active?ROSE:SOFT);surface(v,i==active?PINK:WHITE,i==active?ROSE:RULE);
            if(i==active)v.setTypeface(Typeface.DEFAULT_BOLD);
            group.addView(v,new LinearLayout.LayoutParams(0,-1,1));
        }
        return group;
    }

    private void draw(boolean keep){
        int position=keep?scroll.getScrollY():0;
        View focus=dialog.getCurrentFocus();
        if(focus!=null)((android.view.inputmethod.InputMethodManager)a.getSystemService(Activity.INPUT_METHOD_SERVICE))
                .hideSoftInputFromWindow(focus.getWindowToken(),0);
        tools.setPadding(dp(12),0,dp(12),0);tools.removeAllViews();rows.removeAllViews();nav.removeAllViews();
        while(footer.getChildCount()>1)footer.removeViewAt(1);
        String[] names={t("items"),t("resources"),t("seasons"),t("events"),t("files")};
        nav.setBaselineAligned(false);
        for(int i=0;i<names.length;i++){
            int n=i;
            TextView v=key(names[i],()->{
                if(!help)positions[tab]=scroll.getScrollY();
                help=false;tab=n;draw(false);scroll.post(()->scroll.scrollTo(0,positions[tab]));
            });
            boolean on=i==tab&&!help;
            v.setSelected(on);v.setTextColor(on?ROSE:SOFT);v.setMinHeight(dp(58));pad(v,2,6);
            v.setTypeface(on?Typeface.DEFAULT_BOLD:Typeface.DEFAULT);v.setBackgroundColor(on?PINK:WHITE);
            v.setCompoundDrawablesWithIntrinsicBounds(null,new PanelGlyph(n,on?ROSE:SOFT,dp(21)),null,null);
            v.setCompoundDrawablePadding(dp(3));nav.addView(v,new LinearLayout.LayoutParams(0,-1,1));
        }
        boolean restart=pendingSlot || selectedPass!=initialPass;
        String hint=t("mailHint");
        if(help){about();hint=t("about");}
        else if(tab==0)collection();
        else if(tab==1){resources();hint=mode==0?t("mailHint"):mode==1?t("quest"):money.warning;}
        else if(tab==2){
            passes();
            int next=0;
            for(int i=0;i<seasons.length();i++)if(seasons.optInt(i)==initialPass)
                next=seasons.optInt((i+1)%seasons.length());
            hint=t("live")+" "+initialPass+"   /   "+t("tomorrow")+" "+next;
        }
        else if(tab==3){events();hint=t("eventHint");}
        else {saveList();hint=t("manage");}
        if(restart){
            footer.addView(button(t("restartNow"),()->saveThen(null)));
            hint=t("waiting");
        }
        status.setText("> "+(notice.isEmpty()?hint:notice));notice="";
        scroll.post(()->scroll.scrollTo(0,position));
    }

    private TextView mark(String s,int color){
        TextView v=text(s,13,color);v.setGravity(Gravity.CENTER);v.setMinWidth(dp(78));return v;
    }
    private void row(String name,String detail,String image,TextView action){
        LinearLayout r=box(true);pad(r,0,11);
        if(image!=null && icons.get(image)!=null){
            ImageView icon=new ImageView(a);icon.setImageBitmap(icons.get(image));
            surface(icon,WHITE,RULE);pad(icon,2,2);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(56),dp(56));p.rightMargin=dp(10);
            r.addView(icon,p);
        }
        LinearLayout nameBox=box(false);nameBox.setPadding(0,0,dp(6),0);nameBox.addView(label(name));
        if(!detail.isEmpty())nameBox.addView(text(detail,12,SOFT));
        flex(r,nameBox);action.setMaxWidth(dp(112));r.addView(action);
        rows.addView(r);line(rows);
    }
    private void collection(){
        LinearLayout filters=box(true);filters.setBaselineAligned(false);
        filters.addView(choices(new String[]{"CH1","CH2"},area-1,n->{area=n+1;draw(false);}),
                new LinearLayout.LayoutParams(0,-2,2));
        filters.addView(new View(a),dp(10),1);
        filters.addView(choices(new String[]{t("outfit"),t("guitar"),t("music")},category,
                n->{category=n;draw(false);}),new LinearLayout.LayoutParams(0,-2,3));
        tools.addView(filters);
        int ready=0,count=0;
        for(int i=0;i<items.length();i++){
            JSONObject o=items.optJSONObject(i);
            if(o.optInt("area")!=area || !TYPES[category].equals(o.optString("kind")))continue;
            count++;
            boolean send=o.optBoolean("canSend"), pending=o.optBoolean("pendingMail");
            if(send)ready++;else if(only)continue;
            JSONObject titles=o.optJSONObject("names");
            String fallback=t(TYPES[category].equals("costume")?"outfit":TYPES[category])+" #"+o.optLong("id");
            String name=titles==null?fallback:titles.optString(lang,titles.optString("en",fallback));
            String path="legacy-items/"+TYPES[category]+"/"+area+"/"+o.optLong("id")+"/mail";
            row(name,"",iconKey(o),send?button(t("mail"),()->submit(MAIL,"POST",path,"",name+" · "+t("sentMail"))):
                pending?mark(t("sentMail"),0xff905a17):mark("✓ "+t("collected"),MINT));
        }
        LinearLayout summary=box(true);
        flex(summary,text(t("available")+" "+ready+" / "+count,13,SOFT));
        TextView toggle=key((only?"☑  ":"☐  ")+t("only"),()->{only=!only;draw(false);});
        toggle.setMaxWidth(dp(175));toggle.setSelected(only);summary.addView(toggle);tools.addView(summary);
        if(rows.getChildCount()==0)note(t("empty"));
    }

    private long balance(int id){return wallet.optLong(CurrencyText.KEYS[id]);}
    private void resources(){
        LinearLayout actions=choices(new String[]{money.title,t("exchange"),money.removalTitle},mode,
                n->{mode=n;coin=4;draw(false);});
        tools.addView(actions);tools.setPadding(dp(12),0,dp(12),dp(8));
        if(mode==1){
            for(int id:new int[]{3,4}){
                String title=t(id==3?"spend_candy":"spend_chocolate");
                long n=balance(id);
                row(title,t("balance")+" "+n,CurrencyText.KEYS[id],
                    n<50?mark(t("insufficient"),SOFT):button(t("exchange"),()->ask(title,t("quest"),
                        ()->submit(id==3?CANDY:CHOCOLATE,"POST","exchange/"+CurrencyText.KEYS[id],"",title+" ✓"))));
            }
            if(!wallet.isNull("masterPackGuide")){
                String title=t("masterPackQuest");
                String action=t(wallet.optBoolean("masterPackGuide")?"masterPackSync":"masterPackAction");
                row(title,t("masterPackHint"),null,button(action,()->ask(title,t("masterPackHint"),
                            ()->submit(MASTER_PACK,"POST","events/master-pack","",title+" ✓"))));
            }
            return;
        }
        LinearLayout group=null;
        for(int i=0;i<(mode==2?2:6);i++){
            int id=COINS[i];
            if(i%3==0){
                group=box(true);
                group.setBaselineAligned(false);
                group.setPadding(0,dp(7),0,0);
                rows.addView(group);
            }
            TextView v=key(money.names[id],()->{coin=id;draw(false);});
            v.setTextColor(id==coin?ROSE:INK);
            Bitmap icon=icons.get(CurrencyText.KEYS[id]);
            if(icon!=null){
                android.graphics.drawable.BitmapDrawable img=new android.graphics.drawable.BitmapDrawable(a.getResources(),icon);
                img.setBounds(0,0,dp(35),dp(35));v.setCompoundDrawables(null,img,null,null);
            }
            surface(v,id==coin?PINK:WHITE,id==coin?ROSE:RULE);v.setSelected(id==coin);pad(v,2,9);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-1,1);lp.setMargins(dp(3),0,dp(3),0);
            group.addView(v,lp);
        }
        String key=CurrencyText.KEYS[coin];boolean remove=mode==2, mult=CurrencyText.isMultiplier(key);
        heading(money.names[coin]+" · "+t(mult?"rate":"amount"));
        note(mult?money.multiplier:t("balance")+" "+balance(coin));
        EditText input=new EditText(a);input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        input.setSingleLine(true);input.setHint(t(mult?"rate":"amount"));input.setTextColor(INK);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(10)});
        surface(input,WHITE,RULE);pad(input,12,10);rows.addView(input);
        TextView preview=text("",13,SOFT);pad(preview,0,8);rows.addView(preview);
        TextView submit=key(remove?money.remove:money.send,()->{
            String value=input.getText().toString();
            if(!CurrencyText.validSyntax(key,value) || (remove && Long.parseLong(value)>balance(coin)))return;
            String body="{\"amount\":\""+value+"\"}";
            if(remove)ask(money.remove+" "+value+" "+money.names[coin],money.warning,
                    ()->submit(REMOVE,"POST","currency/"+key+"/remove",body,money.names[coin]+" −"+value));
            else submit(MAIL,"POST","currency/"+key+"/mail",body,money.names[coin]+" × "+value+" · "+t("sentMail"));
        });
        submit.setBackgroundColor(ROSE);submit.setTextColor(WHITE);rows.addView(submit,-1,-2);
        Runnable validate=()->{
            String s=input.getText().toString();
            boolean valid=CurrencyText.validSyntax(key,s);
            boolean insufficient=valid&&remove&&Long.parseLong(s)>balance(coin);
            preview.setText(s.isEmpty()?" ":!valid?money.invalid:insufficient?t("insufficient"):
                remove?t("balance")+"  "+balance(coin)+" → "+(balance(coin)-Long.parseLong(s)):
                money.names[coin]+" × "+s);
            submit.setEnabled(valid&&!insufficient);submit.setAlpha(submit.isEnabled()?1f:0.42f);
        };
        input.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(Editable s){validate.run();}
        });
        validate.run();
    }

    private void events(){
        if(!calendar.optBoolean("enabled")){note(t("eventsOff"));return;}
        heading(t("calendar"));
        int selected=calendar.optInt("selected");
        JSONArray list=calendar.optJSONArray("groups");
        for(int i=0;list!=null && i<list.length();i++){
            JSONObject item=list.optJSONObject(i);
            int id=item.optInt("id");
            String title=t("calendar"+id);
            boolean live=item.optBoolean("active");
            String detail=item.optInt("claimed")+" / "+item.optInt("count");
            if(id==selected)detail+="  ·  "+t("live");
            if(live && item.optBoolean("advance"))
                row(title,detail,null,button(t("advance"),()->calendarAction(title,"advance/"+id)));
            else if(!live)row(title,detail,null,button(t("trigger"),()->calendarAction(title,"select/"+id)));
            else row(title,detail,null,mark(item.optBoolean("ready")?t("claimable"):"✓",MINT));
        }
        rows.addView(button(t("restoreEvents"),()->calendarAction(t("restoreEvents"),"restore/0")));
        heading(t("stories"));
        for(int i=1;i<=3;i++){
            int story=i;
            String title=t("story"+i);
            row(title,"",null,button(t("trigger"),()->ask(title,t("storyConfirm"),()->saveThen(()->{
                if(activeUsn<=0){failedSave();return;}
                busy=true;
                reader.execute(()->{
                    boolean ready=MemorialNative.prepareShutdown()==0 && a.getSharedPreferences("ggfm_startup_options",
                        Activity.MODE_PRIVATE).edit().putInt("story/"+activeUsn,story).commit();
                    restartAfterEvent(ready);
                });
            }))));
        }
    }

    private void calendarAction(String title,String path){
        ask(title,t("calendarConfirm"),()->saveThen(()->submit(MANAGE,"POST","calendar/"+path,"",t("waiting"))));
    }

    private void restartAfterEvent(boolean ok){
        main.post(()->{
            if(current!=this)return;
            if(ok)try{MemorialRestartActivity.begin(a);return;}
            catch(RuntimeException e){logTrace("event restart failed");}
            busy=false;status.setText(t("error"));
        });
    }

    private void passes(){
        int count=seasons.length();
        for(int i=0;i<count;i++){
            int id=seasons.optInt(i), tomorrow=seasons.optInt((i+1)%count);
            String title=t("seasons")+" "+id;
            String detail=id==initialPass || id==selectedPass?t("tomorrow")+" → "+tomorrow:"";
            row(title,detail,null,id==selectedPass?mark(id==initialPass?"✓ "+t("live"):t("waiting"),MINT):
                button(id==initialPass?t("live"):t("choose"),()->ask(title,t("tomorrow")+" → "+tomorrow+"\n"+t("restart"),
                ()->saveThen(()->submit(MANAGE,"POST","star-pass/"+id+"/select","",t("waiting"))))));
        }
        if(count==0)note(t("empty"));
    }

    private void saveList(){
        for(int i=0;i<slots.length();i++){
            JSONObject s=slots.optJSONObject(i);
            String name=s.optString("displayName"),path="slots/"+s.optLong("usn");
            boolean active=s.optBoolean("active"),pending=s.optBoolean("pending");
            row(name,"Lily Lv."+s.optLong("lilyLevel"),null,
                pending?mark(t("waiting"),ROSE):active?mark("✓ "+t("active"),MINT):
                    button(t("switch"),()->ask(name,t("restart"),
                        ()->saveThen(()->submit(MANAGE,"POST",path+"/select","",t("waiting"))))));
        }
        rows.addView(button("+ "+t("create"),this::createSave),-1,-2);
        if(slots.length()>1)rows.addView(key(t("remove"),()->{
            rows.removeAllViews();rows.addView(key("‹ "+t("back"),()->draw(false)));
            for(int i=0;i<slots.length();i++){
                JSONObject s=slots.optJSONObject(i);
                if(s.optBoolean("active")||s.optBoolean("pending"))continue;
                String name=s.optString("displayName"), path="slots/"+s.optLong("usn");
                row(name,"Lily Lv."+s.optLong("lilyLevel"),null,button(t("remove"),
                    ()->ask(t("remove"),name+" · Lily Lv."+s.optLong("lilyLevel")+"\n"+t("irreversible"),
                        ()->submit(MANAGE,"DELETE",path,"{\"confirmDisplayName\":"+JSONObject.quote(name)+"}",t("sent")))));
            }
        }));
    }
    private void createSave(){
        EditText field=new EditText(a);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32)});
        field.setSingleLine(true);field.setText("Lily "+(slots.length()+1));field.selectAll();
        confirm=new AlertDialog.Builder(a).setTitle(t("create")).setView(field)
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,(d,w)->{
                String value=field.getText().toString().trim();
                if(!value.isEmpty())submit(MANAGE,"POST","slots","{\"displayName\":"+JSONObject.quote(value)+"}",t("sent"));
            }).show();
    }
    private void ask(String title,String message,Runnable ok){
        confirm=new AlertDialog.Builder(a).setTitle(title).setMessage(message)
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(android.R.string.ok,(d,w)->{if(current==this&&!busy)ok.run();}).show();
    }

    private void about(){
        heading(t("about"));note("Guitar Girl · Fan Memorial Build\n"+t("about_description"));
        note(t("mailHint"));note(t("manage"));
        String url=new UpdateController.InstalledBuild(a,msg->logTrace(msg)).supportUrl();
        if(url!=null)rows.addView(button(LauncherText.get(LauncherText.SUPPORT,Locale.forLanguageTag(lang)),()->support(url)),-1,-2);
        rows.addView(key("‹ "+t("back"),()->{help=false;draw(true);}));
    }
    private void support(String url){
        busy=true;
        pendingHelp=new Runnable(){
            public void run(){
                if(pendingHelp!=this)return;
                if(a!=MemorialLifecycle.gameActivity()||a.isFinishing()||a.isDestroyed()||current!=null){pendingHelp=null;return;}
                if(!a.hasWindowFocus()){main.postDelayed(this,50);return;}
                pendingHelp=null;UpdateController.openLink(a,url);
            }
        };
        Runnable expected=pendingHelp;
        dialog.dismiss();
        game("OnUIEventClose");
        main.postDelayed(()->{
            if(pendingHelp!=expected)return;
            pendingHelp=null;
            if(a==MemorialLifecycle.gameActivity()&&a.hasWindowFocus()&&!a.isFinishing())UpdateController.showLink(a,url);
        },3000);
    }
    private static void logTrace(String msg){RuntimeJournal.event("panel "+msg);}
    private static boolean game(String method){
        try{
            Class.forName("com.unity3d.player.UnityPlayer")
                .getMethod("UnitySendMessage",String.class,String.class,String.class)
                .invoke(null,"GgUIInGameSettingManager",method,"");
            return true;
        }catch(ReflectiveOperationException error){logTrace(error.toString());return false;}
    }
    private void close(){
        dialog.dismiss();
        game("OnUIEventClose");
    }
    static void settingsClosed(){
        main.post(()->{
            Runnable open=pendingHelp;
            dismiss();
            Activity owner=MemorialLifecycle.gameActivity();
            if(owner!=null&&!owner.isFinishing()&&open==null)GameLog.attach(owner);
            if(open!=null){pendingHelp=open;main.post(open);}
        });
    }
    static void dismiss(){
        pendingHelp=null;
        MemorialPanel old=current;current=null;
        if(old!=null){
            old.job.set(null);
            if(old.confirm!=null)old.confirm.dismiss();
            old.dialog.dismiss();
        }
    }
    private static final class Job {
        final int op;
        final String verb,path,json,success;
        final Runnable afterSave;
        Job(int op,String verb,String path,String json,String success,Runnable afterSave){
            this.op=op;this.verb=verb;this.path=path;this.json=json;this.success=success;this.afterSave=afterSave;
        }
    }
    private void submit(int op,String verb,String path,String body,String success){
        post(new Job(op,verb,path,body,success,null));
    }
    private void saveThen(Runnable after){
        if(busy)return;
        busy=true;status.setText("> …");
        reader.execute(()->{
            try{
                long before=new JSONObject(read("balances")).getLong("saveRevision");
                main.post(()->{
                    if(current!=this)return;
                    busy=false;
                    post(new Job(SAVE,"","",Long.toString(before),"",after));
                });
            }catch(Exception e){failedSave();}
        });
    }
    private void post(Job j){
        if(current!=this||busy||loading||!job.compareAndSet(null,j))return;
        busy=true;status.setText("> …");
        if(!MemorialNative.queueLegacySelection(generation,j.op)||!game("OnUIEventHelp")){
            job.set(null);busy=false;status.setText(t("error"));return;
        }
        main.postDelayed(()->{
            if(current==this&&job.compareAndSet(j,null)){busy=false;status.setText(t("error"));}
        },5000);
    }
    // Unity owns sequence allocation, save collection and gameplay callbacks.
    static boolean execute(long generation,int op,long seq){
        MemorialPanel p=current;
        if(p==null||generation!=p.generation)return false;
        Job j=p.job.get();
        if(j==null||j.op!=op||!p.job.compareAndSet(j,null))return false;
        if(op==SAVE){
            if(seq==0){p.failedSave();return false;}
            reader.execute(()->p.waitForSave(j));return true;
        }
        String response=seq==0?"599":MemorialAdminClient.request(j.verb,"/memorial/v1/"+j.path,j.json,seq);
        boolean ok=response.startsWith("2");
        if(ok && j.path.startsWith("calendar/")){
            reader.execute(()->p.restartAfterEvent(MemorialNative.prepareShutdown()==0));
            return true;
        }
        main.post(()->{
            if(current!=p)return;
            p.notice=ok?j.success:p.t(response.startsWith("422")?"insufficient":response.startsWith("409")?"owned":"error");
            p.load(false);
        });
        return ok;
    }
    private void failedSave(){
        main.post(()->{if(current==this){busy=false;status.setText(t("saveFail"));}});
    }
    private static final java.util.concurrent.atomic.AtomicBoolean exiting=new java.util.concurrent.atomic.AtomicBoolean();

    static void exitToLauncher(String balances,boolean queued){
        Activity owner=MemorialLifecycle.gameActivity();
        if(owner==null || !exiting.compareAndSet(false,true))return;
        reader.execute(()->{
            boolean ok=false;
            try {
                if(queued)ok=awaitSave(new JSONObject(balances).getLong("saveRevision"),owner,true);
            } catch(Exception failure){logTrace("exit save error "+failure.getClass().getSimpleName());}
            boolean saved=ok;
            main.post(()->{
                if(owner==MemorialLifecycle.gameActivity()&&!owner.isFinishing()&&!owner.isDestroyed()){
                    if(saved)try{MemorialRestartActivity.begin(owner,false);return;}
                    catch(RuntimeException error){logTrace("launcher handoff failed");}
                    Toast.makeText(owner,saveFailure(owner),Toast.LENGTH_LONG).show();
                }
                exiting.set(false);
            });
        });
    }

    private static String saveFailure(Activity a){
        Locale loc=a.getResources().getConfiguration().getLocales().get(0);
        String language=loc.getLanguage();
        if("zh".equals(language))language="Hant".equals(loc.getScript())?"zh-Hant":"zh-Hans";
        try{return new JSONObject(PanelStrings.get(language)).getString("saveFail");}
        catch(JSONException error){return "Save not confirmed. Please retry.";}
    }

    private static boolean awaitSave(long before,Activity owner,boolean checkpoint)throws Exception {
        for(int i=0;i<50 && owner==MemorialLifecycle.gameActivity();i++){
            Thread.sleep(100);
            if(new JSONObject(read("balances")).getLong("saveRevision")>before)
                return !checkpoint || MemorialNative.prepareShutdown()==0;
        }
        return false;
    }

    private void waitForSave(Job j){
        try{
            long before=Long.parseLong(j.json);
            if(current==this && awaitSave(before,a,j.afterSave==null)){
                main.post(()->{
                    if(current!=this)return;
                    busy=false;
                    if(j.afterSave!=null)j.afterSave.run();
                    else {
                        try {busy=true;MemorialRestartActivity.begin(a);}
                        catch(RuntimeException failure){busy=false;status.setText(t("error"));logTrace("handoff failed");}
                    }
                });
                return;
            }
        }catch(Exception e){logTrace("save failed "+e);}
        failedSave();
    }
}
