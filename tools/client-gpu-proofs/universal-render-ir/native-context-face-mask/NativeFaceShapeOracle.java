import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.*;
import java.util.*;
import java.nio.file.*;
/** Native original source JVM shape geometry-only oracle, no world or mod
 * renderer. Input only original source shape census boxes, not expected
 * client pair outputs. */
public class NativeFaceShapeOracle {
 static VoxelShape read(Scanner sc,int n){
    VoxelShape shape=Shapes.empty();for(int i=0;i<n;i++){double[] b=new double[6];for(int j=0;j<6;j++)b[j]=Double.longBitsToDouble(Long.parseUnsignedLong(sc.next()));shape=Shapes.or(shape,Shapes.create(new AABB(b[0],b[1],b[2],b[3],b[4],b[5])));}return shape;
 }
 public static void main(String[] args)throws Exception{
    var base=new TreeMap<Integer,VoxelShape>();var faces=new TreeMap<Integer,VoxelShape[]>();
    try(var sc=new Scanner(Path.of(args[0]))){while(sc.hasNext()){
      String type=sc.next();int s=sc.nextInt();if(type.equals("B"))base.put(s,read(sc,sc.nextInt()));else if(type.equals("F")){int f=sc.nextInt();faces.computeIfAbsent(s,k->new VoxelShape[6])[f]=read(sc,sc.nextInt());}else throw new IllegalStateException("unknown input");
    }}
    int exact=0;for(int s:base.keySet())for(Direction d:Direction.values()){
       VoxelShape actual=Shapes.getFaceShape(base.get(s),d),expected=faces.get(s)[d.ordinal()];
       if(Shapes.joinIsNotEmpty(actual,expected,BooleanOp.NOT_SAME))throw new IllegalStateException("source native face projection differs "+s+"/"+d);
       exact++;
    }
    System.out.println("# original source native face projections exact "+exact);
    for(int a:base.keySet())for(int b:base.keySet())for(Direction d:Direction.values()){
        boolean v=Shapes.joinIsNotEmpty(faces.get(a)[d.ordinal()],faces.get(b)[d.getOpposite().ordinal()],BooleanOp.ONLY_FIRST);System.out.println(a+" "+b+" "+d.ordinal()+" "+(v?1:0));
    }
 }
}
