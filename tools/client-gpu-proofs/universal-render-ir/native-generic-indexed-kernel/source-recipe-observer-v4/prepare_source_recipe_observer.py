#!/usr/bin/env python3
"""Separate source-only fixture revision: existing actual native multi-root
source scene and already witnessed native LightTexture method callbacks. No
lighting mutation, no extra native method invocation for an output, no game."""
import pathlib,sys,shutil,hashlib,json
P=pathlib.Path; source=P(sys.argv[1]); witness=P(sys.argv[2]); out=P(sys.argv[3])
(out/'src').mkdir(exist_ok=True,parents=True);(out/'META-INF').mkdir(exist_ok=True)
sha=lambda p:hashlib.sha256(p.read_bytes()).hexdigest()
for p in (source/'v3-src').glob('*.java'):shutil.copy2(p,out/'src'/p.name)
for f in ('NativeAnimatedLightRecipeWitness.java','NativeAnimatedLightTextureMixin.java'):shutil.copy2(witness/'src'/f,out/'src'/f)
for f in ('cim.native.animated.light.witness.mixins.json','META-INF/neoforge.mods.toml'):shutil.copy2(witness/f,out/f)
# Use the actual same native method witness from the source actor fixture.
wfile=out/'src/NativeAnimatedLightRecipeWitness.java';s=wfile.read_text()
assert s.count('cim.nativeAnimatedWorldPlan')==1
s=s.replace('System.getProperty("cim.nativeAnimatedWorldPlan")==null','System.getProperty("cim.nativeLightingFixture")==null')
needle='    public static Map<String,Object> sameFrame(NativeImage actual)throws Exception{'
assert needle in s
s=s.replace(needle,'''    /** Client frame capture waits for a genuine native update in the same
     * source epoch. Never invoke updateLightTexture to synthesize a receipt. */
    public static boolean readyForEpoch(long epoch){
        if(failure!=null)throw new IllegalStateException("source original LightTexture witness failed",failure);
        return last!=null&&Objects.equals(last.get("sourceEpoch"),epoch);
    }
'''+needle,1)
wfile.write_text(s)
f=out/'src/NativeLightingFixture.java';s=f.read_text()
def replace(a,b):
 global s
 assert s.count(a)==1,a[:100];s=s.replace(a,b)
replace('import net.neoforged.neoforge.client.event.ClientTickEvent;','import net.neoforged.neoforge.client.event.ClientTickEvent;\nimport net.neoforged.neoforge.client.event.RenderFrameEvent;')
replace('private boolean done;','private boolean done,ready;')
replace('NeoForge.EVENT_BUS.addListener(this::tick);','{NeoForge.EVENT_BUS.addListener(this::tick);NeoForge.EVENT_BUS.addListener(this::frame);}')
replace('var l=mc.level;var union=new LinkedHashSet<BlockPos>();','var l=mc.level;long epoch=l.getGameTime();var union=new LinkedHashSet<BlockPos>();')
needle='Files.writeString(out.resolve(name+"-native-context.json"),JSON.toJson(Map.of("schema","cim.native-multi-root-original-context.v1","phase",name,"sourceFixtureLifetime",FIXTURE_LIFETIME.toString(),"sourceRegistrySha256","a1b1eddc6f9a308cd1581daec40f0d7a2b654c352a90c910b609767cd96131f5","sourceCaptureRevision",stage,"tick",l.getGameTime(),"cells",cells,"samples",samples,"sourceDimensionShade",NativeOpticalContextFacts.directional(l))));'
replace(needle,'''// Read the actual native LightTexture image (the sole original native writer
      // is observed at method HEAD/RETURN). Match this same-frame palette to
      // method-return bytes and source epoch; native recipe inputs are raw data.
      var field=LightTexture.class.getDeclaredField("lightPixels");field.setAccessible(true);
      var actual=(NativeImage)field.get(mc.gameRenderer.lightTexture());
      var recipe=NativeAnimatedLightRecipeWitness.sameFrame(actual);
      if(!Objects.equals(recipe.get("sourceEpoch"),epoch))throw new IllegalStateException("Original source LightTexture recipe epoch mismatch");
      Path light=out.resolve(name+"-lightmap.png");actual.writeToFile(light);
      recipe.put("sourcePaletteFile",light.getFileName().toString());recipe.put("sourcePaletteSha256",sha(Files.readAllBytes(light)));
      var context=new LinkedHashMap<String,Object>(Map.of("schema","cim.native-multi-root-original-context.v1","phase",name,"sourceFixtureLifetime",FIXTURE_LIFETIME.toString(),"sourceRegistrySha256","a1b1eddc6f9a308cd1581daec40f0d7a2b654c352a90c910b609767cd96131f5","sourceCaptureRevision",stage,"tick",epoch,"cells",cells,"samples",samples,"sourceDimensionShade",NativeOpticalContextFacts.directional(l)));
      context.put("sourceEpoch",epoch);context.put("sourceLightmapRecipeInput",recipe);
      ''')
