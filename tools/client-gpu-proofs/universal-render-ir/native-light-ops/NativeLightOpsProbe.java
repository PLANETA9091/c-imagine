import java.lang.reflect.*;
import java.util.*;
import java.io.*;
/** Actual installed source pure AO blend methods/table extraction only; no Minecraft bootstrap,
 * no world query fabricated, independent candidate integer and f32 math. */
public class NativeLightOpsProbe {
 static Field field(Class<?> c,String n)throws Exception{var f=c.getDeclaredField(n);f.setAccessible(true);return f;}
 static int rawBlend(int a,int b,int c,int d){return (((a==0?d:a)+(b==0?d:b)+(c==0?d:c)+d)>>2)&0xff00ff;}
 static int weighted(int[] q,float[] w){float sky=0,block=0;for(int i=0;i<4;i++){sky+=((q[i]>>16)&255)*w[i];block+=(q[i]&255)*w[i];}return (((int)sky&255)<<16)|((int)block&255);}
 static int packed(Random r){return (r.nextInt(16)*16<<16)|(r.nextInt(16)*16);}
 static String ints(int[]x){return Arrays.toString(x);}
 static String names(Object[] x){var a=new StringJoiner(",","[","]");for(Object v:x)a.add("\""+((Enum<?>)v).name().toLowerCase(Locale.ROOT)+"\"");return a.toString();}
 public static void main(String[] args)throws Exception{
  String base="net.minecraft.client.renderer.block.ModelBlockRenderer$";
  var c=Class.forName(base+"AmbientOcclusionFace");var ctor=c.getDeclaredConstructor();ctor.setAccessible(true);Object ao=ctor.newInstance();
  var m=c.getDeclaredMethod("blend",int.class,int.class,int.class,int.class);m.setAccessible(true);
  var mw=c.getDeclaredMethod("blend",int.class,int.class,int.class,int.class,float.class,float.class,float.class,float.class);mw.setAccessible(true);
  int n=0,wc=0;Random r=new Random(13039205L);
  try(var out=new PrintWriter(args[0],"UTF-8")){
   for(int i=0;i<4096;i++){
      int[] q=new int[]{packed(r),packed(r),packed(r),packed(r)};
      if((i&1)==0)q[i%4]=0;if((i&15)==0)q[3]=0;
      int nativeResult=(Integer)m.invoke(ao,q[0],q[1],q[2],q[3]);if(nativeResult!=rawBlend(q[0],q[1],q[2],q[3]))throw new AssertionError("unweighted blend");n++;
      // Arbitrary actual partial-cell interpolation coordinates. Match native float op order.
      float x=r.nextFloat(),y=r.nextFloat();float[] w={(1-x)*(1-y),x*(1-y),x*y,(1-x)*y};
      for(int k=0;k<4;k++)q[k]=rawBlend(packed(r),packed(r),packed(r),packed(r));
      int actual=(Integer)mw.invoke(ao,q[0],q[1],q[2],q[3],w[0],w[1],w[2],w[3]);
      if(actual!=weighted(q,w))throw new AssertionError("weighted blend");wc++;
      if(i<64)out.printf(Locale.ROOT,"{\"kind\":\"nativeWeightedBlend\",\"corner\":%s,\"weights\":%s,\"actualPackedUV2\":%d}%n",Arrays.toString(q),Arrays.toString(w),actual);
   }
   var adj=Class.forName(base+"AdjacencyInfo");var remap=Class.forName(base+"AmbientVertexRemap");var size=Class.forName(base+"SizeInfo");
   var sf=field(size,"shape");
   for(Object face:adj.getEnumConstants()){
     var name=((Enum<?>)face).name(); @SuppressWarnings({"rawtypes","unchecked"}) Object map=Enum.valueOf((Class)remap,name);
     Object[] dirs=(Object[])field(adj,"corners").get(face);
     int[][] weights=new int[4][8];int[] maps=new int[4];
     for(int i=0;i<4;i++){
       maps[i]=field(remap,"vert"+i).getInt(map);
       Object[] v=(Object[])field(adj,"vert"+i+"Weights").get(face);
       for(int j=0;j<8;j++)weights[i][j]=sf.getInt(v[j]);
     }
     var weightJSON=new StringJoiner(",","[","]");for(var v:weights)weightJSON.add(ints(v));
     boolean nonCubic=field(adj,"doNonCubicWeight").getBoolean(face);
     out.printf(Locale.ROOT,"{\"kind\":\"nativeAdjacency\",\"face\":\"%s\",\"directions\":%s,\"vertexRemap\":%s,\"weights\":%s,\"doNonCubicWeight\":%b}%n",name.toLowerCase(Locale.ROOT),names(dirs),ints(maps),weightJSON,nonCubic);
   }
   out.close();if(out.checkError())throw new IOException("receipt write");
  }
  System.out.printf(Locale.ROOT,"Original native AO pure blend: %d unweighted, %d weighted exact incl zero light and partial weights; actual source adjacency/vertex-remap/weight tables extracted. Synthetic source control values. No game/render.%n",n,wc);
 }
}
