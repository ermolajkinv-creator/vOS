// Procedural wallpaper for vOS. Coordinates in display widths.
#include <cstdio>
#include <cstdlib>
#include <cmath>
#include <algorithm>
#include <random>
using namespace std;
struct C {
 double r,g,b;
 C operator*(double k) const {return {r*k,g*k,b*k};}
 C operator+(C a) const {return {r+a.r,g+a.g,b+a.b};}
};
double sat(double a) {return clamp(a,0.,1.);}
C mix(C a,C b,double s){return a*(1-sat(s))+b*sat(s);}
double g(double d,double w){return exp(-d*d/(w*w));}
const C white={253,254,255};
C P[][5]={
 {{8,16,57},{13,51,172},{49,119,255},{108,216,253},{231,243,255}},
 {{60,18,43},{173,49,78},{254,116,94},{255,177,128},{255,242,219}},
 {{2,34,40},{1,90,94},{20,164,151},{135,237,196},{235,252,238}},
 {{28,16,74},{70,35,162},{129,98,244},{219,160,255},{246,228,255}},
 {{11,13,22},{47,53,66},{94,104,121},{158,175,195},{238,244,249}}
};
C spectrum(double v,int s){
 v=clamp(v,0.,3.9999);int j=int(v);return mix(P[s][j],P[s][j+1],v-j);
}
// A twisted band of coloured light. The higher lobe illuminates the clock,
// while the shadow of the lower lobe sits behind the app grid.
C aurora(double x,double y){
 double cy=y-1.10;
 C c=mix({2,8,19},{7,35,39},g(y-.25,.43)*g(x-.65,.62));
 c=c+C{5,21,30}*g(cy-.29,.68);
 for(int layer=0;layer<2;layer++){
  double dir=layer==0?1:-1;
  double u=x-.60+.14*dir, v=cy+.12*dir;
  double angle=atan2(v,u);
  double rad=sqrt(u*u+v*v);
  double t=angle+dir*.46;
  double arc=.57+.13*cos(2*t-.43)+.038*sin(3*angle);
  double d=rad-arc;
  double window=pow(.5+.5*cos(angle-(layer==0?-2.20:1.04)),2.0);
  double w=.055+.116*(.5+.5*cos(3*angle+.48));
  double glow=.5+.5*cos(2*t+dir*.56);
  C blue={27,100,255},cyan={22,246,236},lime={161,255,43};
  C tone=mix(mix(blue,cyan,.5+.5*sin(2*t)),lime,pow(.5+.5*cos(t+1.65),3));
  if(layer)tone=mix({6,120,255},{43,255,116},.5+.5*sin(2*angle-1.04));
  double fade=(.24+.76*window)*sat(rad*3);
  c=c+tone*(fade*.18*g(d,w*2.35));
  double f=d/w;
  c=mix(c,tone,fade*g(f-.08,1.08)*(.82+.16*glow));
  c=c+mix(tone,white,.66)*(fade*glow*.52*g(f+.18,.32));
  c=mix(c,{0,9,16},.58*g(f+.70,.36)*fade);
  c=c+white*(fade*.64*g(d+w*.44,.004+.022*glow));
  c=c+blue*(fade*.61*g(d+w*.52,.012+.025*glow));
  c=c+tone*(fade*.41*g(d+w*.93,.044));
 }
 double arc=sin(2.5*x+.1)*.31;
 c=c+C{6,51,184}*(.61*g(y-.35-arc,.083));
 return c*(1-.45*g(y-.36,.26)-.20*g(y-1.45,.37));
}
// A stable one-dimensional value field, sampled at several scales for ridges.
double hash1(int i) {
 unsigned v=unsigned(i)*0x9E3779B9u;
 v^=v>>16; v*=0x85ebca6bu; v^=v>>13; v*=0xc2b2ae35u; v^=v>>16;
 return v/4294967296.;
}
double noise1(double x){
 int j=int(floor(x)); double f=x-j;
 return hash1(j)+(hash1(j+1)-hash1(j))*f*f*(3-2*f);
}
double ridge(double x){
 return .083*(noise1(5*x)-.5)+.043*(noise1(x*11)-.5)
       +.016*(noise1(x*27)-.5)+.007*(noise1(x*61)-.5)
       +.003*(noise1(x*167)-.5)+.0016*(noise1(x*357)-.5);
}

