package org.vos.home;

import android.animation.ValueAnimator;
import android.app.AlarmManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.*;
import android.os.BatteryManager;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Date;
import java.util.Locale;

/** A single live surface. Horizontal drags stay here; vertical gestures remain with Home. */
final class WidgetStack extends FrameLayout {
    final View surface;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
    private final RectF rect=new RectF();
    private final Path bolt=new Path();
    private final float density;
    private final SharedPreferences prefs;
    private final int slop;
    private final AlarmManager alarms;
    private final String[] days=new String[7], names=new String[7];
    private final String[] descriptions=new String[WidgetModel.COUNT];
    private int page, today, power=-1, accent=0xffbbeaff, text=Color.WHITE, dim=0xcaffffff;
    private int pointer, mode, onAccent=0xff101823;
    private float hour,minute,corner;
    private String month="",date="",charge="—",powerState="",clock="",alarmText="";
    private boolean charging,watching,horizontal;
    private float downX,downY,offset;
    private VelocityTracker tracker;
    private ValueAnimator settle;
    private Typeface normal=Typeface.DEFAULT,medium=Typeface.DEFAULT_BOLD;

    WidgetStack(Context c,SharedPreferences prefs) {
        super(c);
        this.prefs=prefs;
        page=WidgetModel.page(prefs.getInt("widgetPage",0));
        density=getResources().getDisplayMetrics().density;
        slop=ViewConfiguration.get(c).getScaledTouchSlop();
        alarms=c.getSystemService(AlarmManager.class);
        setWillNotDraw(false);
        setFocusable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        surface=new View(c) {
            @Override protected void onDraw(Canvas canvas) { drawCards(canvas,getWidth(),getHeight()); }
        };
        surface.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams face=new LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.MATCH_PARENT);
        face.bottomMargin=Math.round(7*density);
        addView(surface,face);
        bolt.moveTo(.12f,-.54f);bolt.lineTo(-.34f,.08f);bolt.lineTo(-.06f,.08f);
        bolt.lineTo(-.13f,.54f);bolt.lineTo(.34f,-.08f);bolt.lineTo(.06f,-.08f);bolt.close();
    }

    int page() { return page; }
    boolean swiping() { return horizontal; }

    void style(int look,int seed,int radius) {
        mode=look;
        corner=radius*density;
        // White text stays readable on glass and on the opaque variants.
        text=Color.WHITE;
        dim=0xd6ffffff;
        accent=mode==2?0xffff6259:Color.rgb(65+Color.red(seed)*190/255,
                65+Color.green(seed)*190/255,65+Color.blue(seed)*190/255);
        onAccent=Color.luminance(accent)<.27f?Color.WHITE:0xff101823;
        normal=mode==2||mode==5?Typeface.MONOSPACE:mode==4?Typeface.SERIF:Typeface.DEFAULT;
        medium=Typeface.create(normal,560,false);
        invalidate();
        surface.invalidate();
    }

    private final BroadcastReceiver receiver=new BroadcastReceiver() {
        @Override public void onReceive(Context c,Intent intent) {
            if (Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) updatePower(intent);
            else updateTime();
        }
    };

    private void updatePower(Intent info) {
        int state=info==null ? -1 : info.getIntExtra(BatteryManager.EXTRA_STATUS,-1);
        power=info==null ? -1 : WidgetModel.level(info.getIntExtra(BatteryManager.EXTRA_LEVEL,-1),
                info.getIntExtra(BatteryManager.EXTRA_SCALE,0));
        boolean plugged=info!=null && info.getIntExtra(BatteryManager.EXTRA_PLUGGED,0)>0;
        charging=state==BatteryManager.BATTERY_STATUS_CHARGING;
        charge=power<0?"—":power+" %";
        int status=power<0?R.string.widget_unknown:
                state==BatteryManager.BATTERY_STATUS_FULL?R.string.widget_full:
                charging?R.string.widget_charging:
                plugged?R.string.widget_plugged:
                state==BatteryManager.BATTERY_STATUS_DISCHARGING?R.string.widget_unplugged:R.string.widget_battery;
        powerState=getResources().getString(status);
        descriptions[WidgetModel.POWER]=getResources().getString(R.string.widget_battery)+", "+charge+", "+powerState;
        changed();
    }

    private void updateTime() {
        Locale locale=getResources().getConfiguration().getLocales().get(0);
        ZonedDateTime now=ZonedDateTime.now();
        LocalDate current=now.toLocalDate(), first=WidgetModel.firstDay(current,locale);
        for (int i=0;i<7;i++) {
            LocalDate d=first.plusDays(i);
            days[i]=String.valueOf(d.getDayOfMonth());
            names[i]=d.getDayOfWeek().getDisplayName(TextStyle.SHORT,locale).replace(".","");
            if (current.equals(d)) today=i;
        }
        month=current.format(DateTimeFormatter.ofPattern("LLLL",locale));
        if (!month.isEmpty()) month=month.substring(0,1).toUpperCase(locale)+month.substring(1);
        date=days[today];
        descriptions[WidgetModel.WEEK]=current.format(DateTimeFormatter.ofPattern(
                DateFormat.getBestDateTimePattern(locale,"EEEEMMMMd"),locale));
        AlarmManager.AlarmClockInfo next=null;
        try { if (alarms!=null) next=alarms.getNextAlarmClock(); }
        catch (RuntimeException unavailable) { /* A restricted profile may have no alarm service. */ }
        ZonedDateTime time=next==null ? now :
                Instant.ofEpochMilli(next.getTriggerTime()).atZone(ZoneId.systemDefault());
        minute=time.getMinute();
        hour=(time.getHour()%12)+minute/60f;
        clock=DateFormat.getTimeFormat(getContext()).format(new Date(time.toInstant().toEpochMilli()));
        if (next==null) alarmText=getResources().getString(R.string.widget_no_alarm);
        else {
            LocalDate d=time.toLocalDate();
            String when=current.equals(d)?getResources().getString(R.string.widget_today):
                    current.plusDays(1).equals(d)?getResources().getString(R.string.widget_tomorrow):
                    d.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale,"EEEMMMd"),locale));
            alarmText=getResources().getString(R.string.widget_alarm,when);
        }
        descriptions[WidgetModel.ALARM]=alarmText+", "+clock;
        changed();
    }

    private void changed() {
        setContentDescription(descriptions[page]);
        surface.invalidate();
    }

    private void watch(boolean visible) {
        if (visible==watching) return;
        if (visible) {
            IntentFilter f=new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
            f.addAction(Intent.ACTION_DATE_CHANGED);
            f.addAction(Intent.ACTION_TIME_TICK);
            f.addAction(Intent.ACTION_TIME_CHANGED);
            f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
            f.addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED);
            Intent battery=getContext().registerReceiver(receiver,f,Context.RECEIVER_NOT_EXPORTED);
            watching=true;
            updatePower(battery);
            updateTime();
        } else {
            getContext().unregisterReceiver(receiver);
            watching=false;
            abort();
        }
    }

    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        watch(visible && isAttachedToWindow() && isShown());
    }
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        watch(isShown() && getWindowVisibility()==VISIBLE);
    }
    @Override protected void onDetachedFromWindow() {
        watch(false);
        abort();
        super.onDetachedFromWindow();
    }

    private void abort() {
        if (settle!=null) { ValueAnimator old=settle;settle=null;old.cancel(); }
        if (tracker!=null) { tracker.recycle();tracker=null; }
        horizontal=false;
        offset=0;
        surface.invalidate();
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        int a=e.getActionMasked();
        if (a==MotionEvent.ACTION_DOWN) {
            abort();
            tracker=VelocityTracker.obtain();
            downX=e.getX();downY=e.getY();pointer=e.getPointerId(0);
        }
        if (tracker!=null) tracker.addMovement(e);
        if (a==MotionEvent.ACTION_POINTER_DOWN) {
            cancelLongPress();
            setPressed(false);
            abort();
            MotionEvent cancel=MotionEvent.obtain(e);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.onTouchEvent(cancel);cancel.recycle();
            return true;
        }
        if (tracker==null) return true;
        float dx=e.getX()-downX,dy=e.getY()-downY;
        if (a==MotionEvent.ACTION_MOVE) {
            if (!horizontal && Math.abs(dx)>slop && Math.abs(dx)>1.3f*Math.abs(dy)) {
                horizontal=true;
                getParent().requestDisallowInterceptTouchEvent(true);
                MotionEvent cancel=MotionEvent.obtain(e);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.onTouchEvent(cancel);
                cancel.recycle();
            }
            if (horizontal) {
                offset=Math.max(-1f,Math.min(1f,dx/Math.max(1,getWidth())));
                surface.invalidate();
                return true;
            }
        }
        if (a==MotionEvent.ACTION_UP || a==MotionEvent.ACTION_CANCEL) {
            tracker.computeCurrentVelocity(1000);
            float speed=tracker.getXVelocity(pointer);
            tracker.recycle();tracker=null;
            if (horizontal) {
                horizontal=false;
                getParent().requestDisallowInterceptTouchEvent(false);
                move(a==MotionEvent.ACTION_CANCEL?0:WidgetModel.step(offset,speed,density));
                return true;
            }
        }
        return super.onTouchEvent(e);
    }

    private void move(int direction) {
        if (settle!=null) abort();
        if (!ValueAnimator.areAnimatorsEnabled()) { finish(direction); return; }
        settle=ValueAnimator.ofFloat(offset,-direction);
        settle.setInterpolator(new PathInterpolator(.19f,.81f,.25f,1f));
        settle.setDuration(Math.round(160+130*Math.abs(offset+direction)));
        settle.addUpdateListener(a -> {
            offset=(float)a.getAnimatedValue();
            surface.invalidate();
            if (a==settle && a.getAnimatedFraction()>=1f) finish(direction);
        });
        settle.start();
    }

    private void finish(int direction) {
        page=WidgetModel.page(page+direction);
        offset=0;
        settle=null;
        if (direction!=0) {
            performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
            prefs.edit().putInt("widgetPage",page).apply();
        }
        changed();
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo node) {
        super.onInitializeAccessibilityNodeInfo(node);
        node.setScrollable(true);
        node.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        node.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }
    @Override public boolean performAccessibilityAction(int action,Bundle args) {
        if (action==AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) { move(1);return true; }
        if (action==AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) { move(-1);return true; }
        return super.performAccessibilityAction(action,args);
    }
    @Override public boolean onKeyDown(int key,KeyEvent e) {
        if(key==KeyEvent.KEYCODE_DPAD_LEFT || key==KeyEvent.KEYCODE_DPAD_RIGHT) {
            if(e.getRepeatCount()==0) move(key==KeyEvent.KEYCODE_DPAD_LEFT?-1:1);
            return true;
        }
        return super.onKeyDown(key,e);
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        p.setStyle(Paint.Style.FILL);
        c.save();
        c.clipRect(0,getHeight()-7*density,getWidth(),getHeight());
        for (int i=2;i>=1;i--) {
            float inset=i*density*12;
            p.setColor((accent&0xffffff)|(i==2?0x65000000:0x9a000000));
            c.drawRoundRect(inset,getHeight()*.49f,getWidth()-inset,getHeight()-density*(2-i)*3.5f,
                    corner*.8f,corner*.8f,p);
        }
        c.restore();
    }

    private void drawCards(Canvas c,int w,int h) {
        if (!watching || h<2 || w<2) return;
        p.setStyle(Paint.Style.FILL);
        p.setColor(mode==4?0xbf382719:mode==5?0x86200532:0x3605142b);
        rect.set(0,0,w,h);
        c.drawRoundRect(rect,corner,corner,p);
        float u=Math.min(density,Math.min(h/91f,w/324f));
        drawPage(c,page,offset,w,h,u);
        if (offset!=0) drawPage(c,WidgetModel.page(page+(offset<0?1:-1)),
                offset+(offset<0?1:-1),w,h,u);
        float y=h-9*u;
        for(int i=0;i<3;i++) {
            int active=WidgetModel.page(page+(offset<-.5f?1:offset>.5f?-1:0));
            float x=w*.5f+(i-1)*13*u,r=(active==i?5.3f:2.05f)*u;
            p.setColor(i==active?text:0x68ffffff);
            c.drawRoundRect(x-r,y-2*u,x+r,y+2*u,2*u,2*u,p);
        }
    }

    private void drawPage(Canvas c,int index,float shift,int w,int h,float u) {
        c.save();
        c.translate(w*shift,0);
        float factor=1f-.085f*Math.abs(shift);
        c.scale(factor,factor,w*.5f,h*.5f);
        float cy=(h-10*u)*.5f;
        if (index==WidgetModel.WEEK) {
            float edge=w*.053f;
            float left=w*.257f;
            label(c,month,edge,cy-16*u,14*u,dim,left-edge-3*u,false,false);
            label(c,date,edge,cy+10*u,35*u,text,left-edge-4*u,true,false);
            float dx=(w-left-edge)/7f;
            for (int i=0;i<7;i++) {
                float x=left+(i+.5f)*dx;
                if (i==today) {
                    p.setColor(accent);
                    c.drawRoundRect(x-14*u,cy-25*u,x+14*u,cy+26*u,15*u,15*u,p);
                }
                label(c,names[i],x,cy-11*u,11*u,i==today?onAccent:dim,dx-4*u,false,true);
                label(c,days[i],x,cy+9*u,16*u,i==today?onAccent:text,dx-4*u,true,true);
            }
        } else {
            float cx=w*.153f;
            if (index==WidgetModel.POWER) {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(5*u);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setColor(0x35ffffff);
                c.drawCircle(cx,cy,26*u,p);
                p.setColor(power>=0 && power<16?0xffff726c:charging?0xff84e9b9:accent);
                rect.set(cx-26*u,cy-26*u,cx+26*u,cy+26*u);
                if (power>0) c.drawArc(rect,-90,3.6f*power,false,p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(text);
                if (charging) {
                    c.save();c.translate(cx,cy);c.scale(26*u,26*u);
                    c.drawPath(bolt,p);c.restore();
                } else {
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(2*u);
                    c.drawRoundRect(cx-11*u,cy-6*u,cx+9*u,cy+6*u,2.4f*u,2.4f*u,p);
                    c.drawLine(cx+12*u,cy-2*u,cx+12*u,cy+2*u,p);
                    p.setStyle(Paint.Style.FILL);
                    if (power>0) c.drawRoundRect(cx-9*u,cy-4*u,cx+(-9+16*power/100f)*u,cy+4*u,u,u,p);
                }
            } else {
                p.setColor(accent);
                c.drawCircle(cx,cy,28*u,p);
                p.setColor(onAccent);
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(2.4f*u);
                for (int i=0;i<12;i++) hand(c,cx,cy,i*30,22*u,24*u);
                p.setStrokeWidth(3.2f*u);
                hand(c,cx,cy,hour*30,0,13*u);
                p.setStrokeWidth(2.15f*u);
                hand(c,cx,cy,minute*6,0,19*u);
            }
            float x=w*.293f;
            label(c,index==WidgetModel.POWER?charge:clock,x,cy-9*u,32*u,text,w*.62f,true,false);
            label(c,index==WidgetModel.POWER?powerState:alarmText,x,cy+18*u,14*u,dim,w*.615f,false,false);
            float end=w-24*u;
            p.setColor(dim);p.setStrokeWidth(2*u);
            c.drawLine(end-4*u,cy-5*u,end+u,cy,p);
            c.drawLine(end+u,cy,end-4*u,cy+5*u,p);
        }
        c.restore();
    }

    private void hand(Canvas c,float x,float y,float angle,float start,float end) {
        double a=Math.toRadians(angle-90);
        float dx=(float)Math.cos(a),dy=(float)Math.sin(a);
        c.drawLine(x+dx*start,y+dy*start,x+dx*end,y+dy*end,p);
    }

    private void label(Canvas c,String label,float x,float center,float size,int color,float width,
                       boolean bold,boolean centered) {
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(bold?medium:normal);
        p.setTextAlign(centered?Paint.Align.CENTER:Paint.Align.LEFT);
        p.setColor(color);
        p.setTextSize(size);
        float needed=p.measureText(label);
        if (needed>width && width>0) p.setTextSize(size*width/needed);
        c.drawText(label,x,center-(p.ascent()+p.descent())*.5f,p);
    }
}
