package dev.cim.f2v;
import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** One source-authenticated operation route for every original native state.
 * No source mod identifier switch, no server-selected geometry output.
 * Native leaf resources are candidates until actual source wrapper selection,
 * native target rebake and original context/material authority are proven. */
public final class NativeSourceGeometryRouteCatalog {
 public enum Kind{
  NATIVE_LEAF_CANDIDATES,GENERIC_ADVANCED_GEOMETRY,GENERIC_DYNAMIC_BE_OR_FLUID,NONMODEL_OR_UNBOUND;
  static Kind parse(String s){return switch(s){
   case "native_leaf_candidates_require_exact_original_root_selection"->NATIVE_LEAF_CANDIDATES;
   case "generic_advanced_source_geometry"->GENERIC_ADVANCED_GEOMETRY;
   case "generic_dynamic_BE_or_fluid_source_context"->GENERIC_DYNAMIC_BE_OR_FLUID;
   case "source_nonmodel_or_unbound_geometry"->NONMODEL_OR_UNBOUND;
   default->throw new IllegalArgumentException("Unknown source geometry route");};}
 }
 public record State(int originalId,String canonical,Kind route,String observedGeometry0,String observedGeometry1,String nativeLeaf0,String nativeLeaf1,boolean blockEntity,boolean fluid){
  public State{if(originalId<0||canonical==null||canonical.isBlank()||route==null)throw new IllegalArgumentException("Exact original source state required");}
 }
 public record LeafCandidate(int originalId,String geometrySHA256,String stockModel,boolean nativeWorldAdmissionVerified){}
 private final String sourceRegistrySHA256,sourceRouteSHA256;
 private final List<State> states;
 private NativeSourceGeometryRouteCatalog(String registry,String hash,List<State> rows){sourceRegistrySHA256=registry;sourceRouteSHA256=hash;states=List.copyOf(rows);}
 public static NativeSourceGeometryRouteCatalog load(Path index,String registry,String expectedIndexSHA256,int nativeCount)throws Exception{
  if(nativeCount<1||nativeCount>131071||!digest(registry)||!digest(expectedIndexSHA256)||Files.size(index)>128_000_000L)throw new IllegalArgumentException("Unqualified original source route generation");
  byte[] raw=Files.readAllBytes(index);if(!sha(raw).equals(expectedIndexSHA256))throw new IllegalArgumentException("Original route index digest");
  var states=new ArrayList<State>();Set<String> names=new HashSet<>();
  try(var reader=new java.io.BufferedReader(new java.io.StringReader(new String(raw,StandardCharsets.UTF_8)))){
   String line;while((line=reader.readLine())!=null){var j=JsonParser.parseString(line).getAsJsonObject();int id=j.get("nativeSourceStateId").getAsInt();String canonical=j.get("canonicalSourceState").getAsString();Kind kind=Kind.parse(j.get("genericRoute").getAsString());
    if(id!=states.size()||!names.add(canonical)||j.get("nativeTargetAdmission").getAsBoolean()||j.get("sourceSeedGlobalInvariantProven").getAsBoolean())throw new IllegalArgumentException("Incomplete/overclaimed native route index");
    String g0=optional(j,"sourceBaseGeometrySeed0"),g1=optional(j,"sourceBaseGeometrySeed1"),l0=optional(j,"candidateNativeLeaf0"),l1=optional(j,"candidateNativeLeaf1");
    if((g0!=null&&!digest(g0))||(g1!=null&&!digest(g1))||!leaf(g0,l0)||!leaf(g1,l1)||kind==Kind.NATIVE_LEAF_CANDIDATES&&(l0==null||l1==null))throw new IllegalArgumentException("Foreign original geometry resource");
    boolean be=j.get("sourceHasBlockEntity").getAsBoolean(),fluid=j.get("sourceHasFluid").getAsBoolean();
    if((be||fluid)&&kind!=Kind.GENERIC_DYNAMIC_BE_OR_FLUID)throw new IllegalArgumentException("Original dynamic layer route");
    states.add(new State(id,canonical,kind,g0,g1,l0,l1,be,fluid));
   }
  }
  if(states.size()!=nativeCount)throw new IllegalArgumentException("Incomplete source registry route index");
  return new NativeSourceGeometryRouteCatalog(registry,expectedIndexSHA256,states);
 }
 public String sourceRegistrySHA256(){return sourceRegistrySHA256;}public String sourceRouteSHA256(){return sourceRouteSHA256;}public int count(){return states.size();}
 public State state(int id,String canonical,String registry){
  if(!sourceRegistrySHA256.equals(registry)||id<0||id>=states.size())throw new IllegalArgumentException("Foreign source state generation");
  State s=states.get(id);if(!s.canonical.equals(canonical))throw new IllegalArgumentException("Original canonical source state mismatch");return s;
 }
 /** Caller supplies the actual original native selected resource identity,
  * not a guessed seed or the previous cached model. Unknown future native
  * output refuses and must fall back to source capture/generic operations. */
 public Optional<LeafCandidate> candidate(int id,String canonical,String registry,String observedOriginalGeometrySHA256){
  State s=state(id,canonical,registry);if(s.route!=Kind.NATIVE_LEAF_CANDIDATES||!digest(observedOriginalGeometrySHA256))return Optional.empty();
  String leaf=observedOriginalGeometrySHA256.equals(s.observedGeometry0)?s.nativeLeaf0:observedOriginalGeometrySHA256.equals(s.observedGeometry1)?s.nativeLeaf1:null;
  return leaf==null?Optional.empty():Optional.of(new LeafCandidate(id,observedOriginalGeometrySHA256,leaf,false));
 }
 private static boolean leaf(String geometry,String model){return model==null||geometry!=null&&model.equals("cim_native_leaf:block/"+geometry);}
 private static String optional(JsonObject j,String k){var v=j.get(k);return v==null||v.isJsonNull()?null:v.getAsString();}
 private static boolean digest(String s){return s!=null&&s.matches("[0-9a-f]{64}");}
 private static String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
}
