package org.vos.studio;

import android.graphics.Rect;
import android.graphics.RectF;
import org.vos.glass.ClockDesign;

/** Geometry in viewport coordinates, independent of wallpaper resolution. */
final class LockLayout {
    private LockLayout(){}
    static ClockDesign defaults(){
        ClockDesign d=ClockDesign.defaults(0);
        d.width=85;d.height=75;d.x=50;d.y=8;
        return d;
    }
    static int usable(int w,int h){
        return Math.max(1,Math.min(Math.round(w*.92f),Math.round(h*.70f)));
    }
    static int vertical(int w,int h){
        return Math.max(1,Math.round(h*.65f));
    }
    // SystemUI reports wallpaper-space bounds. Only shift a clock if a card
    // actually crosses its top. Never write these temporary changes to the draft.
    static void avoidCards(Rect box,int w,int h,float density,RectF area){
        float top=area.top,bottom=area.bottom;
        if(!Float.isFinite(top)||!Float.isFinite(bottom)||bottom<=top||bottom>h)return;
        // AOSP also reports the reserved small-clock slot when the large clock is
        // active. Undo its wallpaper zoom to distinguish that slot from cards.
        float scale=area.width()/w;
        if(!(scale>0&&scale<=1))return;
        float contentTop=(top-(1-scale)*h*.5f)/scale;
        if(contentTop<=196*density)return;
        int pad=Math.max(1,h/70);
        int start=Math.round(top)+pad,end=Math.round(bottom)-pad;
        if(start<=box.top||end<=start)return;
        if(box.height()>end-start){
            int half=Math.max(1,Math.round(box.width()*(end-start)/(2f*box.height())));
            int cx=box.centerX();
            box.set(cx-half,start,cx+half,end);
        }else box.offsetTo(box.left,start);
    }
    static Rect bounds(ClockDesign d,int w,int h){
        int area=usable(w,h);
        int width=Math.max(1,area*d.width/100),height=Math.max(1,area*d.height/100);
        int left=(w-area)/2+(area-width)*d.x/100;
        // Reserve the status/date band above and the authentication area below.
        int top=Math.round(h*.116f)+(vertical(w,h)-height)*d.y/100;
        return new Rect(left,top,left+width,top+height);
    }
}
