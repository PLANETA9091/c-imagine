package dev.cim.f2v;

/** Create 6.0.10 rotation indicator + 1.21.1 SimpleAnimatedParticle math.
 * Runtime starts from a real event, not recorded positions. Clock and random
 * lifetime/size are independently sampled on the target, not phase-locked.
 */
final class NativeRotationParticle {
    private static final float[] SIN=new float[65536];
    static {for(int i=0;i<SIN.length;i++)SIN[i]=(float)Math.sin(i*Math.PI*2/65536);}
    record Pose(double x,double y,double z,float radius,float r,float g,float b,float alpha,int sprite,int age) {}
    final double ox,oy,oz; final float speed,target,size,fr,fg,fb;
    final int lifetime; final String axis;
    private float radius,r,g,b,alpha=1;
    private int age;
    NativeRotationParticle(double x,double y,double z,float speed,float radius,float target,int color,int life,float size,String axis) {
        this.ox=x;this.oy=y;this.oz=z;this.speed=speed;this.radius=radius;this.target=target;
        lifetime=life;this.size=size;this.axis=axis;
        if(life<=0||!java.util.Set.of("x","y","z").contains(axis))throw new IllegalArgumentException("native particle state");
        int cr=color>>16&255,cg=color>>8&255,cb=color&255;
        fr=cr/255f;fg=cg/255f;fb=cb/255f;r=((cr+255)/2)/255f;g=((cg+255)/2)/255f;b=((cb+255)/2)/255f;
    }
    private Pose position(int clock,float motionRadius) {
        float angle=(clock*speed)%360-speed/2*age*age/lifetime;
        if(speed<0&&axis.equals("y"))angle+=180;
        float rad=(float)(angle/180.0*Math.PI);
        float sin=angle==0?0:SIN[(int)(rad*10430.378f)&65535];
        float cos=angle==0?1:SIN[(int)(rad*10430.378f+16384)&65535];
        double d=motionRadius;
        double x=ox,y=oy,z=oz;
        switch(axis){case "x"-> {y+=d*cos;z+=d*sin;}case "y"->{x+=d*cos;z-=d*sin;}case "z"->{x-=d*sin;y+=d*cos;}}
        return new Pose(x,y,z,radius,r,g,b,alpha,7-age*7/lifetime,age);
    }
    Pose start(int clock){return position(clock,radius);}
    Pose step(int clock){
        if(age>=lifetime)return null;
        age++;
        float before=radius;
        radius+=(target-radius)*.1f;
        if(age>lifetime/2){alpha=1-(age-lifetime/2)/(float)lifetime;r+=(fr-r)*.2f;g+=(fg-g)*.2f;b+=(fb-b)*.2f;}
        return position(clock,before);
    }
}
