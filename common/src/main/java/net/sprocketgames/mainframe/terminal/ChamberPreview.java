package net.sprocketgames.mainframe.terminal;

import java.util.Arrays;
import net.sprocketgames.mainframe.hardware.BioProjection;

/** Orthographic view of the projection in the desktop's pixel coordinate system. */
final class ChamberPreview implements BioProjection.Boxes {
    private int width,height;
    private double c,s,scale,x0,z0,y0;
    private int[] colours=new int[0];
    private double[] depth=new double[0];

    void paint(StationScreenBase.Paint p,int left,int top,int w,int h,double yaw,BioProjection scene,double time){
        width=Math.min(240,w);
        height=Math.min(220,h);
        if(width<=0 || height<=0)return;
        if(colours.length<width*height){
            colours=new int[width*height];
            depth=new double[width*height];
        }
        Arrays.fill(colours,0);
        Arrays.fill(depth,Double.NEGATIVE_INFINITY);
        c=Math.cos(yaw);
        s=Math.sin(yaw);
        double span=Math.hypot(scene.width(),scene.depth());
        scale=Math.min((width-8)/span,(height-8)/(.5*span+.866*scene.height()));
        x0=scene.width()/2.;
        z0=scene.depth()/2.;
        y0=scene.height()/2.;
        scene.draw(this,time,400);
        for(int y=0;y<height;y++){
            for(int x=0;x<width;){
                int colour=colours[y*width+x],end=x+1;
                while(end<width && colours[y*width+end]==colour)end++;
                if(colour!=0)p.rect(left+(w-width)/2+x,top+(h-height)/2+y,end-x,1,colour);
                x=end;
            }
        }
    }

    @Override public void box(float x,float y,float z,float w,float h,float d,int colour){
        double u0=x-x0,v0=z-z0;
        double low=Double.POSITIVE_INFINITY,high=Double.NEGATIVE_INFINITY;
        for(int i=0;i<4;i++){
            double u=c*(u0+(i%2)*w)-s*(v0+(i/2)*d);
            low=Math.min(low,u);
            high=Math.max(high,u);
        }
        int right=Math.min(width,(int)Math.ceil(width*.5+scale*high));
        for(int col=Math.max(0,(int)(width*.5+scale*low));col<right;col++){
            double u=(col+.5-width*.5)/scale;
            double a=(u0-c*u)/(Math.abs(s)<1e-9?1e-9:s);
            double b=(u0+w-c*u)/(Math.abs(s)<1e-9?1e-9:s);
            double e=(v0+s*u)/(Math.abs(c)<1e-9?1e-9:c);
            double f=(v0+d+s*u)/(Math.abs(c)<1e-9?1e-9:c);
            double near=Math.min(Math.max(a,b),Math.max(e,f));
            double far=Math.max(Math.min(a,b),Math.min(e,f));
            if(far>near)continue;
            double upper=.866*(y+h-y0);
            int first=Math.max(0,(int)Math.round(height*.5+scale*(far*.5-upper)));
            int last=Math.min(height,(int)Math.round(height*.5+scale*(near*.5-.866*(y-y0))));
            int shade=Math.max(a,b)<Math.max(e,f)?170:215;
            int side=0xff000000|((colour>>16)*shade/255<<16)|(((colour>>8)&255)*shade/255<<8)|(colour&255)*shade/255;
            for(int row=first;row<last;row++){
                int i=row*width+col;
                double surface=2*((row+.5-height*.5)/scale+upper);
                double distance=Math.min(near,surface);
                if(depth[i]>distance)continue;
                depth[i]=distance;
                colours[i]=surface<near?0xff000000|colour:side;
            }
        }
    }
}
