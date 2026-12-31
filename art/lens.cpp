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
C render(double x,double y,int s){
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
