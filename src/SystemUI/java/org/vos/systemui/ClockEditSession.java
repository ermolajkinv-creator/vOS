package org.vos.systemui;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewParent;

import org.vos.glass.ClockDesign;
import org.vos.glass.ClockTransform;
import org.vos.glass.LockLayout;

/** A draft drawn on the existing large face. No new window, touch monitor or wallpaper. */
public final class ClockEditSession {
    public interface Client {
        boolean canStart();
        void started();
        void userActivity(long when);
        void save(ClockDesign draft);
    }

    private static final int NONE=0, CANCEL=1, CENTER=2, DONE=3;
    private static final long IDLE_MS=18000;
    private final View host;
    private final Client client;
    private final ClockTransform gesture=new ClockTransform();
    private final Rect bounds=new Rect(),box=new Rect();
    private final RectF bar=new RectF();
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private final int slop;
    private final boolean ru;
    private final Runnable timeout=this::cancel,hold=this::activate;
    private ClockDesign source,draft;
    private boolean capture,arming,drag,heldParent,blocked;
    private int area,action,first=-1,second=-1;
    private float downX,downY;
    private long opened,lastActivity;

    public ClockEditSession(View host,Client client){
        this.host=host;
        this.client=client;
        dp=host.getResources().getDisplayMetrics().density;
        slop=ViewConfiguration.get(host.getContext()).getScaledTouchSlop();
        ru="ru".equals(host.getResources().getConfiguration().getLocales().get(0).getLanguage());
        pen.setStrokeCap(Paint.Cap.ROUND);
        pen.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
    }

