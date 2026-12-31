package org.vos.glass;

import android.graphics.Rect;

/** The editor and Keyguard both map x/y to the unoccupied part of the clock area. */
public final class LockLayout {
    private LockLayout(){}
    public static ClockDesign defaults(){
        ClockDesign d=ClockDesign.defaults(0);
        d.width=85;d.height=75;d.x=50;d.y=8;
        return d;
    }
    public static int usable(int w,int h){
        return Math.max(1,Math.min(Math.round(w*.92f),Math.round(h*.70f)));
    }
    public static int vertical(int w,int h){
        return Math.max(1,Math.round(h*.65f));
    }
    public static Rect bounds(ClockDesign d,int w,int h){
        Rect out=new Rect();
        place(out,d,w,h,0,0,w,h);
        return out;
    }
    // A translated or clipped parent can have less room than the editor. Respect
    // both actual Keyguard limits and the reserved date and authentication bands.
    public static void place(Rect out,ClockDesign d,int sw,int sh,int x,int y,int w,int h){
        int area=usable(sw,sh),top=Math.round(sh*.116f),left=(sw-area)/2;
        int x0=Math.max(0,left-x),x1=Math.min(w,left+area-x);
        int y0=Math.max(0,top-y),y1=Math.min(h,top+vertical(sw,sh)-y);
        if(x0>=x1||y0>=y1){out.setEmpty();return;}
        int width=Math.max(1,area*d.width/100),height=Math.max(1,area*d.height/100);
        float fit=Math.min(1f,Math.min((x1-x0)/(float)width,(y1-y0)/(float)height));
        width=Math.max(1,Math.round(width*fit));
        height=Math.max(1,Math.round(height*fit));
        int l=x0+(x1-x0-width)*d.x/100,t=y0+(y1-y0-height)*d.y/100;
        out.set(l,t,l+width,t+height);
    }
}
