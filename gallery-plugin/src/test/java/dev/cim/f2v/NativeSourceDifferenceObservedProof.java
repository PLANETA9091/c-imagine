package dev.cim.f2v;
import java.util.*;

/** Compare the prior two-pass full source scan with the fused checked
 * row-difference implementation on genuine original source transitions. */
public class NativeSourceDifferenceObservedProof {
 record Pair(byte[] before,byte[] after,BitSet mutable,int start,int end){}
 record Rect(int x0,int y0,int x1,int y1){int cost(){return (x1-x0)*(y1-y0)+12;}Rect union(Rect b){return new Rect(Math.min(x0,b.x0),Math.min(y0,b.y0),Math.max(x1,b.x1),Math.max(y1,b.y1));}}
 record Old(int changed,int observed,List<NativeRenderPageSession.Patch> patches){}
 static BitSet bits(int[] ranges){var b=new BitSet(16384);for(int i=0;i<ranges.length;i+=2)b.set(ranges[i],ranges[i+1]);return b;}
 static Old old(Pair a){int changed=0,observed=0;for(int i=0;i<16384;i++)if(a.before[i]!=a.after[i]){if(!a.mutable.get(i))throw new IllegalArgumentException();changed++;if(i>=a.start&&i<a.end)observed++;}
  List<Rect> rows=new ArrayList<>();Rect all=null;
  for(int y=0;y<128;y++){int min=128,max=-1,base=y*128;for(int x=0;x<128;x++)if(a.before[base+x]!=a.after[base+x]){min=Math.min(min,x);max=x;}if(max<0)continue;var row=new Rect(min,y,max+1,y+1);all=all==null?row:all.union(row);if(!rows.isEmpty()){var prior=rows.getLast();var merged=prior.union(row);if(merged.cost()<=prior.cost()+row.cost()){rows.set(rows.size()-1,merged);continue;}}rows.add(row);}
  if(all==null)return new Old(0,0,List.of());if(all.cost()<=rows.stream().mapToInt(Rect::cost).sum())rows=List.of(all);
  List<NativeRenderPageSession.Patch> out=new ArrayList<>();for(var r:rows){int w=r.x1-r.x0,h=r.y1-r.y0;byte[] b=new byte[w*h];for(int y=0;y<h;y++)System.arraycopy(a.after,(r.y0+y)*128+r.x0,b,y*w,w);out.add(new NativeRenderPageSession.Patch(r.x0,r.y0,w,h,b));}return new Old(changed,observed,List.copyOf(out));}
 static NativeRenderPageSession.Difference current(Pair p){return NativeRenderPageSession.checkedDifference(p.before,p.after,p.mutable,p.start,p.end);}
 static volatile int sink;
 static long bench(List<Pair> pairs,boolean fast){long start=System.nanoTime();int z=0;for(int n=0;n<6;n++)for(var p:pairs){if(fast){var x=current(p);z+=x.changed()+x.patches().size();}else{var x=old(p);z+=x.changed()+x.patches().size();}}sink=z;return System.nanoTime()-start;}
 public static void main(String[] args)throws Exception{
  var actors=NativeOriginalSceneCohortObservedProof.load(Arrays.copyOfRange(args,0,3));var ct=NativeGikConnectedContextCohortObservedProof.load(Arrays.copyOfRange(args,3,5));List<Pair> pairs=new ArrayList<>();
  for(int n=1;n<6;n++){
   Map<String,NativeOriginalSceneCohort.Page> before=new HashMap<>();for(var i:actors.frames().get(n-1))before.put(i.key(),i.page());
   for(var i:actors.frames().get(n)){var a=before.get(i.key());pairs.add(new Pair(a.snapshot(),i.page().snapshot(),bits(a.mutableRanges()),-1,-1));}
  }
  for(int n=1;n<5;n++){var a=ct.frames().get(n-1).frame();var b=ct.frames().get(n).frame();int h=a.expected().rawHaloOffset();pairs.add(new Pair(a.snapshot(),b.snapshot(),bits(a.mutableRanges()),h,h+125));}
  int patches=0,bytes=0;for(var p:pairs){var a=old(p);var b=current(p);if(a.changed()!=b.changed()||a.observed()!=b.observed()||a.patches().size()!=b.patches().size())throw new AssertionError("diff changed count/extent");for(int i=0;i<a.patches().size();i++){var x=a.patches().get(i);var y=b.patches().get(i);if(x.x()!=y.x()||x.y()!=y.y()||x.width()!=y.width()||x.height()!=y.height()||!Arrays.equals(x.colors(),y.colors()))throw new AssertionError("diff changed original rectangle bytes");patches++;bytes+=x.colors().length;}}
  var first=pairs.getFirst();byte[] bad=first.after.clone();int immutable=first.mutable.nextClearBit(0);bad[immutable]^=1;try{current(new Pair(first.before,bad,first.mutable,-1,-1));throw new AssertionError("immutable change admitted");}catch(IllegalArgumentException expected){}
  for(int i=0;i<5;i++){bench(pairs,false);bench(pairs,true);}long[] a=new long[13],b=new long[13];for(int i=0;i<a.length;i++){if((i&1)==0){a[i]=bench(pairs,false);b[i]=bench(pairs,true);}else{b[i]=bench(pairs,true);a[i]=bench(pairs,false);}}Arrays.sort(a);Arrays.sort(b);
  System.out.printf(Locale.ROOT,"PASS %d actual source page transitions, %d byte-exact rectangles (%d patch bytes), immutable corruption refused; median prior %.3fms vs fused %.3fms per 6x actual corpus (CPU-only %,.2fx). No FPS or native rendering claim.%n",pairs.size(),patches,bytes,a[6]/1e6,b[6]/1e6,(double)a[6]/b[6]);
 }
}
