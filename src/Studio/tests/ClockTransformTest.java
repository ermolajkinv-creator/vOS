package org.vos.studio;

import java.util.Random;
import org.vos.glass.ClockDesign;
import org.vos.glass.ClockTransform;
import static org.vos.glass.ClockTransform.*;

/** Plain JVM checks. No Android classes or test framework required. */
public final class ClockTransformTest {
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }

    private static ClockDesign face(int w,int h,int x,int y){
        ClockDesign d=new ClockDesign();
        d.width=w;d.height=h;d.x=x;d.y=y;
        return d;
    }
    private static void expect(ClockDesign d,int w,int h,int x,int y,String message){
        check(d.width==w&&d.height==h&&d.x==x&&d.y==y,message+" got "+d.encode());
    }
    private static void drag(){
        ClockTransform t=new ClockTransform();
        ClockDesign d=face(60,40,50,50);
        t.begin(d,MOVE,400,400,660,35,70,0);
        t.move(d,67,110,0);
        expect(d,60,40,70,58,"tall screen");
        t.move(d,39,66,0);
        expect(d,60,40,50,50,"snap near centre");
        t.move(d,51,50,0);
        expect(d,60,40,60,46,"drag away from centre");
        t.move(d,-910,2700,0);
        expect(d,60,40,0,100,"bottom left");
        t.move(d,910,-2700,0);
        expect(d,60,40,100,0,"top right");
        t.move(d,35,70,0);
        expect(d,60,40,50,50,"return after overshoot");
        check(hit(-51,1,50,24,16)==LEFT&&hit(49,2,50,24,16)==RIGHT,"side hits");
        check(hit(0,-24,50,24,16)==TOP&&hit(0,40,50,24,16)==BOTTOM,"cap hits");
        check(hit(2,2,12,4,17)==MOVE,"small centre remains draggable");
    }
    private static void edges(){
        ClockTransform t=new ClockTransform();
        for(int side:new int[]{LEFT,RIGHT,TOP,BOTTOM}){
            int sign=side==LEFT||side==TOP?-1:1;
            boolean horizontal=side==LEFT||side==RIGHT;
            ClockDesign d=face(60,40,50,50);
            t.begin(d,side,400,400,480,0,0,0);
            t.move(d,sign*40,sign*40,0);
            // 34% of the 120 remaining pixels truncates to 40. 33% gives 39.
            if(horizontal)expect(d,70,40,side==LEFT?34:67,50,"side resize");
            else expect(d,60,50,50,side==TOP?43:57,"cap resize");
            t.move(d,sign*4000,sign*4000,0);
            if(horizontal)expect(d,80,40,side==LEFT?0:100,50,"opposite side fixed at limit");
            else check(d.height==75&&d.width==60,"vertical limit");
            t.move(d,-sign*4000,-sign*4000,0);
            check(d.width==(horizontal?MIN_W:60)&&d.height==(horizontal?40:MIN_H),"minimum");
            t.move(d,0,0,0);
            expect(d,60,40,50,50,"initial size restored");
        }
    }
    private static void pinch(){
        ClockTransform t=new ClockTransform();
        ClockDesign d=face(60,40,50,50);
        t.begin(d,PINCH,400,400,480,200,240,100);
        t.move(d,200,240,125);
        expect(d,75,50,50,50,"stationary midpoint");
        t.move(d,224,268,125);
        expect(d,75,50,74,60,"moving midpoint");
        t.move(d,200,240,900);
        expect(d,96,64,50,50,"maximum width");
        t.move(d,200,240,0);
        expect(d,25,17,50,50,"minimum width");
        d=face(40,50,25,75);
        t.begin(d,PINCH,400,400,600,0,0,100);
        t.move(d,0,0,150);
        expect(d,60,75,13,83,"off-centre pinch");
        t.begin(d,MOVE,400,400,600,120,240,0);
        t.move(d,120,240,0);
        expect(d,60,75,13,83,"lift one finger");
        t.begin(d,PINCH,400,400,600,0,0,0);
        t.move(d,0,0,120);
        expect(d,60,75,13,83,"zero starting span");
        d=face(50,30,10,50);
        t.begin(d,PINCH,400,400,600,0,0,100);
        t.move(d,0,0,180);
        expect(d,60,36,0,50,"respect nearest edge while preserving centre");
        t.move(d,60,0,180);
        expect(d,90,54,0,50,"pinch moving away from edge");
    }
    private static void reduced(){
        ClockTransform t=new ClockTransform();
        ClockDesign d=face(80,40,30,50);
        // 320 x 160 fits to 160 x 80. There are exactly 200 vertical pixels left.
        t.begin(d,MOVE,400,160,280,10,20,0);
        t.move(d,110,60,0);
        expect(d,80,40,30,70,"fitted horizontal axis");
        t.begin(d,PINCH,400,160,280,0,0,100);
        t.move(d,0,0,75);
        expect(d,30,15,50,68,"shrink a fitted face from its visible dimensions");
        d=face(60,30,50,75);
        t.begin(d,MOVE,400,300,80,0,0,0);
        t.move(d,-35,400,0);
        expect(d,60,30,25,75,"fitted vertical axis");
        t.begin(d,RIGHT,400,300,80,0,0,0);
        t.move(d,40,0,0);
        expect(d,75,30,35,75,"resize at reduced scale");
        t.begin(d,MOVE,400,0,80,0,0,0);
        t.move(d,-900,300,0);
        expect(d,75,30,35,75,"empty viewport");
    }

    private static void roundTrips()throws Exception{
        Random random=new Random(78439);
        ClockTransform t=new ClockTransform();
        for(int i=0;i<10000;i++){
            ClockDesign d=face(25+random.nextInt(72),8+random.nextInt(68),
                    random.nextInt(101),random.nextInt(101));
            int area=1+random.nextInt(1440),w=1+random.nextInt(area),h=1+random.nextInt(2800);
            int mode=random.nextInt(6);
            String original=d.encode();
            t.begin(d,mode,area,w,h,51,72,100);
            t.move(d,random.nextInt(2000)-1000,random.nextInt(5000)-2500,random.nextInt(400));
            String encoded=d.encode();
            check(ClockDesign.decode(encoded).encode().equals(encoded),"invalid theme "+i);
            t.move(d,51,72,100);
            check(d.encode().equals(original),"gesture drift "+i);
        }
    }

    public static void main(String[] args)throws Exception{
        drag();edges();pinch();reduced();roundTrips();
        System.out.println("ClockTransform OK (snap, edges, pinch, reduced windows, 10000 round trips)");
    }
}
