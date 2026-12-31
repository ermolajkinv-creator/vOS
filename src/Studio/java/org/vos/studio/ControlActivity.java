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
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import android.telephony.TelephonyManager;
import android.content.res.Configuration;
import java.util.ArrayList;

public class ControlActivity extends GlassActivity {
    AudioManager audio;
    // Keep controls legible on dark wallpapers without altering the user's saved accent.
    int bright(){
        switch(appearance){
            case 3:return 0xff3df4ed;
            case 4:return 0xffffd4a0;
            case 5:return 0xff9cf54a;
            case 6:return 0xffffbad0;
            default:return white;
        }
    }
    int corners(int usual){
        switch(appearance){
            case 3:return 14;
            case 4:return 10;
            case 5:return 5;
            case 6:return Math.max(26,usual);
            default:return usual;
        }
    }
    int foreground(){
        switch(appearance){
            case 3:return 0xff052327;
            case 4:return 0xff311d0e;
            case 5:return 0xff180f25;
            case 6:return 0xff401428;
            default:return ink();
        }
    }
    Typeface family(){
        if(appearance==3||appearance==5)return Typeface.MONOSPACE;
        if(appearance==4)return Typeface.SERIF;
        return Typeface.DEFAULT;
    }
    @Override TextView txt(CharSequence s,float size,int weight,int color){
        TextView t=super.txt(s,size,weight,color);
        if(appearance>=3){
            t.setTypeface(Typeface.create(family(),appearance==5?Math.max(weight,600):weight,false));
            if(appearance==4&&color==white)t.setTextColor(0xffffebce);
        }
        return t;
    }
    CameraManager camera;
    String torchId;
    boolean torch;
    static final int ACTIVE=0xfffcfcff;
    Tile wifi,cellular;
    ImageView bt,flash,rotate,airplane,battery,dnd,cast,auto,night;
    ImageView pause,previous,next;
    TextView mediaLabel,operator;
    Slider brightness,volume;
    ControlPanel expandedPanel;
    void expand(Slider slider){
        if(isFinishing()||isDestroyed()||expandedPanel!=null)return;
        expandedPanel=new ControlPanel(this,slider);
        expandedPanel.show();
    }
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
        Runnable themes=()->{if(!fromStudio)launch(new Intent(this,StudioActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));finish();};
        Runnable settings=()->open(Settings.ACTION_SETTINGS);
        boolean express=appearance==1,mono=appearance==2;
        LinearLayout header=row();
        TextClock date=new TextClock(this);
        date.setFormat24Hour("EEE, d MMMM");date.setFormat12Hour("EEE, d MMMM");
        date.setSingleLine(true);date.setIncludeFontPadding(false);date.setGravity(Gravity.CENTER_VERTICAL);
        date.setTextColor(white);date.setTextSize(15);date.setTooltipText("Темы vOS");
        date.setContentDescription("Темы vOS");
        if(appearance==0){
            date.setAutoSizeTextTypeUniformWithConfiguration(11,16,1,2);
            date.setEllipsize(android.text.TextUtils.TruncateAt.END);
            action(date,themes);flex(header,date,44,0);
        }
        else{
            LinearLayout timeBox=column();
            TextClock now=mono||appearance==5?new DotClock(this):new TextClock(this);
            now.setFormat24Hour("HH:mm");now.setFormat12Hour("hh:mm");
            now.setTextColor(pastel());now.setSingleLine(true);now.setIncludeFontPadding(false);
            now.setLetterSpacing(-.05f);now.setTypeface(Typeface.create(Typeface.DEFAULT,690,false));
            now.setAutoSizeTextTypeUniformWithConfiguration(22,39,1,2);
            date.setTextColor(mono?soft:white);date.setTypeface(mono?Typeface.MONOSPACE:Typeface.DEFAULT);
            date.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,2);
            date.setEllipsize(android.text.TextUtils.TruncateAt.END);
            if(appearance>=3){
                int weight=appearance==3?400:appearance==4?540:appearance==5?750:350;
                now.setTypeface(Typeface.create(family(),weight,appearance==6));
                now.setTextColor(bright());date.setTypeface(family());
                date.setTextColor(appearance==4?0xffffebce:white);
                now.setLetterSpacing(appearance==3?.025f:-.035f);
                if(appearance==3)now.setShadowLayer(dp(6),0,0,0x793df4ed);
                if(appearance==6)now.setPadding(0,0,dp(8),0);
            }
            add(timeBox,now,42,0);add(timeBox,date,19,mono?5:1);
            timeBox.setTooltipText("Темы vOS");action(timeBox,themes);
            flex(header,timeBox,-2,0);
        }
        operator=txt("",13,460,soft);
        operator.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);operator.setSingleLine(true);
        operator.setEllipsize(android.text.TextUtils.TruncateAt.END);
        operator.setCompoundDrawablePadding(dp(7));
        Drawable gear=getDrawable(R.drawable.ic_control_gear).mutate();
        gear.setBounds(0,0,dp(16),dp(16));gear.setTint(soft);
        operator.setTooltipText("Настройки");action(operator,settings);
        if(appearance==0){
            operator.setAutoSizeTextTypeUniformWithConfiguration(11,14,1,2);
            operator.setCompoundDrawables(null,null,gear,null);flex(header,operator,44,4);
        }else{
            operator.setAutoSizeTextTypeUniformWithConfiguration(10,13,1,2);
            if(mono)operator.setTypeface(Typeface.MONOSPACE);
            flex(header,operator,44,6);
            ImageView config=icon(R.drawable.ic_control_gear,"Настройки",22,settings);
            if(express){config.setBackground(petal());config.setColorFilter(ink());}
            else {lens(config,corners(22),0);config.setColorFilter(mono?accent:bright());}
            LinearLayout.LayoutParams slot=new LinearLayout.LayoutParams(dp(44),dp(44));
            slot.leftMargin=dp(8);header.addView(config,slot);
        }
        add(page,header,-2,0);
        if(mono)rule();
        if(appearance>=3)add(page,new ControlTrim(this),12,5);

        int width=getResources().getConfiguration().screenWidthDp;
        int tileHeight=clamp(Math.round(width*.39f),132,176);
        int networkHeight=express?70:clamp(Math.round(width*.18f),appearance==0?68:64,80);
        LinearLayout network=row();
        wifi=new Tile(R.drawable.ic_qs_wifi,"Wi-Fi",()->open(Settings.Panel.ACTION_INTERNET_CONNECTIVITY));
        cellular=new Tile(R.drawable.ic_qs_data,(mono||appearance>=3||(appearance==0&&width<365))?"Данные":"Моб. данные",()->open(Settings.ACTION_NETWORK_OPERATOR_SETTINGS));
        wifi.setOnLongClickListener(v->{open(Settings.ACTION_WIFI_SETTINGS);return true;});
        flex(network,wifi,networkHeight,0);flex(network,cellular,networkHeight,express?8:14);
        add(page,network,-2,appearance==0?6:14);

        LinearLayout main=row();
        LinearLayout music=express?row():column();
        lens(music,corners(express?30:mono?18:25),0);
        music.setPadding(dp(6),0,dp(6),express?0:dp(7));
        ImageView output=icon(R.drawable.ic_control_cast,"Трансляция",20,()->open(Settings.ACTION_CAST_SETTINGS));
        output.setAlpha(.60f);
        LinearLayout.LayoutParams slot=new LinearLayout.LayoutParams(dp(44),dp(44));slot.gravity=Gravity.END;
        if(express){slot.gravity=Gravity.CENTER_VERTICAL;output.setAlpha(1);output.setColorFilter(pastel());}
        if(appearance>=3){
            LinearLayout routes=row();
            ImageView sound=icon(R.drawable.ic_qs_sound,"Панель звука",19,()->open(Settings.Panel.ACTION_VOLUME));
            sound.setColorFilter(bright());output.setColorFilter(bright());output.setAlpha(.90f);
            routes.addView(sound,dp(44),dp(44));flex(routes,new View(this),1,0);
            routes.addView(output,dp(44),dp(44));add(music,routes,44,0);
        }else music.addView(output,slot);
        mediaLabel=txt("",15,510,soft);mediaLabel.setGravity(Gravity.CENTER);
        mediaLabel.setSingleLine(true);mediaLabel.setAutoSizeTextTypeUniformWithConfiguration(11,15,1,2);
        action(mediaLabel,()->launch(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN,Intent.CATEGORY_APP_MUSIC)));
        mediaLabel.setTooltipText("Открыть музыку");
        if(appearance==0){
            mediaLabel.setTextColor(white);mediaLabel.setSingleLine(false);
            mediaLabel.setMaxLines(2);mediaLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
        }
        if(express){
            mediaLabel.setGravity(Gravity.CENTER_VERTICAL);mediaLabel.setSingleLine(false);
            mediaLabel.setMaxLines(2);mediaLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
            flex(music,mediaLabel,54,1);
        }else{
            if(mono||appearance>=3){
                if(mono){mediaLabel.setTypeface(Typeface.MONOSPACE);mediaLabel.setAllCaps(true);}
                else mediaLabel.setTextColor(appearance==4?0xffffebce:white);
                mediaLabel.setSingleLine(false);mediaLabel.setMaxLines(2);
                mediaLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);
            }
            music.addView(mediaLabel,new LinearLayout.LayoutParams(-1,0,1));
        }
        LinearLayout buttons=row();
        previous=icon(R.drawable.ic_qs_prev,"Назад",20,()->key(KeyEvent.KEYCODE_MEDIA_PREVIOUS));
        pause=icon(R.drawable.ic_qs_play,"Воспроизвести или поставить на паузу",26,()->key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        next=icon(R.drawable.ic_qs_next,"Вперёд",20,()->key(KeyEvent.KEYCODE_MEDIA_NEXT));
        flex(buttons,previous,46,0);flex(buttons,pause,46,0);flex(buttons,next,46,0);
        LinearLayout sliders=row();
        if(express){
            pause.setBackground(shape(pastel(),20));pause.setColorFilter(ink());
            music.addView(buttons,dp(width<350?112:132),dp(46));
            flex(sliders,brightness=new Slider(true),52,0);flex(sliders,volume=new Slider(false),52,8);
            add(page,sliders,52,8);add(page,music,64,10);
        }else{
            if(mono){pause.setBackground(shape(accent,26));pause.setColorFilter(white);}
            if(appearance>=3){
                pause.setBackground(shape(bright(),corners(26)));pause.setColorFilter(foreground());
                previous.setColorFilter(bright());next.setColorFilter(bright());
            }
            add(music,buttons,-2,0);
            flex(main,music,tileHeight,0);
            flex(sliders,brightness=new Slider(true),tileHeight,0);flex(sliders,volume=new Slider(false),tileHeight,14);
            flex(main,sliders,tileHeight,14);add(page,main,-2,14);
        }

        LinearLayout devices=row();lens(devices,corners(express?18:mono?18:25),0);
        devices.setPadding(dp(18),0,dp(18),0);
        TextView connected=txt("Центр устройств",16,530,white);connected.setSingleLine(true);
        connected.setAutoSizeTextTypeUniformWithConfiguration(11,16,1,2);
        if(appearance==0){
            flex(devices,connected,36,0);
            FrameLayout cluster=new FrameLayout(this);
            miniature(cluster,R.drawable.ic_control_headphones,0,0,27);
            miniature(cluster,R.drawable.ic_qs_car,29,8,27);
            miniature(cluster,R.drawable.ic_control_devices,11,28,23);
            devices.addView(cluster,dp(60),dp(52));
        }else{
            connected.setEllipsize(android.text.TextUtils.TruncateAt.END);
            if(mono){connected.setTypeface(Typeface.MONOSPACE);connected.setAllCaps(true);}
            ImageView hub=new ImageView(this);hub.setImageResource(R.drawable.ic_control_devices);
            hub.setColorFilter(express?pastel():bright());devices.addView(hub,dp(23),dp(23));
            flex(devices,connected,36,12);
            ImageView more=new ImageView(this);more.setImageResource(R.drawable.ic_qs_up);
            more.setRotation(90);more.setColorFilter(mono?accent:express?pastel():bright());devices.addView(more,dp(21),dp(21));
        }
        // In LineageOS the Bluetooth action targets ConnectedDeviceDashboardActivity.
        action(devices,()->open(Settings.ACTION_BLUETOOTH_SETTINGS));
        add(page,devices,express?48:mono?56:networkHeight+3,express?8:14);

        ControlGrid grid=new ControlGrid(this,themes,settings);
        bt=grid.add("bt",R.drawable.ic_bt,"Bluetooth",()->open(Settings.ACTION_BLUETOOTH_SETTINGS));
        airplane=grid.add("air",R.drawable.ic_air,"В самолёте",()->open(Settings.ACTION_AIRPLANE_MODE_SETTINGS));
        flash=grid.add("flash",R.drawable.ic_flash,"Фонарик",this::light);
        rotate=grid.add("rotate",R.drawable.ic_rotate,"Автоповорот",()->writeSetting(Settings.System.ACCELEROMETER_ROTATION,1-readSetting(Settings.System.ACCELEROMETER_ROTATION,0)));
        grid.add("camera",R.drawable.ic_camera,"Камера",()->launch(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)));
        grid.add("alarm",R.drawable.ic_clock,"Будильник",()->launch(new Intent(AlarmClock.ACTION_SHOW_ALARMS)));
        battery=grid.add("battery",R.drawable.ic_battery,express?"Экономия":"Энергосбережение",()->open(Settings.ACTION_BATTERY_SAVER_SETTINGS));
        dnd=grid.add("dnd",R.drawable.ic_control_dnd,"Не беспокоить",()->open("android.settings.ZEN_MODE_SETTINGS"));
        cast=grid.add("cast",R.drawable.ic_control_cast,"Трансляция",()->open(Settings.ACTION_CAST_SETTINGS));
        auto=grid.add("auto",R.drawable.ic_control_autosun,"Автояркость",()->writeSetting(Settings.System.SCREEN_BRIGHTNESS_MODE,1-readSetting(Settings.System.SCREEN_BRIGHTNESS_MODE,0)));
        night=grid.add("dark",R.drawable.ic_moon,"Тёмная тема",()->open("android.settings.DARK_THEME_SETTINGS"));
        grid.add("connections",R.drawable.ic_link,"Подключения",()->open(Settings.ACTION_WIRELESS_SETTINGS));
        grid.add("location",R.drawable.ic_location,"Геолокация",()->open(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
        grid.add("audio",R.drawable.ic_control_headphones,"Звук",()->open(Settings.ACTION_SOUND_SETTINGS));
        grid.add("themes",R.drawable.ic_theme,"Темы vOS",themes);
        grid.add("settings",R.drawable.ic_control_gear,"Настройки",settings);
        ArrayList<View[]> groups=new ArrayList<>();
        groups.add(new View[]{header});groups.add(new View[]{wifi,cellular});
        if(express){groups.add(new View[]{brightness,volume});groups.add(new View[]{music});}
        else groups.add(new View[]{music,brightness,volume});
        groups.add(new View[]{devices});
        groups.addAll(grid.attach());
        TextView end=pill("Изменить",grid::edit);end.setTextSize(13);
        if(express){end.setBackground(shape(pastel(),24));end.setTextColor(ink());end.setTextSize(15);}
        if(mono){end.setTypeface(Typeface.MONOSPACE);end.setAllCaps(true);}
        if(appearance>=3){
            end.setBackground(shape(bright(),corners(22)));end.setTextColor(foreground());
            end.setTextSize(15);end.setSingleLine(true);end.setAutoSizeTextTypeUniformWithConfiguration(11,15,1,2);
        }
        LinearLayout.LayoutParams pillParams=new LinearLayout.LayoutParams(dp(express?126:appearance!=0?112:94),dp(appearance==0?36:44));
        pillParams.topMargin=dp(express?14:23);pillParams.gravity=Gravity.CENTER_HORIZONTAL;page.addView(end,pillParams);
        groups.add(new View[]{end});
        for(LinearLayout row:new LinearLayout[]{page,network,main,sliders})row.setClipChildren(false);
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT,()->settle(true,0));
        enter(groups.toArray(new View[groups.size()][]));
    }
    int pastel(){return Color.rgb(145+Color.red(accent)*110/255,145+Color.green(accent)*110/255,145+Color.blue(accent)*110/255);}
    int ink(){return Color.rgb(9+Color.red(accent)/8,9+Color.green(accent)/8,9+Color.blue(accent)/8);}
    void rule(){
        View divider=new View(this);divider.setBackgroundColor(0x43ffffff);
        LinearLayout.LayoutParams line=new LinearLayout.LayoutParams(-1,Math.max(1,dp(.65f)));
        line.topMargin=dp(12);page.addView(divider,line);
    }
    Drawable petal(){
        android.graphics.drawable.ShapeDrawable flower=new android.graphics.drawable.ShapeDrawable(
            new android.graphics.drawable.shapes.Shape(){
                final Path path=new Path();
                @Override protected void onResize(float w,float h){
                    path.rewind();
                    for(int i=0;i<144;i++){
                        double a=Math.PI*i/72;
                        float r=(float)(.465+.035*Math.cos(8*a));
                        float x=w*(.5f+(float)Math.cos(a)*r),y=h*(.5f+(float)Math.sin(a)*r);
                        if(i==0)path.moveTo(x,y);else path.lineTo(x,y);
                    }
                    path.close();
                }
                @Override public void draw(Canvas canvas,Paint paint){canvas.drawPath(path,paint);}
            });
        flower.getPaint().setColor(pastel());flower.getPaint().setAntiAlias(true);
        return flower;
    }
    static final class DotClock extends TextClock {
        // Seven rows of five LEDs per digit. The separator uses the theme accent.
        static final int[][] DIGITS={
            {14,17,17,17,17,17,14},{4,12,4,4,4,4,14},{14,17,1,2,4,8,31},
            {30,1,1,14,1,1,30},{2,6,10,18,31,2,2},{31,16,16,30,1,1,30},
            {14,16,16,30,17,17,14},{31,1,2,4,8,8,8},{14,17,17,14,17,17,14},
            {14,17,17,15,1,1,14}
        };
        final Paint lamp=new Paint(Paint.ANTI_ALIAS_FLAG);
        final ControlActivity ui;
        DotClock(ControlActivity context){super(context);ui=context;}
        @Override public void onDraw(Canvas canvas){
            CharSequence value=getText();
            float unit=Math.min(getWidth()/26f,getHeight()/7f);
            float top=(getHeight()-unit*6)/2f;
            int n=0;
            for(int i=0;i<value.length()&&n<4;i++){
                int digit=Character.digit(value.charAt(i),10);if(digit<0)continue;
                lamp.setColor(ui.appearance==5?ui.bright():ui.white);
                float left=unit*(.5f+n*6+(n>=2?3:0));
                for(int y=0;y<7;y++)for(int x=0;x<5;x++)
                    if((DIGITS[digit][y]&(16>>x))!=0){
                        float cx=left+x*unit,cy=top+y*unit;
                        if(ui.appearance==5){
                            float r=unit*.465f;canvas.drawRect(cx-r,cy-r,cx+r,cy+r,lamp);
                        }else canvas.drawCircle(cx,cy,unit*.39f,lamp);
                    }
                n++;
            }
            if(ui.appearance==5){
                lamp.setColor(0xffdfbaff);
                for(int y=2;y<=4;y+=2)canvas.drawRect(12.45f*unit,top+(y-.55f)*unit,13.55f*unit,top+(y+.55f)*unit,lamp);
                return;
            }
            lamp.setColor(ui.accent);
            canvas.drawCircle(13*unit,top+2*unit,.54f*unit,lamp);
            canvas.drawCircle(13*unit,top+4*unit,.54f*unit,lamp);
        }
    }
    void miniature(FrameLayout parent,int icon,int left,int top,int size){
        ImageView image=new ImageView(this);image.setImageResource(icon);
        image.setPadding(dp(6),dp(6),dp(6),dp(6));image.setColorFilter(0xd0ffffff);
        image.setBackground(shape(glassEnabled?0x24ffffff:0xff495164,16));
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp(size),dp(size));
        lp.leftMargin=dp(left);lp.topMargin=dp(top);parent.addView(image,lp);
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
                    if(appearance==1){
                        offset=finish?0:Math.exp(-13*t)*(Math.cos(21*t)+13.0/21*Math.sin(21*t));
                    }else if(appearance==2){
                        offset=finish?0:Math.exp(-25*t)*(1+25*t);
                    }
                    item.setTranslationY((float)(-dp(appearance==2?10:17+i*3)*offset));
                    item.setAlpha((float)Math.min(1,Math.max(0,1-offset)));
                }
            }
            light.moved();
        });
        entrance.start();
    }
    void open(String s){launch(new Intent(s));}
    // Playback callbacks may be anonymized. Only show the aggregate music state.
    final Runnable refreshMedia=()->{
        if(isDestroyed()||audio==null)return;
        boolean playing=audio.isMusicActive();
        mediaLabel.setText(playing?"Воспроизведение":"Открыть музыку");
        previous.setAlpha(playing?1f:.46f);next.setAlpha(playing?1f:.46f);
        pause.setImageResource(playing?R.drawable.ic_qs_pause:R.drawable.ic_qs_play);
        pause.setContentDescription(playing?"Пауза":"Воспроизвести");
    };
    final AudioManager.AudioPlaybackCallback playback=new AudioManager.AudioPlaybackCallback(){
        @Override public void onPlaybackConfigChanged(java.util.List<AudioPlaybackConfiguration> configs){
            page.removeCallbacks(refreshMedia);page.postDelayed(refreshMedia,80);
        }
    };
    void key(int code){
        if(audio==null)return;
        try{
            for(int a:new int[]{KeyEvent.ACTION_DOWN,KeyEvent.ACTION_UP})audio.dispatchMediaKeyEvent(new KeyEvent(a,code));
        }catch(SecurityException unavailable){toast("Управление плеером недоступно");}
        page.removeCallbacks(refreshMedia);page.postDelayed(refreshMedia,300);
    }
    final Runnable refreshVolume=()->{if(!isDestroyed()&&volume!=null&&!volume.touching)volume.read();};
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        boolean handled=super.dispatchKeyEvent(event);
        int key=event.getKeyCode();
        if(key==KeyEvent.KEYCODE_VOLUME_UP||key==KeyEvent.KEYCODE_VOLUME_DOWN||key==KeyEvent.KEYCODE_VOLUME_MUTE){
            page.removeCallbacks(refreshVolume);page.postDelayed(refreshVolume,140);
        }
        return handled;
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
            if(appearance==2){
                label.setTypeface(Typeface.MONOSPACE);subtitle.setTypeface(Typeface.MONOSPACE);
            }
            if(appearance!=0){
                setPadding(dp(12),0,dp(8),0);
                label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                subtitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
            }
            if(appearance==0){
                setPadding(dp(11),0,dp(8),0);
                label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                subtitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
            }
            flex(this,labels,-2,appearance==0?7:9);action(this,click);
        }
        void show(boolean enabled,String status){
            if(appearance!=0){
                lens(this,corners(appearance==2||enabled?18:36),enabled?ACTIVE:0);
                int text=appearance==2?Color.BLACK:foreground();
                glyph.setColorFilter(enabled?text:(appearance==1?pastel():bright()));
                label.setTextColor(enabled?text:white);subtitle.setTextColor(enabled?0xcc000000:soft);
                subtitle.setText(status);return;
            }
            lens(this,25,enabled?ACTIVE:0);
            glyph.setColorFilter(enabled?(this==cellular?0xff25ba57:accent):white);
            label.setTextColor(enabled?0xff152338:white);subtitle.setTextColor(enabled?0xff475264:0xeeffffff);
            subtitle.setText(status);
        }
    }
    void highlight(ImageView t,boolean on){
        boolean old=t.isSelected(),animate=ValueAnimator.areAnimatorsEnabled()&&t.isLaidOut()&&old!=on;
        t.setSelected(on);
        if(appearance==1&&t.getParent() instanceof ControlGrid.Capsule){
            ControlGrid.Capsule capsule=(ControlGrid.Capsule)t.getParent();
            capsule.select(on,animate);capsule.setStateDescription(on?"Включено":"Выключено");
            return;
        }
        lens(t,corners(40),on?ACTIVE:0);
        if(animate)((org.vos.glass.SoftGlass)t.getBackground()).animateSelection(old);
        int activeColor=(t==battery||t==auto)?0xffff9a19:(t==dnd||t==airplane)?0xffef4347:accent;
        t.setColorFilter(on?(appearance>=3?foreground():appearance==2?Color.BLACK:activeColor):bright());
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
        if(audio!=null)try{audio.registerAudioPlaybackCallback(playback,new Handler(Looper.getMainLooper()));}catch(RuntimeException ignored){}
        try{camera.registerTorchCallback(callback,new Handler(Looper.getMainLooper()));}catch(Exception ignored){}
    }
    @Override protected void onPause(){
        if(audio!=null)try{audio.unregisterAudioPlaybackCallback(playback);}catch(RuntimeException ignored){}
        page.removeCallbacks(refreshMedia);page.removeCallbacks(refreshVolume);
        try{camera.unregisterTorchCallback(callback);}catch(Exception ignored){}
        super.onPause();
    }
    void update(){
        if(isDestroyed())return;
        try{
            WifiManager w=getApplicationContext().getSystemService(WifiManager.class);
            boolean on=w!=null&&w.isWifiEnabled();
            ConnectivityManager cm=getSystemService(ConnectivityManager.class);
            NetworkCapabilities caps=cm==null?null:cm.getNetworkCapabilities(cm.getActiveNetwork());
            boolean connected=caps!=null&&caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
            wifi.show(on,on?(connected?"Подключено":"Включено"):"Выключено");
        }catch(Exception e){wifi.show(false,"Настроить");}
        operator.setText("Настройки");
        try{
            TelephonyManager tm=getSystemService(TelephonyManager.class);
            boolean flight=Settings.Global.getInt(getContentResolver(),Settings.Global.AIRPLANE_MODE_ON,0)>0;
            String name=tm==null?"":tm.getNetworkOperatorName();
            if(android.text.TextUtils.isEmpty(name)&&tm!=null)name=tm.getSimOperatorName();
            if(flight)operator.setText("В самолёте");
            else if(!android.text.TextUtils.isEmpty(name))operator.setText(name);
            else if(tm!=null&&tm.getSimState()==TelephonyManager.SIM_STATE_ABSENT)operator.setText("Нет SIM-карты");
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
        refreshMedia.run();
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
        if(expandedPanel!=null)expandedPanel.dismiss();
        releaseTracker();sheet.stop();
        if(entrance!=null)entrance.cancel();
        super.onDestroy();
    }
    class Slider extends View {
        final boolean sun;
        final Drawable symbol;
        final int stream;
        final ControlPanel panel;
        int n,min,max;
        final Paint fill=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path clip=new Path(),surface=new Path();
        float fraction,slope,press,overscroll;
        float startLocalX,startLocalY;
        boolean seeking,touching,held;
        String percent;
        final Runnable hold=()->{
            if(touching&&!seeking){
                held=true;performLongClick();
            }
        };
        final Runnable hideNumber=()->{showNumber=false;invalidate();};
        boolean showNumber;
        final Paint meter=new Paint(Paint.ANTI_ALIAS_FLAG);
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
            if(appearance==1){
                setScaleX(1+.012f*press+.034f*stretch);
                setScaleY(1+.068f*press-.046f*stretch);
                setTranslationX(dp(3)*overscroll);
                invalidate();return;
            }
            setScaleX(1+.071f*press-.05f*stretch);
            setScaleY(1+.018f*press+.052f*stretch);
            setTranslationY(-dp(4)*overscroll);
            invalidate();
        }
        Slider(boolean brightness){
            this(brightness,AudioManager.STREAM_MUSIC,brightness?R.drawable.ic_qs_sun:R.drawable.ic_qs_sound,
                 brightness?"Яркость":"Громкость мультимедиа",null);
        }
        Slider(boolean brightness,int stream,int glyph,String title,ControlPanel panel){
            super(ControlActivity.this);
            sun=brightness;this.stream=stream;this.panel=panel;symbol=getDrawable(glyph).mutate();
            if(panel==null)lens(this,corners(appearance==1?28:appearance==2?18:25),0);
            else setBackground(shape(0x63091629,25));
            setFocusable(true);setClickable(panel==null);setContentDescription(title);
            if(panel==null)setOnLongClickListener(v->{
                if(appearance==0)expand(this);else open(sun?Settings.ACTION_DISPLAY_SETTINGS:Settings.Panel.ACTION_VOLUME);
                return true;
            });
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            fill.setColor(0xeaffffff);setWillNotDraw(false);read();
        }
        private boolean canAdjustSound(){
            if(audio==null||audio.isVolumeFixed())return false;
            if(stream!=AudioManager.STREAM_RING)return true;
            // Do not unmute, exit vibrate, or cross the zero step on the ringer stream.
            NotificationManager policy=getSystemService(NotificationManager.class);
            return policy!=null&&policy.getCurrentInterruptionFilter()==NotificationManager.INTERRUPTION_FILTER_ALL
                    &&audio.getRingerMode()==AudioManager.RINGER_MODE_NORMAL&&!audio.isStreamMute(stream)
                    &&audio.getStreamVolume(stream)>0;
        }
        void read(){
            if(sun){
                min=4;max=255;n=clamp(readSetting(Settings.System.SCREEN_BRIGHTNESS,128),0,max);
            }else try{
                max=Math.max(1,audio.getStreamMaxVolume(stream));
                min=Math.max(stream==AudioManager.STREAM_RING?1:0,audio.getStreamMinVolume(stream));
                n=clamp(audio.getStreamVolume(stream),0,max);
                setEnabled(min<max&&canAdjustSound());
            }catch(RuntimeException unavailable){
                min=n=0;max=1;setEnabled(false);
            }
            setAlpha(isEnabled()?1f:.58f);
            if(isLaidOut())level.to(n/(float)max);else level.snap(n/(float)max);
            describeLevel();
        }
        private void describeLevel(){
            percent=Math.round(n*100f/max)+(appearance==1||panel!=null?"%":" %");
            setStateDescription(isEnabled()?percent:percent+", недоступно");invalidate();
        }
        private void markings(Canvas c,int color){
            int x=dp(25),y=getHeight()/2,d=dp(11);
            symbol.setBounds(x-d,y-d,x+d,y+d);
            symbol.setTint(color);symbol.draw(c);
            meter.setTextSize(dp(14));meter.setTextAlign(Paint.Align.RIGHT);
            meter.setTypeface(Typeface.DEFAULT_BOLD);meter.setColor(color);
            c.drawText(percent,getWidth()-dp(18),y-(meter.ascent()+meter.descent())*.5f,meter);
        }
        private void horizontal(Canvas c){
            float w=getWidth(),h=getHeight(),end=dp(13)+(w-2*dp(13))*fraction;
            clip.rewind();clip.addRoundRect(0,0,w,h,h*.5f,h*.5f,Path.Direction.CW);
            c.save();c.clipPath(clip);
            markings(c,white);
            c.clipRect(0,0,end,h);
            meter.setColor(sun?pastel():Color.rgb(190+Color.red(accent)/4,190+Color.green(accent)/4,190+Color.blue(accent)/4));
            c.drawRect(0,0,end,h,meter);
            markings(c,ink());
            c.restore();
            // Leave a clear band for the glyph and number as the handle passes over them.
            c.save();c.clipPath(clip);
            if(end<dp(42)||end>w-dp(61))c.clipOutRect(0,h*.5f-dp(11),w,h*.5f+dp(11));
            float y=dp(8)-press*dp(3);
            meter.setColor(ink());
            c.drawRoundRect(end-dp(3),y,end,h-y,dp(2),dp(2),meter);
            meter.setColor(white);
            c.drawRoundRect(end,y,end+dp(3),h-y,dp(2),dp(2),meter);
            c.restore();
        }
        private void dots(Canvas c){
            int rows=13,columns=5;
            float dx=Math.min(dp(7),getWidth()/8f);
            float dy=(getHeight()-dp(65))/(float)(rows-1);
            float radius=.29f*Math.min(dx,dy);
            int lit=Math.round(fraction*rows);
            for(int r=0;r<rows;r++){
                meter.setColor(r>=lit?0x50ffffff:r==lit-1?accent:white);
                float y=getHeight()-dp(49)-dy*r;
                for(int i=0;i<columns;i++)
                    c.drawCircle(getWidth()*.5f+(i-2)*dx,y,r==lit-1?radius*1.35f:radius,meter);
            }
            int x=getWidth()/2,y=getHeight()-dp(23),d=dp(12);
            symbol.setBounds(x-d,y-d,x+d,y+d);symbol.setTint(white);symbol.draw(c);
        }
        private void number(Canvas c){
            float x=getWidth()*.5f,y=dp(23);
            meter.setTypeface(appearance>=3?family():Typeface.DEFAULT_BOLD);
            meter.setTextAlign(Paint.Align.CENTER);meter.setTextSize(dp(13));
            float half=Math.min(x-dp(3),dp(25));
            if(meter.measureText(percent)>2*half-dp(5))
                meter.setTextSize(meter.getTextSize()*(2*half-dp(5))/meter.measureText(percent));
            meter.setColor(appearance>=3?foreground():0xf51b2332);
            c.drawRoundRect(x-half,y-dp(11),x+half,y+dp(11),dp(corners(11)),dp(corners(11)),meter);
            meter.setColor(bright());c.drawText(percent,x,y-(meter.ascent()+meter.descent())*.5f,meter);
        }
        private void themedLevel(Canvas c){
            float x=getWidth()*.5f,top=dp(40),bottom=getHeight()-dp(42);
            float length=bottom-top,pos=bottom-fraction*length;
            float half=Math.min(x-dp(8),dp(17));
            if(appearance==3||appearance==5){
                int steps=appearance==3?14:10;
                float pitch=length/steps,round=appearance==3?dp(3):0;
                for(int i=0;i<steps;i++){
                    int alpha=Math.round(255*Math.min(1,Math.max(.15f,fraction*steps-i)));
                    meter.setColor(bright());meter.setAlpha(alpha);
                    float y=bottom-i*pitch;
                    c.drawRoundRect(x-half,y-pitch+dp(1),x+half,y-dp(1),round,round,meter);
                    if(appearance==3&&alpha>100){
                        meter.setColor(0xaaffffff);
                        c.drawCircle(x+half-dp(4),y-pitch/2,dp(1),meter);
                    }
                }
            }else if(appearance==4){
                meter.setColor(0x66ffdfb4);meter.setStrokeWidth(dp(1));
                for(int i=0;i<=12;i++){
                    float y=top+length*i/12;
                    c.drawLine(x-dp(i%3==0?16:12),y,x-dp(6),y,meter);
                }
                c.drawRoundRect(x-dp(2),top,x+dp(2),bottom,dp(2),dp(2),meter);
                meter.setColor(bright());c.drawRoundRect(x-dp(2),pos,x+dp(2),bottom,dp(2),dp(2),meter);
                c.drawCircle(x,pos,dp(5),meter);
            }else{
                float d=dp(9);meter.setColor(0x39ffd4e0);
                c.drawRoundRect(x-d,top,x+d,bottom,d,d,meter);
                float y=bottom-d-fraction*(length-2*d);
                meter.setColor(bright());c.drawRoundRect(x-d,y-d,x+d,bottom,d,d,meter);
                meter.setColor(white);c.drawCircle(x,y,dp(6),meter);
            }
            int cx=(int)x,cy=getHeight()-dp(22),d=dp(12);
            symbol.setBounds(cx-d,cy-d,cx+d,cy+d);symbol.setTint(bright());symbol.draw(c);
            number(c);
        }
        protected void onDraw(Canvas c){
            if(appearance>=3){themedLevel(c);return;}
            if(appearance==1){horizontal(c);return;}
            if(appearance==2){dots(c);if(showNumber)number(c);return;}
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
            int tint=sun?0xffff9818:stream==AudioManager.STREAM_RING?0xff19a674:
                    stream==AudioManager.STREAM_ALARM?0xff985ae6:0xff3786ff;
            c.clipPath(surface);symbol.setTint(tint);symbol.draw(c);c.restore();
            if(panel==null?showNumber:!sun)number(c);
        }
        void change(int val){
            if(!isEnabled())return;
            int next=clamp(val,min,max);
            if(sun){
                if(readSetting(Settings.System.SCREEN_BRIGHTNESS_MODE,0)!=0&&!writeSetting(Settings.System.SCREEN_BRIGHTNESS_MODE,0))return;
                if(!writeSetting(Settings.System.SCREEN_BRIGHTNESS,next))return;
            }else try{
                if(!canAdjustSound()){read();if(panel!=null)panel.levelChanged();return;}
                audio.setStreamVolume(stream,next,0);
                if(panel!=null)next=clamp(audio.getStreamVolume(stream),0,max);
            }catch(RuntimeException unavailable){read();return;}
            n=next;level.to(n/(float)max);describeLevel();reveal();
            if(panel!=null)panel.levelChanged();
        }
        void reveal(){
            removeCallbacks(hideNumber);showNumber=true;invalidate();
            if(!touching)postDelayed(hideNumber,900);
        }
        @Override public CharSequence getAccessibilityClassName(){return SeekBar.class.getName();}
        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){
            super.onInitializeAccessibilityNodeInfo(info);
            info.setRangeInfo(new AccessibilityNodeInfo.RangeInfo(
                    AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT,0,max,n));
            if(!isEnabled())return;
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS);
            if(n<max)info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
            if(n>min)info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
            info.setScrollable(true);
            if(panel==null){
                String label=sun?(appearance==0?"Регулятор яркости":"Настройки экрана"):"Панель звука";
                info.addAction(new AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK,label));
                info.addAction(new AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,label));
            }
        }
        @Override public boolean performAccessibilityAction(int action,Bundle args){
            if(!isEnabled())return super.performAccessibilityAction(action,args);
            if(action==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD||action==AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD){
                change(n+(action==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD?1:-1)*Math.max(1,max/16));return true;
            }
            if(action==AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId()&&args!=null
                    &&args.containsKey(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE)){
                float value=args.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE);
                if(!Float.isFinite(value))return false;
                change(Math.round(value));return true;
            }
            if(panel==null&&action==AccessibilityNodeInfo.ACTION_CLICK)return performLongClick();
            return super.performAccessibilityAction(action,args);
        }
        // A hold opens the full system control without first changing the level.
        @Override public boolean onTouchEvent(MotionEvent e){
            if(!isEnabled()&&!touching)return false;
            int a=e.getActionMasked();
            boolean horizontal=appearance==1;
            if(a==MotionEvent.ACTION_DOWN){
                startLocalX=e.getX();startLocalY=e.getY();seeking=held=false;touching=true;
                if(!horizontal)getParent().requestDisallowInterceptTouchEvent(true);
                if(entrance!=null&&entrance.isRunning())entrance.end();
                if(ValueAnimator.areAnimatorsEnabled())pressure.to(1);
                reveal();if(panel==null)postDelayed(hold,ViewConfiguration.getLongPressTimeout());
                return true;
            }
            if(!touching)return false;
            int slop=ViewConfiguration.get(getContext()).getScaledTouchSlop();
            float dx=Math.abs(e.getX()-startLocalX),dy=Math.abs(e.getY()-startLocalY);
            if(a==MotionEvent.ACTION_MOVE&&!seeking&&!held&&Math.max(dx,dy)>slop){
                removeCallbacks(hold);
                if(horizontal?dx>dy:dy>dx){
                    seeking=true;getParent().requestDisallowInterceptTouchEvent(true);
                }
            }
            boolean tap=a==MotionEvent.ACTION_UP&&dx<=slop&&dy<=slop&&!held&&!seeking;
            if(tap||(seeking&&(a==MotionEvent.ACTION_MOVE||a==MotionEvent.ACTION_UP))){
                int pad=appearance>=3?dp(appearance==6?49:40):0;
                float raw=horizontal?(e.getX()-dp(13))/Math.max(1,getWidth()-2*dp(13))
                    :1-(e.getY()-pad)/Math.max(1,getHeight()-2*pad);
                float extra=raw-Math.max(0,Math.min(1,raw));
                if(ValueAnimator.areAnimatorsEnabled()&&a==MotionEvent.ACTION_MOVE)
                    edge.to((float)Math.tanh(extra*4));
                int next=clamp(Math.round(max*raw),min,max);
                if(next!=n||tap)change(next);
            }
            if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL){
                removeCallbacks(hold);touching=false;
                getParent().requestDisallowInterceptTouchEvent(false);
                pressure.to(0);edge.to(0);seeking=false;
                if(tap)performClick();
                postDelayed(hideNumber,760);
                if(!sun&&panel==null)postDelayed(refreshVolume,140);
            }
            return true;
        }
        @Override protected void onDetachedFromWindow(){
            removeCallbacks(hold);removeCallbacks(hideNumber);removeCallbacks(refreshVolume);
            level.stop();pressure.stop();edge.stop();
            super.onDetachedFromWindow();
        }
        public boolean performClick(){super.performClick();return true;}
        public boolean onKeyDown(int code,KeyEvent e){
            if(appearance==1&&(code==KeyEvent.KEYCODE_DPAD_LEFT||code==KeyEvent.KEYCODE_DPAD_RIGHT)){
                change(n+(code==KeyEvent.KEYCODE_DPAD_RIGHT?1:-1)*Math.max(1,max/16));return true;
            }
            if(code==19||code==20){change(n+(code==19?1:-1)*Math.max(1,max/16));return true;}return super.onKeyDown(code,e);
        }
    }
}
