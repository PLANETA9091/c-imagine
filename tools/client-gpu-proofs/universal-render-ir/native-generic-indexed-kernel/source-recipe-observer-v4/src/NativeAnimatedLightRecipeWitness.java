package dev.cim.nativelightingfixture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.GameRenderer;
import com.mojang.blaze3d.platform.NativeImage;
import java.nio.*;
import java.security.*;
import java.util.*;
/** QA-only read-only witness of actual native LightTexture update calls.
 * No invocation or mutation of native lighting; actual native method is sole
 * writer. Match last method-return palette to same-frame rendered palette. */
public final class NativeAnimatedLightRecipeWitness {
    private static Map<String,Object> pending,last;private static long serial;
    private static Throwable failure;
    static String pixels(NativeImage img)throws Exception{ByteBuffer b=ByteBuffer.allocate(16*16*4).order(ByteOrder.LITTLE_ENDIAN);for(int y=0;y<16;y++)for(int x=0;x<16;x++)b.putInt(img.getPixelRGBA(x,y));return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b.array()));}
    public static void pre(LightTexture actual,float partial){
        if(System.getProperty("cim.nativeLightingFixture")==null)return;pending=null;
        try{var refresh=LightTexture.class.getDeclaredField("updateLightTexture");refresh.setAccessible(true);if(!refresh.getBoolean(actual))return;Minecraft mc=Minecraft.getInstance();if(mc.level==null||mc.player==null)return;
        var l=mc.level;
        var flick=LightTexture.class.getDeclaredField("blockLightRedFlicker");flick.setAccessible(true);
        var gammaMethod=LightTexture.class.getDeclaredMethod("getDarknessGamma",float.class);gammaMethod.setAccessible(true);
        var pulseMethod=LightTexture.class.getDeclaredMethod("calculateDarknessScale",net.minecraft.world.entity.LivingEntity.class,float.class,float.class);pulseMethod.setAccessible(true);
        float darknessOpt=mc.options.darknessEffectScale().get().floatValue();
        float darknessGamma=(float)gammaMethod.invoke(actual,partial);
        float pulse=(float)pulseMethod.invoke(actual,mc.player,darknessGamma*darknessOpt,partial);
        var noOp=l.effects().getClass().getMethod("adjustLightmapColors",net.minecraft.client.multiplayer.ClientLevel.class,float.class,float.class,float.class,float.class,int.class,int.class,org.joml.Vector3f.class);
        boolean hasVision=mc.player.hasEffect(net.minecraft.world.effect.MobEffects.NIGHT_VISION);
        var m=new LinkedHashMap<String,Object>();
        m.put("sourcePartialTickBits",Float.floatToRawIntBits(partial));m.put("sourceEpoch",l.getGameTime());m.put("sourcePlayerTick",mc.player.tickCount);
        m.put("skyDarken",Float.floatToRawIntBits(l.getSkyDarken(1f)));m.put("skyFlashTicks",l.getSkyFlashTime());m.put("dimensionAmbient",Float.floatToRawIntBits(l.dimensionType().ambientLight()));m.put("forceBrightMap",l.effects().forceBrightLightmap());
        m.put("blockFlicker",Float.floatToRawIntBits(flick.getFloat(actual)));m.put("darknessOption",Float.floatToRawIntBits(darknessOpt));m.put("darknessGammaRaw",Float.floatToRawIntBits(darknessGamma));m.put("darknessPulseBeforeOption",Float.floatToRawIntBits(pulse));m.put("hasNightVision",hasVision);
        m.put("nightVisionScale",Float.floatToRawIntBits(hasVision?GameRenderer.getNightVisionScale(mc.player,partial):0f));m.put("waterVision",Float.floatToRawIntBits(mc.player.getWaterVision()));m.put("conduitPower",mc.player.hasEffect(net.minecraft.world.effect.MobEffects.CONDUIT_POWER));
        m.put("worldDarken",Float.floatToRawIntBits(mc.gameRenderer.getDarkenWorldAmount(partial)));m.put("gamma",Float.floatToRawIntBits(mc.options.gamma().get().floatValue()));m.put("nativeJomlFma",org.joml.Runtime.HAS_Math_fma);
        m.put("nativeDimensionHookDeclaringClass",noOp.getDeclaringClass().getName());m.put("nativeDimensionHookNoop",noOp.getDeclaringClass().getName().equals("net.neoforged.neoforge.client.extensions.IDimensionSpecialEffectsExtension"));

        m.put("sourceNativeLightUpdateSerial",++serial);pending=m;
        }catch(Throwable e){failure=e;pending=null;}
    }
    public static void post(LightTexture actual){
        if(pending==null)return;try{var field=LightTexture.class.getDeclaredField("lightPixels");field.setAccessible(true);var img=(NativeImage)field.get(actual);pending.put("sourceNativeUpdatePaletteRGBAHash",pixels(img));last=Map.copyOf(pending);}catch(Throwable e){failure=e;}finally{pending=null;}
    }
    /** Client frame capture waits for a genuine native update in the same
     * source epoch. Never invoke updateLightTexture to synthesize a receipt. */
    public static boolean readyForEpoch(long epoch){
        if(failure!=null)throw new IllegalStateException("source original LightTexture witness failed",failure);
        return last!=null&&Objects.equals(last.get("sourceEpoch"),epoch);
    }
    public static Map<String,Object> sameFrame(NativeImage actual)throws Exception{
        if(failure!=null)throw new IllegalStateException("source original LightTexture witness failed",failure);
        if(last==null)throw new IllegalStateException("source original LightTexture update witness missing");var m=new LinkedHashMap<String,Object>(last);String h=pixels(actual);if(!h.equals(m.get("sourceNativeUpdatePaletteRGBAHash")))throw new IllegalStateException("actual source render palette differs from witnessed original method return");m.put("sourceNativeFramePaletteRGBAHash",h);m.put("sourceNativeUpdateRecipeReadOnly",true);return m;
    }
}
