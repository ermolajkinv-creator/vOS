package org.vos.home;

import java.util.HashSet;

public final class IconStyleTest {
    private static void must(boolean condition,String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        IconStyle defaults=IconStyle.defaults();
        must(defaults.scale==100 && defaults.shape==IconStyle.AUTO && defaults.labels,"reset");
        IconStyle manual=new IconStyle(93,IconStyle.CIRCLE,false);
        must(manual.scale==93 && manual.shape==IconStyle.CIRCLE && !manual.labels,"manual");
        must(new IconStyle(30,-3,true).scale==80,"lower bound");
        must(new IconStyle(300,7,true).scale==115,"upper bound");
        must(new IconStyle(110,6,true).shape==IconStyle.AUTO,"invalid shape");
        must(IconStyle.SEEDS.length==12 && IconStyle.PANELS.length==7,"all appearances");
        int[] accents={0xff3df4ed,0xffc58d54,0xff9cf54a,0xfff291ad};
        for (int i=0;i<accents.length;i++) must(IconStyle.SEEDS[i+8]==accents[i],"new seed");
        HashSet<IconStyle.Mask> automatic=new HashSet<>();
        for (int mode=0;mode<7;mode++) {
            automatic.add(IconStyle.mask(IconStyle.AUTO,mode));
            must(IconStyle.mask(IconStyle.CIRCLE,mode)==IconStyle.Mask.ROUND,"circle");
            must(IconStyle.mask(IconStyle.SQUIRCLE,mode)==IconStyle.Mask.SQUIRCLE,"squircle");
            must(IconStyle.mask(IconStyle.SQUARE,mode)==IconStyle.Mask.SQUARE,"rounded square");
        }
        must(automatic.size()==7,"automatic masks");
        for (float scale:new float[]{1f,1.5f,2.25f,3.5f}) for (int width:new int[]{240,320,360,400,600})
            for (int cols:new int[]{4,5,6}) {
                int cell=Math.round((width-32)*scale)/cols;
                int preferred=Math.round(54*scale);
                int last=0;
                for (int percent=80;percent<=115;percent++) {
                    int size=IconStyle.pixels(cell,preferred,scale,percent);
                    must(size>=last && size>0 && size<cell,"fit and monotonicity");
                    last=size;
                }
                must(last>IconStyle.pixels(cell,preferred,scale,80),"scale visible on narrow grids");
            }
        System.out.println("Icon sizing, masks, defaults and appearance bounds passed");
    }
}
