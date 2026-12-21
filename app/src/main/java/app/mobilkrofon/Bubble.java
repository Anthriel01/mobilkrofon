package app.mobilkrofon;

import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.view.animation.PathInterpolator;
import android.widget.*;

import static app.mobilkrofon.RecorderService.*;

/** A non-focusable window. No timer, animation or microphone is kept running while idle. */
final class Bubble {
    final RecorderService service;
    final WindowManager wm;
    final WindowManager.LayoutParams params;
    final FrameLayout box;
    final MotionViews.Wave wave;
    final ImageView icon;
    final ProgressBar spinner;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private int shown=-1, requested=-1;
    private long spinnerAt;
    private ValueAnimator resize;
    private int x0,y0;
    private float downX,downY;
    private boolean moved,removed;
    private final Runnable showSpinner=()->display(LOADING);
    private final Runnable showLive=()->display(LIVE);

    int dp(int x){return Math.round(x*service.getResources().getDisplayMetrics().density);}
    Bubble(RecorderService service){
        this.service=service;
        wm=service.getSystemService(WindowManager.class);
        params=new WindowManager.LayoutParams(dp(54),dp(54),WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
        params.gravity=Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL;
        params.x=0;params.y=dp(16);
        box=new FrameLayout(service);
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(0xff101112);bg.setCornerRadius(dp(10));bg.setStroke(dp(1),0xff454543);
        box.setBackground(bg);
        icon=new ImageView(service);
        icon.setImageResource(android.R.drawable.ic_btn_speak_now);
        icon.setColorFilter(0xfff5f4ed);
        spinner=new ProgressBar(service);
        spinner.setIndeterminateTintList(ColorStateList.valueOf(0xffff623d));
        spinner.setVisibility(View.GONE);
        wave=new MotionViews.Wave(service);
        wave.setCompact(true);
        box.addView(icon,new FrameLayout.LayoutParams(dp(32),dp(32),Gravity.CENTER));
        box.addView(spinner,new FrameLayout.LayoutParams(dp(26),dp(26),Gravity.CENTER));
        box.addView(wave,new FrameLayout.LayoutParams(-1,dp(42),Gravity.CENTER));
        box.setOnClickListener(v->service.handle(service.state==IDLE?DICTATE:STOP));
        box.setOnLongClickListener(v->{
            if(service.state==IDLE){service.handle(CLOSE);return true;}
            return false;
        });
        box.setOnTouchListener((v,e)->drag(e));
        wm.addView(box,params);
    }
    boolean drag(MotionEvent e){
        if(e.getActionMasked()==MotionEvent.ACTION_DOWN){
            downX=e.getRawX();downY=e.getRawY();x0=params.x;y0=params.y;moved=false;
        }else if(e.getActionMasked()==MotionEvent.ACTION_MOVE&&!removed){
            float dx=e.getRawX()-downX,dy=e.getRawY()-downY;
            if(!moved&&Math.hypot(dx,dy)>ViewConfiguration.get(service).getScaledTouchSlop()){
                moved=true;box.cancelLongPress();
                MotionEvent cancel=MotionEvent.obtain(e);
                cancel.setAction(MotionEvent.ACTION_CANCEL);box.onTouchEvent(cancel);cancel.recycle();
            }
            if(moved){
                android.util.DisplayMetrics dm=service.getResources().getDisplayMetrics();
                int limit=Math.max(0,(dm.widthPixels-params.width)/2);
                params.x=Math.max(-limit,Math.min(limit,x0+(int)dx));
                params.y=Math.max(0,Math.min(dm.heightPixels-dp(100),y0-(int)dy));
                wm.updateViewLayout(box,params);
            }
        }
        return moved;
    }
    void update(int state,float level){
        if(removed)return;
        if(requested!=state){
            requested=state;
            handler.removeCallbacks(showSpinner);handler.removeCallbacks(showLive);
            if(state==LOADING)handler.postDelayed(showSpinner,120);
            else if(state==LIVE&&shown==LOADING)
                handler.postDelayed(showLive,Math.max(0,spinnerAt+350-SystemClock.uptimeMillis()));
            else display(state);
        }
        if(shown==LIVE)wave.setLevel(level);
    }
    private void display(int mode){
        if(removed||shown==mode)return;
        shown=mode;
        boolean loading=mode==LOADING||mode==SAVING;
        if(loading)spinnerAt=SystemClock.uptimeMillis();
        box.setContentDescription(switch(mode){
            case LIVE,PAUSE -> "Kaydı bitir";
            case LOADING -> "Hazırlanıyor, iptal et";
            case SAVING -> "Kaydediliyor";
            default -> "Kaydı başlat. Kapatmak için basılı tut.";
        });
        spinner.setVisibility(loading?View.VISIBLE:View.GONE);
        icon.setVisibility(mode==IDLE||mode==PAUSE?View.VISIBLE:View.GONE);
        icon.setImageResource(mode==PAUSE?android.R.drawable.ic_media_pause:android.R.drawable.ic_btn_speak_now);
        wave.setActive(mode==LIVE);
        int target=dp(mode==LIVE?134:54);
        if(resize!=null)resize.cancel();
        if(params.width==target)return;
        resize=ValueAnimator.ofInt(params.width,target);
        resize.setDuration(260);
        resize.setInterpolator(new PathInterpolator(.2f,0f,0f,1f));
        resize.addUpdateListener(a->{
            if(removed)return;
            params.width=(int)a.getAnimatedValue();
            int limit=Math.max(0,(service.getResources().getDisplayMetrics().widthPixels-params.width)/2);
            params.x=Math.max(-limit,Math.min(params.x,limit));
            wm.updateViewLayout(box,params);
        });
        resize.start();
    }
    void remove(){
        removed=true;
        handler.removeCallbacksAndMessages(null);
        if(resize!=null)resize.cancel();
        wave.setActive(false);
        wm.removeView(box);
    }
}
