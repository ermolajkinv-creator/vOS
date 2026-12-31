package org.vos.glass;

import android.graphics.*;
import android.util.Log;

/** A small height field shared by all digits, rebuilt only when the outlines change.
 * The shader samples the normal of the softened mask on both sides of each stroke.
 * Wallpaper coordinates are in view pixels, even for the editor thumbnails. */
final class DigitGlass {
    // Four low-resolution relief taps, two wallpaper taps. Keep sample positions
    // in full precision even on GPUs with 16-bit fragment arithmetic.
    private static final String OPTICS=
        "uniform shader wall; uniform shader field; uniform float radius; uniform float bend; uniform float wake;\n"+
        "uniform float2 invExtent; uniform float3 tint; uniform float2 strip;\n"+
        "half4 main(float2 p){\n"+
        " float2 dx=float2(radius,0.0), dy=dx.yx;\n"+
        " float l=field.eval(p-dx).a, r=field.eval(p+dx).a;\n"+
        " float u=field.eval(p-dy).a, d=field.eval(p+dy).a;\n"+
        // The z component keeps the normal continuous on the flat centre of
        // wide strokes. The same four taps also estimate the bevel height.
        " float2 slope=float2(l-r,u-d);\n"+
        " float k=dot(slope,slope);\n"+
        " float2 n=slope*inversesqrt(k+0.105);\n"+
        " float edge=smoothstep(0.006,0.62,k);\n"+
        " float lip=1.0-smoothstep(0.46,0.79,(l+r+u+d)*0.25);\n"+
        // ClockFace already magnifies the whole background. Add the curved
        // shoulders of each stroke here, with a larger deflection for blue.
        // Both rays land exactly on p when refraction is turned down to zero.
        " float2 ray=n*(radius*bend*(1.65+edge*(3.25+3.50*bend)));\n"+
        " float3 redRay=wall.eval(p-ray*0.979).rgb;\n"+
        " float3 blueRay=wall.eval(p-ray*1.021).rgb;\n"+
        " float3 bg=float3(redRay.r,0.5*(redRay.g+blueRay.g),blueRay.b);\n"+
        " float lum=dot(bg,float3(0.2126,0.7152,0.0722));\n"+
        " float bright=smoothstep(0.46,0.92,lum);\n"+
        " float2 uv=p*invExtent;\n"+
        " float t=clamp((uv.y-strip.x)*strip.y,0.0,1.0);\n"+
        " float sheen=1.0-smoothstep(0.02,0.55,abs(t+uv.x*0.32-0.32));\n"+
        // Preserve the wallpaper texture. Give bright backgrounds a smoked
        // inner edge for contrast against ClockFace's fine, white outline.
        " float3 ink=tint*mix(float3(1.0),float3(0.78,0.91,1.0),t);\n"+
        " float3 c=mix(bg,ink,0.29+0.12*sheen-0.10*bright);\n"+
        " float light=dot(n,float2(-0.49,-0.872));\n"+
        " float shine=max(light,0.0), shade=max(-light,0.0);\n"+
        " c*=1.0-bright*(0.22+0.08*t)-edge*(0.12*shade+0.18*lip);\n"+
        " float spec=edge*(0.09+0.48*shine*shine+0.12*shade*shade*lip);\n"+
        " float line=abs(uv.x*0.78+uv.y*0.22-(wake*1.5-0.25));\n"+
        " float glint=(1.0-smoothstep(0.0,0.18,line))*(0.09+edge*0.19);\n"+
        " c+=float3(0.84,0.94,1.0)*(1.0-c)*(spec+glint+0.09*sheen);\n"+
        " return half4(clamp(c,0.0,1.0),1.0);\n"+
        "}";

    private final Paint maskPen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix transform=new Matrix();
    private final Matrix wallMatrix=new Matrix();
    private final RuntimeShader[] shaders=new RuntimeShader[2];
    private final Canvas buffer=new Canvas();
    private Bitmap mask;
    private BitmapShader relief,lastWall;
    private int lastHour,lastMinute;
    private float lastBend,lastWake;
    private boolean lastStacked;
    private static boolean unsupported;
    private int oldW,oldH;
    private float radius;

    static DigitGlass create(){
        if(unsupported)return null;
        try{return new DigitGlass();}
        catch(IllegalArgumentException ex){
            Log.w("vOSGlass","Using canvas for clock glass",ex);
            unsupported=true;
            return null;
        }
    }
    private DigitGlass(){
        shaders[0]=new RuntimeShader(OPTICS);
        shaders[1]=new RuntimeShader(OPTICS);
        maskPen.setColor(Color.WHITE);
    }

    void shape(int w,int h,Path[] words){
        float factor=Math.min(1,384f/Math.max(w,h));
        // Leave room for both the blur kernel and the outer normal samples.
        final int border=16;
        int mw=(int)Math.ceil(w*factor)+2*border,mh=(int)Math.ceil(h*factor)+2*border;
        if(mask==null||mw>mask.getWidth()||mh>mask.getHeight()){
            // Round storage up so small drag gestures can reuse the same bitmap.
            mask=Bitmap.createBitmap((mw+63)&~63,(mh+63)&~63,Bitmap.Config.ARGB_8888);
            relief=new BitmapShader(mask,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP);
            relief.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        }
        if(w!=oldW||h!=oldH){
            oldW=w;oldH=h;
            radius=Math.max(1.35f,Math.min(w*.0135f,h*.052f)*factor);
            maskPen.setMaskFilter(new BlurMaskFilter(radius,BlurMaskFilter.Blur.NORMAL));
        }
        mask.eraseColor(Color.TRANSPARENT);
        transform.setScale(factor,factor);
        transform.postTranslate(border,border);
        buffer.setBitmap(mask);
        buffer.setMatrix(transform);
        for(Path word:words)buffer.drawPath(word,maskPen);
        buffer.setBitmap(null);
        transform.invert(transform);
        relief.setLocalMatrix(transform);
        for(RuntimeShader shader:shaders){
            shader.setFloatUniform("radius",radius/factor);
            shader.setFloatUniform("invExtent",1f/w,1f/h);
            shader.setInputShader("field",relief);
        }
    }
    void light(BitmapShader wall,int hour,int minute,boolean stacked,float bend,float wake){
        // ClockFace reuses a BitmapShader while dragging, with a different
        // local matrix. A wake animation alone only changes one uniform.
        if(!wall.getLocalMatrix(transform))transform.reset();
        boolean first=lastWall==null;
        boolean remap=lastWall!=wall||!wallMatrix.equals(transform);
        // ClockFace's nominal bend of 1 represents the 72% preset.
        float strength=Math.min(1f,Math.max(0f,bend*.72f));
        for(int i=0;i<2;i++){
            int ink=i==0?hour:minute;
            RuntimeShader shader=shaders[i];
            if(remap)shader.setInputShader("wall",wall);
            if(first||lastBend!=strength)shader.setFloatUniform("bend",strength);
            if(first||lastWake!=wake)shader.setFloatUniform("wake",wake);
            if(first||ink!=(i==0?lastHour:lastMinute))
                shader.setFloatUniform("tint",Color.red(ink)/255f,Color.green(ink)/255f,Color.blue(ink)/255f);
            if(first||stacked!=lastStacked)
                shader.setFloatUniform("strip",stacked?.518f*i:0,stacked?1/.482f:1);
        }
        if(remap)wallMatrix.set(transform);
        lastWall=wall;lastBend=strength;lastWake=wake;
        lastHour=hour;lastMinute=minute;lastStacked=stacked;
    }
    Shader shader(int index){return shaders[index];}
}
