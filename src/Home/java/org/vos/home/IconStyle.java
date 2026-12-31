package org.vos.home;

/** Values stored in the user's layout. AUTO follows the active vOS appearance. */
final class IconStyle {
    static final int AUTO=0, CIRCLE=1, SQUIRCLE=2, SQUARE=3;
    static final int MIN=80, MAX=115;
    static final int[] SEEDS={0xff3979ff,0xfffa6856,0xff009d86,0xff8861fc,
            0xff737f91,0xff397cff,0xffb19aff,0xffe53d38,
            0xff3df4ed,0xffc58d54,0xff9cf54a,0xfff291ad};
    static final int[] PANELS={0xff172236,0xff172236,0xff090909,0xff091d26,
            0xff3b2c21,0xff170e29,0xff40192e};
    final int scale, shape;
    final boolean labels;

    IconStyle(int scale, int shape, boolean labels) {
        this.scale=Math.max(MIN,Math.min(MAX,scale));
        this.shape=shape>=AUTO && shape<=SQUARE ? shape : AUTO;
        this.labels=labels;
    }

    static IconStyle defaults() { return new IconStyle(100,AUTO,true); }

    static int pixels(int cell,int preferred,float density,int scale) {
        // Reserve room for the space between neighbouring icons even on a
        // narrow six-column screen. The grid touch target stays the full cell.
        int gap=Math.max(2,Math.round(11*density));
        int normal=Math.max(1,Math.min(preferred,cell-gap));
        int limit=Math.max(1,cell-Math.round(3*density));
        return Math.max(1,Math.min(limit,Math.round(normal*scale*.01f)));
    }

    enum Mask { CLASSIC, EXPRESSIVE, ROUND, CUT, PAPER, PIXEL, SILK, SQUIRCLE, SQUARE }
    static Mask mask(int shape,int mode) {
        if (shape==CIRCLE) return Mask.ROUND;
        if (shape==SQUIRCLE) return Mask.SQUIRCLE;
        if (shape==SQUARE) return Mask.SQUARE;
        switch(mode) {
            case 1:return Mask.EXPRESSIVE;
            case 2:return Mask.ROUND;
            case 3:return Mask.CUT;
            case 4:return Mask.PAPER;
            case 5:return Mask.PIXEL;
            case 6:return Mask.SILK;
            default:return Mask.CLASSIC;
        }
    }
}
