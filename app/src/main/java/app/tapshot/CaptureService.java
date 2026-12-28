package app.tapshot;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.*;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.*;
import android.media.projection.*;
import android.os.*;
import android.util.DisplayMetrics;
import android.view.WindowManager;
import android.widget.Toast;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.*;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

public class CaptureService extends Service implements SensorEventListener {
    static final String START="app.tapshot.START", STOP="app.tapshot.STOP", UPDATE="app.tapshot.UPDATE", RESUME="app.tapshot.RESUME",
        TEST="app.tapshot.TEST", DIAGNOSTIC="app.tapshot.DIAGNOSTIC";
    static volatile boolean running=false;
    static volatile String message="Starting session…";
    static volatile int detectedTaps;
    static final String CHANNEL="capture";
    final ExecutorService voice=Executors.newSingleThreadExecutor(), writer=Executors.newSingleThreadExecutor();
    final ExecutorService audioInput=Executors.newSingleThreadExecutor();
    // Accessed only on the writer executor.
    MediaActionSound shutter;
    final AtomicInteger voiceGeneration=new AtomicInteger();
    final AtomicBoolean captureInFlight=new AtomicBoolean();
    final Handler main=new Handler(Looper.getMainLooper());
    HandlerThread framesThread;
    Handler frames;
    MediaProjection projection;
    volatile VirtualDisplay display;
    volatile ImageReader reader;
    TextureCapture texture;
    volatile boolean useTexture;
    Image latest;
    boolean pending, voiceEnabled, doubleEnabled, compatibility, latched;
    volatile boolean stopping;
    volatile boolean destroyed, voiceReady, voicePreparing, voiceUnavailable;
    Model model;
    Recognizer recognizer;
    SensorManager sensors;
    Sensor accelerometer;
    boolean sensorRegistered, screenReceiverRegistered, screenInteractive;
    SharedPreferences prefs;
    float gx,gy,gz;
    long lastSensor,lastCapture,started;
    int tapSerial, frameWidth, frameHeight, frameDpi, frameEpoch, voiceIdleEpoch;
    float tapThresholdSquared;
    final TapWindow taps=new TapWindow();
    boolean gravityReady;
    final BroadcastReceiver screenState=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){
            if(Intent.ACTION_SCREEN_OFF.equals(i.getAction()))setScreenInteractive(false);
            else if(Intent.ACTION_SCREEN_ON.equals(i.getAction()))setScreenInteractive(true);
        }
    };
    final SharedPreferences.OnSharedPreferenceChangeListener settingsChanged=(p,key)->{
        if("sensitivity".equals(key))setThreshold(p.getInt(key,50));
        if(running&&("voice".equals(key)||"double".equals(key)))applyTriggers();
    };
    void applyTriggers(){
        boolean nextVoice=prefs.getBoolean("voice",false);
        boolean nextDouble=prefs.getBoolean("double",true);
        if(nextVoice!=voiceEnabled){
            if(nextVoice&&checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
                prefs.edit().putBoolean("voice",false).apply();return;
            }
            try{
                if(Build.VERSION.SDK_INT>=29)startForeground(1,notification(),foregroundType(nextVoice));
            }catch(RuntimeException e){
                if(nextVoice){prefs.edit().putBoolean("voice",false).apply();
                    message="Microphone unavailable. Check microphone permission.";update();return;}
            }
            voiceEnabled=nextVoice;voiceGeneration.incrementAndGet();
            if(nextVoice)voiceUnavailable=false;
            else if(voiceReady)scheduleVoiceRelease(0);
        }
        doubleEnabled=nextDouble;taps.reset();
        message=voiceEnabled?(doubleEnabled?"Tap twice, or tap once and say “screen”.":"Tap once and say “screen”."):"Double tap to capture.";
        update();
    }
    int foregroundType(boolean withVoice){
        int type=ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION;
        if(withVoice&&Build.VERSION.SDK_INT>=30)type|=ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
        return type;
    }
    void setThreshold(int sensitivity){
        float threshold=6.5f-sensitivity*0.05f;
        tapThresholdSquared=threshold*threshold;
    }

    @Override public void onCreate(){
        super.onCreate();
        prefs=getSharedPreferences("tapshot",MODE_PRIVATE);
        prefs.registerOnSharedPreferenceChangeListener(settingsChanged);
        framesThread=new HandlerThread("TapShot frames");framesThread.start();frames=new Handler(framesThread.getLooper());
        sensors=getSystemService(SensorManager.class);
        writer.execute(()->{
            try{shutter=new MediaActionSound();shutter.load(MediaActionSound.SHUTTER_CLICK);}
            catch(RuntimeException ignored){}
        });
    }
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i==null){stopSelf();return START_NOT_STICKY;}
        if(STOP.equals(i.getAction())){
            prefs.edit().putBoolean("autoEnabled",false).apply();
            finishSession();return START_NOT_STICKY;
        }
        if(TEST.equals(i.getAction())){
            if(running)requestCapture();else stopSelf();
            return START_NOT_STICKY;
        }
        if(!START.equals(i.getAction())||projection!=null){return START_NOT_STICKY;}
        try{
            voiceEnabled=prefs.getBoolean("voice",false);doubleEnabled=prefs.getBoolean("double",true);
            compatibility=prefs.getBoolean("compatibility",false);
            createNotification();
            if(Build.VERSION.SDK_INT>=29)startForeground(1,notification(),foregroundType(voiceEnabled));
            else startForeground(1,notification());
            Intent data=i.getParcelableExtra("data");
            MediaProjectionManager pm=getSystemService(MediaProjectionManager.class);
            projection=pm.getMediaProjection(i.getIntExtra("result",Activity.RESULT_CANCELED),data);
            if(projection==null)throw new IllegalStateException("No projection");
            projection.registerCallback(new MediaProjection.Callback(){
                @Override public void onStop(){
                    if(!stopping){
                        if(prefs.getBoolean("autoEnabled",false))showResumeReminder();
                        finishSession();
                    }
                }
                @Override public void onCapturedContentResize(int w,int h){
                    if(Build.VERSION.SDK_INT>=34&&w>0&&h>0&&!stopping)resize(w,h);
                }
            },main);
            DisplayMetrics metrics=new DisplayMetrics();
            WindowManager wm=getSystemService(WindowManager.class);
            if(Build.VERSION.SDK_INT>=30){
                android.graphics.Rect bounds=wm.getMaximumWindowMetrics().getBounds();
                metrics.widthPixels=bounds.width();metrics.heightPixels=bounds.height();
                metrics.densityDpi=getResources().getDisplayMetrics().densityDpi;
            }else wm.getDefaultDisplay().getRealMetrics(metrics);
            frameWidth=metrics.widthPixels;frameHeight=metrics.heightPixels;frameDpi=metrics.densityDpi;
            // Keep the initial screen surface connected. Some devices do not resume
            // delivery after the virtual display's surface has been detached.
            MediaProjection activeProjection=projection;
            frames.post(()->startDisplay(activeProjection));
            accelerometer=sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            setThreshold(prefs.getInt("sensitivity",50));
            if(accelerometer==null||!sensors.registerListener(this,accelerometer,10000))
                throw new IllegalStateException("No accelerometer");
            sensorRegistered=true;
            screenInteractive=getSystemService(PowerManager.class).isInteractive();
            IntentFilter screenFilter=new IntentFilter();
            screenFilter.addAction(Intent.ACTION_SCREEN_OFF);screenFilter.addAction(Intent.ACTION_SCREEN_ON);
            if(Build.VERSION.SDK_INT>=33)registerReceiver(screenState,screenFilter,Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(screenState,screenFilter);
            screenReceiverRegistered=true;
            if(!screenInteractive){sensors.unregisterListener(this);sensorRegistered=false;}
            started=SystemClock.elapsedRealtime();running=true;
            detectedTaps=0;
            prefs.edit().putBoolean("autoEnabled",true).apply();
            getSystemService(NotificationManager.class).cancel(2);
            message=voiceEnabled?(doubleEnabled?"Tap twice, or tap once and say “screen”.":"Tap once and say “screen”."):"Double tap to capture.";
            update();
        }catch(Exception e){
            Toast.makeText(this,Copy.text(this,"Could not start capture. Check permissions and try again."),Toast.LENGTH_LONG).show();
            finishSession();
        }
        return START_NOT_STICKY;
    }
    TextureCapture makeTexture(){
        return new TextureCapture(frameWidth,frameHeight,frames,()->{
            if(pending&&texture!=null&&!destroyed)captureTexture();
        });
    }
    void startDisplay(MediaProjection activeProjection){
        if(destroyed||stopping)return;
        try{
            android.view.Surface surface;
            if(!compatibility){
                try{texture=makeTexture();useTexture=true;}
                catch(RuntimeException|OutOfMemoryError e){compatibility=true;}
            }
            if(texture!=null)surface=texture.surface();
            else{reader=makeReader(frameWidth,frameHeight);surface=reader.getSurface();}
            display=activeProjection.createVirtualDisplay("TapShot",frameWidth,frameHeight,frameDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,surface,null,null);
            if(display==null)throw new IllegalStateException("No display");
        }catch(Exception|OutOfMemoryError e){
            try{closeFrames();}catch(Exception ignored){}
            main.post(()->{if(!destroyed&&!stopping){
                Toast.makeText(this,Copy.text(this,"Could not start capture. Check permissions and try again."),Toast.LENGTH_LONG).show();
                finishSession();
            }});
        }
    }
    void createNotification(){
        if(Build.VERSION.SDK_INT>=26){
            NotificationChannel ch=new NotificationChannel(CHANNEL,Copy.text(this,"Capture session"),NotificationManager.IMPORTANCE_LOW);
            ch.setDescription(Copy.text(this,"Shows when TapShot is listening for gestures."));
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
    }
    Notification notification(){
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),
            PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,CaptureService.class).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.notification_icon)
            .setContentTitle(Copy.text(this,"TapShot session active")).setContentText(Copy.text(this,"Tap to open controls or stop the session."))
            .setContentIntent(open).setOngoing(true).addAction(new Notification.Action.Builder(null,Copy.text(this,"Stop"),stop).build()).build();
    }
    void showResumeReminder(){
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=
            android.content.pm.PackageManager.PERMISSION_GRANTED)return;
        try{
            PendingIntent open=PendingIntent.getActivity(this,2,
                new Intent(this,MainActivity.class).setAction(RESUME)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            Notification reminder=new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.notification_icon)
                .setContentTitle(Copy.text(this,"TapShot capture paused"))
                .setContentText(Copy.text(this,"Tap to resume automatic capture."))
                .setContentIntent(open).setAutoCancel(true).build();
            getSystemService(NotificationManager.class).notify(2,reminder);
        }catch(SecurityException ignored){}
    }
    ImageReader makeReader(int w,int h){
        ImageReader r=ImageReader.newInstance(w,h,PixelFormat.RGBA_8888,2);
        r.setOnImageAvailableListener(source->{
            if(source!=reader||destroyed)return;
            try{
                Image image=source.acquireLatestImage();
                if(image==null)return;
                if(latest!=null)latest.close();
                latest=image;
                if(pending)copyFrame();
            }catch(IllegalStateException ignored){}
        },frames);
        return r;
    }
    void resize(int w,int h){
        if(display==null||frames==null)return;
        frames.post(()->{
            if(destroyed||display==null)return;
            // Android can report the initial size immediately after projection starts.
            // Avoid pausing an already correctly sized virtual display.
            if(w==frameWidth&&h==frameHeight)return;
            try{
                int dpi=getResources().getDisplayMetrics().densityDpi;
                if(texture!=null){display.resize(w,h,dpi);texture.resize(w,h);}
                else if(reader!=null)replaceFrames(w,h,dpi);
                else display.resize(w,h,dpi);
                frameWidth=w;frameHeight=h;frameDpi=dpi;
            }catch(Exception e){main.post(()->{if(!stopping)finishSession();});}
        });
    }
    // Swap surfaces directly. Detaching first can leave some displays paused.
    void replaceFrames(int w,int h,int dpi){
        ImageReader old=reader, next=makeReader(w,h);
        try{
            display.resize(w,h,dpi);
            display.setSurface(next.getSurface());
        }catch(Exception e){next.close();throw e;}
        reader=next;
        if(latest!=null){latest.close();latest=null;}
        if(old!=null)old.close();
    }
    void switchToReader(){
        ImageReader next=makeReader(frameWidth,frameHeight);
        try{display.setSurface(next.getSurface());}
        catch(Exception e){next.close();throw e;}
        TextureCapture old=texture;texture=null;useTexture=false;compatibility=true;reader=next;
        if(old!=null)old.close();
    }
    // All frame resources below are owned by the frames handler.
    void openFrames(){
        if(reader!=null||texture!=null||destroyed||display==null)return;
        if(useTexture){openTexture();return;}
        ImageReader next=makeReader(frameWidth,frameHeight);
        try{display.setSurface(next.getSurface());reader=next;}
        catch(Exception e){next.close();throw e;}
    }
    void openTexture(){
        if(texture!=null||display==null)return;
        TextureCapture next=makeTexture();
        try{display.setSurface(next.surface());}
        catch(Exception e){next.close();throw e;}
        texture=next;useTexture=true;
        if(latest!=null){latest.close();latest=null;}
        if(reader!=null){reader.close();reader=null;}
    }
    void closeFrames(){
        try{if(display!=null&&(reader!=null||texture!=null))display.setSurface(null);}
        finally{
            if(latest!=null){latest.close();latest=null;}
            if(reader!=null){reader.close();reader=null;}
            if(texture!=null){texture.close();texture=null;}
        }
    }
    void setScreenInteractive(boolean interactive){
        screenInteractive=interactive;
        gravityReady=false;latched=false;taps.reset();++tapSerial;
        if(!interactive){
            if(sensorRegistered){sensors.unregisterListener(this);sensorRegistered=false;}
            voiceGeneration.incrementAndGet();
            if(voiceReady)scheduleVoiceRelease(0);
            frames.post(()->{
                ++frameEpoch;
                if(pending){pending=false;captureInFlight.set(false);}
                if(!useTexture&&!compatibility)try{closeFrames();}catch(Exception ignored){}
            });
        }else if(running&&!destroyed&&!sensorRegistered){
            sensorRegistered=sensors.registerListener(this,accelerometer,10000);
            if(!sensorRegistered)finishSession();
            else if(compatibility||useTexture)frames.post(()->{
                try{openFrames();}catch(Exception e){captureError("Could not read the screen.");}
            });
        }
    }
    void requestCapture(){
        if(!running||stopping)return;
        long now=SystemClock.elapsedRealtime();
        if(now-lastCapture<900)return;
        if(!captureInFlight.compareAndSet(false,true))return;
        lastCapture=now;taps.reset();tapSerial++;voiceGeneration.incrementAndGet();
        if(voiceReady)scheduleVoiceRelease(1500);
        frames.post(()->{
            if(destroyed){captureInFlight.set(false);return;}
            try{
                ++frameEpoch;pending=true;openFrames();
                if(texture!=null&&texture.hasFrame()){captureTexture();return;}
                if(latest!=null){copyFrame();return;}
                int epoch=frameEpoch;
                frames.postDelayed(()->retryFrame(epoch),1400);
            }catch(Exception|OutOfMemoryError e){
                pending=false;captureInFlight.set(false);
                try{closeFrames();}catch(Exception ignored){}
                captureError("Could not read the screen.");
            }
        });
    }
    void retryFrame(int epoch){
        if(epoch!=frameEpoch||!pending||destroyed)return;
        try{
            if(display==null)throw new IllegalStateException("No display");
            if(texture!=null)switchToReader();
            else if(reader!=null)replaceFrames(frameWidth,frameHeight,frameDpi);
            else openFrames();
            frames.postDelayed(()->{
                if(epoch==frameEpoch&&pending){
                    pending=false;captureInFlight.set(false);
                    // Keep the surface attached so a later frame can recover.
                    captureError("No screen frame received. Resume capture and try again.");
                }
            },2500);
        }catch(Exception|OutOfMemoryError e){
            pending=false;captureInFlight.set(false);
            try{closeFrames();}catch(Exception ignored){}
            captureError("Could not read the screen.");
        }
    }
    void captureError(String text){
        main.post(()->{
            if(destroyed)return;
            message=text;update();
            Toast.makeText(this,Copy.text(this,text),Toast.LENGTH_LONG).show();
        });
    }
    void captureTexture(){
        if(texture==null||destroyed)return;
        try{saveBitmap(texture.snapshot());}
        catch(Exception|OutOfMemoryError e){
            try{
                switchToReader();
                int epoch=++frameEpoch;
                frames.postDelayed(()->{
                    if(epoch==frameEpoch&&pending){
                        pending=false;captureInFlight.set(false);
                        captureError("No screen frame received. Resume capture and try again.");
                    }
                },2500);
            }catch(Exception|OutOfMemoryError failure){
                pending=false;++frameEpoch;captureInFlight.set(false);
                captureError("Could not read the screen.");
            }
        }
    }
    void saveBitmap(Bitmap bmp){
        pending=false;++frameEpoch;
        try{
            writer.execute(()->{
                try{
                    Captures.save(getApplicationContext(),bmp);
                    if(shutter!=null)try{shutter.play(MediaActionSound.SHUTTER_CLICK);}catch(RuntimeException ignored){}
                    main.post(()->{
                    if(destroyed)return;
                    message="Screenshot saved.";update();
                    Toast.makeText(this,Copy.text(this,message),Toast.LENGTH_SHORT).show();
                    });
                }
                catch(Exception e){captureError("Could not save the screenshot.");}
                finally{bmp.recycle();captureInFlight.set(false);}
            });
        }catch(RuntimeException e){bmp.recycle();throw e;}
    }
    void copyFrame(){
        if(latest==null||destroyed)return;
        try{
            int w=latest.getWidth(),h=latest.getHeight();
            Image.Plane plane=latest.getPlanes()[0];ByteBuffer src=plane.getBuffer().duplicate();
            int row=plane.getRowStride(),pixel=plane.getPixelStride();
            if(pixel!=4)throw new IllegalStateException("Unexpected pixel format");
            Bitmap bmp=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            if(row==w*4&&src.remaining()>=w*h*4){
                bmp.copyPixelsFromBuffer(src);
            }else{
                ByteBuffer packed=ByteBuffer.allocate(w*h*4);
                for(int y=0;y<h;y++){
                    src.position(y*row);src.limit(y*row+w*4);packed.put(src);src.limit(src.capacity());
                }
                packed.flip();bmp.copyPixelsFromBuffer(packed);
            }
            if(!compatibility)try{closeFrames();}catch(Exception ignored){}
            saveBitmap(bmp);
        }catch(Exception|OutOfMemoryError e){
            pending=false;++frameEpoch;captureInFlight.set(false);
            try{closeFrames();}catch(Exception ignored){}
            captureError("Could not read the screen.");
        }
    }
    @Override public void onSensorChanged(SensorEvent e){
        if(!running||!sensorRegistered||e.sensor.getType()!=Sensor.TYPE_ACCELEROMETER)return;
        float x=e.values[0],y=e.values[1],z=e.values[2];
        if(!gravityReady){gx=x;gy=y;gz=z;gravityReady=true;lastSensor=e.timestamp;return;}
        float dt=Math.min(0.1f,Math.max(0.001f,(e.timestamp-lastSensor)/1e9f));lastSensor=e.timestamp;
        float alpha=dt/(0.32f+dt);
        gx+=alpha*(x-gx);gy+=alpha*(y-gy);gz+=alpha*(z-gz);
        float dx=x-gx,dy=y-gy,dz=z-gz;
        float magSquared=dx*dx+dy*dy+dz*dz;
        if(magSquared<tapThresholdSquared*0.2304f)latched=false;
        if(magSquared<tapThresholdSquared||latched)return;
        latched=true;
        // Sensor timestamps preserve the real tap interval even if callbacks are delayed.
        long now=e.timestamp/1_000_000L;
        if(now-started<600||now-lastCapture<900)return;
        if(getSystemService(KeyguardManager.class).isKeyguardLocked())return;
        TapWindow.Event event=taps.accept(now);
        if(event==TapWindow.Event.IGNORED)return;
        detectedTaps++;
        sendBroadcast(new Intent(DIAGNOSTIC).setPackage(getPackageName()));
        ++tapSerial;
        if(event==TapWindow.Event.DOUBLE&&doubleEnabled){requestCapture();return;}
        if(voiceEnabled&&!voiceUnavailable)startVoiceAttempt();
    }
    @Override public void onAccuracyChanged(Sensor s,int accuracy){}
    static final class VoiceAttempt {
        final ArrayBlockingQueue<byte[]> chunks=new ArrayBlockingQueue<>(180);
        volatile boolean done;
    }
    void startVoiceAttempt(){
        int token=voiceGeneration.incrementAndGet();
        VoiceAttempt attempt=new VoiceAttempt();
        if(voiceReady)scheduleVoiceRelease();
        audioInput.execute(()->recordVoice(token,attempt));
        // A second tap cancels this attempt before a model needs to be loaded.
        main.postDelayed(()->{
            if(destroyed||!running||token!=voiceGeneration.get())return;
            voice.execute(()->listen(token,attempt));
        },doubleEnabled?560:0);
    }
    void recordVoice(int token,VoiceAttempt attempt){
        AudioRecord audio=null;
        try{
            if(destroyed||token!=voiceGeneration.get())return;
            int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(min<=0)throw new IllegalStateException("Audio input unavailable");
            audio=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,Math.max(min,4096));
            if(audio.getState()!=AudioRecord.STATE_INITIALIZED)throw new IllegalStateException("Audio input unavailable");
            audio.startRecording();byte[] buf=new byte[640];
            long until=SystemClock.elapsedRealtime()+3200;
            while(!destroyed&&token==voiceGeneration.get()&&SystemClock.elapsedRealtime()<until){
                int n=audio.read(buf,0,buf.length);
                if(n<=0||!attempt.chunks.offer(Arrays.copyOf(buf,n)))break;
            }
        }catch(Exception e){
            main.post(()->{if(!destroyed&&token==voiceGeneration.get()){
                message="Microphone unavailable. Check microphone permission.";update();
            }});
        }finally{
            if(audio!=null){try{audio.stop();}catch(Exception ignored){}audio.release();}
            attempt.done=true;
        }
    }
    boolean prepareVoice(){
        try{
            ActivityManager.MemoryInfo memory=new ActivityManager.MemoryInfo();
            ActivityManager manager=getSystemService(ActivityManager.class);
            manager.getMemoryInfo(memory);
            if(manager.isLowRamDevice()||memory.lowMemory||memory.availMem<600L*1024*1024){
                voiceUnavailable=true;
                main.post(()->{if(!destroyed){message="Voice paused to conserve memory. Use double tap if enabled.";update();}});
                return false;
            }
            File base=new File(getFilesDir(),"speech");File marker=new File(base,"ready");
            File folder=new File(base,"vosk-model-small-en-us-0.15");
            if(!marker.exists()){
                if(!base.mkdirs()&&!base.isDirectory())throw new IOException("Cannot create model directory");
                try(ZipInputStream zip=new ZipInputStream(getAssets().open("model.zip"))){
                    ZipEntry entry;byte[] buf=new byte[32768];
                    while((entry=zip.getNextEntry())!=null){
                        File dest=new File(base,entry.getName());
                        if(!dest.getCanonicalPath().startsWith(base.getCanonicalPath()+File.separator))throw new IOException("Invalid model entry");
                        if(entry.isDirectory()){dest.mkdirs();continue;}
                        File parent=dest.getParentFile();if(parent!=null)parent.mkdirs();
                        try(OutputStream out=new FileOutputStream(dest)){int n;while((n=zip.read(buf))!=-1)out.write(buf,0,n);}
                    }
                }
                if(!marker.createNewFile())throw new IOException("Cannot mark model ready");
            }
            if(destroyed)return false;
            model=new Model(folder.getAbsolutePath());
            recognizer=new Recognizer(model,16000.0f,"[\"screen\", \"[unk]\"]");
            voiceReady=true;
            main.post(()->{if(!destroyed){
                message=doubleEnabled?"Tap twice, or tap once and say “screen”.":"Tap once and say “screen”.";
                if(screenInteractive)scheduleVoiceRelease();else scheduleVoiceRelease(0);
                update();
            }});
            return true;
        }catch(Exception|LinkageError|OutOfMemoryError e){
            voiceUnavailable=true;closeVoice();
            main.post(()->{if(!destroyed){message="Voice unavailable. Double tap remains available if enabled.";update();}});
            return false;
        }finally{voicePreparing=false;}
    }
    void scheduleVoiceRelease(){scheduleVoiceRelease(30000);}
    void scheduleVoiceRelease(long delay){
        int epoch=++voiceIdleEpoch;
        main.postDelayed(()->{
            if(destroyed||epoch!=voiceIdleEpoch||!voiceReady)return;
            voiceReady=false;voicePreparing=true;
            voice.execute(()->{
                closeVoice();
                main.post(()->{
                    voicePreparing=false;
                    if(!destroyed){
                        message=doubleEnabled?"Tap twice, or tap once and say “screen”.":"Tap once and say “screen”.";
                        update();
                    }
                });
            });
        },delay);
    }
    // Called only on the voice executor.
    void closeVoice(){
        if(recognizer!=null){recognizer.close();recognizer=null;}
        if(model!=null){model.close();model=null;}
    }
    void listen(int token,VoiceAttempt attempt){
        if(destroyed||token!=voiceGeneration.get())return;
        if(!voiceReady){
            voicePreparing=true;
            main.post(()->{if(!destroyed){message="Preparing on-device voice recognition…";update();}});
            if(!prepareVoice())return;
        }
        try{
            Recognizer rec=recognizer;
            rec.reset();
            boolean match=false;
            while(!destroyed&&token==voiceGeneration.get()&&(!attempt.done||!attempt.chunks.isEmpty())){
                byte[] buf=attempt.chunks.poll(100,TimeUnit.MILLISECONDS);
                if(buf!=null&&rec.acceptWaveForm(buf,buf.length)&&isScreen(rec.getResult())){match=true;break;}
            }
            if(!match&&token==voiceGeneration.get())match=isScreen(rec.getFinalResult());
            if(match){main.post(()->{if(token==voiceGeneration.get()&&running)requestCapture();});}
        }catch(InterruptedException e){
            Thread.currentThread().interrupt();
        }catch(Exception|LinkageError e){
            main.post(()->{if(!destroyed){message="Microphone unavailable. Check microphone permission.";update();}});
        }
    }
    boolean isScreen(String json){
        try{return "screen".equalsIgnoreCase(new JSONObject(json).optString("text").trim());}
        catch(Exception e){return false;}
    }
    void update(){sendBroadcast(new Intent(UPDATE).setPackage(getPackageName()));}
    void finishSession(){
        if(stopping)return;
        stopping=true;running=false;voiceGeneration.incrementAndGet();
        update();stopSelf();
    }
    @Override public void onDestroy(){
        destroyed=true;stopping=true;running=false;voiceGeneration.incrementAndGet();
        if(sensors!=null)sensors.unregisterListener(this);
        if(screenReceiverRegistered)unregisterReceiver(screenState);
        prefs.unregisterOnSharedPreferenceChangeListener(settingsChanged);
        if(projection!=null){projection.stop();projection=null;}
        if(frames!=null)frames.post(()->{
            try{closeFrames();}catch(Exception ignored){}
            if(display!=null){display.release();display=null;}
            framesThread.quitSafely();
        });
        audioInput.shutdownNow();
        voice.execute(this::closeVoice);voice.shutdown();
        writer.execute(()->{if(shutter!=null){shutter.release();shutter=null;}});
        writer.shutdown();stopForeground(STOP_FOREGROUND_REMOVE);update();super.onDestroy();
    }
}
