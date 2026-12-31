package org.vos.studio;

import org.vos.glass.Looks;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.function.IntConsumer;
import org.vos.glass.ClockDesign;
import org.vos.glass.ClockFace;

/** A draft belongs to this editor until the user accepts it. */
final class ClockEditor {
    private static final int BLUE=0xff1765fa, INK=0xff191b21, PAPER=0xfff6f7fb;
    private static final int[] SWATCHES={-1,0xffffdaab,0xffff924e,0xffff5043,0xffffaed0,
        0xffd5cdff,0xff85c4ff,0xff76efe1,0xffc7fa82,0xff272832};
    private final StudioActivity ui;
    private final Dialog dialog;
    private final Bitmap wallpaper;
    private final LinearLayout body;
    private final FrameLayout preview;
    private final TextView[] targets=new TextView[2], tabs=new TextView[3];
    private final ClockFace face;
    private final TextClock lockTime,date;
    private final View border;
    private final ArrayList<Runnable> updates=new ArrayList<>();
    private ClockDesign d;
    private int tab,lockSize,lockWeight;
    private boolean lock;
    private int dp(float v){return ui.dp(v);}
    private TextView label(String name,int size,int color){
        TextView t=ui.txt(name,size,560,color);
        t.setGravity(Gravity.CENTER);t.setSingleLine();
        t.setAutoSizeTextTypeUniformWithConfiguration(10,size,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        return t;
    }
    ClockEditor(StudioActivity u,boolean editingLock){
        ui=u;lock=editingLock;d=ClockDesign.read(u.dial.encode(),u.appearance);
        lockSize=u.clock;lockWeight=u.weight;
        dialog=new Dialog(u,android.R.style.Theme_Material_NoActionBar);
        Window w=dialog.getWindow();w.setDecorFitsSystemWindows(false);
        w.setNavigationBarContrastEnforced(false);
        LinearLayout full=ui.column();full.setGravity(Gravity.CENTER_HORIZONTAL);
        full.setBackgroundColor(0xff101114);
        full.setOnApplyWindowInsetsListener((v,in)->{
            Insets cut=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            full.setPadding(cut.left,cut.top,cut.right,0);
            bodyInset(cut.bottom);return in;
        });
        LinearLayout head=ui.row();
        head.setPadding(dp(13),0,dp(13),0);
        TextView cancel=label("Отмена",15,-1);
        ui.action(cancel,dialog::cancel);head.addView(cancel,dp(73),dp(44));
        TextView reset=label("Сбросить",14,0xffc1c4cb);
        ui.action(reset,()->{
            ClockDesign def=ClockDesign.defaults(ui.appearance);
            if(lock){
                lockSize=1;lockWeight=400;d.lockColor=def.lockColor;
                d.rounded=def.rounded;d.italic=def.italic;d.lockWidth=def.lockWidth;
            }else{
                def.lockWidth=d.lockWidth;def.italic=d.italic;def.rounded=d.rounded;def.lockColor=d.lockColor;
                d=def;
            }
            build();
        });
        ui.flex(head,reset,44,0);
        TextView ok=label("Готово",15,-1);
        ok.setBackground(ui.shape(BLUE,24));ui.action(ok,this::accept);head.addView(ok,dp(82),dp(38));
        ui.add(full,head,52,0);
        LinearLayout switcher=ui.row();switcher.setBackground(ui.shape(0xff26282e,24));
        switcher.setPadding(dp(3),dp(3),dp(3),dp(3));
        for(int i=0;i<2;i++){
            boolean next=i==1;
            targets[i]=label(next?"Блокировка":"Рабочий стол",14,-1);
            ui.action(targets[i],()->{lock=next;build();});
            ui.flex(switcher,targets[i],34,0);
        }
        full.addView(switcher,new LinearLayout.LayoutParams(Math.min(dp(310),ui.getResources().getDisplayMetrics().widthPixels-dp(24)),-2));
        FrameLayout stage=new FrameLayout(ui);
        full.addView(stage,new LinearLayout.LayoutParams(-1,0,1.3f));
        preview=new FrameLayout(ui);
        preview.setBackground(ui.shape(0xff172440,26));preview.setClipToOutline(true);
        stage.addView(preview,new FrameLayout.LayoutParams(1,1,Gravity.CENTER));
        stage.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            int h=Math.max(1,b-t-dp(24)),width=Math.min(r-l-dp(30),Math.round(h*.58f));
            preview.setLayoutParams(new FrameLayout.LayoutParams(width,h,Gravity.CENTER));
        });
        BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=4;
        wallpaper=BitmapFactory.decodeResource(ui.getResources(),FirstBoot.WALL[ui.style],opts);
        ImageView art=new ImageView(ui);art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setImageBitmap(wallpaper);preview.addView(art,ui.match());
        face=new ClockFace(ui);preview.addView(face,new FrameLayout.LayoutParams(1,1));
        lockTime=new TextClock(ui);lockTime.setIncludeFontPadding(false);lockTime.setLineSpacing(0,.84f);
        lockTime.setGravity(Gravity.CENTER);lockTime.setLetterSpacing(-.045f);
        preview.addView(lockTime,new FrameLayout.LayoutParams(-1,-2));
        date=new TextClock(ui);date.setGravity(Gravity.CENTER);
        date.setFormat12Hour("EEE, d MMMM");date.setFormat24Hour("EEE, d MMMM");
        date.setTextColor(-1);date.setShadowLayer(2,0,1,0x990c172c);
        preview.addView(date,new FrameLayout.LayoutParams(-1,-2));
        border=new View(ui);GradientDrawable line=ui.shape(Color.TRANSPARENT,11);
        line.setStroke(dp(1.35f),0xe0ffffff);border.setBackground(line);preview.addView(border,1,1);
        View handle=new View(ui);handle.setBackground(ui.shape(0xd0ffffff,5));
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp(54),dp(3),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin=dp(7);preview.addView(handle,lp);
        preview.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->position());
        preview.setOnTouchListener(this::drag);
        LinearLayout sheet=ui.column();
        GradientDrawable paper=ui.shape(PAPER,0);float r=dp(32);
        paper.setCornerRadii(new float[]{r,r,r,r,0,0,0,0});sheet.setBackground(paper);
        full.addView(sheet,new LinearLayout.LayoutParams(-1,0,1));
        View grip=new View(ui);grip.setBackground(ui.shape(0xffd0d2d7,6));
        LinearLayout.LayoutParams gripSize=new LinearLayout.LayoutParams(dp(38),dp(4));
        gripSize.gravity=Gravity.CENTER_HORIZONTAL;gripSize.topMargin=dp(9);sheet.addView(grip,gripSize);
        LinearLayout segments=ui.row();segments.setBackground(ui.shape(0xffe6e8ed,23));
        segments.setPadding(dp(3),dp(3),dp(3),dp(3));
        String[] names={"Часы","Шрифт","Цвет"};
        for(int i=0;i<3;i++){
            int n=i;tabs[i]=label(names[i],15,INK);ui.action(tabs[i],()->{tab=n;build();});
            ui.flex(segments,tabs[i],36,0);
        }
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,-2);
        sp.setMargins(dp(18),dp(13),dp(18),dp(5));sheet.addView(segments,sp);
        ScrollView scroll=new ScrollView(ui);scroll.setVerticalScrollBarEnabled(false);
        sheet.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        body=ui.column();scroll.addView(body);
        dialog.setContentView(full);
        dialog.setOnDismissListener(x->{ui.editor=null;if(ui.shortcut&&!ui.isChangingConfigurations())ui.finish();});
    }
    private void bodyInset(int bottom){
        if(body!=null)body.setPadding(dp(18),dp(7),dp(18),dp(13)+bottom);
    }
    void open(){dialog.show();dialog.getWindow().setLayout(-1,-1);build();}
    void close(){dialog.setOnDismissListener(null);dialog.dismiss();}
    void state(Bundle out){
        out.putBoolean("editing",lock);out.putString("edDial",d.encode());
        out.putInt("edWeight",lockWeight);out.putInt("edSize",lockSize);out.putInt("edTab",tab);
    }
    void restore(Bundle in){
        d=ClockDesign.read(in.getString("edDial"),ui.appearance);
        lockSize=in.getInt("edSize");lockWeight=in.getInt("edWeight");tab=in.getInt("edTab");build();
    }
    private void accept(){
        // Editing a draft must not apply its colors to the current wallpaper.
        if(ui.shortcut||ui.isCurrentStyle()){
            try{
                FirstBoot.applyClock(ui,ui.style,ui.accentHex,lockSize,lockWeight,d);
            }catch(Exception e){ui.toast("Не удалось сохранить часы");return;}
        }else ui.toast("Часы сохранятся при применении темы");
        ui.dial=d;ui.clock=lockSize;ui.weight=lockWeight;ui.refresh();dialog.dismiss();
    }
    static void lockStyle(TextClock time,ClockDesign d,int weight,int size){
        int width=Math.min(size==0?120:151,d.lockWidth);
        time.setTextColor(d.lockColor);
        time.setTypeface(Typeface.create(Typeface.DEFAULT,weight,d.italic==1));
        time.setFontVariationSettings("'wght' "+weight+", 'wdth' "+width+
            ", 'ROND' "+(d.rounded*100)+", 'slnt' "+(-10*d.italic));
        time.setTextScaleX(.55f+width*.0045f);
    }
    private float fromX,fromY;
    private int x,y,availableX,availableY;
    private boolean drag(View view,MotionEvent ev){
        if(lock)return false;
        switch(ev.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                fromX=ev.getX();fromY=ev.getY();x=d.x;y=d.y;
                border.setAlpha(.65f);break;
            case MotionEvent.ACTION_MOVE:
                d.x=ui.clamp(x+Math.round(100*(ev.getX()-fromX)/Math.max(1,availableX)),0,100);
                d.y=ui.clamp(y+Math.round(100*(ev.getY()-fromY)/Math.max(1,availableY)),0,100);
                position();break;
            default:border.setAlpha(1);
        }
        return true;
    }
    private void place(View v,int x,int y,int w,int h){
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(w,h);
        p.leftMargin=x;p.topMargin=y;v.setLayoutParams(p);
    }
    private void position(){
        int width=preview.getWidth(),height=preview.getHeight();
        if(width<=1||height<=1)return;
        date.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,width*.045f);
        int pad=width/26,top=height/15;
        if(lock){
            int h=lockSize==1?(int)(width*1.07f):width/3;
            top+=height/18;
            place(date,0,top,width,width/14);
            top+=width/12;
            place(lockTime,0,top,width,h);
            lockTime.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,width*(lockSize==1?.465f:.263f));
            place(border,pad,top,width-pad*2,h);
        }else{
            int usable=width-2*pad,w=usable*d.width/100,h=usable*d.height/100;
            availableX=usable-w;availableY=Math.max(1,Math.min(usable,height-h-width));
            int left=pad+availableX*d.x/100;
            top+=availableY*d.y/100;
            int extra=Math.min(pad/2,w/12);
            place(date,left,top,w,width/14);top+=width/10;
            place(face,left,top,w,h);
            place(border,left-extra,top-extra,w+extra*2,h+extra*2);
        }
    }
    private void update(){
        face.setVisibility(lock?View.GONE:View.VISIBLE);
        lockTime.setVisibility(lock?View.VISIBLE:View.GONE);
        if(lock){
            date.setTextColor(-1);
            lockTime.setFormat12Hour(lockSize==1?"hh\nmm":"h:mm");
            lockTime.setFormat24Hour(lockSize==1?"HH\nmm":"HH:mm");
            lockStyle(lockTime,d,lockWeight,lockSize);
        }else{
            date.setTextColor(d.color);
            boolean glass=ui.glassEnabled&&Looks.glass(ui.appearance);
            face.configure(d,glass?wallpaper:null,glass);
        }
        position();
        for(Runnable r:updates)r.run();
    }
    private void build(){
        updates.clear();body.removeAllViews();
        ((ScrollView)body.getParent()).scrollTo(0,0);
        for(int i=0;i<2;i++){
            boolean active=lock==(i==1);
            targets[i].setBackground(active?ui.shape(0xff494c54,19):null);
            targets[i].setSelected(active);
        }
        for(int i=0;i<3;i++){
            tabs[i].setBackground(i==tab?ui.shape(-1,20):null);
            tabs[i].setSelected(i==tab);tabs[i].setTextColor(i==tab?BLUE:0xff60636b);
        }
        if(!lock){
            if(tab==0){
                samples(false);
                slider("Ширина",25,96,d.width,1,n->d.width=n);
                slider("Высота",8,75,d.height,1,n->d.height=n);
                note("Перемещайте часы пальцем на экране выше");
            }else if(tab==1){
                samples(true);
                slider("Толщина",200,800,d.weight,10,n->d.weight=n);
                slider("Ширина",25,96,d.width,1,n->d.width=n);
                slider("Высота",8,75,d.height,1,n->d.height=n);
            }else{
                boolean glass=ui.glassEnabled&&Looks.glass(ui.appearance);
                options(new String[]{"Цвет","Градиент","Стекло","Слой"},()->d.effect,n->d.effect=n,glass?-1:2);
                slider("Плотность",20,100,d.opacity,1,n->d.opacity=n);
                colors("Часы",0);colors("Минуты",1);
                if(!glass)note("Для эффекта стекла включите стекло в темах");
            }
        }else{
            if(tab==0){
                options(new String[]{"В строку","Крупные"},()->lockSize,n->{lockSize=n;build();},-1);
                slider("Ширина",25,lockSize==1?151:120,d.lockWidth,1,n->d.lockWidth=n);
                slider("Толщина",200,800,lockWeight,50,n->lockWeight=n);
                note("При уведомлениях система может уменьшить часы");
            }else if(tab==1){
                options(new String[]{"Прямые","Округлые"},()->d.rounded,n->d.rounded=n,-1);
                options(new String[]{"Обычные","Курсив"},()->d.italic,n->d.italic=n,-1);
                slider("Толщина",200,800,lockWeight,50,n->lockWeight=n);
                slider("Ширина",25,lockSize==1?151:120,d.lockWidth,1,n->d.lockWidth=n);
            }else{
                colors("Цвет",2);
                options(new String[]{"Из темы","Акцент"},()->d.lockColor==-1?0:d.lockColor==ui.accent?1:-1,n->d.lockColor=n==0?-1:ui.accent,-1);
                note("LineageOS адаптирует оттенок к фону блокировки");
            }
        }
        update();
    }
    private void note(String text){
        TextView t=ui.txt(text,12,420,0xff656a72);
        t.setGravity(Gravity.CENTER);ui.add(body,t,-2,6);
    }
    private void samples(boolean fonts){
        String[] names=fonts?new String[]{"Гротеск","Узкий","С засечками","Моно","Круглый","Точки","Пиксели","Сегменты"}:
            new String[]{"Классика","Вытянутые","Широкие","В два ряда","Антиква","Сдвиг"};
        HorizontalScrollView scroller=new HorizontalScrollView(ui);
        scroller.setHorizontalScrollBarEnabled(false);
        LinearLayout row=ui.row();scroller.addView(row);ui.add(body,scroller,84,0);
        for(int i=0;i<names.length;i++){
            int n=i;
            FrameLayout box=new FrameLayout(ui);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(78),dp(82));
            lp.leftMargin=i==0?0:dp(8);row.addView(box,lp);
            ClockDesign sample=new ClockDesign();sample.preset(fonts?0:i);
            if(fonts)sample.family=i;
            sample.color=sample.minuteColor=INK;
            ClockFace f=new ClockFace(ui);f.sample("0536");f.configure(sample,null,false);
            int h=fonts?22:new int[]{17,43,23,46,16,43}[i];
            int w=!fonts&&i==3?35:!fonts&&i==5?44:57;
            FrameLayout.LayoutParams pos=new FrameLayout.LayoutParams(dp(w),dp(h),Gravity.TOP|Gravity.CENTER_HORIZONTAL);
            pos.topMargin=dp(6+(46-h)/2);box.addView(f,pos);
            TextView t=label(names[i],11,INK);box.addView(t,new FrameLayout.LayoutParams(-1,dp(28),Gravity.BOTTOM));
            ui.action(box,()->{if(fonts){d.family=n;update();}else{d.preset(n);build();}});
            updates.add(()->{
                boolean active=n==(fonts?d.family:d.layout);
                selected(box,active);
                t.setTextColor(active?BLUE:INK);
            });
            if(i==(fonts?d.family:d.layout))scroller.post(()->scroller.scrollTo(Math.max(0,box.getLeft()-dp(80)),0));
        }
    }
    private void selected(View v,boolean on){
        GradientDrawable bg=ui.shape(on?0xffe6eeff:0xffe9ebf0,16);
        if(on)bg.setStroke(dp(2),BLUE);
        v.setBackground(bg);v.setSelected(on);
    }
    private void options(String[] items,java.util.function.IntSupplier value,IntConsumer change,int disabled){
        LinearLayout row=ui.row();ui.add(body,row,44,5);
        for(int i=0;i<items.length;i++){
            int n=i;TextView v=label(items[i],14,INK);
            ui.flex(row,v,44,i==0?0:5);
            ui.action(v,()->{change.accept(n);update();});
            if(n==disabled){v.setEnabled(false);v.setAlpha(.38f);}
            updates.add(()->{
                boolean on=n==value.getAsInt();selected(v,on);v.setTextColor(on?BLUE:INK);
            });
        }
    }
    private void slider(String name,int min,int max,int value,int step,IntConsumer change){
        LinearLayout row=ui.row();
        TextView label=label(name,14,INK);label.setGravity(Gravity.CENTER_VERTICAL);row.addView(label,dp(83),dp(40));
        SeekBar bar=new SeekBar(ui);
        bar.setContentDescription(name);bar.setMax((max-min)/step);bar.setProgress((value-min)/step);
        bar.setProgressTintList(ColorStateList.valueOf(BLUE));bar.setThumbTintList(ColorStateList.valueOf(BLUE));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(0xffd0d4de));ui.flex(row,bar,44,0);
        TextView count=label(""+Math.min(value,max),14,INK);row.addView(count,dp(34),dp(40));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int n,boolean user){
                int actual=min+n*step;count.setText(""+actual);change.accept(actual);update();
            }
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){}
        });
        ui.add(body,row,44,2);
    }
    private void colors(String name,int part){
        LinearLayout line=ui.row();ui.add(body,line,46,4);
        TextView title=label(name,14,INK);title.setGravity(Gravity.CENTER_VERTICAL);
        line.addView(title,dp(66),dp(40));
        HorizontalScrollView scroller=new HorizontalScrollView(ui);
        scroller.setHorizontalScrollBarEnabled(false);
        LinearLayout row=ui.row();scroller.addView(row);ui.flex(line,scroller,46,0);
        TextView custom=label("+",23,Color.WHITE);
        custom.setShadowLayer(dp(2),0,1,0x99000000);
        custom.setContentDescription(name+" • свой цвет");
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(dp(36),dp(36));cp.rightMargin=dp(8);
        row.addView(custom,cp);
        ui.action(custom,()->ColorPicker.show(ui,name,part==0?d.color:part==1?d.minuteColor:d.lockColor,rgb->{
            if(part==0)d.color=rgb;else if(part==1)d.minuteColor=rgb;else d.lockColor=rgb;
            update();
        }));
        updates.add(()->{
            int current=part==0?d.color:part==1?d.minuteColor:d.lockColor;
            boolean found=false;
            for(int option:SWATCHES)if(current==option)found=true;
            GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{0xffff7e5d,0xffbc53ea,0xff527aff,0xff48d9b8});
            bg.setShape(GradientDrawable.OVAL);
            if(!found){bg.setColor(current);bg.setStroke(dp(3),BLUE);}
            custom.setBackground(bg);
        });
        for(int rgb:SWATCHES){
            View circle=new View(ui);
            circle.setContentDescription(name+" #"+ClockDesign.hex(rgb));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(36),dp(36));lp.rightMargin=dp(8);
            row.addView(circle,lp);
            ui.action(circle,()->{if(part==0)d.color=rgb;else if(part==1)d.minuteColor=rgb;else d.lockColor=rgb;update();});
            updates.add(()->{
                boolean active=rgb==(part==0?d.color:part==1?d.minuteColor:d.lockColor);
                GradientDrawable bg=ui.shape(rgb,24);
                bg.setStroke(dp(active?3:1),active?BLUE:0x10000000);
                circle.setBackground(bg);circle.setSelected(active);
            });
        }
    }
}
