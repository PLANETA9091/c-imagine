package dev.cim.hud;

import java.util.Objects;

/**
 * Generic source-compiled hold-state operator. Source original callback must
 * supply the actual bound input state per original native client tick and the
 * actual original provider index lookup. It never polls a target OS key,
 * substitutes a world action for G or executes an arbitrary menu callback.
 */
public final class OriginalHoldControlProgram {
    public record Parameters(int thresholdTicks,int releasedTickDecay,boolean resetAfterOpen) {
        public Parameters{if(thresholdTicks<1||releasedTickDecay<1)throw new IllegalArgumentException("Invalid original source hold profile");}
    }
    public record RawTick(boolean actualOriginalKeyAdapterQualified,boolean originalKeyBound,
                          String originalHoveredItemIdentity,boolean originalKeyHeld,
                          String originalIndexedDestination) {}
    public record Result(int heldTicks,boolean originalHolding,String originalOpenDestination) {}
    private final Parameters p;
    private String previousItem;
    private int held;
    private boolean holding;
    public OriginalHoldControlProgram(Parameters originalSourceProfile){p=Objects.requireNonNull(originalSourceProfile);}
    public Result tick(RawTick t) {
        if(!t.actualOriginalKeyAdapterQualified())throw new IllegalStateException("Stock packet does not provide original physical key state");
        if(!t.originalKeyBound()){holding=false;held=0;return new Result(held,holding,null);}
        if(!Objects.equals(previousItem,t.originalHoveredItemIdentity())){
            previousItem=t.originalHoveredItemIdentity();held=0;
            // Original source key update returns immediately for missing item.
            if(previousItem==null)return new Result(held,holding,null);
        }
        holding=t.originalKeyHeld();
        String open=null;
        if(holding){
            if(held<p.thresholdTicks()){
                held++;
                if(held==p.thresholdTicks()&&t.originalIndexedDestination()!=null){
                    open=t.originalIndexedDestination();
                    if(p.resetAfterOpen()){held=0;holding=false;}
                }
            }else if(held>p.thresholdTicks())held=p.thresholdTicks();
        }else held=Math.max(0,held-p.releasedTickDecay());
        return new Result(held,holding,open);
    }
}
