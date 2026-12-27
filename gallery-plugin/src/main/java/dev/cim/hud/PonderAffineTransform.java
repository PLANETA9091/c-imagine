package dev.cim.hud;

import org.joml.Matrix3d;
import org.joml.Matrix4f;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * Independent exact factorization of the orthographic Ponder camera-plane
 * affine. The actual source projection has mutually orthogonal camera rows;
 * its section/model poses preserve that property. Retaining those original
 * axes avoids Minecraft's approximate near-singular generic decomposition.
 * Unsupported shear is explicitly rejected, not silently approximated.
 */
final class PonderAffineTransform {
    private static final double ORTHOGONAL_TOL=2e-5,RECONSTRUCT_TOL=2e-6;
    record Components(Vector3f translation,Quaternionf left,Vector3f scale,Quaternionf right,double residual) {}
    private PonderAffineTransform(){}

    static Components factor(double[] a,Vector3d right,Vector3d up,Vector3d back){
        if(a.length!=16||a[3]!=0||a[7]!=0||a[11]!=0||a[15]!=1)
            throw new IllegalArgumentException("native affine has invalid homogeneous row");
        for(double v:a)if(!Double.isFinite(v))throw new IllegalArgumentException("native affine is nonfinite");
        Vector3d[] basis={new Vector3d(right),new Vector3d(up),new Vector3d(back)};
        for(int i=0;i<3;i++)for(int j=0;j<3;j++)
            if(Math.abs(basis[i].dot(basis[j])-(i==j?1:0))>ORTHOGONAL_TOL)
                throw new IllegalArgumentException("target camera basis is not orthonormal");
        Matrix3d leftMatrix=new Matrix3d().setColumn(0,basis[0]).setColumn(1,basis[1]).setColumn(2,basis[2]);
        if(Math.abs(leftMatrix.determinant()-1)>ORTHOGONAL_TOL)
            throw new IllegalArgumentException("target camera basis is reflected");
        double[][] rows=new double[3][3];double[] s=new double[3];
        for(int i=0;i<3;i++){
            for(int j=0;j<3;j++)rows[i][j]=basis[i].dot(a[j*4],a[j*4+1],a[j*4+2]);
            s[i]=Math.hypot(Math.hypot(rows[i][0],rows[i][1]),rows[i][2]);
            if(!Double.isFinite(s[i])||s[i]<1e-8)throw new IllegalArgumentException("singular native camera scale");
            for(int j=0;j<3;j++)rows[i][j]/=s[i];
        }
        for(int i=0;i<3;i++)for(int j=0;j<3;j++){
            double dot=0;for(int k=0;k<3;k++)dot+=rows[i][k]*rows[j][k];
            if(Math.abs(dot-(i==j?1:0))>ORTHOGONAL_TOL)
                throw new IllegalArgumentException("native source affine has unhandled shear");
        }
        Matrix3d rightMatrix=new Matrix3d().setRow(0,rows[0][0],rows[0][1],rows[0][2])
                .setRow(1,rows[1][0],rows[1][1],rows[1][2])
                .setRow(2,rows[2][0],rows[2][1],rows[2][2]);
        if(Math.abs(rightMatrix.determinant()-1)>ORTHOGONAL_TOL)
            throw new IllegalArgumentException("native source affine is reflected");
        Quaternionf l=new Quaternionf(new Quaterniond().setFromNormalized(leftMatrix)).normalize();
        Quaternionf r=new Quaternionf(new Quaterniond().setFromNormalized(rightMatrix)).normalize();
        Vector3f scale=new Vector3f((float)s[0],(float)s[1],(float)s[2]);
        Vector3f translation=new Vector3f((float)a[12],(float)a[13],(float)a[14]);
        float[] rebuilt=new Matrix4f().translation(translation).rotate(l).scale(scale).rotate(r).get(new float[16]);
        double err=0;for(int i=0;i<16;i++)err=Math.max(err,Math.abs(rebuilt[i]-a[i]));
        if(err>RECONSTRUCT_TOL*Math.max(1,Math.max(s[0],Math.max(s[1],s[2]))))
            throw new IllegalArgumentException("native affine reconstruction residual "+err);
        return new Components(translation,l,scale,r,err);
    }
}
