package dev.cim.hud;

/** Recovers the old ScreenHud's virtual pointer (yaw/pitch deltas, no stock
 * cursor). Shared by every translated screen, independent of mod or widget. */
public final class ScreenPointer {
    public static final double SENSITIVITY=6.0;
    private final int halfW,halfH;
    private double x,y;
    private float yaw,pitch;
    public ScreenPointer(int halfW,int halfH,float yaw,float pitch){
        if(halfW<1||halfH<1)throw new IllegalArgumentException("pointer bounds");
        this.halfW=halfW;this.halfH=halfH;this.yaw=yaw;this.pitch=pitch;
    }
    public void rebase(float yaw,float pitch){this.yaw=yaw;this.pitch=pitch;}
    public void moveTo(double x,double y){this.x=clamp(x,halfW);this.y=clamp(y,halfH);}
    public void look(float newYaw,float newPitch){
        x=clamp(x+wrap(newYaw-yaw)*SENSITIVITY,halfW);
        y=clamp(y+(newPitch-pitch)*SENSITIVITY,halfH);
        yaw=newYaw;pitch=newPitch;
    }
    public int x(){return (int)Math.round(x);}
    public float rawX(){return (float)x;}
    public float rawY(){return (float)y;}
    public int y(){return (int)Math.round(y);}
    private static float wrap(float degrees){float d=degrees%360f;return d>=180?d-360:d< -180?d+360:d;}
    private static double clamp(double value,int half){return Math.max(-half,Math.min(half,value));}
    public static void main(String[] args){
        var pointer=new ScreenPointer(210,118,179,0);
        pointer.look(-179,2);
        if(pointer.x()!=12||pointer.y()!=12)throw new AssertionError("wrapped pointer delta");
        pointer.look(-100,90);
        if(pointer.x()!=210||pointer.y()!=118)throw new AssertionError("pointer bounds");
        pointer.rebase(42,-30);pointer.look(42,-30);
        if(pointer.x()!=210||pointer.y()!=118)throw new AssertionError("camera rebase changed pointer");
        pointer.moveTo(20,-12);
        if(pointer.x()!=20||pointer.y()!=-12)throw new AssertionError("pointer set");
        System.out.println("ScreenPointer: ALL OK");
    }
}
