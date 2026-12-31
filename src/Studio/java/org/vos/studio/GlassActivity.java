package org.vos.studio;

import org.vos.glass.Looks;

import android.app.*;
import org.vos.glass.SoftGlass;
import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.graphics.drawable.shapes.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.animation.*;
import android.widget.*;
import java.util.*;

abstract class GlassActivity extends Activity {
    int style,amount,accent,appearance;
    boolean glassEnabled,frosted,fromStudio;
    String accentHex;
    final SoftGlass.Scene light=new SoftGlass.Scene();
    @Override public boolean dispatchTouchEvent(MotionEvent event){
        light.touch(event);
        return super.dispatchTouchEvent(event);
    }
    final int white=0xffffffff, soft=0xd6ffffff;
    LinearLayout page;
    ImageView back;
    FrameLayout root;
    ScrollView scroll;
    int dp(float d){return Math.round(getResources().getDisplayMetrics().density*d);}
    int clamp(int x,int a,int b){return Math.max(a,Math.min(x,b));}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        appearance=clamp(FirstBoot.read(this,"vos_appearance",0),0,Looks.COUNT-1);
        frosted=FirstBoot.read(this,"vos_frosted",0)!=0;
        glassEnabled=FirstBoot.read(this,"vos_glass_enabled",1)!=0;
        style=FirstBoot.style(this);amount=clamp(FirstBoot.read(this,"vos_glass",75),0,100);
        if(this instanceof ControlActivity && new ComponentName(this,StudioActivity.class).equals(getCallingActivity())){
            String raw=getIntent().getStringExtra("org.vos.styleDraft");
            if(raw!=null)try{
                VtsTheme draft=VtsTheme.parse(raw);
                appearance=draft.appearance;style=draft.wallpaper;accentHex=draft.accent;
                amount=draft.glass;frosted=draft.frosted;glassEnabled=draft.glassEnabled;fromStudio=true;
            }catch(java.io.IOException ignored){}
        }
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setNavigationBarContrastEnforced(false);
        root=new FrameLayout(this);
        back=new ImageView(this);
        back.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(back,match());
        View dim=new View(this);
        root.addView(dim,match()); dim.setBackgroundColor(this instanceof ControlActivity?0x5704060e:0x61000b20);
        scroll=new ScrollView(this);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        scroll.setOnScrollChangeListener((v,x,y,ox,oy)->light.moved());
        root.addView(scroll,match());
        page=column();page.setGravity(Gravity.CENTER_HORIZONTAL);
        scroll.addView(page,new FrameLayout.LayoutParams(-1,-2));
        scroll.setOnApplyWindowInsetsListener((v,in)->{
            Insets cut=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            int margin=Math.max(dp(20),(getResources().getDisplayMetrics().widthPixels-dp(470))/2);
            if(this instanceof ControlActivity)
                margin=Math.max(margin,Math.round((getResources().getDisplayMetrics().widthPixels-cut.left-cut.right)*.084f));
            scroll.setPadding(cut.left,cut.top,cut.right,this instanceof StudioActivity?0:cut.bottom);
            scroll.setClipToPadding(true);
            int gap=this instanceof ControlActivity?clamp(getResources().getConfiguration().screenHeightDp/14-24,12,appearance==1?23:44):18;
            page.setPadding(margin,dp(gap),margin,dp(20));
            return in;
        });
        setContentView(root);
        backdrop();
        if(this instanceof ControlActivity || !android.animation.ValueAnimator.areAnimatorsEnabled())return;
        page.setAlpha(.15f);page.setScaleX(.94f);page.setScaleY(.94f);
        page.setTranslationY(dp(19));
        page.animate().translationY(0).alpha(1).scaleX(1).scaleY(1).setInterpolator(new PathInterpolator(.18f,.89f,.24f,1.04f)).setDuration(440).withEndAction(light::moved).start();
    }
    Bitmap source;
    int loaded=-1,blurPasses=-1;
    Bitmap middle;
    void backdrop(){
        if(accentHex==null)accentHex=FirstBoot.accent(this,style);
        accent=Color.parseColor(accentHex);
        light.style(appearance,accent);light.frosted(frosted);
        if(!glassEnabled||!Looks.glass(appearance)){
            light.solid();blurPasses=-1;middle=null;
            back.setImageDrawable(null);
            back.setBackgroundColor(appearance==1?
                Color.rgb(9+Color.red(accent)/14,9+Color.green(accent)/14,9+Color.blue(accent)/14):Looks.base(appearance));return;
        }
        back.setBackgroundColor(Color.TRANSPARENT);
        int passes=frosted?35-amount/5:Math.max(1,11-amount/9);
        if(loaded==style && passes==blurPasses){
            light.set(middle,amount);
            return;
        }
        if(loaded!=style){
            BitmapFactory.Options opts=new BitmapFactory.Options();
            opts.inSampleSize=8;
            source=BitmapFactory.decodeResource(getResources(),FirstBoot.WALL[style],opts);
            loaded=style;
        }
        blurPasses=passes;
        int[] rgb=this instanceof ControlActivity?getIntent().getIntArrayExtra("org.vos.ambient"):null;
        int width=getIntent().getIntExtra("org.vos.ambientWidth",72);
        boolean fromHome=rgb!=null&&width>0&&width<=192&&rgb.length>=width&&
                rgb.length%width==0&&rgb.length/width<=192;
        Bitmap base=fromHome?Bitmap.createBitmap(rgb,width,rgb.length/width,Bitmap.Config.ARGB_8888):
                Bitmap.createScaledBitmap(source,86,192,true);
        middle=SoftGlass.Scene.diffuse(base,passes);
        light.set(middle,amount);
        // The sheet is more diffused than the interior of a lens. No full-size offscreen bitmap.
        Bitmap far=SoftGlass.Scene.diffuse(middle,fromHome?13:24);
        back.setImageBitmap(far);
        ((BitmapDrawable)back.getDrawable()).setFilterBitmap(true);
    }
    FrameLayout.LayoutParams match(){return new FrameLayout.LayoutParams(-1,-1);}
    LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    TextView txt(CharSequence s,float size,int weight,int color){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        t.setTypeface(Typeface.create(appearance==2&&size>17?Typeface.MONOSPACE:Typeface.DEFAULT,weight,false));t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER_VERTICAL);t.setLetterSpacing(size>22?-.04f:-.01f);
        return t;
    }
    void add(LinearLayout parent,View child,int height,int gap){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,height<0?height:dp(height));
        lp.topMargin=dp(gap);parent.addView(child,lp);
    }
    void flex(LinearLayout parent,View child,int height,int left){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,height<0?height:dp(height),1);
        lp.leftMargin=dp(left);parent.addView(child,lp);
    }
    GradientDrawable shape(int color,float radius){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(radius));return g;
    }
    void lens(View v,int radius,int tint){v.setBackground(new SoftGlass(v,light,dp(radius),tint));}
    void action(View v, Runnable click){
        v.setOnClickListener(t->{t.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);click.run();});
        v.setOnTouchListener((view,e)->{
            int a=e.getActionMasked();
            if(!android.animation.ValueAnimator.areAnimatorsEnabled())return false;
            if(a==MotionEvent.ACTION_DOWN || a==MotionEvent.ACTION_MOVE){
                float x=Math.max(-1,Math.min(1,2*e.getX()/Math.max(1,view.getWidth())-1));
                float y=Math.max(-1,Math.min(1,2*e.getY()/Math.max(1,view.getHeight())-1));
                view.animate().scaleX(.94f+.055f*Math.abs(x)).scaleY(.94f+.055f*Math.abs(y))
                    .translationX(dp(4)*x).translationY(dp(4)*y)
                    .setInterpolator(new DecelerateInterpolator()).setDuration(a==MotionEvent.ACTION_DOWN?95:58).start();
            }
            if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL)view.animate().translationX(0).translationY(0).scaleX(1).scaleY(1).setDuration(400).setInterpolator(new OvershootInterpolator(2.15f)).withEndAction(light::moved).start();
            return false;
        });
    }
    void launch(Intent i){
        try{startActivity(i);}catch(Exception e){toast("Действие недоступно на этом устройстве");}
    }
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    TextView pill(String str,Runnable click){
        TextView t=txt(str,15,560,white);t.setGravity(Gravity.CENTER);lens(t,32,0);action(t,click);return t;
    }
    void requestHome(){launch(new Intent(Settings.ACTION_HOME_SETTINGS));}
}
