package dev.cim.nativeentity;
import java.lang.reflect.*;
import java.util.*;
import java.security.*;
import java.io.*;

/** Bounded, read-only generic raw original source entity structured field capture.
 * Caller must provide authorized actual source entity and fields; no object graph walk,
 * no user data, no invoking model/renderer or native mutating methods.
 */
public final class NativeEntityStructuredInput {
 private NativeEntityStructuredInput(){}
 private static Object bits(Object value){
  if(value instanceof Float v)return Float.floatToRawIntBits(v);
  if(value instanceof Double v)return Double.doubleToRawLongBits(v);
  if(value instanceof Character c)return (int)c.charValue();
  return value;
 }
 private static String classSHA(Class<?> c)throws Exception {
  String n="/"+c.getName().replace('.','/')+".class";
  try(InputStream s=c.getResourceAsStream(n)){
   if(s==null)throw new IOException("missing actual original loaded class resource "+n);
   byte[] b=s.readNBytes(1024*1024+1);if(b.length==0||b.length>1024*1024)throw new IOException("bounded original class resource");
   return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));
  }
 }
 public static Optional<Map<String,Object>> capture(Field sourceField,Object sourceEntity)throws Exception{return capture(sourceField,sourceEntity,false);}
 /** Call only inside original native renderer-thread source snapshot. */
 public static Optional<Map<String,Object>> capture(Field sourceField,Object sourceEntity,boolean synchronizedSourceSnapshot)throws Exception {
  if(Modifier.isStatic(sourceField.getModifiers())||!sourceField.getDeclaringClass().isInstance(sourceEntity))return Optional.empty();
  Class<?> declared=sourceField.getType();
  if(declared.isPrimitive()||declared.isEnum()||declared==String.class)return Optional.empty();
  String key=sourceField.getDeclaringClass().getName()+"."+sourceField.getName();
  if(declared.isArray()){
   Class<?> primitive=declared.getComponentType();if(!primitive.isPrimitive())return Optional.empty();
   if(!sourceField.trySetAccessible())return Optional.empty();Object v=sourceField.get(sourceEntity);if(v==null||v.getClass()!=declared)return Optional.empty();
   int n=Array.getLength(v);if(n>64)return Optional.empty();
   ArrayList<Object> values=new ArrayList<>(n);for(int i=0;i<n;i++)values.add(bits(Array.get(v,i)));
   return Optional.of(Map.of("sourceField",key,"sourceDeclaredType",declared.getName(),"sourceDeclaringClassSHA256",classSHA(sourceField.getDeclaringClass()),"kind","bounded-native-primitive-array","componentType",primitive.getName(),"rawValues",values));
  }
  // Inspect declared field class shape only before reading actual field object.
  // Never descend into maps, arbitrary object graphs, or reflected user records.
  if(declared.getSuperclass()!=Object.class||declared.getName().startsWith("java."))return Optional.empty();
  List<Field> fields=new ArrayList<>();boolean immutable=true;
  for(Field f:declared.getDeclaredFields())if(!Modifier.isStatic(f.getModifiers())){
   if(!f.getType().isPrimitive())return Optional.empty();if(!Modifier.isFinal(f.getModifiers()))immutable=false;fields.add(f);
  }
  if(fields.isEmpty()||fields.size()>16||!immutable&&!synchronizedSourceSnapshot)return Optional.empty();
  if(!sourceField.trySetAccessible())return Optional.empty();Object v=sourceField.get(sourceEntity);if(v==null||v.getClass()!=declared)return Optional.empty();
  TreeMap<String,Object> values=new TreeMap<>();TreeMap<String,String> types=new TreeMap<>();
  for(Field f:fields){if(!f.trySetAccessible())return Optional.empty();values.put(f.getName(),bits(f.get(v)));types.put(f.getName(),f.getType().getName());}
  return Optional.of(Map.of("sourceField",key,"sourceDeclaredType",declared.getName(),"sourceDeclaringClassSHA256",classSHA(sourceField.getDeclaringClass()),"sourceValueClassSHA256",classSHA(declared),"kind",immutable?"native-immutable-primitive-value":"native-render-thread-primitive-snapshot","rawValues",values,"primitiveTypes",types));
 }
}
