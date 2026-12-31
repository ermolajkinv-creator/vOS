package org.vos.glass;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.*;
import android.view.View;

import java.time.LocalTime;

/** Scalable digit outlines for both live clocks and static design samples. */
public final class ClockFace extends View {
    private static final String NUMBERS = "0123456789";
    // Seven columns per glyph, eleven rows. Rounded pixels stay circular at every aspect.
    private static final int[][] DOT = {
        {28,54,99,99,99,99,99,99,99,54,28},
        {12,28,60,44,12,12,12,12,12,12,63},
        {62,99,3,3,6,12,24,48,96,96,127},
        {62,99,3,3,6,28,6,3,3,99,62},
        {6,14,30,54,102,102,102,127,6,6,6},
        {127,96,96,96,126,3,3,3,3,99,62},
        {30,48,96,96,124,102,99,99,99,54,28},
        {127,3,6,6,12,12,24,24,48,48,48},
        {62,99,99,99,54,28,54,99,99,99,62},
        {28,54,99,99,99,51,31,3,3,6,60}
    };

    private int layout, family, weight=400, effect, opacity=100;
    private int color=Color.WHITE, minuteColor=Color.WHITE;
    private boolean glass, shapesDirty=true, materialDirty=true, fontDirty=true;
    private Bitmap wall;
    private String fixed;
    private final int[] digits = {0,0,0,0};
    private int minute = -1;
    private boolean listening, windowAnchor;
    private int wallX,wallY,frameWidth,frameHeight;
    private final Rect crop=new Rect();
    /** Visible part of the sampled lock image, in decoded bitmap coordinates. */
    public void wallpaperCrop(Rect visible){
        if(visible==null)crop.setEmpty();else crop.set(visible);
        oldW=-1;
    }
    /** The Keyguard renderer draws directly into its host canvas. */
    public void anchorToSurface(int x,int y,int width,int height){
        wallX=x;wallY=y;frameWidth=width;frameHeight=height;
    }
    public void tick(){readClock();}
    public void anchorToWindow(){windowAnchor=true;}
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint type = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Path[] words = {new Path(),new Path()};
    private final Path glyph = new Path(), skeleton = new Path();
    private final RectF source = new RectF(), target = new RectF();
    private final Matrix move = new Matrix();
    private final int[] position = new int[2], parentPos = new int[2];
    private final Shader[] surface = new Shader[2];
    private BitmapShader transmitted, refracted;
    private Shader bevel;
    private int oldX,oldY,oldW,oldH;
    private DigitGlass optics;
    private float rim, bend=1, wake=1;
    private boolean lightDirty;
    public void setRefraction(int percent){
        float next=clamp(percent,0,100)/72f;
        if(next==bend)return;
        bend=next;
        oldW=-1; // re-anchor both the AGSL and Canvas wallpaper samples
        invalidate();
    }
    public void setWake(float progress){
        if(wake==progress)return;
        wake=progress;lightDirty=true;invalidate();
    }
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { readClock(); }
    };

    public ClockFace(Context context) {
        super(context);
        type.setTextSize(240);
        pen.setStrokeJoin(Paint.Join.ROUND);
        readClock();
    }

    /** Snapshot primitive properties so callers can edit one ClockDesign in place. */
    public void configure(ClockDesign design, Bitmap wallpaper, boolean glassEnabled) {
        int nextLayout=clamp(design.layout,0,5), nextFamily=clamp(design.family,0,7);
        int nextWeight=clamp(design.weight,200,800);
        if (nextLayout!=layout || nextFamily!=family || nextWeight!=weight) {
            layout=nextLayout;
            family=nextFamily;
            weight=nextWeight;
            fontDirty=shapesDirty=materialDirty=true;
        }
        if (color!=design.color || minuteColor!=design.minuteColor || effect!=design.effect ||
                glass!=glassEnabled || wall!=wallpaper) {
            color=design.color;
            minuteColor=design.minuteColor;
            if(effect!=design.effect||glass!=glassEnabled)shapesDirty=true;
            effect=design.effect;
            glass=glassEnabled;
            wall=wallpaper;
            materialDirty=true;
        }
        opacity=clamp(design.opacity,20,100);
        invalidate();
    }

    /** Null resumes the live clock. A fixed sample never subscribes to time broadcasts. */
    public void sample(String hhmm) {
        if (hhmm == null) {
            fixed=null;
            readClock();
        } else {
            String s=hhmm.replace(":","");
            if (s.length()==3) s="0"+s;
            if (s.length()!=4) return;
            int value=0;
            for (int i=0;i<4;i++) {
                int n=Character.digit(s.charAt(i),10);
                if (n<0) return;
                value=value*10+n;
            }
            if (value>2359 || value%100>=60) return;
            fixed=hhmm;
            setTime(value);
        }
        listen();
    }

    private void readClock() {
        if (fixed!=null) return;
        LocalTime time=LocalTime.now();
        setTime(time.getHour()*100+time.getMinute());
    }
    private void setTime(int value) {
        if (minute==value) return;
        minute=value;
        for (int i=3;i>=0;i--) {
            digits[i]=value%10;
            value/=10;
        }
        setContentDescription(""+digits[0]+digits[1]+":"+digits[2]+digits[3]);
        shapesDirty=true;
        invalidate();
    }
    private void listen() {
        boolean need=fixed==null && isAttachedToWindow() && isShown() && getWindowVisibility()==VISIBLE;
        if (need==listening) return;
        if (need) {
            IntentFilter f=new IntentFilter(Intent.ACTION_TIME_TICK);
            f.addAction(Intent.ACTION_TIME_CHANGED);
            f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            getContext().registerReceiver(changes,f,Context.RECEIVER_NOT_EXPORTED);
            readClock();
        } else getContext().unregisterReceiver(changes);
        listening=need;
    }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); listen(); }
    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        listen();
    }
    @Override protected void onDetachedFromWindow() {
        if (listening) getContext().unregisterReceiver(changes);
        listening=false;
        super.onDetachedFromWindow();
    }
    @Override protected void onSizeChanged(int w,int h,int ow,int oh) {
        shapesDirty=materialDirty=true;
    }
    private static int clamp(int x,int a,int b) { return Math.min(b,Math.max(a,x)); }
    private int strokeWeight() { return layout==2 ? Math.min(900,weight+150) : weight; }

    private void font(int w,int h) {
        int choice=family;
        String face=choice==1?"sans-serif-condensed":choice==2?"serif":
                choice==3?"monospace":"sans-serif";
        type.setTypeface(Typeface.create(Typeface.create(face,Typeface.NORMAL),strokeWeight(),false));
        if(family==0||family==1){
            float ratio=(layout==3?1.00f:layout==5?.74f:layout==0?.22f:.24f)*w/h;
            int width=clamp(Math.round(25+(ratio*800-176)/4.1f),25,151);
            type.setTypeface(ClockFont.get(getContext(),strokeWeight(),width,family==0?100:0,0));
        }
        type.setStrokeCap(Paint.Cap.ROUND);
        type.setStrokeJoin(Paint.Join.ROUND);
        type.setStrokeWidth(7f+.035f*(strokeWeight()-200));
        type.setStyle(family==4 ? Paint.Style.STROKE : Paint.Style.FILL);
        fontDirty=false;
    }

    // Round terminals remain visible even on systems without a rounded font.
    private void rounded(int digit) {
        Path p=skeleton;
        p.rewind();
        switch (digit) {
            case 0: p.addRoundRect(4,4,96,148,46,46,Path.Direction.CW); break;
            case 1: p.moveTo(17,34);p.lineTo(55,4);p.lineTo(55,148);break;
            case 2: p.moveTo(6,39);p.cubicTo(16,-12,96,-7,94,42);
                    p.cubicTo(94,77,39,92,5,148);p.lineTo(96,148);break;
            case 3: p.moveTo(8,26);p.cubicTo(38,-16,106,5,88,49);
                    p.quadTo(80,70,44,72);p.cubicTo(130,70,101,186,6,133);break;
            case 4: p.moveTo(75,148);p.lineTo(75,4);p.lineTo(3,104);p.lineTo(99,104);break;
            case 5: p.moveTo(91,5);p.lineTo(16,5);p.lineTo(9,74);
                    p.cubicTo(91,24,127,127,66,145);p.quadTo(32,155,6,132);break;
            case 6: p.moveTo(79,6);p.cubicTo(24,-6,4,53,4,101);
                    p.addCircle(50,102,46,Path.Direction.CW);break;
            case 7: p.moveTo(5,5);p.lineTo(96,5);p.lineTo(31,148);break;
            case 8: p.addOval(12,4,88,72,Path.Direction.CW);
                    p.addOval(4,72,96,148,Path.Direction.CW);break;
            case 9: p.moveTo(21,146);p.cubicTo(76,158,96,99,96,51);
                    p.addCircle(50,50,46,Path.Direction.CW);break;
        }
        type.getFillPath(p,glyph);
    }
    private void outline(int digit) {
        glyph.rewind();
        if (family==4) rounded(digit);
        else type.getTextPath(NUMBERS,digit,digit+1,0,0,glyph);
        glyph.computeBounds(source,true);
    }
    private static final int[] SEGMENTS={0x3f,0x06,0x5b,0x4f,0x66,0x6d,0x7d,0x07,0x7f,0x6f};
    // Chamfered ends leave dark diagonal gaps at the segment joints.
    private void segments(Path out,int digit,float x,float y,float width,float height){
        float thick=Math.min(width*.26f,height*.15f)*(.45f+.00083f*(weight-200));
        float half=thick*.50f,cut=half*.87f,gap=Math.max(.5f,half*.22f);
        float lo=x+half,hi=x+width-half,top=y+half,mid=y+height*.5f,bot=y+height-half;
        for(int i=0;i<7;i++){
            if((SEGMENTS[digit]&(1<<i))==0)continue;
            if(i==0||i==3||i==6){
                float at=i==0?top:i==3?bot:mid,a=lo+gap,b=hi-gap;
                out.moveTo(a,at);out.lineTo(a+cut,at-half);out.lineTo(b-cut,at-half);
                out.lineTo(b,at);out.lineTo(b-cut,at+half);out.lineTo(a+cut,at+half);
            }else{
                float at=(i==1||i==2)?hi:lo;
                boolean upper=i==5||i==1;
                float a=(upper?top:mid)+gap,b=(upper?mid:bot)-gap;
                out.moveTo(at,a);out.lineTo(at+half,a+cut);out.lineTo(at+half,b-cut);
                out.lineTo(at,b);out.lineTo(at-half,b-cut);out.lineTo(at-half,a+cut);
            }
            out.close();
        }
    }
    private float advance(int digit) {
        if (family>=5 || family==3) return 1f;
        if (digit==1) return family==4?.59f:family<=1?.68f:.74f;
        return 1f;
    }
    private void line(int first,int count,float x,float y,float width,float height) {
        boolean colon=count==4 && (layout==0 || layout==4);
        float spacing=family>=5?.16f:layout==1?.144f:layout==2?.088f:.119f;
        float units=(count-1)*spacing+(colon?.34f:0);
        for (int i=first;i<first+count;i++) units+=advance(digits[i]);
        float step=width/units;
        float dot=Math.min(step/7f,height/11f)*(.335f+(strokeWeight()-200)*.00021f);
        for (int i=first;i<first+count;i++) {
            Path out=words[i/2];
            if (colon && i==2) {
                float radius=family==5?dot:Math.min(height*.08f,step*(.073f+strokeWeight()*.000057f));
                float cx=x+step*(.17f-.5f*spacing);
                for(int pos=0;pos<2;pos++){
                    float cy=y+height*(pos==0?.31f:.69f);
                    if(family>=6)words[0].addRect(cx-radius,cy-radius,cx+radius,cy+radius,Path.Direction.CW);
                    else words[0].addCircle(cx,cy,radius,Path.Direction.CW);
                }
                x+=step*.34f;
            }
            int digit=digits[i];
            float dw=advance(digit)*step;
            if(family==7){
                segments(out,digit,x,y,dw,height);
            }else if (family==6) {
                float dx=dw/7f,dy=height/11f;
                float gap=Math.min(dx,dy)*(.15f-(weight-200)*.00025f);
                for(int r=0;r<11;r++)for(int col=0;col<7;col++){
                    if((DOT[digit][r]&(64>>col))!=0)
                        out.addRect(x+dx*col+gap,y+dy*r+gap,x+dx*(col+1)-gap,y+dy*(r+1)-gap,Path.Direction.CW);
                }
            }else if (family==5) {
                for (int row=0;row<11;row++) {
                    int bits=DOT[digit][row];
                    for (int col=0;col<7;col++) if ((bits&(64>>col))!=0)
                        out.addCircle(x+(col+.5f)*dw/7f,y+(row+.5f)*height/11f,dot,Path.Direction.CW);
                }
            } else {
                outline(digit);
                target.set(x,y,x+dw,y+height);
                if (!source.isEmpty()) {
                    move.setRectToRect(source,target,Matrix.ScaleToFit.FILL);
                    out.addPath(glyph,move);
                }
            }
            x+=dw+spacing*step;
        }
    }

    private void rebuild(int w,int h) {
        if (fontDirty||family==0||family==1) font(w,h);
        for(Path word:words){
            word.rewind();
            word.setFillType(Path.FillType.WINDING);
        }
        float density=getResources().getDisplayMetrics().density;
        float pixel=Math.min(w,h);
        rim=Math.min(1.13f*density, Math.max(.62f,pixel*(family==5?.004f:.008f)));
        float pad=Math.min(pixel*.08f,rim*1.25f);
        float width=w-2*pad,height=h-2*pad;
        if (layout==3 || layout==5) {
            float shift=layout==5?.267f*width:0;
            line(0,2,pad,pad,width-shift,height*.482f);
            line(2,2,pad+shift,pad+.518f*height,width-shift,height*.482f);
        } else line(0,4,pad,pad,width,height);
        // The variable font has overlapping strokes. Merge their silhouettes
        // before outlining, otherwise a visible seam bisects the bowl of 6/9.
        // A path op can change the fill rule to even-odd. Preserve that
        // rule by operating on the final word, after the last addPath.
        if (family<=1 && effect==2 && glass) {
            for(Path word:words)word.op(word,Path.Op.UNION);
        }
        shapesDirty=false;
    }

    private static int shade(int a,int b,float f,int alpha) {
        return Color.argb(alpha,
                Math.round(Color.red(a)*(1-f)+Color.red(b)*f),
                Math.round(Color.green(a)*(1-f)+Color.green(b)*f),
                Math.round(Color.blue(a)*(1-f)+Color.blue(b)*f));
    }

    private void materials(int w,int h) {
        transmitted=refracted=null;
        if (wall!=null && !wall.isRecycled() && ((effect==2 && glass) || effect==3)) {
            transmitted=new BitmapShader(wall,Shader.TileMode.MIRROR,Shader.TileMode.MIRROR);
            transmitted.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            if (effect==2) {
                refracted=new BitmapShader(wall,Shader.TileMode.MIRROR,Shader.TileMode.MIRROR);
                refracted.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            }
            oldW=-1;
        }
        bevel=null;
        if (effect==2 && glass) {
            bevel=new LinearGradient(w*.07f,0,w*.7f,h,
                    new int[]{0xfcffffff,0x68ffffff,0xdae2f9ff,0x36ffffff,0xf5ffffff},
                    new float[]{0,.32f,.54f,.73f,1},Shader.TileMode.CLAMP);
        }
        for (int i=0;i<2;i++) {
            int c=(i==0?color:minuteColor)|0xff000000;
            surface[i]=null;
            float top=0, bottom=h;
            if (layout==3 || layout==5) {
                top=i*h*.518f;
                bottom=top+h*.482f;
            }
            if (effect==1) {
                surface[i]=new LinearGradient(0,top,w*.13f,bottom,
                        new int[]{shade(c,Color.WHITE,.54f,255),c,shade(c,0xff6497da,.46f,225)},
                        new float[]{0,.4f,1},Shader.TileMode.CLAMP);
            } else if (effect==2 && glass) {
                surface[i]=new LinearGradient(w*.08f,top,w*.23f,bottom,
                        new int[]{shade(c,Color.WHITE,.43f,200),shade(c,Color.WHITE,.08f,111),
                                shade(c,0xff9ddcff,.21f,73),shade(c,Color.WHITE,.38f,157)},
                        new float[]{0,.38f,.69f,1},Shader.TileMode.CLAMP);
            } else if (effect==3 && transmitted!=null) {
                Shader ink=new LinearGradient(0,top,0,bottom,c,shade(c,Color.WHITE,.14f,255),
                        Shader.TileMode.CLAMP);
                surface[i]=new ComposeShader(transmitted,ink,PorterDuff.Mode.OVERLAY);
            }
        }
        materialDirty=false;
    }

    /** Anchor the image to the immediate wallpaper container, including in thumbnails.
     * The interior magnifies the wallpaper, while a second sample bends along the rim. */
    private boolean align(int w,int h) {
        View frame=windowAnchor?getRootView():getParent() instanceof View?(View)getParent():this;
        int fw=frame.getWidth(),fh=frame.getHeight();
        getLocationInWindow(position);
        frame.getLocationInWindow(parentPos);
        int x=position[0]-parentPos[0]+getPaddingLeft();
        int y=position[1]-parentPos[1]+getPaddingTop();
        if(frameWidth>0 && frameHeight>0){
            x=wallX;y=wallY;fw=frameWidth;fh=frameHeight;
        }
        if (fw<=0 || fh<=0) { fw=w;fh=h;x=y=0; }
        if (x==oldX && y==oldY && fw==oldW && fh==oldH) return false;
        oldX=x;oldY=y;oldW=fw;oldH=fh;
        int sourceW=crop.isEmpty()?wall.getWidth():crop.width();
        int sourceH=crop.isEmpty()?wall.getHeight():crop.height();
        float zoom=Math.max(fw/(float)sourceW,fh/(float)sourceH);
        map(transmitted,zoom,fw,fh,x,y,w,h,refracted==null?1:1+.16f*bend);
        if (refracted!=null) map(refracted,zoom,fw,fh,x,y,w,h,1-.14f*bend);
        return true;
    }

    private void map(BitmapShader shader,float scale,int fw,int fh,int x,int y,int w,int h,float zoom) {
        move.setScale(scale,scale);
        float cx=crop.isEmpty()?wall.getWidth()*.5f:crop.exactCenterX();
        float cy=crop.isEmpty()?wall.getHeight()*.5f:crop.exactCenterY();
        move.postTranslate(fw*.5f-scale*cx-x,fh*.5f-scale*cy-y);
        move.postScale(zoom,zoom,w*.5f,h*.5f);
        shader.setLocalMatrix(move);
    }

    private int measuredW,measuredH;
    @Override protected void onDraw(Canvas canvas) {
        int w=getWidth()-getPaddingLeft()-getPaddingRight();
        int h=getHeight()-getPaddingTop()-getPaddingBottom();
        if (w<1 || h<1) return;
        if (measuredW!=w || measuredH!=h) {
            measuredW=w;measuredH=h;
            shapesDirty=materialDirty=true;
        }
        boolean changed=shapesDirty||materialDirty;
        if (shapesDirty) rebuild(w,h);
        if (materialDirty) materials(w,h);
        boolean usable=transmitted!=null && !wall.isRecycled()
                && (canvas.isHardwareAccelerated() || wall.getConfig()!=Bitmap.Config.HARDWARE);
        if (usable && refracted!=null && w>=120 && h>=60 && canvas.isHardwareAccelerated()) {
            if (optics==null) {optics=DigitGlass.create();changed=true;}
            if (optics!=null && changed) optics.shape(w,h,words);
        } else optics=null;
        if (usable) {
            boolean wallMoved=align(w,h);
            if(optics!=null&&(changed||wallMoved||lightDirty)){
                optics.light(transmitted,color,minuteColor,layout==3||layout==5,bend,wake);
                lightDirty=false;
            }
        }
        canvas.save();
        canvas.translate(getPaddingLeft(),getPaddingTop());
        for (int i=0;i<2;i++) {
            int c=i==0?color:minuteColor;
            int alpha=(Color.alpha(c)*opacity+50)/100;
            if (alpha==0) continue;
            Path path=words[i];
            pen.setStyle(Paint.Style.FILL);
            pen.setColor(c|0xff000000);
            if (effect==2 && glass) {
                if (optics!=null) {
                    pen.setShader(optics.shader(i));
                    pen.setAlpha(alpha);
                    canvas.drawPath(path,pen);
                } else {
                    if (usable) {
                        pen.setShader(transmitted);
                        pen.setAlpha(alpha*56/100);
                        canvas.drawPath(path,pen);
                    }
                    pen.setShader(surface[i]);
                    pen.setAlpha(alpha);
                    canvas.drawPath(path,pen);
                }
                pen.setStyle(Paint.Style.STROKE);
                if (usable && family!=5 && optics==null) {
                    pen.setShader(refracted);
                    pen.setStrokeWidth(rim*2.35f);
                    pen.setAlpha(alpha*46/100);
                    canvas.drawPath(path,pen);
                }
                pen.setShader(bevel);
                pen.setStrokeWidth(rim);
                pen.setAlpha(alpha);
                canvas.drawPath(path,pen);
            } else {
                pen.setShader(effect==3 && !usable ? null : surface[i]);
                pen.setAlpha(effect==3 && !usable ? alpha*72/100 : alpha);
                canvas.drawPath(path,pen);
            }
        }
        pen.setShader(null);
        canvas.restore();
    }
}
