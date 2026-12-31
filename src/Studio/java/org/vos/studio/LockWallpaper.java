package org.vos.studio;

import android.app.WallpaperColors;
import android.app.WallpaperManager;
import android.content.*;
import android.database.ContentObserver;
import android.graphics.*;
import android.os.*;
import android.provider.Settings;
import android.service.wallpaper.WallpaperService;
import android.util.Log;
import android.view.SurfaceHolder;
import org.json.JSONObject;
import org.vos.glass.ClockDesign;
import org.vos.glass.ClockFace;

/** Lock-only wallpaper. No window above keyguard, input hooks or unlock privileges. */
public final class LockWallpaper extends WallpaperService {
    @Override public Engine onCreateEngine(){return new GlassEngine();}

    private final class GlassEngine extends Engine {
        final Handler main=new Handler(Looper.getMainLooper());
        final ClockFace face=new ClockFace(LockWallpaper.this);
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        final RectF target=new RectF();
        final Runnable update=this::render;
        final ContentObserver changes=new ContentObserver(main){
            @Override public void onChange(boolean self){
                if(isVisible())schedule(20);
            }
        };
        final BroadcastReceiver time=new BroadcastReceiver(){
            @Override public void onReceive(Context c,Intent i){if(isVisible())schedule(0);}
        };
        Bitmap art;
        WallpaperColors colors;
        ClockDesign design;
        int style=-1;
        String config;
        boolean ready,disposed,notified,animating;
        long wakeStart;
        final RectF available=new RectF();
        String postedRecipe;
        @Override public Bundle onCommand(String action,int x,int y,int z,Bundle extras,boolean reply){
            if("android.wallpaper.lockscreen_layout_changed".equals(action)&&extras!=null){
                float top=extras.getFloat("wallpaperFocalAreaTop");
                float bottom=extras.getFloat("wallpaperFocalAreaBottom");
                float left=extras.getFloat("wallpaperFocalAreaLeft");
                float right=extras.getFloat("wallpaperFocalAreaRight");
                if(top!=available.top||bottom!=available.bottom||left!=available.left||right!=available.right){
                    available.set(left,top,right,bottom);
                    if(isVisible())schedule(0);
                }
            }
            return super.onCommand(action,x,y,z,extras,reply);
        }
        @Override public void onCreate(SurfaceHolder holder){
            super.onCreate(holder);
            setTouchEventsEnabled(false);
            setOffsetNotificationsEnabled(false);
            for(String key:new String[]{LockState.DESIGN,"vos_glass_enabled","vos_style"}){
                getContentResolver().registerContentObserver(Settings.Secure.getUriFor(key),false,changes);
            }
            IntentFilter f=new IntentFilter(Intent.ACTION_TIME_CHANGED);
            f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            f.addAction(Intent.ACTION_DATE_CHANGED);
            registerReceiver(time,f,Context.RECEIVER_NOT_EXPORTED);
        }
        private void schedule(long ms){
            main.removeCallbacks(update);
            if(!disposed)main.postDelayed(update,ms);
        }
        @Override public void onVisibilityChanged(boolean visible){
            if(visible){
                wakeStart=android.animation.ValueAnimator.areAnimatorsEnabled()?SystemClock.uptimeMillis():0;
                schedule(0);
            }else{
                main.removeCallbacks(update);
                wakeStart=0;
            }
        }
        @Override public void onSurfaceCreated(SurfaceHolder holder){
            super.onSurfaceCreated(holder);ready=true;
        }
        @Override public void onSurfaceChanged(SurfaceHolder holder,int format,int width,int height){
            super.onSurfaceChanged(holder,format,width,height);
            available.setEmpty();render();
        }
        @Override public void onSurfaceRedrawNeeded(SurfaceHolder holder){render();}
        @Override public void onSurfaceDestroyed(SurfaceHolder holder){
            ready=false;main.removeCallbacks(update);super.onSurfaceDestroyed(holder);
        }
        @Override public void onWallpaperFlagsChanged(int which){schedule(0);}
        @Override public WallpaperColors onComputeColors(){return colors;}
        private void reload(String recipe)throws Exception{
            if(art!=null&&java.util.Objects.equals(recipe,config))return;
            JSONObject spec=recipe==null?null:new JSONObject(recipe);
            int next=spec==null?FirstBoot.style(LockWallpaper.this):spec.getInt("wall");
            if(next<0||next>=FirstBoot.WALL.length)throw new IllegalArgumentException("wall");
            design=spec==null?null:ClockDesign.decode(spec.getString("dial"));
            if(spec!=null)face.setRefraction(spec.optInt("refraction",VtsTheme.DEFAULT_REFRACTION));
            if(style!=next){
                BitmapFactory.Options opts=new BitmapFactory.Options();
                opts.inScaled=false;
                Bitmap image=BitmapFactory.decodeResource(getResources(),FirstBoot.WALL[next],opts);
                if(image==null)throw new IllegalStateException("Wallpaper unavailable");
                art=image;style=next;colors=WallpaperColors.fromBitmap(art);notifyColorsChanged();
            }
            config=recipe;
        }
        private void paint(Canvas canvas,boolean clock){
            int w=canvas.getWidth(),h=canvas.getHeight();
            float z=Math.max(w/(float)art.getWidth(),h/(float)art.getHeight());
            float x=(w-z*art.getWidth())/2,y=(h-z*art.getHeight())/2;
            target.set(x,y,w-x,h-y);
            canvas.drawBitmap(art,null,target,paint);
            if(!clock)return;
            Rect box=LockLayout.bounds(design,w,h);
            LockLayout.avoidCards(box,w,h,getResources().getDisplayMetrics().density,available);
            boolean glass=FirstBoot.read(LockWallpaper.this,"vos_glass_enabled",1)!=0;
            float progress=wakeStart==0?1:Math.min(1,(SystemClock.uptimeMillis()-wakeStart)/640f);
            animating=progress<1&&glass&&design.effect==2&&design.family<5&&canvas.isHardwareAccelerated();
            face.setWake(animating?progress:1);
            face.configure(design,glass?art:null,glass);
            face.tick();
            face.anchorToSurface(box.left,box.top,w,h);
            face.layout(0,0,box.width(),box.height());
            int save=canvas.save();
            canvas.translate(box.left,box.top);
            face.draw(canvas);
            canvas.restoreToCount(save);
        }
        private void render(){
            SurfaceHolder holder=getSurfaceHolder();
            if(disposed||!ready||!holder.getSurface().isValid())return;
            try{
                reload(LockState.get(LockWallpaper.this,LockState.DESIGN));
                boolean lock=!isPreview()&&getWallpaperFlags()==WallpaperManager.FLAG_LOCK;
                boolean clock=lock&&design!=null;
                Canvas canvas;
                try{canvas=holder.lockHardwareCanvas();}
                catch(IllegalStateException unavailable){canvas=holder.lockCanvas();}
                if(canvas==null){if(isVisible())schedule(250);return;}
                try{paint(canvas,clock);}
                finally{holder.unlockCanvasAndPost(canvas);}
                if(clock){
                    if(!config.equals(postedRecipe)){
                        LockState.posted(LockWallpaper.this,config);
                        postedRecipe=config;
                    }
                    if(!notified){
                        Log.i("vOSLock","Posted lock clock, hardware canvas = "+canvas.isHardwareAccelerated());
                        notified=true;
                    }
                }else if(!isPreview()){
                    postedRecipe=null;
                    LockState.restore(LockWallpaper.this);
                }
                if(isVisible()&&clock)schedule(animating?32:60020-System.currentTimeMillis()%60000);
            }catch(Exception|LinkageError failure){
                postedRecipe=null;
                Log.w("vOSLock","Using Android clock",failure);
                if(!isPreview())LockState.restore(LockWallpaper.this);
            }
        }
        @Override public void onDestroy(){
            disposed=true;
            main.removeCallbacks(update);
            getContentResolver().unregisterContentObserver(changes);
            unregisterReceiver(time);
            if(!isPreview())LockState.restoreIfUnselected(LockWallpaper.this);
            art=null;
            super.onDestroy();
        }
    }
}
