package dev.cim.nativelightingfixture;
import java.util.*;
import java.lang.reflect.*;
import java.io.*;
import java.security.*;
import net.minecraft.client.resources.model.BakedModel;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
/** Read-only source runtime witness of actual model class/field instance types
 * and original derived model values. No derived value becomes a raw client
 * input, and class resource hashes are not transformed-bytecode attestation. */
final class RuntimeModelIdentity {
 static String hash(Class<?> c){try(var in=c.getResourceAsStream("/"+c.getName().replace('.','/')+".class")){return in==null?"unavailable":HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(in.readAllBytes()));}catch(Throwable e){return "unavailable";}}
 static List<Field> fields(Class<?> c){var r=new ArrayList<Field>();for(var h=c;h!=null&&h!=Object.class;h=h.getSuperclass())r.addAll(Arrays.asList(h.getDeclaredFields()));r.sort(Comparator.comparing(f->f.getDeclaringClass().getName()+"#"+f.getName()));return r;}
 static Map<String,Object> identity(Class<?> c){var r=new LinkedHashMap<String,Object>();r.put("runtimeClass",c.getName());r.put("sourceClassResourceSha256",hash(c));var h=new ArrayList<String>();for(var x=c;x!=null;x=x.getSuperclass())h.add(x.getName());r.put("runtimeClassHierarchy",h);return r;}
 static Object typed(Object x,int depth,IdentityHashMap<Object,Boolean> seen){
   if(x==null)return Map.of("valueType","null");
   if(x instanceof Boolean||x instanceof Byte||x instanceof Short||x instanceof Integer||x instanceof Long)return Map.of("valueType",x.getClass().getName(),"value",x.toString());
   if(x instanceof Float f)return Map.of("valueType","f32","rawBits",Integer.toUnsignedString(Float.floatToRawIntBits(f)));
   if(x instanceof Double f)return Map.of("valueType","f64","rawBits",Long.toUnsignedString(Double.doubleToRawLongBits(f)));
   if(x instanceof Enum<?> e)return Map.of("valueType","enum","class",e.getDeclaringClass().getName(),"constant",e.name());
   if(x instanceof String s&&s.length()<=4096)return Map.of("valueType","string","value",s);
   Class<?> c=x.getClass();var r=new LinkedHashMap<String,Object>(identity(c));
   if(c.isArray()){int n=Array.getLength(x);if(n>64||depth<=0){r.put("valueType","unknown-array");return r;}var v=new ArrayList<Object>();for(int i=0;i<n;i++)v.add(typed(Array.get(x,i),depth-1,seen));r.put("valueType","array");r.put("values",v);return r;}
   if(depth<=0||seen.put(x,true)!=null){r.put("valueType","opaque-runtime-object");return r;}
   // Derived model values composed solely of a bounded record's primitive/
   // enum/array fields are observable output witnesses, not raw facts.
   var fs=new LinkedHashMap<String,Object>();for(Field f:fields(c)){if(Modifier.isStatic(f.getModifiers())||f.isSynthetic())continue;if(fs.size()>=24){r.put("truncated",true);break;}try{if(!f.trySetAccessible())throw new IllegalAccessException();Object v=f.get(x);Class<?> t=f.getType();if(t.isPrimitive()||t.isEnum()||t.isArray()||v instanceof String)fs.put(f.getDeclaringClass().getName()+"#"+f.getName(),typed(v,depth-1,seen));else if(v!=null)fs.put(f.getDeclaringClass().getName()+"#"+f.getName(),Map.of("valueType","opaque-runtime-object","runtimeClass",v.getClass().getName(),"sourceClassResourceSha256",hash(v.getClass())));}catch(Throwable e){fs.put(f.getDeclaringClass().getName()+"#"+f.getName(),Map.of("valueType","unknown-field"));}}
   r.put("valueType","record-observation");r.put("fields",fs);return r;
 }
 static Map<String,Object> model(BakedModel model,ModelData md){
   var r=new LinkedHashMap<String,Object>(identity(model.getClass()));var runtimeFields=new LinkedHashMap<String,Object>();var keys=new IdentityHashMap<Object,String>();
   for(Field f:fields(model.getClass())){if(f.isSynthetic())continue;try{if(!f.trySetAccessible())continue;boolean st=Modifier.isStatic(f.getModifiers());if(st&&!ModelProperty.class.isAssignableFrom(f.getType()))continue;Object v=f.get(st?null:model);String id=f.getDeclaringClass().getName()+"#"+f.getName();if(st&&v instanceof ModelProperty<?>){keys.put(v,id);continue;}if(v!=null&&runtimeFields.size()<64)runtimeFields.put(id,identity(v.getClass()));}catch(Throwable ignored){}}
   var vals=new ArrayList<Map<String,Object>>();for(ModelProperty<?> k:md.getProperties()){var p=new LinkedHashMap<String,Object>();p.put("sourcePropertyField",keys.getOrDefault(k,"UNKNOWN"));p.put("derivedValue",typed(md.get(k),3,new IdentityHashMap<>()));vals.add(p);}
   r.put("runtimeInstanceFields",runtimeFields);r.put("derivedModelDataProperties",vals);r.put("sourceDerivedOutputOnly",true);return r;
 }
}
