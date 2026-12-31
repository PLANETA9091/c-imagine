package dev.cim.f2v;

import com.google.gson.JsonParser;
import java.util.Objects;
import java.util.concurrent.*;
import java.util.function.*;

/**
 * Nonblocking, one-in-flight raw original source transport. All source
 * applications run on the host's main thread; authenticated poll and
 * acknowledgement never block it. Explicitly stops on any uncertainty.
 */
final class NativeBehaviorSourcePump implements AutoCloseable {
    private final ScheduledExecutorService io;
    private final Executor main;
    private final Function<String,String> transport;
    private final LongSupplier cursor;
    private final Function<String,String> admit;
    private final Consumer<String> applyAtomically;
    private final LongConsumer applied;
    private final Consumer<Throwable> failed;
    private final Consumer<String> authorizeSource;
    private volatile boolean closed;
    private static final int PAGE_LIMIT=256;
    private static final int IDLE_DELAY_MS=15;

    NativeBehaviorSourcePump(Executor main,Function<String,String> transport,LongSupplier cursor,
                             Function<String,String> admit,Consumer<String> applyAtomically,
                             LongConsumer applied,Consumer<Throwable> failure) {
        this(main,transport,cursor,admit,applyAtomically,applied,failure,null);
    }
    NativeBehaviorSourcePump(Executor main,Function<String,String> transport,LongSupplier cursor,
                             Function<String,String> admit,Consumer<String> applyAtomically,
                             LongConsumer applied,Consumer<Throwable> failure,Consumer<String> authorizeSource) {
        this.authorizeSource=authorizeSource;
        this.main=Objects.requireNonNull(main);this.transport=Objects.requireNonNull(transport);this.cursor=Objects.requireNonNull(cursor);
        this.admit=Objects.requireNonNull(admit);this.applyAtomically=Objects.requireNonNull(applyAtomically);
        this.applied=Objects.requireNonNull(applied);this.failed=Objects.requireNonNull(failure);
        io=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"cim-authoritative-native-source");t.setDaemon(true);return t;});
    }
    /** Must be started on host main thread after verified snapshot binding. */
    void start(){
        if(authorizeSource==null){poll(cursor.getAsLong(),0);return;}
        io.execute(()->{
            if(closed)return;
            try{
                String info=transport.apply("source-info");
                main.execute(()->{
                    if(closed)return;
                    try{authorizeSource.accept(info);poll(cursor.getAsLong(),0);}catch(RuntimeException refused){fail(refused);}
                });
            }catch(RuntimeException refused){fail(refused);}
        });
    }
    private void poll(long after,long delayMs){
        if(closed)return;
        try{io.schedule(()->{
            if(closed)return;
            try {
                String batch=transport.apply("poll\t"+after+"\t"+PAGE_LIMIT);
                if(batch==null)throw new IllegalStateException("Native source poll refused");
                main.execute(()->onMain(after,batch));
            }catch(RuntimeException refused){fail(refused);}
        },delayMs,TimeUnit.MILLISECONDS);}catch(RejectedExecutionException stopped){if(!closed)fail(stopped);}
    }
    private void onMain(long after,String batch){
        if(closed)return;
        try{
            String cohort=admit.apply(batch);
            long next=cursor.getAsLong();
            if(cohort==null){poll(next,next==after?IDLE_DELAY_MS:0);return;}
            long through=JsonParser.parseString(cohort).getAsJsonObject().get("through").getAsLong();
            if(through!=next)throw new IllegalStateException("Unexpected original source commit cursor");
            // Caller MUST atomically apply the complete source cohort; never
            // acknowledge on a partial host-world or renderer publication.
            applyAtomically.accept(cohort);
            applied.accept(through);
            io.execute(()->{
                if(closed)return;
                try{
                    String ack=transport.apply("ack\t"+through);
                    if(ack==null||!"ok".equals(JsonParser.parseString(ack).getAsJsonObject().get("status").getAsString()))
                        throw new IllegalStateException("Native source acknowledgement not confirmed");
                    poll(through,0);
                }catch(RuntimeException refused){fail(refused);}
            });
        }catch(RuntimeException refused){fail(refused);}
    }
    private void fail(Throwable problem){if(closed)return;close();try{main.execute(()->failed.accept(problem));}catch(RuntimeException ignored){}}
    @Override public void close(){closed=true;io.shutdownNow();}
}
