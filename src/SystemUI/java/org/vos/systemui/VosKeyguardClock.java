package org.vos.systemui;

import android.animation.ValueAnimator;
import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.view.MotionEvent;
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
import android.graphics.Point;
import android.view.ViewTreeObserver;
import org.vos.glass.LockLayout;

import java.util.Collections;
import java.util.List;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.PowerManager;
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
    private final Rect box=new Rect(),viewport=new Rect();
    private final ClockEditSession editor;
    private boolean editEnabled;
    private String original,selectedFace;
    private Context user;
    private ClockFace face;
    private int lastX,lastY,screenW,screenH;
    private ClockDesign design;
    private boolean dozing,registered,observing,glass,twentyFour,wallObserver;
    private long started;
    private volatile int revision;
    private int minute=-1;
    private final ContentObserver observer=new ContentObserver(main){
        @Override public void onChange(boolean self){reload();}
    };
    private final BroadcastReceiver switchUser=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent intent){bindUser();}
    };
    private final BroadcastReceiver changes=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent intent){
            String action=intent.getAction();
            if(Intent.ACTION_SCREEN_OFF.equals(action)){
                editor.cancel();ClockPlacement.cancelWaiting();return;
            }
            if(Intent.ACTION_WALLPAPER_CHANGED.equals(action)||
               Intent.ACTION_CONFIGURATION_CHANGED.equals(action)||
               Intent.ACTION_USER_UNLOCKED.equals(action))reload();
            else tick();
        }
    };
    // Parent property animations can move the clock without re-recording its
    // display list. Update the texture's origin only on those frames.
    private final ViewTreeObserver.OnPreDrawListener preDraw=this::beforeDraw;
    private boolean beforeDraw(){
        editor.checkVisibility();
        if(face!=null&&!dozing&&glass&&host.isShown()&&host.getWindowVisibility()==View.VISIBLE){
            host.getLocationInWindow(location);
            if(lastX!=location[0]||lastY!=location[1]){
                // Hidden or landscape faces might never enter draw() below.
                lastX=location[0];lastY=location[1];
                host.invalidate();
            }
        }
        return true;
    }
    public VosKeyguardClock(View host){
        this.host=host;
        editor=new ClockEditSession(host,new ClockEditSession.Client(){
            public boolean canStart(){
                if(!editEnabled||user==null||dozing||face==null||design==null||
                        host.getDisplay()==null||host.getDisplay().getDisplayId()!=0)return false;
                return user.getSystemService(KeyguardManager.class).isKeyguardLocked()
                        &&ActivityManager.getCurrentUser()==user.getUserId();
            }
            public void started(){ClockPlacement.cancelWaiting();}
            public void userActivity(long when){
                if(user==null||dozing)return;
                try{
                    user.getSystemService(PowerManager.class).userActivity(
                            when,PowerManager.USER_ACTIVITY_EVENT_TOUCH,0);
                }catch(RuntimeException failure){Log.w(TAG,"Clock touch activity unavailable",failure);}
            }
            public void save(ClockDesign draft){
                ClockPlacement.confirm(user,original,selectedFace,draft);
            }
        });
        if(!"com.android.systemui".equals(host.getContext().getPackageName()))return;
        host.addOnAttachStateChangeListener(this);
        if(host.isAttachedToWindow())onViewAttachedToWindow(host);
    }
    public boolean intercept(MotionEvent event){
        try{return editor.intercept(event);}
        catch(RuntimeException failure){editor.cancel();Log.w(TAG,"Clock press ignored",failure);return false;}
    }
    public boolean touch(MotionEvent event){
        try{return editor.touch(event);}
        catch(RuntimeException failure){editor.cancel();Log.w(TAG,"Clock gesture cancelled",failure);return false;}
    }
    @Override public void onViewAttachedToWindow(View view){
        if(registered)return;
        try{
            host.getContext().registerReceiver(switchUser,new IntentFilter(Intent.ACTION_USER_SWITCHED),
                    Context.RECEIVER_NOT_EXPORTED);
            registered=true;
            view.getViewTreeObserver().addOnPreDrawListener(preDraw);
            bindUser();
        }catch(RuntimeException failure){fallback(failure);}
    }
    private void clearUser(){
        editor.reset();
        editEnabled=false;original=null;selectedFace=null;
        ++revision;
        design=null;face=null;minute=-1;
        if(observing)user.getContentResolver().unregisterContentObserver(observer);
        if(wallObserver)user.unregisterReceiver(changes);
        wallObserver=observing=false;user=null;
    }
    private void bindUser(){
        clearUser();
        host.invalidate();
        try{
            user=host.getContext().createContextAsUser(UserHandle.of(ActivityManager.getCurrentUser()),0);
            IntentFilter f=new IntentFilter(Intent.ACTION_WALLPAPER_CHANGED);
            f.addAction(Intent.ACTION_CONFIGURATION_CHANGED);
            f.addAction(Intent.ACTION_USER_UNLOCKED);
            f.addAction(Intent.ACTION_TIME_TICK);
            f.addAction(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_SCREEN_OFF);
            f.addAction(Intent.ACTION_TIME_CHANGED);
            f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            user.registerReceiver(changes,f,Context.RECEIVER_NOT_EXPORTED);
            wallObserver=true;
            ContentResolver resolver=user.getContentResolver();
            for(String key:new String[]{DESIGN,GLASS,FACE,ClockPlacement.ENABLED}){
                resolver.registerContentObserver(Settings.Secure.getUriFor(key),false,observer);
                observing=true;
            }
            resolver.registerContentObserver(Settings.System.getUriFor(Settings.System.TIME_12_24),false,observer);
            reload();
        }catch(RuntimeException failure){fallback(failure);}
    }
    @Override public void onViewDetachedFromWindow(View view){
        if(registered)host.getContext().unregisterReceiver(switchUser);
        ViewTreeObserver tree=view.getViewTreeObserver();
        if(tree.isAlive())tree.removeOnPreDrawListener(preDraw);
        registered=false;
        clearUser();
    }

    // Read only a static wallpaper for this user. Live wallpapers use the
    // normal system face. Keep the CPU copy below about 10 MiB.
    private static Bitmap readWallpaper(Context c,int w,int h,Rect visible)throws Exception{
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
            int srcW=opts.outWidth,srcH=opts.outHeight;
            Bitmap image=BitmapFactory.decodeFileDescriptor(file.getFileDescriptor(),null,opts);
            if(image==null||w<1||h<1)return image;
            // "false" means coordinates in getWallpaperFile(), not in the original photo.
            List<Rect> crops;
            try{
                crops=wm.getBitmapCrops(Collections.singletonList(new Point(w,h)),which,false);
            }catch(RuntimeException|LinkageError unavailable){
                // Products without multi-crop can still refract the decoded image.
                return image;
            }
            if(crops.isEmpty())return image;
            Rect r=new Rect(crops.get(0));
            if(!r.intersect(0,0,srcW,srcH))return image;
            int width=Math.min(r.width(),Math.round(r.height()*((float)w/h)));
            if(c.getResources().getConfiguration().getLayoutDirection()==View.LAYOUT_DIRECTION_RTL)
                r.left=r.right-width;
            else r.right=r.left+width;
            float sx=image.getWidth()/(float)srcW,sy=image.getHeight()/(float)srcH;
            visible.set(Math.round(r.left*sx),Math.round(r.top*sy),
                        Math.round(r.right*sx),Math.round(r.bottom*sy));
            return image;
        }
    }
    private void reload(){
        Context c=user;
        if(c==null)return;
        editor.reset();
        final int request=++revision;
        design=null;face=null;
        View root=host.getRootView();
        int sw=root.getWidth(),sh=root.getHeight();
        if(sw==0||sh==0){
            android.util.DisplayMetrics dm=host.getResources().getDisplayMetrics();
            sw=dm.widthPixels;sh=dm.heightPixels;
        }
        final int w=sw,h=sh;
        host.requestLayout();
        host.invalidate();
        READER.execute(()->{
            try{
                if(request!=revision)return;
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
                boolean allow=Settings.Secure.getInt(r,ClockPlacement.ENABLED,1)!=0;
                boolean lens=d.effect==2&&enabled;
                if(request!=revision)return;
                Rect crop=new Rect();
                Bitmap image=(lens||d.effect==3)?readWallpaper(c,w,h,crop):null;
                if((lens||d.effect==3)&&image==null)return;
                boolean use24=DateFormat.is24HourFormat(c);
                // Only assets are accessed. No application code is loaded into SystemUI.
                Context resources=c.createPackageContext("org.vos.studio",0);
                main.post(()->{
                    if(request!=revision||c!=user)return;
                    try{
                        face=new ClockFace(resources);
                        design=d;glass=lens;twentyFour=use24;
                        original=raw;selectedFace=selected;editEnabled=allow;
                        face.wallpaperCrop(crop);
                        face.configure(d,image,enabled);
                        face.setRefraction(strength);
                        minute=-1;tick();wake();host.requestLayout();
                    }catch(RuntimeException failure){fallback(failure);}
                });
            }catch(Exception|LinkageError failure){
                Log.w(TAG,"Using the standard system clock",failure);
            }
        });
    }
    private void fallback(Throwable error){
        editor.reset();design=null;face=null;host.requestLayout();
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
        dozing=value;host.requestLayout();
        if(value){editor.reset();started=0;host.invalidate();}
        else{tick();wake();}
    }
    /** Expand the actual large clock host before layout. Never infer its geometry
     * from a damage rect. Keep native dimensions in doze, landscape and split shade. */
    public boolean measure(int widthSpec,int heightSpec){
        if(dozing||face==null||design==null||!host.isAttachedToWindow())return false;
        View root=host.getRootView();
        int w=root.getWidth(),h=root.getHeight();
        if(w<=0||h<=0||w>h)return false;
        screenW=View.resolveSize(w,widthSpec);
        screenH=View.resolveSize(Math.round(h*.72f),heightSpec);
        return screenW>=w*.75f&&screenH>=h*.28f;
    }
    public int width(){return screenW;}
    public int height(){return screenH;}
    public boolean draw(Canvas canvas){
        if(dozing||face==null||design==null||!host.isAttachedToWindow())return false;
        int w=host.getWidth(),h=host.getHeight();
        View root=host.getRootView();
        int sw=root.getWidth(),sh=root.getHeight();
        if(sw<=0||sh<=0||sw>sh||w<sw*.75f||h<sh*.28f){editor.reset();return false;}
        int save=canvas.save();
        try{
            host.getLocationInWindow(location);
            lastX=location[0];lastY=location[1];
            LockLayout.viewport(viewport,sw,sh,lastX,lastY,w,h);
            editor.frame(design,viewport,LockLayout.usable(sw,sh),box);
            if(box.isEmpty())return false;
            int width=box.width(),height=box.height();
            face.anchorToSurface(location[0]+box.left,location[1]+box.top,sw,sh);
            face.layout(0,0,width,height);
            float progress=started==0?1:Math.min(1,(SystemClock.uptimeMillis()-started)/640f);
            face.setWake(progress);
            int content=canvas.save();
            canvas.translate(box.left,box.top);
            face.draw(canvas);
            canvas.restoreToCount(content);
            editor.draw(canvas);
            if(progress<1)host.postInvalidateOnAnimation();
            return true;
        }catch(RuntimeException|LinkageError failure){
            fallback(failure);
            return false;
        }finally{canvas.restoreToCount(save);}
    }
}
