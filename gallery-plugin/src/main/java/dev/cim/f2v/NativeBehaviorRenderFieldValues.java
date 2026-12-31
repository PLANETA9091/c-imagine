package dev.cim.f2v;
import com.google.gson.*;
import java.util.*;

/** Primitive source data decoder for a compiler-admitted renderer program.
 * Values are raw bit patterns; no target field reflection, angle evaluation,
 * interpolation, final model transform, or source geometry selection. */
public final class NativeBehaviorRenderFieldValues {
    private record Raw(String descriptor,String bits){}
    private final NativeBehaviorRenderFieldCatalog.Capability capability;
    private final Map<String,Raw> values;
    private NativeBehaviorRenderFieldValues(NativeBehaviorRenderFieldCatalog.Capability capability,Map<String,Raw> values){this.capability=capability;this.values=Map.copyOf(values);}
    public static NativeBehaviorRenderFieldValues fromDelta(JsonObject delta,NativeBehaviorRenderFieldCatalog pinned){
        if(delta.get("retired").getAsBoolean())throw new IllegalArgumentException("Retired original native render field subscription");
        var capability=pinned.capability(delta.get("capabilityKey").getAsString());var tuple=delta.getAsJsonArray("rawFieldTuple");
        if(tuple.size()!=capability.fields().size())throw new IllegalArgumentException("Incomplete original raw field tuple");
        var map=new HashMap<String,Raw>();
        for(var item:tuple){
            var v=item.getAsJsonObject();String alias=v.get("alias").getAsString(),desc=v.get("descriptor").getAsString(),bits=v.get("rawBits").getAsString();
            var field=capability.fields().get(alias);
            if(field==null||!desc.equals(field.descriptor())||map.put(alias,new Raw(desc,bits))!=null)throw new IllegalArgumentException("Unregistered original native primitive");
            NativeBehaviorRenderFieldCatalog.validateBits(desc,bits);
        }
        return new NativeBehaviorRenderFieldValues(capability,map);
    }
    public NativeBehaviorRenderFieldCatalog.Capability capability(){return capability;}
    private Raw raw(String alias){var v=values.get(alias);if(v==null)throw new IllegalArgumentException("Unknown source field alias");return v;}
    /** Original native bit order, low 32 bits then high 32 bits for J/D. */
    public long[] words(String alias){
        Raw r=raw(alias);long bits=Long.parseUnsignedLong(r.bits,16);
        return r.descriptor.equals("J")||r.descriptor.equals("D")?new long[]{bits&0xffffffffL,bits>>>32}:new long[]{bits&0xffffffffL};
    }
    public int f32Bits(String alias){
        Raw r=raw(alias);if(!"F".equals(r.descriptor))throw new IllegalArgumentException("Original source field is not F32");
        return (int)Long.parseUnsignedLong(r.bits,16);
    }
    public float finiteF32(String alias){float v=Float.intBitsToFloat(f32Bits(alias));if(!Float.isFinite(v))throw new IllegalArgumentException("Unadmitted non-finite original render scalar");return v;}
}
