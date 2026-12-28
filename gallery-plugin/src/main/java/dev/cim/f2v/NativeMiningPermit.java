package dev.cim.f2v;

import java.util.UUID;

/** A synchronous, one-shot entitlement for one validated custom-block
 * transaction. A vanilla STOP/instabreak or another block/player can never
 * consume stale progress. No persisted or reusable permits. */
final class NativeMiningPermit {
    record Key(UUID actor,UUID world,int x,int y,int z,String state,UUID carrier){}
    private static final ThreadLocal<Key> CURRENT=new ThreadLocal<>();
    private NativeMiningPermit(){}
    static void arm(Key key){
        if(CURRENT.get()!=null)throw new IllegalStateException("nested mining approval");
        CURRENT.set(key);
    }
    static boolean claim(Key key){
        if(key==null||!key.equals(CURRENT.get()))return false;
        CURRENT.remove();return true;
    }
    static void clear(){CURRENT.remove();}
}
