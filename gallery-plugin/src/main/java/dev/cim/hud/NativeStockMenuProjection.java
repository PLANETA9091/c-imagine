package dev.cim.hud;

import java.lang.reflect.Method;
import java.util.*;

/**
 * Values-only native stock menu input projection. The trusted target adapter
 * supplies a certified target slot/control-to-original source binding and
 * the exact current source lease. No arbitrary OS key, local cursor position,
 * source ItemStack data, or mod payload is reconstructed from stock packet.
 */
public final class NativeStockMenuProjection {
    public enum Input { PICKUP, QUICK_MOVE, SWAP, CLONE, THROW, QUICK_CRAFT, PICKUP_ALL }
    public enum ControlKind { ORIGINAL_NATIVE_MENU_BUTTON, ORIGINAL_LOCAL_CLIENT_CALLBACK, ORIGINAL_NEGOTIATED_MOD_PAYLOAD }
    public record SourceLease(UUID viewer, String sourceDimension, long sourceEpoch,
                              int sourceContainerId, int sourceStateRevision,
                              String sourceMenuKey, String sourceContentSHA256) {
        public SourceLease {
            Objects.requireNonNull(viewer);Objects.requireNonNull(sourceDimension);Objects.requireNonNull(sourceMenuKey);
            if(sourceEpoch<1||sourceContainerId<0||sourceStateRevision<0||
                    sourceContentSHA256==null||!sourceContentSHA256.matches("[0-9a-f]{64}"))
                throw new IllegalArgumentException("Invalid authoritative source menu lease");
        }
    }
    /** Exact source provider control binding compiled from original source
     * widget/callback receipt, never inferred from label/index alone. */
    public record Control(ControlKind kind, String sourceProviderControlIdentity,
                          int originalNativeButtonId, String originalPayloadType,
                          String originalControlEvidenceSHA256) {
        public Control {
            Objects.requireNonNull(kind);Objects.requireNonNull(sourceProviderControlIdentity);
            if(sourceProviderControlIdentity.isBlank()||originalControlEvidenceSHA256==null||
                    !originalControlEvidenceSHA256.matches("[0-9a-f]{64}"))
                throw new IllegalArgumentException("Unproved original source control");
            if(kind==ControlKind.ORIGINAL_NATIVE_MENU_BUTTON&&originalNativeButtonId<0)
                throw new IllegalArgumentException("Missing actual original button ID");
            if(kind==ControlKind.ORIGINAL_NEGOTIATED_MOD_PAYLOAD&&(originalPayloadType==null||originalPayloadType.isBlank()))
                throw new IllegalArgumentException("Missing actual original payload identity");
        }
    }
    public record StockClick(int containerId,int stateRevision,int slot,int button,
                             Input input,int nativeChangedHashes,boolean carriedIsHashedActualItem) {}
    public record StockButton(int containerId,int buttonId) {}
    public record StockClose(int containerId) {}
    public record SourceClickIntent(SourceLease lease,int originalSourceSlot,int button,Input input,
                                    int targetNativeChangedHashes,boolean targetCarriedHashed,
                                    boolean exactOriginalSourcePredictionsAvailable) {}
    public record SourceButtonIntent(SourceLease lease,Control control) {}
    public record SourceCloseIntent(SourceLease lease) {}

    private final UUID viewer;
    private final int targetContainer;
    private final int targetRevision;
    private final SourceLease source;
    private final Map<Integer,Integer> slots;
    private final Map<Integer,Control> controls;
    private final String bindingEvidence;

