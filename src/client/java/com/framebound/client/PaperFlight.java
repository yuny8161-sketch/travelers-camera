package com.framebound.client;

import static java.lang.Math.*;

/** Texture-space paper folds. Coordinates are in a 900-unit-high, aspect-correct viewport. */
final class PaperFlight {
    static final int SOLID = 0, SKY = 1, BANK = 2, PHOTO = 3;
    record Point(double x, double y, double u, double v) {}
    interface Surface {
        void triangle(int texture, int argb, Point a, Point b, Point c);
    }

    private final Surface out;
    private final double w, center, cover, t, time, alpha, sky;


    private final int gallery;

    PaperFlight(Surface out, double width, double progress, double seconds,
                boolean reverse, int gallery) {
        this.out = out;
        w = width;
        center = w/2;
        cover = max(1600,w);


        this.gallery = gallery;
        t = reverse ? 1-progress : progress;
        time = seconds;
        alpha = ease(.035,.12,t)*ease(1,.92,t);
        sky = ease(0,.09,t)*ease(1,.90,t);
    }

    static double ease(double a,double b,double x) {
        double k = max(0,min(1,(x-a)/(b-a)));
        return k*k*(3-2*k);
    }

    private static double mix(double a,double b,double k) { return a+(b-a)*k; }
    private static int tint(int rgb,double a) {
        return ((int)round(255*max(0,min(1,a)))<<24) | rgb;
    }

    private void pane(int tex,int color,double l,double y,double r,double bottom) {
        Point a=new Point(l,y,0,0), b=new Point(r,y,1,0);
        Point c=new Point(r,bottom,1,1), d=new Point(l,bottom,0,1);
        out.triangle(tex,color,a,b,c);
        out.triangle(tex,color,a,c,d);
    }

    private void line(Point p,Point q,double radius,int color) {
        double x=q.x-p.x, y=q.y-p.y;
        double k=radius/max(.01,hypot(x,y));
        Point a=new Point(p.x-y*k,p.y+x*k,0,0), b=new Point(p.x+y*k,p.y-x*k,0,0);
        out.triangle(SOLID,color,a,b,q);
    }

    void paint() {
        double flight = ease(.065,.87,t);
        double span = cover*(1.055+.215*flight);
        double horizon = 454 + 24*sin(2*PI*t);
        double x=center+18*sin(t*2*PI);
        double y=horizon-span*.5625*.57;
        y=min(0,max(900-span*.5625,y));
        pane(SKY,tint(0xffffff,sky),x-span/2,y,x+span/2,y+span*.5625);
        // Separate banks at different depths leave the sun and the flight path open.
        bank(-1,.38+.76*flight,100,sky*.82);
        bank(1,.31+.92*flight,190,sky*.91);
        flock(false);
        // Stagger the prints in depth. Each starts beside the distant swallow,
        // crosses a different part of the sky and passes beyond the screen edge.
        for (int i=0;i<gallery;i++) {
            int side=i%2==0?-1:1;
            double lane=i/2;
            double travel=ease(.03+.025*i,.72+.045*i,t);
            double z=.065/(1.065-travel);
            double spread=.5*travel+.5*z;
            double xPhoto=center+side*w*(.02+.073*lane+spread*.88);
            double yPhoto=450+(lane==0?-1:1)*(19+spread*580)+sin(5*t+i)*32;
            double size=min(390,w*.25)*(.037+spread*.90);
            double opacity=ease(.04+i*.015,.14+i*.015,t)*ease(.785,.65,t)*alpha;
            sheet(PHOTO+1+i,xPhoto,yPhoto,size,size*.5625,0,
                    side*(.17+.16*sin(time*1.25+i)),.48*side*cos(5*t+i),opacity,0);
        }
        glints();
        // Already a bird at the horizon. Hold the open print before zooming through it.
        double approach=ease(.04,.60,t);
        double settle=ease(.43,.61,t);
        double fold=ease(.742,.615,t);
        double chase=ease(.826,.954,t);
        double drift=sin((t-.07)*PI*3.35)*(1-settle);
        double px=center+w*.116*drift*ease(.03,.30,t);
        double py=454-94*sin(PI*approach)+12*sin(time*3.1)*(1-settle)-4*settle;
        double radius=mix(18,min(236,w*.192),approach*(.39+.61*approach));
        radius=mix(radius,min(412,w*.344),1-fold);
        radius=mix(radius,cover*.512,chase);
        double height=radius*.5625;
        double bank=.245*sin(12*t)*(1-settle);
        double wave=sin(time*5.65)*fold*(1-.82*settle);
        double angle=.32*sin(t*PI*4)*(1-settle);
        if (fold>.005) {
            // Two tapered, curved slipstreams drift off the folded paper tail.
            for (int side=-1;side<=1;side+=2) {
                double ax=px+radius*(side*.20*cos(bank)-.73*sin(bank));
                double ay=py+radius*(.73*cos(bank)+side*.20*sin(bank));
                Point prev = new Point(ax,ay,0,0);
                for (int i=1;i<=32;i++) {
                    double u=i/32.;
                    double scale=radius/236;
                    double turn=scale*(side*90*u*u-180*u*sin(bank*2)+60*u*sin(4*u+time*2));
                    Point next=new Point(ax+turn,ay+430*u*scale,0,0);
                    double r=2.6*(1-u)*scale;
                    int gold=tint(0xffedb7,alpha*fold*.74*(1-u));
                    var left=new Point(prev.x-r,prev.y,0,0);
                    var right=new Point(prev.x+r,prev.y,0,0);
                    var a=new Point(next.x-r,next.y,0,0);
                    var b=new Point(next.x+r,next.y,0,0);
                    out.triangle(SOLID,gold,left,right,a);
                    out.triangle(SOLID,gold,right,a,b);
                    prev=next;
                }
            }
        }
        sheet(PHOTO,px,py,radius,height,fold,bank,angle,alpha,wave);
        flock(true);
        bank(-1,1.2*flight,355,sky);
        bank(1,1.55*flight,455,sky);
        double flare=.52*ease(.615,.69,t)*ease(.75,.69,t)+.84*ease(.89,.934,t)*ease(1,.934,t);
        pane(SOLID,tint(0xffe6aa,.27*flare*alpha),0,0,w,900);
    }

