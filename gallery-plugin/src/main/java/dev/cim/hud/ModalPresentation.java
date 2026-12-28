package dev.cim.hud;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.logging.Logger;
import org.bukkit.entity.Player;

/**
 * Session-only visual handling shared by all translated modal families.
 * This never changes server-side invisibility, equipment or gameplay state.
 * Stock 26.3's first-person renderer skips the empty arm when the local
 * avatar render state is invisible; send only that viewer the matching
 * metadata bit and restore the actual current server flags on close.
 */
final class ModalPresentation {
    enum Dim {
        NONE(null), NATIVE_SOFT(HudPack.SOFT_BACKDROP), NATIVE_HEAVY(HudPack.BACKDROP);
        final Character glyph;
        Dim(Character glyph){this.glyph=glyph;}
        void draw(HudFrame frame){
            if(glyph!=null)frame.free(-HudPack.BACKDROP_W/2,-HudPack.BACKDROP_H/2,
                    String.valueOf(glyph),HudPack.BACKDROP_W+1);
        }
        String effect(){return switch(this){
            case NONE->"";
            case NATIVE_SOFT->"c-imagine:menu_native_soft";
            case NATIVE_HEAVY->"c-imagine:menu_native_heavy";
        };}
    }

    private final Player player;
    private final Logger log;
    private final boolean hideEmptyHands;
    private boolean applied,failed;
    private long nextRefresh;
    private net.kyori.adventure.key.Key postEffect;
    private boolean ownsPostEffect,postEffectFailed;

    ModalPresentation(Player player,Logger log,boolean hideEmptyHands){
        this.player=player;this.log=log;this.hideEmptyHands=hideEmptyHands;
    }
    /** One shared player-scoped compositor lifecycle for every supported
     * modal provider. No effect belonging to another system is cleared. */
    boolean activatePostEffect(String effect){
        if(effect.isEmpty()||postEffectFailed)return false;
        boolean frameEffect=effect.matches("c-imagine:ponder_ui/frame_[0-9]{4}(_g[1-8])?")||effect.matches("c-imagine:surface/[0-9a-f]{16}/frame_[0-9]{4}");
        if(!frameEffect&&!java.util.Set.of("c-imagine:ponder_menu","c-imagine:ponder_menu_depth_probe",
                "c-imagine:menu_native_soft","c-imagine:menu_native_heavy").contains(effect))
            throw new IllegalArgumentException("unrecognized private menu post effect");
        var key=net.kyori.adventure.key.Key.key(effect);
        if(key.equals(postEffect))return true;
        // A frame change replaces exactly our existing chain in one native
        // ordered update. Never clear or reorder third-party effects.
        if(frameEffect&&postEffect!=null&&ownsPostEffect){
            var values=new java.util.ArrayList<>(player.postEffects().values());
            int position=values.indexOf(postEffect);
            if(position>=0&&!values.contains(key)){
                values.set(position,key);
                try{
                    if(!player.postEffects().set(values))throw new IllegalStateException("native frame effect rejected");
                    postEffect=key;player.postEffects().update();return true;
                }catch(RuntimeException failure){
                    releasePostEffect();postEffectFailed=true;
                    log.warning("[cim-menu] native frame post effect unavailable: "+failure);
                    return false;
                }
            }
        }
        releasePostEffect();
        try{
            if(player.postEffects().values().contains(key)){
                postEffect=key;ownsPostEffect=false;return true;
            }
            if(!player.postEffects().add(key))throw new IllegalStateException("native post effect rejected");
            postEffect=key;ownsPostEffect=true;
            player.postEffects().update();
            log.info("[cim-menu] private native post effect added: "+key);
            return true;
        }catch(RuntimeException failure){
            releasePostEffect();postEffectFailed=true;
            log.warning("[cim-menu] native post effect unavailable: "+failure);
            return false;
        }
    }
    void drawBackdrop(HudFrame frame,Dim dim){
        if(dim==Dim.NONE){releasePostEffect();return;}
        if(Boolean.getBoolean("cim.hud.nativePostEffects")&&activatePostEffect(dim.effect()))return;
        dim.draw(frame);
    }
    private void releasePostEffect(){
        if(postEffect==null)return;
        try{
            if(ownsPostEffect){
                boolean removed=player.postEffects().remove(postEffect);
                if(player.isOnline())player.postEffects().update();
                log.info("[cim-menu] private native post effect removed="+removed+": "+postEffect);
            }
        }catch(RuntimeException failure){log.warning("[cim-menu] native post effect restore failed: "+failure);}
        finally{postEffect=null;ownsPostEffect=false;}
    }
    void refresh(long clock){
        if(!hideEmptyHands||failed||clock<nextRefresh)return;
        try{
            send(true);applied=true;nextRefresh=clock+20;
        }catch(ReflectiveOperationException|RuntimeException e){
            failed=true;log.warning("[cim-widget] local hand visibility unavailable: "+e);
        }
    }
    void close(){
        releasePostEffect();
        if(!applied||!player.isOnline())return;
        try{send(false);}catch(ReflectiveOperationException|RuntimeException e){
            log.warning("[cim-widget] local hand visibility restore failed: "+e);
        }finally{applied=false;}
    }
    private void send(boolean hide)throws ReflectiveOperationException {
        Class<?> entity=Class.forName("net.minecraft.world.entity.Entity");
        Class<?> accessor=Class.forName("net.minecraft.network.syncher.EntityDataAccessor");
        Field flagsField=entity.getDeclaredField("DATA_SHARED_FLAGS_ID");
        flagsField.setAccessible(true);
        Object flagsAccessor=flagsField.get(null);
        Field invisibleField=entity.getDeclaredField("FLAG_INVISIBLE");
        invisibleField.setAccessible(true);
        int bit=invisibleField.getInt(null);
        if(bit<0||bit>7)throw new IllegalStateException("unexpected invisibility flag");
        Object handle=player.getClass().getMethod("getHandle").invoke(player);
        Object data=entity.getMethod("getEntityData").invoke(handle);
        byte actual=(Byte)data.getClass().getMethod("get",accessor).invoke(data,flagsAccessor);
        byte local=hide?(byte)(actual|(1<<bit)):actual;
        Class<?> valueClass=Class.forName("net.minecraft.network.syncher.SynchedEntityData$DataValue");
        Object value=valueClass.getMethod("create",accessor,Object.class).invoke(null,flagsAccessor,local);
        Class<?> packetClass=Class.forName("net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket");
        Object packet=packetClass.getConstructor(int.class,List.class).newInstance(player.getEntityId(),List.of(value));
        Object connection=handle.getClass().getField("connection").get(handle);
        Method send=connection.getClass().getMethod("send",Class.forName("net.minecraft.network.protocol.Packet"));
        send.invoke(connection,packet);
    }
}
