package dev.cim.hud;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import org.joml.Matrix3d;
import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** Numerical proof against actual target receipts plus arbitrary view bases. */
public final class PonderAffineProof {
    private PonderAffineProof(){}
    static Quaterniond rotation(Random random){
        return new Quaterniond().rotationXYZ(random.nextDouble()*6.28,random.nextDouble()*6.28,random.nextDouble()*6.28);
    }
    public static void main(String[] args)throws Exception{
        int actual=0;double worstActual=0,worstLegacy=0;
        if(args.length>0){
            for(String line:Files.readAllLines(Path.of(args[0]))){
                if(!line.contains("actual transform receipt")||!line.contains(" expected=["))continue;
                String[] fields=line.substring(line.indexOf(" expected=[")+11,line.indexOf("] actual=[")).split(", ");
                double[] raw=new double[fields.length];for(int i=0;i<raw.length;i++)raw[i]=Double.parseDouble(fields[i]);
                var result=PonderAffineTransform.factor(raw,new Vector3d(-1,0,0),new Vector3d(0,1,0),new Vector3d(0,0,-1));
                worstActual=Math.max(worstActual,result.residual());
                String error=line.substring(line.indexOf("matrix_error=")+13,line.indexOf(" expected=["));
                worstLegacy=Math.max(worstLegacy,Double.parseDouble(error));actual++;
            }
            if(actual==0)throw new AssertionError("no actual server transform receipts");
        }
        Random random=new Random(0xC1A5E);
        double worst=0;
        for(int i=0;i<100_000;i++){
            Quaterniond camera=rotation(random),pose=rotation(random);
            var b=new Matrix3d().rotation(camera);
            Vector3d right=b.getColumn(0,new Vector3d()),up=b.getColumn(1,new Vector3d()),back=b.getColumn(2,new Vector3d());
            // Orthographic XY scale and intentionally very thin source depth,
            // across arbitrary source section poses and camera orientations.
            double xy=.15+random.nextDouble()*1.7,depth=.00002+random.nextDouble()*.035;
            double[] a=new Matrix4d().translation(random.nextDouble()*2-1,random.nextDouble()*2-1,4)
                    .rotate(camera).scale(xy,xy,depth).rotate(pose).get(new double[16]);
            var c=PonderAffineTransform.factor(a,right,up,back);
            worst=Math.max(worst,c.residual());
        }
        double[] shear=new Matrix4d().get(new double[16]);shear[4]=.07;
        try{
            PonderAffineTransform.factor(shear,new Vector3d(1,0,0),new Vector3d(0,1,0),new Vector3d(0,0,1));
            throw new AssertionError("unsupported shear accepted");
        }catch(IllegalArgumentException expected){}
        System.out.printf("actual receipts=%d legacy max error=%.9g exact max error=%.9g; 100000 arbitrary camera/pose matrices max error=%.9g; shear refused%n",
                actual,worstLegacy,worstActual,worst);
    }
}
