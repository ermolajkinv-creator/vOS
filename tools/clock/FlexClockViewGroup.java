/* Compile only the public lifecycle callbacks for the two pinned, optimized
 * Lineage 24 builds. ClockLink retains the host class, fields, interfaces
 * and stock implementations, including R8's inlined constructor. */
package com.android.systemui.shared.clocks.view;

import android.content.Context;
import android.graphics.Canvas;
import android.view.ViewGroup;
import android.view.MotionEvent;
import org.vos.systemui.VosKeyguardClock;

public abstract class FlexClockViewGroup extends ViewGroup {
    private VosKeyguardClock vos;
    private int vosWidthSpec,vosHeightSpec;
    protected FlexClockViewGroup(Context context){super(context);}
    public abstract void drawDigits(Canvas canvas);
    public abstract void measureDigits(int w,int h);
    public abstract void measureDigitSize(boolean children);
    public abstract void dozeDigits(float value);

    private VosKeyguardClock clock(){
        if(vos==null)vos=new VosKeyguardClock(this);
        return vos;
    }
    @Override public final boolean onInterceptTouchEvent(MotionEvent event){
        return clock().intercept(event)||super.onInterceptTouchEvent(event);
    }
    @Override public final boolean onTouchEvent(MotionEvent event){
        return clock().touch(event)||super.onTouchEvent(event);
    }
    @Override public final void onDraw(Canvas canvas){
        if(!clock().draw(canvas))drawDigits(canvas);
    }
    @Override public final void onMeasure(int widthSpec,int heightSpec){
        vosWidthSpec=widthSpec;
        vosHeightSpec=heightSpec;
        clock();
        measureDigits(widthSpec,heightSpec);
    }
    // The optimized controller remeasures the face between layout passes, too.
    public final void updateDigitSize(boolean measureChildren){
        measureDigitSize(measureChildren);
        if(clock().measure(vosWidthSpec,vosHeightSpec))setMeasuredDimension(vos.width(),vos.height());
    }
    public final void setDozeFraction(float fraction){
        dozeDigits(fraction);
        clock().setDozing(fraction>0f);
    }
}
