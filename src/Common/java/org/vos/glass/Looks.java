package org.vos.glass;

/** Stable style IDs, shared by the theme reader, launcher and Studio. */
public final class Looks {
    private Looks(){}
    public static final int GLASS=0, EXPRESSIVE=1, NOTHING=2, NEON=3, PAPER=4, ARCADE=5, SILK=6;
    public static final int COUNT=7, WALLPAPERS=12;
    private static final String[] NAMES={"Стекло","Expressive","Nothing","Неон","Бумага","Аркада","Шёлк"};
    private static final int[] LOCK_WEIGHT={400,700,500,450,350,800,400};
    public static String name(int mode){return NAMES[mode];}
    public static int weight(int mode){return LOCK_WEIGHT[mode];}
    public static int wallpaper(int mode){return mode+5;}
    public static boolean glass(int mode){return mode==GLASS||mode==NEON||mode==SILK;}
    public static int base(int mode){
        switch(mode){
            case NOTHING:return 0xff080809;
            case NEON:return 0xff04141c;
            case PAPER:return 0xff271d19;
            case ARCADE:return 0xff171126;
            case SILK:return 0xff321626;
            default:return 0xff151f32;
        }
    }
    public static int active(int mode){
        switch(mode){
            case NOTHING:return 0xffeeeeec;
            case NEON:return 0xff9afff7;
            case PAPER:return 0xffffe0b4;
            case ARCADE:return 0xffc1ff7f;
            case SILK:return 0xffffd6e2;
            default:return 0xfffcfcff;
        }
    }
}
