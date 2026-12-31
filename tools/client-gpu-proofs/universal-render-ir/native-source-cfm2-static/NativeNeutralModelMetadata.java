package dev.cim.nativelightingfixture;
import com.google.gson.*;
import java.util.*;
import java.lang.reflect.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
/** Original complete neutral native BakedQuad resource metadata query.
 * ONLY source classes with an admitted original source static bucket getter
 * are queried. No Block.shouldRenderFace, world tint, AO calculation or
 * final rendering. Source BakedQuad metadata is exact native resource input.
 * Source resource object identity observed across private generation only. */
public final class NativeNeutralModelMetadata{
 final IdentityHashMap<Object,Integer> ids=new IdentityHashMap<>();
 int identity(Object x){if(x==null)return -1;var id=ids.get(x);if(id!=null)return id;if(ids.size()>=4096)throw new IllegalStateException("source model resource object cap");int n=ids.size();ids.put(x,n);return n;}
 static void need(boolean b,String m){if(!b)throw new IllegalArgumentException(m);}
 static List<Integer> ints(int[] xs){return Arrays.stream(xs).boxed().toList();}
 static Field field(BakedModel m,String sourceName)throws Exception{
    int i=sourceName.lastIndexOf('#');String owner=sourceName.substring(0,i),f=sourceName.substring(i+1);
    need(m.getClass().getName().equals(owner),"source static neutral model field receiver mismatch");
    Field x=m.getClass().getDeclaredField(f);need(x.trySetAccessible()&&Modifier.isFinal(x.getModifiers()),"source static neutral bucket resource field unavailable");return x;
 }
 Map<String,Object> quad(BakedQuad q,Direction bucket,String layer){
    var sp=q.getSprite();var r=new LinkedHashMap<String,Object>();
    r.put("layer",layer);r.put("bucket",bucket==null?"unculled":bucket.getName());r.put("face",q.getDirection().getName());r.put("shade",q.isShade());r.put("quadHasAO",q.hasAmbientOcclusion());r.put("tintIndex",q.getTintIndex());r.put("sprite",sp.contents().name().toString());
    r.put("rawPackedVertices",ints(q.getVertices()));r.put("atlasBoundsBits",List.of(Float.floatToRawIntBits(sp.getU0()),Float.floatToRawIntBits(sp.getV0()),Float.floatToRawIntBits(sp.getU1()),Float.floatToRawIntBits(sp.getV1())));r.put("sourceQuadResourceIdentity",identity(q));return r;
 }
 Map<String,Object> query(BakedModel m,BlockState s,ModelData md,long seed,List<?> general,Map<?,?> faces)throws Exception{
    var out=new ArrayList<Map<String,Object>>();var dirs=new ArrayList<Direction>(Arrays.asList(Direction.values()));dirs.add(null);
    for(RenderType layer:m.getRenderTypes(s,RandomSource.create(seed),md)){
       String n=layer.toString();var qrows=new ArrayList<Map<String,Object>>();
       for(Direction d:dirs){
          // This is a raw resource read, not current-world visibility.
          var quads=m.getQuads(s,d,RandomSource.create(seed),md,layer);
          need(quads==(d==null?general:faces.get(d)),"source neutral static bucket must return actual original source list identity");
          need(quads!=null&&quads.size()<=256,"source native neutral quad list missing/cap");
          for(BakedQuad q:quads)qrows.add(quad(q,d,n));
       }
       out.add(Map.of("layer",n,"nativeModelAmbientTriState",m.useAmbientOcclusion(s,md,layer).name(),"nativeNeutralBakedQuads",qrows));
    }
    need(out.size()>0&&out.size()<=4,"source neutral native layer bound");
    return Map.of("nativeLayers",out,"modelAmbientOcclusion",m.useAmbientOcclusion());
 }
 static String sourceClassHash(Class<?> c)throws Exception{
    try(var in=c.getResourceAsStream("/"+c.getName().replace('.','/')+".class")){
      if(in==null)throw new IllegalArgumentException("source native model class resource missing");
      return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(in.readAllBytes()));
    }
 }
 public Map<String,Object> capture(Minecraft mc,BlockPos pos,BlockState state,JsonArray plans)throws Exception{
    BakedModel m=mc.getBlockRenderer().getBlockModel(state);
    // For ordinary root models, read the actual original native model data.
    // The overload below also lets original wrapper discovery supply each
    // actual child resource object without pretending it is the root model.
    ModelData md=m.getModelData(mc.level,pos,state,mc.level.getModelDataManager().getAt(pos));
    return captureModel(m,state,md,plans,state.getSeed(pos));
 }
 public Map<String,Object> captureModel(BakedModel m,BlockState state,ModelData md,JsonArray plans,long actualSeed)throws Exception{
    String name=m.getClass().getName(),hash=sourceClassHash(m.getClass());JsonObject selected=null;
    for(var el:plans){var p=el.getAsJsonObject();if(p.get("sourceRuntimeModelClass").getAsString().equals(name)&&p.get("sourceModelClassSha256").getAsString().equals(hash)){need(selected==null,"duplicate source static model proof");selected=p;}}
    if(selected==null)return Map.of("nativeStateId",Block.BLOCK_STATE_REGISTRY.getId(state),"runtimeModelClass",name,"sourceNeutralMetadataRefusal","unadmitted original source contextual/seeded model");
    need(selected.get("neutralGeometryDependsOnlyOnBucketAndResource").getAsBoolean()&&selected.get("originalSourceWorldAndRandomIgnored").getAsBoolean(),"unqualified source static bucket proof");
    Object u=field(m,selected.get("unculledField").getAsString()).get(m),c=field(m,selected.get("culledField").getAsString()).get(m);
    need(u!=null&&u.getClass()==ArrayList.class&&c!=null&&c.getClass()==EnumMap.class,"source mutable resource list/map type mismatch");
    List<?> general=(List<?>)u;Map<?,?> faces=(Map<?,?>)c;
    need(faces.size()==6&&faces.keySet().containsAll(Arrays.asList(Direction.values())),"source native full direction bucket map");
    need(md!=null&&md.getProperties().isEmpty(),"source child model data not known static neutral");
    long[] seeds={0L,-33674130277896L,actualSeed};
    var first=query(m,state,md,seeds[0],general,faces);
    for(int i=1;i<seeds.length;i++)need(first.equals(query(m,state,md,seeds[i],general,faces)),"actual source native neutral resource/seed mismatch");
    var lists=new TreeMap<String,Integer>();for(var d:Direction.values())lists.put(d.getName(),identity(faces.get(d)));
    var out=new LinkedHashMap<String,Object>();out.put("nativeStateId",Block.BLOCK_STATE_REGISTRY.getId(state));out.put("runtimeModelClass",name);out.put("sourceModelClassSha256",hash);out.put("modelResourceIdentity",identity(m));out.put("unculledBucketResourceIdentity",identity(u));out.put("culledMapResourceIdentity",identity(c));out.put("directionBucketResourceIdentities",lists);out.put("neutralResourceThreeSeedExact",true);out.put("sourceNativeSeedControls",Arrays.stream(seeds).mapToObj(Long::toString).toList());out.putAll(first);out.put("sourceWorldVisibilityApplied",false);out.put("sourceWorldLightingComputed",false);out.put("sourceGenerationInvarianceProven",false);return out;
 }
}