    private void bank(int side,double z,double base,double a) {
        double width=cover*(.60+.48*z);
        double offset=cover*(.025+.64*z);
        double x=side<0?-offset:w+offset;
        double y=base+z*250;
        pane(BANK,tint(0xffffff,a*ease(.82,.67,t)),x,y,x-side*width,max(918,y+width*.5625));
    }

    private void glints() {
        for (int i=0;i<64;i++) {
            double angle=i*2.39996;
            double z=(i*.619+time*.37)%1;
            double x=center+cos(angle)*z*z*w*.78, y=455+sin(angle)*z*z*750;
            double r=(.75+z*z*3.8)*(1+.45*sin(7*time+i));
            int color=tint(0xfff6d1,sky*z*ease(.81,.62,t));
            line(new Point(x,y,0,0),new Point(x+cos(angle)*r*5,y+sin(angle)*r*5,0,0),r*.52,color);
        }
    }

    private void flock(boolean near) {
        int n=near?3:11;
        for (int i=0;i<n;i++) {
            double k=near?(t-.27-i*.093)*3.85:(t-.08)*1.45+i*.082-.34;
            if (k<0 || k>1) continue;
            double x=(near?1-k:k)*w, y=(near?205+i*244:190+(i*71)%232)+sin(k*6+i)*53;
            double size=near?37+90*k:9+i%4*4;
            double amp=sin(time*(near?8:10)+i*1.87);
            double bank=.22*sin(i+k*5);
            int color=tint(near?0x24213b:0x343353,sky*ease(0,.08,k)*ease(1,.90,k)*ease(.77,.62,t));
            for (int side=-1;side<=1;side+=2) {
                double dx=size*side;
                var root=new Point(x,y,0,0);
                var body=new Point(x,y+.16*size,0,0);
                var joint=new Point(x+.42*dx,y+size*(.32*amp-.11)+dx*.42*bank,0,0);
                var edge=new Point(joint.x,joint.y+.15*size,0,0);
                var tip=new Point(x+dx,y+size*(.50*amp+.055)+dx*bank,0,0);
                out.triangle(SOLID,color,root,joint,body);
                out.triangle(SOLID,color,body,joint,edge);
                out.triangle(SOLID,color,joint,edge,tip);
                out.triangle(SOLID,color,root,body,new Point(x+.15*dx,y+.29*size,0,0));
            }
        }
    }

