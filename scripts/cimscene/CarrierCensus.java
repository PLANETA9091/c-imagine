import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.phys.shapes.CollisionContext;
public class CarrierCensus {
 public static void main(String[] args) {
 SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
 int checked=0,eligible=0,silent=0,gaps=0;
 var world=EmptyBlockGetter.INSTANCE;var pos=BlockPos.ZERO;
 for(var block:BuiltInRegistries.BLOCK)for(var state:block.getStateDefinition().getPossibleStates()){
 checked++; try {
 if(state.isAir()||!state.getFluidState().isEmpty()||!state.getCollisionShape(world,pos).isEmpty()||state.getShape(world,pos,CollisionContext.empty()).isEmpty())continue;
 eligible++;var sound=state.getSoundType();
 if(sound==SoundType.EMPTY||sound.getVolume()==0){silent++;System.out.println("SILENT "+state+" strength="+state.getDestroySpeed(world,pos)+" shapes="+state.getShape(world,pos).toAabbs());}
 }catch(RuntimeException e){gaps++;}
 }
 System.out.println("CENSUS states="+checked+" nonfluid_noncolliding_targetable="+eligible+" silent="+silent+" context_gaps="+gaps);
 }
}
