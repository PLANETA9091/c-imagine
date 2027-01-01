package dev.cim.f2v;

import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.function.Function;

/** Read-only source-runtime registry census, explicitly prewarm on a bounded
 * worker before an exact source renderer generation is admitted. No per-edit
 * registry scans, no guessed ID remapping from different mod installations. */
public final class NativeRenderRegistryFingerprint {
    private final String runtimeSHA256;private final List<String> byNativeId;private final Map<String,Integer> ids;
    private NativeRenderRegistryFingerprint(String digest,List<String> rows,Map<String,Integer> ids){this.runtimeSHA256=digest;byNativeId=List.copyOf(rows);this.ids=Map.copyOf(ids);}
    public String runtimeSHA256(){return runtimeSHA256;}public int count(){return byNativeId.size();}
    public String canonical(int nativeId){return byNativeId.get(nativeId);}
    public int nativeId(String canonical){Integer value=ids.get(canonical);if(value==null)throw new IllegalArgumentException("Unknown original source state");return value;}
    public List<String> states(){return byNativeId;}
    public static NativeRenderRegistryFingerprint readCurrentSource(){if(org.bukkit.Bukkit.isPrimaryThread())throw new IllegalStateException("Source registry census requires background worker");var fn=LiveBridge.entry();if(fn==null)throw new IllegalStateException("Original source registry bridge unavailable");return read(()->LiveBridge.entry()==fn,fn);}
    private static NativeRenderRegistryFingerprint read(java.util.function.BooleanSupplier lifetime,Function<String,String> fn){
        try{
            var digest=MessageDigest.getInstance("SHA-256");var names=new ArrayList<String>();var ids=new HashMap<String,Integer>();String expected="-";int total=-1;
            while(total<0||names.size()<total){
                if(!lifetime.getAsBoolean())throw new IllegalStateException("Original source registry lifetime changed");
                int current=names.size();String raw=fn.apply("native-render-registry-page\t"+current+"\t2048\t"+expected);if(raw==null||raw.length()>8_388_608||!raw.startsWith("{"))throw new IllegalStateException("Original source registry page refused");var j=JsonParser.parseString(raw).getAsJsonObject();
                if(!"cim-native-source-render-registry-page-v1".equals(j.get("schema").getAsString())||!"SHA-256 UTF8 ascending decimalId TAB canonical LF".equals(j.get("digestAlgorithm").getAsString())||j.get("offset").getAsInt()!=current)throw new IllegalArgumentException("Foreign source registry page");
                if(total<0){total=j.get("total").getAsInt();expected=j.get("nativeRegistrySHA256").getAsString();if(total<1||total>131071||!expected.matches("[0-9a-f]{64}"))throw new IllegalArgumentException("Original registry extent");}
                if(total!=j.get("total").getAsInt()||!expected.equals(j.get("nativeRegistrySHA256").getAsString()))throw new IllegalArgumentException("Original source registry generation changed");
                var rows=j.getAsJsonArray("states");if(rows.size()!=Math.min(2048,total-current))throw new IllegalArgumentException("Incomplete original registry page");
                for(var value:rows){var row=value.getAsJsonObject();int id=names.size();String canonical=row.get("state").getAsString();if(row.get("nativeStateId").getAsInt()!=id||canonical.isBlank()||canonical.indexOf('\t')>=0||canonical.indexOf('\n')>=0||ids.putIfAbsent(canonical,id)!=null)throw new IllegalArgumentException("Original source registry rows not unique/dense");names.add(canonical);digest.update((id+"\t"+canonical+"\n").getBytes(StandardCharsets.UTF_8));}
            }
            if(!lifetime.getAsBoolean()||!expected.equals(HexFormat.of().formatHex(digest.digest())))throw new IllegalArgumentException("Original source registry fingerprint mismatch");return new NativeRenderRegistryFingerprint(expected,names,ids);
        }catch(NoSuchAlgorithmException e){throw new AssertionError(e);}
    }
}