// Polished carbon fins lit by a narrow bundle of blue-green fibre optics.
C neon(double x,double y){
 C c=mix({1,4,9},{4,23,30},g(x-.83,.63)*g(y-.81,.74));
 c=c+C{1,15,28}*(g(x,.42)*g(y-1.42,.75));
 for(int i=0;i<8;i++){
   double k=i%4, u=i<4?x:1-x;
   double rail=i<4 ? 1.24-.49*u+.12*cos(5.5*u-1.05) : 1.59-.32*u+.092*cos(6.7*u-.46);
   double spread=i<4 ? .065+.15*g(u-.06,.44) : .064+.114*u*u;
   double d=y-rail-spread*(k-1.72);
   double focus=g(u-(i<4?.70:.33)-.055*k,.26);
   double vig=g(u-.52,.67)*(.22+.78*focus);
   double n=d/spread;
   C edge=mix({6,104,224},{61,244,237},sat(.68+.49*sin(4*u-.5*k)));
   c=c+edge*((.22+.16*focus)*vig*g(n,.31));
   if(n<0)continue;
   C face=mix({1,4,10},{12,32,41},.25+.75*focus);
   C f=face*(.3+.67*g(n-.27,.27)+1.2*g(n-.02,.055));
   f=f+edge*(vig*(.53*g(d,.022)+.14*g(n-.31,.18)));
   f=f+edge*(vig*.17*g(n-.18,.02));
   f=f+C{24,60,67}*(.5+.5*cos(n*440))*g(n-.63,.24)*.16;
   c=mix(c,f,sat(d*840));
   double lit=.31+.69*focus;
   c=c+edge*(lit*(g(d-.003,.004)+.58*g(d-.012,.0013)));
   c=c+white*(vig*g(d-.003,.0016));
   double streak=g(u-(.12+.244*k),.067);
   c=c+edge*(streak*(.78*g(n-.15,.012)+.5*g(n-.76,.006)));
   c=c+white*(streak*g(n-.15,.004));
 }
 return c*(.34+.66*g(y-1.01,.62));
}

// Layered fibrous paper, a low sun and cuts of warm reflected light on water.
C mountain(double x,double y){
 const double sx=.649,sy=.923;
 double r=hypot(x-sx,y-sy);
 C c=mix({45,25,24},{195,122,75},.93*g(y-1.06,.48));
 c=c+C{57,47,24}*g(r,.41);
 c=c+C{12,9,7}*g(r-.209,.001);
 c=mix(c,mix({255,235,180},{255,161,86},(y-.78)/.31),sat(.5+(.142-r)*1080));
 for(int i=0;i<4;i++){
   double d=y-(.854+.052*i+.007*sin(x*5+i)+.004*noise1(x*11+i));
   c=mix(c,{236,179,128},.48*g(d,.007)*g(x-(i%2?.84:.19),.29));
 }
 const C hills[]={{194,123,78},{163,91,56},{125,65,41},{88,44,32},{65,33,27},{48,24,23},{38,21,21}};
 for(int i=0;i<7;i++){
   double u=i%2 ? 1-x : x;
   double edge=1.011+.097*i+.12*sin(3.2*u-.68)-.121*g(u-.16,.23)
       +.96*ridge(1.34*x+13.7*i+37);
   if(i>=4)edge+=.102*g(x-.65,.24);
   double d=y-edge;
   c=mix(c,{56,20,11},.30*g(d,.023));
   C paper=hills[i]*(.88+.20*g(d,.14)+.13*g(x-sx,.22));
   paper=paper+C{71,47,31}*g(d,.002);
   c=mix(c,paper,sat(.5+d*900));
   if(i==3&&y>1.306){
     double v=y-1.306;
     double ripple=noise1(y*258+x*2)*.7+noise1(y*612-x*.9)*.3;
     double glint=g(x-sx+.14*(ripple-.5),.016+.26*v);
     C lake=mix({145,81,51},{50,25,25},sat(v*3.4));
     lake=lake+C{74,49,32}*(ripple-.45)+C{119,97,62}*(glint*sat(2.4*ripple-.41));
     c=mix(c,lake,sat(v*720));
   }
 }
 // Sparse pairs of brush strokes above the distant ridge.
 for(int i=0;i<5;i++){
   double px=.26+.057*i,py=.774+.027*sin(i*1.98)-.021*i;
   double dx=abs(x-px),dy=y-py+.38*dx-6.8*dx*dx;
   double span=.013+.006*sin(i*4.31);
   if(dx<span)c=mix(c,{61,32,23},sat((span-dx)*700)*g(dy,.0014));
 }
 double grain=hash1(int(y*1763)*9239+int(x*1784))-.5;
 return (c+C{1,.88,.72}*(grain*9+2.6*(noise1(827*y+noise1(x*43))-.5)))
       *(.875+.125*g(x-.49,.48))*(1-.18*g(y-1.65,.39));
}

