package dev.cim.f2v;

import java.util.*;
import java.util.concurrent.*;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

/** Coalesced owner post-commit event path for specifically admitted raw CFC
 * cohorts. Unadmitted roots stay on the existing gallery renderer. Existing
 * admitted map/carrier identities remain owned during a compiler rebind;
 * this class never destroys a display or reloads a resource pack. */
public final class NativeLiveRawNeighborEventIngress implements AutoCloseable {
    @FunctionalInterface public interface Publish {
        void publish(String group,NativeRawNeighborFactCache cache,NativeLiveRawNeighborIngress.Receipt receipt)throws Exception;
    }
    @FunctionalInterface public interface Rebind {
        /** Retain the current raw maps; request original full-context compilation.
         * On successful publication, finishRebind with the newly admitted cache. */
        void request(String group,Set<NativeRawNeighborOperation.Position> dirty,Exception reason);
    }
    @FunctionalInterface public interface ExactRebind {void publish()throws Exception;}
    public record RebindTicket(long epoch,Set<NativeRawNeighborOperation.Position> required,Set<NativeRawNeighborOperation.Position> dirty) {
        public RebindTicket{required=Set.copyOf(required);dirty=Set.copyOf(dirty);}
    }
    private record Cell(UUID world,NativeRawNeighborOperation.Position point){}
    private static final class Group {
        final NativeLiveRawNeighborIngress.Identity identity;final UUID viewer;final Set<NativeRawNeighborOperation.Position> roots,required;
        NativeRawNeighborFactCache cache;final Publish publish;final Rebind rebind;
        final Set<NativeRawNeighborOperation.Position> pending=new LinkedHashSet<>();
        boolean blocked,overflow,inFlight;long epoch;
        Group(NativeLiveRawNeighborIngress.Identity id,UUID viewer,Set<NativeRawNeighborOperation.Position> roots,Set<NativeRawNeighborOperation.Position> required,NativeRawNeighborFactCache cache,Publish publish,Rebind rebind){this.identity=id;this.viewer=viewer;this.roots=Set.copyOf(roots);this.required=Set.copyOf(required);this.cache=cache;this.publish=publish;this.rebind=rebind;}
    }
    private final Plugin plugin;
    private final Map<String,Group> groups=new LinkedHashMap<>();
    private final Map<Cell,Set<String>> interest=new HashMap<>(),roots=new HashMap<>();
    private BukkitTask scheduled;private volatile boolean closed;
    private final ThreadPoolExecutor rawRead=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(64),r->{Thread t=new Thread(r,"cim-original-raw-source-read");t.setDaemon(true);return t;},new ThreadPoolExecutor.AbortPolicy());
    NativeLiveRawNeighborEventIngress(Plugin plugin){this.plugin=Objects.requireNonNull(plugin);DisplayCarriers.bindRawVisibility(plugin,this);}
    private void owner(){if(!Bukkit.isPrimaryThread()||closed)throw new IllegalStateException("Native raw owner event loop unavailable");}
    /** Bind only after initial RAW MATERIAL (not lit) source pack, exact page,
     * source facts and physical carrier admission. Lit pages must supply an
     * atomic original optical/full-context publisher, not this static lane. */
    public void bindStatic(String group,NativeLiveRawNeighborIngress.Identity identity,UUID viewer,Set<NativeRawNeighborOperation.Position> exactRoots,Set<NativeRawNeighborOperation.Position> required,NativeRawNeighborFactCache cache,Publish publish,Rebind rebind){
        owner();Objects.requireNonNull(cache);Objects.requireNonNull(publish);Objects.requireNonNull(rebind);Objects.requireNonNull(viewer);
        var player=Bukkit.getPlayer(viewer);if(player==null||!player.isOnline()||!player.getWorld().getUID().equals(identity.world())||!cache.coversRequired(required))throw new IllegalArgumentException("Unbound source cohort viewer/cache");
        if(group==null||group.isBlank()||groups.size()>=256||groups.containsKey(group)||exactRoots.isEmpty()||!required.containsAll(exactRoots)||required.size()>256*125||Bukkit.getWorld(identity.world())==null)throw new IllegalArgumentException("Unqualified live raw source group");
        for(var p:exactRoots)for(String old:roots.getOrDefault(new Cell(identity.world(),p),Set.of()))if(groups.get(old).viewer.equals(viewer))throw new IllegalArgumentException("Source root already owned by this viewer's live raw cohort");
        for(var p:exactRoots)for(int y=-2;y<=2;y++)for(int z=-2;z<=2;z++)for(int x=-2;x<=2;x++)if(!required.contains(new NativeRawNeighborOperation.Position(p.x()+x,p.y()+y,p.z()+z)))throw new IllegalArgumentException("Source root has incomplete admitted halo");
        var entry=new Group(identity,viewer,exactRoots,required,cache,publish,rebind);groups.put(group,entry);
        for(var p:required)index(interest,new Cell(identity.world(),p),group);for(var p:exactRoots)index(roots,new Cell(identity.world(),p),group);
        World world=Bukkit.getWorld(identity.world());try{for(var p:exactRoots)DisplayCarriers.nativeRootVisibility(plugin,viewer,world,p,true);}catch(RuntimeException failure){release(group);throw failure;}
    }
    private static void index(Map<Cell,Set<String>> map,Cell cell,String group){map.computeIfAbsent(cell,k->new LinkedHashSet<>()).add(group);}
    private static void unindex(Map<Cell,Set<String>> map,Cell cell,String group){var row=map.get(cell);if(row==null)return;row.remove(group);if(row.isEmpty())map.remove(cell);}
    public void release(String group){owner();Group g=groups.remove(group);if(g==null)return;for(var p:g.required)unindex(interest,new Cell(g.identity.world(),p),group);for(var p:g.roots)unindex(roots,new Cell(g.identity.world(),p),group);
        World world=Bukkit.getWorld(g.identity.world());if(world!=null)for(var p:g.roots)if(!ownsRoot(g.identity.world(),g.viewer,p.x(),p.y(),p.z()))DisplayCarriers.nativeRootVisibility(plugin,g.viewer,world,p,false);
    }
    void releaseViewer(UUID viewer){owner();for(var row:List.copyOf(groups.entrySet()))if(row.getValue().viewer.equals(viewer))release(row.getKey());}
    /** Owner/legacy visual fallback can check this exact root. A blocked group
     * still owns its old map while rebind is pending; never retire it. */
    public boolean ownsRoot(UUID world,UUID viewer,int x,int y,int z){owner();for(String key:roots.getOrDefault(new Cell(world,new NativeRawNeighborOperation.Position(x,y,z)),Set.of()))if(groups.get(key).viewer.equals(viewer))return true;return false;}
    Set<UUID> viewersAt(UUID world,int x,int y,int z){owner();Set<UUID> out=new HashSet<>();for(String key:roots.getOrDefault(new Cell(world,new NativeRawNeighborOperation.Position(x,y,z)),Set.of())){Group g=groups.get(key);if(g!=null)out.add(g.viewer);}return out;}
    public RebindTicket rebindTicket(String group){owner();Group g=groups.get(group);if(g==null||!g.blocked)throw new IllegalStateException("No blocked source operation group");return new RebindTicket(g.epoch,g.required,g.overflow?g.required:g.pending);}
    /** Check the source invalidation epoch and atomically publish new admitted
     * pages on the owner thread before replacing the cache. Stale compiler
     * replies cannot discard changes accrued while compilation was running. */
    public boolean finishRebind(String group,long epoch,NativeRawNeighborFactCache next,ExactRebind exactPublisher)throws Exception{
        owner();Group g=groups.get(group);if(g==null||!g.blocked||g.epoch!=epoch)return false;Objects.requireNonNull(next);Objects.requireNonNull(exactPublisher);
        if(!next.coversRequired(g.required))throw new IllegalArgumentException("Rebind source halo differs");next.revision();exactPublisher.publish();g.cache=next;g.pending.clear();g.overflow=false;g.blocked=false;return true;
    }
    boolean interested(World world,int x,int y,int z){owner();return interest.containsKey(new Cell(world.getUID(),new NativeRawNeighborOperation.Position(x,y,z)));}
    void changed(World world,int x,int y,int z){
        owner();var p=new NativeRawNeighborOperation.Position(x,y,z);var affected=interest.get(new Cell(world.getUID(),p));if(affected==null)return;
        boolean pending=false;for(String key:affected){Group g=groups.get(key);if(g==null)continue;g.epoch=Math.addExact(g.epoch,1);remember(g,p);pending|=!g.blocked&&!g.inFlight;}
        // Bukkit MONITOR may run just before the real block mutation. One
        // next-tick flush reads the committed world, not the event's old state.
        if(pending)schedule();
    }
    private static void remember(Group g,NativeRawNeighborOperation.Position p){if(g.pending.size()>=256&&!g.pending.contains(p))g.overflow=true;else g.pending.add(p);}
    private void schedule(){if(!closed&&scheduled==null)scheduled=Bukkit.getScheduler().runTask(plugin,this::flush);}
    private void flush(){
        owner();scheduled=null;
        for(var row:List.copyOf(groups.entrySet())){
            String key=row.getKey();Group g=row.getValue();if(g.blocked||g.inFlight||g.pending.isEmpty()||groups.get(key)!=g)continue;
            var changed=Set.copyOf(g.pending);g.pending.clear();boolean overflow=g.overflow;g.overflow=false;long epoch=g.epoch;
            try{
                if(overflow)throw new IllegalStateException("Original source dirty batch exceeds exact raw RPC bound");
                long previous=g.cache.revision();var snapshot=NativeLiveRawNeighborIngress.prepareStaticChanges(plugin,g.identity,previous,Math.addExact(previous,1),-1,changed);
                g.inFlight=true;
                rawRead.execute(()->{
                    NativeLiveRawNeighborIngress.Receipt receipt=null;Exception failure=null;
                    try{receipt=snapshot.read();}catch(Exception unavailable){failure=unavailable;}
                    var received=receipt;var error=failure;
                    if(!closed)try{Bukkit.getScheduler().runTask(plugin,()->complete(key,g,epoch,changed,received,error));}catch(RuntimeException disabled){/* plugin teardown */}
                });
            }catch(RuntimeException unavailable){g.inFlight=false;block(key,g,changed,overflow,unavailable);}
        }
    }
    private void complete(String key,Group g,long epoch,Set<NativeRawNeighborOperation.Position> changed,NativeLiveRawNeighborIngress.Receipt receipt,Exception failure){
        if(closed)return;owner();if(groups.get(key)!=g)return;g.inFlight=false;
        // Real source changes after snapshot invalidate the result. Re-read
        // only the union of pending raw positions; never publish stale maps.
        if(g.epoch!=epoch){for(var p:changed)remember(g,p);schedule();return;}
        try{
            if(failure!=null)throw failure;
            g.publish.publish(key,g.cache,receipt);
            if(g.cache.revision()!=receipt.delta().revision())throw new IllegalStateException("Native source cache not committed by publisher");
        }catch(Exception unavailable){block(key,g,changed,false,unavailable);}
    }
    private void block(String key,Group g,Set<NativeRawNeighborOperation.Position> changed,boolean overflow,Exception unavailable){
        g.blocked=true;for(var p:changed)remember(g,p);g.overflow|=overflow;
        // Preserve the currently owned raw maps while the compiler requalifies.
        try{g.rebind.request(key,g.overflow?g.required:Set.copyOf(g.pending),unavailable);}catch(RuntimeException callback){plugin.getLogger().warning("Native source raw rebind callback failed for "+key+": "+callback);}
    }
    @Override public void close(){if(closed)return;owner();for(String group:List.copyOf(groups.keySet()))release(group);DisplayCarriers.unbindRawVisibility(this);closed=true;if(scheduled!=null)scheduled.cancel();scheduled=null;rawRead.shutdownNow();groups.clear();interest.clear();roots.clear();}
}
