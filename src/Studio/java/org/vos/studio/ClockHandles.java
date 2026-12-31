package org.vos.studio;

import org.vos.glass.ClockDesign;

/** Geometry shared by the preview frame, edge handles and two-finger transform. */
final class ClockHandles {
    static final int MOVE=0, LEFT=1, RIGHT=2, TOP=3, BOTTOM=4, PINCH=5;
    static final int MIN_W=25, MAX_W=96, MIN_H=8, MAX_H=75;
    int mode=MOVE;
    private int width, height, x, y, usable, vertical;
    private float startX, startY, span;
    private boolean freeLock;
    private static int clamp(int value,int lo,int hi){return Math.max(lo,Math.min(value,hi));}
    private int roomY(int h){
        int remaining=vertical-usable*h/100;
        return Math.max(1,freeLock?remaining:Math.min(usable,remaining));
    }

    // Test the nearest handle. Even at minimum size, keep the middle draggable.
    static int hit(float dx,float dy,float halfW,float halfH,float reach){
        float x=Math.abs(dx),y=Math.abs(dy);
        float side=x<halfW*.57f?Float.MAX_VALUE:(x-halfW)*(x-halfW)+y*y;
        float cap=y<halfH*.57f?Float.MAX_VALUE:(y-halfH)*(y-halfH)+x*x;
        if(Math.min(side,cap)>reach*reach)return MOVE;
        if(side<cap)return dx<0?LEFT:RIGHT;
        return dy<0?TOP:BOTTOM;
    }

    void begin(ClockDesign d,int handle,int available,int verticalSpace,
               float px,float py,float distance){
        begin(d,handle,available,verticalSpace,px,py,distance,false);
    }

    void begin(ClockDesign d,int handle,int available,int verticalSpace,
               float px,float py,float distance,boolean freeLock){
        this.freeLock=freeLock;
        width=d.width;height=d.height;x=d.x;y=d.y;
        usable=Math.max(1,available);vertical=verticalSpace;
        mode=handle;startX=px;startY=py;span=Math.max(1f,distance);
    }

    void move(ClockDesign d,float px,float py,float distance){
        float dx=px-startX,dy=py-startY;
        int w=width,h=height;
        if(mode==PINCH){
            // Preserve proportions and clamp once, before rounding either axis.
            float lower=Math.max(MIN_W/(float)width,MIN_H/(float)height);
            float upper=Math.min(MAX_W/(float)width,MAX_H/(float)height);
            float scale=Math.max(lower,Math.min(upper,distance/span));
            w=Math.round(width*scale);h=Math.round(height*scale);
        }else if(mode==LEFT||mode==RIGHT){
            w=clamp(width+Math.round((mode==LEFT?-dx:dx)*100/usable),MIN_W,MAX_W);
        }else if(mode==TOP||mode==BOTTOM){
            h=clamp(height+Math.round((mode==TOP?-dy:dy)*100/usable),MIN_H,MAX_H);
        }
        // Coordinates in a theme describe the remaining space, not screen pixels.
        // Keep the opposite edge fixed, or the centre for a pinch.
        int free=usable-usable*width/100, next=usable-usable*w/100;
        int room=roomY(height), nextRoom=roomY(h);
        float dw=next-free,dh=usable*height/100-usable*h/100;
        float shiftX=mode==PINCH?dx+dw/2:mode==MOVE?dx:mode==LEFT?dw:0;
        float shiftY=mode==PINCH?dy+dh/2:mode==MOVE?dy:mode==TOP?dh:0;
        d.x=clamp(Math.round((x*free+100*shiftX)/Math.max(1,next)),0,100);
        d.y=clamp(Math.round((y*room+100*shiftY)/nextRoom),0,100);
        d.width=w;d.height=h;
    }
}
