package org.vos.studio;

import android.animation.ValueAnimator;
import android.view.Choreographer;

/** Damped oscillator in seconds. Moving the target keeps the current momentum. */
final class ControlSpring implements Choreographer.FrameCallback {
    interface Listener { void draw(float position,float velocity,boolean settled); }
    private final Listener listener;
    private final double decay,frequency;
    private float value,velocity,target;
    private boolean running;
    private long previous;

    ControlSpring(double omega,double damping,Listener listener){
        this.listener=listener;
        decay=omega*damping;
        frequency=omega*Math.sqrt(1-damping*damping);
    }
    void stop(){
        if(running)Choreographer.getInstance().removeFrameCallback(this);
        running=false;
    }
    void snap(float position){
        stop();
        value=target=position;velocity=0;
        listener.draw(position,0,true);
    }
    void to(float position){to(position,velocity);}
    void to(float position,float speed){
        if(!ValueAnimator.areAnimatorsEnabled()){snap(position);return;}
        target=position;velocity=speed;
        if(!running){
            running=true;
            previous=System.nanoTime();
            Choreographer.getInstance().postFrameCallback(this);
        }
    }
    @Override public void doFrame(long frame){
        if(!running)return;
        float scale=ValueAnimator.getDurationScale();
        if(scale<=0||!ValueAnimator.areAnimatorsEnabled()){snap(target);return;}
        double dt=Math.max(0,frame-previous)*1e-9/scale;
        previous=Math.max(previous,frame);
        double x=value-target, b=(velocity+decay*x)/frequency;
        double decayFactor=Math.exp(-decay*dt),sin=Math.sin(frequency*dt),cos=Math.cos(frequency*dt);
        double offset=decayFactor*(x*cos+b*sin);
        velocity=(float)(decayFactor*frequency*(b*cos-x*sin)-decay*offset);
        value=target+(float)offset;
        if(Math.abs(offset)<.0008&&Math.abs(velocity)<.01){snap(target);return;}
        listener.draw(value,velocity,false);
        if(running)Choreographer.getInstance().postFrameCallback(this);
    }
}
