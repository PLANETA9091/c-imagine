package dev.cim.hud;

import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.*;

/** Serial, bounded private native actor channel. Network I/O is never run
 * on Paper main tick; any uncertain action stops the channel rather than
 * being retried or reordered. Only trusted local source login binds it. */
public final class NativeMenuAsyncActor implements AutoCloseable {
    private final UUID viewer;
    private final Executor io;
    private final CompletableFuture<NativeMenuPrivateTransportAdapter> adapter;
    private CompletableFuture<?> tail;
    private boolean closed;
    private int queued;
    private static final int MAX_PENDING=32;
    public NativeMenuAsyncActor(UUID viewer,NativeMenuCohortProjection exactCohort,Path ownerPrivateEndpoint,Executor io){
        this.viewer=viewer;this.io=io;
        adapter=CompletableFuture.supplyAsync(()->{
            try{return new NativeMenuPrivateTransportAdapter(viewer,exactCohort,ownerPrivateEndpoint);}
            catch(Exception e){throw new CompletionException(e);}
        },io);tail=adapter;
    }
    public CompletableFuture<Void> ready(){return adapter.thenApply(ignored->null);}
    @FunctionalInterface private interface Call<T>{T run(NativeMenuPrivateTransportAdapter transport)throws Exception;}
    private synchronized <T> CompletableFuture<T> submit(Call<T> call){
        if(closed||queued>=MAX_PENDING)return CompletableFuture.failedFuture(new IllegalStateException("Private actor channel closed or queue full"));
        queued++;
        var answer=tail.thenCompose(ignored->adapter).thenApplyAsync(a->{
            synchronized(this){if(closed)throw new IllegalStateException("Private actor channel revoked");}
            try{return call.run(a);}catch(Exception e){throw new CompletionException(e);}
        },io);
        tail=answer;
        answer.whenComplete((v,error)->{
            synchronized(this){queued--;if(error!=null)close();}
        });
        return answer;
    }
    public CompletableFuture<JsonObject> poll(long committedCursor){return submit(a->a.poll(viewer,committedCursor));}
    public CompletableFuture<Void> acknowledge(long committedCursor){return submit(a->{a.acknowledge(viewer,committedCursor);return null;});}
    public CompletableFuture<JsonObject> click(long sequence,NativeStockMenuProjection.SourceClickIntent intent){return submit(a->a.submitQualifiedCorrection(viewer,sequence,intent));}
    public CompletableFuture<JsonObject> button(long sequence,NativeStockMenuProjection.SourceButtonIntent intent){return submit(a->a.submitOriginalNativeButton(viewer,sequence,intent));}
    public CompletableFuture<JsonObject> closeMenu(long sequence,NativeStockMenuProjection.SourceCloseIntent intent){return submit(a->a.submitOriginalClose(viewer,sequence,intent));}
    @Override public synchronized void close(){
        if(closed)return;closed=true;adapter.thenAccept(NativeMenuPrivateTransportAdapter::close);
    }
}
