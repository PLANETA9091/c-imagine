package dev.cim.hud;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/** Native Ponder GUI-space affine transform, including original depth.
 * No assumed camera angle or distance. Its target orthographic depth mapping
 * must be independently calibrated; preserve native GUI Z until that test.
 */
public final class PonderProjection {
    public record Point(double x,double y,double nativeZ){}
    public record ClipXY(double x,double y,double nativeZ){}
    private final double[] columnMajor;
    private final int width,height;
    private PonderProjection(double[] matrix,int width,int height){
        if(matrix.length!=16||width<1||height<1)throw new IllegalArgumentException("projection shape");
        columnMajor=matrix.clone();this.width=width;this.height=height;
        for(double v:matrix)if(!Double.isFinite(v))throw new IllegalArgumentException("nonfinite native matrix");
        if(Math.abs(matrix[3])>1e-6||Math.abs(matrix[7])>1e-6||Math.abs(matrix[11])>1e-6||Math.abs(matrix[15]-1)>1e-6)
            throw new IllegalArgumentException("not native affine GUI transform");
    }
    public int width(){return width;}
    public int height(){return height;}
    public Point project(double x,double y,double z){
        double[] a=columnMajor;
        return new Point(a[0]*x+a[4]*y+a[8]*z+a[12],
                         a[1]*x+a[5]*y+a[9]*z+a[13],
                         a[2]*x+a[6]*y+a[10]*z+a[14]);
    }
    /** Apply the actual native section matrix to original block-space geometry,
     * then the actual native scene matrix. Depth is retained for comparison. */
    public Point projectSection(java.util.List<Double> section,double x,double y,double z){
        if(section.size()!=16)throw new IllegalArgumentException("missing native section matrix");
        if(Math.abs(section.get(3))>1e-6||Math.abs(section.get(7))>1e-6||Math.abs(section.get(11))>1e-6||Math.abs(section.get(15)-1)>1e-6)
            throw new IllegalArgumentException("not native affine section");
        return project(section.get(0)*x+section.get(4)*y+section.get(8)*z+section.get(12),
                       section.get(1)*x+section.get(5)*y+section.get(9)*z+section.get(13),
                       section.get(2)*x+section.get(6)*y+section.get(10)*z+section.get(14));
    }
    public ClipXY clipXY(double x,double y,double z){
        Point p=project(x,y,z);
        return new ClipXY(2*p.x/width-1,1-2*p.y/height,p.nativeZ);
    }
    /** Requires both native matrix and separately observed source projections.
     * Rejects mismatched/corrupt matrices rather than guessing perspective. */
    public static PonderProjection from(JsonObject frame){
        JsonArray m=frame.getAsJsonArray("nativeGuiTransform");if(m==null||m.size()!=16)throw new IllegalArgumentException("missing native matrix");
        double[] a=new double[16];for(int i=0;i<16;i++)a[i]=m.get(i).getAsDouble();
        PonderProjection p=new PonderProjection(a,frame.get("guiWidth").getAsInt(),frame.get("guiHeight").getAsInt());
        JsonArray basis=frame.getAsJsonArray("nativeProjectionBasis");
        if(basis==null||basis.size()!=4)throw new IllegalArgumentException("missing independently projected source basis");
        double[][] points={{0,0,0},{1,0,0},{0,1,0},{0,0,1}};
        for(int i=0;i<4;i++){
            double[] v=points[i];Point q=p.project(v[0],v[1],v[2]);var n=basis.get(i).getAsJsonArray();
            if(Math.abs(q.x-n.get(0).getAsDouble())>1e-3||Math.abs(q.y-n.get(1).getAsDouble())>1e-3)
                throw new IllegalArgumentException("native basis disagrees with matrix at index "+i);
        }
        return p;
    }
}
