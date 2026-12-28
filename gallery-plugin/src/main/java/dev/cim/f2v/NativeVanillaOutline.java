package dev.cim.f2v;

import java.lang.reflect.*;
import java.util.*;
import java.util.function.Predicate;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** Read the running vanilla Paper VoxelShape using the actual player context.
 * No table of hand-authored block shapes; supports native state variants. */
final class NativeVanillaOutline {
    record Hit(Block block,double distance2,List<NativeSelectionOutline.Edge> edges){}
    final Class<?> entity,context,blockGetter,blockPos,consumer,vec,clip,hitType;
    final Method contextOf,getShape,forEdges,clipMethod,getPos,getType,getLocation;
    final Constructor<?> blockPosCtor,vecCtor,clipCtor;
    final Object outline,none;
    NativeVanillaOutline() throws ReflectiveOperationException{
        entity=Class.forName("net.minecraft.world.entity.Entity");
        context=Class.forName("net.minecraft.world.phys.shapes.CollisionContext");
        blockGetter=Class.forName("net.minecraft.world.level.BlockGetter");
        blockPos=Class.forName("net.minecraft.core.BlockPos");
        consumer=Class.forName("net.minecraft.world.phys.shapes.Shapes$DoubleLineConsumer");
        vec=Class.forName("net.minecraft.world.phys.Vec3");
        clip=Class.forName("net.minecraft.world.level.ClipContext");
        hitType=Class.forName("net.minecraft.world.phys.BlockHitResult");
        Class<?> clipBlock=Class.forName("net.minecraft.world.level.ClipContext$Block"),
                clipFluid=Class.forName("net.minecraft.world.level.ClipContext$Fluid");
        outline=clipBlock.getField("OUTLINE").get(null);none=clipFluid.getField("NONE").get(null);
        blockPosCtor=blockPos.getConstructor(int.class,int.class,int.class);
        vecCtor=vec.getConstructor(double.class,double.class,double.class);
        clipCtor=clip.getConstructor(vec,vec,clipBlock,clipFluid,entity);
        clipMethod=blockGetter.getMethod("clip",clip,Predicate.class);
        getPos=hitType.getMethod("getBlockPos");getType=hitType.getMethod("getType");
        getLocation=hitType.getMethod("getLocation");
        contextOf=context.getMethod("of",entity);
        getShape=Class.forName("net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase")
                .getMethod("getShape",blockGetter,blockPos,context);
        forEdges=Class.forName("net.minecraft.world.phys.shapes.VoxelShape").getMethod("forAllEdges",consumer);
    }
    private Object v(Vector v)throws ReflectiveOperationException{return vecCtor.newInstance(v.getX(),v.getY(),v.getZ());}
    Hit select(Player p,double reach,Predicate<Block> filter)throws ReflectiveOperationException{
        Object player=p.getClass().getMethod("getHandle").invoke(p);
        Object level=p.getWorld().getClass().getMethod("getHandle").invoke(p.getWorld());
        var eye=p.getEyeLocation();Vector a=eye.toVector();
        Object ray=clipCtor.newInstance(v(a),v(a.clone().add(eye.getDirection().multiply(reach))),outline,none,player);
        Object hit=clipMethod.invoke(level,ray,filter);
        if(!"BLOCK".equals(getType.invoke(hit).toString()))return null;
        Object pos=getPos.invoke(hit);int x=(int)blockPos.getMethod("getX").invoke(pos),y=(int)blockPos.getMethod("getY").invoke(pos),z=(int)blockPos.getMethod("getZ").invoke(pos);
        if(!p.getWorld().isChunkLoaded(x>>4,z>>4))return null;
        Block b=p.getWorld().getBlockAt(x,y,z);
        if(!filter.test(b))return null;
        var data=b.getBlockData();
        Object state=data.getClass().getMethod("getState").invoke(data);
        Object shape=getShape.invoke(state,level,blockPosCtor.newInstance(x,y,z),contextOf.invoke(null,player));
        List<NativeSelectionOutline.Edge> edges=new ArrayList<>();
        Object callback=Proxy.newProxyInstance(consumer.getClassLoader(),new Class<?>[]{consumer},(obj,method,args)->{
            if(method.getName().equals("consume")&&args.length==6){
                edges.add(new NativeSelectionOutline.Edge((double)args[0],(double)args[1],(double)args[2],(double)args[3],(double)args[4],(double)args[5]));
            }return null;
        });
        forEdges.invoke(shape,callback);
        Object loc=getLocation.invoke(hit);
        Vector point=new Vector(vec.getField("x").getDouble(loc),vec.getField("y").getDouble(loc),vec.getField("z").getDouble(loc));
        return new Hit(b,point.distanceSquared(a),List.copyOf(edges));
    }
}
