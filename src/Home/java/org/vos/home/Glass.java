package org.vos.home;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;

/** Wallpapers are sampled once per theme, off the UI thread. No storage permissions. */
final class Glass extends Drawable {
    static final int[] TINT = {0xff94cdff, 0xffffb894, 0xff91ead6, 0xffc5b2ff, 0xffc2c6cb};

    static Bitmap lensSource(Context context, int style) {
        try {
            Resources r = context.createPackageContext("org.vos.studio", 0).getResources();
            int id = r.getIdentifier("wall" + style, "drawable", "org.vos.studio");
            if (id == 0) return null;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inScaled = false;
            opts.inSampleSize = 1;
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeResource(r, id, opts);
            opts.inJustDecodeBounds = false;
            while (Math.max(opts.outHeight, opts.outWidth) / opts.inSampleSize > 768)
                opts.inSampleSize *= 2;
            Bitmap source = BitmapFactory.decodeResource(r, id, opts);
            if (source == null) return null;
            // A small bilinearly interpolated mip provides inexpensive low-pass filtering.
            float scale = 180f / Math.max(source.getHeight(), source.getWidth());
            Bitmap blurred = Bitmap.createScaledBitmap(source,
                    Math.max(1, Math.round(source.getWidth() * scale)),
                    Math.max(1, Math.round(source.getHeight() * scale)), true);
            if (source != blurred) source.recycle();
            return org.vos.glass.SoftGlass.Scene.diffuse(blurred,5);
        } catch (Exception unavailable) {
            return null;
        }
    }

    private final Bitmap source;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final float amount;
    Glass(View host,Bitmap source,int style,int strength,float radius,boolean panel){
        this.source=source;
        amount=strength/100f;
    }
    @Override public void draw(Canvas c){
        if(source!=null)c.drawBitmap(source,null,getBounds(),paint);
        c.drawColor(Color.argb((int)(226-amount*87),6,14,34));
    }
    public void setAlpha(int a){paint.setAlpha(a);}
    public void setColorFilter(ColorFilter f){paint.setColorFilter(f);}
    public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
