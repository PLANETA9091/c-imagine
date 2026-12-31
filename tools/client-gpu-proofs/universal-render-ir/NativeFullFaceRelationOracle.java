package dev.cim.renderir;
import java.nio.file.*;
import java.util.*;
import java.io.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.*;
/** Original source native Shapes ONLY_FIRST pair oracle for every actual
 * captured source face shape, no world mutation and no selected model output. */
public final class NativeFullFaceRelationOracle {
 public static void main(String[] args)throws Exception{
  List<List<VoxelShape>> groups=new ArrayList<>();try(var sc=new Scanner(Path.of(args[0]))){int count=sc.nextInt();for(int k=0;k<count;k++){int n=sc.nextInt();var group=new ArrayList<VoxelShape>();for(int i=0;i<n;i++){int boxes=sc.nextInt();VoxelShape v=Shapes.empty();for(int b=0;b<boxes;b++){double[] x=new double[6];for(int c=0;c<6;c++)x[c]=Double.longBitsToDouble(Long.parseUnsignedLong(sc.next()));v=Shapes.or(v,Shapes.create(new AABB(x[0],x[1],x[2],x[3],x[4],x[5])));}group.add(v);}groups.add(group);}if(sc.hasNext())throw new IllegalArgumentException("tail");}
  int controls=0,ones=0;try(var f=new BufferedOutputStream(Files.newOutputStream(Path.of(args[1])))){for(var g:groups)for(var a:g)for(var b:g){boolean v=Shapes.joinIsNotEmpty(a,b,BooleanOp.ONLY_FIRST);f.write(v?1:0);controls++;if(v)ones++;}}
  System.out.printf("PASS actual original source native Shapes ONLY_FIRST full face relation controls=%d noncovered=%d groups=%d%n",controls,ones,groups.size());
 }
}
