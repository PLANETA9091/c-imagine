package dev.cim.f2v;

import com.google.gson.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.*;

/** Trusted locally compiler-pinned original source render data schema.
 * Source-provided class/field text is never used for target reflection. */
public final class NativeBehaviorRenderFieldCatalog {
    public record Field(String alias,String declaringClass,String declaringClassSHA256,String field,String descriptor){}
    public record Capability(String key,String nativeBlockEntityType,String runtimeClass,String runtimeClassSHA256,
                             String originalProgramClass,String originalProgramSHA256,Map<String,Field> fields) {
        public Capability {fields=Map.copyOf(fields);}
    }
    private final String hash;
    private final NativeBehaviorIngress.Scope scope;
    private final Map<String,Capability> capabilities;
    private NativeBehaviorRenderFieldCatalog(String hash,NativeBehaviorIngress.Scope scope,Map<String,Capability> capabilities){
        this.hash=hash;this.scope=scope;this.capabilities=Map.copyOf(capabilities);
    }
    public String sha256(){return hash;}
    public int count(){return capabilities.size();}
    NativeBehaviorIngress.Scope scope(){return scope;}
    public Capability capability(String key){
        Capability result=capabilities.get(key);if(result==null)throw new IllegalArgumentException("Unregistered original render-field capability");return result;
    }
    public static NativeBehaviorRenderFieldCatalog load(byte[] authoredCatalog,String expectedSHA256,NativeBehaviorSourceRegistry source){
        if(authoredCatalog==null||authoredCatalog.length>4*1024*1024||!digest(expectedSHA256)||!expectedSHA256.equals(hash(authoredCatalog)))
            throw new IllegalArgumentException("Unverified original render-field catalog");
        var root=JsonParser.parseString(new String(authoredCatalog,StandardCharsets.UTF_8)).getAsJsonObject();
        var scope=source.scope();
        if(!"cim.native-source-render-field-catalog.v1".equals(root.get("schema").getAsString())
             ||!scope.registrySha().equals(root.get("registrySHA256").getAsString())
             ||!scope.resourceSha().equals(root.get("resourceGenerationSHA256").getAsString()))
            throw new IllegalArgumentException("Original source render-field catalog generation mismatch");
        var capabilityRows=root.getAsJsonArray("capabilities");if(capabilityRows.size()<1||capabilityRows.size()>4096)throw new IllegalArgumentException("Original source render-field capability extent");
        var result=new HashMap<String,Capability>();
        for(var c:capabilityRows){
            JsonObject row=c.getAsJsonObject();String key=text(row,"capabilityKey"),type=text(row,"nativeBlockEntityType"),
                runtime=text(row,"runtimeClass"),runtimeSha=text(row,"runtimeClassSHA256"),
                program=text(row,"originalProgramClass"),programSha=text(row,"originalProgramSHA256");
            if(!digest(runtimeSha)||!digest(programSha))throw new IllegalArgumentException("Unverified original native class identity");
            var fields=row.getAsJsonArray("fields");if(fields.size()<1||fields.size()>1024)throw new IllegalArgumentException("Original render-field catalog extent");
            var byAlias=new HashMap<String,Field>();
            for(var f:fields){
                var data=f.getAsJsonObject();String alias=text(data,"alias"),descriptor=text(data,"descriptor"),owner=text(data,"declaringClass"),
                    ownerSha=text(data,"declaringClassSHA256"),name=text(data,"field");
                if(!digest(ownerSha)||width(descriptor)==0||byAlias.put(alias,new Field(alias,owner,ownerSha,name,descriptor))!=null)
                    throw new IllegalArgumentException("Invalid duplicate original primitive field");
            }
            if(result.put(key,new Capability(key,type,runtime,runtimeSha,program,programSha,byAlias))!=null)
                throw new IllegalArgumentException("Duplicate original source render-field capability");
        }
        return new NativeBehaviorRenderFieldCatalog(expectedSHA256,scope,result);
    }
    static int width(String descriptor){return switch(descriptor){case "Z"->1;case "B"->2;case "S"->4;case "I","F"->8;case "J","D"->16;default->0;};}
    static void validateBits(String descriptor,String bits){
        if(width(descriptor)==0||bits.length()!=width(descriptor)||!bits.matches("[0-9a-f]+")||descriptor.equals("Z")&&!(bits.equals("0")||bits.equals("1")))
            throw new IllegalArgumentException("Native original primitive bits");
    }
    void checkSourceInfo(JsonObject info){
        scope.check(info);
        if(!hash.equals(info.get("renderFieldCatalogSHA256").getAsString())||info.get("renderFieldCapabilityCount").getAsInt()!=count())
            throw new IllegalArgumentException("Original source dynamic field catalog mismatch");
    }
    static String text(JsonObject row,String field){String v=row.get(field).getAsString();if(v.isBlank()||v.length()>512||v.indexOf('\t')>=0||v.indexOf('\n')>=0||v.indexOf('\r')>=0)throw new IllegalArgumentException("Invalid source field identity");return v;}
    private static boolean digest(String s){return s!=null&&s.matches("[0-9a-f]{64}");}
    private static String hash(byte[] bytes){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
}
