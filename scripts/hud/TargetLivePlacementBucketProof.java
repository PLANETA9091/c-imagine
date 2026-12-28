import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.zip.ZipFile;
import net.minecraft.client.resources.model.cuboid.CuboidModel;
import net.minecraft.client.resources.model.cuboid.UnbakedCuboidGeometry;

/** Real target-native 26.3 codec: no claim about world lighting, cull or BE. */
public final class TargetLivePlacementBucketProof {
    public static void main(String[] args) throws Exception {
        var proof=JsonParser.parseString(Files.readString(Path.of(args[0]))).getAsJsonObject();
        int models=0,faces=0;
        try(var zip=new ZipFile(args[1])){
            for(var entry:proof.getAsJsonObject("models").entrySet()){
                var row=entry.getValue().getAsJsonObject();
                String ref=row.get("itemModel").getAsString();
                String[] parts=ref.split(":",2);
                String path="assets/"+parts[0]+"/models/"+parts[1]+".json";
                CuboidModel model;
                try(var r=new InputStreamReader(zip.getInputStream(zip.getEntry(path)),StandardCharsets.UTF_8)){
                    model=CuboidModel.fromStream(r);
                }
                if(!(model.geometry() instanceof UnbakedCuboidGeometry geometry))
                    throw new AssertionError("not native cuboid geometry: "+ref);
                if(geometry.elements().size()!=row.get("elements").getAsInt())
                    throw new AssertionError("source-to-target geometry count mismatch: "+ref);
                for(var element:geometry.elements()){
                    if(element.faces().size()!=1)throw new AssertionError("not exactly one target face: "+ref);
                    if(!element.from().isFinite()||!element.to().isFinite())
                        throw new AssertionError("nonfinite target geometry: "+ref);
                    faces+=element.faces().size();
                }
                models++;
            }
        }
        if(models==0||faces!=proof.get("sourceFaces").getAsInt())
            throw new AssertionError("native target face count");
        System.out.printf("TARGET_NATIVE_BUCKET_CODEC_PASS models=%d faces=%d%n",models,faces);
    }
}
