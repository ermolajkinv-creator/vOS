package org.vos.glass;

import android.graphics.*;
import android.animation.ValueAnimator;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.*;
import android.util.Log;
import java.util.WeakHashMap;

/** One optical field per window. Light is evaluated in window coordinates, including in scrollable views. */
public final class SoftGlass extends Drawable {
    public static final class Scene {
        final WeakHashMap<SoftGlass,Boolean> surfaces=new WeakHashMap<>();
        Bitmap ambient;
        float amount, px=-9999, py=-9999, lx=-9999, ly=-9999;
        long began,ended;
        float originX,originY;
        boolean down,enabled=true,frosted;
        int appearance,accent;
        public void style(int mode,int seed){
            boolean changeOptics=(appearance==Looks.GLASS)!=(mode==Looks.GLASS);
            appearance=mode;accent=seed;
            if(!Looks.glass(mode))solid();
            else if(changeOptics&&!frosted)resetMaterial();
        }
        /** Switch materials without discarding the wallpaper or the current selection. */
        public void frosted(boolean enabled){
            if(frosted==enabled)return;
            frosted=enabled;
            resetMaterial();
        }
        private void resetMaterial(){
            for(SoftGlass g:surfaces.keySet()){
                g.paint.setShader(null);g.shader=null;g.invalidateSelf();
            }
        }
        /** Solid mode skips light tracking, bitmap sampling and shader construction. */
        public void solid(){
            enabled=false;began=ended=0;down=false;
            px=py=lx=ly=-9999;ambient=null;
            for(SoftGlass g:surfaces.keySet()){
                g.paint.setShader(null);g.shader=null;g.input=null;g.lit=false;g.invalidateSelf();
            }
        }
        public void set(Bitmap colors,int intensity){
            enabled=true;ambient=colors;
            amount=Math.max(0,Math.min(1,intensity*.01f));
            for(SoftGlass g:surfaces.keySet()){g.input=null;g.invalidateSelf();}
        }
        public void moved(){
            for(SoftGlass g:surfaces.keySet())g.invalidateSelf();
        }
        public void touch(MotionEvent e){
            if(!enabled||!ValueAnimator.areAnimatorsEnabled())return;
            int a=e.getActionMasked();
            if(a==MotionEvent.ACTION_DOWN){
                began=SystemClock.uptimeMillis();down=true;originX=lx=e.getX();originY=ly=e.getY();
            }else if(!down)return;
            px=e.getX();py=e.getY();
            lx+=.33f*(px-lx);ly+=.33f*(py-ly);
            if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL){
                ended=SystemClock.uptimeMillis();down=false;
            }
            for(SoftGlass g:surfaces.keySet()){
                if(g.near()||g.lit)g.invalidateSelf();
            }
        }
        /** Blend adjacent pixels repeatedly with a separable binomial filter. */
        public static Bitmap diffuse(Bitmap b,int passes){
            int w=b.getWidth(),h=b.getHeight();
            int[] p=new int[w*h],q=new int[w*h];b.getPixels(p,0,w,0,0,w,h);
            for(int i=0;i<2*passes;i++){
                int stride=(i&1)==0?1:w;
                for(int k=0;k<p.length;k++){
                    boolean first=stride==1?k%w==0:k<w,last=stride==1?k%w==w-1:k>=p.length-w;
                    int l=first?p[k]:p[k-stride],r=last?p[k]:p[k+stride],m=p[k];
                    int rb=((l&0xff00ff)+(r&0xff00ff)+2*(m&0xff00ff)+0x20002)>>>2;
                    int green=((l&0xff00)+(r&0xff00)+2*(m&0xff00)+0x200)>>>2;
                    q[k]=0xff000000|(rb&0xff00ff)|(green&0xff00);
                }
                int[] t=p;p=q;q=t;
            }
            return Bitmap.createBitmap(p,w,h,Bitmap.Config.ARGB_8888);
        }
    }

    // AGSL. Signed distance to the curved rim drives refraction, diffuse bevel and directional reflections.
    // The local luminance sets attenuation, preserving the contrast of white icons on changing wallpapers.
    private static final String OPTICS=
        "uniform shader field; uniform float2 size; uniform float radius; uniform float scale;\n"+
        "uniform float strength; uniform float2 finger; uniform float2 tail; uniform float glow;\n"+
        "uniform float2 origin; uniform float wave; uniform float3 tint; uniform float selectedMix; uniform float tintPower;\n"+
        "float gauss(float x){return exp(-x*x);}\n"+
        "half4 main(float2 p){\n"+
        " float2 v=p-0.5*size; float2 q=abs(v)-0.5*size+float2(radius);\n"+
        " float2 outside=max(q,float2(0)); float len=length(outside);\n"+
        " float d=max(0.0,radius-len-min(0.0,max(q.x,q.y)));\n"+
        " float2 n=sign(v)*(len>0.001?outside/len:(q.x>q.y?float2(1,0):float2(0,1)));\n"+
        " float bevel=min(14.0*scale,radius*0.57);\n"+
        " float edge=1.0-smoothstep(0.0,bevel,d);\n"+
        " float2 delta=(p-finger)/scale; float dist=length(delta);\n"+
        " float hover=glow*(gauss(dist/40.0)+0.48*gauss(length(p-tail)/(52.0*scale)));\n"+
        " float2 radial=(p-origin)/scale; float ring=length(radial);\n"+
        " float ripple=gauss((ring-wave*124.0)/10.0)*(1.0-wave);\n"+
        " float2 drift=(finger-tail)/scale;\n"+
        " float sinA=0.965*edge;\n"+
        " float cosA=sqrt(max(0.0,1.0-sinA*sinA));\n"+
        " float sinB=sinA/1.49; float cosB=sqrt(1.0-sinB*sinB);\n"+
        " float slope=(sinA*cosB-cosA*sinB)/(cosA*cosB+sinA*sinB);\n";
    // Scale the optical depth with the shorter side. A small round switch
    // should not pinch the image as strongly as a large sheet.
    private static final String LENS_AGSL=OPTICS+
        " float depth=min(bevel,0.164*min(size.x,size.y));\n"+
        " float2 bend=n*depth*slope*(1.09+0.29*hover);\n"+
        " float2 wake=radial/(ring+1.0)*ripple*8.0+hover*(0.14*delta+drift*5.0/(length(drift)+6.0));\n"+
        " float2 at=p-strength*(0.052*v/(1.0+length(v)/(88.0*scale))+bend+wake*scale);\n"+
        " float3 wall=field.eval(at).rgb;\n"+
        " float3 beyond=field.eval(p+n*(3.0*scale+0.68*depth)).rgb;\n"+
        " float3 sky=field.eval(p+float2(-10.0,-13.0)*scale).rgb;\n"+
        " float3 weights=float3(0.2126,0.7152,0.0722);\n"+
        " float ambient=dot(sky,weights);\n"+
        " wall=mix(wall,beyond,edge*edge*0.19*strength);\n"+
        " float y=dot(wall,weights);\n"+
        " float3 dyed=mix(float3(y),wall,1.12);\n"+
        " float3 base=dyed*(0.92-0.60*smoothstep(0.21,0.92,y))+float3(0.076,0.090,0.115);\n"+
        " base=mix(float3(0.185,0.218,0.277),base,0.10+0.90*strength);\n"+
        " base=mix(base,tint,tintPower);\n"+
        " float2 light=normalize(float2(-0.57,-0.82)+glow*0.63*(finger-p)/(length(finger-p)+1.0));\n"+
        " float facing=dot(n,light);float f2=facing*facing;\n"+
        " float shine=f2*f2*f2*(0.68+0.32*facing);\n"+
        " float lift=clamp(0.50+dot(v/size,light),0.0,1.0);\n"+
        " float response=0.105*hover+0.063*ripple;\n"+
        " float energy=0.37+0.63*strength;\n"+
        " float3 body=mix(base,float3(0.94,0.97,1.0),energy*(0.046*lift*lift+response));\n"+
        // Bound interior brightness before adding the thin edge. This keeps white
        // text legible over saturated green and pale wallpapers alike.
        " float ceiling=0.413+0.034*min(1.0,hover);\n"+
        " body*=ceiling*inversesqrt(max(ceiling*ceiling,dot(body*body,weights)));\n"+
        " float rim=1.0-smoothstep(0.10*scale,1.32*scale,d);\n"+
        " float inset=gauss((d-2.0*scale)/(1.46*scale));\n"+
        " body*=1.0-inset*(0.095-0.053*shine)*energy;\n"+
        " float glint=rim*(0.22+0.38*shine+0.089*facing);\n"+
        " glint+=edge*(0.039+0.071*shine+0.074*hover)+0.085*edge*edge*(1.0-cosA);\n"+
        " float3 sheen=mix(float3(0.96,0.985,1.0),sky,0.14);\n"+
        " float3 c=mix(body,sheen,min(0.69,glint*energy*(1.04-0.29*ambient)));\n"+
        " float porcelain=0.991-strength*(0.108+0.042*edge+0.084*min(1.0,hover)+0.05*ripple);\n"+
        " c=mix(c,float3(0.995,0.997,1.0),selectedMix*porcelain);\n"+
        " return half4(clamp(c,0.0,1.0),1.0);\n"+
        "}";
    private static final String AGSL=OPTICS+
        " float2 bend=n*bevel*slope*(1.65+0.80*hover);\n"+
        " float2 wake=radial/(ring+1.0)*ripple*14.0+hover*(0.23*delta+drift*9.0/(length(drift)+6.0));\n"+
        " float2 at=p-strength*(0.074*v+bend+wake*scale);\n"+
        " float2 shift=n*edge*scale*(1.52+hover)*strength;\n"+
        " float3 sampleColor=float3(field.eval(at-shift).r,field.eval(at).g,field.eval(at+shift).b);\n"+
        " float3 reflection=field.eval(p+n*scale*(6.0+edge*8.0)).rgb;\n"+
        " sampleColor=mix(sampleColor,reflection,edge*edge*0.27*strength);\n"+
        " float y=dot(sampleColor,float3(0.2126,0.7152,0.0722));\n"+
        " float3 dyed=mix(float3(y),sampleColor,1.27);\n"+
        " float3 surface=dyed*(0.94-0.51*smoothstep(0.25,1.0,y));\n"+
        " surface+=float3(0.086,0.091,0.097)+0.026*(1.0-y);\n"+
        " surface=mix(float3(0.19,0.22,0.30),surface,0.10+0.90*strength);\n"+
        " surface=mix(surface,tint,tintPower);\n"+
        " float2 light=normalize(float2(-0.67,-0.75)+glow*0.84*(finger-p)/(length(finger-p)+1.0));\n"+
        " float cosine=dot(n,light);\n"+
        " float shine=pow(abs(cosine),9.0);\n"+
        " float border=1.0-smoothstep(0.0,1.12*scale,d);\n"+
        " float fresnel=pow(1.0-cosA,3.0);\n"+
        " float lower=smoothstep(-0.12,0.54,v.y/size.y);\n"+
        " float haze=0.068*lower+0.038*edge+0.054*gauss(d/(3.2*scale));\n"+
        " float focus=0.078*edge*max(0.0,-cosine)*lower+0.04*shine*edge;\n"+
        " float catching=border*(0.19+0.47*shine+0.24*max(cosine,0.0))+fresnel*0.35;\n"+
        " float response=0.295*hover+0.133*ripple+0.32*hover*edge;\n"+
        " float3 c=mix(surface,float3(1),clamp((catching+focus+haze+response)*(0.28+0.72*strength),0.0,0.96));\n"+
        " float porcelain=0.992-strength*(0.096+0.047*edge+0.12*min(1.0,hover)+0.08*ripple);\n"+
        " c=mix(c,float3(0.996,0.996,1.0),selectedMix*porcelain);\n"+
        " return half4(clamp(c,0.0,1.0),1.0);\n"+
        "}";
    // The source is already low-pass filtered. Four bilinear taps widen that blur
    // without an offscreen layer, a per-frame bitmap, or separate RGB refraction.
    private static final String FROST_AGSL=
        "uniform shader field; uniform float2 size; uniform float radius; uniform float scale;\n"+
        "uniform float strength; uniform float2 finger; uniform float2 tail; uniform float glow;\n"+
        "uniform float2 origin; uniform float wave; uniform float3 tint; uniform float selectedMix; uniform float tintPower;\n"+
        "half4 main(float2 p){\n"+
        " float2 q=abs(p-0.5*size)-0.5*size+float2(radius);\n"+
        " float d=max(0.0,radius-length(max(q,float2(0)))-min(0.0,max(q.x,q.y)));\n"+
        " float2 a=float2(0.91,0.41)*scale*(16.0-6.0*strength);\n"+
        " float2 b=float2(-a.y,a.x);\n"+
        " float3 wall=(field.eval(p+a).rgb+field.eval(p-a).rgb+field.eval(p+b).rgb+field.eval(p-b).rgb)*0.25;\n"+
        " float luma=dot(wall,float3(0.2126,0.7152,0.0722));\n"+
        " float3 milk=float3(0.163,0.184,0.218)+0.318*luma/(0.5+luma);\n"+
        " milk+=0.49*(wall-float3(luma));\n"+
        " float3 base=mix(float3(0.287,0.322,0.378),milk,0.06+0.94*strength);\n"+
        " base=mix(base,tint,tintPower);\n"+
        " float top=1.0-p.y/size.y;\n"+
        " float rim=1.0-smoothstep(0.0,1.24*scale,d);\n"+
        " float edge=1.0-smoothstep(0.0,7.0*scale,d);\n"+
        " float frost=(0.10+0.16*top)*rim+0.049*edge+0.038*top;\n"+
        " float2 dp=(p-finger)/scale; float2 dt=(p-tail)/scale;\n"+
        " float touch=glow*(0.092*exp(-dot(dp,dp)/2060.0)+0.045*exp(-dot(dt,dt)/3700.0));\n"+
        " float pulse=(length(p-origin)/scale-wave*97.0)/29.0;\n"+
        " touch+=0.038*exp(-pulse*pulse)*(1.0-wave);\n"+
        " float3 coat=mix(base,float3(0.954,0.975,1.0),frost+touch);\n"+
        " coat=mix(coat,float3(0.968,0.976,1.0),selectedMix*(0.98-0.081*strength));\n"+
        // Interleaved gradient noise is anchored to the material, never to the animation clock.
        " float grain=fract(52.982*fract(dot(floor(p),float2(0.06711056,0.00583715))))-0.5;\n"+
        " coat+=grain*(0.039-0.018*selectedMix);\n"+
        " return half4(clamp(coat,0.0,1.0),1.0);\n"+
        "}";
    private static boolean supported=true,frostSupported=true,lensSupported=true;
    final Scene scene;
    final View host;
    final int[] loc=new int[2];
    final float density,r;
    final RectF rect=new RectF();
    final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    final Matrix transform=new Matrix();
    RuntimeShader shader;
    BitmapShader input;
    boolean lit;
    int alpha=255;
    final int tint;
    private float whiteLevel;
    private android.animation.ValueAnimator transition;
    public void animateSelection(boolean from){
        if(!scene.enabled)return;
        float to=tint==0xfffcfcff?1f:0f;
        if((from?1f:0f)==to)return;
        whiteLevel=from?1f:0f;
        transition=android.animation.ValueAnimator.ofFloat(whiteLevel,to);
        transition.setDuration(305);
        transition.setInterpolator(new android.view.animation.PathInterpolator(.16f,.74f,.25f,1));
        transition.addUpdateListener(a->{whiteLevel=(Float)a.getAnimatedValue();invalidateSelf();});
        transition.start();
    }
    public SoftGlass(View v,Scene field,float radius,int color){
        scene=field;host=v;r=radius;tint=color;whiteLevel=color==0xfffcfcff?1f:0f;density=v.getResources().getDisplayMetrics().density;
        scene.surfaces.put(this,Boolean.TRUE);
    }
    private void prepare(){
        if(shader!=null)return;
        if(scene.appearance==Looks.GLASS&&!scene.frosted&&lensSupported){
            try{shader=new RuntimeShader(LENS_AGSL);return;}
            catch(IllegalArgumentException ex){
                lensSupported=false;Log.w("vOSGlass","Using standard refraction",ex);
            }
        }
        if(!(scene.frosted?frostSupported:supported))return;
        try{shader=new RuntimeShader(scene.frosted?FROST_AGSL:AGSL);}
        catch(IllegalArgumentException ex){
            if(scene.frosted)frostSupported=false;else supported=false;
            Log.e("vOSGlass","Using canvas material",ex);
        }
    }
    boolean near(){
        float x=scene.px-loc[0],y=scene.py-loc[1],s=110*density;
        return x>=-s&&y>=-s&&x<=host.getWidth()+s&&y<=host.getHeight()+s;
    }
    /** A stable matte surface for software canvases, missing wallpapers and older GPU drivers. */
    private void drawFrostFallback(Canvas c,float radius,float light){
        paint.setStyle(Paint.Style.FILL);
        float wallpaper=scene.amount*.34f;
        if(input!=null&&scene.ambient!=null){
            paint.setShader(input);paint.setAlpha(alpha);
            c.drawRoundRect(rect,radius,radius,paint);
        }
        paint.setShader(null);paint.setColor(0xff485462);
        paint.setAlpha(Math.round(alpha*(1-wallpaper)));
        c.drawRoundRect(rect,radius,radius,paint);
        paint.setColor(0xfff6f9ff);
        paint.setAlpha(Math.round(alpha*(.053f+.09f*light+.81f*whiteLevel)));
        c.drawRoundRect(rect,radius,radius,paint);
        if(radius>0){
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.34f*density);
            paint.setAlpha(Math.round(alpha*.30f));c.drawRoundRect(rect,radius,radius,paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }
    @Override public void draw(Canvas c){
        rect.set(getBounds());float w=rect.width(),h=rect.height();
        if(w<1||h<1)return;
        float radius=Math.min(r,Math.min(w,h)*.5f);
        if(scene.appearance==Looks.ARCADE)radius=Math.min(radius,8*density);
        if(scene.appearance==Looks.PAPER)radius=Math.min(radius,17*density);
        if(!scene.enabled){
            int fill=host.getHeight()>density*190?0xff243148:0xff354662;
            int active=Looks.active(scene.appearance);
            if(scene.appearance==1){
                int seed=scene.accent;
                int red=Color.red(seed),green=Color.green(seed),blue=Color.blue(seed);
                int bias=host.getHeight()>density*190?19:31;
                fill=Color.rgb(bias+red/5,bias+green/5,bias+blue/5);
                active=Color.rgb(168+red/3,168+green/3,168+blue/3);
            }else if(scene.appearance==2){
                fill=host.getHeight()>density*190?0xff19191b:0xff2b2b2d;
            }else if(scene.appearance>=Looks.NEON){
                int base=Looks.base(scene.appearance);
                int lift=host.getHeight()>density*190?14:28;
                fill=Color.rgb(Color.red(base)+lift,Color.green(base)+lift,Color.blue(base)+lift);
                if(scene.appearance==Looks.PAPER)fill=lift>14?0xff584334:0xff403027;
                if(scene.appearance==Looks.ARCADE)fill=lift>14?0xff382956:0xff251d39;
            }
            paint.setShader(null);paint.setStyle(Paint.Style.FILL);
            paint.setColor(tint==0xfffcfcff?active:fill);paint.setAlpha(alpha);
            c.drawRoundRect(rect,radius,radius,paint);
            if(scene.appearance==Looks.ARCADE||scene.appearance==Looks.PAPER){
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(scene.appearance==Looks.ARCADE?density*1.35f:density*.75f);
                paint.setColor(scene.appearance==Looks.ARCADE?0x7a9877ff:0x50ffdfb6);
                c.drawRoundRect(rect,radius,radius,paint);paint.setStyle(Paint.Style.FILL);
            }
            return;
        }
        if(c.isHardwareAccelerated()&&scene.ambient!=null)prepare();
        host.getLocationInWindow(loc);
        float x=scene.px-loc[0],y=scene.py-loc[1];
        long t=SystemClock.uptimeMillis();
        float wave=scene.began==0?1:Math.min(1,(t-scene.began)/485f);
        float response=scene.down?Math.min(1,(t-scene.began)/72f):Math.max(0,1-(t-scene.ended)/465f);
        float light=near()?(scene.down?response:response*response):0;
        lit=light>0;
        boolean selectedMix=tint==0xfffcfcff;
        boolean useShader=shader!=null&&c.isHardwareAccelerated()&&scene.ambient!=null&&(radius>0||scene.frosted);
        if(useShader||(scene.frosted&&scene.ambient!=null)){
            Bitmap b=scene.ambient;
            if(input==null){
                input=new BitmapShader(b,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
                input.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            }
            View root=host.getRootView();
            float rw=root.getWidth(),rh=root.getHeight();
            float s=Math.max(rw/b.getWidth(),rh/b.getHeight());
            transform.setScale(s,s);
            transform.postTranslate((rw-s*b.getWidth())*.5f-loc[0],(rh-s*b.getHeight())*.5f-loc[1]);
            input.setLocalMatrix(transform);
        }
        if(useShader){
            shader.setInputShader("field",input);
            shader.setFloatUniform("size",w,h);
            shader.setFloatUniform("radius",radius);
            shader.setFloatUniform("scale",density);
            shader.setFloatUniform("strength",scene.amount);
            shader.setFloatUniform("finger",x,y);
            shader.setFloatUniform("tail",scene.lx-loc[0],scene.ly-loc[1]);
            shader.setFloatUniform("glow",light);
            shader.setFloatUniform("origin",scene.originX-loc[0],scene.originY-loc[1]);
            shader.setFloatUniform("wave",wave);
            shader.setFloatUniform("selectedMix",whiteLevel);
            boolean colored=scene.appearance==Looks.NEON||scene.appearance==Looks.SILK;
            int wash=colored&&tint==0?scene.accent:tint;
            shader.setFloatUniform("tint",Color.red(wash)/255f,Color.green(wash)/255f,Color.blue(wash)/255f);
            shader.setFloatUniform("tintPower",selectedMix?0f:colored&&tint==0?.23f:Color.alpha(tint)/255f);
            paint.setShader(shader);paint.setAlpha(alpha);c.drawRoundRect(rect,radius,radius,paint);
            if(colored){
                paint.setShader(null);paint.setColor(Looks.active(scene.appearance));
                paint.setAlpha(Math.round(alpha*(selectedMix?.59f:scene.appearance==Looks.NEON?.47f:.24f)));
                if(!selectedMix){paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(density*(1.3f+light));}
                c.drawRoundRect(rect,radius,radius,paint);paint.setStyle(Paint.Style.FILL);
            }
        }else if(scene.frosted){
            drawFrostFallback(c,radius,light);
        }else{
            paint.setShader(null);paint.setColor(selectedMix?tint:Color.argb(174-(int)(127*scene.amount),58,78,111));
            c.drawRoundRect(rect,radius,radius,paint);
            if(!selectedMix){
                paint.setShader(new LinearGradient(0,0,w*.3f,h,0x55ffffff,0x0affffff,Shader.TileMode.CLAMP));
                paint.setAlpha(255);c.drawRoundRect(rect,radius,radius,paint);
                if(light>0){
                    paint.setShader(new RadialGradient(x,y,65*density,0x8affffff,0,Shader.TileMode.CLAMP));
                    paint.setAlpha((int)(255*light));c.drawRoundRect(rect,radius,radius,paint);
                }
                paint.setShader(null);paint.setColor(0x73ffffff);paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(density);c.drawRoundRect(rect,radius,radius,paint);paint.setStyle(Paint.Style.FILL);
            }
        }
        if((near()&&((scene.down&&wave<1)||(!scene.down&&lit)))||wave<1&&Math.abs(scene.originX-loc[0]-w/2)<w/2+135*density&&Math.abs(scene.originY-loc[1]-h/2)<h/2+135*density)host.postInvalidateOnAnimation();
    }
    public void setAlpha(int a){alpha=a;invalidateSelf();}
    public int getAlpha(){return alpha;}
    public void setColorFilter(ColorFilter f){paint.setColorFilter(f);invalidateSelf();}
    public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