    /** Called by the host just before drawing its face. Bounds are local to the same canvas. */
    public void frame(ClockDesign design,Rect available,int unit,Rect out){
        if(source!=design||area!=unit||bounds.width()!=available.width()||bounds.height()!=available.height()){
            if(capture||draft!=null)cancel();
        }
        source=design;area=unit;bounds.set(available);
        place();
        out.set(box);
    }
    private void place(){
        if(source==null||bounds.isEmpty()){box.setEmpty();return;}
        LockLayout.placeIn(box,draft==null?source:draft,area,bounds);
        if(draft==null||box.isEmpty())return;
        float width=Math.min(226*dp,bounds.width()-4*dp);
        float height=Math.min(50*dp,bounds.height()/4f);
        float x=bounds.exactCenterX()-width/2;
        boolean below=bounds.bottom-box.bottom>=box.top-bounds.top;
        float y=below?box.bottom+22*dp:box.top-height-22*dp;
        y=Math.max(bounds.top+2*dp,Math.min(bounds.bottom-height-2*dp,y));
        bar.set(x,y,x+width,y+height);
    }
    private boolean visible(){
        if(!host.isAttachedToWindow()||!host.isShown()||host.getWindowVisibility()!=View.VISIBLE||
           !host.hasWindowFocus()||box.isEmpty())return false;
        for(View v=host;v!=null;v=v.getParent() instanceof View?(View)v.getParent():null)
            if(v.getAlpha()<.3f)return false;
        return true;
    }
    public void checkVisibility(){
        if((arming||draft!=null)&&!visible())cancel();
    }
    public void reset(){
        cancel();source=null;box.setEmpty();bounds.setEmpty();
    }
    private void parent(boolean held){
        if(heldParent==held)return;
        heldParent=held;
        ViewParent p=host.getParent();
        if(p!=null)p.requestDisallowInterceptTouchEvent(held);
    }
    private void stopTracking(){
        parent(false);
        host.removeCallbacks(hold);
        arming=capture=blocked=drag=false;
        first=second=-1;action=NONE;
    }
    public void cancel(){
        boolean changed=draft!=null;
        stopTracking();
        host.removeCallbacks(timeout);
        draft=null;
        if(changed)host.invalidate();
    }
    private void expire(){
        host.removeCallbacks(timeout);
        if(draft!=null)host.postDelayed(timeout,IDLE_MS);
    }
    private int button(float x,float y){
        if(!bar.contains(x,y))return NONE;
        float cap=Math.min(bar.height()+6*dp,bar.width()*.29f);
        return x<bar.left+cap?CANCEL:x>bar.right-cap?DONE:CENTER;
    }
    private int handle(float x,float y){
        return ClockTransform.hit(x-box.exactCenterX(),y-box.exactCenterY(),
                box.width()*.5f,box.height()*.5f,23*dp);
    }
    private boolean obstructed(MotionEvent e){
        return (e.getFlags()&(MotionEvent.FLAG_WINDOW_IS_OBSCURED|
                              MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED))!=0;
    }
    // Leave the original child targets alone unless DOWN is on a visible clock or a control.
    public boolean intercept(MotionEvent e){
        if(e.getActionMasked()!=MotionEvent.ACTION_DOWN)return false;
        if(capture)cancel();
        float x=e.getX(),y=e.getY();
        boolean hit=box.contains((int)x,(int)y)||
                draft!=null&&(button(x,y)!=NONE||handle(x,y)!=ClockTransform.MOVE);
        if(hit&&source!=null&&visible()&&!obstructed(e)&&client.canStart())return true;
        cancel();
        return false;
    }
    private void activate(){
        try{
            if(!arming||!capture||source==null||!visible()||!client.canStart()){cancel();return;}
            draft=ClockDesign.decode(source.encode());
            client.started();
        }catch(java.io.IOException|RuntimeException invalid){cancel();return;}
        lastActivity=0;
        arming=false;
        parent(true);
        host.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        opened=ValueAnimator.areAnimatorsEnabled()?SystemClock.uptimeMillis():0;
        place();
        begin(ClockTransform.MOVE,downX,downY,0);
        expire();
        host.announceForAccessibility(ru?"Переместите часы или измените размер двумя пальцами":
                                     "Move the clock or pinch to resize");
        host.invalidate();
    }
    private void begin(int mode,float x,float y,float span){
        gesture.begin(draft,mode,area,bounds.width(),bounds.height(),x,y,span);
        drag=true;
    }
    private void rebase(MotionEvent e,int skip){
        int a=-1,b=-1;
        for(int i=0;i<e.getPointerCount();i++){
            if(i==skip)continue;
            if(a<0)a=i;else if(b<0)b=i;
        }
        if(a<0)return;
        first=e.getPointerId(a);second=b<0?-1:e.getPointerId(b);
        float x=e.getX(a),y=e.getY(a);
        if(b<0)begin(ClockTransform.MOVE,x,y,0);
        else{
            float dx=e.getX(b)-x,dy=e.getY(b)-y;
            begin(ClockTransform.PINCH,x+dx/2,y+dy/2,Math.max(1f,(float)Math.hypot(dx,dy)));
        }
    }
    private void move(MotionEvent e){
        int a=e.findPointerIndex(first),b=second<0?-1:e.findPointerIndex(second);
        if(a<0||second>=0&&b<0){rebase(e,-1);return;}
        float x=e.getX(a),y=e.getY(a),span=0;
        if(b>=0){
            float dx=e.getX(b)-x,dy=e.getY(b)-y;
            x+=dx/2;y+=dy/2;span=(float)Math.hypot(dx,dy);
        }
        boolean centered=draft.x==50;
        gesture.move(draft,x,y,span);
        // Shade windows may suppress automatic user activity. Only real moves
        // during an active edit extend the normal screen timeout.
        long now=e.getEventTime();
        if(lastActivity==0||now-lastActivity>=2000){
            lastActivity=now;
            client.userActivity(now);
        }
        if(!centered&&draft.x==50)host.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        place();
        host.invalidate();
    }
    public boolean touch(MotionEvent e){
        int kind=e.getActionMasked();
        if(kind==MotionEvent.ACTION_DOWN){
            if(!intercept(e))return false;
            capture=true;first=e.getPointerId(0);downX=e.getX();downY=e.getY();
            if(draft==null){
                // Until Android's configured hold threshold, allow normal swipe interception.
                arming=true;
                host.postDelayed(hold,ViewConfiguration.getLongPressTimeout());
            }else{
                parent(true);
                action=button(downX,downY);
                if(action==NONE)begin(handle(downX,downY),downX,downY,0);
                expire();host.invalidate();
            }
            return true;
        }
        if(!capture)return false;
        if(kind==MotionEvent.ACTION_CANCEL||obstructed(e)||!visible()){
            cancel();return true;
        }
        if(draft==null){
            float dx=e.getX()-downX,dy=e.getY()-downY;
            if(kind==MotionEvent.ACTION_UP)stopTracking();
            else if(e.getPointerCount()!=1||dx*dx+dy*dy>slop*slop){
                arming=false;host.removeCallbacks(hold);
            }
            return true;
        }
        expire();
        if(action!=NONE){
            if(e.getPointerCount()!=1||button(e.getX(),e.getY())!=action)blocked=true;
        }else if(kind==MotionEvent.ACTION_POINTER_DOWN)rebase(e,-1);
        else if(kind==MotionEvent.ACTION_POINTER_UP)rebase(e,e.getActionIndex());
        else if(kind==MotionEvent.ACTION_MOVE&&drag)move(e);
        if(kind==MotionEvent.ACTION_UP){
            int selected=blocked?NONE:action;
            stopTracking();
            if(selected==CANCEL)cancel();
            else if(selected==DONE){
                ClockDesign result=draft;
                cancel();
                if(client.canStart())client.save(result);
            }else if(selected==CENTER){
                draft.x=draft.y=50;place();
                host.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
            host.invalidate();
        }
        return true;
    }

    private void ink(int color,float width,float fade){
        pen.setColor(color);
        pen.setAlpha(Math.round(Color.alpha(color)*fade));
        pen.setStyle(width==0?Paint.Style.FILL:Paint.Style.STROKE);
        pen.setStrokeWidth(width*dp);
    }
    private void grip(Canvas c,float x,float y,boolean side,float f){
        float w=side?2.3f:10,h=side?10:2.3f;
        ink(0x951a3654,3.2f,f);
        c.drawRoundRect(x-w*dp,y-h*dp,x+w*dp,y+h*dp,4*dp,4*dp,pen);
        ink(Color.WHITE,0,f);
        c.drawRoundRect(x-w*dp,y-h*dp,x+w*dp,y+h*dp,4*dp,4*dp,pen);
    }
    public void draw(Canvas c){
        if(draft==null||box.isEmpty())return;
        float f=opened==0?1:Math.min(1,(SystemClock.uptimeMillis()-opened)/165f);
        if(f<1)host.postInvalidateOnAnimation();
        f=1-(1-f)*(1-f);
        float cx=box.exactCenterX(),cy=box.exactCenterY(),pad=(5+(1-f)*5)*dp;
        if(drag){
            ink(0xcc9fdfff,.85f,f);
            if(draft.x==50)c.drawLine(cx,bounds.top,cx,bounds.bottom,pen);
            if(draft.y==50)c.drawLine(bounds.left,cy,bounds.right,cy,pen);
        }
        float radius=Math.min(22*dp,box.height()*.28f);
        ink(0x5322344a,2.4f,f);
        c.drawRoundRect(box.left-pad,box.top-pad,box.right+pad,box.bottom+pad,radius,radius,pen);
        ink(0xebffffff,1.15f,f);
        c.drawRoundRect(box.left-pad,box.top-pad,box.right+pad,box.bottom+pad,radius,radius,pen);
        grip(c,box.left-pad,cy,true,f);grip(c,box.right+pad,cy,true,f);
        grip(c,cx,box.top-pad,false,f);grip(c,cx,box.bottom+pad,false,f);

        float r=bar.height()/2,mid=bar.centerY(),l=bar.left+r,t=bar.right-r;
        ink(0xe3262b38,0,f);
        c.drawRoundRect(bar,r,r,pen);
        ink(0x65ffffff,.85f,f);
        c.drawRoundRect(bar,r,r,pen);
        ink(action==CANCEL?0x88ffffff:0x26ffffff,0,f);
        c.drawCircle(l,mid,r-5*dp,pen);
        ink(action==DONE?0xff75bfff:0xff327bff,0,f);
        c.drawCircle(t,mid,r-5*dp,pen);
        ink(Color.WHITE,2.1f,f);
        c.drawLine(l-5*dp,mid-5*dp,l+5*dp,mid+5*dp,pen);
        c.drawLine(l-5*dp,mid+5*dp,l+5*dp,mid-5*dp,pen);
        c.drawLine(t-7*dp,mid,t-2*dp,mid+5*dp,pen);
        c.drawLine(t-2*dp,mid+5*dp,t+8*dp,mid-5*dp,pen);
        ink(action==CENTER?0xff91d6ff:Color.WHITE,0,f);
        pen.setTextSize(Math.min(14*dp,bar.width()*.066f));
        pen.setTextAlign(Paint.Align.CENTER);
        String label=drag?draft.width+" × "+draft.height+" %":ru?"По центру":"Center";
        c.drawText(label,bar.centerX(),mid-(pen.ascent()+pen.descent())*.5f,pen);
    }
}
