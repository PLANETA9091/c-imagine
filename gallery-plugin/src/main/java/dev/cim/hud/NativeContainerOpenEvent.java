package dev.cim.hud;

import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/** A real currently opened menu and native transaction callbacks. No
 * simulated slot contents or vanilla container/dialog fallback. */
public final class NativeContainerOpenEvent extends Event {
    private static final HandlerList HANDLERS=new HandlerList();
    public record Stack(String id,int count,com.google.gson.JsonObject components) {
        public Stack(String id,int count){this(id,count,new com.google.gson.JsonObject());}
        public boolean empty(){return id==null||count==0;}
    }
    public record View(DeclarativeMenuLayout.Native schema,Map<Integer,Stack> slots,Stack carried){}
    private final Player player;
    private View view;
    private final BiFunction<Integer,Integer,View> click;
    private final Runnable finish;
    private final java.util.function.BiFunction<DeclarativeMenuLayout.Numeric,Integer,Integer> number;
    private final java.util.function.Function<DeclarativeMenuLayout.Navigation,View> navigation;
    private boolean handled,finished;
    public NativeContainerOpenEvent(Player player,View initial,BiFunction<Integer,Integer,View> click,java.util.function.Function<DeclarativeMenuLayout.Navigation,View> navigation,
                                    java.util.function.BiFunction<DeclarativeMenuLayout.Numeric,Integer,Integer> number,Runnable finish){
        this.player=Objects.requireNonNull(player);this.view=Objects.requireNonNull(initial);
        this.click=Objects.requireNonNull(click);this.navigation=Objects.requireNonNull(navigation);this.number=Objects.requireNonNull(number);this.finish=Objects.requireNonNull(finish);
    }
    public Player player(){return player;}
    public View view(){return view;}
    public boolean handled(){return handled;}
    public void markHandled(){handled=true;}
    public boolean click(int index,int button){
        if(!handled||finished||!view.slots.containsKey(index)||button<0||button>1)return false;
        View next=click.apply(index,button);
        if(next==null||!next.schema.type().equals(view.schema.type())||
            !next.schema.menuClass().equals(view.schema.menuClass()))return false;
        view=next;return true;
    }
    public boolean navigate(DeclarativeMenuLayout.Navigation widget){
        if(!handled||finished||widget==null)return false;
        View next=navigation.apply(widget);
        if(next==null||next.schema.epoch()<=0)return false;
        view=next;return true;
    }
    public int number(DeclarativeMenuLayout.Numeric n,Integer write){
        if(!handled||finished||n==null)throw new IllegalStateException("numeric session closed");
        return number.apply(n,write);
    }
    public void finish(){if(!finished){finished=true;finish.run();}}
    @Override public HandlerList getHandlers(){return HANDLERS;}
    public static HandlerList getHandlerList(){return HANDLERS;}
}
