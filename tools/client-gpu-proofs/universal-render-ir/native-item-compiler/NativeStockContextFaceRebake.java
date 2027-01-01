import com.google.gson.*;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.client.resources.model.cuboid.*;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.renderer.block.dispatch.ModelState;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.resources.Identifier;
import org.joml.Vector3fc;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
public class NativeStockContextFaceRebake {
 static class Sprite extends TextureAtlasSprite { Sprite(Identifier id,NativeImage im){super(Identifier.withDefaultNamespace("textures/atlas/items.png"),new SpriteContents(id,new FrameSize(im.getWidth(),im.getHeight()),im),2048,2048,0,0,0);} }
 static final ModelBaker.Interner INTERN=new ModelBaker.Interner(){public Vector3fc vector(Vector3fc x){return x;}public BakedQuad.MaterialInfo materialInfo(BakedQuad.MaterialInfo x){return x;}};
 static final ModelState MODEL=new ModelState(){};
 static float f(JsonArray a,int i){return Float.intBitsToFloat((int)a.get(i).getAsLong());}
 static String s(JsonObject j,String k){return j.get(k).getAsString();}
 // Generic native geometry entry, reusable by ordinary stock block leaf compiler.
 public static BakedQuad rebakeFace(CuboidModelElement element, net.minecraft.core.Direction dir,TextureAtlasSprite sprite,boolean force) {
   var face=element.faces().get(dir);var material=BakedQuad.MaterialInfo.of(new Material.Baked(sprite,force),sprite.transparency(),face.tintIndex(),element.shadeDirectionOverride(),element.lightEmission());if(material.tintIndex()!=face.tintIndex()||material.lightEmission()!=element.lightEmission())throw new IllegalStateException("native material fields");
   return FaceBakery.bakeQuad(INTERN,element.from(),element.to(),face.uvs(),face.rotation(),material,dir,MODEL,element.rotation());
 }
 public static void main(String[] args) throws Exception {
  SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
  var source=new HashMap<Integer,List<JsonObject>>();for(String l:Files.readAllLines(Path.of(args[1]))) {var j=JsonParser.parseString(l).getAsJsonObject();if(s(j,"kind").equals("actualOriginalItemSuccessfulQuadInput"))source.computeIfAbsent(j.get("sourceContextLifetimeLocal").getAsInt(),x->new ArrayList<>()).add(j);}
  var receipt=JsonParser.parseString(Files.readString(Path.of(args[2]))).getAsJsonObject();int models=0,faces=0,vertices=0,sourceLayerMapped=0,positionMismatch=0,uvMismatch=0;double maxPos=0,maxUV=0;var sprites=new HashMap<String,Sprite>();var perModel=new JsonArray();
  try(var z=new ZipFile(args[0])) {for(var r:receipt.getAsJsonArray("sourceContextsDetailed")){
    var j=r.getAsJsonObject();if(!j.get("candidate").getAsBoolean())continue;var n=s(j,"nativeStockModel");var raw=source.get(j.get("sourceContextLifetimeLocal").getAsInt());
    String data=new String(z.getInputStream(z.getEntry(n)).readAllBytes(),StandardCharsets.UTF_8);var doc=JsonParser.parseString(data).getAsJsonObject();var model=CuboidModel.fromStream(new StringReader(data));var geom=(UnbakedCuboidGeometry)model.geometry();if(geom.elements().size()!=raw.size())throw new IllegalStateException("native quad count " +n);
    int mp=0,mu=0;
    for(int q=0;q<raw.size();q++){
     var element=geom.elements().get(q);var er=element.faces().entrySet().iterator().next();var original=raw.get(q);var face=er.getValue();var dir=er.getKey();var texture=doc.getAsJsonObject("textures").get(face.texture().substring(1));boolean force=texture.isJsonObject()&&texture.getAsJsonObject().get("force_translucent").getAsBoolean();String tex=texture.isJsonObject()?s(texture.getAsJsonObject(),"sprite"):texture.getAsString();Sprite sprite=sprites.get(tex);if(sprite==null){String pn="assets/"+tex.replace(":","/textures/")+".png";var image=NativeImage.read(z.getInputStream(z.getEntry(pn)));sprite=new Sprite(Identifier.parse(tex),image);sprites.put(tex,sprite);}
     // Exact original source metadata force flag was captured in the compiler's ordered source receipt.
     var meta=j.getAsJsonArray("sourceQuadRecords").get(q).getAsJsonObject();if(force!=meta.get("targetNativeMaterialForceTranslucent").getAsBoolean())throw new IllegalStateException("native material force flag");
     var baked=rebakeFace(element,dir,sprite,force);sourceLayerMapped++;if(baked.direction()!=dir)throw new IllegalStateException("native winding direction "+n);
     var packed=original.getAsJsonArray("sourceRawBakedQuadVertices");var bounds=original.getAsJsonArray("actualOriginalAtlasBoundsF32Bits");float ou0=f(bounds,0),ov0=f(bounds,1),ou1=f(bounds,2),ov1=f(bounds,3);
     for(int v=0;v<4;v++){var p=baked.position(v);int i=-1;double best=1.e10;for(int a=0;a<4;a++){double e=Math.max(Math.abs(p.x()-f(packed,a*8)),Math.max(Math.abs(p.y()-f(packed,a*8+1)),Math.abs(p.z()-f(packed,a*8+2))));if(e<best){best=e;i=a;}}maxPos=Math.max(maxPos,best);if(best>1.e-7){positionMismatch++;mp++;}float u=(UVPair.unpackU(baked.packedUV(v))-sprite.getU0())/(sprite.getU1()-sprite.getU0()), vv=(UVPair.unpackV(baked.packedUV(v))-sprite.getV0())/(sprite.getV1()-sprite.getV0());float su=(f(packed,i*8+4)-ou0)/(ou1-ou0),sv=(f(packed,i*8+5)-ov0)/(ov1-ov0);double err=Math.max(Math.abs(u-su),Math.abs(vv-sv));maxUV=Math.max(maxUV,err);if(err>1.e-6){uvMismatch++;mu++;}vertices++;}faces++;
    }
    var o=new JsonObject();o.addProperty("model",n);o.addProperty("sourceQuads",raw.size());o.addProperty("positionMismatch",mp);o.addProperty("localUVMismatch",mu);perModel.add(o);models++;
   }}finally{sprites.values().forEach(Sprite::close);}
  var o=new JsonObject();o.addProperty("nativeTargetModelRebake",models);o.addProperty("nativeTargetFaces",faces);o.addProperty("nativeTargetVertices",vertices);o.addProperty("nativeMaterialFieldsMapped",sourceLayerMapped);o.addProperty("positionMismatch",positionMismatch);o.addProperty("localUVMismatch",uvMismatch);o.addProperty("maxPositionError",maxPos);o.addProperty("maxLocalUVError",maxUV);o.addProperty("nativeTargetVisualAuthority",false);o.add("perModel",perModel);Files.writeString(Path.of(args[3]),o.toString());System.out.println(o);if(positionMismatch!=0||uvMismatch!=0)throw new IllegalStateException("native source/stock rebake residuals");
 }
}
