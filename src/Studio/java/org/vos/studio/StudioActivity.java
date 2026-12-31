package org.vos.studio;

import org.vos.glass.Looks;

import android.app.*;
import org.vos.glass.ClockDesign;
import android.content.*;
import android.database.ContentObserver;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

public class StudioActivity extends GlassActivity {
    int columns,clock,weight;
    ClockDesign dial,lockDial;
    int lockRefraction;
    StyleGallery gallery;
    LinearLayout level,finishRow;
    TextView liquid,matte;
    boolean shortcut,extendedClock;
    ClockEditor editor;
    TextView[] grids=new TextView[3];
    TextView apply,percent;
    CheckBox home,lock,themed;
    SeekBar glass;
    Switch glassSwitch;
    boolean restoring;
    VtsStore store;
    String themeName;
    LinearLayout footer;
    boolean busy;
    private static final String HOLD_EDIT="vos_keyguard_hold_edit";
    private String appliedLock;
    private final ContentObserver placementObserver=new ContentObserver(new Handler(Looper.getMainLooper())){
        @Override public void onChange(boolean self){
            if(isDestroyed()||isFinishing())return;
            ClockDesign saved=LockState.current(StudioActivity.this);
            // Preserve a separate theme draft. Only refresh the still-applied face.
            if(editor==null&&!busy&&lockDial!=null&&saved!=null&&
                    lockDial.encode().equals(appliedLock)&&isCurrentStyle()){
                lockDial=saved;
                lockRefraction=LockState.refraction(StudioActivity.this);
                gallery.update();
            }
            appliedLock=saved==null?null:saved.encode();
        }
    };
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        LockState.migrate(this);
        extendedClock=LockState.extended(this);
        dial=ClockDesign.read(Settings.Secure.getString(getContentResolver(),"vos_dial"),appearance);
        lockDial=LockState.current(this);
        appliedLock=lockDial==null?null:lockDial.encode();
        lockRefraction=LockState.refraction(this);
        shortcut=getIntent().getBooleanExtra("org.vos.editClock",false);
        weight=clamp(FirstBoot.read(this,"vos_clock_weight",400),200,800)/50*50;
        themeName=getSharedPreferences("studio",0).getString("theme-name",FirstBoot.NAMES[style]);
        columns=clamp(FirstBoot.read(this,"vos_columns",4),4,6);
        clock=clamp(FirstBoot.read(this,lockDial==null?"lockscreen_use_double_line_clock":"vos_lock_size",1),0,1);
        LinearLayout head=row();flex(head,txt("Темы",29,600,white),-2,0);
        TextView browse=pill("Магазин",()->store.show());
        browse.setTextSize(14);
        head.addView(browse,new LinearLayout.LayoutParams(dp(93),dp(40)));
        TextView control=pill("Шторка",this::showControls);
        control.setTextSize(14);
        LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(dp(87),dp(40));right.leftMargin=dp(7);
        head.addView(control,right);add(page,head,-2,0);
        gallery=new StyleGallery(this);
        LinearLayout panel=column();panel.setPadding(dp(16),dp(15),dp(16),dp(16));lens(panel,29,0);
        LinearLayout label=level=row();
        glassSwitch=new Switch(this);
        glassSwitch.setText("Эффект стекла");glassSwitch.setTextSize(17);glassSwitch.setTextColor(white);
        glassSwitch.setTypeface(Typeface.create(Typeface.DEFAULT,560,false));
        glassSwitch.setChecked(glassEnabled);flex(label,glassSwitch,38,0);
        label.addView(percent=txt("",15,500,soft));add(panel,label,-2,0);
        percent.setPadding(dp(9),0,0,0);
        finishRow=row();
        liquid=pill("Жидкое",()->finishGlass(false));matte=pill("Матовое",()->finishGlass(true));
        matte.setContentDescription("Матовое • Frosted Glass");
        flex(finishRow,liquid,40,0);flex(finishRow,matte,40,8);add(panel,finishRow,-2,7);
        glass=new SeekBar(this);
        glass.setMax(100);glass.setProgress(amount);glass.setContentDescription("Прозрачность стекла");
        glass.setPadding(dp(9),0,dp(9),0);
        glass.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int n,boolean user){
                amount=n;percent.setText(n+" %");backdrop();root.invalidate();panel.getBackground().invalidateSelf();
            }
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){refresh();}
        });
        glassSwitch.setOnCheckedChangeListener((v,checked)->{
            if(restoring)return;
            glassEnabled=checked;
            refresh();
            // The switch takes effect immediately, independently of wallpaper selection.
            try{FirstBoot.put(this,"vos_glass_enabled",checked?1:0);LockState.refreshGlass(this,checked);}
            catch(SecurityException e){toast("Изменение доступно в системной версии vOS");}
        });
        add(panel,glass,39,0);
        add(panel,txt("Значков в ряду",15,490,soft),-2,6);
        LinearLayout grid=row();
        for(int i=0;i<3;i++){int n=i+4;grids[i]=pill(""+n,()->{columns=n;refresh();});flex(grid,grids[i],40,i>0?8:0);}
        add(panel,grid,-2,9);add(page,panel,-2,12);
        themed=check("Тематические значки");
        themed.setChecked(FirstBoot.read(this,"vos_themed_icons",1)!=0);
        themed.setOnCheckedChangeListener((v,checked)->{if(!restoring)gallery.update();});
        add(panel,themed,40,9);
        home=check("Заменить обои рабочего стола");lock=check("Заменить обои блокировки");
        add(panel,home,40,0);add(panel,lock,40,0);
        footer=column();
        apply=pill("Применить тему",this::save);apply.setTextSize(17);apply.setTextColor(0xff141820);
        apply.setSingleLine(true);apply.setEllipsize(android.text.TextUtils.TruncateAt.END);
        add(footer,apply,51,0);
        root.addView(footer,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
        footer.setOnApplyWindowInsetsListener((v,in)->{
            Insets cut=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            int inset=Math.max(dp(20),(root.getWidth()-dp(470))/2);
            footer.setPadding(cut.left+inset,dp(9),cut.right+inset,cut.bottom+dp(10));
            return in;
        });
        footer.addOnLayoutChangeListener((v,l,t,r,bt,ol,ot,orr,ob)->{
            if(bt-t>0&&((FrameLayout.LayoutParams)scroll.getLayoutParams()).bottomMargin!=bt-t){
                FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)scroll.getLayoutParams();
                lp.bottomMargin=bt-t;scroll.setLayoutParams(lp);
            }
        });
        store=new VtsStore(this,b);
        if(extendedClock){
            getContentResolver().registerContentObserver(Settings.Secure.getUriFor(LockState.DESIGN),
                    false,placementObserver);
            LinearLayout placement=column();
            placement.setPadding(dp(16),dp(10),dp(16),dp(14));
            lens(placement,25,0);
            Switch hold=new Switch(this);
            hold.setText("Удержание часов на блокировке");
            hold.setTextColor(white);hold.setTextSize(15);
            hold.setChecked(FirstBoot.read(this,HOLD_EDIT,1)!=0);
            hold.setOnClickListener(v->{
                try{FirstBoot.put(this,HOLD_EDIT,hold.isChecked()?1:0);}
                catch(SecurityException denied){
                    hold.setChecked(!hold.isChecked());toast("Нет доступа к настройкам экрана блокировки");
                }
            });
            add(placement,hold,44,0);
            add(placement,txt("Удерживайте большие часы vOS. Перетащите их одним пальцем или измените размер двумя. Нажмите галочку и при необходимости разблокируйте телефон.",13,400,soft),-2,2);
            add(page,placement,-2,14);
        }
        add(page,pill("DSU Sideloader",()->launch(new Intent(this,DsuActivity.class))),48,16);
        add(page,pill("Выбрать домашний экран",this::requestHome),48,16);
        add(page,pill("Ещё настройки экрана блокировки",()->launch(new Intent(Settings.ACTION_DISPLAY_SETTINGS))),48,10);
        refresh();
        if(b==null){
            store.external(getIntent());
            if(shortcut)page.post(()->edit(false));
        }
        else{
            try{if(b.containsKey("draft"))preview(VtsTheme.parse(b.getString("draft")),false);}
            catch(java.io.IOException ignored){}
            home.setChecked(b.getBoolean("home",true));lock.setChecked(b.getBoolean("lock",true));
            scroll.post(()->scroll.scrollTo(0,b.getInt("scroll")));
            if(b.containsKey("editing"))page.post(()->{edit(b.getBoolean("editing"));if(editor!=null)editor.restore(b);});
        }
    }
    boolean isCurrentStyle(){
        return appearance==FirstBoot.read(this,"vos_appearance",0)&&style==FirstBoot.style(this)
            &&accentHex.equalsIgnoreCase(FirstBoot.accent(this,style));
    }
    void showControls(){
        try{
            Intent i=new Intent(this,ControlActivity.class);
            i.putExtra("org.vos.styleDraft",current(themeName).json());
            startActivityForResult(i,615);
        }catch(java.io.IOException e){toast("Не удалось открыть выбранный стиль");}
    }
    void finishGlass(boolean value){
        frosted=value;refresh();
        try{FirstBoot.put(this,"vos_frosted",value?1:0);}
        catch(SecurityException e){toast("Изменение доступно в системной версии vOS");}
    }
    void edit(boolean lock){
        if(busy||isFinishing()||isDestroyed()||editor!=null)return;
        editor=new ClockEditor(this,lock);
        editor.open();
    }
    @Override protected void onDestroy(){
        if(extendedClock)getContentResolver().unregisterContentObserver(placementObserver);
        if(editor!=null)editor.close();
        super.onDestroy();
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(store!=null)store.result(request,result,data);
    }
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);
        if(editor!=null)editor.state(out);
        try{out.putString("draft",current(themeName).json());}catch(java.io.IOException ignored){}
        out.putBoolean("home",home.isChecked());out.putBoolean("lock",lock.isChecked());
        out.putInt("scroll",scroll.getScrollY());store.saveState(out);
    }
    VtsTheme current(String name)throws java.io.IOException{
        return new VtsTheme(name,accentHex,style,amount,columns,clock,weight,themed.isChecked(),glassEnabled).customize(appearance,dial.encode()).lock(lockDial==null?null:lockDial.encode()).refraction(lockRefraction).frost(frosted);
    }
    void preview(VtsTheme theme,boolean show){
        style=theme.wallpaper;accentHex=theme.accent;themeName=theme.name;
        appearance=theme.appearance;dial=ClockDesign.read(theme.dial,appearance);
        lockRefraction=theme.lockRefraction;
        lockDial=theme.lockDial==null?null:ClockDesign.read(theme.lockDial,0);
        frosted=theme.frosted;glassEnabled=theme.glassEnabled;
        columns=theme.columns;clock=theme.clock;weight=theme.weight;amount=theme.glass;
        glass.setProgress(amount);
        restoring=true;themed.setChecked(theme.themedIcons);restoring=false;
        refresh();
        if(show)scroll.smoothScrollTo(0,0);
    }
    CheckBox check(String label){
        CheckBox t=new CheckBox(this);t.setText(label);t.setTextColor(white);t.setChecked(true);t.setTextSize(15);return t;
    }
    void select(TextView t,boolean active){
        int corner=appearance==Looks.ARCADE?8:appearance==Looks.PAPER?15:25;
        if(active)t.setBackground(shape(Looks.active(appearance),corner));else lens(t,corner,0);
        t.setTextColor(active?0xff12213c:white);t.setSelected(active);
    }
    void refresh(){
        backdrop();
        lock.setText("Применить обои и часы блокировки");
        restoring=true;glassSwitch.setChecked(glassEnabled);restoring=false;
        boolean material=Looks.glass(appearance)||lockDial!=null;
        level.setVisibility(material?View.VISIBLE:View.GONE);
        select(liquid,!frosted);select(matte,frosted);
        finishRow.setVisibility(material&&glassEnabled?View.VISIBLE:View.GONE);
        glass.setEnabled(glassEnabled);
        glass.setVisibility(material&&glassEnabled?View.VISIBLE:View.GONE);
        percent.setText(glassEnabled?amount+" %":"Выкл.");
        int primary=Looks.active(appearance);
        apply.setBackground(shape(primary,appearance==Looks.ARCADE?10:28));
        footer.setBackgroundColor(Looks.base(appearance));
        gallery.update();
        store.updateColor();
        for(int i=0;i<3;i++)select(grids[i],columns==i+4);
    }
    void save(){
        if(busy)return;
        busy=true;apply.setEnabled(false);apply.setText("Применяем…");
        boolean h=home.isChecked(),l=lock.isChecked();
        int i=style,a=amount,c=columns,k=clock,w=weight,mode=appearance,bend=lockRefraction;
        ClockDesign copy=ClockDesign.read(dial.encode(),mode);
        ClockDesign lockCopy=lockDial==null?null:ClockDesign.read(lockDial.encode(),0);
        String rgb=accentHex,name=themeName;
        boolean icons=themed.isChecked(),enabled=glassEnabled,mat=frosted;glassSwitch.setEnabled(false);
        new Thread(()->{
            String msg;
            try{
                FirstBoot.apply(this,i,a,c,k,w,h,l,rgb,icons,enabled,mat,mode,copy,lockCopy,bend);
                getSharedPreferences("studio",0).edit().putString("theme-name",name).apply();
                if(!l)runOnUiThread(()->{
                    lockDial=LockState.current(this);lockRefraction=LockState.refraction(this);refresh();
                });
                msg="Тема «"+name+"» применена";
            }
            catch(SecurityException e){msg="Для системной темы нужна встроенная версия vOS";}
            catch(Exception e){msg="Не удалось применить тему";android.util.Log.e("vOS","apply",e);}
            String done=msg;
            runOnUiThread(()->{busy=false;apply.setEnabled(true);glassSwitch.setEnabled(true);apply.setText("Применить тему");toast(done);});
        }).start();
    }
}
