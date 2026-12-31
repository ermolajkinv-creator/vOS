package org.vos.studio;

import java.util.Random;
import org.vos.glass.ClockDesign;
import org.vos.glass.Looks;
import static org.vos.studio.ClockHandles.*;

/** Plain JVM checks for the home and free lock-screen clock editors. */
public final class ClockHandlesTest {
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }

    private static ClockDesign face(int w,int h){
        ClockDesign d=new ClockDesign();
        d.width=w;d.height=h;d.x=d.y=50;
        return d;
    }

    private static void expect(ClockDesign d,int w,int h,int x,int y,String gesture){
        check(d.width==w&&d.height==h&&d.x==x&&d.y==y,
                gesture+" expected "+w+"x"+h+" at "+x+","+y+
                ", got "+d.width+"x"+d.height+" at "+d.x+","+d.y);
    }

    private static void hits(){
        check(hit(-51,1,50,24,16)==LEFT,"left edge");
        check(hit(51,-1,50,24,16)==RIGHT,"right edge");
        check(hit(0,-24,50,24,16)==TOP,"top edge");
        check(hit(0,40,50,24,16)==BOTTOM,"inclusive hit radius");
        check(hit(0,41,50,24,16)==MOVE,"outside hit radius");
        check(hit(2,2,12,4,17)==MOVE,"small face remains draggable");
        check(hit(10,6,12,7,17)==RIGHT,"nearest side in overlapping targets");
        check(hit(-8,-9,12,7,17)==TOP,"nearest cap in overlapping targets");
    }

    private static void drag(){
        ClockHandles h=new ClockHandles();
        ClockDesign d=face(60,40);
        // Horizontal travel is 160 pixels. Vertical travel is capped at 400 on home.
        h.begin(d,MOVE,400,660,35,70,0);
        h.move(d,67,110,0);
        expect(d,60,40,70,60,"home drag");
        h.move(d,-900,1600,0);
        expect(d,60,40,0,100,"bottom left");
        h.move(d,1500,-1200,0);
        expect(d,60,40,100,0,"top right");
        h.move(d,35,70,0);
        expect(d,60,40,50,50,"return after overshoot");

        // Free lock-screen positioning uses all 500 pixels below the clock.
        h.begin(d,MOVE,400,660,35,70,0,true);
        h.move(d,67,110,0);
        expect(d,60,40,70,58,"lock drag");
        h.begin(d,MOVE,400,660,67,110,0);
        h.move(d,67,150,0);
        expect(d,60,40,70,68,"home after lock drag");
    }

    private static void edges(){
        ClockHandles h=new ClockHandles();
        int[] sides={LEFT,RIGHT,TOP,BOTTOM};
        for(int side:sides){
            boolean horizontal=side==LEFT||side==RIGHT;
            int sign=side==LEFT||side==TOP?-1:1;
            ClockDesign d=face(60,40);
            h.begin(d,side,400,480,0,0,0);
            // Diagonal motion should affect only the selected axis. Preserve the opposite edge.
            h.move(d,sign*40,sign*40,0);
            if(horizontal)expect(d,70,40,side==LEFT?33:67,50,"horizontal resize");
            else expect(d,60,50,50,side==TOP?43:57,"vertical resize");
            h.move(d,sign*3000,sign*3000,0);
            check(d.width==(horizontal?96:60)&&d.height==(horizontal?40:75),"maximum size");
            h.move(d,-sign*3000,-sign*3000,0);
            check(d.width==(horizontal?25:60)&&d.height==(horizontal?40:8),"minimum size");
            h.move(d,0,0,0);
            expect(d,60,40,50,50,"restore initial rectangle");
        }
    }

    private static void pinch(){
        ClockHandles h=new ClockHandles();
        ClockDesign d=face(60,40);
        h.begin(d,PINCH,400,480,200,240,100,true);
        h.move(d,200,240,125);
        expect(d,75,50,50,50,"stationary midpoint");
        h.move(d,224,268,125);
        expect(d,75,50,74,60,"moving midpoint");
        h.move(d,200,240,900);
        expect(d,96,64,50,50,"clamp at maximum width");
        h.move(d,200,240,0);
        check(d.width==25&&d.height==17,"clamp at minimum width");
        h.move(d,224,268,125);
        h.begin(d,MOVE,400,480,310,371,0,true);
        h.move(d,310,371,0);
        expect(d,75,50,74,60,"one finger lifted");
        h.move(d,300,343,0);
        expect(d,75,50,64,50,"resume drag after pinch");

        d=face(40,50);
        h.begin(d,PINCH,400,480,0,0,100);
        h.move(d,0,0,230);
        check(d.width==60&&d.height==75,"clamp at maximum height");
        d=face(75,10);
        h.begin(d,PINCH,400,480,0,0,100);
        h.move(d,0,0,10);
        check(d.width==60&&d.height==8,"clamp at minimum height");
        h.begin(d,PINCH,0,0,0,0,0);
        h.move(d,0,0,1);
        check(d.width==60&&d.height==8,"zero initial span and empty preview");
    }

    private static void roundTrips() throws Exception {
        Random random=new Random(412913);
        ClockHandles h=new ClockHandles();
        for(int i=0;i<10000;i++){
            ClockDesign d=ClockDesign.defaults(i%Looks.COUNT);
            d.x=random.nextInt(101);d.y=random.nextInt(101);
            String original=d.encode();
            int mode=random.nextInt(6);
            h.begin(d,mode,1+random.nextInt(1080),random.nextInt(2400),60,80,120,random.nextBoolean());
            check(h.mode==mode,"mode at iteration "+i);
            h.move(d,random.nextInt(2400)-1200,random.nextInt(4800)-2400,random.nextInt(480));
            String changed=d.encode();
            check(ClockDesign.decode(changed).encode().equals(changed),"invalid saved geometry at "+i);
            h.move(d,60,80,120);
            check(d.encode().equals(original),"drift or unrelated setting changed at "+i);
        }
    }

    public static void main(String[] args) throws Exception {
        hits();drag();edges();pinch();roundTrips();
        System.out.println("ClockHandles OK (home, lock, four edges, pinch, 10000 round trips)");
    }
}
