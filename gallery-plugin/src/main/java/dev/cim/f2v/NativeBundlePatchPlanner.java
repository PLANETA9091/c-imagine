package dev.cim.f2v;
import java.util.*;
import java.util.function.Function;

/** A stock packet bundle has a hard native packet-count limit. Coalesce only
 * when necessary, without selecting models or changing any original raw byte.
 * Every affected native map still commits once in one coherent bundle. */
public final class NativeBundlePatchPlanner {
 private NativeBundlePatchPlanner(){}
 private record Choice(int index,int saved,int extra,int x,int y,int width,int height){}
 public static List<NativeRenderPageSession.Delta> fit(List<NativeRenderPageSession.Delta> deltas,int limit,Function<String,NativeRenderPageSession.Patch> before){
  if(limit<1||deltas.size()>limit)throw new IllegalArgumentException("Original source cohort exceeds native map bundle capacity");
  long total=deltas.stream().mapToLong(d->d.patches().size()).sum();if(total<=limit)return List.copyOf(deltas);
  List<Choice> choices=new ArrayList<>();for(int i=0;i<deltas.size();i++){var d=deltas.get(i);if(d.patches().size()<2)continue;int l=128,t=128,r=0,b=0,bytes=0;
   for(var p:d.patches()){l=Math.min(l,p.x());t=Math.min(t,p.y());r=Math.max(r,p.x()+p.width());b=Math.max(b,p.y()+p.height());bytes+=p.width()*p.height();}
   int w=r-l,h=b-t;choices.add(new Choice(i,d.patches().size()-1,w*h-bytes,l,t,w,h));}
  // Cheapest extra bytes per removed packet first; integer comparison avoids
  // floating point and gives deterministic ties by original cohort order.
  choices.sort((a,b)->{int cmp=Long.compare((long)a.extra*b.saved,(long)b.extra*a.saved);return cmp!=0?cmp:Integer.compare(a.index,b.index);});
  var out=new ArrayList<>(deltas);for(var c:choices){if(total<=limit)break;var d=deltas.get(c.index);var full=before.apply(d.key());if(full.x()!=0||full.y()!=0||full.width()!=128||full.height()!=128)throw new IllegalArgumentException("Exact native source before-page extent");byte[] old=full.colors(),raw=new byte[c.width*c.height];
   for(int y=0;y<c.height;y++)System.arraycopy(old,(c.y+y)*128+c.x,raw,y*c.width,c.width);
   for(var p:d.patches()){byte[] data=p.colors();for(int y=0;y<p.height();y++)System.arraycopy(data,y*p.width(),raw,(p.y()-c.y+y)*c.width+p.x()-c.x,p.width());}
   var patch=new NativeRenderPageSession.Patch(c.x,c.y,c.width,c.height,raw);out.set(c.index,new NativeRenderPageSession.Delta(d.key(),d.mapId(),d.priorRevision(),d.nextRevision(),List.of(patch)));total-=c.saved;
  }
  if(total>limit)throw new IllegalStateException("No coherent native source bundle possible");return List.copyOf(out);
 }
}
