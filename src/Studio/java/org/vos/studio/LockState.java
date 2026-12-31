package org.vos.studio;

import android.content.*;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;
import org.json.JSONArray;
import org.json.JSONObject;
import org.vos.glass.ClockDesign;

/** Keep the Android DEFAULT clock selected. No wallpaper access or separate time surface. */
final class LockState {
    private LockState(){}
    static final String DESIGN="vos_lock_design", FACE="lock_screen_custom_clock_face";
    static final String SIZE="lockscreen_use_double_line_clock";
    private static final String ENGINE="SystemUI";
    static boolean extended(Context c){
        try{
            ApplicationInfo info=c.getPackageManager().getApplicationInfo("com.android.systemui",PackageManager.GET_META_DATA);
            if(info.metaData!=null&&info.metaData.getInt("org.vos.systemui.CLOCK_API",0)==1)return true;
            // Pinned incremental builds keep the production binary manifest intact.
            try(java.io.InputStream in=c.getPackageManager().getResourcesForApplication(info)
                        .getAssets().open("vos/keyguard-clock-api")){
                return in.read()=='1'&&in.read()==-1;
            }catch(java.io.IOException missing){return false;}
        }catch(PackageManager.NameNotFoundException|SecurityException ignored){return false;}
    }
    private static String get(Context c,String key){
        return Settings.Secure.getString(c.getContentResolver(),key);
    }
    private static void set(Context c,String key,String value){
        if(!Settings.Secure.putString(c.getContentResolver(),key,value))throw new SecurityException(key);
    }
    private static JSONObject config(Context c){
        try{
            String saved=get(c,DESIGN);
            if(saved!=null){
                JSONObject data=new JSONObject(saved);
                if(ENGINE.equals(data.optString("engine")))return data;
            }
        }catch(Exception e){Log.w("vOS","Invalid clock configuration",e);}
        return null;
    }
    static ClockDesign current(Context c){
        try{
            JSONObject data=config(c);
            if(data!=null)return ClockDesign.decode(data.getString("dial"));
        }catch(Exception e){Log.w("vOS","Invalid clock design",e);}
        return null;
    }
    static int refraction(Context c){
        JSONObject data=config(c);
        return data==null?VtsTheme.DEFAULT_REFRACTION:data.optInt("refraction",VtsTheme.DEFAULT_REFRACTION);
    }
    // The COLRv1 font provides variable highlights near the two ROND endpoints.
    static int roundAxis(int rounded,boolean glass,int strength){
        int shift=glass?Math.min(8,Math.max(1,Math.round(strength*.07f)+1)):0;
        return rounded==0?shift:100-shift;
    }
    private static JSONObject finish(JSONObject plain,int strength,boolean glass)throws Exception{
        JSONObject face=new JSONObject(plain.toString());
        JSONArray axes=face.getJSONArray("axes");
        for(int i=0;i<axes.length();i++){
            JSONObject axis=axes.getJSONObject(i);
            if("ROND".equals(axis.getString("key")))
                axis.put("value",roundAxis(axis.getInt("value"),glass,strength));
        }
        face.getJSONObject("metadata").put("vosSystemClock",true)
                .put("appliedTimestamp",System.currentTimeMillis());
        return face;
    }
    static void choose(Context c,ClockDesign design,JSONObject nativeFace,int size,int strength)throws Exception{
        boolean advanced=extended(c)&&design!=null;
        boolean glass=design!=null&&design.effect==2&&FirstBoot.read(c,"vos_glass_enabled",1)!=0;
        JSONObject data=design==null?null:new JSONObject().put("engine",ENGINE)
                .put("dial",design.encode()).put("native",nativeFace)
                .put("size",size).put("refraction",strength);
        FirstBoot.put(c,"vos_lock_size",size);
        FirstBoot.put(c,SIZE,advanced?1:size);
        if(Build.VERSION.SDK_INT>=36)set(c,FACE,finish(nativeFace,strength,glass).toString());
        set(c,DESIGN,data==null?null:data.toString());
    }
    static void refreshGlass(Context c,boolean enabled){
        try{
            JSONObject data=config(c);
            String raw=get(c,FACE);
            if(data==null||raw==null)return;
            JSONObject current=new JSONObject(raw);
            JSONObject meta=current.optJSONObject("metadata");
            if(meta==null||!meta.optBoolean("vosSystemClock")||!"DEFAULT".equals(current.optString("clockId")))return;
            ClockDesign d=ClockDesign.decode(data.getString("dial"));
            if(d.effect==2)set(c,FACE,finish(data.getJSONObject("native"),refraction(c),enabled).toString());
        }catch(Exception e){Log.w("vOS","Updating clock material",e);}
    }

    /** One-time upgrade from the older live wallpaper. Only repair our own marker. */
    static void migrate(Context c){
        try{
            String raw=get(c,FACE);
            if(raw==null)return;
            JSONObject face=new JSONObject(raw);
            JSONObject mark=face.optJSONObject("metadata");
            if(mark==null||!mark.optBoolean("vosWallpaper")||face.optInt("seedColor")!=0x00ffffff)return;
            JSONObject old;
            try{old=new JSONObject(get(c,DESIGN));}catch(Exception absent){old=new JSONObject();}
            JSONObject saved=old.optJSONObject("native");
            if(saved==null||saved.optInt("seedColor")>>>24==0){
                mark.remove("vosWallpaper");face.put("seedColor",-1);saved=face;
            }
            set(c,FACE,saved.toString());
            FirstBoot.put(c,SIZE,old.optInt("size",1)==0?0:1);
            if(!ENGINE.equals(old.optString("engine")))set(c,DESIGN,null);
        }catch(Exception failure){Log.w("vOS","Restoring original clock",failure);}
    }
    public static final class Recovery extends BroadcastReceiver {
        @Override public void onReceive(Context c,Intent intent){migrate(c);}
    }
}
