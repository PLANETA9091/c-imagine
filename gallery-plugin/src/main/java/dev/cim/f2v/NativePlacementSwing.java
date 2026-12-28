package dev.cim.f2v;

import org.bukkit.Material;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.logging.Logger;

/**
 * Opt-in recovery for the narrow native 1.21.1 default BlockItem placement
 * contract (sidedSuccess) when an inert 26.3 paper carrier cannot predict
 * a use animation. No attack-animation fallback or synthetic input packet.
 */
final class NativePlacementSwing {
    record Receipt(String route,String result,boolean sourceSwing,String inheritedBlock) {}
    static Receipt parse(String line){
        String[] f=line.split("\\t",-1);
        if(f.length!=5||!f[0].equals("use-result")
                ||!Set.of("block-empty","block-item","item-on","item-air","none").contains(f[1])
                ||!Set.of("SUCCESS","SUCCESS_NO_ITEM_USED","CONSUME","CONSUME_PARTIAL","PASS","FAIL").contains(f[2])
                ||!Set.of("true","false").contains(f[3])
                ||!f[4].matches("-|[a-z0-9_.-]+:[a-z0-9_./-]+"))return null;
        return new Receipt(f[1],f[2],Boolean.parseBoolean(f[3]),f[4]);
    }
    static boolean eligible(Receipt r,Set<String> committedIds,boolean committed,
                            boolean blockActed,boolean menuOpen,boolean paper,boolean emptyOffhand,
                            boolean inertTarget){
        return r!=null&&committed&&!blockActed&&!menuOpen&&paper&&emptyOffhand&&inertTarget
                &&r.route.equals("item-on")&&r.result.equals("CONSUME")&&!r.sourceSwing
                &&!r.inheritedBlock.equals("-")&&committedIds.contains(r.inheritedBlock);
    }

    private static Method owner(Class<?> type,String name,Class<?>... args)throws ReflectiveOperationException{
        for(Class<?> c=type;c!=null;c=c.getSuperclass()){
            try{return c.getDeclaredMethod(name,args);}catch(NoSuchMethodException absent){/* inherited */}
        }
        throw new NoSuchMethodException(name);
    }

    private static boolean inertBlock(org.bukkit.block.data.BlockData data)throws ReflectiveOperationException{
        Object state=data.getClass().getMethod("getState").invoke(data);
        Object block=state.getClass().getMethod("getBlock").invoke(state);
        Class<?> clazz=block.getClass(),behaviour=Class.forName("net.minecraft.world.level.block.state.BlockBehaviour");
        Class<?> st=Class.forName("net.minecraft.world.level.block.state.BlockState"),
                level=Class.forName("net.minecraft.world.level.Level"),
                pos=Class.forName("net.minecraft.core.BlockPos"),
                player=Class.forName("net.minecraft.world.entity.player.Player"),
                hit=Class.forName("net.minecraft.world.phys.BlockHitResult"),
                stack=Class.forName("net.minecraft.world.item.ItemStack"),
                hand=Class.forName("net.minecraft.world.InteractionHand");
        return owner(clazz,"useItemOn",stack,st,level,pos,player,hand,hit).getDeclaringClass()==behaviour
                &&owner(clazz,"useWithoutItem",st,level,pos,player,hit).getDeclaringClass()==behaviour;
    }
    static void recover(Player player,BlockData clicked,ItemStack held,LiveBridge.UseOn outcome,
                        boolean committed,Logger logger){
        if(!Boolean.getBoolean("cim.f2v.nativePlacementSwing"))return;
        Receipt r=outcome.useResult();
        Set<String> ids=outcome.placements().stream().map(LiveBridge.Placement::id)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        // Pre-screen cheap conditions before reflection. Offhand may predict
        // a different successful use, so never recover with an occupied offhand.
        if(!eligible(r,ids,committed,outcome.blockActed(),outcome.state().open(),
                held.getType()==Material.PAPER,player.getInventory().getItemInOffHand().getType().isAir(),true))return;
        try{
            // The persistent LIGHT's empty-hand callback consumes input,
            // while its per-view sculk representation may not. Without the
            // exact client-side target receipt, don't assume either.
            if(!inertBlock(clicked))return;
            Class<?> craftStack=Class.forName("org.bukkit.craftbukkit.inventory.CraftItemStack");
            Object nms=craftStack.getMethod("asNMSCopy",ItemStack.class).invoke(null,held);
            Object host=nms.getClass().getMethod("getItem").invoke(nms);
            Class<?> item=Class.forName("net.minecraft.world.item.Item"),
                    ctx=Class.forName("net.minecraft.world.item.context.UseOnContext"),
                    level=Class.forName("net.minecraft.world.level.Level"),
                    nativePlayer=Class.forName("net.minecraft.world.entity.player.Player"),
                    hand=Class.forName("net.minecraft.world.InteractionHand"),
                    animation=Class.forName("net.minecraft.world.item.component.SwingAnimation");
            if(owner(host.getClass(),"useOn",ctx).getDeclaringClass()!=item
                    ||owner(host.getClass(),"use",level,nativePlayer,hand).getDeclaringClass()!=item)return;
            // Use the real target interaction animation, not Bukkit's
            // swingMainHand (which uses ATTACK_ANIMATION in 26.3).
            Object pose=nms.getClass().getMethod("getInteractAnimation").invoke(nms);
            Object handle=player.getClass().getMethod("getHandle").invoke(player);
            Object main=hand.getField("MAIN_HAND").get(null);
            boolean played=(boolean)handle.getClass().getMethod("swing",hand,animation,boolean.class)
                    .invoke(handle,main,pose,true);
            logger.info("[cim-placement-swing] "+r.inheritedBlock+" native default placement recovered="+played);
        }catch(ReflectiveOperationException|RuntimeException unavailable){
            logger.warning("[cim-placement-swing] native recovery unavailable: "+unavailable.getClass().getSimpleName());
        }
    }
}
