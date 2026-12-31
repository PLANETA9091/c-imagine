package dev.cim.animationproof;
import com.google.gson.Gson;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.inventory.InventoryMenu;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL45;
import java.nio.*;
import java.nio.file.*;
import java.lang.reflect.*;
import java.security.MessageDigest;
import java.util.*;
/** Read-only actual original native atlas ticker and same-thread GPU pixel
 * witness. No synthetic source frame or world edits. All native animated
 * source sprite instances discovered, not a per-mod fixture. */
@Mod("cim_native_lighting_fixture")
public final class NativeSourceAnimationTickerProof {
 static final Gson JSON=new Gson();final String output=System.getProperty("cim.nativeAnimationTickerProof");Path out;long last=Long.MIN_VALUE;int snapshots;boolean done;
 private static Field fld(Class<?> k,String n)throws Exception{Field f=k.getDeclaredField(n);f.setAccessible(true);return f;}
 private static String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 private static void must(boolean b,String m){if(!b)throw new IllegalStateException(m);}
 public NativeSourceAnimationTickerProof(){if(output!=null&&net.neoforged.fml.loading.FMLEnvironment.dist.isClient())NeoForge.EVENT_BUS.addListener(this::frame);}
 private byte[] read(TextureAtlas atlas,TextureAtlasSprite s)throws Exception{
  int w=s.contents().width(),h=s.contents().height();ByteBuffer buf=ByteBuffer.allocateDirect(w*h*4);int align=GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT),row=GL11.glGetInteger(GL12.GL_PACK_ROW_LENGTH),sx=GL11.glGetInteger(GL12.GL_PACK_SKIP_PIXELS),sy=GL11.glGetInteger(GL12.GL_PACK_SKIP_ROWS);try{GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT,1);GL11.glPixelStorei(GL12.GL_PACK_ROW_LENGTH,0);GL11.glPixelStorei(GL12.GL_PACK_SKIP_PIXELS,0);GL11.glPixelStorei(GL12.GL_PACK_SKIP_ROWS,0);GL45.glGetTextureSubImage(atlas.getId(),0,s.getX(),s.getY(),0,w,h,1,GL11.GL_RGBA,GL11.GL_UNSIGNED_BYTE,buf);must(GL11.glGetError()==GL11.GL_NO_ERROR,"actual native texture readback GL error");byte[] b=new byte[w*h*4];buf.get(b);return b;}finally{GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT,align);GL11.glPixelStorei(GL12.GL_PACK_ROW_LENGTH,row);GL11.glPixelStorei(GL12.GL_PACK_SKIP_PIXELS,sx);GL11.glPixelStorei(GL12.GL_PACK_SKIP_ROWS,sy);}
 }
 private void frame(RenderFrameEvent.Post ev){if(done||output==null)return;Minecraft mc=Minecraft.getInstance();if(mc.level==null||mc.player==null||mc.getOverlay()!=null||!RenderSystem.isOnRenderThread())return;try{
  long time=mc.level.getGameTime();if(time==last)return;last=time;TextureAtlas atlas=mc.getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS);var tickers=(List<?>)fld(TextureAtlas.class,"animatedTextures").get(atlas);if(tickers.isEmpty())return;
  if(out==null){out=Path.of(output).toAbsolutePath();Files.createDirectory(out);Files.createDirectory(out.resolve("pixels"));}
  List<Map<String,Object>> rows=new ArrayList<>();Set<String> names=new HashSet<>();int unsupported=0;
  for(Object wrapper:tickers){Map<String,Object> r=new LinkedHashMap<>();r.put("nativeWrapper",wrapper.getClass().getName());if(!wrapper.getClass().getName().equals("net.minecraft.client.renderer.texture.TextureAtlasSprite$1")){r.put("refusal","unsupported original wrapper");rows.add(r);unsupported++;continue;}
   TextureAtlasSprite sprite=(TextureAtlasSprite)fld(wrapper.getClass(),"this$0").get(wrapper);String name=sprite.contents().name().toString();must(names.add(name),"duplicate native animated sprite ticker");r.put("sourceSprite",name);r.put("sourceAtlas",sprite.atlasLocation().toString());Object ticker=fld(wrapper.getClass(),"val$spriteticker").get(wrapper);r.put("nativeTicker",ticker.getClass().getName());if(!ticker.getClass().getName().equals("net.minecraft.client.renderer.texture.SpriteContents$Ticker")){r.put("refusal","unsupported native source ticker");rows.add(r);unsupported++;continue;}
   Object anim=fld(ticker.getClass(),"animationInfo").get(ticker);int frame=fld(ticker.getClass(),"frame").getInt(ticker),sub=fld(ticker.getClass(),"subFrame").getInt(ticker);List<?> frames=(List<?>)fld(anim.getClass(),"frames").get(anim);must(frame>=0&&frame<frames.size(),"native source frame outside list");var nativeSeq=new ArrayList<Map<String,Integer>>();for(Object o:frames)nativeSeq.add(Map.of("index",fld(o.getClass(),"index").getInt(o),"time",fld(o.getClass(),"time").getInt(o)));must(sub>=0&&sub<nativeSeq.get(frame).get("time"),"native source subframe outside duration");
   r.put("sourceFramePosition",frame);r.put("sourceSubFrame",sub);r.put("sourceNativeSequence",nativeSeq);r.put("sourceInterpolate",fld(anim.getClass(),"interpolateFrames").getBoolean(anim));r.put("sourceFrameRowSize",fld(anim.getClass(),"frameRowSize").getInt(anim));r.put("sourceFrameSize",List.of(sprite.contents().width(),sprite.contents().height()));r.put("sourceOriginalSheetSha256",sha(sprite.contents().getOriginalImage().asByteArray()));byte[] pixels=read(atlas,sprite);String hash=sha(pixels);Path file=out.resolve("pixels").resolve(hash+".rgba");if(!Files.exists(file))Files.write(file,pixels,StandardOpenOption.CREATE_NEW);r.put("actualSourceGpuAtlasFrameSha256",hash);r.put("actualSourceGpuAtlasFrameBytes",pixels.length);r.put("actualSourceAtlasOrigin",List.of(sprite.getX(),sprite.getY()));rows.add(r);
  }
  Map<String,Object> snapshot=new LinkedHashMap<>();snapshot.put("sourceWorldGameTime",time);snapshot.put("sourceClientPartialTickF32Bits",Float.floatToRawIntBits(ev.getPartialTick().getGameTimeDeltaPartialTick(true)));snapshot.put("nativeTickerCount",tickers.size());snapshot.put("unsupported",unsupported);snapshot.put("actualSourceRows",rows);snapshot.put("sourceWorldModified",false);Files.writeString(out.resolve(String.format("frame-%02d.json",snapshots)),JSON.toJson(snapshot),StandardOpenOption.CREATE_NEW);snapshots++;
  if(snapshots>=8){Files.writeString(out.resolve("complete.json"),JSON.toJson(Map.of("actualSourceNativeReadback",true,"snapshots",snapshots,"nativeTickerCount",tickers.size(),"sourceWorldModified",false)),StandardOpenOption.CREATE_NEW);done=true;}
 }catch(Throwable failure){done=true;try{if(out==null){out=Path.of(output);Files.createDirectory(out);}Files.writeString(out.resolve("failure.txt"),failure.toString());}catch(Exception ignored){}org.slf4j.LoggerFactory.getLogger("cim-source-animation-proof").error("source native animation ticker proof failed",failure);}}
}
