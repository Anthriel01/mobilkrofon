package app.mobilkrofon;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.media.*;
import android.os.*;
import android.provider.Settings;
import android.widget.Toast;
import java.io.*;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;

public final class RecorderService extends Service {
    static final String DICTATE="dictate", SHOW="show", CLOSE="close", START="record", STOP="stop";
    static final int IDLE=0, LOADING=1, LIVE=2, PAUSE=3, SAVING=4;
    static RecorderService current;
    interface Listener { void update(); }
    static Listener screen;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private Bubble bubble;
    private Take job;
    int state;
    long ms;
    float level;
    String caption="";
    private boolean destroyed;

    @Override public IBinder onBind(Intent i){return null;}
    @Override public void onCreate(){
        super.onCreate();
        current=this;
        getSystemService(NotificationManager.class).createNotificationChannel(
            new NotificationChannel("capture","Mikrofon",NotificationManager.IMPORTANCE_LOW));
    }
    static void command(Context c,String action){
        Intent i=new Intent(c,RecorderService.class).setAction(action);
        if (current!=null) current.handle(action);
        else if (START.equals(action)||SHOW.equals(action)) c.startForegroundService(i);
    }
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i==null){stopSelf();return START_NOT_STICKY;}
        try {
            publish();
            handle(i.getAction());
        } catch(RuntimeException e) {
            say("Mikrofon başlatılamadı. Uygulamada izinleri kontrol et.");
            stopSelf();
        }
        return START_NOT_STICKY;
    }
    boolean floating(){return bubble!=null;}
    void handle(String action){
        if(destroyed)return;
        switch(action){
            case SHOW -> {
                if(bubble==null && Settings.canDrawOverlays(this)) {
                    try {bubble=new Bubble(this);}
                    catch(RuntimeException e){say("Yüzen mikrofon açılamadı");}
                }
            }
            case CLOSE -> {if(bubble!=null){bubble.remove();bubble=null;}}
            case START, DICTATE -> {if(state==IDLE){begin(DICTATE.equals(action));return;}}
            case STOP -> {
                if(job!=null && state!=SAVING){job.stop=true;state=SAVING;}
            }
        }
        refresh();
    }
    private void refresh(){
        if (destroyed)return;
        if(state==IDLE&&bubble==null){
            current=null;
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        }else publish();
        render();
    }
    private void render(){
        if(destroyed)return;
        if(bubble!=null)bubble.update(state,level);
        if(screen!=null)screen.update();
    }
    void pause(){
        if(state!=LIVE&&state!=PAUSE)return;
        job.paused=!job.paused;
        state=job.paused?PAUSE:LIVE;
        level=0;
        refresh();
    }
    void mark(){
        if(state==LIVE||state==PAUSE){
            job.marks.add(ms);
            say("İşaret eklendi · "+Transcript.clock(ms,',').substring(0,8));
        }
    }
    private void publish(){
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE);
        String[] labels={"Yüzen mikrofon hazır · Dinlemiyor","Mikrofon hazırlanıyor","Kayıt sürüyor","Duraklatıldı","Kaydediliyor"};
        Notification.Builder b=new Notification.Builder(this,"capture")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now).setOngoing(true).setOnlyAlertOnce(true)
            .setContentTitle("Mobilkrofon").setContentText(labels[state]).setContentIntent(open);
        if(state!=IDLE&&state!=SAVING)b.addAction(action(STOP,"Durdur"));
        if(bubble!=null)b.addAction(action(CLOSE,"Balonu kapat"));
        startForeground(17,b.build(),ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
    }
    private Notification.Action action(String key,String name){
        return new Notification.Action.Builder(null,name,PendingIntent.getService(this,0,
            new Intent(this,RecorderService.class).setAction(key),PendingIntent.FLAG_IMMUTABLE)).build();
    }
    private void say(String msg){Toast.makeText(this,msg,Toast.LENGTH_SHORT).show();}
    private void begin(boolean fromBubble){
        Take t=new Take(this,false);
        job=t; state=LOADING; ms=0; level=0; caption="";
        refresh();
        new Thread(()->runTake(t,fromBubble),"capture-session").start();
    }
    private void runTake(Take t,boolean fromBubble){
        String message="Arşive kaydedildi";
        String result="";
        boolean saved=false;
        try {
            if(t.keepAudio)t.prepare();
            if(t.stop)return;
            if(!capture(t))message="Kayıt veya metin yarıda kesilmiş olabilir.";
            ui.post(()->{if(job==t){state=SAVING;refresh();}});
            if(t.duration<50){t.pcm.delete();message="Kayıt çok kısa";return;}
            t.save();
            saved=true;
            if(t.keepText && t.transcript.text.isEmpty() && message.equals("Arşive kaydedildi"))
                message="Ses kaydedildi. Konuşma algılanmadı.";
            if(fromBubble&&t.keepText) result=t.transcript.text;
        }catch(Exception|LinkageError e){
            message=t.pcm.length()>0?"Kayıt tamamlanamadı. Ham ses kurtarma için saklandı."
                    :("Konuşma algılanmadı".equals(e.getMessage())?e.getMessage():"Kayıt başlatılamadı veya kaydedilemedi.");
        }finally{
            if(!saved&&t.pcm.length()==0){t.pcm.delete();t.dir.delete();}
            final String msg=t.duration==0&&t.stop?"İptal edildi":message;
            final String clip=result;
            ui.post(()->{
                if(job!=t||destroyed)return;
                if(!clip.isEmpty()){
                    try {
                        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Mobilkrofon",clip));
                        if(Build.VERSION.SDK_INT<33)say("Metin panoya kopyalandı");
                    } catch(SecurityException e){say("Metin arşivde. Panoya kopyalanamadı.");}
                }else say(msg);
                state=IDLE; job=null; level=0; caption="";ms=0;
                refresh();
            });
        }
    }

    // Never block microphone reads on recognizer work. If it falls far behind,
    // preserve the recording and explicitly warn the user.
    private boolean capture(Take t) throws Exception{
        final java.util.concurrent.CountDownLatch ready=new java.util.concurrent.CountDownLatch(1);
        final ArrayBlockingQueue<short[]> chunks=new ArrayBlockingQueue<>(250);
        final short[] end=new short[0];
        final java.util.concurrent.atomic.AtomicBoolean healthy=new java.util.concurrent.atomic.AtomicBoolean(true);
        Thread decoder=new Thread(()->{
            long count=0;
            try(OfflineStt engine=new OfflineStt(this)) {
                ready.countDown();
                while(true){
                    short[] chunk=chunks.take();
                    if(chunk==end)break;
                    count+=chunk.length;
                    String s=engine.accept(chunk,chunk.length);
                    if(t.transcript.accept(s,count/16)){
                        String next=t.transcript.text;
                        ui.post(()->{if(job==t){caption=next;render();}});
                    }
                }
                t.transcript.accept(engine.finish(),count/16);
            } catch(Exception|LinkageError error){healthy.set(false);}
            finally {ready.countDown();}
        },"live-turkish");
        int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,
            AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min*2,16000));
        try(OutputStream sink=t.keepAudio?new BufferedOutputStream(new FileOutputStream(t.pcm)):null){
            if(t.listen){
                decoder.start();
                // Bound startup even on a cold model. Buffer the first words in RAM.
                ready.await(650,java.util.concurrent.TimeUnit.MILLISECONDS);
            }
            short[] samples=new short[640];
            byte[] bytes=new byte[samples.length*2];
            long total=0;
            boolean running=false;
            while(!t.stop){
                if(t.paused){
                    if(running){mic.stop();running=false;}
                    SystemClock.sleep(60);continue;
                }
                if(!running){
                    mic.startRecording();
                    if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException("Mikrofon");
                    running=true;
                    ui.post(()->{if(job==t&&state==LOADING){state=LIVE;refresh();}});
                }
                int n=mic.read(samples,0,samples.length);
                if(n<=0){healthy.set(false);break;}
                if(t.paused)continue;
                double energy=0;
                for(int i=0;i<n;i++){
                    int v=samples[i];
                    energy+=(double)v*v;
                    bytes[2*i]=(byte)v;bytes[2*i+1]=(byte)(v>>8);
                }
                if(sink!=null)sink.write(bytes,0,n*2);
                total+=n;t.duration=total/16;
                if(t.listen && healthy.get()&&!chunks.offer(Arrays.copyOf(samples,n)))healthy.set(false);
                if(!healthy.get()&&!t.keepAudio)break;
                float amplitude=(float)Math.min(1,Math.sqrt(Math.sqrt(energy/n)/6500.0));
                ui.post(()->{if(job==t&&state==LIVE){level=amplitude;ms=t.duration;render();}});
            }
        }finally{
            mic.release();
            if(t.listen){
                while(decoder.isAlive()&&!chunks.offer(end))SystemClock.sleep(10);
                decoder.join();
            }
        }
        return healthy.get();
    }
    @Override public void onDestroy(){
        destroyed=true;
        if(job!=null)job.stop=true;
        if(bubble!=null)bubble.remove();
        if(current==this)current=null;
        if(screen!=null)screen.update();
        super.onDestroy();
    }
}
