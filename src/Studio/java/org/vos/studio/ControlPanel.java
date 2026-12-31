package org.vos.studio;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.database.ContentObserver;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** Expanded controls live in their own focusable window. Back and outside taps dismiss only this panel. */
final class ControlPanel extends Dialog {
    private final ControlActivity ui;
    private final ControlActivity.Slider anchor;
    private final boolean display;
    private final LinearLayout card;
    private final ControlActivity.Slider[] levels;
    private TextView value,note;
    private Switch adaptive;
    private boolean observing;
    private final Runnable refresh=this::read;
    private final ContentObserver observer=new ContentObserver(new Handler(Looper.getMainLooper())){
        @Override public void onChange(boolean self){if(isShowing())read();}
    };

    ControlPanel(ControlActivity activity,ControlActivity.Slider anchor){
        super(activity,android.R.style.Theme_Material_Dialog_NoActionBar);
        ui=activity;this.anchor=anchor;display=anchor.sun;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setCanceledOnTouchOutside(true);
        Window w=getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setDimAmount(.58f);w.setWindowAnimations(0);
        if(!display)w.setVolumeControlStream(AudioManager.STREAM_MUSIC);
        card=ui.column();ui.lens(card,36,0x64091423);
        card.setPadding(ui.dp(19),ui.dp(14),ui.dp(19),ui.dp(22));
        card.setClipChildren(false);
        String title=display?"Яркость":"Громкость";
        card.setAccessibilityPaneTitle(title);
        LinearLayout header=ui.row();
        TextView heading=ui.txt(title,22,650,ui.white);
        heading.setSingleLine(true);heading.setAutoSizeTextTypeUniformWithConfiguration(14,22,1,2);
        heading.setAccessibilityHeading(true);ui.flex(header,heading,48,4);
        header.addView(ui.icon(R.drawable.ic_control_gear,display?"Настройки экрана":"Настройки звука",23,()->{
            dismiss();ui.open(display?Settings.ACTION_DISPLAY_SETTINGS:Settings.ACTION_SOUND_SETTINGS);
        }),ui.dp(48),ui.dp(48));
        header.addView(ui.icon(R.drawable.ic_close,"Закрыть",21,this::dismiss),ui.dp(48),ui.dp(48));
        ui.add(card,header,48,0);
        int height=ui.clamp(Math.round(ui.getResources().getConfiguration().screenHeightDp*.29f),144,238);
        LinearLayout row=ui.row();row.setClipChildren(false);
        if(display){
            levels=new ControlActivity.Slider[]{ui.new Slider(true,0,R.drawable.ic_qs_sun,title,this)};
            LinearLayout info=ui.column();
            value=ui.txt("",42,560,ui.white);value.setSingleLine(true);
            value.setAutoSizeTextTypeUniformWithConfiguration(22,42,1,2);
            value.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            ui.add(info,value,54,0);
            adaptive=new Switch(ui);adaptive.setText("Автояркость");adaptive.setTextColor(ui.white);
            adaptive.setAutoSizeTextTypeUniformWithConfiguration(11,15,1,2);
            adaptive.setSwitchPadding(ui.dp(4));
            adaptive.setOnClickListener(v->{
                ui.writeSetting(Settings.System.SCREEN_BRIGHTNESS_MODE,adaptive.isChecked()?1:0);
                read();
            });
            ui.add(info,adaptive,52,10);
            ui.flex(row,info,-2,4);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(ui.dp(79),ui.dp(height));
            lp.leftMargin=ui.dp(12);row.addView(levels[0],lp);
        }else{
            int[] streams={AudioManager.STREAM_MUSIC,AudioManager.STREAM_RING,AudioManager.STREAM_ALARM};
            int[] glyphs={R.drawable.ic_music,R.drawable.ic_sound,R.drawable.ic_clock};
            String[] labels={"Медиа","Звонок","Будильник"};
            levels=new ControlActivity.Slider[streams.length];
            for(int i=0;i<streams.length;i++){
                LinearLayout column=ui.column();column.setClipChildren(false);
                levels[i]=ui.new Slider(false,streams[i],glyphs[i],labels[i],this);
                ui.add(column,levels[i],height,0);
                TextView label=ui.txt(labels[i],14,540,ui.white);label.setGravity(Gravity.CENTER);
                label.setSingleLine(true);label.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,2);
                label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                ui.add(column,label,24,8);ui.flex(row,column,-2,i==0?0:12);
            }
        }
        ui.add(card,row,-2,15);
        if(!display){
            note=ui.txt("",13,460,ui.soft);note.setGravity(Gravity.CENTER);
            ui.add(card,note,-2,10);
        }
        ScrollView viewport=new ScrollView(ui);viewport.setVerticalScrollBarEnabled(false);
        viewport.addView(card,new ScrollView.LayoutParams(-1,-2));setContentView(viewport);
        setOnDismissListener(d->{
            if(ui.expandedPanel==this)ui.expandedPanel=null;
            if(!ui.isFinishing()&&!ui.isDestroyed()){
                anchor.read();
                if(!anchor.isInTouchMode())anchor.requestFocus();
            }
        });
    }
    void levelChanged(){
        if(display){
            value.setText(levels[0].percent);
            adaptive.setChecked(ui.readSetting(Settings.System.SCREEN_BRIGHTNESS_MODE,0)!=0);
        }else{
            boolean fixed=ui.audio==null||!levels[0].isEnabled();
            note.setText(fixed?"Регулировка громкости недоступна на этом устройстве.":
                !levels[1].isEnabled()?"Громкость звонка недоступна в текущем режиме звука.":"");
            note.setVisibility(note.length()==0?View.GONE:View.VISIBLE);
        }
    }
    private void read(){
        for(ControlActivity.Slider level:levels)if(!level.touching)level.read();
        levelChanged();
    }
    @Override public void show(){
        super.show();
        int room=ui.root.getWidth()-ui.scroll.getPaddingLeft()-ui.scroll.getPaddingRight()-ui.dp(30);
        getWindow().setLayout(Math.max(1,Math.min(ui.dp(356),room)),ViewGroup.LayoutParams.WRAP_CONTENT);
        if(!ValueAnimator.areAnimatorsEnabled())return;
        card.setAlpha(0f);card.setScaleX(.76f);card.setScaleY(.70f);
        card.post(()->{
            if(!isShowing())return;
            int[] p=new int[2],q=new int[2];anchor.getLocationOnScreen(p);card.getLocationOnScreen(q);
            card.setTranslationX((p[0]+anchor.getWidth()/2-q[0]-card.getWidth()/2)*.28f);
            card.setTranslationY((p[1]+anchor.getHeight()/2-q[1]-card.getHeight()/2)*.38f);
            card.animate().translationX(0).translationY(0).alpha(1).scaleX(1).scaleY(1)
                .setDuration(320).setInterpolator(new PathInterpolator(.19f,.83f,.21f,1.04f)).start();
        });
    }
    @Override protected void onStart(){
        super.onStart();read();
        if(display)try{
            for(String key:new String[]{Settings.System.SCREEN_BRIGHTNESS,Settings.System.SCREEN_BRIGHTNESS_MODE}){
                ui.getContentResolver().registerContentObserver(Settings.System.getUriFor(key),false,observer);
                observing=true;
            }
        }catch(SecurityException ignored){}
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        boolean handled=super.dispatchKeyEvent(e);
        int key=e.getKeyCode();
        if(!display&&(key==KeyEvent.KEYCODE_VOLUME_UP||key==KeyEvent.KEYCODE_VOLUME_DOWN||key==KeyEvent.KEYCODE_VOLUME_MUTE)){
            card.removeCallbacks(refresh);card.postDelayed(refresh,150);
        }
        return handled;
    }
    @Override public void onWindowFocusChanged(boolean hasFocus){
        super.onWindowFocusChanged(hasFocus);
        if(hasFocus&&isShowing())read();
    }
    @Override protected void onStop(){
        card.animate().cancel();card.removeCallbacks(refresh);
        if(observing){ui.getContentResolver().unregisterContentObserver(observer);observing=false;}
        super.onStop();
    }
}
