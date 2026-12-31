package org.vos.studio;

import android.app.*;
import org.vos.glass.ClockDesign;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

public class StudioActivity extends GlassActivity {
    int columns,clock,weight;
    ClockDesign dial;
    TextView[] looks=new TextView[3];
    LinearLayout level,finishRow;
    ScrollView chooser;
    TextView liquid,matte;
    boolean shortcut;
    ClockEditor editor;
    TextView[] palette=new TextView[FirstBoot.WALL.length],grids=new TextView[3];
    TextView apply,percent;
    CheckBox home,lock,themed;
    SeekBar glass;
    Switch glassSwitch;
    boolean restoring;
    VtsStore store;
    String themeName;
    TextClock time;
    ImageView art;
    boolean busy;
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        dial=ClockDesign.read(Settings.Secure.getString(getContentResolver(),"vos_dial"),appearance);
        shortcut=getIntent().getBooleanExtra("org.vos.editClock",false);
        weight=clamp(FirstBoot.read(this,"vos_clock_weight",400),200,800)/50*50;
        themeName=getSharedPreferences("studio",0).getString("theme-name",FirstBoot.NAMES[style]);
        columns=clamp(FirstBoot.read(this,"vos_columns",4),4,6);
        clock=clamp(FirstBoot.read(this,"lockscreen_use_double_line_clock",1),0,1);
        LinearLayout head=row();flex(head,txt("Темы vOS",28,570,white),-2,0);
        TextView control=pill("Шторка",()->launch(new Intent(this,ControlActivity.class)));
        head.addView(control,new LinearLayout.LayoutParams(dp(96),dp(40)));
        add(page,head,-2,0);
        LinearLayout modes=row();
        String[] names={"Стекло","Expressive","Nothing"};
        for(int i=0;i<3;i++){
            int n=i;
            looks[i]=pill(names[i],()->{
                if(appearance==n)return;
                appearance=n;dial=ClockDesign.defaults(n);
                style=n+5;themeName=FirstBoot.NAMES[style];accentHex="#"+FirstBoot.COLORS[style];
                themed.setChecked(true);refresh();
            });
            looks[i].setTextSize(14);
            flex(modes,looks[i],42,i==0?0:6);
        }
        add(page,modes,-2,14);
        LinearLayout cards=row();
        FrameLayout screen=new FrameLayout(this);
        screen.setBackground(shape(0xff001038,25));screen.setClipToOutline(true);
        art=new ImageView(this);art.setScaleType(ImageView.ScaleType.CENTER_CROP);screen.addView(art,match());
        LinearLayout dateBox=column();dateBox.setGravity(Gravity.CENTER_HORIZONTAL);
        TextClock date=new TextClock(this);
        date.setFormat12Hour("EEE, d MMMM");date.setFormat24Hour("EEE, d MMMM");
        date.setTextColor(white);date.setTextSize(10);date.setGravity(Gravity.CENTER);
        dateBox.addView(date);
        time=new TextClock(this);time.setTextColor(white);time.setLetterSpacing(-.06f);
        time.setGravity(Gravity.CENTER);time.setLineSpacing(0,.84f);time.setIncludeFontPadding(false);
        time.setTypeface(Typeface.create(Typeface.DEFAULT,weight,false));
        dateBox.addView(time);
        FrameLayout.LayoutParams pos=new FrameLayout.LayoutParams(-1,-2,Gravity.TOP);pos.topMargin=dp(32);
        screen.addView(dateBox,pos);
        for(int side:new int[]{Gravity.START,Gravity.END}){
            View dot=new View(this);lens(dot,14,0);
            FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp(20),dp(20),side|Gravity.BOTTOM);
            lp.setMargins(dp(10),0,dp(10),dp(13));screen.addView(dot,lp);
        }
        screen.setContentDescription("Часы блокировки");
        action(screen,()->edit(true));
        cards.addView(screen,new LinearLayout.LayoutParams(dp(126),dp(248)));
        LinearLayout choices=column();
        for(int i=0;i<palette.length;i++){
            int n=i;
            TextView t=palette[i]=pill(FirstBoot.NAMES[i],()->{style=n;accentHex="#"+FirstBoot.COLORS[n];themeName=FirstBoot.NAMES[n];refresh();});
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setPadding(dp(13),0,dp(10),0); t.setCompoundDrawablePadding(dp(10));
            t.setSingleLine(true);t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            add(choices,t,38,i==0?0:4);
        }
        chooser=new ScrollView(this);
        chooser.addView(choices);chooser.setVerticalScrollBarEnabled(true);
        chooser.setOnTouchListener((v,e)->{if(e.getActionMasked()==MotionEvent.ACTION_DOWN)v.getParent().requestDisallowInterceptTouchEvent(true);return false;});
        chooser.setNestedScrollingEnabled(false);
        flex(cards,chooser,248,14);add(page,cards,-2,16);
        LinearLayout edit=row();
        flex(edit,pill("Часы на столе",()->edit(false)),46,0);
        flex(edit,pill("Блокировка",()->edit(true)),46,8);
        add(page,edit,-2,12);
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
            try{FirstBoot.put(this,"vos_glass_enabled",checked?1:0);}
            catch(SecurityException e){toast("Изменение доступно в системной версии vOS");}
        });
        add(panel,glass,39,0);
        add(panel,txt("Значков в ряду",15,490,soft),-2,6);
        LinearLayout grid=row();
        for(int i=0;i<3;i++){int n=i+4;grids[i]=pill(""+n,()->{columns=n;refresh();});flex(grid,grids[i],40,i>0?8:0);}
        add(panel,grid,-2,9);add(page,panel,-2,12);
        home=check("Обои рабочего стола"); lock=check("Обои экрана блокировки");
        add(page,home,40,9);add(page,lock,40,0);
        themed=check("Тематические значки");
        themed.setChecked(FirstBoot.read(this,"vos_themed_icons",1)!=0);

        apply=pill("Применить тему",this::save);apply.setTextSize(17);apply.setTextColor(0xff101f36);
        apply.setBackground(shape(white,32));add(page,apply,55,9);
        TextView note=txt("Палитра изменится в шторке, настройках и приложениях с динамическими цветами.",13,400,soft);
        note.setGravity(Gravity.CENTER);note.setLineSpacing(dp(2),1);add(page,note,-2,12);
        add(page,themed,40,8);
        store=new VtsStore(this,b);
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
        return new VtsTheme(name,accentHex,style,amount,columns,clock,weight,themed.isChecked(),glassEnabled).customize(appearance,dial.encode()).frost(frosted);
    }
    void preview(VtsTheme theme,boolean show){
        style=theme.wallpaper;accentHex=theme.accent;themeName=theme.name;
        appearance=theme.appearance;dial=ClockDesign.read(theme.dial,appearance);
        frosted=theme.frosted;glassEnabled=theme.glassEnabled;
        columns=theme.columns;clock=theme.clock;weight=theme.weight;amount=theme.glass;
        glass.setProgress(amount);
        themed.setChecked(theme.themedIcons);time.setTypeface(Typeface.create(Typeface.DEFAULT,weight,false));
        refresh();
        if(show)scroll.smoothScrollTo(0,0);
    }
    CheckBox check(String label){
        CheckBox t=new CheckBox(this);t.setText(label);t.setTextColor(white);t.setChecked(true);t.setTextSize(15);return t;
    }
    void select(TextView t,boolean active){
        if(active)t.setBackground(shape(0xedffffff,25));else lens(t,25,0);
        t.setTextColor(active?0xff12213c:white);t.setSelected(active);
    }
    void refresh(){
        backdrop();
        art.setImageResource(FirstBoot.WALL[style]);
        restoring=true;glassSwitch.setChecked(glassEnabled);restoring=false;
        for(int i=0;i<3;i++)select(looks[i],i==appearance);
        level.setVisibility(appearance==0?View.VISIBLE:View.GONE);
        select(liquid,!frosted);select(matte,frosted);
        finishRow.setVisibility(appearance==0&&glassEnabled?View.VISIBLE:View.GONE);
        glass.setEnabled(glassEnabled);
        glass.setVisibility(appearance==0&&glassEnabled?View.VISIBLE:View.GONE);
        percent.setText(glassEnabled?amount+" %":"Выкл.");
        for(int i=0;i<palette.length;i++){
            boolean active=style==i;
            TextView label=palette[i];

            label.setText(active?themeName:FirstBoot.NAMES[i]);
            GradientDrawable d=shape(active?accent:Color.parseColor("#"+FirstBoot.COLORS[i]),14);
            d.setStroke(dp(1),0x66ffffff);d.setBounds(0,0,dp(23),dp(23));
            label.setCompoundDrawables(d,null,null,null);
            select(label,active);
        }
        chooser.post(()->{
            TextView target=palette[style];
            if(target.getTop()<chooser.getScrollY())chooser.scrollTo(0,target.getTop());
            else if(target.getBottom()>chooser.getHeight()+chooser.getScrollY())
                chooser.scrollTo(0,target.getBottom()-chooser.getHeight());
        });
        store.updateColor();
        for(int i=0;i<3;i++)select(grids[i],columns==i+4);
        ClockEditor.lockStyle(time,dial,weight,clock);
        time.setFormat12Hour(clock==0?"h:mm":"hh\nmm");time.setFormat24Hour(clock==0?"HH:mm":"HH\nmm");
        time.setTextSize(clock==0?33:61);
    }
    void save(){
        if(busy)return;
        busy=true;apply.setText("Применяем…");
        boolean h=home.isChecked(),l=lock.isChecked();
        int i=style,a=amount,c=columns,k=clock,w=weight,mode=appearance;
        ClockDesign copy=ClockDesign.read(dial.encode(),mode);
        String rgb=accentHex,name=themeName;
        boolean icons=themed.isChecked(),enabled=glassEnabled,mat=frosted;glassSwitch.setEnabled(false);
        new Thread(()->{
            String msg;
            try{
                FirstBoot.apply(this,i,a,c,k,w,h,l,rgb,icons,enabled,mat,mode,copy);
                getSharedPreferences("studio",0).edit().putString("theme-name",name).apply();
                msg="Тема «"+name+"» применена";
            }
            catch(SecurityException e){msg="Для системной темы нужна встроенная версия vOS";}
            catch(Exception e){msg="Не удалось применить тему";android.util.Log.e("vOS","apply",e);}
            String done=msg;
            runOnUiThread(()->{busy=false;glassSwitch.setEnabled(true);apply.setText("Применить тему");toast(done);});
        }).start();
    }
}
