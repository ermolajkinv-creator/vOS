package org.vos.studio;
import org.vos.glass.LockLayout;

import android.animation.ValueAnimator;
import android.graphics.*;
import android.graphics.drawable.*;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import org.vos.glass.ClockDesign;
import org.vos.glass.ClockFace;
import org.vos.glass.Looks;

/** The two miniatures use the same live clock and design settings as the editor. */
final class StyleGallery {
    private final StudioActivity ui;
    private final TextView[] looks=new TextView[Looks.COUNT];
    private final ImageView[] samples=new ImageView[FirstBoot.WALL.length];
    private final HorizontalScrollView chooser;
    private final LinearLayout cards;
    private final Mini home,lock;
    private final TextView wallName;
    private final Bitmap[] art=new Bitmap[FirstBoot.WALL.length];
    private int selected=-1;
    private int dp(float v){return ui.dp(v);}
    private Bitmap art(int n){
        if(art[n]==null){
            BitmapFactory.Options opts=new BitmapFactory.Options();
            opts.inSampleSize=4;
            art[n]=BitmapFactory.decodeResource(ui.getResources(),FirstBoot.WALL[n],opts);
        }
        return art[n];
    }
    StyleGallery(StudioActivity u){
        ui=u;
        LinearLayout row=null;
        for(int i=0;i<looks.length;i++){
            int mode=i;
            if(i==0||i==4){
                row=ui.row();
                ui.add(ui.page,row,-2,i==0?14:6);
            }
            TextView t=looks[i]=ui.pill(Looks.name(i),()->choose(mode));
            t.setSingleLine(true);t.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,TypedValue.COMPLEX_UNIT_SP);
            t.setPadding(dp(4),0,dp(4),0);
            ui.flex(row,t,40,i==0||i==4?0:6);
        }
        int width=Math.min(148,Math.max(108,(ui.getResources().getConfiguration().screenWidthDp-62)/2));
        int height=Math.round(width*1.94f);
        cards=ui.row();cards.setGravity(Gravity.CENTER_HORIZONTAL);
        home=new Mini(false);lock=new Mini(true);
        for(Mini mini:new Mini[]{home,lock}){
            LinearLayout col=ui.column();
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            col.addView(mini,dp(width),dp(height));
            TextView label=ui.txt(mini.locked?"Блокировка":"Рабочий стол",14,550,ui.white);
            label.setGravity(Gravity.CENTER);
            label.setCompoundDrawablePadding(dp(6));
            Drawable pen=ui.getDrawable(android.R.drawable.ic_menu_edit).mutate();
            pen.setTint(ui.soft);pen.setBounds(0,0,dp(15),dp(15));
            label.setCompoundDrawables(null,null,pen,null);
            label.setSingleLine(true);label.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,2);
            ui.add(col,label,35,3);
            ui.action(col,()->ui.edit(mini.locked));
            col.setContentDescription(mini.locked?"Часы блокировки":"Часы на столе");
            col.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            mini.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            ui.flex(cards,col,-2,mini.locked?10:0);
        }
        ui.add(ui.page,cards,-2,17);
        LinearLayout title=ui.row();
        ui.flex(title,ui.txt("Обои",17,600,ui.white),-2,0);
        wallName=ui.txt("",14,470,ui.soft);
        title.addView(wallName);ui.add(ui.page,title,30,3);
        chooser=new HorizontalScrollView(ui);
        chooser.setHorizontalScrollBarEnabled(false);
        LinearLayout strip=ui.row();chooser.addView(strip);
        for(int i=0;i<samples.length;i++){
            int n=i;
            ImageView sample=samples[i]=new ImageView(ui);
            sample.setScaleType(ImageView.ScaleType.CENTER_CROP);
            sample.setImageBitmap(art(i));
            sample.setBackground(ui.shape(0xff17191f,15));
            sample.setClipToOutline(true);
            sample.setContentDescription("Обои «"+FirstBoot.NAMES[i]+"»");
            ui.action(sample,()->{
                ui.style=n;ui.themeName=FirstBoot.NAMES[n];ui.accentHex="#"+FirstBoot.COLORS[n];
                ui.refresh();
            });
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(51),dp(74));
            lp.leftMargin=i==0?0:dp(8);strip.addView(sample,lp);
        }
        ui.add(ui.page,chooser,78,6);
    }
    private void choose(int mode){
        if(mode==ui.appearance||ui.busy)return;
        ui.appearance=mode;ui.dial=ClockDesign.defaults(mode);
        ui.lockRefraction=VtsTheme.DEFAULT_REFRACTION;
        ui.lockDial=mode==Looks.GLASS?LockLayout.defaults():null;
        ui.style=Looks.wallpaper(mode);ui.themeName=FirstBoot.NAMES[ui.style];
        ui.accentHex="#"+FirstBoot.COLORS[ui.style];ui.weight=Looks.weight(mode);
        ui.refresh();
    }
    void update(){
        for(int i=0;i<looks.length;i++)ui.select(looks[i],i==ui.appearance);
        wallName.setText(FirstBoot.NAMES[ui.style]);
        for(int i=0;i<samples.length;i++){
            boolean active=ui.style==i;
            samples[i].setSelected(active);
            if(active){
                GradientDrawable outline=ui.shape(0x00000000,15);
                outline.setStroke(dp(2.4f),ui.white);samples[i].setForeground(outline);
            }else samples[i].setForeground(null);
        }
        boolean changed=selected!=ui.style;
        boolean animate=selected>=0&&changed&&ValueAnimator.areAnimatorsEnabled();
        selected=ui.style;
        if(changed)chooser.post(()->{
            ImageView item=samples[ui.style];
            int x=Math.max(0,item.getLeft()-(chooser.getWidth()-item.getWidth())/2);
            if(animate)chooser.smoothScrollTo(x,0);else chooser.scrollTo(x,0);
        });
        home.update();lock.update();
        if(animate){
            cards.animate().cancel();cards.setAlpha(.65f);cards.setScaleX(.969f);cards.setScaleY(.969f);
            cards.animate().alpha(1).scaleX(1).scaleY(1).setDuration(250).start();
        }
    }

    private final class Mini extends FrameLayout{
        final boolean locked;
        final ImageView image;
        final TextClock date,time;
        final ClockFace face;
        final ImageView[] apps;
        final int[] icons={R.drawable.ic_clock,R.drawable.ic_camera,R.drawable.ic_music,R.drawable.ic_control_gear,
                R.drawable.ic_link,R.drawable.ic_battery,R.drawable.ic_moon,R.drawable.ic_location,R.drawable.ic_control_headphones,R.drawable.ic_theme};
        final int[] real={0xff2354ac,0xffcd6c43,0xffa73468,0xff6d8294,0xff405d7a,0xff109374,0xff91459f,0xff3378bc,0xffb86a3b,0xff5d49bc};
        Mini(boolean lock){
            super(ui);locked=lock;
            setBackground(ui.shape(0xff141923,23));setClipToOutline(true);
            GradientDrawable edge=ui.shape(0,23);edge.setStroke(dp(1),0x38ffffff);setForeground(edge);
            image=new ImageView(ui);image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            addView(image,ui.match());
            date=new TextClock(ui);date.setGravity(Gravity.CENTER);
            date.setFormat12Hour("EEE, d MMMM");date.setFormat24Hour("EEE, d MMMM");
            date.setShadowLayer(dp(1.3f),0,1,0x99000000);
            date.setSingleLine(true);addView(date);
            time=new TextClock(ui);time.setIncludeFontPadding(false);time.setGravity(Gravity.CENTER);
            time.setLetterSpacing(-.045f);time.setLineSpacing(0,.84f);
            face=new ClockFace(ui);addView(face);
            if(locked)addView(time);
            apps=new ImageView[locked?2:icons.length];
            for(int i=0;i<apps.length;i++){
                ImageView v=apps[i]=new ImageView(ui);
                v.setImageResource(locked?(i==0?R.drawable.ic_flash:R.drawable.ic_camera):icons[i]);addView(v);
            }
            View handle=new View(ui);handle.setBackground(ui.shape(0xddffffff,4));
            FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp(41),dp(2),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
            lp.bottomMargin=dp(6);addView(handle,lp);
        }
        void update(){
            Bitmap bg=art(ui.style);image.setImageBitmap(bg);
            date.setTextColor(locked?ui.white:ui.dial.color);
            boolean system=locked&&(ui.lockDial==null||!ui.extendedClock);
            time.setVisibility(system?VISIBLE:GONE);face.setVisibility(system?GONE:VISIBLE);
            if(system){
                ClockEditor.lockStyle(time,ui.dial,ui.weight,ui.clock,
                        ui.glassEnabled&&ui.lockDial!=null&&ui.lockDial.effect==2,ui.lockRefraction);
                time.setFormat24Hour(ui.clock==1?"HH\nmm":"HH:mm");
                time.setFormat12Hour(ui.clock==1?"hh\nmm":"h:mm");
                time.setShadowLayer(4,0,1,0x50000000);
            }else{
                boolean glass=ui.glassEnabled&&(locked||Looks.glass(ui.appearance));
                face.setRefraction(locked?ui.lockRefraction:VtsTheme.DEFAULT_REFRACTION);
                face.configure(locked?ui.lockDial:ui.dial,glass?bg:null,glass);
            }
            int mode=ui.appearance;
            boolean night=mode==2||mode==3||mode==5||mode==6;
            int ground=night?Looks.base(mode):mix(ui.accent,Color.WHITE,.79f);
            int ink=night?(mode==2?0xffeeeeee:ui.accent):mix(ui.accent,Color.BLACK,.50f);
            for(int i=0;i<apps.length;i++){
                ImageView v=apps[i];
                float radius=mode==2||mode==6?18:mode==5?3:mode==3?6:7;
                v.setBackground(ui.shape(locked?0x6a55565c:ui.themed.isChecked()?ground:real[i],locked?18:radius));
                v.setColorFilter(locked||!ui.themed.isChecked()?ui.white:ink);
            }
            requestLayout();
        }
        private int mix(int a,int b,float f){
            return Color.rgb((int)(Color.red(a)*(1-f)+Color.red(b)*f),
                    (int)(Color.green(a)*(1-f)+Color.green(b)*f),
                    (int)(Color.blue(a)*(1-f)+Color.blue(b)*f));
        }
        private void place(View view,int x,int y,int w,int h){
            FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)view.getLayoutParams();
            if(p.leftMargin==x&&p.topMargin==y&&p.width==w&&p.height==h)return;
            p.leftMargin=x;p.topMargin=y;p.width=w;p.height=h;view.setLayoutParams(p);
        }
        @Override protected void onMeasure(int ws,int hs){
            int w=MeasureSpec.getSize(ws),h=MeasureSpec.getSize(hs);
            if(w>0&&h>0){
                date.setTextSize(TypedValue.COMPLEX_UNIT_PX,w*.054f);
                if(locked&&ui.extendedClock&&ui.lockDial!=null){
                    Rect frame=LockLayout.bounds(ui.lockDial,w,h);
                    date.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
                    place(date,w/13,h/19,w-w/9,w/13);
                    place(face,frame.left,frame.top,frame.width(),frame.height());
                }else if(locked){
                    boolean large=ui.clock==1;
                    int th=large?w*88/100:w/4;
                    int top=large?h*49/100-th/2:h/16, left=large?0:w/21;
                    date.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
                    place(date,w/13,large?h/19:top+th,w-w/9,w/13);
                    time.setGravity(large?Gravity.CENTER:Gravity.START|Gravity.CENTER_VERTICAL);
                    time.setTextSize(TypedValue.COMPLEX_UNIT_PX,w*(large?.47f:.185f));
                    place(time,left,top,w-left,th);
                }else{
                    ClockDesign d=ui.dial;
                    int usable=w*93/100,dw=usable*d.width/100,dh=usable*d.height/100;
                    int x=(w-usable)/2+(usable-dw)*d.x/100;
                    int y=h/14+Math.max(1,Math.min(usable,h-w-dh))*d.y/100;
                    place(date,x,y,dw,w/12);
                    place(face,x,y+w/12,dw,dh);
                }
                int cols=locked?2:ui.columns,side=locked?w/7:Math.min(w/7,w*3/(4*cols));

                for(int i=0;i<apps.length;i++){
                    ImageView v=apps[i];boolean dock=!locked&&i>=6;
                    int shown=(!locked&&!dock&&i>=cols)?GONE:VISIBLE;
                    if(v.getVisibility()!=shown)v.setVisibility(shown);
                    int count=dock?4:cols, pos=dock?i-6:i;
                    int x=locked?(i==0?w/14:w-w/14-side):((pos*2+1)*w/count-side)/2;
                    int y=h-side-(locked?h/11:dock?h/12:h/4);
                    int pad=side/5;
                    if(v.getPaddingLeft()!=pad)v.setPadding(pad,pad,pad,pad);
                    place(v,x,y,side,side);
                }
            }
            super.onMeasure(ws,hs);
        }
    }
}
