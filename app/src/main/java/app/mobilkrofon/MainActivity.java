package app.mobilkrofon;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.animation.PathInterpolator;
import android.widget.*;
import java.io.*;
import java.util.Locale;
import static app.mobilkrofon.RecorderService.*;

public final class MainActivity extends Activity implements RecorderService.Listener {
    static final int BG=0xff101112, FG=0xfff6f5f0, SOFT=0xffacafae, ACCENT=0xffff623d;
    static final int MIC=3, OVERLAY=4, PICK=5;
    private FrameLayout root, simple;
    private LinearLayout advanced;
    private MotionViews.Wave mainWave, meter;
    private MotionViews.Captions line, detailLine;
    private ImageView mic;
    private ProgressBar busy;
    private TextView bridge, timer, status, pause, record, overlay, format, mark, dictation, arrow;
    private TextView[] ticks=new TextView[4];
    private boolean pro, swipe;
    private float startX,startY;
    private int rendered=-1;
    private long tenth=-1;
    private String pending, last="";
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Runnable spin=()->busy.setVisibility(View.VISIBLE);
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView text(String label,int size,int color){
        TextView t=new TextView(this);
        t.setText(label);t.setTextSize(size);t.setTextColor(color);t.setGravity(Gravity.CENTER);
        t.setFontFeatureSettings("tnum");return t;
    }
    private TextView button(String title,View.OnClickListener click) {
        Button t=new Button(this);
        t.setText(title);t.setAllCaps(false);t.setTextSize(15);t.setTextColor(FG);
        t.setElevation(0);t.setStateListAnimator(null);
        t.setMinHeight(dp(48));t.setMinWidth(dp(48));t.setPadding(dp(6),0,dp(6),0);
        t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        ActionStyle.apply(t);
        t.setOnClickListener(click);t.setFocusable(true);
        return t;
    }
    private LinearLayout row(View... views){
        LinearLayout l=new LinearLayout(this);
        l.setGravity(Gravity.CENTER);
        l.setPadding(0,dp(5),0,dp(5));
        for(View v:views){
            var params=new LinearLayout.LayoutParams(0,-2,1);
            if(l.getChildCount()>0)params.setMarginStart(dp(8));
            l.addView(v,params);
        }
        return l;
    }
    private void place(FrameLayout parent,View v,int w,int h,int where,int margin){
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h),where);
        p.bottomMargin=dp(margin);
        parent.addView(v,p);
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        root=new FrameLayout(this);
        root.setBackgroundColor(BG);
        if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
        root.setOnApplyWindowInsetsListener((v,i)->{
            Insets s=i.getSystemWindowInsets();
            v.setPadding(s.left,s.top,s.right,s.bottom);
            if(Build.VERSION.SDK_INT>=30){
                simple.setTranslationY(s.bottom);
                arrow.setTranslationY(-s.bottom);
            }
            return i;
        });
        setContentView(root);
        makeSimple();
        makeAdvanced();
        pro=Take.prefs(this).getBoolean("advanced",false);
        simple.setVisibility(pro?View.GONE:View.VISIBLE);
        advanced.setVisibility(pro?View.VISIBLE:View.GONE);
        acceptIntent(getIntent());
        if(b==null&&!getIntent().hasExtra(Intent.EXTRA_STREAM))recover();
    }
    private void makeSimple(){
        simple=new FrameLayout(this);
        root.addView(simple,new FrameLayout.LayoutParams(-1,-1));
        mic=new ImageView(this);
        mic.setImageResource(R.drawable.broadcast);
        mic.setScaleType(ImageView.ScaleType.FIT_END);
        mic.setFocusable(true);mic.setOnClickListener(v->toggle());
        place(simple,mic,240,360,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL,0);
        mainWave=new MotionViews.Wave(this);
        mainWave.setCompact(true);
        place(simple,mainWave,-1,96,Gravity.BOTTOM,360);
        line=new MotionViews.Captions(this);
        line.setOnClickListener(v->flag());
        place(simple,line,-1,68,Gravity.BOTTOM,460);
        arrow=button("→",v->slide(true));
        arrow.setBackground(null);arrow.setTextSize(24);arrow.setTextColor(SOFT);arrow.setContentDescription("Gelişmiş moda geç");
        place(simple,arrow,54,52,Gravity.BOTTOM|Gravity.RIGHT,4);
        busy=new ProgressBar(this);busy.setVisibility(View.GONE);
        busy.setIndeterminateTintList(ColorStateList.valueOf(ACCENT));
        place(simple,busy,30,30,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL,400);
        simple.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(r-l==or-ol&&b-t==ob-ot)return;
            int height=b-t, width=r-l;
            int artHeight=Math.min((int)(height*.55f), (int)(width*1.02f));
            int waveHeight=Math.min(dp(100),height/7);
            FrameLayout.LayoutParams art=(FrameLayout.LayoutParams)mic.getLayoutParams();
            art.width=Math.round(artHeight*2f/3);art.height=artHeight;
            mic.setPivotX(art.width*.5f);mic.setPivotY(art.height);
            mic.setLayoutParams(art);
            position(mainWave,artHeight,waveHeight);
            position(busy,artHeight+waveHeight/2-dp(15),dp(30));
            position(line,artHeight+waveHeight,Math.min(dp(76),height/6));
        });
    }
    private void position(View v,int bottom,int height){
        FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)v.getLayoutParams();
        p.bottomMargin=bottom;p.height=height;v.setLayoutParams(p);
    }
    private void makeAdvanced(){
        advanced=new LinearLayout(this);
        advanced.setOrientation(LinearLayout.VERTICAL);advanced.setPadding(dp(14),0,dp(14),0);
        root.addView(advanced,new FrameLayout.LayoutParams(-1,-1));
        advanced.addView(row(button("←  Sade",v->slide(false)),button("Arşiv",v->open(ArchiveActivity.class)),
            button("Ayarlar",v->open(PreferencesActivity.class))));
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
        advanced.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout col=new LinearLayout(this);col.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(col,new ScrollView.LayoutParams(-1,-2));
        col.addView(new Space(this),new LinearLayout.LayoutParams(-1,dp(14),1));
        status=text("",15,ACCENT);col.addView(status);
        timer=text("00:00.0",54,FG);timer.setLetterSpacing(-.045f);col.addView(timer);
        meter=new MotionViews.Wave(this);meter.setCompact(true);
        col.addView(meter,-1,dp(98));
        LinearLayout ruler=new LinearLayout(this);
        for(int i=0;i<4;i++){
            ticks[i]=text("",12,SOFT);
            ruler.addView(ticks[i],new LinearLayout.LayoutParams(0,-2,1));
        }
        col.addView(ruler);
        detailLine=new MotionViews.Captions(this);detailLine.setOnClickListener(v->flag());
        col.addView(detailLine,-1,dp(64));
        pause=button("Duraklat",v->{if(current!=null)current.pause();});
        mark=button("İşaretle",v->flag());
        record=button("Kaydet",v->toggle());record.setTextColor(BG);ActionStyle.apply(record,ACCENT,ACCENT);
        col.addView(row(pause,record,mark));
        col.addView(new Space(this),new LinearLayout.LayoutParams(-1,dp(22),1));
        format=button("",v->open(PreferencesActivity.class));format.setTextColor(SOFT);
        col.addView(format);
        dictation=button("",v->{
            SharedPreferences p=Take.prefs(this);
            p.edit().putBoolean("captions",!p.getBoolean("captions",true)).apply();syncPrefs();
        });
        overlay=button("",v->{
            if(current!=null&&current.floating())request(CLOSE);
            else request(SHOW);
        });
        if(Build.VERSION.SDK_INT>=33){
            bridge=button("",v->PreferencesActivity.explainBridge(this));
            col.addView(row(overlay,bridge));
        }else col.addView(row(overlay));
        col.addView(row(dictation,button("Ses dönüştür",v->pick())));
    }
    private void syncPrefs(){
        SharedPreferences p=Take.prefs(this);
        String mode=p.getString("save","Ses + metin");
        String a=p.getString("audio","MP3"),t=p.getString("text","TXT");
        format.setText((mode.equals("Yalnız metin")?t:mode.equals("Yalnız ses")?a:a+" + "+t)+"   ·   "+mode+"   ⌄");
        if(bridge!=null)bridge.setText(DictationService.available()?"Balonla yaz · Açık":"Balonla yaz · Kur");
        boolean show=p.getBoolean("captions",true);
        line.setVisibility(show?View.VISIBLE:View.INVISIBLE);
        detailLine.setVisibility(show?View.VISIBLE:View.INVISIBLE);
        dictation.setText(show?"Altyazı açık":"Altyazı kapalı");
        dictation.setTextColor(show?ACCENT:FG);
    }
    private void open(Class<?> c){startActivity(new Intent(this,c));}
    @Override protected void onResume(){
        super.onResume();screen=this;syncPrefs();rendered=-1;update();
    }
    @Override protected void onPause(){
        if(screen==this)screen=null;
        mainWave.setActive(false);meter.setActive(false);
        ui.removeCallbacks(spin);busy.setVisibility(View.GONE);
        super.onPause();
    }
    private void slide(boolean show){
        if(show==pro)return;
        pro=show;
        Take.prefs(this).edit().putBoolean("advanced",show).apply();
        View next=pro?advanced:simple, old=pro?simple:advanced;
        next.animate().cancel();old.animate().cancel();
        float width=root.getWidth()*(pro?1:-1);
        next.setVisibility(View.VISIBLE);next.setTranslationX(-width);
        PathInterpolator ease=new PathInterpolator(.23f,1,.32f,1);
        next.animate().translationX(0).setDuration(290).setInterpolator(ease).start();
        old.animate().translationX(width).setDuration(290).setInterpolator(ease)
           .withEndAction(()->old.setVisibility(View.GONE)).start();
        rendered=-1;update();
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN){
            startX=e.getX();startY=e.getY();swipe=false;
        }else if(e.getActionMasked()==MotionEvent.ACTION_MOVE&&!swipe){
            float dx=e.getX()-startX,dy=e.getY()-startY;
            if(Math.abs(dx)>dp(58)&&Math.abs(dx)>1.8f*Math.abs(dy)&&(dx>0)!=pro){
                MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);cancel.recycle();
                swipe=true;slide(dx>0);return true;
            }
        }
        return swipe||super.dispatchTouchEvent(e);
    }
    private static String minsec(long ms){
        return String.format(Locale.ROOT,"%02d:%02d",ms/60000,ms/1000%60);
    }
    @Override public void update(){
        RecorderService s=current;
        int state=s==null?IDLE:s.state;
        boolean live=state==LIVE,loading=state==LOADING||state==SAVING;
        if(state!=rendered){
            rendered=state;
            boolean idle=state==IDLE;
            mainWave.setActive(live&&!pro);
            meter.setActive(live&&pro);
            float scale=live?.955f:1f;
            mic.animate().cancel();
            mic.animate().alpha(loading?.36f:1).scaleX(scale).scaleY(scale)
                .rotationY(live?-5:0).setDuration(225).setInterpolator(new PathInterpolator(.23f,1,.32f,1)).start();
            ui.removeCallbacks(spin);
            if(loading&&!pro)ui.postDelayed(spin,120);else busy.setVisibility(View.GONE);
            status.setText(new String[]{"Kayda hazır","Hazırlanıyor","Kayıt sürüyor","Duraklatıldı","Kaydediliyor"}[state]);
            status.setTextColor(idle?SOFT:ACCENT);
            record.setText(idle?"Kaydet":state==SAVING?"…":state==LOADING?"İptal":"Bitir");
            mic.setContentDescription(idle?"Kaydı başlat":"Kaydı bitir");
            pause.setText(state==PAUSE?"Devam":"Duraklat");
            for(View v:new View[]{mark,pause}){v.setEnabled(live||state==PAUSE);v.setAlpha(v.isEnabled()?1:.35f);}
            format.setEnabled(idle);dictation.setEnabled(idle);
            if(idle){last="";line.clear();detailLine.clear();}
            tenth=-1;
        }
        boolean floating=s!=null&&s.floating();
        String label=floating?"Yüzen mikrofonu kapat":"Her yerde kullan";
        if(!label.contentEquals(overlay.getText())){
            overlay.setText(label);
            advanced.setPadding(dp(14),0,dp(14),floating?dp(84):0);
            // The speech line stays above the microphone, clear of the floating control.
        }
        long ms=s==null?0:s.ms;
        if(pro&&ms/100!=tenth){
            tenth=ms/100;
            timer.setText(minsec(ms)+"."+tenth%10);
            for(int i=0;i<4;i++)ticks[i].setText(minsec(Math.max(0,ms-12000)+i*4000));
        }
        if(s!=null){
            if(live)(pro?meter:mainWave).setLevel(s.level);
            if(!s.caption.equals(last)){
                last=s.caption;line.setText(last);detailLine.setText(last);
            }
        }
    }

    private void flag(){
        if(current!=null){current.mark();line.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);}
    }
    private void toggle(){
        if(current!=null&&current.state!=IDLE)request(STOP);
        else request(START);
    }
    private void request(String action){
        if(action.equals(START)||action.equals(SHOW)){
            pending=action;
            if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
                requestPermissions(Build.VERSION.SDK_INT>=33?
                    new String[]{Manifest.permission.RECORD_AUDIO,Manifest.permission.POST_NOTIFICATIONS}:
                    new String[]{Manifest.permission.RECORD_AUDIO},MIC);
                return;
            }
            if(action.equals(SHOW)&&!Settings.canDrawOverlays(this)){
                startActivityForResult(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:"+getPackageName())),OVERLAY);return;
            }
        }
        pending=null;
        try {command(this,action);}
        catch(RuntimeException e){say("Mikrofon iznini kontrol et.");}
    }
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] results){
        super.onRequestPermissionsResult(code,p,results);
        if(code==MIC&&pending!=null){
            if(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED)request(pending);
            else say("Kayıt için mikrofon izni gerekiyor.");
        }
    }
    private void pick(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
            .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_MIME_TYPES,
                new String[]{"audio/*","application/ogg","application/octet-stream"});
        startActivityForResult(i,PICK);
    }
    @Override protected void onActivityResult(int code,int result,Intent i){
        super.onActivityResult(code,result,i);
        if(code==OVERLAY){
            if(Settings.canDrawOverlays(this))root.post(()->request(SHOW));
            else say("Diğer uygulamaların üzerinde gösterme izni gerekli.");
        }else if(code==PICK&&result==RESULT_OK&&i!=null)convert(i.getData(),null);
    }
    @Override protected void onNewIntent(Intent i){
        super.onNewIntent(i);setIntent(i);acceptIntent(i);
    }
    private void acceptIntent(Intent i){
        if(!Intent.ACTION_SEND.equals(i.getAction()))return;
        Uri uri=Build.VERSION.SDK_INT>=33?i.getParcelableExtra(Intent.EXTRA_STREAM,Uri.class):i.getParcelableExtra(Intent.EXTRA_STREAM);
        i.setAction(Intent.ACTION_MAIN);
        if(uri!=null)convert(uri,null);
    }
    private void recover(){
        File[] dirs=new File(getFilesDir(),"recordings").listFiles();
        if(dirs==null)return;
        for(File f:dirs){
            File pcm=new File(f,"pending.pcm");
            if(pcm.length()>0&&!new File(f,"record.json").exists()&&current==null&&!new File(f,"importing").exists()){
                new AlertDialog.Builder(this).setTitle("Yarım kalan kayıt")
                    .setMessage("Ses dosyasını kurtarmak ister misin?")
                    .setNegativeButton("Daha sonra",null).setPositiveButton("Kurtar",(d,n)->convert(null,pcm)).show();
                return;
            }
        }
    }
    private void convert(Uri uri,File recovery){
        if(recovery==null&&(uri==null||!"content".equals(uri.getScheme())||
             (getPackageName()+".files").equals(uri.getAuthority()))){say("Dosyaya erişilemedi.");return;}
        String[] formats={"MP3","WAV","OGG","M4A"};
        new AlertDialog.Builder(this).setTitle("Kopyanın ses biçimi")
           .setItems(formats,(dialog,index)->{
                Take take=new Take(this,true);
                take.audio=formats[index];
                AlertDialog progress=new AlertDialog.Builder(this).setTitle("Ses hazırlanıyor")
                    .setMessage("Orijinal dosya korunuyor.").setCancelable(false).show();
                new Thread(()->{
                    String msg="Arşive eklendi";
                    File marker=new File(take.dir,"importing");
                    try{
                        take.prepare();marker.createNewFile();
                        if(recovery==null)AudioFiles.decode(this,uri,take.pcm);
                        else java.nio.file.Files.copy(recovery.toPath(),take.pcm.toPath());
                        if(take.pcm.length()<2)throw new IOException("Ses yok");
                        take.save();
                        if(recovery!=null)recovery.delete();
                    }catch(Exception|LinkageError e){
                        take.pcm.delete();
                        msg="Dönüştürülemedi. Dosyanın biçimini ve boş alanı kontrol et.";
                    }finally{marker.delete();}
                    String result=msg;
                    ui.post(()->{if(!isFinishing()&&!isDestroyed()){progress.dismiss();say(result);}});
                },"import-audio").start();
           }).setNegativeButton("Vazgeç",null).show();
    }
    private void say(String message){Toast.makeText(this,message,Toast.LENGTH_LONG).show();}
}
