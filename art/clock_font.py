"""Generate vOS's clock-only variable font from the original strokes below.

Run with Python and fontTools. The build itself uses the checked-in TTF.
All masters have the same topology, including at the square ends of strokes.
"""
from itertools import product
from math import hypot, sin, cos, pi, atan2
from pathlib import Path
from tempfile import TemporaryDirectory
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.designspaceLib import DesignSpaceDocument, AxisDescriptor, SourceDescriptor
from fontTools.varLib import build
from fontTools.ttLib import TTFont

DEST = Path(__file__).resolve().parents[1] / 'src/Common/assets/VosClock.ttf'
AXES = [('Weight', 'wght', (1,400,1000)), ('Width', 'wdth', (25,100,151)),
        ('Roundness', 'ROND', (0,0,100)), ('Slant', 'slnt', (-10,0,0))]
ORDER = ['.notdef','space','colon'] + ['d'+str(i) for i in range(10)]
CMAP = {32:'space',58:'colon',**{48+i:'d'+str(i) for i in range(10)}}
STAMP = 3849984000

# y runs downwards. Expand a sequence of line and cubic strokes into
# parallel contours in physical font units, after scaling the skeleton.
class Stroke:
    def __init__(self, pen, w, h, radius, roundness, lean):
        self.pen, self.w, self.h, self.r = pen, w, h, radius
        self.roundness, self.lean = roundness, lean
        self.gap = 20 + .026*w

    def point(self,x,y):
        return (round(self.gap+self.r+x+(self.h-y)*self.lean),round(800-self.r-y))

    def contour(self,pts):
        self.pen.moveTo(self.point(*pts[0]))
        for pt in pts[1:]:
            self.pen.lineTo(self.point(*pt))
        self.pen.closePath()

    def cap(self,pt,nx,ny):
        # A rounded rectangular end morphs into a half-circle.
        x,y=pt
        k=.20+.8*self.roundness
        for i in range(1,16):
            angle=pi*i/16
            u,v=cos(angle),sin(angle)*k
            yield x+nx*u-ny*v,y+ny*u+nx*v

    def draw(self,start,*ops):
        a,b=[],[]
        x,y=start
        for op in ops:
            if a:
                # Sweep through a join, keeping a continuous outer radius.
                old=atan2(ny,nx)
                new=atan2(x-op[0],op[1]-y)
                angle=(new-old+pi)%(2*pi)-pi
                for i in range(1,13):
                    t=old+angle*i/13
                    vx,vy=self.r*cos(t),self.r*sin(t)
                    a.append((x+vx,y+vy))
                    b.append((x-vx,y-vy))
            if len(op)==2:
                X,Y=op
                size=hypot(X-x,Y-y)
                nx,ny=(Y-y)*self.r/size,(x-X)*self.r/size
                for u,v in [(x,y),(X,Y)]:
                    a.append((u+nx,v+ny))
                    b.append((u-nx,v-ny))
            else:
                x1,y1,x2,y2,X,Y=op
                for step in range(25):
                    t=step/24
                    s=1-t
                    def bezier(p,q,r,z):
                        return (s**3*p+3*s*s*t*q+3*s*t*t*r+t**3*z,
                                s*s*(q-p)+2*s*t*(r-q)+t*t*(z-r))
                    u,dx=bezier(x,x1,x2,X)
                    v,dy=bezier(y,y1,y2,Y)
                    size=hypot(dx,dy)
                    nx,ny=dy*self.r/size,-dx*self.r/size
                    a.append((u+nx,v+ny))
                    b.append((u-nx,v-ny))
                if not size: raise ValueError(op)
            x,y=X,Y
        sx,sy=b[0][0]-start[0],b[0][1]-start[1]
        self.contour(a+list(self.cap((x,y),nx,ny))+b[::-1]+list(self.cap(start,sx,sy)))

    def oval(self,x,y,W,H):
        # Keep the long stems vertical as the face narrows.
        u,v=W*.5,min(H*.5,W*.615)
        for sign in [1,-1]:
            pts=[]
            for i,(cx,cy) in enumerate([(x+W-u,y+H-v),(x+u,y+H-v),(x+u,y+v),(x+W-u,y+v)]):
                for j in range(19):
                    t=(i+j/18)*pi/2
                    pts.append((cx+(u+sign*self.r)*cos(t),cy+(v+sign*self.r)*sin(t)))
            self.contour(pts[::sign])

    def digit(self,n):
        w,h,r=self.w,self.h,self.r
        b=min(w*.55,h*.249)
        k=.5*h
        # Flat shoulders on the tall numerals, softer joins on wide ones.
        if n==0:
            self.oval(0,0,w,h)
        elif n==1:
            x=.70*w
            self.draw((.12*w,.25*w+r*.3),(x,0),(x,h))
        elif n==2:
            self.draw((0,b), (0,.29*b,.2*w,0,w*.5,0),
                      (.82*w,0,w,.35*b,w,b),
                      (w,.51*h,0,.54*h,0,h), (w,h))
        elif n==3:
            self.draw((0,0),(w,0),(.38*w,k-.32*b),(.81*w,k-.32*b,w,k-.12*b,w,k+.52*b),(w,h-b),
                      (w,h-.28*b,.81*w,h,w*.50,h),(.20*w,h,0,h-.3*b,0,h-b*.96))
        elif n==4:
            x=.81*w
            self.draw((x,h),(x,0),(x-.28*r,0),(0,.735*h),(w,.735*h))
        elif n==5:
            self.draw((w,0),(.07*w,0),(0,.48*h),(.09*w,.48*h-.47*b,.27*w,.48*h-.61*b,.51*w,.48*h-.61*b),
                      (.84*w,.48*h-.61*b,w,.48*h-.23*b,w,.48*h+.38*b),(w,h-b),
                      (w,h-.30*b,.8*w,h,.5*w,h),(.2*w,h,0,h-.32*b,0,h-b*.95))
        elif n in (6,9):
            def turn(*pairs):
                return tuple(v for x,y in pairs for v in ((x,y) if n==6 else (w-x,h-y)))
            self.oval(0,.448*h if n==6 else 0,w,.552*h)
            self.draw(turn((.78*w,0)),turn((.45*w,.19*h),(0,.29*h),(0,.448*h+min(.276*h,w*.615))))
        elif n==7:
            self.draw((0,0),(w,0),(.365*w,h))
        elif n==8:
            self.oval(.048*w,0,.904*w,.475*h)
            self.oval(0,.475*h,w,.525*h)
        else:
            for y in (.31*h,.69*h):
                self.contour([(w*.5+r*1.03*cos(t*pi/24),y+r*1.03*sin(t*pi/24)) for t in range(48)])

