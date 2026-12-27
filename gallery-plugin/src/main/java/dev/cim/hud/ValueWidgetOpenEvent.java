package dev.cim.hud;

import java.util.Objects;
import java.util.function.Predicate;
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
    public record Control(String provider,ValueBoardLayout.Board board) {
        public Control {
            Objects.requireNonNull(provider);Objects.requireNonNull(board);
        }
    }
    private final Player player;
    private final Control control;
    private final Predicate<ValueBoardLayout.Selection> apply;
    private final Runnable cancel;
    private boolean handled,finished;
    public ValueWidgetOpenEvent(Player player,Control control,Predicate<ValueBoardLayout.Selection> apply){
        this(player,control,apply,()->{});
    }
    public ValueWidgetOpenEvent(Player player,Control control,Predicate<ValueBoardLayout.Selection> apply,Runnable cancel){
        this.player=Objects.requireNonNull(player);this.control=Objects.requireNonNull(control);
        this.apply=Objects.requireNonNull(apply);this.cancel=Objects.requireNonNull(cancel);
    }
    public Player player(){return player;}
    public Control control(){return control;}
    public boolean handled(){return handled;}
    public void markHandled(){handled=true;}
    public boolean apply(ValueBoardLayout.Selection value){
        if(!handled||finished||value==null||value.row()<0||value.row()>=control.board().rows().size()||
                value.value()<0||value.value()>control.board().maximum())return false;
        return apply.test(value);
    }
    /** Provider session teardown, including refused and cancelled screens. */
    public void finish(){if(!finished){finished=true;cancel.run();}}

    @Override public HandlerList getHandlers(){return HANDLERS;}
    public static HandlerList getHandlerList(){return HANDLERS;}
}
