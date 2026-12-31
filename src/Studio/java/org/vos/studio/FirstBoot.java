package org.vos.studio;

import android.app.*;
import org.vos.glass.ClockDesign;
import android.content.*;
import android.graphics.Color;
import android.provider.Settings;
import android.util.Log;
import org.json.JSONObject;
import org.json.JSONArray;
import java.io.InputStream;

public class FirstBoot extends BroadcastReceiver {
    static final int[] WALL={R.drawable.wall0,R.drawable.wall1,R.drawable.wall2,R.drawable.wall3,R.drawable.wall4,R.drawable.wall5,R.drawable.wall6,R.drawable.wall7,R.drawable.wall8,R.drawable.wall9,R.drawable.wall10,R.drawable.wall11};
    static final String[] NAMES={"Лазурь","Персик","Мята","Ирис","Графит","Сияние","Мозаика","Точки","Неон","Бумага","Аркада","Шёлк"};
    static final String[] COLORS={"3979FF","FA6856","009D86","8861FC","737F91","397CFF","B19AFF","E53D38","3DF4ED","C58D54","9CF54A","F291AD"};
    static final String THEME="theme_customization_overlay_packages";
    static int read(Context c,String key,int fallback){
        try{return Settings.Secure.getInt(c.getContentResolver(),key,fallback);}
        catch(Exception e){return fallback;}
    }
    static int style(Context c){return Math.max(0,Math.min(WALL.length-1,read(c,"vos_style",0)));}
    static String accent(Context c,int i){
        String fallback="#"+COLORS[i];
        try{
            String rgb=Settings.Secure.getString(c.getContentResolver(),"vos_accent");
            return rgb!=null&&rgb.matches("#[a-fA-F0-9]{6}")?rgb:fallback;
        }catch(SecurityException ignored){return fallback;}
    }
    static void put(Context c,String key,int n){
        if(!Settings.Secure.putInt(c.getContentResolver(),key,n))throw new SecurityException(key);
    }
    static void apply(Context c,int i,int amount,int columns,int clock,int weight,boolean wallpaper,boolean lock)throws Exception{
        apply(c,i,amount,columns,clock,weight,wallpaper,lock,"#"+COLORS[i],true,true,false,0,ClockDesign.defaults(0),LockLayout.defaults(),VtsTheme.DEFAULT_REFRACTION);
    }
    static void apply(Context c,int i,int amount,int columns,int clock,int weight,boolean wallpaper,
                      boolean lock,String accent,boolean themedIcons,boolean glassEnabled,boolean frosted,int mode,ClockDesign dial,ClockDesign lockDial,int refraction)throws Exception{
        if(!accent.matches("#[a-fA-F0-9]{6}"))throw new IllegalArgumentException("accent");
        String rgb=accent.substring(1).toUpperCase(java.util.Locale.ROOT);
        if(c.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS")!=0)
            throw new SecurityException("WRITE_SECURE_SETTINGS");
        WallpaperManager wm=c.getSystemService(WallpaperManager.class);
        if(lock&&lockDial!=null)LockState.requireSupport(c);
        boolean staticLock=lock&&lockDial==null;
        if((wallpaper||staticLock) && wm.isWallpaperSupported() && wm.isSetWallpaperAllowed()){
            int which=(wallpaper?WallpaperManager.FLAG_SYSTEM:0)|(staticLock?WallpaperManager.FLAG_LOCK:0);
            try(InputStream f=c.getResources().openRawResource(WALL[i])){
                wm.setStream(f,null,true,which);
            }
        }
        ContentResolver r=c.getContentResolver();
        String raw=Settings.Secure.getString(r,THEME);
        JSONObject j;
        try{j=new JSONObject(raw);}catch(Exception e){j=new JSONObject();}
        String p="android.theme.customization.";
        j.put(p+"system_palette",rgb).put(p+"accent_color",rgb)
            .put(p+"theme_style",mode==2||i==4&&rgb.equals(COLORS[4])?"MONOCHROMATIC":mode==1?"EXPRESSIVE":mode==4?"TONAL_SPOT":mode==6?"FRUIT_SALAD":"VIBRANT")
            .put(p+"color_source","preset").put("_applied_timestamp",System.currentTimeMillis());
        j.remove(p+"color_index"); j.remove(p+"color_both");
        if(!Settings.Secure.putString(r,THEME,j.toString()))throw new SecurityException(THEME);
        if(!Settings.Secure.putString(r,"vos_accent","#"+rgb))throw new SecurityException("vos_accent");
        put(c,"vos_themed_icons",themedIcons?1:0);
        put(c,"vos_glass_enabled",glassEnabled?1:0);
        put(c,"vos_appearance",mode);
        put(c,"vos_frosted",frosted?1:0);
        put(c,"vos_glass",amount);put(c,"vos_columns",columns);
        if(lock)applyClock(c,i,accent,clock,weight,dial,lockDial,refraction);
        else applyHome(c,dial);
        put(c,"vos_style",i);
        c.getSharedPreferences("studio",0).edit().putBoolean("installed",true).commit();
    }
    static void applyHome(Context c,ClockDesign dial){
        if(!Settings.Secure.putString(c.getContentResolver(),"vos_dial",dial.encode()))throw new SecurityException("vos_dial");
    }
    static void applyClock(Context c,int i,String accent,int clock,int weight,ClockDesign dial,ClockDesign lockDial,int refraction)throws Exception{
        String rgb=accent.substring(1).toUpperCase(java.util.Locale.ROOT);
        if(lockDial!=null)LockState.requireSupport(c);
        {
            int[] colors={0xffe6f4ff,0xffffeadb,0xffdbffed,0xfff4e3ff,0xfff2f4fb,0xffe6f9ff,0xffffe2bf,0xffeeeeee,0xff99fff4,0xffffdfbc,0xffccff8b,0xffffc3d6};
            if(!rgb.equals(COLORS[i])){
                int color=Color.parseColor(accent);
                colors[i]=Color.rgb(204+Color.red(color)/5,204+Color.green(color)/5,204+Color.blue(color)/5);
            }
            JSONArray axes=new JSONArray();
            axes.put(new JSONObject().put("key","wght").put("value",weight));
            axes.put(new JSONObject().put("key","wdth").put("value",Math.min(clock==0?120:151,dial.lockWidth)));
            axes.put(new JSONObject().put("key","ROND").put("value",dial.rounded*100));
            axes.put(new JSONObject().put("key","slnt").put("value",-10*dial.italic));
            JSONObject face=new JSONObject().put("clockId","DEFAULT").put("seedColor",dial.lockColor==-1?colors[i]:dial.lockColor).put("axes",axes)
                .put("metadata",new JSONObject().put("appliedTimestamp",System.currentTimeMillis()));
            LockState.choose(c,i,lockDial,face,clock,refraction);
        }
        applyHome(c,dial);
        put(c,"vos_clock_weight",weight);
    }
    @Override public void onReceive(Context c,Intent intent){
        if(!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())||c.getSharedPreferences("studio",0).getBoolean("installed",false))return;
        PendingResult result=goAsync();
        new Thread(()->{
            try{
                WallpaperManager w=c.getSystemService(WallpaperManager.class);
                if(w.getWallpaperId(WallpaperManager.FLAG_SYSTEM)<=0 &&
                   w.getWallpaperId(WallpaperManager.FLAG_LOCK)<=0 &&
                   Settings.Secure.getString(c.getContentResolver(),THEME)==null)
                    apply(c,org.vos.glass.Looks.wallpaper(0),75,4,1,400,true,true);
                else c.getSharedPreferences("studio",0).edit().putBoolean("installed",true).commit();
            }catch(Exception e){Log.e("vOS","Initial theme",e);}
            finally{result.finish();}
        }).start();
    }
}
