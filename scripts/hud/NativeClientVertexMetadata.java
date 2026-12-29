import com.google.gson.*;
import java.nio.file.*;
import net.minecraft.client.renderer.FaceInfo;
import net.minecraft.core.Direction;
import net.minecraft.client.resources.model.cuboid.CuboidRotation;
import org.joml.Vector3f;

/** The actual target 26.3 native cuboid vertex selection and rotation, used to
 * write per-corner local-space metadata. No assumed block center from world
 * coordinate rounding (that breaks for meshes crossing block boundaries). */
public final class NativeClientVertexMetadata {
    static Vector3f vector(JsonArray a) { return new Vector3f(a.get(0).getAsFloat(),a.get(1).getAsFloat(),a.get(2).getAsFloat()); }
    public static void main(String[] args) throws Exception {
        var root=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonObject();
        var result=new JsonArray();
        for(var e:root.getAsJsonArray("elements")) {
            var element=e.getAsJsonObject();
            var from=vector(element.getAsJsonArray("from"));var to=vector(element.getAsJsonArray("to"));
            var rotation=element.getAsJsonObject("rotation");
            var origin=vector(rotation.getAsJsonArray("origin")).div(16f);
            var nativeRot=new CuboidRotation(origin,new CuboidRotation.EulerXYZRotation(rotation.get("x").getAsFloat(),rotation.get("y").getAsFloat(),rotation.get("z").getAsFloat()),false);
            if(element.getAsJsonObject("faces").size()!=1||!element.getAsJsonObject("faces").has("south"))throw new IllegalArgumentException("Unsupported target face schema");
            var positions=new JsonArray();
            for(int i=0;i<4;i++) {
                var v=FaceInfo.fromFacing(Direction.SOUTH).getVertexInfo(i).select(from,to).div(16f);
                nativeRot.transform().transformPosition(v.sub(origin)).add(origin);
                var a=new JsonArray();a.add(v.x);a.add(v.y);a.add(v.z);positions.add(a);
            }
            result.add(positions);
        }
        Files.writeString(Path.of(args[1]),result.toString());
        System.out.println("Actual target native face geometry: "+result.size()+" faces");
    }
}
