package dev.cim.f2v;
import org.bukkit.World;import org.bukkit.plugin.Plugin;import java.io.IOException;import java.util.*;import java.util.concurrent.*;import java.util.function.Supplier;
/** One immutable exact native source context/light receipt seeds a raw tile.
 * No per-model geometry queries. All subsequent accepted geometry mutations
 * use source commit data rather than resampling the original renderer. */
final class NativeRawInitialTile{
 static CompletableFuture<FastRawBatchPlanner.FastTilePage> prepare(Plugin plugin,World world,OwnerRawTileGate.Tile tile,UUID sourceSession,long committedSequence,long rawEpoch,Supplier<Map<String,String>> carrierKeys,OwnerRawContextGate gate,OwnerRawPagePlanner packer){
  if(committedSequence<0)return CompletableFuture.failedFuture(new IOException("invalid source state generation"));
  return OwnerRawPaperContextSnapshot.prepare(plugin,world,tile,sourceSession,carrierKeys,gate).thenApply(prepared->{
   if(!prepared.gate().eligible()||prepared.facts().size()!=1728)throw new CompletionException(new IOException("exact initial source physical/context receipt refused: "+prepared.gate().reason()));
   var packed=packer.prepare(tile,prepared,null,rawEpoch);if(!packed.eligible())throw new CompletionException(new IOException(packed.fallbackReason()));
   long lr=prepared.gate().revisions().values().stream().mapToLong(OwnerRawTileGate.Revision::light).max().orElseThrow();
   return new FastRawBatchPlanner.FastTilePage(packed.page(),prepared.facts(),prepared.gate().raw(),committedSequence,lr,FastRawBatchPlanner.Lighting.EXACT,0);
  });
 }
}
