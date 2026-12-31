package org.vos.studio;
import org.vos.glass.LockLayout;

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
import org.vos.glass.ClockFont;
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
    private final FrameBorder border;
    private final ClockHandles handles=new ClockHandles();
    private SeekBar widthBar,heightBar,xBar,yBar;
    private boolean moving;
    private float nativeStart;private int nativeWidth;
    private final ArrayList<Runnable> updates=new ArrayList<>();
    // The system clock axes belong to the existing home recipe. A free lock clock
    // has its own draft and survives switching between the two clock sources.
    private ClockDesign d,homeDraft,lockDraft;
    private int tab,lockSize,lockWeight,refraction;
    private boolean visitedLock;
    private boolean lock,custom,saving;
    private final FrameLayout savingMask;
    private boolean freeLock(){return lock&&custom&&ui.extendedClock;}
    private boolean canGlass(){return ui.glassEnabled&&(freeLock()||Looks.glass(ui.appearance));}
    private ClockDesign copy(ClockDesign design){return ClockDesign.read(design.encode(),ui.appearance);}
    private int dp(float v){return ui.dp(v);}
    private TextView label(String name,int size,int color){
        TextView t=ui.txt(name,size,560,color);
        t.setGravity(Gravity.CENTER);t.setSingleLine();
        t.setAutoSizeTextTypeUniformWithConfiguration(10,size,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        return t;
    }
    ClockEditor(StudioActivity u,boolean editingLock){
        ui=u;lock=visitedLock=editingLock;refraction=u.lockRefraction;homeDraft=copy(u.dial);
        custom=u.lockDial!=null&&(u.extendedClock||u.lockDial.effect==2);lockDraft=u.lockDial!=null?copy(u.lockDial):null;
        d=freeLock()?lockDraft:homeDraft;
        lockSize=u.clock;lockWeight=u.weight;
        dialog=new Dialog(u,android.R.style.Theme_Material_NoActionBar);
        Window w=dialog.getWindow();w.setDecorFitsSystemWindows(false);
        w.setNavigationBarContrastEnforced(false);
        LinearLayout full=ui.column();full.setGravity(Gravity.CENTER_HORIZONTAL);
        full.setBackgroundColor(0xff101114);
        full.setOnApplyWindowInsetsListener((v,in)->{
            Insets cut=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            full.setPadding(cut.left,cut.top,cut.right,cut.bottom);
            return in;
        });
        LinearLayout head=ui.row();
        head.setPadding(dp(13),0,dp(13),0);
        TextView cancel=label("Отмена",15,-1);
        ui.action(cancel,dialog::cancel);head.addView(cancel,dp(73),dp(44));
        TextView reset=label("Сбросить",14,0xffc1c4cb);
        ui.action(reset,()->{
            ClockDesign def=ClockDesign.defaults(ui.appearance);
            if(freeLock()){lockDraft=copy(LockLayout.defaults());refraction=VtsTheme.DEFAULT_REFRACTION;}
            else if(lock){
                refraction=VtsTheme.DEFAULT_REFRACTION;lockSize=1;lockWeight=400;d.lockColor=def.lockColor;
                d.rounded=def.rounded;d.italic=def.italic;d.lockWidth=def.lockWidth;
            }else{
                def.lockWidth=d.lockWidth;def.italic=d.italic;def.rounded=d.rounded;def.lockColor=d.lockColor;
                homeDraft=def;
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
            ui.action(targets[i],()->{lock=next;visitedLock|=next;build();});
            ui.flex(switcher,targets[i],34,0);
        }
        full.addView(switcher,new LinearLayout.LayoutParams(Math.min(dp(310),ui.getResources().getDisplayMetrics().widthPixels-dp(24)),-2));
        LinearLayout work=ui.column();
        android.content.res.Configuration config=ui.getResources().getConfiguration();
        boolean wide=config.screenWidthDp>config.screenHeightDp;
        if(wide)work.setOrientation(LinearLayout.HORIZONTAL);
        full.addView(work,new LinearLayout.LayoutParams(-1,0,1));
        FrameLayout stage=new FrameLayout(ui);
        work.addView(stage,wide?new LinearLayout.LayoutParams(0,-1,.83f):new LinearLayout.LayoutParams(-1,0,1.3f));
        preview=new FrameLayout(ui);
        preview.setBackground(ui.shape(0xff172440,26));preview.setClipToOutline(true);
        stage.addView(preview,new FrameLayout.LayoutParams(1,1,Gravity.CENTER));
        stage.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            android.util.DisplayMetrics screen=ui.getResources().getDisplayMetrics();
            float ratio=Math.min(screen.widthPixels,screen.heightPixels)/(float)Math.max(screen.widthPixels,screen.heightPixels);
            int h=Math.max(1,b-t-dp(24)),width=Math.max(1,Math.min(r-l-dp(30),Math.round(h*ratio)));
            h=Math.max(1,Math.round(width/ratio));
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
        date.setSingleLine(true);date.setTextColor(-1);date.setShadowLayer(2,0,1,0x990c172c);
        preview.addView(date,new FrameLayout.LayoutParams(-1,-2));
        border=new FrameBorder();preview.addView(border,ui.match());
        View handle=new View(ui);handle.setBackground(ui.shape(0xd0ffffff,5));
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp(54),dp(3),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin=dp(7);preview.addView(handle,lp);
        preview.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->position());
        preview.setOnTouchListener(this::drag);
        LinearLayout sheet=ui.column();
        GradientDrawable paper=ui.shape(PAPER,0);float r=dp(32);
        paper.setCornerRadii(new float[]{r,r,r,r,0,0,0,0});sheet.setBackground(paper);
        work.addView(sheet,wide?new LinearLayout.LayoutParams(0,-1,1.17f):new LinearLayout.LayoutParams(-1,0,1));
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
        body=ui.column();body.setPadding(dp(18),dp(7),dp(18),dp(13));scroll.addView(body);
        FrameLayout window=new FrameLayout(ui);window.addView(full,ui.match());
        savingMask=new FrameLayout(ui);savingMask.setClickable(true);savingMask.setFocusableInTouchMode(true);
        savingMask.setBackgroundColor(0x69000000);savingMask.setVisibility(View.GONE);
        ProgressBar spinner=new ProgressBar(ui);spinner.setContentDescription("Сохранение часов");
        savingMask.addView(spinner,new FrameLayout.LayoutParams(dp(46),dp(46),Gravity.CENTER));
        window.addView(savingMask,ui.match());dialog.setContentView(window);
        dialog.setOnDismissListener(x->{ui.editor=null;if(ui.shortcut&&!ui.isChangingConfigurations())ui.finish();});
    }
    void open(){dialog.show();dialog.getWindow().setLayout(-1,-1);build();}
    void close(){dialog.setOnDismissListener(null);dialog.dismiss();}
    void state(Bundle out){
        out.putBoolean("editing",lock);out.putString("edDial",homeDraft.encode());
        out.putBoolean("edCustom",custom);out.putBoolean("edVisited",visitedLock);
        out.putInt("edRefraction",refraction);
        out.putInt("edScroll",((ScrollView)body.getParent()).getScrollY());
        if(lockDraft!=null)out.putString("edLockDial",lockDraft.encode());
        out.putInt("edWeight",lockWeight);out.putInt("edSize",lockSize);out.putInt("edTab",tab);
    }
    void restore(Bundle in){
        homeDraft=ClockDesign.read(in.getString("edDial"),ui.appearance);
        if(in.containsKey("edLockDial"))lockDraft=ClockDesign.read(in.getString("edLockDial"),ui.appearance);
        refraction=in.getInt("edRefraction",refraction);visitedLock=in.getBoolean("edVisited",lock);
        custom=in.getBoolean("edCustom",custom)&&lockDraft!=null;
        lockSize=in.getInt("edSize");lockWeight=in.getInt("edWeight");tab=in.getInt("edTab");build();
        ScrollView scroll=(ScrollView)body.getParent();
        scroll.post(()->scroll.scrollTo(0,in.getInt("edScroll")));
    }
    private void accept(){
        if(saving)return;
        final ClockDesign home=copy(homeDraft),customLock=custom?copy(lockDraft):null;
        final int size=lockSize,weight=lockWeight,style=ui.style,bend=refraction;
        final boolean updateLock=visitedLock;
        final String accent=ui.accentHex;
        if(!ui.shortcut&&!ui.isCurrentStyle()){
            ui.toast("Часы сохранятся при применении темы");
            finish(home,customLock,size,weight);
            return;
        }
        saving=true;dialog.setCancelable(false);savingMask.setVisibility(View.VISIBLE);savingMask.requestFocus();
        new Thread(()->{
            String error=null;
            try{
                if(updateLock)FirstBoot.applyClock(ui,style,accent,size,weight,home,customLock,bend);
                else FirstBoot.applyHome(ui,home);
            }catch(SecurityException ex){
                error=customLock!=null?"Для часов нужна встроенная версия в прошивке":"Нет доступа к системным часам";
            }catch(Exception ex){error="Не удалось сохранить часы";}
            final String message=error;
            ui.runOnUiThread(()->{
                if(ui.isDestroyed()||ui.isFinishing()||!dialog.isShowing())return;
                saving=false;dialog.setCancelable(true);savingMask.setVisibility(View.GONE);
                if(message!=null){ui.toast(message);return;}
                finish(home,customLock,size,weight);
            });
        },"vOS-clock").start();
    }
    private void finish(ClockDesign home,ClockDesign customLock,int size,int weight){
        ui.dial=home;ui.lockDial=customLock;ui.lockRefraction=refraction;ui.clock=size;ui.weight=weight;
        ui.refresh();dialog.dismiss();
    }
    static void lockStyle(TextView time,ClockDesign d,int weight,int size,boolean glass,int strength){
        int width=Math.min(size==0?120:151,d.lockWidth);
        time.setTextColor(d.lockColor);
        time.setTypeface(ClockFont.system(time.getContext(),weight,width,LockState.roundAxis(d.rounded,glass,strength),d.italic));
        time.setLetterSpacing(0);
        time.setLineSpacing(0,.855f);
    }
    private final class FrameBorder extends View {
        final RectF rect=new RectF();
        final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        FrameBorder(){super(ui);}
        void frame(int left,int top,int width,int height){
            rect.set(left,top,left+width,top+height);invalidate();
        }
        private void knob(Canvas c,float x,float y,int edge){
            boolean active=handles.mode==edge||handles.mode==ClockHandles.PINCH;
            int r=dp(active?5:4);
            pen.setColor(0x70000000);c.drawCircle(x,y,r+dp(1),pen);
            pen.setColor(Color.WHITE);c.drawCircle(x,y,r,pen);
            pen.setColor(active?BLUE:0xff468cff);c.drawCircle(x,y,r*.58f,pen);
        }
        @Override protected void onDraw(Canvas c){
            pen.setStyle(Paint.Style.STROKE);
            if(freeLock()&&moving){
                pen.setStrokeWidth(Math.max(1,dp(.8f)));pen.setColor(0xb281bcff);
                if(d.x==50)c.drawLine(rect.centerX(),0,rect.centerX(),getHeight(),pen);
                if(d.y==50)c.drawLine(0,rect.centerY(),getWidth(),rect.centerY(),pen);
            }
            pen.setColor(0x55000000);pen.setStrokeWidth(dp(2.2f));
            c.drawRoundRect(rect,dp(11),dp(11),pen);
            pen.setColor(0xeaffffff);pen.setStrokeWidth(dp(1.2f));
            c.drawRoundRect(rect,dp(11),dp(11),pen);
            if(lock&&!freeLock())return;
            pen.setStyle(Paint.Style.FILL);
            knob(c,rect.left,rect.centerY(),ClockHandles.LEFT);
            knob(c,rect.right,rect.centerY(),ClockHandles.RIGHT);
            knob(c,rect.centerX(),rect.top,ClockHandles.TOP);
            knob(c,rect.centerX(),rect.bottom,ClockHandles.BOTTOM);
            if(handles.mode!=ClockHandles.MOVE){
                String size=d.width+" × "+d.height;
                pen.setTextSize(dp(11));pen.setTextAlign(Paint.Align.CENTER);
                float half=pen.measureText(size)/2+dp(8);
                float cx=Math.max(half,Math.min(getWidth()-half,rect.centerX()));
                float cy=rect.bottom+dp(22);
                if(cy>getHeight()-dp(14))cy=rect.top-dp(22);
                pen.setColor(0xe01a2130);
                c.drawRoundRect(cx-half,cy-dp(10),cx+half,cy+dp(10),dp(10),dp(10),pen);
                pen.setColor(Color.WHITE);
                c.drawText(size,cx,cy-(pen.ascent()+pen.descent())/2,pen);
            }
        }
    }

    private boolean drag(View view,MotionEvent ev){
        int action=ev.getActionMasked();
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
            moving=false;handles.mode=ClockHandles.MOVE;border.invalidate();return true;
        }
        int skip=action==MotionEvent.ACTION_POINTER_UP?ev.getActionIndex():-1;
        int a=skip==0?1:0,b=a+1;
        if(b==skip)b++;
        boolean pinch=b<ev.getPointerCount();
        float px=ev.getX(a),py=ev.getY(a),span=0;
        if(pinch){
            span=(float)Math.hypot(ev.getX(b)-px,ev.getY(b)-py);
            px=(px+ev.getX(b))/2;py=(py+ev.getY(b))/2;
        }
        if(lock&&!freeLock()){
            // FlexClock owns placement. Drag or pinch to change the wdth axis.
            int limit=lockSize==1?151:120;
            float input=pinch?span:px;
            if(action!=MotionEvent.ACTION_MOVE){
                nativeStart=input;nativeWidth=Math.min(d.lockWidth,limit);
            }else{
                int change=Math.round((input-nativeStart)*145/Math.max(1,view.getWidth()));
                int width=Math.max(25,Math.min(limit,nativeWidth+change));
                if(d.lockWidth!=width){
                    d.lockWidth=width;
                    if(widthBar!=null)widthBar.setProgress(width-25);
                    update();
                }
            }
            return true;
        }
        if(action==MotionEvent.ACTION_MOVE){
            moving=true;handles.move(d,px,py,span);
            if(xBar!=null)xBar.setProgress(d.x);
            if(yBar!=null)yBar.setProgress(d.y);
            if(widthBar!=null)widthBar.setProgress(d.width-ClockHandles.MIN_W);
            if(heightBar!=null)heightBar.setProgress(d.height-ClockHandles.MIN_H);
            position();
        }else{
            // Rebase after any pointer change so lifting one finger never jumps.
            RectF r=border.rect;
            int mode=pinch?ClockHandles.PINCH:action==MotionEvent.ACTION_DOWN?
                ClockHandles.hit(px-r.centerX(),py-r.centerY(),r.width()/2,r.height()/2,dp(17)):
                ClockHandles.MOVE;
            int w=preview.getWidth();
            int h=preview.getHeight();
            if(freeLock())handles.begin(d,mode,LockLayout.usable(w,h),LockLayout.vertical(w,h),px,py,span,true);
            else handles.begin(d,mode,w-2*(w/26),h-w,px,py,span);
            border.invalidate();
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
        date.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,width*(lock?.041f:.052f));
        int pad=width/26,top=height/15;
        if(freeLock()){
            Rect bounds=LockLayout.bounds(d,width,height);
            place(date,width/13,height/19,width-width/9,width/13);
            place(face,bounds.left,bounds.top,bounds.width(),bounds.height());
            border.frame(bounds.left,bounds.top,bounds.width(),bounds.height());
        }else if(lock){
            // Match the system clock region observed in portrait on Android 17.
            boolean large=lockSize==1;
            int h=large?Math.round(width*.88f):width/4;
            top=large?Math.round(height*.49f)-h/2:height/16;
            int left=large?0:width/21;
            place(date,width/13,large?height/19:top+h,width-width/9,width/13);
            place(lockTime,left,top,width-left,h);
            lockTime.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,width*(large?.47f:.185f));
            border.frame(pad,top,width-pad*2,h);
        }else{
            int usable=width-2*pad,w=usable*d.width/100,h=usable*d.height/100;
            int availableX=usable-w,availableY=Math.max(1,Math.min(usable,height-h-width));
            int left=pad+availableX*d.x/100;
            top+=availableY*d.y/100;
            int extra=Math.min(pad/2,w/12);
            place(date,left,top,w,width/14);top+=width/10;
            place(face,left,top,w,h);
            border.frame(left-extra,top-extra,w+extra*2,h+extra*2);
        }
    }
    private void update(){
        boolean system=lock&&!freeLock();
        border.setVisibility(system?View.GONE:View.VISIBLE);
        face.setVisibility(system?View.GONE:View.VISIBLE);
        lockTime.setVisibility(system?View.VISIBLE:View.GONE);
        date.setTextColor(lock?-1:d.color);
        date.setGravity(lock?Gravity.START|Gravity.CENTER_VERTICAL:Gravity.CENTER);
        if(system){
            lockTime.setGravity(lockSize==1?Gravity.CENTER:Gravity.START|Gravity.CENTER_VERTICAL);
            lockTime.setFormat12Hour(lockSize==1?"hh\nmm":"h:mm");
            lockTime.setFormat24Hour(lockSize==1?"HH\nmm":"HH:mm");
            lockStyle(lockTime,d,lockWeight,lockSize,custom&&ui.glassEnabled,refraction);
        }else{
            boolean glass=canGlass();
            face.setRefraction(freeLock()?refraction:VtsTheme.DEFAULT_REFRACTION);
            face.configure(d,glass?wallpaper:null,glass);
        }
        position();
        for(Runnable r:updates)r.run();
    }
    private void build(){
        d=freeLock()?lockDraft:homeDraft;
        updates.clear();body.removeAllViews();
        widthBar=heightBar=xBar=yBar=null;moving=false;handles.mode=ClockHandles.MOVE;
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
        if(lock)clockSource();
        if(!lock||freeLock()){
            if(tab==0){
                samples(false);
                dimensions();
                note("Передвигайте часы одним пальцем. Потяните за точки рамки или измените размер двумя пальцами.");
                if(freeLock()){
                    xBar=slider("Горизонталь",0,100,d.x,1,n->d.x=n);
                    yBar=slider("Вертикаль",0,100,d.y,1,n->d.y=n);
                }
            }else if(tab==1){
                samples(true);
                slider("Толщина",200,800,d.weight,10,n->d.weight=n);
                dimensions();
            }else{
                boolean glass=canGlass();
                options(new String[]{"Цвет","Градиент","Стекло","Слой"},()->d.effect,n->d.effect=n,glass?-1:2);
                if(freeLock()&&glass){
                    SeekBar bend=slider("Рефракция",0,100,refraction,1,n->refraction=n);
                    View row=(View)bend.getParent();
                    updates.add(()->row.setVisibility(d.effect==2?View.VISIBLE:View.GONE));
                }
                slider("Плотность",20,100,d.opacity,1,n->d.opacity=n);
                pairs();
                colors("Часы",0);colors("Минуты",1);
                if(!glass)note("Для эффекта стекла включите стекло в темах");
            }
        }else{
            if(tab==0){
                lockSamples();
                lockPresets();
                widthBar=slider("Ширина",25,lockSize==1?151:120,d.lockWidth,1,n->d.lockWidth=n);
                slider("Толщина",200,800,lockWeight,50,n->lockWeight=n);
                note("Проведите по часам влево или вправо, чтобы изменить ширину. Положение выбирает Android.");
            }else if(tab==1){
                options(new String[]{"Прямые","Округлые"},()->d.rounded,n->d.rounded=n,-1);
                options(new String[]{"Обычные","Курсив"},()->d.italic,n->d.italic=n,-1);
                slider("Толщина",200,800,lockWeight,50,n->lockWeight=n);
                widthBar=slider("Ширина",25,lockSize==1?151:120,d.lockWidth,1,n->d.lockWidth=n);
            }else{
                if(custom&&ui.glassEnabled)slider("Блики",0,100,refraction,1,n->refraction=n);
                colors("Цвет",2);
                options(new String[]{"Из темы","Акцент"},()->d.lockColor==-1?0:d.lockColor==ui.accent?1:-1,n->d.lockColor=n==0?-1:ui.accent,-1);
                note("LineageOS адаптирует оттенок к фону блокировки");
            }
        }
        update();
    }
    private void clockSource(){
        LinearLayout row=ui.row();
        row.setBackground(ui.shape(0xffe6e8ed,22));row.setPadding(dp(3),dp(3),dp(3),dp(3));
        ui.add(body,row,-2,0);
        for(int i=0;i<2;i++){
            boolean next=i==0,active=custom==next;
            String name=ui.extendedClock?(next?"Часы vOS":"Стандарт"):(next?"Стекло":"Заливка");
            TextView choice=label(name,14,active?-1:INK);
            choice.setSelected(active);
            if(active)choice.setBackground(ui.shape(BLUE,21));
            ui.action(choice,()->{
                if(custom==next)return;
                if(next&&lockDraft==null)lockDraft=copy(LockLayout.defaults());
                if(next&&!ui.extendedClock)lockDraft.effect=2;
                custom=next;build();
            });
            ui.flex(row,choice,40,0);
        }
        if(custom&&!ui.glassEnabled){
            TextView notice=ui.txt("Включите «Эффект стекла» в настройках темы.",13,500,0xff264778);
            notice.setBackground(ui.shape(0xffe7effe,14));notice.setPadding(dp(12),dp(8),dp(12),dp(8));
            notice.setGravity(Gravity.CENTER_VERTICAL);ui.add(body,notice,-2,7);
            ui.add(body,new View(ui),5,0);
        }
    }
    private void dimensions(){
        widthBar=slider("Ширина",ClockHandles.MIN_W,ClockHandles.MAX_W,d.width,1,n->d.width=n);
        heightBar=slider("Высота",ClockHandles.MIN_H,ClockHandles.MAX_H,d.height,1,n->d.height=n);
    }
    private void lockPresets(){
        String[] names={"Мягкие","Высокие","Тонкие","Плотные","Наклон","Компакт"};
        // Width, stroke, end cap, slant, large clock.
        int[][] styles={{83,400,1,0,1},{35,400,0,0,1},{88,200,1,0,1},
                {104,750,0,0,1},{92,550,1,1,1},{83,450,1,0,0}};
        HorizontalScrollView strip=new HorizontalScrollView(ui);
        strip.setHorizontalScrollBarEnabled(false);
        LinearLayout row=ui.row();strip.addView(row);ui.add(body,strip,88,9);
        for(int i=0;i<names.length;i++){
            int[] s=styles[i];
            FrameLayout box=new FrameLayout(ui);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(82),dp(85));
            lp.leftMargin=i==0?0:dp(8);row.addView(box,lp);
            TextView time=new TextView(ui);
            time.setText(s[4]==1?"14\n46":"14:46");
            time.setTypeface(ClockFont.get(ui,s[1],s[0],s[2]*100,s[3]));
            time.setTextColor(INK);time.setTextSize(s[4]==1?28:20);
            time.setIncludeFontPadding(false);time.setLineSpacing(0,.84f);time.setGravity(Gravity.CENTER);
            box.addView(time,new FrameLayout.LayoutParams(-1,dp(59),Gravity.TOP));
            TextView title=label(names[i],12,INK);
            box.addView(title,new FrameLayout.LayoutParams(-1,dp(26),Gravity.BOTTOM));
            ui.action(box,()->{
                d.lockWidth=s[0];lockWeight=s[1];d.rounded=s[2];d.italic=s[3];lockSize=s[4];
                int x=strip.getScrollX(),index=body.indexOfChild(strip);build();
                View next=body.getChildAt(index);
                if(next!=null)next.post(()->next.scrollTo(x,0));
            });
            updates.add(()->{
                boolean on=d.lockWidth==s[0]&&lockWeight==s[1]&&d.rounded==s[2]&&d.italic==s[3]&&lockSize==s[4];
                selected(box,on);title.setTextColor(on?BLUE:INK);
            });
        }
    }
    private void lockSamples(){
        LinearLayout row=ui.row();ui.add(body,row,79,2);
        for(int i=0;i<2;i++){
            int size=i;
            FrameLayout box=new FrameLayout(ui);
            ui.flex(row,box,79,i==0?0:10);
            String caption=i==0?"В строку":"Крупные";
            box.setContentDescription(caption);
            TextView time=new TextView(ui);
            time.setText(i==0?"09:41":"09\n41");time.setMaxLines(i+1);
            time.setIncludeFontPadding(false);time.setLineSpacing(0,.84f);
            time.setLetterSpacing(-.04f);time.setGravity(Gravity.CENTER);
            time.setAutoSizeTextTypeUniformWithConfiguration(12,i==0?30:34,1,android.util.TypedValue.COMPLEX_UNIT_DIP);
            FrameLayout.LayoutParams slot=new FrameLayout.LayoutParams(-1,dp(49),Gravity.TOP);
            slot.setMargins(dp(10),dp(6),dp(10),0);box.addView(time,slot);
            TextView title=label(caption,13,INK);
            box.addView(title,new FrameLayout.LayoutParams(-1,dp(26),Gravity.BOTTOM));
            ui.action(box,()->{if(lockSize!=size){lockSize=size;build();}});
            updates.add(()->{
                boolean on=lockSize==size;
                selected(box,on);title.setTextColor(on?BLUE:INK);
                lockStyle(time,d,lockWeight,size,custom&&ui.glassEnabled,refraction);
                time.setTextColor(on?0xff104bc1:0xff353947);
            });
        }
    }
    private void note(String text){
        TextView t=ui.txt(text,12,420,0xff656a72);
        t.setGravity(Gravity.CENTER);ui.add(body,t,-2,6);
    }
    private void samples(boolean fonts){
        String[] names=fonts?new String[]{"Мягкий","Прямой","С засечками","Моно","Круглый","Точки","Пиксели","Сегменты"}:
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
            int h=fonts?22:new int[]{17,46,23,46,16,43}[i];
            int w=!fonts&&i==3?29:!fonts&&i==5?44:!fonts&&i==1?50:57;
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
    private SeekBar slider(String name,int min,int max,int value,int step,IntConsumer change){
        LinearLayout row=ui.row();
        TextView label=label(name,14,INK);label.setGravity(Gravity.CENTER_VERTICAL);row.addView(label,dp(83),dp(40));
        SeekBar bar=new SeekBar(ui);
        bar.setContentDescription(name);bar.setMax((max-min)/step);bar.setProgress((value-min)/step);
        bar.setProgressTintList(ColorStateList.valueOf(BLUE));bar.setThumbTintList(ColorStateList.valueOf(BLUE));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(0xffd0d4de));ui.flex(row,bar,44,0);
        TextView count=label(""+Math.min(value,max),14,INK);row.addView(count,dp(34),dp(40));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int n,boolean user){
                int actual=min+n*step;count.setText(""+actual);
                if(user){change.accept(actual);update();}
            }
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){}
        });
        ui.add(body,row,44,2);return bar;
    }
    private void pairs(){
        int[][] palettes={{-1,0xff85c4ff},{0xffdbfffd,0xff58fff0},{0xfffff1d7,0xffffce94},
            {0xffffe5b3,0xffd5cdff},{0xffdfff96,0xffb2f957},{0xfffff4e3,0xffffaccb},{-1,0xffff5449}};
        String[] names={"Лёд","Неон","Янтарь","Сирень","Лайм","Роза","Коралл"};
        HorizontalScrollView list=new HorizontalScrollView(ui);
        list.setHorizontalScrollBarEnabled(false);
        LinearLayout row=ui.row();list.addView(row);ui.add(body,list,48,3);
        for(int i=0;i<palettes.length;i++){
            int hour=palettes[i][0],minute=palettes[i][1];
            LinearLayout chip=ui.row();chip.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(82),dp(42));
            lp.rightMargin=dp(7);row.addView(chip,lp);
            chip.setContentDescription("Пара цветов • "+names[i]);
            chip.addView(label("09:",18,hour),dp(32),-1);
            chip.addView(label("41",18,minute),dp(25),-1);
            ui.action(chip,()->{d.color=hour;d.minuteColor=minute;update();});
            updates.add(()->{
                boolean on=d.color==hour&&d.minuteColor==minute;
                GradientDrawable bg=ui.shape(0xff20242d,14);
                if(on)bg.setStroke(dp(3),BLUE);
                chip.setBackground(bg);chip.setSelected(on);
            });
        }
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
