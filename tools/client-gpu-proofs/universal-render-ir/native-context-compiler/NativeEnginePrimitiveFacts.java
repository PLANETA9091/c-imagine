import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import java.util.*;
/** Extract generic source-native enum and relative-position primitive facts.
 * Ordinary source engine data only; no mod-specific rendering behavior. */
public class NativeEnginePrimitiveFacts {
 public static void main(String[] args){
    var d=new StringJoiner(",","[","]");for(Direction x:Direction.values()){
      String cw;try{cw="\""+x.getClockWise().name()+"\"";}catch(IllegalStateException|IllegalArgumentException ex){cw="null";}
      d.add("{\"name\":\""+x.name()+"\",\"ordinal\":"+x.ordinal()+",\"axis\":\""+x.getAxis().name()+"\",\"axisDirection\":\""+x.getAxisDirection().name()+"\",\"offset\":["+x.getStepX()+","+x.getStepY()+","+x.getStepZ()+"],\"opposite\":\""+x.getOpposite().name()+"\",\"clockwise\":"+cw+"}");
    }
    var a=new StringJoiner(",","[","]");for(Direction.Axis ax:Direction.Axis.values()){
       int n=ax.choose(101,202,303);if(n!=101&&n!=202&&n!=303)throw new IllegalStateException("unknown axis primitive");
       a.add("{\"name\":\""+ax.name()+"\",\"ordinal\":"+ax.ordinal()+",\"chooseIndex\":"+(n/101-1)+",\"horizontal\":"+ax.isHorizontal()+",\"vertical\":"+ax.isVertical()+"}");
    }
    var f=new StringJoiner(",","[","]");for(Direction.Axis ax:Direction.Axis.values())for(Direction.AxisDirection sign:Direction.AxisDirection.values())f.add("{\"axis\":\""+ax.name()+"\",\"axisDirection\":\""+sign.name()+"\",\"direction\":\""+Direction.fromAxisAndDirection(ax,sign).name()+"\"}");
    int checks=0;boolean zeroSame=true;Random rng=new Random(0x5ca1c);for(int i=0;i<4096;i++){BlockPos p=new BlockPos(rng.nextInt(),rng.nextInt(),rng.nextInt());Direction dir=Direction.values()[rng.nextInt(6)];int n=rng.nextInt(7)-3;BlockPos q=p.relative(dir,n);if(q.getX()!=p.getX()+dir.getStepX()*n||q.getY()!=p.getY()+dir.getStepY()*n||q.getZ()!=p.getZ()+dir.getStepZ()*n)throw new IllegalStateException("relative mismatch");if(n==0)zeroSame&=q==p;checks++;}
    System.out.println("{\"schema\":\"cim.source-engine-primitive-facts.v1\",\"direction\":"+d+",\"axis\":"+a+",\"axisSign\":"+f+",\"blockPosRelativeControls\":"+checks+",\"relativeZeroPreservesReference\":"+zeroSame+"}");
 }
}
