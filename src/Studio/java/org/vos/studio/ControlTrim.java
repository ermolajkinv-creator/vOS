package org.vos.studio;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Small, non-interactive ornaments separating the date from the controls. */
final class ControlTrim extends View {
    private final ControlActivity ui;
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path curve=new Path();

    ControlTrim(ControlActivity ui){
        super(ui);this.ui=ui;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    @Override protected void onDraw(Canvas canvas){
        float unit=getResources().getDisplayMetrics().density;
        float w=getWidth()/unit,m=w*.5f;
        canvas.save();canvas.scale(unit,unit);canvas.translate(0,6);
        pen.setColor(ui.bright());pen.setStrokeWidth(1);
        switch(ui.appearance){
            case 3:
                pen.setAlpha(126);canvas.drawLine(1,0,w-2,0,pen);
                pen.setAlpha(240);pen.setStrokeWidth(2);
                for(int i=0;i<7;i++)canvas.drawLine(6*i+1,3,6*i+5,-3,pen);
                canvas.drawLine(w-29,0,w-2,0,pen);break;
            case 4:
                pen.setAlpha(128);
                canvas.drawLine(0,0,m-16,0,pen);canvas.drawLine(m+16,0,w,0,pen);
                pen.setAlpha(220);canvas.translate(m,0);canvas.rotate(45);
                canvas.drawRect(-3,-3,3,3,pen);canvas.drawRect(5,5,8,8,pen);
                canvas.drawRect(-8,-8,-5,-5,pen);break;
            case 5:
                pen.setAntiAlias(false);
                for(int i=0;i<w-3;i+=8){
                    pen.setColor(i<w*.20f?ui.bright():0xff7655a2);
                    canvas.drawRect(i,-3,i+4,0,pen);canvas.drawRect(i+4,0,i+8,3,pen);
                }
                break;
            case 6:
                pen.setStyle(Paint.Style.STROKE);pen.setAlpha(155);
                curve.rewind();curve.moveTo(0,2);curve.cubicTo(.35f*w,-10,.65f*w,10,w,-2);
                curve.moveTo(0,4);curve.cubicTo(.43f*w,-5,.57f*w,5,w,-4);
                canvas.drawPath(curve,pen);break;
        }
        canvas.restore();
    }
}
