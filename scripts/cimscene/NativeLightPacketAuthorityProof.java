package dev.cim.f2v;

import java.lang.reflect.Proxy;
import java.util.*;
import java.util.function.Function;
import java.util.logging.Logger;
import org.bukkit.plugin.Plugin;

/** Actual Paper native packet classes, independent from a live player.
 * The integrated server/vanilla-client outgoing replacement remains a
 * separate acceptance gate. */
public class NativeLightPacketAuthorityProof {
    private static Object invoke(Object o,String n)throws Exception{return o.getClass().getMethod(n).invoke(o);}
    private static NativeLightWire.Layer full(int section,int v){var b=new byte[2048];Arrays.fill(b,(byte)v);return new NativeLightWire.Layer(section,2,b);}
    private static Object packet(int x,int z,List<NativeLightWire.Layer> s,List<NativeLightWire.Layer> b)throws Exception{
        Object d=NativeLightPacketRouter.createData(-5,21,s,b);
        return Class.forName("net.minecraft.network.protocol.game.ClientboundLightUpdatePacket").getConstructor(int.class,int.class,d.getClass()).newInstance(x,z,d);
    }
    @SuppressWarnings("unchecked")
    public static void main(String[] args)throws Exception{
        Logger log=Logger.getLogger("CIM-authority-proof");
        Plugin dummy=(Plugin)Proxy.newProxyInstance(Plugin.class.getClassLoader(),new Class<?>[]{Plugin.class},(p,m,a)->m.getName().equals("getLogger")?log:null);
        var authority=new NativeLightPacketAuthority(dummy);UUID viewer=UUID.randomUUID(),world=UUID.randomUUID(),other=UUID.randomUUID();
        authority.start();int checks=0;
        try{
            var rewrite=(Function<Object[],Object>)System.getProperties().get(NativeLightPacketAuthority.KEY);
            var sourceSky=List.of(full(2,0xff));var sourceBlock=List.of(full(2,0x77),new NativeLightWire.Layer(3,1,new byte[0]));
            Object original=packet(8,9,List.of(full(2,0x11)),List.of(full(2,0x44),full(3,0x44)));
            if(rewrite.apply(new Object[]{viewer,original})!=original)throw new AssertionError("no source must pass through");checks++;
            authority.publish(viewer,world,8,9,10,-5,21,sourceSky,sourceBlock);
            Object replacement=rewrite.apply(new Object[]{viewer,original});
            if(replacement==original||replacement.getClass()!=original.getClass())throw new AssertionError("actual packet replacement expected");checks++;
            Object data=invoke(replacement,"lightData");var sky=(List<byte[]>)invoke(data,"skyUpdates");var block=(List<byte[]>)invoke(data,"blockUpdates");
            if(!Arrays.equals(sky.getFirst(),sourceSky.getFirst().bytes())||!Arrays.equals(block.getFirst(),sourceBlock.getFirst().bytes())||!((BitSet)invoke(data,"emptyBlockYMask")).get(8))throw new AssertionError("native exact bytes and empty mask");checks++;
            if(rewrite.apply(new Object[]{viewer,replacement})!=replacement)throw new AssertionError("identical source pass through");checks++;
            if(rewrite.apply(new Object[]{other,original})!=original)throw new AssertionError("other viewer untouched");checks++;
            Object unknown=packet(8,9,List.of(full(4,0x11)),List.of());if(rewrite.apply(new Object[]{viewer,unknown})!=unknown)throw new AssertionError("unknown source fallback");checks++;
            authority.invalidate(world,8,9);if(rewrite.apply(new Object[]{viewer,original})!=original)throw new AssertionError("dirty revision invalidated");checks++;
            authority.publish(viewer,world,8,9,11,-5,21,sourceSky,sourceBlock);authority.forgetViewer(viewer);if(rewrite.apply(new Object[]{viewer,original})!=original)throw new AssertionError("viewer world disconnection");checks++;
        }finally{authority.stop();}
        if(System.getProperties().containsKey(NativeLightPacketAuthority.KEY))throw new AssertionError("authority seam removed");checks++;
        System.out.println("Actual Paper packet authority proof: "+checks+" checks passed");
    }
}
