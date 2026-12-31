package dev.cim.renderir;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import java.util.*;
import java.util.function.Predicate;

/** Original 1.21.1 mod runtime raw scene source authority.
 * This is not a renderer. Read only already-loaded authoritative source world
 * cells on the owner thread; no source client renderer, model selection, mesh
 * generation, final colors, GPU, forced chunks or filesystem handoff.
 * Engine native block/light/BE mutation hooks call markDirty for resident tiles.
 * Source world/scene lifetime + generation must be bound by the caller.
 */
public final class NativeSceneRawAuthority {
 public record Identity(UUID world,UUID scene,String sourceRegistryGeneration) {
  public Identity {Objects.requireNonNull(world);Objects.requireNonNull(scene);if(sourceRegistryGeneration==null||sourceRegistryGeneration.isBlank())throw new IllegalArgumentException("source registry identity");}
 }
 public record Cell(int x,int y,int z){}
 public record Raw(int opticalWord,int propertiesWord,int shadeBits){
  public static Raw unknown(){return new Raw(0,0,0);}
  public boolean known(){return (opticalWord&0x1ffff)!=0;}
 }
 public record Change(Cell pos,Raw facts){}
 public record Delta(Identity identity,long sourceEpoch,List<Change> changed){
  public Delta {changed=List.copyOf(changed);}
 }
 private final Identity identity;
 private final Thread sourceOwner;
 private final Map<Cell,Raw> resident=new HashMap<>();
 private final LinkedHashSet<Cell> dirty=new LinkedHashSet<>();
 private final int cap;
 private long epoch;
 public NativeSceneRawAuthority(Identity identity,Thread sourceOwner,int residentCap){
  this.identity=Objects.requireNonNull(identity);this.sourceOwner=Objects.requireNonNull(sourceOwner);
  if(residentCap<=0||residentCap>1_000_000)throw new IllegalArgumentException("raw source capacity");this.cap=residentCap;
 }
 private void sourceThread(){if(Thread.currentThread()!=sourceOwner)throw new IllegalStateException("source raw authority outside native owner thread");}
 private static Raw read(BlockAndTintGetter source,Cell c,Predicate<BlockPos> sourceLoaded){
  BlockPos p=new BlockPos(c.x,c.y,c.z);
  if(!sourceLoaded.test(p))return Raw.unknown();
  var f=NativeOpticalContextFacts.cell(source,p,sourceLoaded);
  if(f.nativeStatePlusOne()<=0||f.nativeStatePlusOne()>0x1ffff)throw new IllegalStateException("source registry exceeds raw wire state domain");
  int optical=f.nativeStatePlusOne()|(f.sky()<<17)|(f.block()<<21);
  int properties=f.lightBlock()|(f.lightEmission()<<4)|(f.flags()<<8);
  return new Raw(optical,properties,f.shadeBrightnessBits());
 }
 /** Subscribe a loaded source halo/scene tile. Unknown is explicit rather than
  * fake air. Subscription and initial generation are separate from block edits. */
 public void subscribe(Collection<Cell> requested){
  sourceThread();
  if(requested.size()>cap)throw new IllegalArgumentException("source query capacity");
  Set<Cell> next=new HashSet<>(resident.keySet());next.addAll(requested);
  if(next.size()>cap)throw new IllegalStateException("source resident tile capacity; partition/rebind");
  for(Cell c:requested){resident.putIfAbsent(c,Raw.unknown());dirty.add(c);}
 }
 /** Source-native mutation hooks send actual positions, including light-only
  * updates. A change outside resident query scope does not create a new tile. */
 public void markDirty(Cell c){sourceThread();if(resident.containsKey(c))dirty.add(c);}
 public void markDirty(Collection<Cell> changed){sourceThread();for(Cell c:changed)markDirty(c);}
 public void unsubscribe(Collection<Cell> retired){sourceThread();for(Cell c:retired){resident.remove(c);dirty.remove(c);}}
 /** Collect a single actual source owner-thread delta. Read all dirty facts
  * first; failed reads do not partially mutate last known resident state.
  * Unknown due to unload is emitted explicitly, never fabricated.
  */
 public Delta drain(BlockAndTintGetter source,Predicate<BlockPos> sourceLoaded,int maxRead){
  sourceThread();Objects.requireNonNull(source);Objects.requireNonNull(sourceLoaded);
  if(maxRead<1||maxRead>cap)throw new IllegalArgumentException("source read budget");
  if(dirty.size()>maxRead)throw new IllegalStateException("atomic source dirty cohort above read budget; partition independent tiles or rebind, never publish a partial scene");
  ArrayList<Cell> keys=new ArrayList<>(dirty);
  if(keys.isEmpty())return new Delta(identity,epoch,List.of());
  // Stable spatial order for deterministic wire dictionaries; no renderer data.
  keys.sort(Comparator.comparingInt(Cell::y).thenComparingInt(Cell::z).thenComparingInt(Cell::x));
  ArrayList<Change> changes=new ArrayList<>();
  for(Cell c:keys){Raw current=read(source,c,sourceLoaded);if(!Objects.equals(current,resident.get(c)))changes.add(new Change(c,current));}
  if(!changes.isEmpty()){
   if(epoch==0xffffffffL)throw new IllegalStateException("source epoch exhausted; explicit lifetime generation rebind");
   ++epoch;for(Change c:changes)resident.put(c.pos,c.facts);
  }
  dirty.removeAll(keys);
  return new Delta(identity,epoch,changes);
 }
 public int pending(){sourceThread();return dirty.size();}
}
