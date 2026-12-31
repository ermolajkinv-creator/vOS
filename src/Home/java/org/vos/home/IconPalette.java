package org.vos.home;

import android.graphics.*;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;

/** Converts launcher artwork on the icon worker, before adding work-profile badges. */
final class IconPalette {
    final int seed;
    final boolean night;
    private final int ink,highlight,shade;
    private final boolean pixel;
    IconPalette(int accent,boolean dark,int mode) {
        seed=accent;night=dark;pixel=mode==5;
        if (mode>=3 && mode<=6) {
            // Light and dark surfaces remain legible with custom accent colours.
            if (mode==4) {
                ink=mix(0xff482918,accent,.19f);highlight=0xfffff8e6;shade=0xffecd4aa;
            } else {
                float lift=intensity(accent)<130?.5f:.06f;
                ink=mix(accent,0xffffffff,lift);
                highlight=mode==3?0xff113740:mode==5?0xff281741:0xff6a2443;
                shade=mode==3?0xff04151d:mode==5?0xff0c051a:0xff341126;
            }
            return;
        }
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
        int block=Math.max(1,side/27);
        int[] sample=pixel && mask==null ? pixels.clone() : pixels;
        for(int i=0;i<count;i++){
            int alpha=Color.alpha(pixels[i]);
            if(alpha==0)continue;
            int base=mix(highlight,shade,((i%side)*.28f+(i/side)*.72f)/side);
            int index=i;
            if (pixel) {
                int x=Math.min(side-1,i%side/block*block+block/2);
                int y=Math.min(side-1,i/side/block*block+block/2);
                index=y*side+x;
            }
            float weight;
            if(mask!=null)weight=Color.alpha(mask[index])/255f;
            else{
                int val=intensity(sample[index]);
                weight=Math.max(0,Math.min(1,(val-low)/(float)span));
                if(!reverse)weight=1-weight;
            }
            if (pixel) weight=Math.round(weight*4f)/4f;
            pixels[i]=(alpha<<24)|(mix(base,ink,weight)&0xffffff);
        }
        image.setPixels(pixels,0,side,0,0,side,side);
    }
}
