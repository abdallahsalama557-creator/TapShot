package app.tapshot;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.projection.MediaProjectionConfig;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;

public class MainActivity extends Activity {
    static final int MIC=10, NOTIFY=11, PROJECTION=12, VOICE_SETTING=13;
    SharedPreferences prefs;
    LinearLayout root, body, footer;
    ScrollView scroll;
    TextView tapStatus;
    boolean history, waiting, autoPromptAttempted, returnFromBackground, pendingVoiceSetting, pendingVoiceActivation, resumed;
    final ExecutorService thumbnails=Executors.newSingleThreadExecutor();
    final BroadcastReceiver updates=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            if(CaptureService.DIAGNOSTIC.equals(i.getAction())){
                if(tapStatus!=null)tapStatus.setText(Copy.text(MainActivity.this,tapCountText()));
            }else render();
        }
    };
    int d(float x){return Ui.dp(this,x);}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        prefs=getSharedPreferences("tapshot",MODE_PRIVATE);
        if(!prefs.getBoolean("methodChoiceV17",false)){
            prefs.edit().putBoolean("voice",false).putBoolean("double",true).putBoolean("methodChoiceV17",true).apply();
        }
        if(!prefs.getBoolean("autoStartV16",false)){
            // Request consent on the next launch, including after an upgrade.
            prefs.edit().putBoolean("autoEnabled",true).putBoolean("autoStartV16",true).apply();
        }
        if(!prefs.getBoolean("captureEngineV14",false)){
            prefs.edit().putBoolean("compatibility",false).putBoolean("captureEngineV14",true).apply();
        }
        if(Build.VERSION.SDK_INT>=30) getWindow().setDecorFitsSystemWindows(false);
        else getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(Ui.BG);
        root.setOnApplyWindowInsetsListener((v,in)->{
            if(Build.VERSION.SDK_INT>=30){
                android.graphics.Insets x=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                v.setPadding(x.left,x.top,x.right,x.bottom);
            } else v.setPadding(in.getSystemWindowInsetLeft(),in.getSystemWindowInsetTop(),in.getSystemWindowInsetRight(),in.getSystemWindowInsetBottom());
            return in;
        });
        setContentView(root);
        IntentFilter f=new IntentFilter(CaptureService.UPDATE);
        f.addAction(CaptureService.DIAGNOSTIC);
        if(Build.VERSION.SDK_INT>=33) registerReceiver(updates,f,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(updates,f);
        if(b!=null){
            history=b.getBoolean("history");
            waiting=b.getBoolean("waiting");
            autoPromptAttempted=b.getBoolean("autoPromptAttempted");
            pendingVoiceSetting=b.getBoolean("pendingVoiceSetting");
            pendingVoiceActivation=b.getBoolean("pendingVoiceActivation");
        }
        render();
    }
    @Override protected void onSaveInstanceState(Bundle b){
        super.onSaveInstanceState(b);b.putBoolean("history",history);
        b.putBoolean("waiting",waiting);b.putBoolean("autoPromptAttempted",autoPromptAttempted);
        b.putBoolean("pendingVoiceSetting",pendingVoiceSetting);
        b.putBoolean("pendingVoiceActivation",pendingVoiceActivation);
    }
    @Override protected void onResume(){super.onResume();resumed=true;if(root!=null)render();}
    @Override protected void onPause(){resumed=false;super.onPause();}
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);setIntent(intent);
        if(CaptureService.RESUME.equals(intent.getAction())){autoPromptAttempted=false;returnFromBackground=true;}
    }
    @Override protected void onPostResume(){
        super.onPostResume();
        if(pendingVoiceActivation)activateVoice();
        boolean shouldPrompt=prefs.getBoolean("autoEnabled",false)&&!CaptureService.running&&!waiting
            &&(!autoPromptAttempted||returnFromBackground);
        returnFromBackground=false;
        if(shouldPrompt){
            autoPromptAttempted=true;
            root.post(()->{if(!isFinishing()&&!isDestroyed()&&!CaptureService.running&&!waiting)begin();});
        }
    }
    void activateVoice(){
        pendingVoiceActivation=false;
        prefs.edit().putBoolean("voice",true).apply();render();
    }
    @Override protected void onStop(){
        if(!waiting)returnFromBackground=true;
        super.onStop();
    }
    @Override protected void onDestroy(){unregisterReceiver(updates);thumbnails.shutdownNow();super.onDestroy();}
    LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    void pad(View v,int a,int b,int c,int e){v.setPadding(d(a),d(b),d(c),d(e));}
    void add(LinearLayout p,View v,int w,int h){p.addView(v,w<0?w:d(w),h<0?h:d(h));}
    void gap(LinearLayout p,int h){add(p,new View(this),1,h);}
    TextView label(String s,int size,int color,boolean bold){return Ui.label(this,s,size,color,bold);}
    void weighted(LinearLayout p,View v){p.addView(v,new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1));}
    void render(){
        if(root==null)return;
        tapStatus=null;
        root.removeAllViews();
        LinearLayout header=row();pad(header,20,12,20,12);add(root,header,-1,64);
        if(history){
            Ui.Icon back=new Ui.Icon(this,"back",Ui.TEXT);back.setContentDescription(Copy.text(this,"Back to controls"));
            back.setBackground(Ui.box(Ui.CARD,14,this,Ui.LINE));add(header,back,44,44);
            back.setOnClickListener(v->{history=false;render();});
            add(header,new View(this),12,1);weighted(header,label("Captures",21,Ui.TEXT,true));
        } else {
            Ui.Icon logo=new Ui.Icon(this,"frame",Ui.MINT);
            logo.setBackground(Ui.box(0xff173b40,14,this,0xff265458));add(header,logo,42,42);
            add(header,new View(this),12,1);
            LinearLayout brand=column();weighted(header,brand);
            add(brand,label("TapShot",22,Ui.TEXT,true),-2,-2);
            add(brand,label("Gesture capture",12,Ui.MUTED,false),-2,-2);
            Ui.Icon gallery=new Ui.Icon(this,"history",Ui.TEXT);
            gallery.setContentDescription(Copy.text(this,"Open captures"));gallery.setBackground(Ui.box(Ui.CARD,14,this,Ui.LINE));
            add(header,gallery,44,44);gallery.setOnClickListener(v->{history=true;render();});
        }
        scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        body=column();pad(body,20,8,20,16);scroll.addView(body);
        if(history){showHistory();return;}
        showDashboard();
        footer=column();pad(footer,20,12,20,12);footer.setBackgroundColor(Ui.BG);add(root,footer,-1,-2);
        if(CaptureService.running){
            LinearLayout stop=row();stop.setGravity(Gravity.CENTER);stop.setBackground(Ui.box(0xff213343,18,this,0));
            add(footer,stop,-1,50);add(stop,new Ui.Icon(this,"stop",Ui.TEXT),20,20);
            add(stop,new View(this),9,1);add(stop,label("Turn off automatic capture",16,Ui.TEXT,true),-2,-2);
            stop.setOnClickListener(v->stopSession());gap(footer,8);
        }
        TextView note=label(CaptureService.running?"Runs in the background while Android allows capture.":
            "Automatic capture starts after screen sharing is approved.",12,Ui.MUTED,false);
        note.setGravity(Gravity.CENTER);add(footer,note,-1,-2);
        if(!CaptureService.running&&!waiting&&(autoPromptAttempted||!prefs.getBoolean("autoEnabled",true))){
            TextView resume=label("Resume automatic capture",14,Ui.MINT,true);
            resume.setGravity(Gravity.CENTER);add(footer,resume,-1,42);resume.setOnClickListener(v->begin());
            if(prefs.getBoolean("autoEnabled",true)){
                TextView disable=label("Turn off automatic capture",12,Ui.MUTED,false);
                disable.setGravity(Gravity.CENTER);add(footer,disable,-1,36);
                disable.setOnClickListener(v->{prefs.edit().putBoolean("autoEnabled",false).apply();
                    getSystemService(android.app.NotificationManager.class).cancel(2);render();});
            }
        }
    }
    void showDashboard(){
        LinearLayout hero=column();
        GradientDrawable gradient=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff163343,0xff132333,0xff10202f});
        gradient.setCornerRadius(d(24));gradient.setStroke(d(1),0xff28505a);hero.setBackground(gradient);
        pad(hero,16,12,16,19);add(body,hero,-1,-2);
        LinearLayout top=row();add(hero,top,-1,22);
        weighted(top,label("CAPTURE ENGINE",10,Ui.MUTED,true));
        TextView badge=label(CaptureService.running?"●  LIVE":"●  STANDBY",10,Ui.MINT,true);
        pad(badge,9,4,9,4);badge.setBackground(Ui.box(0xff173d3c,20,this,0));add(top,badge,-2,-2);
        add(hero,new Ui.Hero(this),-1,143);
        TextView title=label(CaptureService.running?"Session active":"Ready when you are",22,Ui.TEXT,true);
        title.setGravity(Gravity.CENTER);add(hero,title,-1,-2);gap(hero,5);
        TextView sub=label(CaptureService.running?CaptureService.message:"Tap the back of your phone to capture.",13,Ui.MUTED,false);
        sub.setGravity(Gravity.CENTER);add(hero,sub,-1,-2);
        gap(body,23);
        add(body,label("Capture triggers",19,Ui.TEXT,true),-2,-2);gap(body,5);
        add(body,label("Choose how you want to take a screenshot.",13,Ui.MUTED,false),-2,-2);gap(body,13);
        LinearLayout controls=column();controls.setBackground(Ui.box(Ui.CARD,20,this,Ui.LINE));add(body,controls,-1,-2);
        trigger(controls,"tap","Double tap","Tap the back twice","double",true);
        View line=new View(this);line.setBackgroundColor(Ui.LINE);add(controls,line,-1,1);
        trigger(controls,"voice","Tap + voice","Tap once, then say “screen”","voice",false);
        gap(body,7);
        add(body,label("Choose your triggers. Voice works only when enabled.",12,Ui.MUTED,false),-1,-2);
        gap(body,15);
        LinearLayout sensitivity=column();pad(sensitivity,16,15,16,12);
        sensitivity.setBackground(Ui.box(Ui.CARD,20,this,Ui.LINE));add(body,sensitivity,-1,-2);
        LinearLayout sr=row();add(sensitivity,sr,-1,-2);weighted(sr,label("Tap sensitivity",15,Ui.TEXT,true));
        TextView level=label(levelName(prefs.getInt("sensitivity",50)),12,Ui.MINT,true);add(sr,level,-2,-2);
        SeekBar seek=new SeekBar(this);seek.setMax(100);seek.setProgress(prefs.getInt("sensitivity",50));
        seek.setProgressTintList(ColorStateList.valueOf(Ui.MINT));seek.setThumbTintList(ColorStateList.valueOf(Ui.MINT));
        seek.setContentDescription("Tap sensitivity");add(sensitivity,seek,-1,38);
        LinearLayout ends=row();add(sensitivity,ends,-1,-2);weighted(ends,label("Lower",11,Ui.MUTED,false));add(ends,label("Higher",11,Ui.MUTED,false),-2,-2);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int n,boolean user){level.setText(Copy.text(MainActivity.this,levelName(n)));if(user)prefs.edit().putInt("sensitivity",n).apply();}
            public void onStartTrackingTouch(SeekBar s){} public void onStopTrackingTouch(SeekBar s){}
        });
        gap(body,15);
        LinearLayout test=column();pad(test,16,15,16,15);
        test.setBackground(Ui.box(Ui.CARD,20,this,Ui.LINE));add(body,test,-1,-2);
        add(test,label("Test capture",15,Ui.TEXT,true),-2,-2);gap(test,5);
        tapStatus=label(CaptureService.running?tapCountText():"Start capture to test taps.",13,Ui.MUTED,false);
        add(test,tapStatus,-1,-2);gap(test,10);
        TextView testButton=label("Test screenshot",14,CaptureService.running?Ui.DARK:Ui.MUTED,true);
        testButton.setGravity(Gravity.CENTER);testButton.setBackground(Ui.box(CaptureService.running?Ui.MINT:Ui.LINE,12,this,0));
        add(test,testButton,-1,44);testButton.setEnabled(CaptureService.running);
        testButton.setOnClickListener(v->{
            if(!CaptureService.running)return;
            try{startService(new Intent(this,CaptureService.class).setAction(CaptureService.TEST));}
            catch(Exception e){Toast.makeText(this,Copy.text(this,"Could not read the screen."),Toast.LENGTH_LONG).show();}
        });
        gap(body,15);
        LinearLayout compat=column();pad(compat,16,12,16,12);
        compat.setBackground(Ui.box(Ui.CARD,20,this,Ui.LINE));add(body,compat,-1,-2);
        LinearLayout cr=row();add(compat,cr,-1,-2);
        weighted(cr,label("Compatibility mode",15,Ui.TEXT,true));
        Switch compatSwitch=new Switch(this);
        compatSwitch.setContentDescription(Copy.text(this,"Compatibility mode"));
        compatSwitch.setChecked(prefs.getBoolean("compatibility",false));
        compatSwitch.setEnabled(!CaptureService.running);
        compatSwitch.setOnCheckedChangeListener((v,on)->prefs.edit().putBoolean("compatibility",on).apply());
        add(cr,compatSwitch,-2,-2);gap(compat,4);
        add(compat,label("Uses the alternate screen capture method. Change while capture is off.",12,Ui.MUTED,false),-1,-2);
        gap(body,13);
        add(body,label("Voice is processed on your device. Some screens may be unavailable for capture.",12,Ui.MUTED,false),-1,-2);
    }
    String tapCountText(){return "Detected taps: "+CaptureService.detectedTaps;}
    String levelName(int n){return n<34?"Low":n>66?"High":"Balanced";}
    void trigger(LinearLayout parent,String icon,String title,String sub,String key,boolean def){
        LinearLayout r=row();pad(r,14,13,14,13);add(parent,r,-1,-2);
        Ui.Icon i=new Ui.Icon(this,icon,Ui.MINT);i.setBackground(Ui.box(0xff193538,12,this,0));add(r,i,38,38);add(r,new View(this),11,1);
        LinearLayout names=column();weighted(r,names);add(names,label(title,15,Ui.TEXT,true),-2,-2);gap(names,3);add(names,label(sub,12,Ui.MUTED,false),-2,-2);
        Switch sw=new Switch(this);sw.setChecked(prefs.getBoolean(key,def));sw.setContentDescription(Copy.text(this,title));
        sw.setThumbTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{Ui.MINT,0xff92a1b3}));
        sw.setTrackTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked},{}},new int[]{0xff317b70,0xff435166}));
        sw.setEnabled(!waiting&&!pendingVoiceSetting);add(r,sw,-2,-2);
        sw.setOnCheckedChangeListener((b,on)->{
            String other=key.equals("voice")?"double":"voice";
            if(!on&&!prefs.getBoolean(other,other.equals("double"))){b.setChecked(true);Toast.makeText(this,Copy.text(this,"Keep at least one trigger enabled."),Toast.LENGTH_SHORT).show();return;}
            if(on&&key.equals("voice")&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
                pendingVoiceSetting=true;requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},VOICE_SETTING);return;
            }
            prefs.edit().putBoolean(key,on).apply();
        });
        r.setOnClickListener(v->{if(sw.isEnabled())sw.setChecked(!sw.isChecked());});
    }
    void begin(){
        autoPromptAttempted=true;waiting=true;render();
        if(prefs.getBoolean("voice",false)&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},MIC);return;
        }
        afterMic();
    }
    void afterMic(){
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED&&!prefs.getBoolean("askedNotify",false)){
            prefs.edit().putBoolean("askedNotify",true).apply();requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},NOTIFY);return;
        }
        MediaProjectionManager m=getSystemService(MediaProjectionManager.class);
        Intent consent=Build.VERSION.SDK_INT>=34?m.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()):m.createScreenCaptureIntent();
        try{startActivityForResult(consent,PROJECTION);}catch(Exception e){waiting=false;render();Toast.makeText(this,"Screen capture is unavailable.",Toast.LENGTH_LONG).show();}
    }
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] g){
        super.onRequestPermissionsResult(code,p,g);
        if(code==VOICE_SETTING){
            pendingVoiceSetting=false;
            if(g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED){
                pendingVoiceActivation=true;
                if(resumed)activateVoice();
            }else{
                render();Toast.makeText(this,Copy.text(this,"Microphone unavailable. Check microphone permission."),Toast.LENGTH_LONG).show();
            }
        }
        if(code==MIC){if(g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED)afterMic();else{
            if(prefs.getBoolean("double",true)){
                prefs.edit().putBoolean("voice",false).apply();
                Toast.makeText(this,Copy.text(this,"Voice is off. Double tap remains available."),Toast.LENGTH_LONG).show();
                afterMic();
            }else{
                prefs.edit().putBoolean("autoEnabled",false).apply();waiting=false;render();
                Toast.makeText(this,Copy.text(this,"Microphone permission is needed for voice. Turn off Tap + voice to use double tap only."),Toast.LENGTH_LONG).show();
            }
        }}
        if(code==NOTIFY)afterMic();
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(code==PROJECTION){
            waiting=false;
            if(result==RESULT_OK&&data!=null){
                Intent s=new Intent(this,CaptureService.class).setAction(CaptureService.START).putExtra("result",result).putExtra("data",data);
                try{startForegroundService(s);}catch(Exception e){Toast.makeText(this,"Could not start capture session.",Toast.LENGTH_LONG).show();}
            }else prefs.edit().putBoolean("autoEnabled",false).apply();
            render();
        }
    }
    void stopSession(){
        prefs.edit().putBoolean("autoEnabled",false).apply();
        startService(new Intent(this,CaptureService.class).setAction(CaptureService.STOP));
    }
    void showHistory(){
        JSONArray list=Captures.list(prefs);
        add(body,label("Saved screenshots",21,Ui.TEXT,true),-2,-2);gap(body,6);
        add(body,label("Images are saved in Pictures / TapShot.",13,Ui.MUTED,false),-1,-2);gap(body,18);
        if(list.length()==0){
            TextView empty=label("No captures yet. Start a session and use a trigger to save your first screenshot.",15,Ui.MUTED,false);
            pad(empty,20,24,20,24);empty.setBackground(Ui.box(Ui.CARD,20,this,Ui.LINE));add(body,empty,-1,-2);return;
        }
        for(int j=0;j<list.length();j++){
            String uri=list.optString(j);if(uri.isEmpty())continue;
            LinearLayout item=row();pad(item,12,12,12,12);item.setBackground(Ui.box(Ui.CARD,18,this,Ui.LINE));add(body,item,-1,-2);gap(body,10);
            ImageView thumb=new ImageView(this);thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);thumb.setBackground(Ui.box(0xff25364b,10,this,0));thumb.setClipToOutline(true);add(item,thumb,52,66);
            thumbnails.execute(()->{
                try{
                    Uri u=Uri.parse(uri);BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
                    try(InputStream in=getContentResolver().openInputStream(u)){BitmapFactory.decodeStream(in,null,o);}
                    o.inJustDecodeBounds=false;o.inSampleSize=1;while(o.outWidth/o.inSampleSize>200||o.outHeight/o.inSampleSize>250)o.inSampleSize*=2;
                    android.graphics.Bitmap bitmap;
                    try(InputStream in=getContentResolver().openInputStream(u)){bitmap=BitmapFactory.decodeStream(in,null,o);}
                    if(bitmap!=null)runOnUiThread(()->{if(!isDestroyed()&&thumb.isAttachedToWindow())thumb.setImageBitmap(bitmap);else bitmap.recycle();});
                }catch(Exception ignored){}
            });
            add(item,new View(this),12,1);
            LinearLayout names=column();weighted(item,names);add(names,label("Screenshot "+(j+1),15,Ui.TEXT,true),-2,-2);
            gap(names,4);add(names,label("Tap to open",12,Ui.MUTED,false),-2,-2);
            item.setOnClickListener(v->{try{startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri),"image/png").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));}catch(Exception e){Toast.makeText(this,"This image is no longer available.",Toast.LENGTH_SHORT).show();}});
        }
    }
    @Override public void onBackPressed(){if(history){history=false;render();}else super.onBackPressed();}
}
