package org.vos.glass;

import android.content.Context;
import android.graphics.Typeface;
import android.util.LruCache;

/** The same variable outlines as the product's google-sans-flex-clock family.
 * Loading the asset also makes the editor work on development AVDs. */
public final class ClockFont {
    private static final LruCache<Integer,Typeface> faces=new LruCache<>(12);
    private ClockFont(){}
    public static synchronized Typeface get(Context context,int weight,int width,int round,int italic){
        int id=(((weight*160+width)*101+round)*2+italic);
        Typeface known=faces.get(id);
        if(known!=null)return known;
        String axes="'wght' "+weight+", 'wdth' "+width+", 'ROND' "+round+", 'slnt' "+(-10*italic);
        Typeface face=new Typeface.Builder(context.getAssets(),"VosClock.ttf")
                .setFontVariationSettings(axes).build();
        if(face==null)face=Typeface.create("google-sans-flex-clock",Typeface.NORMAL);
        faces.put(id,face);
        return face;
    }
}
