// Render the eight graphic covers in the Android resource bundle. Only needed to change the artwork.
// Build with: c++ -std=c++17 -O3 tools/folio.cpp -lwebp -o /tmp/folio
// Run from the project root: /tmp/folio app/src/main/res/drawable-nodpi
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <string>
#include <vector>
#include <webp/encode.h>

namespace {
constexpr int W=1280, H=720, Samples=2;
constexpr double pi=3.14159265358979323846, aspect=16.0/9;
double sat(double x){ return std::max(0.,std::min(1.,x)); }
double smooth(double a,double b,double v){ double t=sat((v-a)/(b-a)); return t*t*(3-2*t); }
double sq(double a){ return a*a; }
double light(double t,double size){ return std::exp(-sq(t/size)); }
double wave(double t,double w){ return light(std::remainder(t,1.0),w); }
double hash(int x,int y){
    uint32_t h=(uint32_t(x)*362437u+uint32_t(y)*6353u);
    h=(h^(h>>16))*0x7feb352du;
    h=(h^(h>>15))*0x846ca68bu;
    return double(h^(h>>16))/4294967296.;
}
struct C {
    double r,g,b;
    C(double R,double G,double B):r(R),g(G),b(B){}
    C(int v):r((v>>16)&255),g((v>>8)&255),b(v&255){}
    C operator+(C other)const{ return {r+other.r,g+other.g,b+other.b}; }
    C operator*(double k)const{ return {r*k,g*k,b*k}; }
};
C mix(C a,C b,double t){t=sat(t);return a*(1-t)+b*t;}
C gloss(C color,C highlight,double opacity){return mix(color,highlight,sat(opacity));}
double spot(double x,double y,double u,double v,double a,double b){
    return std::exp(-sq((x-u)/a)-sq((y-v)/b));
}
C tide(double x,double y){
    // A curved rim cut into slate, with fine silver filament reflections.
    C c=mix(0x364359,0x1b2539,y*.78+x*.33);
    c=c+C(19,22,24)*spot(x,y,.07,-.3,.5,.47);
    double v=smooth(.3,.93,x);
    c=c+C(12,22,48)*(v*spot(x,y,.9,.32,.4,.52));
    const double a=(x-1.13)*aspect, b=y+.26;
    double r=hypot(a,b), h=atan2(b,a);
    double spec=light(h-2.44,.28)+.28*light(h-1.46,.35);
    const double rings[]={1.135,.984,.805,.58};
    for(int i=0;i<4;i++){
        double d=r-rings[i];
        double f=1-i*.08;
        c=mix(c,0x080f23,(.28+.20*spec)*light(d-.009,.047)*f*v);
        if(d<0){
            double metal=(.5+.5*std::cos((d+.06)*21))*light(d,.22);
            c=mix(c,0x23324e,.4*f*v);
            c=c+C(29,39,59)*((.17+metal*.8+spec*.52)*f*v);
            c=c+C(53,63,80)*(light(d,.07)*spec*v);
            c=mix(c,0x112241,.6*light(d+.092,.077)*v*spec);
        }
        c=gloss(c,0xf0f7ff,(.26+spec*.72)*light(d+.001,.0019)*v);
        c=gloss(c,0xbddeff,(.18+spec*.25)*light(d+.004,.004)*v);
    }
    double stripe=wave(75.*r,.065);
    if(r<1.135) c=gloss(c,0xbdd5fe,(.06+.11*spec)*stripe*v);
    return mix(c,0x202d47,.37*smooth(.54,.99,y));
}
C cloud(double x,double y){
    C c=mix(0xfafcff,0xc2d8fd,x*.76+y*.19);
    double v=smooth(.23,.97,x);
    for(int i=0;i<5;i++){
        double k=(x-.57)*2.4-.07*i;
        double d=y-(.31-i*.098-.66*(k-.35)+.21*std::sin(k*4.6+i*.45));
        double shade=light(d-.025,.15)*smooth(.1,1.,x);
        c=mix(c,0x638adb,.38*shade);
        c=mix(c,0x406fc5,.2*light(d-.008,.025)*v);
        if(d<0){
            double s=sat(.15+.54*x+.32*std::sin(k*3.5+i*.51)-.25*i/4.);
            C paper=mix(0xffffff,0x91b7f6,s);
            c=mix(c,paper,v);
            c=gloss(c,0xffffff,(.68+.26*std::sin(k*6))*light(d,.102)*v);
        }
        c=gloss(c,0xffffff,light(d,.003)*v);
    }
    double k=hypot((x-.975)*aspect,(y-1.66));
    double d=k-1.10;
    c=mix(c,0x2f6abb,.17*light(d-.06,.15)*v);
    if(d<0) c=mix(c,mix(0xf4faff,0xaac8fa,sat(-d*3)),v*.9);
    return mix(c,0xffffff,.25*smooth(.44,.98,y));
}
C gild(double x,double y){
    C c=mix(0x332e2d,0x19181c,.18+.75*y);
    double v=smooth(.32,.92,x);
    c=c+C(53,26,0)*spot(x,y,.94,.29,.28,.17);
    for(int i=0;i<4;i++){
        double dx=x-.965+.085*i;
        double ridge=.52+.112*i-.46*std::exp(-sq(dx*4.6))-.33*(x-.71)+.065*std::sin(16*dx+.88*i);
        double t=y-ridge;
        double glow=smooth(.37,.8,x)*(.3+.7*light(dx-.026,.21));
        C gold=mix(0x995923,0xffedbf,.49+.49*std::cos(dx*27+1.4*i));
        c=gloss(c,0xc78c4f,.39*light(t-.008,.08)*glow);
        c=gloss(c,0xf7cd85,.35*light(t-.006,.019)*glow);
        if(t>0){
            double w=wave(std::log(1+4*t)*(15.+i*.5)+.69*dx,.085);
            C lacquer=mix(0x1b1a20,0x6d4823,(.30+.63*light(dx,.08))*light(t,.18));
            c=mix(c,lacquer,smooth(.38,.7,x));
            c=gloss(c,gold,w*(.3+.51*glow)*light(t,.30)*v);
            c=gloss(c,gold,.65*light(t,.035)*glow);
        }
        c=gloss(c,0xffecaf,light(t,.0023)*glow);
    }
    return mix(c,0x211d1c,smooth(.55,1.,y)*.82);
}
C carbon(double x,double y){
    C c=mix(0x29292b,0x101012,.25+.58*y+.12*x);
    double a=(x-1.04)*aspect,b=y-.42, r=hypot(a,b),theta=atan2(b,a);
    double v=smooth(.47,.93,x);
    double spec=light(std::cos(theta+1.),.39)+.65*light(std::cos(theta-.74),.16);
    double groove=.25+.75*wave(110.*r,.21);
    if(r<.819){
        C record=C(18,18,19)+C(66,66,70)*(spec*groove)+C(10,10,12)*groove;
        c=mix(c,record,v);
        if(r<.46)c=mix(c,mix(0x080809,0x2d2d30,spec),v*.92);
        if(r<.30)c=mix(c,0x161617,v);
    }
    for(double edge:{.819,.745,.67,.46,.302}){
        c=gloss(c,0xffffff,v*(.1+.8*spec)*light(r-edge,.0016));
    }
    return mix(c,0x151517,.56*smooth(.42,.92,y));
}
C springwater(double x,double y){
    C c=mix(0xf2fffc,0x97e4da,x*.83+y*.16);
    double v=smooth(.28,.97,x);
    c=gloss(c,0xffffff,spot(x,y,.5,.94,.48,.46)*.83);
    c=mix(c,0x2ac9cc,spot(x,y,.79,.18,.26,.32)*.55);
    double a=(x-.859)*aspect, b=y-.39;
    double u=(a-.52*b)*.86,t=(b+.52*a)*.86;
    for(int i=0;i<4;i++) {
        double r=hypot(u,t*2.24);
        double edge=.21+.17*i;
        double d=r-edge;
        double theta=atan2(t*2.24,u);
        double spec=.47+.48*std::cos(theta*3.+.29*i+1);
        c=mix(c,0x008e8e,(.20+.43*spec)*light(d+.037,.046)*v);
        c=gloss(c,0xfaffff,(.50+.58*spec)*light(d,.032)*v);
        c=mix(c,0x02867c,(.22+.23*spec)*light(d-.042,.019)*v);
        c=gloss(c,0xffffff,(.52+.72*spec)*light(d-.065,.015)*v);
    }
    auto drop=[&](double x1,double y1,double radius){
        double dx=(x-x1)*aspect,dy=y-y1, r=hypot(dx,dy)/radius;
        c=mix(c,0x018877,.38*light(r-.85,.5)*smooth(-.5,1.,dy/radius));
        if(r>1)return;
        double alpha=std::max(0.,dy/radius);
        C glass=mix(0x077e83,0xcdffff,.83-.38*sq(r)+alpha*.45);
        c=mix(c,glass,.8);
        c=gloss(c,0xffffff,.94*spot(dx,dy,-.29*radius,-.62*radius,.32*radius,.148*radius));
        c=gloss(c,0xffffff,.89*light(r-.84,.1)*alpha);
        c=mix(c,0x247476,.76*light(r-.95,.044));
        c=gloss(c,0xffffff,light(r-.978,.03));
    };
    drop(.852,.224,.116);
    drop(.924,.105,.039);
    return mix(c,0xd7f5ed,.66*smooth(.51,.94,y));
}
C cosmos(double x,double y){
    C c=mix(0x362648,0x181934,.66*y+.27*x);
    double u=(x-.818)*aspect,v=(y-.315);
    double r=hypot(u,v);
    double a=(u-.55*v)*.877,b=(v+.55*u)*.877;
    double f=smooth(.39,.8,x);
    c=c+C(85,61,172)*(light(r,.37)*f);
    c=c+C(82,27,65)*(light(b+.137,.132)*f*.6);
    double plane=hypot(a,b*3.4);
    auto rings=[&](){
        C saturn=mix(0xa28ffb,0xffdfcb,.5+.5*std::cos(170*plane));
        c=gloss(c,saturn,.55*light(plane-.472,.036)*f);
        if(plane>.411 && plane<.52) c=gloss(c,saturn,.55*wave(plane*115,.18)*f);
        for(double d:{.40,.44,.476,.53,.565,.71}) c=gloss(c,0xffeee7,.86*f*light(plane-d,.0029));
    };
    if(b<0)rings();
    c=gloss(c,0xffdca2,light(r-.25,.045)*smooth(.04,-.28,v)*.95);
    if(r<.25){
        double z=std::sqrt(.0625-r*r), key=sat((-2*u-3.4*v+.20*z)+.04);
        double freq=(v+.44*u-.11*z)*50;
        C planet=mix(0x392167,0x8772e5,sat(.55+std::sin(freq)*.16+.065*std::sin(freq*12)+.067*std::sin(freq*2.3)));
        c=mix(0x24183f,planet,.15+.85*smooth(0,1,key));
        c=gloss(c,0xffb9b7,sq(key)*.8);
        c=gloss(c,0xffeed6,key*light(r-.25,.037));
        c=gloss(c,0xc9bcff,.6*light(r-.25,.005));
    }
    if(b>=0)rings();
    // Tiny stars in the upper right. Preserve negative space over the balance.
    int sx=int(x*50),sy=int(y*28);
    double seed=hash(sx,sy);
    if(r>.30 && seed>.81){
        double dx=x*50-sx-.12-.76*hash(sy+1,sx);
        double dy=y*28-sy-.14-.72*hash(sx+26,sy);
        double e=seed>.992?.11:.036;
        c=gloss(c,0xfffdef,light(hypot(dx,dy),e*1.2)*smooth(.34,.75,x));
    }
    return mix(c,0x241d41,.85*smooth(.48,.90,y));
}
double leaf(double x,double y,double ox,double oy,double angle,double length,double width,double blur){
    double a=(x-ox)*std::cos(angle)+(y-oy)*std::sin(angle);
    double b=(y-oy)*std::cos(angle)-(x-ox)*std::sin(angle);
    double z=a/length;
    double s=std::max(0.,std::sin(pi*sat(z)));
    return smooth(-blur,blur,width*std::pow(s,.78)-std::abs(b+.052*length*s))*smooth(-.03,.06,z)*smooth(1.05,.96,z);
}
C oat(double x,double y){
    C c=mix(0xfff4e4,0xe9ccab,x*.7+y*.24);
    double v=smooth(.3,.94,x),u=x*aspect;
    double stripe=y+x*1.25;
    double window=smooth(.031,.154,std::abs(std::remainder(stripe-.2,.63)));
    c=gloss(c,0xfff7e9,.69*window);
    c=mix(c,0xcd9061,.15*v*(1-window));
    double shadow=0.;
    for(int i=0;i<3;i++){
        double px=aspect+.12+.12*i,py=.59+.28*i;
        double angle=3.76+.157*i;
        double dx=u-px,dy=y-py;
        double h=(dx*std::cos(angle)+dy*std::sin(angle))/.94;
        double k=dy*std::cos(angle)-dx*std::sin(angle);
        double blur=.008+i*.011;
        shadow+=light(k-.09*h*h,blur)*smooth(1,.6,h)*.65;
        for(int j=1;j<=6;j++){
            double f=.15*j;
            double X=px+f*std::cos(angle)*.94-.09*f*f*std::sin(angle);
            double Y=py+f*std::sin(angle)*.94+.09*f*f*std::cos(angle);
            shadow+=leaf(u,y,X,Y,angle+(j%2?1.04:-.87)-.12*f,.22+.09*hash(i,j),.055+.024*hash(j+3,i+1),blur*1.9);
        }
    }
    return mix(c,0x915727,sat(shadow)*.34*v*(1-smooth(.51,.96,y)*.78));
}
C linen(double x,double y){
    C c=mix(0xffffff,0xe5e5e1,.2*y+.76*x);
    double a=(x-.853)*aspect,b=(y-.343);
    double v=smooth(.46,.86,x);
    double oval=hypot(a,b);
    double theta=atan2(b,a);
    double shininess=.5+.5*std::cos(theta+.38*pi);
    for(int i=0;i<9;i++){
        double d=oval-(.125+.055*i);
        c=mix(c,0xa3a5a8,v*.58*light(d-.008,.018)*shininess);
        c=gloss(c,0xffffff,v*light(d+.008,.018)*shininess);
        c=gloss(c,0xffffff,v*light(d-.01,.017)*(1-shininess));
        c=mix(c,0x8a8d8e,v*.52*light(d+.006,.012)*(1-shininess));
    }
    return mix(c,0xf3f3f2,smooth(.41,.94,y)*.83);
}
struct Art {const char* file; C (*paint)(double,double); double grain;};
const Art catalog[]={{"tide",tide,3.4},{"cloud",cloud,2.6},{"gild",gild,3.8},{"carbon",carbon,2.6},
    {"aqua",springwater,2.6},{"cosmos",cosmos,4.2},{"oat",oat,5.1},{"linen",linen,3.4}};
}
int main(int argc,char** argv){
    if(argc<2)return 1;
    std::vector<uint8_t> rgb(W*H*3);
    for(auto& art:catalog){
        if(argc>2 && art.file!=std::string(argv[2]))continue;
        for(int y=0;y<H;y++)for(int x=0;x<W;x++){
            C c(0);
            for(int u=0;u<Samples;u++)for(int v=0;v<Samples;v++)
                c=c+art.paint((x+(u+.5)/Samples)/W,(y+(v+.5)/Samples)/H);
            double lum=(hash(x,y)+hash(y+1512,x)-1.)*art.grain;
            int index=(y*W+x)*3;
            for(double channel:{c.r,c.g,c.b})rgb[index++]=uint8_t(std::clamp(channel/(Samples*Samples)+lum+.5,0.,255.));
        }
        uint8_t* bytes=nullptr;
        size_t length=WebPEncodeRGB(rgb.data(),W,H,W*3,92,&bytes);
        std::string out=std::string(argv[1])+"/folio_"+art.file+".webp";
        FILE* file=std::fopen(out.c_str(),"wb");
        if(!length||!file||std::fwrite(bytes,1,length,file)!=length)return 1;
        std::fclose(file);
        WebPFree(bytes);
        std::printf("%s %zu\n",art.file,length);
    }
}
