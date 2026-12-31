package dev.cim.nativelightingfixture;
import com.google.gson.*;
import java.util.*;
import java.lang.reflect.*;
import java.lang.invoke.MethodType;
import java.nio.file.*;
import java.security.*;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
/** Read a statically discovered source-native shape resource. Original
 * source factory execution is an isolated construction oracle, not the
 * mutable original resource's actual generation identity. The live mode
 * reads the actual already-initialized resource and complete backing map;
 * caller must bind source generation and invalidate on changes. */
public final class NativeStaticShapeResourceFacts {
 static void need(boolean b,String m){if(!b)throw new IllegalArgumentException(m);}
 static String s(JsonObject p,String k){return p.get(k).getAsString();}
 static String sha(ClassLoader l,String n)throws Exception{
    // Match the source-native class resource witness in the transformed
    // NeoForge module loader, not a possibly shadowed generic classpath entry.
    Class<?> c=Class.forName(n.replace('/','.'),false,l);
    try(var is=c.getResourceAsStream("/"+n+".class")){if(is==null)throw new IllegalArgumentException("missing original source resource "+n);return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(is.readAllBytes()));}
 }
 static Class<?> type(JsonObject p,ClassLoader l)throws Exception{
    String n=s(p,"owner"),h=s(p,"sourceClassSha256");need(sha(l,n).equals(h),"source class SHA mismatch "+n);return Class.forName(n.replace('/','.'),false,l);
 }
 static Method method(JsonObject p,ClassLoader l)throws Exception{
    Class<?> c=type(p,l);var mt=MethodType.fromMethodDescriptorString(s(p,"descriptor"),l);Method m=c.getDeclaredMethod(s(p,"name"),mt.parameterArray());
    need(m.getReturnType()==mt.returnType()&&m.trySetAccessible(),"source method signature/access");return m;
 }
 static Field field(JsonObject p,ClassLoader l)throws Exception{
    var c=type(p,l);var f=c.getDeclaredField(s(p,"name"));need(f.getType().descriptorString().equals(s(p,"descriptor"))&&f.trySetAccessible(),"source field signature/access");return f;
 }
 static Object staticField(JsonObject p,ClassLoader l)throws Exception{var f=field(p,l);need(Modifier.isStatic(f.getModifiers())&&Modifier.isFinal(f.getModifiers()),"source static field not final");return f.get(null);}
 static Object enumValue(JsonObject p,ClassLoader l)throws Exception{var f=field(p,l);need(f.isEnumConstant(),"source resource selector is not enum constant");return staticField(p,l);}
 static String bits(double x){return Long.toUnsignedString(Double.doubleToRawLongBits(x));}
 public static List<List<String>> boxes(VoxelShape s){
    var a=new ArrayList<List<String>>();for(var b:s.toAabbs())a.add(List.of(bits(b.minX),bits(b.minY),bits(b.minZ),bits(b.maxX),bits(b.maxY),bits(b.maxZ)));a.sort(Comparator.comparing(x->String.join(",",x)));return a;
 }
 static Map<String,Object> shape(VoxelShape s){var faces=new TreeMap<String,Object>();for(var d:Direction.values())faces.put(d.getSerializedName(),boxes(net.minecraft.world.phys.shapes.Shapes.getFaceShape(s,d)));return Map.of("boxesBinary64Raw",boxes(s),"nativeFaceBoxes",faces);}
 public static Map<String,Object> capture(JsonObject plan,ClassLoader loader,boolean live)throws Exception{
    need(s(plan,"schema").equals("cim.native-constant-shape-resource-plan.v1"),"unknown source resource plan");
    for(var en:plan.entrySet())if(en.getValue().isJsonObject()){
       var row=en.getValue().getAsJsonObject();if(row.has("owner")&&row.has("sourceClassSha256"))need(sha(loader,s(row,"owner")).equals(s(row,"sourceClassSha256")),"source plan class mismatch");
    }
    Object resource;
    if(live)resource=staticField(plan.getAsJsonObject("sourceStaticResource"),loader);
    else{
       var args=plan.getAsJsonArray("boxRawDoubleBits");need(args.size()==6,"source original box arity");double den=Double.longBitsToDouble(plan.get("boxDivisorRawDoubleBits").getAsLong());need(Double.isFinite(den)&&den>0,"source denominator");
       Object[] box=new Object[6];for(int i=0;i<6;i++)box[i]=Double.longBitsToDouble(args.get(i).getAsLong())/den;
       var nativeBox=method(plan.getAsJsonObject("sourceNativeBoxFactory"),loader);need(Modifier.isStatic(nativeBox.getModifiers())&&nativeBox.getReturnType()==VoxelShape.class,"source native box method");
       var vox=(VoxelShape)nativeBox.invoke(null,box);var factory=method(plan.getAsJsonObject("sourceResourceFactory"),loader);need(Modifier.isStatic(factory.getModifiers()),"source factory not static");
       resource=factory.invoke(null,vox,enumValue(plan.getAsJsonObject("sourceFactoryArgument"),loader));
    }
    var lookup=method(plan.getAsJsonObject("sourceLookup"),loader);need(resource!=null&&resource.getClass()==lookup.getDeclaringClass(),"unknown original runtime resource dispatch");
    var selector=enumValue(plan.getAsJsonObject("sourceLookupArgument"),loader);var conv=method(plan.getAsJsonObject("sourceKeyConversion"),loader);
    need(Modifier.isStatic(conv.getModifiers())&&lookup.getReturnType()==VoxelShape.class,"shape lookup signature");
    Object key=conv.invoke(null,selector);need(key instanceof Enum<?>,"source native enum key required");
    var mf=field(plan.getAsJsonObject("sourceBackingMap"),loader);need(Modifier.isFinal(mf.getModifiers())&&!Modifier.isStatic(mf.getModifiers()),"source map descriptor");
    Object map=mf.get(resource);need(map instanceof Map<?,?>,"source backing map missing");
    var m=(Map<?,?>)map;need(m.size()<=64&&(m.getClass()==HashMap.class||m.getClass()==EnumMap.class||m.getClass()==IdentityHashMap.class),"unknown native map semantics");
    var entries=new TreeMap<String,Object>();
    for(var en:m.entrySet()){
       need(en.getKey() instanceof Enum<?> && en.getValue() instanceof VoxelShape,"unknown source map entry");
       var k=(Enum<?>)en.getKey();entries.put(k.getDeclaringClass().getName()+"#"+k.name(),shape((VoxelShape)en.getValue()));
    }
    var selected=(VoxelShape)lookup.invoke(resource,selector);
    need(selected!=null&&m.get(key)==selected,"source native selector does not return actual resource entry identity");
    var out=new LinkedHashMap<String,Object>();out.put("schema","cim.native-shape-resource-facts.v1");out.put("mode",live?"live-source-resource-read-only":"isolated-original-construction-expression");out.put("resourceClass",resource.getClass().getName());out.put("resourceIdentityHashWithinProcess",System.identityHashCode(resource));out.put("mapIdentityHashWithinProcess",System.identityHashCode(m));out.put("mapClass",m.getClass().getName());out.put("selectedEnumKey",((Enum<?>)key).getDeclaringClass().getName()+"#"+((Enum<?>)key).name());out.put("mapEntries",entries);out.put("selected",shape(selected));out.put("selectedIdentityExact",true);out.put("runtimeGenerationIdentityBound",false);out.put("generationInvarianceProven",false);out.put("sourceWorldInvoked",false);return out;
 }
 public static void main(String[] args)throws Exception{
    if(args.length!=2)throw new IllegalArgumentException("source plan.json output.json");
    var plans=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonArray();var out=new ArrayList<Object>();
    for(var p:plans)out.add(capture(p.getAsJsonObject(),NativeStaticShapeResourceFacts.class.getClassLoader(),false));
    Files.writeString(Path.of(args[1]),new GsonBuilder().setPrettyPrinting().create().toJson(out)+"\n");
 }
}
