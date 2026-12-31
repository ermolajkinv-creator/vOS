package org.vos.studio;

import android.graphics.Rect;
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
    static Rect bounds(ClockDesign d,int w,int h){
        int area=usable(w,h);
        int width=Math.max(1,area*d.width/100),height=Math.max(1,area*d.height/100);
        int left=(w-area)/2+(area-width)*d.x/100;
        // Reserve the status/date band above and the authentication area below.
        int top=Math.round(h*.116f)+(vertical(w,h)-height)*d.y/100;
        return new Rect(left,top,left+width,top+height);
    }
}
