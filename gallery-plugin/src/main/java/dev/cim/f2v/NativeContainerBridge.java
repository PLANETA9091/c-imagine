package dev.cim.f2v;

import com.google.gson.JsonParser;
import dev.cim.hud.NativeContainerOpenEvent;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import java.util.HashMap;
import java.util.Map;

/** Transformer-free native state/callback adapter for the shared HUD. */
final class NativeContainerBridge {
    private NativeContainerBridge(){}
    static boolean open(LiveBridge bridge,Player p,LiveBridge.State state,ItemStack[] before){
        final NativeContainerOpenEvent.View initial;
        try{initial=view(bridge,p,state);}
        catch(RuntimeException unsupported){return false;}
        var event=new NativeContainerOpenEvent(p,initial,(slot,button)->{
            // Reread native identity and exact slot index set immediately before mutation.
            var liveSchema=bridge.nativeMenuLayout(p,state);
            if(!liveSchema.fields().equals(initial.schema().fields())||
                    !liveSchema.slots().equals(initial.schema().slots()))return null;
            return view(bridge,p,bridge.click(p,slot,button,"PICKUP"));
        },()->{
            var closed=bridge.close(p);
            if(closed.error()!=null)throw new IllegalStateException("native close failed "+closed.error());
            bridge.keepBlockEntity(p,closed);
            bridge.applyInventoryChanged(p,closed,before);
            p.updateInventory();
        });
        p.getServer().getPluginManager().callEvent(event);
        return event.handled();
    }
    private static NativeContainerOpenEvent.View view(LiveBridge bridge,Player p,LiveBridge.State state){
        var schema=bridge.nativeMenuLayout(p,state);
        Map<Integer,NativeContainerOpenEvent.Stack> stacks=new HashMap<>();
        for(var slot:state.slots())stacks.put(slot.menuIndex(),stack(slot.stack()));
        return new NativeContainerOpenEvent.View(schema,Map.copyOf(stacks),stack(state.carried()));
    }
    private static NativeContainerOpenEvent.Stack stack(String data){
        if(data==null||data.equals("-"))return new NativeContainerOpenEvent.Stack(null,0);
        var obj=JsonParser.parseString(data).getAsJsonObject();
        return new NativeContainerOpenEvent.Stack(obj.get("id").getAsString(),obj.get("count").getAsInt());
    }
}
