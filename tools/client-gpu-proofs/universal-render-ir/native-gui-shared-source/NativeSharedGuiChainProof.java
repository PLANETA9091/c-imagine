import java.nio.file.*;import com.google.gson.*;import com.mojang.serialization.JsonOps;import net.minecraft.client.renderer.PostChainConfig;
public class NativeSharedGuiChainProof{
 static PostChainConfig load(String path)throws Exception{var c=PostChainConfig.CODEC.parse(JsonOps.INSTANCE,JsonParser.parseString(Files.readString(Path.of(path)))).getOrThrow();var rt=PostChainConfig.CODEC.parse(JsonOps.INSTANCE,PostChainConfig.CODEC.encodeStart(JsonOps.INSTANCE,c).getOrThrow()).getOrThrow();if(!rt.equals(c))throw new AssertionError("native post codec");return c;}
 public static void main(String[] args)throws Exception{var p=load(args[0]);var b=load(args[1]);var n=load(args[2]);if(p.passes().size()!=4||n.passes().size()!=6||b.passes().size()!=10)throw new AssertionError("four-panel six-native-blur ten-combined");if(!b.passes().subList(0,2).equals(p.passes().subList(0,2))||!b.passes().subList(8,10).equals(p.passes().subList(2,4)))throw new AssertionError("raw extraction before source blur, exact original GUI compositor after blur");
 for(int i=0;i<6;i++){var a=n.passes().get(i);var z=b.passes().get(i+2);if(!a.vertexShaderId().equals(z.vertexShaderId())||!a.fragmentShaderId().equals(z.fragmentShaderId())||!a.inputs().equals(z.inputs())||!a.outputTarget().equals(z.outputTarget()))throw new AssertionError("native original stock blur route");}
 System.out.println("PASS source program session native 4-pass panel, stock 6-pass original blur, optional combined 10-pass: extract raw before native blur, same original native shader/edges, composite after.");
 }
}