    public NativeStockMenuProjection(UUID viewer,int actualNativeTargetContainerId,int actualNativeTargetStateId,
              SourceLease sourceLease,int originalSourceSlotCount,Map<Integer,Integer> certifiedSlots,
              Map<Integer,Control> certifiedControls,String originalBindingSHA256) {
        this.viewer=Objects.requireNonNull(viewer);this.source=Objects.requireNonNull(sourceLease);
        if(!viewer.equals(source.viewer())||actualNativeTargetContainerId<0||actualNativeTargetStateId<0||
                originalSourceSlotCount<0||originalSourceSlotCount>4096||originalBindingSHA256==null||
                !originalBindingSHA256.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Source/target menu binding authority");
        targetContainer=actualNativeTargetContainerId;targetRevision=actualNativeTargetStateId;
        slots=Map.copyOf(certifiedSlots);controls=Map.copyOf(certifiedControls);bindingEvidence=originalBindingSHA256;
        var mapped=new HashSet<Integer>();
        for(var e:slots.entrySet())if(e.getKey()<0||e.getValue()<0||e.getValue()>=originalSourceSlotCount||
                !mapped.add(e.getValue()))throw new IllegalArgumentException("Invalid/ambiguous native slot projection");
        for(var e:controls.entrySet())if(e.getKey()<0)throw new IllegalArgumentException("Invalid target native button ID");
    }

    private void verify(UUID independentlyAuthenticatedViewer,SourceLease currentSource,int container) {
        if(!viewer.equals(independentlyAuthenticatedViewer)||!source.equals(currentSource)||targetContainer!=container)
            throw new IllegalArgumentException("Target original menu binding stale or wrong viewer");
    }

    /**
     * Target 26.3 native packet contains HashedStack, not original source
     * ItemStack component values. Decode only action semantics; zero claim of
     * original predicted source stack recoverability.
     */
    public SourceClickIntent mapClick(UUID caller,SourceLease currentSource,StockClick p) {
        verify(caller,currentSource,p.containerId());
        if(p.stateRevision()!=targetRevision)throw new IllegalArgumentException("Target stock menu state revision stale");
        int slot;
        if(p.slot()==-999||p.slot()==-1)slot=p.slot(); // actual source native special slot values
        else {
            Integer s=slots.get(p.slot());if(s==null)throw new IllegalArgumentException("Target native slot has no original source slot authority");
            slot=s;
        }
        // Source original native ClickType has these exact same seven names.
        // Preserve actual native button bits; original source native handler
        // validates action/drag/creative semantics.
        return new SourceClickIntent(source,slot,p.button(),Objects.requireNonNull(p.input()),p.nativeChangedHashes(),p.carriedIsHashedActualItem(),false);
    }

    public SourceButtonIntent mapButton(UUID caller,SourceLease currentSource,StockButton p) {
        verify(caller,currentSource,p.containerId());
        Control c=controls.get(p.buttonId());
        if(c==null)throw new IllegalArgumentException("No original source button/control authority");
        return new SourceButtonIntent(source,c);
    }

    public SourceCloseIntent mapClose(UUID caller,SourceLease currentSource,StockClose p) {
        verify(caller,currentSource,p.containerId());return new SourceCloseIntent(source);
    }

    // Existing target bridge passes the actual packet instance from the
    // authenticated native listener. Exact class and original method names;
    // no general reflection on arbitrary untrusted class or method names.
    private static void exact(Object p,String name) {
        if(p==null||!p.getClass().getName().equals("net.minecraft.network.protocol.game."+name))
            throw new IllegalArgumentException("Unsupported actual stock packet");
    }
    private static Object field(Object o,String n)throws ReflectiveOperationException{
        Method m=o.getClass().getMethod(n);return m.invoke(o);
    }
    private static int integer(Object o,String n)throws ReflectiveOperationException {
        return ((Number)field(o,n)).intValue();
    }
    public static StockClick decode26_3Click(Object actualNativePacket)throws ReflectiveOperationException {
        exact(actualNativePacket,"ServerboundContainerClickPacket");
        Object type=field(actualNativePacket,"containerInput");
        if(!(type instanceof Enum<?> e)||!type.getClass().getName().equals("net.minecraft.world.inventory.ContainerInput"))
            throw new IllegalArgumentException("Unknown stock input enum");
        Object changed=field(actualNativePacket,"changedSlots"),carried=field(actualNativePacket,"carriedItem");
        if(!(changed instanceof Map<?,?> m))throw new IllegalArgumentException("Unknown stock hashed prediction ABI");
        boolean item=carried!=null&&carried.getClass().getName().equals("net.minecraft.network.HashedStack$ActualItem");
        if(carried==null||(!item&&!carried.getClass().getName().startsWith("net.minecraft.network.HashedStack")))
            throw new IllegalArgumentException("Unknown stock carried hash ABI");
        return new StockClick(integer(actualNativePacket,"containerId"),integer(actualNativePacket,"stateId"),
                integer(actualNativePacket,"slotNum"),integer(actualNativePacket,"buttonNum"),
                Input.valueOf(e.name()),m.size(),item);
    }
    public static StockButton decode26_3Button(Object p)throws ReflectiveOperationException {
        exact(p,"ServerboundContainerButtonClickPacket");return new StockButton(integer(p,"containerId"),integer(p,"buttonId"));
    }
    public static StockClose decode26_3Close(Object p)throws ReflectiveOperationException {
        exact(p,"ServerboundContainerClosePacket");return new StockClose(integer(p,"getContainerId"));
    }

    /** Source original local GUI controls may need keyboard press/release,
     * cursor state, filesystem content or arbitrary mod callback. A stock
     * resource-pack shader cannot produce those events; adapter must not
     * report an invented key or silently convert a button into mod payload. */
    public String bindingEvidenceSHA256(){return bindingEvidence;}
}
