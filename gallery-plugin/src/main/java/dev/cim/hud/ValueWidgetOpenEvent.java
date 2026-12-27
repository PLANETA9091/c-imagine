package dev.cim.hud;

import java.util.Objects;
import java.util.function.IntPredicate;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/** Mod-agnostic native value control opens through the shared screen renderer.
 * Provider is an API/schema identifier, not a block ID. The callback validates
 * current native actor, face, range, authority and lifecycle before mutation.
 * Discovery and a live renderer must consume this event; absent consumers
 * fail explicitly rather than substituting a vanilla menu.
 */
public final class ValueWidgetOpenEvent extends Event {
    private static final HandlerList HANDLERS=new HandlerList();
    public record Control(String provider,String title,int value,int minMagnitude,int maxMagnitude,boolean signed) {
        public Control {
            Objects.requireNonNull(provider);Objects.requireNonNull(title);
            if(minMagnitude<0||maxMagnitude<minMagnitude)throw new IllegalArgumentException("invalid control bounds");
        }
    }
    private final Player player;
    private final Control control;
    private final IntPredicate apply;
    private boolean handled;
    public ValueWidgetOpenEvent(Player player,Control control,IntPredicate apply){
        this.player=Objects.requireNonNull(player);this.control=Objects.requireNonNull(control);this.apply=Objects.requireNonNull(apply);
    }
    public Player player(){return player;}
    public Control control(){return control;}
    public boolean handled(){return handled;}
    public void markHandled(){handled=true;}
    public boolean apply(int value){
        long magnitude=Math.abs((long)value);
        if(!handled||(!control.signed()&&value<0)||magnitude<control.minMagnitude()||magnitude>control.maxMagnitude())return false;
        return apply.test(value);
    }
    @Override public HandlerList getHandlers(){return HANDLERS;}
    public static HandlerList getHandlerList(){return HANDLERS;}
}
