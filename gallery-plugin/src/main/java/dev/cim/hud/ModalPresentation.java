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
    }

    private final Player player;
    private final Logger log;
    private final boolean hideEmptyHands;
    private boolean applied,failed;
    private long nextRefresh;

    ModalPresentation(Player player,Logger log,boolean hideEmptyHands){
        this.player=player;this.log=log;this.hideEmptyHands=hideEmptyHands;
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
