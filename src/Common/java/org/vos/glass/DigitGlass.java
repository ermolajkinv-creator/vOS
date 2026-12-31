package org.vos.glass;

import android.graphics.*;
import android.util.Log;

/** A small height field shared by all digits, rebuilt only when the outlines change.
 * The shader samples the normal of the softened mask on both sides of each stroke.
 * Wallpaper coordinates are in view pixels, even for the editor thumbnails. */
final class DigitGlass {
    private static final String OPTICS=
        "uniform shader wall; uniform shader field; uniform float radius; uniform float bend; uniform float wake;\n"+
        "uniform float2 extent; uniform float3 tint; uniform float2 strip;\n"+
        "half4 main(float2 p){\n"+
        " float2 dx=float2(radius,0.0), dy=dx.yx;\n"+
        " float2 g=float2(field.eval(p-dx).a-field.eval(p+dx).a,\n"+
        "                 field.eval(p-dy).a-field.eval(p+dy).a);\n"+
        " float k=length(g); float2 n=g/max(k,0.01);\n"+
        " float edge=smoothstep(0.05,0.82,k); float2 uv=p/extent;\n"+
        " float t=clamp((uv.y-strip.x)*strip.y,0.0,1.0);\n"+
        " float lambert=dot(n,float2(-0.49,-0.872));\n"+
        " float2 q=p-bend*(0.073*(p-extent*0.5)+radius*edge*4.25*n);\n"+
        " float3 sky=wall.eval(q).rgb;\n"+
        " float3 rim=wall.eval(q+n*radius*7.0*bend).rgb;\n"+
        " float3 bg=mix(sky,rim,edge*0.27);\n"+
        " float lum=dot(bg,float3(0.2126,0.7152,0.0722));\n"+
        " float sweep=0.5+0.5*cos(6.28*(t*0.83+uv.x*0.33-0.12));\n"+
        " float3 frost=mix(tint,tint*float3(0.80,0.915,1.0),t);\n"+
        " float density=0.55+0.24*sweep-0.23*smoothstep(0.16,0.7,lum);\n"+
        " float3 c=mix(bg,frost,density);\n"+
        " float shine=max(lambert,0.0); float fall=max(-lambert,0.0);\n"+
        " c+=edge*(shine*shine*0.36-0.16*fall+0.23*(rim-sky));\n"+
        " c+=float3(0.075,0.095,0.108)*sweep*sweep*(1.0-lum);\n"+
        " float line=abs(uv.x*0.78+uv.y*0.22-(wake*1.5-0.25));\n"+
        " float glint=(1.0-smoothstep(0.0,0.20,line))*(0.11+edge*0.25);\n"+
        " c+=float3(0.84,0.94,1.0)*glint;\n"+
        " return half4(clamp(c,0.0,1.0),1.0);\n"+
        "}";

    private final Paint maskPen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix transform=new Matrix();
    private final RuntimeShader[] shaders=new RuntimeShader[2];
    private final Canvas buffer=new Canvas();
    private Bitmap mask;
    private BitmapShader relief;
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
        int mw=(int)Math.ceil(w*factor)+20,mh=(int)Math.ceil(h*factor)+20;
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
        transform.postTranslate(10,10);
        buffer.setBitmap(mask);
        buffer.setMatrix(transform);
        for(Path word:words)buffer.drawPath(word,maskPen);
        buffer.setBitmap(null);
        transform.invert(transform);
        relief.setLocalMatrix(transform);
        for(RuntimeShader shader:shaders){
            shader.setFloatUniform("radius",radius/factor);
            shader.setFloatUniform("extent",w,h);
            shader.setInputShader("field",relief);
        }
    }
    void light(BitmapShader wall,int hour,int minute,boolean stacked,float bend,float wake){
        for(int i=0;i<2;i++){
            int ink=i==0?hour:minute;
            RuntimeShader shader=shaders[i];
            shader.setInputShader("wall",wall);
            shader.setFloatUniform("bend",bend);
            shader.setFloatUniform("wake",wake);
            shader.setFloatUniform("tint",Color.red(ink)/255f,Color.green(ink)/255f,Color.blue(ink)/255f);
            shader.setFloatUniform("strip",stacked?.518f*i:0,stacked?1/.482f:1);
        }
    }
    Shader shader(int index){return shaders[index];}
}
