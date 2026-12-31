package org.vos.home;

import android.graphics.*;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;

/** Converts launcher artwork on the icon worker, before adding work-profile badges. */
final class IconPalette {
    final int seed;
    final boolean night;
    private final int ink,highlight,shade;
    IconPalette(int accent,boolean dark) {
        seed=accent;night=dark;
        float[] hsv=new float[3];
        Color.colorToHSV(seed,hsv);
        float chroma=hsv[1];
        ink=accent==0xff888888?0xfff0f0eb:tone(hsv,dark?.19f:.87f,dark?1:.54f,chroma);
        highlight=accent==0xff888888?0xff2a2a2c:tone(hsv,dark?.53f:.063f,dark?.44f:1,chroma);
        shade=accent==0xff888888?0xff212123:tone(hsv,dark?.77f:.24f,dark?.24f:.97f,chroma);
    }
    private static int tone(float[] hsv,float sat,float value,float chroma){
        return Color.HSVToColor(new float[]{hsv[0],sat*Math.min(1,chroma*2.7f),value});
    }
    private static int mix(int a,int b,float f){
        return Color.rgb((int)(Color.red(a)+(Color.red(b)-Color.red(a))*f),
                (int)(Color.green(a)+(Color.green(b)-Color.green(a))*f),
                (int)(Color.blue(a)+(Color.blue(b)-Color.blue(a))*f));
    }
    private static int intensity(int c) {
        return (Color.red(c)*54+Color.green(c)*183+Color.blue(c)*19)>>8;
    }
    private static int quantile(int[] hist,int n) {
        int i=0;
        while(i<255&&(n-=hist[i])>0)i++;
        return i;
    }
    void render(Drawable original,Bitmap image) {
        int side=image.getWidth(), count=side*side;
        int[] pixels=new int[count];
        image.getPixels(pixels,0,side,0,0,side,side);
        int[] mask=null;
        if(original instanceof AdaptiveIconDrawable) {
            AdaptiveIconDrawable adaptive=(AdaptiveIconDrawable)original;
            Drawable mono=adaptive.getMonochrome();
            Drawable layer=mono!=null?mono:adaptive.getForeground();
            if(layer!=null){
                Bitmap glyph=Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888);
                layer.setBounds(-side/4,-side/4,side+side/4,side+side/4);
                layer.draw(new Canvas(glyph));
                int[] alpha=new int[count];glyph.getPixels(alpha,0,side,0,0,side,side);
                glyph.recycle();
                long filled=0;
                for(int c:alpha)filled+=Color.alpha(c);
                if(filled>count*3L && filled<count*(mono!=null?194L:114L)) mask=alpha;
            }
        }
        // Older apps sometimes have opaque artwork, without a usable silhouette.
        // Stretch the central 95% of the luminance distribution into the theme range.
        int[] hist=new int[256];int n=0;
        if(mask==null) for(int c:pixels)if(Color.alpha(c)>125){hist[intensity(c)]++;n++;}
        int low=quantile(hist,n/40),high=quantile(hist,n-n/40);
        int span=Math.max(16,high-low);
        boolean reverse=intensity(pixels[side*side/2+side/8])<(low+high)/2;
        for(int i=0;i<count;i++){
            int alpha=Color.alpha(pixels[i]);
            if(alpha==0)continue;
            int base=mix(highlight,shade,((i%side)*.28f+(i/side)*.72f)/side);
            float weight;
            if(mask!=null)weight=Color.alpha(mask[i])/255f;
            else{
                int val=intensity(pixels[i]);
                weight=Math.max(0,Math.min(1,(val-low)/(float)span));
                if(!reverse)weight=1-weight;
            }
            pixels[i]=(alpha<<24)|(mix(base,ink,weight)&0xffffff);
        }
        image.setPixels(pixels,0,side,0,0,side,side);
    }
}