replace('try(NativeImage img=Screenshot.takeScreenshot(mc.getMainRenderTarget())){img.writeToFile(out.resolve(name+".png"));}', '''Path shot=out.resolve(name+".png");try(NativeImage img=Screenshot.takeScreenshot(mc.getMainRenderTarget())){img.writeToFile(shot);}
      if(l.getGameTime()!=epoch)throw new IllegalStateException("Actual original source frame changed during capture");
      var same=NativeAnimatedLightRecipeWitness.sameFrame(actual);
      if(!recipe.get("sourceNativeFramePaletteRGBAHash").equals(same.get("sourceNativeFramePaletteRGBAHash"))||!recipe.get("sourceNativeLightUpdateSerial").equals(same.get("sourceNativeLightUpdateSerial")))throw new IllegalStateException("Native source LightTexture changed within render frame");
      context.put("sourceScreenshotFile",shot.getFileName().toString());context.put("sourceScreenshotSha256",sha(Files.readAllBytes(shot)));
      context.put("sourceSameRenderFrame",true);
      Files.writeString(out.resolve(name+"-native-context.json"),JSON.toJson(context),StandardOpenOption.CREATE_NEW);''')
replace('if(!serverReady||delay-->0)return;\n            switch(stage){','''if(!serverReady||delay-->0)return;
            ready=true;
        }catch(Throwable ex){fail(ex);}
    }
    private void frame(RenderFrameEvent.Post e){
        if(done||!ready||!serverReady)return;Minecraft mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null||!com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread())return;
        try{
            if(failure!=null)throw new RuntimeException(failure);
            if(!NativeAnimatedLightRecipeWitness.readyForEpoch(mc.level.getGameTime()))return;
            ready=false;
            switch(stage){''')
replace('}catch(Throwable ex){done=true;try{if(out!=null)Files.writeString(out.resolve("failure.txt"),ex.toString());}catch(Exception ignored){}org.slf4j.LoggerFactory.getLogger("cim-native-lighting-fixture").error("private original source fixture failed",ex);}','}catch(Throwable ex){fail(ex);}')
replace('    }\n}', '''    }
    private void fail(Throwable ex){done=true;try{if(out!=null)Files.writeString(out.resolve("failure.txt"),ex.toString());}catch(Exception ignored){}org.slf4j.LoggerFactory.getLogger("cim-native-lighting-fixture").error("private original source fixture failed",ex);}
}''')
f.write_text(s)
receipt={'sourceV3FixtureSHA256':sha(source/'v3-src/NativeLightingFixture.java'),'priorObservedLightTextureWitnessSHA256':sha(witness/'src/NativeAnimatedLightRecipeWitness.java'),'priorObservedLightTextureMixinSHA256':sha(witness/'src/NativeAnimatedLightTextureMixin.java'),'newFixtureSHA256':sha(f),'newWitnessSHA256':sha(wfile),'compileOnly':True,'sourceNativeGameExecuted':False,'oldSourceFixtureUnmodified':True}
(out/'source-authority-receipt.json').write_text(json.dumps(receipt,indent=2));print(receipt)
