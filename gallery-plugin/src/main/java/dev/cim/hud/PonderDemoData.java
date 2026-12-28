package dev.cim.hud;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipFile;

/** Optional original source receipt, never automatically advertised as full
 * Ponder support. The route activates only for explicitly provided proof data
 * and a served pack containing the exact required source model definitions. */
record PonderDemoData(PonderNativeCatalog catalog,PonderTimeline timeline,PonderRenderPlan planner,PonderChromeSkin chrome){
    static PonderDemoData load(Path source,Path models,Path servedPack)throws Exception{
        PonderNativeCatalog catalog=PonderNativeCatalog.load(source);
        PonderTimeline timeline=PonderTimeline.load(source);
        String entityPose=System.getProperty("cim.ponder.entityPose");
        String sectionMap=System.getProperty("cim.ponder.sectionModels");
        String meshManifest=System.getProperty("cim.ponder.meshManifest");
        if((sectionMap==null)!=(meshManifest==null))throw new IOException("native section/model manifest pair required");
        PonderRenderPlan planner=new PonderRenderPlan(models,
                entityPose==null?null:PonderEntityPoses.load(Path.of(entityPose)),
                sectionMap==null?null:PonderSectionModels.load(Path.of(sectionMap),Path.of(meshManifest)));
        if(catalog.active()==null)throw new IOException("active source subject is not in actual index");
        Set<String> definitions=new HashSet<>();
        Set<String> effectDefinitions=new HashSet<>();
        for(int i=0;i<timeline.size();i++){
            var plan=planner.plan(timeline.seek(i));
            if(plan.projection()==null)throw new IOException("unproven source projection at sample "+i);
            var frameMeta=timeline.seek(i).metadata();
            if(frameMeta.has("nativeScreenPostfx")&&frameMeta.get("nativeScreenPostfx").getAsBoolean()&&plan.gaps().stream().anyMatch(gap->!gap.equals("native target projection/render comparison not measured")))
                throw new IOException("incomplete original scene at sample "+i+": "+plan.gaps());
            for(var p:plan.pieces())if(p.model()!=null){
                String[] key=p.model().split(":",2);
                definitions.add("assets/"+key[0]+"/items/"+key[1]+".json");
            }
            if(Boolean.getBoolean("cim.ponder.nativeGuiOverlay")){
                var meta=timeline.seek(i).metadata();
                if(!meta.has("nativeGuiOverlay"))throw new IOException("missing actual native GUI draw plan at "+i);
                for(var draw:PonderGuiDrawPlan.from(meta)){
                    String[] key=draw.model().split(":",2);
                    definitions.add("assets/"+key[0]+"/items/"+key[1]+".json");
                }
            }
            if(Boolean.getBoolean("cim.ponder.nativePrimitives")){
                var meta=timeline.seek(i).metadata();
                if(!meta.has("nativePrimitiveEffect"))throw new IOException("missing actual native primitive state at "+i);
                String effect=meta.get("nativePrimitiveEffect").getAsString();
                if(!effect.matches("c-imagine:ponder_ui/frame_[0-9]{4}"))
                    throw new IOException("invalid actual primitive effect identity");
                effectDefinitions.add("assets/c-imagine/post_effect/"+effect.split(":",2)[1]+".json");
            }
        }
        PonderChromeSkin chrome=null;
        try(ZipFile zip=new ZipFile(servedPack.toFile())){
            for(String def:definitions)if(zip.getEntry(def)==null)throw new IOException("served source model definition missing: "+def);
            for(String def:effectDefinitions)if(zip.getEntry(def)==null)throw new IOException("served source primitive effect missing: "+def);
            if(!effectDefinitions.isEmpty()&&zip.getEntry("assets/c-imagine/textures/effect/ponder_primitives.png")==null)
                throw new IOException("missing original primitive geometry data texture");
            if(Boolean.getBoolean("cim.ponder.nativeChrome")){
                var atlas=zip.getEntry(WidgetAtlas.MANIFEST);
                if(atlas==null)throw new IOException("missing actual native-art atlas");
                try(var in=zip.getInputStream(atlas)){chrome=new PonderChromeSkin(WidgetAtlas.read(in.readAllBytes()));}
                int icons=0;
                boolean nativeScreen=timeline.seek(0).metadata().has("nativeScreenPostfx")&&timeline.seek(0).metadata().get("nativeScreenPostfx").getAsBoolean();
                if(nativeScreen){
                    if(zip.getEntry("assets/cimhud/font/"+HudLayout.fontName(HudLayout.normalizedId())+".json")==null)throw new IOException("missing normalized native cursor font");
                    for(String suffix:java.util.List.of("ponder_native_full_ui_geometry.png","ponder_native_full_ui_resources.png","ponder_native_scene_particles_geometry.png","ponder_native_scene_particles_resources.png"))
                        if(zip.getEntry("assets/c-imagine/textures/effect/"+suffix)==null)throw new IOException("missing verified native screen resource: "+suffix);
                    for(int i=0;i<timeline.size();i++){
                        var meta=timeline.seek(i).metadata();if(!meta.has("nativeScreenPostfx")||!meta.get("nativeScreenPostfx").getAsBoolean()||!meta.has("nativeChrome"))throw new IOException("inconsistent native screen state");
                        var key="assets/c-imagine/post_effect/"+meta.get("nativePrimitiveEffect").getAsString().split(":",2)[1]+".json";
                        try(var in=zip.getInputStream(zip.getEntry(key))){String chain=new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);if(!chain.contains("c-imagine:post/ponder_native_full_ui")||!chain.contains("c-imagine:post/ponder_native_scene_particles"))throw new IOException("incomplete native screen compositor");}
                        for(int scale=1;scale<=8;scale++)if(zip.getEntry(key.substring(0,key.length()-5)+"_g"+scale+".json")==null)throw new IOException("missing explicit GUI scale chain: "+scale);
                    }
                }else{
                    for(int i=0;i<timeline.size();i++)icons+=chrome.requireArt(timeline.seek(i).metadata());
                    if(icons==0)throw new IOException("no actual native icon states");
                }
            }
        }
        return new PonderDemoData(catalog,timeline,planner,chrome);
    }
}
