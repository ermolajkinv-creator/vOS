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
C render(double x,double y,int s){
 double a=x-.42,b=y-1.10;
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
