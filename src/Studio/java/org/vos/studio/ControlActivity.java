package org.vos.studio;

import android.app.*;
import android.animation.ValueAnimator;
import android.window.OnBackInvokedDispatcher;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.hardware.camera2.*;
import android.media.*;
import android.net.*;
import android.net.wifi.*;
import android.bluetooth.*;
import android.os.*;
import android.provider.*;
import android.view.*;
import android.widget.*;
import android.telephony.TelephonyManager;
import android.content.res.Configuration;

public class ControlActivity extends GlassActivity {
    AudioManager audio;
    CameraManager camera;
    String torchId;
    boolean torch;
    static final int ACTIVE=0xfffcfcff;
    Tile wifi,cellular;
    ImageView bt,flash,rotate,airplane,battery,dnd,cast,auto,night;
    ImageView pause;
    Slider brightness,volume;
    float startY,startX,displacement;
    boolean dragging,closing;
    VelocityTracker tracker;
    ValueAnimator entrance;
    final ControlSpring sheet=new ControlSpring(22,.83,(x,v,done)->{
        displacement=x;
        float progress=Math.min(1,Math.max(0,x));
        scroll.setTranslationY(-dp(220)*x);
        scroll.setScaleX(1-.065f*progress);scroll.setScaleY(1-.065f*progress);
        scroll.setAlpha(1-progress*progress);
        back.setScaleX(1+.045f*progress);back.setScaleY(1+.045f*progress);
        light.moved();
        if(closing&&(done||x>=.999f)&&!isFinishing())finish();
    });
    final CameraManager.TorchCallback callback=new CameraManager.TorchCallback(){
        @Override public void onTorchModeChanged(String id,boolean enabled){
            if(id.equals(torchId)){torch=enabled;if(flash!=null)highlight(flash,torch);}
        }
    };
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        audio=getSystemService(AudioManager.class);camera=getSystemService(CameraManager.class);
        LinearLayout header=row();
        LinearLayout titles=column();
        TextClock now=new TextClock(this);
        now.setFormat24Hour("HH:mm");now.setFormat12Hour("h:mm");now.setTextSize(34);
        now.setTextColor(white);now.setLetterSpacing(-.04f);
        now.setTypeface(Typeface.create(Typeface.DEFAULT,530,false));
        now.setIncludeFontPadding(false);titles.addView(now);
        TextClock date=new TextClock(this);date.setFormat24Hour("EEEE, d MMMM");date.setFormat12Hour("EEEE, d MMMM");
        date.setSingleLine(true);date.setIncludeFontPadding(false);
        date.setTextColor(soft);date.setTextSize(14);titles.addView(date);flex(header,titles,-2,0);
        ImageView cfg=icon(R.drawable.ic_control_gear,"Настройки",22,()->open(Settings.ACTION_SETTINGS));
        lens(cfg,22,0);header.addView(cfg,dp(44),dp(44));
        ImageView exit=icon(R.drawable.ic_close,"Закрыть",21,()->settle(true,0));
        lens(exit,22,0);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(44),dp(44));lp.leftMargin=dp(10);header.addView(exit,lp);
        add(page,header,-2,0);

        LinearLayout network=row();
        wifi=new Tile(R.drawable.ic_wifi,"Wi-Fi",()->open(Settings.Panel.ACTION_INTERNET_CONNECTIVITY));
        cellular=new Tile(R.drawable.ic_control_data,"Моб. данные",()->open(Settings.ACTION_NETWORK_OPERATOR_SETTINGS));
        wifi.setOnLongClickListener(v->{open(Settings.ACTION_WIFI_SETTINGS);return true;});
        flex(network,wifi,74,0);flex(network,cellular,74,12);add(page,network,-2,16);

        LinearLayout main=row();
        LinearLayout music=column();lens(music,25,0);music.setPadding(dp(13),dp(14),dp(13),dp(10));
        ImageView album=icon(R.drawable.ic_music,"Открыть музыку",25,()->launch(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN,Intent.CATEGORY_APP_MUSIC)));
        lens(album,15,0);music.addView(album,dp(44),dp(44));
        TextView info=txt("Медиа",18,560,white);info.setPadding(dp(4),0,0,0);add(music,info,-2,11);
        LinearLayout buttons=row();
        flex(buttons,icon(R.drawable.ic_prev,"Назад",20,()->key(KeyEvent.KEYCODE_MEDIA_PREVIOUS)),47,0);
        pause=icon(R.drawable.ic_play,"Воспроизвести или поставить на паузу",25,()->key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        flex(buttons,pause,47,1);flex(buttons,icon(R.drawable.ic_next,"Вперёд",20,()->key(KeyEvent.KEYCODE_MEDIA_NEXT)),47,1);
        add(music,buttons,-2,6);
        flex(main,music,160,0);
        LinearLayout sliders=row();
        flex(sliders,brightness=new Slider(true),160,0);flex(sliders,volume=new Slider(false),160,12);
        flex(main,sliders,160,12);add(page,main,-2,12);

        LinearLayout devices=row();lens(devices,25,0);
        devices.setPadding(dp(17),0,dp(17),0);
        TextView connected=txt("Центр устройств",16,600,white);connected.setSingleLine(true);
        connected.setAutoSizeTextTypeUniformWithConfiguration(11,15,1,2);
        flex(devices,connected,36,0);
        for(int id:new int[]{R.drawable.ic_control_headphones,R.drawable.ic_control_devices}){
            ImageView symbol=new ImageView(this);symbol.setImageResource(id);lens(symbol,16,0);symbol.setPadding(dp(7),dp(7),dp(7),dp(7));
            LinearLayout.LayoutParams mini=new LinearLayout.LayoutParams(dp(31),dp(31));
            mini.leftMargin=dp(10);devices.addView(symbol,mini);
        }
        // In LineageOS the Bluetooth action targets ConnectedDeviceDashboardActivity.
        action(devices,()->open(Settings.ACTION_BLUETOOTH_SETTINGS));
        add(page,devices,64,12);

        LinearLayout first=row(),second=row(),third=row(),fourth=row(),r=first;
        bt=quick(r,R.drawable.ic_bt,"Bluetooth",()->open(Settings.ACTION_BLUETOOTH_SETTINGS));
        airplane=quick(r,R.drawable.ic_air,"В самолёте",()->open(Settings.ACTION_AIRPLANE_MODE_SETTINGS));
        flash=quick(r,R.drawable.ic_flash,"Фонарик",this::light);
        rotate=quick(r,R.drawable.ic_rotate,"Автоповорот",()->writeSetting(Settings.System.ACCELEROMETER_ROTATION,1-readSetting(Settings.System.ACCELEROMETER_ROTATION,0)));
        add(page,r,-2,13);r=second;
        quick(r,R.drawable.ic_camera,"Камера",()->launch(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)));
        quick(r,R.drawable.ic_clock,"Будильник",()->launch(new Intent(AlarmClock.ACTION_SHOW_ALARMS)));
        battery=quick(r,R.drawable.ic_battery,"Энергосбережение",()->open(Settings.ACTION_BATTERY_SAVER_SETTINGS));
        dnd=quick(r,R.drawable.ic_control_dnd,"Не беспокоить",()->open("android.settings.ZEN_MODE_SETTINGS"));
        add(page,r,-2,14);r=third;
        cast=quick(r,R.drawable.ic_control_cast,"Трансляция",()->open(Settings.ACTION_CAST_SETTINGS));
        auto=quick(r,R.drawable.ic_control_autosun,"Автояркость",()->writeSetting(Settings.System.SCREEN_BRIGHTNESS_MODE,1-readSetting(Settings.System.SCREEN_BRIGHTNESS_MODE,0)));
        night=quick(r,R.drawable.ic_moon,"Тёмная тема",()->open("android.settings.DARK_THEME_SETTINGS"));
        quick(r,R.drawable.ic_link,"Подключения",()->open(Settings.ACTION_WIRELESS_SETTINGS));
        add(page,r,-2,14);r=fourth;
        quick(r,R.drawable.ic_location,"Геолокация",()->open(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
        quick(r,R.drawable.ic_control_headphones,"Звук",()->open(Settings.ACTION_SOUND_SETTINGS));
        quick(r,R.drawable.ic_theme,"Темы vOS",()->launch(new Intent(this,StudioActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)));
        quick(r,R.drawable.ic_settings,"Настройки",()->open(Settings.ACTION_SETTINGS));
        add(page,r,-2,14);
        TextView end=pill("Темы",()->{launch(new Intent(this,StudioActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));finish();});
        LinearLayout.LayoutParams pillParams=new LinearLayout.LayoutParams(dp(80),dp(38));
        pillParams.topMargin=dp(20);pillParams.gravity=Gravity.CENTER_HORIZONTAL;page.addView(end,pillParams);
        for(LinearLayout row:new LinearLayout[]{page,network,main,sliders,first,second,third,fourth})
            row.setClipChildren(false);
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT,()->settle(true,0));
        enter(new View[][]{
            {header},{wifi,cellular},{music,brightness,volume},{devices},
            cells(first),cells(second),cells(third),cells(fourth),{end}
        });
    }
    View[] cells(LinearLayout row){
        View[] views=new View[row.getChildCount()];
        for(int i=0;i<views.length;i++)views[i]=row.getChildAt(i);
        return views;
    }
    void enter(View[][] groups){
        if(!ValueAnimator.areAnimatorsEnabled())return;
        // One clock sweeps through the rows. Each tile starts from rest and
        // settles independently; translation leaves the touch scale free.
        entrance=ValueAnimator.ofFloat(0,660);
        entrance.setDuration(660);entrance.setInterpolator(null);
        entrance.addUpdateListener(anim->{
            float ms=(float)anim.getAnimatedValue();
            boolean finish=ms>=660||!ValueAnimator.areAnimatorsEnabled();
            for(int i=0;i<groups.length;i++){
                for(int j=0;j<groups[i].length;j++){
                    View item=groups[i][j];
                    double t=Math.max(0,ms-i*22-j*10)*.001;
                    double offset=finish?0:Math.exp(-16*t)*(Math.cos(16*t)+Math.sin(16*t));
                    item.setTranslationY((float)(-dp(17+i*3)*offset));
                    item.setAlpha((float)Math.min(1,Math.max(0,1-offset)));
                }
            }
            light.moved();
        });
        entrance.start();
    }
    void open(String s){launch(new Intent(s));}
    void key(int code){
        for(int a:new int[]{KeyEvent.ACTION_DOWN,KeyEvent.ACTION_UP})audio.dispatchMediaKeyEvent(new KeyEvent(a,code));
        page.postDelayed(this::update,300);
    }
    ImageView icon(int id,String label,int size,Runnable click){
        ImageView t=new ImageView(this);t.setContentDescription(label);t.setImageResource(id);
        t.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int p=dp((44-size)*.5f);t.setPadding(p,p,p,p);
        action(t,click);return t;
    }
    class Tile extends LinearLayout {
        final ImageView glyph;
        final TextView label,subtitle;
        Tile(int id,String text,Runnable click){
            super(ControlActivity.this);
            setOrientation(HORIZONTAL);setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(13),0,dp(8),0);
            glyph=new ImageView(ControlActivity.this);glyph.setImageResource(id);
            addView(glyph,dp(27),dp(27));LinearLayout labels=column();
            label=txt(text,16,600,white);label.setSingleLine(true);
            label.setAutoSizeTextTypeUniformWithConfiguration(11,16,1,2);
            subtitle=txt("",12,420,soft);subtitle.setSingleLine(true);
            subtitle.setAutoSizeTextTypeUniformWithConfiguration(10,12,1,2);
            add(labels,label,22,0);add(labels,subtitle,17,1);
            flex(this,labels,-2,9);action(this,click);
        }
        void show(boolean enabled,String status){
            lens(this,25,enabled?ACTIVE:0);glyph.setColorFilter(enabled?accent:white);
            label.setTextColor(enabled?0xff152338:white);subtitle.setTextColor(enabled?0xff576478:soft);
            subtitle.setText(status);
        }
    }
    ImageView quick(LinearLayout line,int id,String name,Runnable click){
        LinearLayout cell=column();cell.setGravity(Gravity.CENTER);
        ImageView t=icon(id,name,26,click);t.setTooltipText(name);
        int side=clamp((getResources().getConfiguration().screenWidthDp-110)/4,50,68);
        int p=dp((side-28)*.5f);t.setPadding(p,p,p,p);lens(t,40,0);
        cell.addView(t,dp(side),dp(side));flex(line,cell,-2,0);return t;
    }
    void highlight(ImageView t,boolean on){
        boolean old=t.isSelected(),animate=ValueAnimator.areAnimatorsEnabled()&&t.isLaidOut()&&old!=on;
        t.setSelected(on);
        lens(t,40,on?ACTIVE:0);
        if(animate)((org.vos.glass.SoftGlass)t.getBackground()).animateSelection(old);
        int activeColor=(t==battery||t==auto)?0xffff9a19:(t==dnd||t==airplane)?0xffef4347:accent;
        t.setColorFilter(on?activeColor:white);
        t.setStateDescription(on?"Включено":"Выключено");
    }
    int readSetting(String name,int def){return Settings.System.getInt(getContentResolver(),name,def);}
    boolean writeSetting(String name,int value){
        try{
            if(Settings.System.putInt(getContentResolver(),name,value)){
                if(name.equals(Settings.System.ACCELEROMETER_ROTATION))highlight(rotate,value!=0);
                if(name.equals(Settings.System.SCREEN_BRIGHTNESS_MODE))highlight(auto,value!=0);
                return true;
            }
        }catch(SecurityException ignored){}
        if(!requested){requested=true;launch(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,Uri.parse("package:"+getPackageName())));}
        return false;
    }
    boolean requested;
    void light(){
        if(checkSelfPermission("android.permission.CAMERA")!=0){requestPermissions(new String[]{"android.permission.CAMERA"},12);return;}
        try{
            if(torchId==null)for(String id:camera.getCameraIdList()){
                CameraCharacteristics cs=camera.getCameraCharacteristics(id);
                if(Boolean.TRUE.equals(cs.get(CameraCharacteristics.FLASH_INFO_AVAILABLE))&&
                    Integer.valueOf(1).equals(cs.get(CameraCharacteristics.LENS_FACING))){torchId=id;break;}
            }
            if(torchId!=null){camera.setTorchMode(torchId,!torch);return;}
        }catch(Exception ignored){}
        toast("Фонарик недоступен");
    }
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] result){
        super.onRequestPermissionsResult(code,p,result);
        if(code==12&&result.length>0&&result[0]==0)light();
    }
    @Override protected void onResume(){
        super.onResume();requested=false;update();
        try{camera.registerTorchCallback(callback,new Handler(Looper.getMainLooper()));}catch(Exception ignored){}
    }
    @Override protected void onPause(){super.onPause();try{camera.unregisterTorchCallback(callback);}catch(Exception ignored){}}
    void update(){
        if(isDestroyed())return;
        try{
            WifiManager w=getApplicationContext().getSystemService(WifiManager.class);
            boolean on=w!=null&&w.isWifiEnabled();wifi.show(on,on?"Включено":"Выключено");
        }catch(Exception e){wifi.show(false,"Настроить");}
        try{
            TelephonyManager tm=getSystemService(TelephonyManager.class);
            if(tm==null||tm.getSimState()==TelephonyManager.SIM_STATE_ABSENT)cellular.show(false,"Нет SIM-карты");
            else{
                boolean on=tm.isDataEnabled()&&Settings.Global.getInt(getContentResolver(),Settings.Global.AIRPLANE_MODE_ON,0)==0;
                cellular.show(on,on?"Включены":"Выключены");
            }
        }catch(Exception e){cellular.show(false,"Настроить");}
        try{
            BluetoothAdapter a=getSystemService(BluetoothManager.class).getAdapter();
            highlight(bt,a!=null&&a.isEnabled());
        }catch(Exception e){bt.setStateDescription(null);}
        highlight(flash,torch);
        highlight(rotate,readSetting(Settings.System.ACCELEROMETER_ROTATION,0)>0);
        highlight(airplane,Settings.Global.getInt(getContentResolver(),Settings.Global.AIRPLANE_MODE_ON,0)>0);
        highlight(battery,getSystemService(PowerManager.class).isPowerSaveMode());
        highlight(auto,readSetting(Settings.System.SCREEN_BRIGHTNESS_MODE,0)!=0);
        highlight(night,(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES);
        int filter=getSystemService(NotificationManager.class).getCurrentInterruptionFilter();
        highlight(dnd,filter!=NotificationManager.INTERRUPTION_FILTER_UNKNOWN&&filter!=NotificationManager.INTERRUPTION_FILTER_ALL);
        MediaRouter router=getSystemService(MediaRouter.class);
        MediaRouter.RouteInfo route=router==null?null:router.getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_VIDEO);
        highlight(cast,route!=null&&route.getPlaybackType()==MediaRouter.RouteInfo.PLAYBACK_TYPE_REMOTE);
        pause.setImageResource(audio.isMusicActive()?R.drawable.ic_pause:R.drawable.ic_play);
        brightness.read();volume.read();
    }
    void settle(boolean dismiss,float speed){
        closing=dismiss;
        sheet.to(dismiss?1:0,Math.max(-5,Math.min(7,speed)));
    }
    void releaseTracker(){
        if(tracker!=null){tracker.recycle();tracker=null;}
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        if(closing)return true;
        int a=e.getActionMasked();
        if(a==MotionEvent.ACTION_DOWN){
            releaseTracker();dragging=false;
            startX=e.getRawX();startY=e.getRawY();
            float bottom=root.getHeight()-scroll.getPaddingBottom();
            if(startY>bottom-dp(115)&&!scroll.canScrollVertically(1)
                    &&!brightness.under(e)&&!volume.under(e)){
                tracker=VelocityTracker.obtain();
            }
        }
        if(tracker==null)return super.dispatchTouchEvent(e);
        tracker.addMovement(e);
        float dy=startY-e.getRawY(),dx=Math.abs(startX-e.getRawX());
        int slop=ViewConfiguration.get(this).getScaledTouchSlop();
        if(!dragging&&(e.getPointerCount()>1||dy<-slop||dx>Math.max(slop,dy))){
            releaseTracker();return super.dispatchTouchEvent(e);
        }
        if(!dragging&&a==MotionEvent.ACTION_MOVE&&dy>slop){
            dragging=true;
            MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);cancel.recycle();
            sheet.stop();
            startY+=displacement*dp(220);
        }
        if(dragging&&a==MotionEvent.ACTION_MOVE){
            float pull=Math.max(0,startY-e.getRawY()-slop)/dp(220);
            if(ValueAnimator.areAnimatorsEnabled())
                sheet.snap(pull<.68f?pull:.68f+.28f*(1-(float)Math.exp(-3.57f*(pull-.68f))));
        }
        boolean consumed=dragging;
        if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL||a==MotionEvent.ACTION_POINTER_DOWN){
            if(dragging){
                tracker.computeCurrentVelocity(1000);
                float speed=-tracker.getYVelocity()/dp(220);
                boolean close=a==MotionEvent.ACTION_UP&&speed>-2&&(dy>dp(86)||(dy>dp(23)&&speed>3.1f));
                settle(close,a==MotionEvent.ACTION_UP?speed:0);
            }
            dragging=false;releaseTracker();
        }
        return consumed||super.dispatchTouchEvent(e);
    }
    @Override protected void onDestroy(){
        releaseTracker();sheet.stop();
        if(entrance!=null)entrance.cancel();
        super.onDestroy();
    }
    class Slider extends View {
        final boolean sun;
        final Drawable symbol;
        int n,max;
        final Paint fill=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path clip=new Path(),surface=new Path();
        float fraction,slope,press,overscroll;
        final ControlSpring level=new ControlSpring(47,.84,(x,v,done)->{
            fraction=Math.min(1,Math.max(0,x));
            slope=Math.max(-1,Math.min(1,v*.08f));
            invalidate();
        });
        final ControlSpring pressure=new ControlSpring(27,.68,(x,v,done)->{
            press=x;deform();
        });
        final ControlSpring edge=new ControlSpring(32,.65,(x,v,done)->{
            overscroll=x;deform();
        });
        boolean under(MotionEvent event){
            Rect frame=new Rect();
            return getGlobalVisibleRect(frame)&&frame.contains((int)event.getRawX(),(int)event.getRawY());
        }
        void deform(){
            float stretch=Math.abs(overscroll);
            setScaleX(1+.071f*press-.05f*stretch);
            setScaleY(1+.018f*press+.052f*stretch);
            setTranslationY(-dp(4)*overscroll);
            invalidate();
        }
        Slider(boolean brightness){
            super(ControlActivity.this);sun=brightness;symbol=getDrawable(sun?R.drawable.ic_sun:R.drawable.ic_sound).mutate();
            lens(this,25,0);setFocusable(true);setClickable(true);
            setContentDescription(sun?"Яркость":"Громкость");
            fill.setColor(0xeaffffff);setWillNotDraw(false);read();
        }
        void read(){
            max=sun?255:Math.max(1,audio.getStreamMaxVolume(3));
            n=sun?readSetting(Settings.System.SCREEN_BRIGHTNESS,128):audio.getStreamVolume(3);
            if(isLaidOut())level.to(n/(float)max);else level.snap(n/(float)max);
            setStateDescription(Math.round(n*100f/max)+" %");invalidate();
        }
        protected void onDraw(Canvas c){
            float w=getWidth(),h=getHeight(),r=dp(25);
            clip.rewind();clip.addRoundRect(0,0,w,h,r,r,Path.Direction.CW);
            c.save();c.clipPath(clip);
            float top=h*(1-fraction);
            // The liquid centre catches up with the sides as the level settles.
            float bend=Math.min(dp(7),Math.min(top,h-top))*(.2f*press+slope);
            surface.rewind();surface.moveTo(0,top);
            surface.quadTo(w*.5f,top+2*bend,w,top);
            surface.lineTo(w,h);surface.lineTo(0,h);surface.close();
            c.drawPath(surface,fill);
            int x=(int)(w*.5f),y=(int)h-dp(33),d=dp(14);
            symbol.setBounds(x-d,y-d,x+d,y+d);
            symbol.setTint(white);symbol.draw(c);
            c.clipPath(surface);symbol.setTint(0xff152338);symbol.draw(c);c.restore();
        }
        void change(int val){
            int next=clamp(val,sun?4:0,max);
            if(sun){
                if(readSetting(Settings.System.SCREEN_BRIGHTNESS_MODE,0)!=0&&!writeSetting(Settings.System.SCREEN_BRIGHTNESS_MODE,0))return;
                if(!writeSetting(Settings.System.SCREEN_BRIGHTNESS,next))return;
            }else try{audio.setStreamVolume(3,next,0);}catch(SecurityException e){return;}
            n=next;level.to(n/(float)max);setStateDescription(Math.round(n*100f/max)+" %");invalidate();
        }
        public boolean onTouchEvent(MotionEvent e){
            int a=e.getActionMasked();
            if(a==MotionEvent.ACTION_DOWN){
                getParent().requestDisallowInterceptTouchEvent(true);
                if(entrance!=null&&entrance.isRunning())entrance.end();
                if(ValueAnimator.areAnimatorsEnabled())pressure.to(1);
            }
            if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL){
                getParent().requestDisallowInterceptTouchEvent(false);
                pressure.to(0);edge.to(0);
            }
            if(a==MotionEvent.ACTION_DOWN||a==MotionEvent.ACTION_MOVE){
                float raw=1-e.getY()/getHeight();
                float extra=raw-Math.max(0,Math.min(1,raw));
                if(ValueAnimator.areAnimatorsEnabled())edge.to((float)Math.tanh(extra*4));
                int next=clamp(Math.round(max*raw),sun?4:0,max);
                if(next!=n||a==MotionEvent.ACTION_DOWN)change(next);
            }
            if(a==MotionEvent.ACTION_UP)performClick();return true;
        }
        @Override protected void onDetachedFromWindow(){
            level.stop();pressure.stop();edge.stop();
            super.onDetachedFromWindow();
        }
        public boolean performClick(){super.performClick();return true;}
        public boolean onKeyDown(int code,KeyEvent e){
            if(code==19||code==20){change(n+(code==19?1:-1)*Math.max(1,max/16));return true;}return super.onKeyDown(code,e);
        }
    }
}