// A hand-programmed six-pixel grid. No interpolation between logical pixels.
C arcade(double x,double y){
 int u=int(x*180),v=int(y*180),dx=u-90,t=v-176;
 double stars=hash1(u+v*2013);
 C c=mix({8,5,21},{64,20,105},g(v-172,71));
 c=c+C{174,31,96}*(g(v-203,31)*g(dx,88));
 if(v<184){
   int a=u/11,b=v/11;
   double flicker=hash1(a+b*1234);
   int starX=3+int(5*hash1(16*a+22*b)),starY=3+int(5*hash1(98*a+17*b));
   int d=abs(u%11-starX)+abs(v%11-starY);
   if(flicker>.89&&d==0)c={210,200,255};
   if(flicker>.974&&d==1)c={123,86,184};
   if(stars>.997)c={108,75,148};
 }
 double r=hypot(dx,t);
 c=c+C{94,42,38}*g(r-44,15);
 if(r<=44 && (t<0||t%7>=1+t/11)){
   c=t<0?mix({156,245,74},{255,202,73},(t+44)/44.):
         mix({255,185,69},{255,45,139},t/35.);
 }
 for(int i=0;i<3;i++){
   int h=192+11*i+int(11*cos(.081*u+2.7*i)+8*sin(.145*u+i*4.3)
           +4*sin(.32*u+i)-.19*abs(dx)+4*noise1(.4*u+i*6));
   int z=v-h;
   if(z>=0){
     C dark[]={{97,35,131},{51,18,87},{21,9,51}};
     c=dark[i]+C{32,13,39}*g(z,6);
     if(z==0&&noise1(.19*u+i)>.52)c=c+C{71,12,52};
   }
 }
 // Distant towers and a neon perspective grid.
 int bld=u/5;
 int high=221-int((8+abs(dx)*.45)*hash1(bld*7+31));
 if(v>=high&&v<227){
   c={14,7,32};
   if(u%5!=4&&v%3==0&&stars>.67)c=stars>.93?C{159,236,78}:C{143,62,171};
   if(u%5==1&&v==high)c={233,44,134};
 }
 if(v>=227){
   int d=v-227;
   c=mix({40,8,66},{8,4,19},d/117.);
   double rays=abs(remainder(dx/(d+12.),.36))*(d+12.);
   if(rays<.56||abs(remainder(218./(d+13),1.))<94./((d+13)*(d+13)))c={93,32,142};
   if(abs(dx)<(d+17)*.64){
     c={17,8,33};
     if(abs(abs(dx)-(d+17)*.59)<1.2)c={155,246,79};
     if(abs(abs(dx)-(d+17)*.49)<.65)c={112,39,173};
     if(abs(dx)<1+d*.014&&int(92./(d+12.)*3)%2)c={222,46,141};
   }
   c=mix(c,{7,5,18},.96*sat((d-12)/119.));
 }
 return c*(1-.38*g(v-282,64));
}

// Curved silk folds with broad diffuse lobes and thin directional highlights.
C silk(double x,double y){
 double u=x-.5,v=y-1.15;
 double a=.49*u+.87*v,b=.87*u-.49*v;
 // Compress the ridges around a diagonal point of tension. Secondary ridges
 // taper away towards the crown instead of repeating at even intervals.
 double knot=g(a+.17,.52)*g(b-.42,.62);
 double warp=a+.166*sin(3.2*b+1.52*a)+.122*sin(5.4*b-1.31*a+.4)
       +.16*knot+.022*cos(10*b+6*a);
 double spread=.94+1.03*knot+.2*sin(3.7*b+1.3*a);
 double phase=(warp-.13)*spread*11.4+1.18*sin(warp*2.7-1.8*b)+.16*sin(8*a+4.4*b);
 double fine=phase*2.49-.74*cos(3*b+1.6*phase);
 double f=phase+.15*sin(fine)*(.45+.55*knot);
 double roll=sin(f)+.26*sin(2*f+1.25*b+.27);
 double tangent=cos(f)+.52*cos(2*f+1.25*b+.27);
 double lit=(.24+.77*g(v+.08,.62))*(.85+.15*cos(3*b+f*.23));
 double incidence=.31+.47*sin(4*b-1.7*a)+.11*cos(phase*.33+b*9);
 double falloff=.32+.68*g(b-.14*sin(f),.56);
 double ridgeLight=.69+.31*sin(f+.73);
 double rim=g(tangent-incidence,.68)*ridgeLight;
 double shine=g(tangent-incidence,.33)*falloff*ridgeLight;
 double shoulder=g(roll-.68,.54);
 C c=mix({24,2,13},{144,15,51},sat(.44+.43*roll+.13*tangent));
 c=c+C{74,22,32}*(shoulder*.53+.36*rim);
 c=c+C{142,95,111}*rim+C{69,68,72}*shine;
 double thread=.975+.025*cos(1780*b+f*10);
 return c*(thread*lit)+C{13,2,8};
}

