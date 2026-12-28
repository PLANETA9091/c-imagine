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
        if(initial.schema().epoch()<=0)return false;
        final LiveBridge.State[] current={state};
        final NativeContainerOpenEvent.View[] visible={initial};
        var event=new NativeContainerOpenEvent(p,initial,(slot,button)->{
            var liveSchema=bridge.nativeMenuLayout(p,current[0]);
            if(liveSchema.epoch()!=visible[0].schema().epoch()||
                    !liveSchema.fields().equals(visible[0].schema().fields())||
                    !liveSchema.slots().equals(visible[0].schema().slots())||
                    !liveSchema.rawSlots().equals(visible[0].schema().rawSlots()))return null;
            var next=bridge.guardedClick(p,liveSchema.epoch(),slot,button);
            var view=view(bridge,p,next);
            if(view.schema().epoch()!=liveSchema.epoch())return null;
            NativeFeedback.emit(p,next,p.getServer().getLogger());current[0]=next;visible[0]=view;return view;
        },widget->{
            var liveSchema=bridge.nativeMenuLayout(p,current[0]);
            if(liveSchema.epoch()!=visible[0].schema().epoch())return null;
            var next=bridge.navigation(p,liveSchema.epoch(),widget);
            if(next.pressed()==null||!next.pressed().startsWith("handled "))return null;
            var view=view(bridge,p,next);
            if(view.schema().epoch()==liveSchema.epoch())return null;
            NativeFeedback.emit(p,next,p.getServer().getLogger());current[0]=next;visible[0]=view;return view;
        },(numeric,write)->bridge.number(p,visible[0].schema().epoch(),numeric,write),()->{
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
        return new NativeContainerOpenEvent.Stack(obj.get("id").getAsString(),obj.get("count").getAsInt(),obj.has("components")?obj.getAsJsonObject("components"):new com.google.gson.JsonObject());
    }
}