def make(path,weight,width,rounded,slant):
    W=176+(width-25)*4.10
    thickness=(.128*W+32)*(.35+weight*.001625)
    thickness=min(.372*W,171,thickness)
    width_units=W-thickness
    glyphs,metrics={},{}
    for name in ORDER:
        # Keep repeated points in masters: varLib requires exact compatibility.
        pen=TTGlyphPen(None,outputImpliedClosingLine=True)
        g=Stroke(pen,width_units,800-thickness,thickness/2,rounded/100,-slant*.012)
        if name[0]=='d': g.digit(int(name[-1]))
        elif name=='colon':
            g.w=W*.30-thickness*.4
            g.digit(10)
        advance=round(g.w+thickness+2*g.gap+g.lean*g.h)
        glyph=pen.glyph(dropImpliedOnCurves=False)
        if glyph.numberOfContours:
            glyph.flags[0]|=0x40
        glyphs[name]=glyph
        metrics[name]=(advance,min((p[0] for p in glyph.coordinates),default=0))
    fb=FontBuilder(1000,isTTF=True)
    fb.setupGlyphOrder(ORDER)
    fb.setupCharacterMap(CMAP)
    fb.setupGlyf(glyphs)
    fb.setupHorizontalMetrics(metrics)
    fb.setupHorizontalHeader(ascent=880,descent=-120)
    fb.setupNameTable(dict(familyName='vOS Clock',styleName='Regular',fullName='vOS Clock Regular',
                           uniqueFontIdentifier='1.0;vOS;vOSClock-Regular',psName='vOSClock-Regular',
                           version='Version 1.0',licenseDescription='GNU General Public License version 3'))
    fb.setupOS2(sTypoAscender=880,sTypoDescender=-120,usWinAscent=880,usWinDescent=120,
                sCapHeight=800,sxHeight=600,usWeightClass=weight)
    fb.setupPost()
    fb.setupMaxp()
    fb.font['head'].created=fb.font['head'].modified=STAMP
    fb.save(path)

def generate(target):
    doc=DesignSpaceDocument()
    with TemporaryDirectory() as work:
        for name,tag,values in AXES:
            doc.addAxis(AxisDescriptor(name=name,tag=tag,minimum=values[0],default=values[1],maximum=values[2]))
        for i,coords in enumerate(product(*(sorted(set(a[2])) for a in AXES))):
            path=str(Path(work,f'{i}.ttf'))
            make(path,*coords)
            doc.addSource(SourceDescriptor(name=str(i),path=path,location=dict(zip((a[0] for a in AXES),coords))))
        font,_,_=build(doc,optimize=False)
    font.recalcTimestamp=False
    font['head'].created=font['head'].modified=STAMP
    font.save(target)
    with TTFont(target) as check:
        assert [x.axisTag for x in check['fvar'].axes]==[x[1] for x in AXES]
        assert all(check['gvar'].variations['d'+str(n)] for n in range(10))
    print(target.name,target.stat().st_size,'bytes')

if __name__=='__main__':
    generate(DEST)