C render(double x,double y,int s){
 if(s==8)return neon(x,y);
 if(s==9)return mountain(x,y);
 if(s==10)return arcade(x,y);
 if(s==11)return silk(x,y);
 if(s==5)return aurora(x,y);
 if(s==6){
   C paper=mix({47,30,79},{97,70,165},g(x-.55,.74)*g(y-.81,.92));
   for(int i=0;i<5;i++){
     double px=x-(i%2?.88:.03),py=y-(.93+.26*i);
     double t=atan2(py,px),rad=hypot(px,py);
     double d=rad-(.42-.028*i+.065*cos((i%2?7:5)*t+i));
     C colours[]={{193,145,255},{252,156,111},{241,185,223},{123,78,185},{247,205,127}};
     paper=mix(paper,{25,13,72},.45*g(d,.069));
     paper=mix(paper,colours[i]*(.88+.12*cos(rad*4)),sat(.5-d*960));
   }
   return mix(paper,{44,25,78},.54*g(y-1.6,.38)+.19);
 }
 if(s==7){
   double u=x-.86,v=y-.89,r=hypot(u,v);
   double t=atan2(v,u);
   double ink=6+14*g(r-.51,.48)+24*g(r-.46,.18)+8*cos(462*r)*g(r-.46,.21);
   C c={ink,ink,ink+1};
   c=mix(c,{236,44,34},sat(.5-(r-.263)*820));
   c=mix(c,{3,3,3},.46*g(r-.18,.13));
   c=mix(c,{209,209,204},sat(.5-(abs(r-.55)-.021)*780)*sat((-1.44-t)*50));
   double dx=remainder(x,.019),dy=remainder(y,.019);
   return c+C{28,28,30}*(g(hypot(dx,dy),.0032)*g(x-.28,.38)*g(y-.73,.61));
 }
 double f=0.1+.36*x+.75*y+g(y-.81-.5*x,.5)*.8;
 C c=spectrum(f,s);
 // Folded, polished glass. Each lens has an independently lit rim.
 for(int i=0;i<5;i++){
  double angle=1.05-.12*i+(s==1?.18:s==3?-.20:0);
  double xx=x-(.0+.066*i),yy=y-(.93+.26*i);
  if(s==2||s==4)xx=1.-x-.066*i;
  double u=xx*cos(angle)-yy*sin(angle),v=xx*sin(angle)+yy*cos(angle);
  double r=.43-.023*i+.055*sin(2.4*v+.76*i);
  double d=(1.-sqrt(pow((u+.085*sin(v*3+i*.8))/r,2)+pow((v-.1)/1.21,2)))*r;
  double gloss=.5+.5*cos(6*v+2.7*i+.35);
  c=mix(c,P[s][0],.25*g(d-.06,.125));
  c=mix(c,P[s][3],(.23+.3*gloss)*g(d,.03));
  if(d<0)continue;
  double n=d/r;
  double t=1.18+1.05*sin(3.2*v-.62*i-.5)+.46*cos(7*v-5*n+2*i)
    +1.14*g(n-.02,.34)+1.2*g(n-.18,.11)*gloss;
  C q=spectrum(t,s);
  q=mix(q,P[s][4],g(n-.036,.07)*(.37+.54*gloss));
  q=mix(q,P[s][0],g(n-.061,.035)*(.4-.28*gloss));
  q=mix(q,P[s][3],.3*g(n-.12,.022)*gloss);
  c=mix(c,q,.82+.12*gloss);
  c=mix(c,white,(.55+.45*gloss)*g(d-.001,.0024+.0015*gloss));
  c=mix(c,white,.71*gloss*g(n-.115,.004));
 }
 c=mix(c,P[s][0],.48*g(y-2.27,.44)+.26*g(y-.35,.4));
 return c;
}
int main(int argc,char**argv){
 int w=atoi(argv[1]),h=w*20/9,s=atoi(argv[2]);
 std::mt19937 rng(7777);std::normal_distribution<> noise(0.,.86);
 for(int y=0;y<h;y++)for(int x=0;x<w;x++){
  C c=render(x/(double)w,y/(double)w,s);
  double z=noise(rng);
  for(double ch:{c.r,c.g,c.b}) putchar((unsigned char)clamp(ch+z,0.,255.));
 }
}
