package org.vos.systemui;

import android.animation.ValueAnimator;
import android.app.ActivityManager;
import android.app.WallpaperManager;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.os.UserHandle;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.util.Log;
import android.view.View;

import org.json.JSONObject;
import org.vos.glass.ClockDesign;
import org.vos.glass.ClockFace;

import java.time.LocalTime;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * Source-tree integration for FlexClockViewGroup's large face only.
 * SystemUI keeps its existing lifecycle, clock ticker, accessibility hierarchy,
 * unlock transitions, compact face and doze renderer. No additional window.
 */
public final class VosKeyguardClock implements View.OnAttachStateChangeListener {
    private static final String TAG="VosKeyguardClock";
    private static final String DESIGN="vos_lock_design", GLASS="vos_glass_enabled";
    private static final String FACE="lock_screen_custom_clock_face";
    private static final Executor READER=Executors.newSingleThreadExecutor();
    private final View host;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final int[] location=new int[2];
    private final Rect box=new Rect();
    private Context user;
    private ClockFace face;
    private Bitmap wallpaper;
    private ClockDesign design;
    private boolean dozing,registered,observing,glass,twentyFour;
    private long started;
    private int revision;
    private int minute=-1;
    private final ContentObserver observer=new ContentObserver(main){
        @Override public void onChange(boolean self){reload();}
    };
    private final BroadcastReceiver receiver=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent intent){
            if(Intent.ACTION_USER_SWITCHED.equals(intent.getAction()))bindUser();
            else reload();
        }
    };

    public VosKeyguardClock(View host){
        this.host=host;
        if("com.android.systemui".equals(host.getContext().getPackageName()))
            host.addOnAttachStateChangeListener(this);
    }

    @Override public void onViewAttachedToWindow(View view){
        try{
            IntentFilter filter=new IntentFilter(Intent.ACTION_WALLPAPER_CHANGED);
            filter.addAction(Intent.ACTION_USER_SWITCHED);
            host.getContext().registerReceiver(receiver,filter,Context.RECEIVER_NOT_EXPORTED);
            registered=true;
            bindUser();
        }catch(RuntimeException failure){fallback(failure);}
    }
    private void clearUser(){
        ++revision;
        design=null;face=null;wallpaper=null;
        if(observing)user.getContentResolver().unregisterContentObserver(observer);
        observing=false;user=null;
    }
    private void bindUser(){
        clearUser();
        host.invalidate();
        try{
            user=host.getContext().createContextAsUser(UserHandle.of(ActivityManager.getCurrentUser()),0);
            ContentResolver resolver=user.getContentResolver();
            for(String key:new String[]{DESIGN,GLASS,FACE}){
                resolver.registerContentObserver(Settings.Secure.getUriFor(key),false,observer);
                observing=true;
            }
            resolver.registerContentObserver(Settings.System.getUriFor(Settings.System.TIME_12_24),false,observer);
            reload();
        }catch(RuntimeException failure){fallback(failure);}
    }
    @Override public void onViewDetachedFromWindow(View view){
        if(registered)host.getContext().unregisterReceiver(receiver);
        registered=false;
        clearUser();
    }

    // Read only a static wallpaper for this user. Live wallpapers use the
    // normal system face. Keep the CPU copy below about 10 MiB.
    private static Bitmap readWallpaper(Context c)throws Exception{
        WallpaperManager wm=c.getSystemService(WallpaperManager.class);
        int which=wm.getWallpaperId(WallpaperManager.FLAG_LOCK)>0
                ?WallpaperManager.FLAG_LOCK:WallpaperManager.FLAG_SYSTEM;
        if(wm.getWallpaperInfo(which)!=null)return null;
        try(ParcelFileDescriptor file=wm.getWallpaperFile(which)){
            if(file==null)return null;
            BitmapFactory.Options opts=new BitmapFactory.Options();
            opts.inJustDecodeBounds=true;
            BitmapFactory.decodeFileDescriptor(file.getFileDescriptor(),null,opts);
            if(opts.outWidth<1||opts.outHeight<1)return null;
            opts.inJustDecodeBounds=false;
            opts.inSampleSize=1;
            while((long)(opts.outWidth/opts.inSampleSize)*(opts.outHeight/opts.inSampleSize)>2500000L)
                opts.inSampleSize*=2;
            return BitmapFactory.decodeFileDescriptor(file.getFileDescriptor(),null,opts);
        }
    }
    private void reload(){
        Context c=user;
        if(c==null)return;
        final int request=++revision;
        design=null;face=null;wallpaper=null;
        host.invalidate();
        READER.execute(()->{
            try{
                ContentResolver r=c.getContentResolver();
                String raw=Settings.Secure.getString(r,DESIGN);
                if(raw==null)return;
                JSONObject cfg=new JSONObject(raw);
                if(!"SystemUI".equals(cfg.optString("engine")))return;
                String selected=Settings.Secure.getString(r,FACE);
                if(selected==null)return;
                JSONObject nativeFace=new JSONObject(selected);
                JSONObject meta=nativeFace.optJSONObject("metadata");
                if(!"DEFAULT".equals(nativeFace.optString("clockId"))||meta==null||
                        !meta.optBoolean("vosSystemClock"))return;
                ClockDesign d=ClockDesign.decode(cfg.getString("dial"));
                int strength=cfg.optInt("refraction",72);
                boolean enabled=Settings.Secure.getInt(r,GLASS,1)!=0;
                boolean lens=d.effect==2&&enabled;
                Bitmap image=(lens||d.effect==3)?readWallpaper(c):null;
                if((lens||d.effect==3)&&image==null)return;
                boolean use24=DateFormat.is24HourFormat(c);
                // Only assets are accessed. No application code is loaded into SystemUI.
                Context resources=c.createPackageContext("org.vos.studio",0);
                main.post(()->{
                    if(request!=revision||c!=user)return;
                    try{
                        face=new ClockFace(resources);
                        design=d;wallpaper=image;glass=lens;twentyFour=use24;
                        face.configure(d,image,enabled);
                        face.setRefraction(strength);
                        minute=-1;tick();wake();
                    }catch(RuntimeException failure){fallback(failure);}
                });
            }catch(Exception|LinkageError failure){
                Log.w(TAG,"Using the standard system clock",failure);
            }
        });
    }
    private void fallback(Throwable error){
        design=null;wallpaper=null;face=null;
        Log.w(TAG,"Using the standard system clock",error);
        host.invalidate();
    }
    public void tick(){
        if(face==null)return;
        LocalTime time=LocalTime.now();
        int hh=time.getHour();
        if(!twentyFour)hh=hh%12==0?12:hh%12;
        int now=hh*100+time.getMinute();
        if(now==minute)return;
        minute=now;
        face.sample(Integer.toString(10000+now).substring(1));
        host.invalidate();
    }
    private void wake(){
        started=glass&&ValueAnimator.areAnimatorsEnabled()?SystemClock.uptimeMillis():0;
        host.invalidate();
    }
    public void setDozing(boolean value){
        if(dozing==value)return;
        dozing=value;
        if(value){started=0;host.invalidate();}
        else wake();
    }
    public boolean draw(Canvas canvas){
        if(dozing||face==null||design==null||!host.isAttachedToWindow())return false;
        int w=host.getWidth(),h=host.getHeight();
        View root=host.getRootView();
        int sw=root.getWidth(),sh=root.getHeight();
        if(w<=0||h<=0||sw<=0||sh<=0||sw>sh)return false;
        int save=canvas.save();
        try{
            host.getLocationInWindow(location);
            int area=Math.min(Math.round(sw*.92f),Math.round(sh*.70f));
            int width=Math.max(1,area*design.width/100),height=Math.max(1,area*design.height/100);
            int left=(sw-area)/2+(area-width)*design.x/100;
            int top=Math.round(sh*.116f)+(Math.round(sh*.65f)-height)*design.y/100;
            box.set(left-location[0],top-location[1],left-location[0]+width,top-location[1]+height);
            // A clipping host (e.g. split-screen) must never get half a clock.
            if(!canvas.getClipBounds().contains(box)){
                float fit=Math.min(1f,Math.min(w/(float)width,h/(float)height));
                width=Math.max(1,Math.round(width*fit));height=Math.max(1,Math.round(height*fit));
                left=(w-width)*design.x/100;top=(h-height)*design.y/100;
                box.set(left,top,left+width,top+height);
            }
            face.anchorToSurface(location[0]+box.left,location[1]+box.top,sw,sh);
            face.layout(0,0,width,height);
            float progress=started==0?1:Math.min(1,(SystemClock.uptimeMillis()-started)/640f);
            face.setWake(progress);
            canvas.translate(box.left,box.top);
            face.draw(canvas);
            if(progress<1)host.postInvalidateOnAnimation();
            return true;
        }catch(RuntimeException|LinkageError failure){
            fallback(failure);
            return false;
        }finally{canvas.restoreToCount(save);}
    }
}
