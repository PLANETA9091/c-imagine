package dev.cim.hud;

import java.util.Arrays;
import java.util.Objects;

/**
 * Source modal lifecycle adapter for the existing native renderer page API.
 * All original menu facts come from the source provider. It never interprets
 * source program rectangle/slot hit/tooltip/item visual semantics.
 *
 * The adapter must be used on Bukkit's primary thread and only for one active
 * GUI per subscribed viewer. A verified actual stock-visible private carrier
 * placement is an explicit prerequisite, not inferred from arbitrary world
 * coordinates. The generic runtime owns source page ACK, viewer subscription,
 * immutable byte ranges and native MapPatch transport.
 */
public final class NativeGuiSessionPublisher {
    public static final String EFFECT = "c-imagine:gui/raw_panel";
    public static final String BLUR_EFFECT = "c-imagine:gui/blur_raw_panel";

    public interface Bridge {
        /** Returns the exact viewer-scoped compiler catalog alias only after
         * exact served pack acknowledgement. Null means not ready. */
        String acknowledgedCatalogKey(String viewerUuid, String compilerLogicalKey);
        /** Only enable the exact qualified pane effect, return true iff added
         * and owned by this modal. Another modal's effect must not be stolen. */
        boolean acquireEffect(String viewerUuid, String nativeEffect) throws Exception;
        void releaseOwnedEffect(String viewerUuid, String nativeEffect) throws Exception;
        /** Caller must independently verify actual visible carrier placement. */
        void attachCarrier(String pageKey, String carrierKey, int x, int y, int z, String face) throws Exception;
        void detachCarrier(String pageKey, String carrierKey) throws Exception;
        /** Maps to NativeRenderRuntime.publish or GalleryPlugin.nativeRendererPublishCohort;
         * the generic runtime computes native sparse packet rectangles. */
        long publish(String exactPackSha1, String pageKey, long expectedRevision, byte[] nativeRaw) throws Exception;
    }

    /** Source camera qualification is supplied by the actual modal adapter, not asserted by this class. */
    public record QualifiedCarrier(String key,int x,int y,int z,String face,boolean actualStockVisibleQualified) {
        public QualifiedCarrier {
            Objects.requireNonNull(key); Objects.requireNonNull(face);
            if(key.isBlank()||!face.equals("SOUTH"))throw new IllegalArgumentException("Unqualified native carrier orientation");
        }
    }

    private enum State { INACTIVE, ACTIVE, FAILED }
    private final Bridge bridge;
    private final NativeGuiRawPage codec;
    private final String viewer, compilerKey, pack;
    private byte[] current;
    private long revision, sourceSequence;
    private String pageKey, effect;
    private QualifiedCarrier carrier;
    private boolean ownsEffect, ownsCarrier;
    private State state=State.INACTIVE;

    public NativeGuiSessionPublisher(Bridge bridge, NativeGuiRawPage codec, String viewerUuid,
            String compilerLogicalKey, String exactPackSha1, byte[] initialInactivePage, long initialRevision) {
        this.bridge=Objects.requireNonNull(bridge);this.codec=Objects.requireNonNull(codec);
        viewer=Objects.requireNonNull(viewerUuid);compilerKey=Objects.requireNonNull(compilerLogicalKey);pack=Objects.requireNonNull(exactPackSha1);
        if(!pack.matches("[0-9a-f]{40}")||initialRevision<0||codec.isActive(initialInactivePage))throw new IllegalArgumentException("CIMG catalog must begin inactive");
        current=initialInactivePage.clone();revision=initialRevision;
    }

    private void publish(byte[] raw)throws Exception {
        if(Arrays.equals(current,raw))return;
        long next=bridge.publish(pack,pageKey,revision,raw.clone());
        if(next!=revision+1)throw new IllegalStateException("Native page revision not the expected successor");
        current=raw.clone();revision=next;
    }

    /** Activate qualified modal effect before attaching/showing any raw page.
     * Original source active facts published last; no raw CIMG strip while
     * post-effect's ownership/availability remains uncertain. */
    public void open(NativeGuiRawPage.SourceFacts source,QualifiedCarrier anchor,boolean sourceBlurQualified)throws Exception {
        if(state!=State.INACTIVE||!source.active()||!anchor.actualStockVisibleQualified())throw new IllegalStateException("CIMG source modal not admitted");
        String alias=bridge.acknowledgedCatalogKey(viewer,compilerKey);
        if(alias==null||!alias.startsWith("viewer:"+viewer+"/"))throw new IllegalStateException("Exact viewer page not acknowledged");
        byte[] raw=codec.encode(source);pageKey=alias;carrier=anchor;
        effect=sourceBlurQualified?BLUR_EFFECT:EFFECT;
        try{
            ownsEffect=bridge.acquireEffect(viewer,effect);
            if(!ownsEffect)throw new IllegalStateException("Native CIMG effect unavailable/already owned by another modal");
            bridge.attachCarrier(pageKey,carrier.key(),carrier.x(),carrier.y(),carrier.z(),carrier.face());ownsCarrier=true;
            publish(raw);sourceSequence=source.sourceSequence();state=State.ACTIVE;
        }catch(Exception e){
            state=State.FAILED;
            try{if(ownsCarrier){bridge.detachCarrier(pageKey,carrier.key());ownsCarrier=false;}}catch(Exception close){e.addSuppressed(close);}
            // If detach failed, keep the compositor active. Do not expose a raw transport strip.
            try{if(ownsEffect&&!ownsCarrier){bridge.releaseOwnedEffect(viewer,effect);ownsEffect=false;}}catch(Exception close){e.addSuppressed(close);}
            throw e;
        }
    }

    public void update(NativeGuiRawPage.SourceFacts source)throws Exception {
        if(state!=State.ACTIVE||!source.active()||source.sourceSequence()<sourceSequence)throw new IllegalStateException("Stale source GUI input revision");
        byte[] raw=codec.encode(source);
        if(!Arrays.equals(current,raw)&&source.sourceSequence()==sourceSequence)throw new IllegalStateException("Changed source facts under reused source revision");
        publish(raw);sourceSequence=source.sourceSequence();
    }

    /** Hide the raw CIMG marker before removing the modal-owned compositor.
     * Detach only the private session carrier (stable native map/page ID remains).
     * If detach/publication fails, keep compositor active rather than leak raw
     * carrier colors. The owning adapter must recover the failed session. */
    public void close()throws Exception {
        if(state==State.INACTIVE)return;
        if(state!=State.ACTIVE)throw new IllegalStateException("CIMG failed session requires owner adapter recovery");
        Exception failure=null;
        try{publish(codec.setActive(current,false));}catch(Exception e){failure=e;}
        try{if(ownsCarrier){bridge.detachCarrier(pageKey,carrier.key());ownsCarrier=false;}}
        catch(Exception e){if(failure==null)failure=e;else failure.addSuppressed(e);}
        try{if(ownsEffect&&!ownsCarrier){bridge.releaseOwnedEffect(viewer,effect);ownsEffect=false;}}
        catch(Exception e){if(failure==null)failure=e;else failure.addSuppressed(e);}
        if(failure!=null){state=State.FAILED;throw failure;}
        state=State.INACTIVE;sourceSequence=0;carrier=null;effect=null;pageKey=null;
    }

    public long revision(){return revision;}
    public boolean active(){return state==State.ACTIVE;}
}
