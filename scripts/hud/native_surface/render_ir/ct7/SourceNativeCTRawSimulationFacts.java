import java.util.*;import java.lang.reflect.*;import java.security.*;
import net.minecraft.core.BlockPos;import net.minecraft.core.Direction;import net.minecraft.world.level.BlockGetter;import net.minecraft.world.level.block.Block;import net.minecraft.world.level.block.entity.BlockEntity;import net.minecraft.world.level.block.state.BlockState;
/** Read authoritative raw simulation fields on the source world thread only.
 * No rendering, original source CT methods, selected connection, sprite,
 * geometry, image, chunk load or world mutation. Caller supplies cell-known
 * admission and source registry generation. */
public final class SourceNativeCTRawSimulationFacts {
 static final String PREFIX="com.simibubi.create.content.";
 static final String CRAFTER=PREFIX+"kinetics.crafter.MechanicalCrafterBlockEntity";
 static final String VAULT=PREFIX+"logistics.vault.ItemVaultBlockEntity";
 static final String TUNNEL=PREFIX+"logistics.tunnel.BrassTunnelBlockEntity";
 static final String INPUT=PREFIX+"kinetics.crafter.ConnectedInputHandler$ConnectedInput";
 private final Map<String,String> expectedClassSHA256;
 public SourceNativeCTRawSimulationFacts(Map<String,String> exactSourceClassHashes){expectedClassSHA256=Map.copyOf(exactSourceClassHashes);}
 private void verify(Class<?> c)throws Exception {
  String wanted=expectedClassSHA256.get(c.getName());if(wanted==null)throw new IllegalStateException("unknown original source class generation "+c.getName());
  try(var in=c.getResourceAsStream("/"+c.getName().replace('.','/')+".class")){
   if(in==null)throw new IllegalStateException("source class resource absent");String actual=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(in.readAllBytes()));if(!actual.equals(wanted))throw new IllegalStateException("source class digest changed");
  }
 }
 private Object field(Object o,String name)throws Exception {
  for(Class<?> c=o.getClass();c!=null;c=c.getSuperclass()){
   try{Field f=c.getDeclaredField(name);verify(c);if(!f.trySetAccessible())throw new IllegalStateException("source raw field inaccessible");return f.get(o);}catch(NoSuchFieldException e){}
  }throw new IllegalStateException("unknown source raw field "+name);
 }
 private static List<Integer> pos(BlockPos p){return List.of(p.getX(),p.getY(),p.getZ());}
 public Map<String,Object> capture(BlockGetter source,BlockPos position,boolean sourceCellKnown){
  var row=new LinkedHashMap<String,Object>();row.put("sourcePosition",pos(position));row.put("sourceRawCellKnown",sourceCellKnown);row.put("sourceRawSimulationFieldsKnown",false);if(!sourceCellKnown)return row;
  try {
   BlockState state=source.getBlockState(position);row.put("sourceRawNativeStatePlusOne",Block.getId(state)+1);BlockEntity be=source.getBlockEntity(position);row.put("sourceRawBlockEntityPresent",be!=null);
   if(be==null){row.put("sourceRawSimulationFieldsKnown",true);return row;}
   String kind=be.getClass().getName();row.put("sourceRawBlockEntityClass",kind);verify(be.getClass());
   switch(kind){
    case CRAFTER -> {
     Object in=field(be,"input");row.put("sourceCrafterInputPresent",in!=null);if(in!=null){if(!in.getClass().getName().equals(INPUT))throw new IllegalStateException("unknown input class");verify(in.getClass());Object v=field(in,"data");if(!(v instanceof List<?> list))throw new IllegalStateException("unknown input collection");row.put("sourceCrafterInputEmpty",list.isEmpty());if(!list.isEmpty()){if(!(list.get(0)instanceof BlockPos xyz))throw new IllegalStateException("unknown source relative input coordinate");row.put("sourceCrafterFirstInputRelative",pos(xyz));}}
    }
    case VAULT -> {
     Object controller=field(be,"controller");if(controller!=null&&!(controller instanceof BlockPos))throw new IllegalStateException("unknown source controller coordinate");row.put("sourceVaultRawControllerPresent",controller!=null);if(controller instanceof BlockPos xyz)row.put("sourceVaultRawController",pos(xyz));
    }
    case TUNNEL -> {
     Object left=field(be,"connectedLeft"),right=field(be,"connectedRight"),flaps=field(be,"flaps");if(!(left instanceof Boolean)||!(right instanceof Boolean)||!(flaps instanceof Map<?,?> m))throw new IllegalStateException("unknown source tunnel raw fields");int mask=0;for(Object k:m.keySet()){if(!(k instanceof Direction d))throw new IllegalStateException("unknown source flap direction");mask|=1<<d.ordinal();}row.put("sourceTunnelConnectedLeft",left);row.put("sourceTunnelConnectedRight",right);row.put("sourceTunnelRawFlapDirectionMask",mask);
    }
    default -> {row.put("sourceRawSimulationFieldRefusal","unbound original source block entity");return row;}
   }
   row.put("sourceRawSimulationFieldsKnown",true);return row;
  }catch(Exception e){row.put("sourceRawSimulationFieldRefusal",e.getClass().getSimpleName());return row;}
 }
}
