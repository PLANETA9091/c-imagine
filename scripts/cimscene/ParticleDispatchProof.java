import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelDispatcher;
import net.minecraft.client.renderer.block.dispatch.multipart.MultiPartModel;
import java.util.zip.ZipFile;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public class ParticleDispatchProof {
    static BlockStateModelDispatcher load(String path) throws Exception {
        try(var z=new ZipFile(path); var r=new InputStreamReader(z.getInputStream(z.getEntry("assets/minecraft/blockstates/sculk_vein.json")),StandardCharsets.UTF_8)) {
            return BlockStateModelDispatcher.CODEC.parse(JsonOps.INSTANCE,JsonParser.parseReader(r)).getOrThrow();
        }
    }
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var block=Blocks.SCULK_VEIN;
        var def=block.getStateDefinition();
        var stock=load(args[0]).instantiate(def,()->"source sculk vein");
        var old=load(args[1]).instantiate(def,()->"old sculk vein");
        var next=load(args[2]).instantiate(def,()->"new sculk vein");
        if(stock.size()!=128||old.size()!=128||next.size()!=128)throw new AssertionError("state count");
        var target=block.defaultBlockState();
        if(!(stock.get(target) instanceof MultiPartModel.Unbaked)||!(old.get(target) instanceof MultiPartModel.Unbaked)||next.get(target) instanceof MultiPartModel.Unbaked)throw new AssertionError("reserved dry model still shares particle material");
        int others=0;for(var state:def.getPossibleStates())if(state!=target){
            if(!(stock.get(state) instanceof MultiPartModel.Unbaked)||!(next.get(state) instanceof MultiPartModel.Unbaked))throw new AssertionError("legal state changed: "+state);
            others++;
        }
        System.out.println("NATIVE_DISPATCH_PASS target="+target+" old="+old.get(target).getClass().getName()+" new="+next.get(target).getClass().getName()+" unchanged_multipart="+others);
    }
}
