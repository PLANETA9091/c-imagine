package dev.cim.f2v;

import com.google.gson.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.plugin.java.JavaPlugin;
import java.nio.file.*;
import java.util.*;

/** Private headless stock Paper fixture only. Tests actual native entity
 * bounding boxes for original source local axis-aligned shaft/depot shapes.
 * Never claims rotated source scene collision; never install on owner world. */
public final class NativeSourceCollisionHostWitness extends JavaPlugin {
    @Override public void onEnable(){
        if(!Boolean.getBoolean("cim.nativeCollisionPrivateFixture")||getServer().getPort()!=25581
              ||!Files.isRegularFile(Path.of(".cim-private-animation-wire-qa"))){
            throw new IllegalStateException("Private native collision fixture marker/port required");
        }
        getServer().getScheduler().runTask(this,()->{
            try{runWitness();getLogger().info("CIM_NATIVE_COLLISION_WITNESS_PASS");}
            catch(Throwable failure){getLogger().log(java.util.logging.Level.SEVERE,"CIM_NATIVE_COLLISION_WITNESS_FAIL",failure);}
        });
    }
    private void runWitness()throws Exception{
        World world=getServer().getWorlds().getFirst();world.getChunkAt(0,0).load();
        var partial=new LinkedHashMap<String,NativeSourceCollisionPlan.Plan>();NativeSourceCollisionPlan.Plan empty=null;
        Path source=Path.of(Objects.requireNonNull(System.getProperty("cim.nativeCollisionSourceReceipt")));
        for(String line:Files.readAllLines(source)){
            JsonObject row=JsonParser.parseString(line).getAsJsonObject();
            String event=row.get("event").getAsString();
            if("native-block-commit".equals(event)&&empty==null&&row.get("finalSourceStateReadbackExact").getAsBoolean()){
                var shape=row.getAsJsonObject("collisionContextless");
                if(shape.get("known").getAsBoolean()&&shape.getAsJsonArray("boxesLocalF64").isEmpty())
                    empty=NativeSourceCollisionPlan.prepare(change(row.get("state").getAsString(),row.get("rawStateId").getAsInt(),shape.getAsJsonArray("boxesLocalF64")));
            }
            if("scene-raw-cells".equals(event)){
                for(var el:row.getAsJsonArray("cells")){
                    var cell=el.getAsJsonObject();String state=cell.get("state").getAsString();
                    if(!state.startsWith("create:shaft[")&&!state.startsWith("create:depot["))continue;
                    var plan=NativeSourceCollisionPlan.prepare(change(state,cell.get("rawStateId").getAsInt(),cell.getAsJsonArray("collisionContextlessLocalF64")));
                    if(plan.mode()!=NativeSourceCollisionPlan.Mode.SHULKER_PROXIES)throw new AssertionError("Original source fixture partial shape");
                    partial.putIfAbsent(state,plan);
                }
            }
        }
        if(partial.size()!=2||empty==null||empty.mode()!=NativeSourceCollisionPlan.Mode.EMPTY)throw new AssertionError("Original source shape evidence incomplete");
        var target=new LinkedHashMap<Block,NativeSourceCollisionPlan.Plan>();int index=0;
        for(var e:partial.entrySet()){Block at=world.getBlockAt(3+index*3,120,3);at.setType(Material.BARRIER,false);target.put(at,e.getValue());index++;}
        try{
            CarrierCollision.applyNativeBatch(target);
            int total=0;for(var e:target.entrySet()){
                Block at=e.getKey();var plan=e.getValue();total+=plan.cubes().size();
                if(at.getType()!=Material.LIGHT||((org.bukkit.block.data.type.Light)at.getBlockData()).getLevel()!=0
                    ||CarrierCollision.proxyCount(at)!=plan.cubes().size()||!CarrierCollision.stored(at).equals(plan.boxes()))
                    throw new AssertionError("Original native local shape or holder readback mismatch");
            }
            // Controlled invalid native shape tests refusal without retiring original good proxies.
            var control=new NativeBehaviorWorldCommit.Change(new NativeBehaviorWorldCommit.Position("minecraft:overworld",0,0,0),0,0,"control","control",NativeRawTileEncoder.Cell.unknown(),true,
                List.of(new NativeBehaviorWorldCommit.Box(0,0,0,.01,1,1)),"unknown",null);
            boolean rejected=false;try{NativeSourceCollisionPlan.prepare(control);}catch(IllegalArgumentException refused){rejected=true;}
            if(!rejected)throw new AssertionError("Unrepresentable thin source shape accepted");
            for(var e:target.entrySet())if(CarrierCollision.proxyCount(e.getKey())!=e.getValue().cubes().size())throw new AssertionError("Native source collision lost after refused plan");
            var knownEmpty=new LinkedHashMap<Block,NativeSourceCollisionPlan.Plan>();for(Block at:target.keySet())knownEmpty.put(at,empty);
            CarrierCollision.applyNativeBatch(knownEmpty);
            for(Block at:target.keySet())if(CarrierCollision.proxyCount(at)!=0||at.getType()!=Material.LIGHT)throw new AssertionError("Known empty original shape retains stale collision");
            getLogger().info("actual original local source shapes="+partial.keySet()+"; actual stock native Shulker boxes verified="+total+"; exact source binary64 PDC boxes; refused thin control retained original proxies; known empty cleanup exact");
        }finally{for(Block at:target.keySet()){CarrierCollision.remove(at);at.setType(Material.AIR,false);}}
    }
    private static NativeBehaviorWorldCommit.Change change(String state,int id,JsonArray raw){
        var boxes=new ArrayList<NativeBehaviorWorldCommit.Box>();for(var val:raw){
            var b=val.getAsJsonArray();double[] v=new double[6];for(int i=0;i<6;i++)v[i]=Double.longBitsToDouble(Long.parseUnsignedLong(b.get(i).getAsString(),16));
            boxes.add(new NativeBehaviorWorldCommit.Box(v[0],v[1],v[2],v[3],v[4],v[5]));
        }
        return new NativeBehaviorWorldCommit.Change(new NativeBehaviorWorldCommit.Position("minecraft:overworld",0,0,0),id,id,state,state,NativeRawTileEncoder.Cell.unknown(),true,boxes,"unknown",null);
    }
}