    private void card(int tex,double x,double y,double w,double h,double angle,double yaw,double opacity) {
        // Rigid paper follows the wind, with a narrow cream border and a wider lower margin.
        double c=cos(angle),s=sin(angle);
        for (int layer=0;layer<2;layer++) {
            Point[] p=new Point[4];
            for (int i=0;i<4;i++) {
                int sx=i==0||i==3?-1:1, sy=i<2?-1:1;
                double depth=1/(1+sx*.18*sin(yaw));
                double dx=sx*w*cos(yaw)*depth*(layer==0?1.055:1);
                double dy=sy*h*depth*(layer==0?(sy>0?1.21:1.09):1);
                p[i]=new Point(x+c*dx-s*dy,y+s*dx+c*dy,(sx+1)*.5,(sy+1)*.5);
            }
            int ink=tint(layer==0?0xffedcb:0xffffff,opacity);
            out.triangle(layer==0?SOLID:tex,ink,p[0],p[1],p[2]);
            out.triangle(layer==0?SOLID:tex,ink,p[0],p[2],p[3]);
        }
    }

    private void sheet(int texture,double x,double y,double radius,double height,double fold,
                       double roll,double yaw,double opacity,double wave) {
        if (opacity<.003) return;
        if (texture>PHOTO) {
            card(texture,x,y,radius,height,roll,yaw,opacity);
            return;
        }
        double c=cos(roll),s=sin(roll),sy=sin(yaw),cy=cos(yaw);
        for (int side=-1;side<=1;side+=2) {
            // Perimeter follows the original print clockwise from its top centre to the tail.
            Point[] points=new Point[8];
            for (int i=0;i<8;i++) {
                double u,v,fx,fy,z;
                switch (i) {
                    case 0 -> { u=0;v=-1;fx=.067;fy=-.39;z=.04; }
                    case 1 -> { u=.22;v=-1;fx=side*.09;fy=-.14;z=-.02; }
                    case 2 -> { u=1;v=-1;fx=side*(1.32-.16*abs(wave));fy=-.65+.49*wave;z=.40*wave; }
                    case 3 -> { u=1;v=.18;fx=side*.61;fy=.06+.18*wave;z=.15*wave; }
                    case 4 -> { u=1;v=1;fx=side*.132;fy=.14;z=.06; }
                    case 5 -> { u=.34;v=1;fx=side*.235;fy=.79;z=.04; }
                    case 6 -> { u=0;v=1;fx=0;fy=.30;z=.035; }
                    default -> { u=0;v=0;fx=0;fy=.005;z=-.31; }
                }
                double local=mix(side*u,fx,fold);
                double depth=local*sy+z*fold*cy;
                double perspective=1/(1+depth*.35);
                double dx=radius*(local*cy-z*fold*sy)*perspective;
                double dy=mix(height*v,fy*radius,fold)*perspective;
                points[i]=new Point(x+dx*c-dy*s,y+dx*s+dy*c,(1+side*u)*.5,(1+v)*.5);
            }
            for (int i=0;i<6;i++) {
                var a=points[i];var b=points[i+1];var root=points[7];
                out.triangle(texture,tint(0xffffff,opacity),root,a,b);
                int paper=switch(i) {
                    case 0,3,5 -> 0xfff3dc;
                    case 1 -> side==1?0xffbd72:0xe3edff;
                    default -> 0x2e3969;
                };
                double shade=switch(i) {case 0,3,5 -> .94;case 1 -> .22;default -> .56;};
                out.triangle(SOLID,tint(paper,opacity*fold*shade),root,a,b);
                line(a,root,1.3,tint(0xfff0c5,opacity*fold*.7));
            }
            if (side==1 && fold>.02) {
                Point head=points[0], neck=points[1];
                Point beak=new Point(head.x+.105*radius*fold,head.y+.093*radius*fold,0,0);
                out.triangle(SOLID,tint(0xffd383,fold*opacity),head,beak,
                        new Point(mix(head.x,neck.x,.36),mix(head.y,neck.y,.36),0,0));
            }
            double edge=opacity*ease(.948,.85,t);
            for (int i=0;i<6;i++) {
                var a=points[i];var b=points[i+1];
                double len=max(.01,hypot(a.x-b.x,a.y-b.y));
                double k=side*min(12,radius*.039)*(1-.67*fold)/len;
                double dx=(b.y-a.y)*k,dy=(a.x-b.x)*k;
                Point l=new Point(a.x+dx,a.y+dy,0,0),r=new Point(b.x+dx,b.y+dy,0,0);
                int ink=tint(0xfff2cc,edge);
                out.triangle(SOLID,ink,a,b,l);
                out.triangle(SOLID,ink,b,l,r);

            }
        }
    }
}
