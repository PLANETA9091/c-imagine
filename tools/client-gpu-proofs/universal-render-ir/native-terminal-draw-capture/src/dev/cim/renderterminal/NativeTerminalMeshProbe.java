package dev.cim.renderterminal;
import java.util.*;
import java.util.function.*;
import net.neoforged.fml.common.Mod;
/** Opt-in private source hook only. Actual source scopes are supplied by
 * original engine boundary observers; no scope is inferred from a mod ID. */
@Mod("cim_native_terminal_mesh_probe")
public final class NativeTerminalMeshProbe {
 public NativeTerminalMeshProbe(){if(NativeTerminalMeshCapture.configured()){
    Function<Map<String,Object>,AutoCloseable> trustedSourceScope=row->NativeTerminalMeshCapture.beginScope(new NativeTerminalMeshCapture.Identity(UUID.fromString((String)row.get("sourceLifetime")),(String)row.get("sourceRegistrySHA256"),(String)row.get("resourceGenerationSHA256"),((Number)row.get("sourceEpoch")).longValue(),(String)row.get("sourceKind"),(String)row.get("sourceKey")));
    System.getProperties().put("cim.nativeTerminalMeshScope.v1",trustedSourceScope);
    System.getProperties().put("cim.nativeTerminalMeshIdle.v1",(BooleanSupplier)NativeTerminalMeshCapture::receiptIdle);
    System.getProperties().put("cim.nativeTerminalMeshRefused.v1",(BooleanSupplier)NativeTerminalMeshCapture::refused);
 }}
}
