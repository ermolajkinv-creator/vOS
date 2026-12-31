package org.vos.glass;

import java.util.Locale;
import java.io.IOException;

/** Portable vOS clock recipe. Dimensions are fractions of the available area. */
public final class ClockDesign {
    public int layout, family, effect, opacity=100, weight=500;
    public int width=66, height=18, x=50, y=18, color=-1, minuteColor=-1;
    public int lockWidth=100, rounded=1, italic, lockColor=-1;
    public void preset(int index){
        layout=index;
        int[][] shapes={{78,23,0,500},{82,73,1,360},{86,34,1,740},{47,75,0,500},{72,19,2,400},{58,57,4,700}};
        int[] shape=shapes[index];
        width=shape[0];height=shape[1];family=shape[2];weight=shape[3];x=50;
    }
    public static ClockDesign defaults(int mode){
        ClockDesign d=new ClockDesign();
        d.preset(mode==1?5:0);
        if(mode==0){
            d.preset(1);d.effect=2;d.y=8;d.lockWidth=83;
        }
        if(mode==1){d.color=0xffffe5b3;d.minuteColor=0xffd5cdff;d.lockColor=0xffffdbab;d.lockWidth=77;}
        if(mode==2){d.family=5;d.width=78;d.height=21;d.x=4;d.color=-1;d.minuteColor=0xffff5449;d.rounded=0;d.lockWidth=65;}
        switch(mode){
            case Looks.NEON:
                d.family=7;d.width=86;d.height=26;d.color=0xffdbfffd;d.minuteColor=0xff58fff0;
                d.lockColor=0xff99fff4;d.lockWidth=83;d.rounded=0;break;
            case Looks.PAPER:
                d.preset(4);d.width=77;d.height=24;d.y=30;d.weight=350;
                d.color=0xfffff1d7;d.minuteColor=0xffffce94;d.lockColor=0xffffdfbc;d.lockWidth=86;d.rounded=0;break;
            case Looks.ARCADE:
                d.family=6;d.width=82;d.height=25;d.weight=800;
                d.color=0xffdfff96;d.minuteColor=0xffb2f957;d.rounded=0;d.lockWidth=118;d.lockColor=0xffccff8b;break;
            case Looks.SILK:
                d.preset(3);d.family=2;d.width=52;d.height=64;d.weight=400;d.effect=1;
                d.color=0xfffff4e3;d.minuteColor=0xffffaccb;d.lockColor=0xffffc3d6;d.lockWidth=82;d.italic=1;break;
        }
        return d;
    }
    public static String hex(int color){return String.format(Locale.ROOT,"%06X",color&0xffffff);}
    public String encode(){
        return layout+","+family+","+effect+","+opacity+","+weight+","+width+","+height+","+
            x+","+y+","+hex(color)+","+hex(minuteColor)+","+lockWidth+","+rounded+","+italic+","+hex(lockColor);
    }
    public static ClockDesign decode(String value)throws IOException {
        if(value==null||value.length()>100)throw new IOException("dial");
        String[] parts=value.split(",",-1);
        if(parts.length!=15)throw new IOException("dial fields");
        ClockDesign d=new ClockDesign();
        d.layout=number(parts[0],0,5);d.family=number(parts[1],0,7);d.effect=number(parts[2],0,3);
        d.opacity=number(parts[3],20,100);d.weight=number(parts[4],200,800);
        d.width=number(parts[5],25,96);d.height=number(parts[6],8,75);
        d.x=number(parts[7],0,100);d.y=number(parts[8],0,100);
        d.color=rgb(parts[9]);d.minuteColor=rgb(parts[10]);
        d.lockWidth=number(parts[11],25,151);d.rounded=number(parts[12],0,1);
        d.italic=number(parts[13],0,1);d.lockColor=rgb(parts[14]);
        return d;
    }
    public static ClockDesign read(String value,int mode){
        try{return decode(value);}catch(IOException ignored){return defaults(mode);}
    }
    private static int number(String value,int lo,int hi)throws IOException{
        if(!value.matches("[0-9]{1,3}"))throw new IOException("dial number");
        int n=Integer.parseInt(value);
        if(n<lo||n>hi)throw new IOException("dial range");
        return n;
    }
    private static int rgb(String value)throws IOException{
        if(!value.matches("[A-Fa-f0-9]{6}"))throw new IOException("dial RGB");
        return 0xff000000|Integer.parseInt(value,16);
    }
}
