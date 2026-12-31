package org.vos.glass;

/** Pixel gestures for the lock clock. Coordinates share one stable space for
 * the whole gesture. For a pinch, pass the midpoint and the finger distance. */
public final class ClockTransform {
    public static final int MOVE=0, LEFT=1, RIGHT=2, TOP=3, BOTTOM=4, PINCH=5;
    public static final int MIN_W=25, MAX_W=96, MIN_H=8, MAX_H=75;
    public int mode=MOVE;
    private int area, availableW, availableH;
    private int width, height, x, y, startW, startH, left, top;
    private float startX, startY, initialSpan, initialFit;

    /** Test edge midpoints first, keeping the middle draggable even on tiny clocks. */
    public static int hit(float dx,float dy,float halfW,float halfH,float reach){
        float ax=Math.abs(dx),ay=Math.abs(dy);
        float side=ax<halfW*.57f?Float.MAX_VALUE:(ax-halfW)*(ax-halfW)+ay*ay;
        float cap=ay<halfH*.57f?Float.MAX_VALUE:(ay-halfH)*(ay-halfH)+ax*ax;
        if(Math.min(side,cap)>reach*reach)return MOVE;
        if(side<cap)return dx<0?LEFT:RIGHT;
        return dy<0?TOP:BOTTOM;
    }

    private static int clamp(int n,int min,int max){return Math.max(min,Math.min(n,max));}
    private int pixels(int percent){return Math.max(1,area*percent/100);}
    // Same rounding as LockLayout.place(), including its uniform shrink to fit.
    private float fit(int w,int h){
        return Math.min(1f,Math.min(availableW/(float)pixels(w),availableH/(float)pixels(h)));
    }
    private int size(int percent,float fit){return Math.max(1,Math.round(pixels(percent)*fit));}

    /** area is the reference width for both size percentages. The available
     * rectangle is the actual intersection with the host after insets. */
    public void begin(ClockDesign design,int mode,int area,int availableWidth,int availableHeight,
                      float x,float y,float span){
        this.mode=mode;
        this.area=area;
        availableW=availableWidth;
        availableH=availableHeight;
        if(area<=0||availableW<=0||availableH<=0)return;
        width=design.width;height=design.height;
        this.x=design.x;this.y=design.y;
        initialFit=fit(width,height);
        startW=size(width,initialFit);startH=size(height,initialFit);
        left=(availableW-startW)*this.x/100;
        top=(availableH-startH)*this.y/100;
        startX=x;startY=y;initialSpan=span;
    }

    private int position(float offset,int room,int previous,boolean snap){
        if(room<=0)return previous;
        if(offset<=0)return 0;
        if(offset>=room)return 100;
        // Keep the magnetic zone small on nearly full-width faces.
        if(snap&&Math.abs(offset-room*.5f)<=Math.min(area*.014f,room*.08f))return 50;
        int n=Math.round(offset*100f/room);
        // The layout truncates to integer pixels. Check the next percentage
        // too, since it may land closer to the requested physical edge.
        if(n<100&&Math.abs((n+1)*room/100-offset)<Math.abs(n*room/100-offset))n++;
        return n;
    }

    private int resize(boolean horizontal,float delta,int limit){
        int current=horizontal?width:height, start=horizontal?startW:startH;
        if(delta==0)return current;
        float wanted=Math.min(limit,start+delta);
        int best=current;
        float error=Math.abs(wanted-start);
        // In a reduced window several stored sizes can map to the same visible
        // size. Search only the legal integer percentages on the dragged axis.
        int step=delta<0?-1:1;
        int min=horizontal?MIN_W:MIN_H,max=horizontal?MAX_W:MAX_H;
        for(int p=current+step;p>=min&&p<=max;p+=step){
            float scale=horizontal?fit(p,height):fit(width,p);
            int visible=size(p,scale);
            if(visible>limit)break;
            float diff=Math.abs(wanted-visible);
            if(diff<error){best=p;error=diff;}
            if(step>0?visible>=wanted:visible<=wanted)break;
        }
        return best;
    }

    // Largest stored percentage whose integer pixel size fits around the
    // requested centre. Moving the fingers off screen should not shrink a face.
    private int pinchLimit(float centre,int available,int start){
        int diameter=Math.max(start,(int)(2f*Math.min(centre,available-centre)));
        return (diameter*100+99)/area;
    }

    /** Recompute from the gesture's original rectangle, avoiding cumulative drift. */
    public void move(ClockDesign d,float x,float y,float span){
        if(area<=0||availableW<=0||availableH<=0)return;
        float dx=x-startX,dy=y-startY;
        int w=width,h=height;
        if(mode==PINCH&&initialSpan>0&&span!=initialSpan){
            float low=Math.max(MIN_W/(float)width,MIN_H/(float)height);
            int maxW=Math.min(MAX_W,pinchLimit(left+startW*.5f+dx,availableW,startW));
            int maxH=Math.min(MAX_H,pinchLimit(top+startH*.5f+dy,availableH,startH));
            float high=Math.min(maxW/(float)width,maxH/(float)height);
            float scale=Math.max(low,Math.min(high,initialFit*span/initialSpan));
            // Once the original rectangle already fills an axis, magnifying
            // further cannot make it larger. Keep the saved size in that case.
            if(initialFit==1f||scale<initialFit){
                w=Math.round(width*scale);h=Math.round(height*scale);
            }
        }else if(mode==LEFT||mode==RIGHT){
            w=resize(true,mode==LEFT?-dx:dx,mode==LEFT?left+startW:availableW-left);
        }else if(mode==TOP||mode==BOTTOM){
            h=resize(false,mode==TOP?-dy:dy,mode==TOP?top+startH:availableH-top);
        }
        float scale=fit(w,h);
        int dw=startW-size(w,scale),dh=startH-size(h,scale);
        if(dw==0&&dh==0){w=width;h=height;}
        boolean drag=mode==MOVE||mode==PINCH;
        float shiftX=drag?dx:0,shiftY=drag?dy:0;
        if(mode!=RIGHT)shiftX+=mode==LEFT?dw:dw*.5f;
        if(mode!=BOTTOM)shiftY+=mode==TOP?dh:dh*.5f;
        d.width=w;d.height=h;
        d.x=(dw==0&&shiftX==0)||(mode==PINCH&&dx==0&&this.x==50)?this.x:
                position(left+shiftX,availableW-startW+dw,this.x,drag&&dx!=0);
        d.y=(dh==0&&shiftY==0)||(mode==PINCH&&dy==0&&this.y==50)?this.y:
                position(top+shiftY,availableH-startH+dh,this.y,drag&&dy!=0);
    }
}
