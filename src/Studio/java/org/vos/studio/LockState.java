package org.vos.studio;

import android.app.WallpaperInfo;
import android.app.WallpaperManager;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;
import org.json.JSONObject;
import org.vos.glass.ClockDesign;
import java.io.InputStream;

/** Controls only the public wallpaper surface behind keyguard. Android owns the clock
 * region, date, notifications, biometric prompts and unlock gesture throughout. */
final class LockState {
    private LockState(){}
    static final String DESIGN="vos_lock_design", FACE="lock_screen_custom_clock_face";
    static final String SIZE="lockscreen_use_double_line_clock";
    private static final String MARK="vosWallpaper";
    private static final int LOCK=WallpaperManager.FLAG_LOCK;

    static String get(Context c,String key){
        return Settings.Secure.getString(c.getContentResolver(),key);
    }
    private static void set(Context c,String key,String value){
        if(!Settings.Secure.putString(c.getContentResolver(),key,value))throw new SecurityException(key);
    }
    static boolean selected(Context c){
        if(Build.VERSION.SDK_INT<34)return false;
        WallpaperManager wm=c.getSystemService(WallpaperManager.class);
        WallpaperInfo info=wm.getWallpaperInfo(LOCK);
        return info!=null&&wm.getWallpaperId(LOCK)>0&&info.getComponent().equals(new ComponentName(c,LockWallpaper.class));
    }
    static ClockDesign current(Context c){
        try{
            String recipe=get(c,DESIGN);
            if(recipe!=null&&selected(c))return ClockDesign.decode(new JSONObject(recipe).getString("dial"));
        }catch(Exception e){Log.w("vOS","Unavailable lock wallpaper",e);}
        return null;
    }
    static int refraction(Context c){
        try{
            String saved=get(c,DESIGN);
            if(saved!=null)return new JSONObject(saved).optInt("refraction",VtsTheme.DEFAULT_REFRACTION);
        }catch(Exception e){Log.w("vOS","Unavailable refraction",e);}
        return VtsTheme.DEFAULT_REFRACTION;
    }
    static void requireSupport(Context c){
        WallpaperManager wm=c.getSystemService(WallpaperManager.class);
        if(Build.VERSION.SDK_INT<37||!wm.isWallpaperSupported()||!wm.isSetWallpaperAllowed()||
                c.checkSelfPermission("android.permission.SET_WALLPAPER_COMPONENT")!=PackageManager.PERMISSION_GRANTED||
                c.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS")!=PackageManager.PERMISSION_GRANTED)
            throw new SecurityException("Lock wallpaper unavailable");
    }
    static void choose(Context c,int wall,ClockDesign design,JSONObject nativeFace,int size,int refraction)throws Exception{
        WallpaperManager wm=c.getSystemService(WallpaperManager.class);
        if(design==null){
            // Do not touch a third-party background when editing the stock clock.
            if(selected(c)){
                try(InputStream f=c.getResources().openRawResource(FirstBoot.WALL[wall])){
                    wm.setStream(f,null,true,LOCK);
                }
            }
            set(c,DESIGN,null);
            nativeClock(c,nativeFace,size);
            return;
        }
        requireSupport(c);
        String previous=get(c,DESIGN);
        JSONObject request=new JSONObject().put("dial",design.encode()).put("wall",wall)
                .put("native",nativeFace).put("size",size).put("refraction",refraction);
        FirstBoot.put(c,"vos_lock_size",size);
        set(c,DESIGN,request.toString());
        try{
            if(!selected(c)){
                if(!wm.setWallpaperComponentWithFlags(new ComponentName(c,LockWallpaper.class),LOCK))
                    throw new IllegalStateException("Wallpaper rejected");
                if(!selected(c))throw new IllegalStateException("Lock wallpaper not selected");
            }
        }catch(Exception|LinkageError failure){
            set(c,DESIGN,previous);
            if(!selected(c))nativeClock(c,nativeFace,size);
            throw new IllegalStateException("Cannot set lock wallpaper",failure);
        }
    }

    private static void nativeClock(Context c,JSONObject face,int size){
        FirstBoot.put(c,SIZE,size);
        if(Build.VERSION.SDK_INT>=36)set(c,FACE,face.toString());
    }
    private static boolean ours(String raw){
        if(raw==null)return false;
        try{
            JSONObject face=new JSONObject(raw);
            return face.getInt("seedColor")==0x00ffffff&&
                    face.getJSONObject("metadata").optBoolean(MARK,false);
        }catch(Exception ignored){return false;}
    }
    // Never make the native glyphs transparent before the first frame is posted.
    static void posted(Context c,String recipe)throws Exception{
        if(!recipe.equals(get(c,DESIGN))||!selected(c))return;
        if(FirstBoot.read(c,SIZE,1)!=1)FirstBoot.put(c,SIZE,1);
        String before=get(c,FACE);
        if(ours(before))return;
        JSONObject transparent=new JSONObject(recipe).getJSONObject("native");
        transparent.put("seedColor",0x00ffffff);
        transparent.getJSONObject("metadata").put(MARK,true);
        set(c,FACE,transparent.toString());
    }
    static void restore(Context c){
        try{
            if(!ours(get(c,FACE)))return;
            String saved=get(c,DESIGN);
            if(saved==null){set(c,FACE,null);return;}
            JSONObject data=new JSONObject(saved);
            nativeClock(c,data.getJSONObject("native"),data.getInt("size"));
        }catch(Exception e){Log.w("vOS","Restoring system clock",e);}
    }

    static void restoreIfUnselected(Context c){
        try{
            if(ours(get(c,FACE))&&!selected(c))restore(c);
        }catch(RuntimeException e){Log.w("vOS","Checking lock wallpaper",e);}
    }

    public static final class Recovery extends BroadcastReceiver {
        @Override public void onReceive(Context c,Intent intent){restoreIfUnselected(c);}
    }
}
