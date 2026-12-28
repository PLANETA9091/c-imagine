package dev.cim.f2v;

import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/** Source 1.21.1 destroy() cell centres and TerrainParticle constructor's
 * initial velocity distribution. No dependency on a fixture block or on a
 * particular vanilla carrier state. */
final class NativeDebrisRecipe {
    private NativeDebrisRecipe(){}
    record Sample(double x,double y,double z,double vx,double vy,double vz){}
    /** Source ParticleEngine.crack: union shape bounds, independent random
     * interior point, offset on the actual struck face, original
     * TerrainParticle(0,0,0).setPower(.2). Source scale .6 is not
     * representable by the stock ITEM provider. */
    static Sample hit(double[] b,String face,RandomGenerator random){
        if(b.length!=6)throw new IllegalArgumentException("bad hit bounds");
        for(double v:b)if(!Double.isFinite(v)||Math.abs(v)>64)throw new IllegalArgumentException("bad hit bounds");
        if(b[3]<=b[0]||b[4]<=b[1]||b[5]<=b[2])throw new IllegalArgumentException("degenerate hit bounds");
        double x=b[0]+.1f+random.nextDouble()*(b[3]-b[0]-.2f);
        double y=b[1]+.1f+random.nextDouble()*(b[4]-b[1]-.2f);
        double z=b[2]+.1f+random.nextDouble()*(b[5]-b[2]-.2f);
        switch(face){
            case "DOWN"->y=b[1]-.1f;case "UP"->y=b[4]+.1f;
            case "NORTH"->z=b[2]-.1f;case "SOUTH"->z=b[5]+.1f;
            case "WEST"->x=b[0]-.1f;case "EAST"->x=b[3]+.1f;
            default->throw new IllegalArgumentException("noncardinal hit face");
        }
        double vx=(random.nextDouble()*2-1)*.4f,vy=(random.nextDouble()*2-1)*.4f,vz=(random.nextDouble()*2-1)*.4f;
        double n=Math.sqrt(vx*vx+vy*vy+vz*vz),speed=(random.nextDouble()+random.nextDouble()+1)*.15f*.4f*.2f;
        if(n==0)throw new IllegalArgumentException("zero random velocity");
        return new Sample(x,y,z,vx/n*speed,vy/n*speed+.1f,vz/n*speed);
    }
    static List<Sample> samples(List<double[]> boxes,RandomGenerator random){
        var result=new ArrayList<Sample>();
        for(double[] b:boxes){
            if(b.length!=6)throw new IllegalArgumentException("bad shape box");
            for(double v:b)if(!Double.isFinite(v)||Math.abs(v)>64)throw new IllegalArgumentException("bad shape coordinate");
            double w=Math.min(1,b[3]-b[0]),h=Math.min(1,b[4]-b[1]),d=Math.min(1,b[5]-b[2]);
            if(w<=0||h<=0||d<=0)throw new IllegalArgumentException("degenerate box");
            int nx=Math.max(2,(int)Math.ceil(w/.25)),ny=Math.max(2,(int)Math.ceil(h/.25)),nz=Math.max(2,(int)Math.ceil(d/.25));
            if(result.size()+nx*ny*nz>4096)throw new IllegalArgumentException("debris budget exceeded");
            for(int i=0;i<nx;i++)for(int j=0;j<ny;j++)for(int k=0;k<nz;k++){
                double fx=(i+.5)/nx,fy=(j+.5)/ny,fz=(k+.5)/nz;
                double vx=fx-.5+(random.nextDouble()*2-1)*.4f,vy=fy-.5+(random.nextDouble()*2-1)*.4f,vz=fz-.5+(random.nextDouble()*2-1)*.4f;
                double n=Math.sqrt(vx*vx+vy*vy+vz*vz),speed=(random.nextDouble()+random.nextDouble()+1)*.15f*.4f;
                // The exact zero-vector edge is measure zero; refuse it rather than send NaN.
                if(n==0)throw new IllegalArgumentException("zero random velocity");
                result.add(new Sample(b[0]+fx*w,b[1]+fy*h,b[2]+fz*d,vx/n*speed,vy/n*speed+.1f,vz/n*speed));
            }
        }
        return List.copyOf(result);
    }
}
