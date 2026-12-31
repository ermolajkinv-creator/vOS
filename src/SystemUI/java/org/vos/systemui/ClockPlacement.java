package org.vos.systemui;

import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

import org.json.JSONObject;
import org.vos.glass.ClockDesign;

/** Commit only geometry. A locked device must complete its normal unlock first.
 * The short-lived request holds no views, images or credentials. */
final class ClockPlacement extends BroadcastReceiver {
    static final String ENABLED="vos_keyguard_hold_edit";
    private static final String DESIGN="vos_lock_design", FACE="lock_screen_custom_clock_face";
    private static final String TAG="VosClockPlacement";
    private static ClockPlacement waiting;
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private final Runnable timeout=this::close;
    private final Context user;
    private final String raw,selected;
    private final int width,height,x,y;
    private final long deadline=SystemClock.elapsedRealtime()+30000;
    private boolean registered;

    private ClockPlacement(Context context,String raw,String selected,ClockDesign d){
        user=context;this.raw=raw;this.selected=selected;
        width=d.width;height=d.height;x=d.x;y=d.y;
    }
    private void message(String ru,String en){
        try{
            boolean russian="ru".equals(user.getResources().getConfiguration().getLocales().get(0).getLanguage());
            Toast.makeText(user,russian?ru:en,Toast.LENGTH_SHORT).show();
        }catch(RuntimeException failure){Log.w(TAG,"Clock feedback unavailable",failure);}
    }
    static void cancelWaiting(){
        if(waiting!=null)waiting.close();
    }
    static void confirm(Context c,String raw,String selected,ClockDesign draft){
        cancelWaiting();
        ClockPlacement p=new ClockPlacement(c,raw,selected,draft);
        try{
            if(!p.current())return;
            if(!p.locked()){p.apply();return;}
            IntentFilter f=new IntentFilter(Intent.ACTION_USER_PRESENT);
            f.addAction(Intent.ACTION_SCREEN_OFF);
            f.addAction(Intent.ACTION_USER_SWITCHED);
            c.registerReceiver(p,f,Context.RECEIVER_NOT_EXPORTED);
            p.registered=true;waiting=p;
            MAIN.postDelayed(p.timeout,30000);
            p.message("Разблокируйте сейчас, пока экран включён (до 30 с)",
                      "Unlock within 30 seconds, before the screen turns off");
        }catch(Exception failure){p.failed(failure);}
    }
    private boolean current(){
        if(user.getUserId()!=ActivityManager.getCurrentUser()||SystemClock.elapsedRealtime()>=deadline||
                !user.getSystemService(PowerManager.class).isInteractive())return false;
        ContentResolver r=user.getContentResolver();
        return Settings.Secure.getInt(r,ENABLED,1)!=0&&raw!=null&&selected!=null&&
                raw.equals(Settings.Secure.getString(r,DESIGN))&&
                selected.equals(Settings.Secure.getString(r,FACE));
    }
    private boolean locked(){
        return user.getSystemService(KeyguardManager.class).isDeviceLocked();
    }
    @Override public void onReceive(Context ignored,Intent i){
        if(waiting!=this)return;
        close();
        if(!Intent.ACTION_USER_PRESENT.equals(i.getAction()))return;
        try{apply();}catch(Exception failure){failed(failure);}
    }
    private void close(){
        MAIN.removeCallbacks(timeout);
        if(waiting==this)waiting=null;
        if(registered){
            registered=false;
            try{user.unregisterReceiver(this);}catch(IllegalArgumentException alreadyRemoved){
                Log.w(TAG,"Clock request already detached",alreadyRemoved);
            }
        }
    }
    private void failed(Exception e){
        close();
        Log.w(TAG,"Did not save clock geometry",e);
        message("Не удалось сохранить часы","Could not save clock position");
    }
    private void apply()throws Exception{
        if(!current()||locked())return;
        JSONObject cfg=new JSONObject(raw);
        JSONObject face=new JSONObject(selected);
        if(!"SystemUI".equals(cfg.optString("engine"))||!"DEFAULT".equals(face.optString("clockId"))||
                !face.getJSONObject("metadata").optBoolean("vosSystemClock"))return;
        ClockDesign d=ClockDesign.decode(cfg.getString("dial"));
        if(x==d.x&&y==d.y&&width==d.width&&height==d.height)return;
        d.x=x;d.y=y;d.width=width;d.height=height;
        cfg.put("dial",ClockDesign.decode(d.encode()).encode());
        if(!Settings.Secure.putString(user.getContentResolver(),DESIGN,cfg.toString()))
            throw new IllegalStateException("WRITE_SECURE_SETTINGS denied");
        message("Положение часов сохранено","Clock position saved");
    }
}
