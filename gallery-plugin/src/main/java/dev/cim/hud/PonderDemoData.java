package dev.cim.hud;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipFile;

/** Optional original source receipt, never automatically advertised as full
 * Ponder support. The route activates only for explicitly provided proof data
 * and a served pack containing the exact required source model definitions. */
record PonderDemoData(PonderNativeCatalog catalog,PonderTimeline timeline,PonderRenderPlan planner){
    static PonderDemoData load(Path source,Path models,Path servedPack)throws Exception{
        PonderNativeCatalog catalog=PonderNativeCatalog.load(source);
        PonderTimeline timeline=PonderTimeline.load(source);
        String entityPose=System.getProperty("cim.ponder.entityPose");
        PonderRenderPlan planner=new PonderRenderPlan(models,
                entityPose==null?null:PonderEntityPoses.load(Path.of(entityPose)));
        if(catalog.active()==null)throw new IOException("active source subject is not in actual index");
        Set<String> definitions=new HashSet<>();
        for(int i=0;i<timeline.size();i++){
            var plan=planner.plan(timeline.seek(i));
            if(plan.projection()==null)throw new IOException("unproven source projection at sample "+i);
            for(var p:plan.pieces())if(p.model()!=null){
                String[] key=p.model().split(":",2);
                definitions.add("assets/"+key[0]+"/items/"+key[1]+".json");
            }
        }
        try(ZipFile zip=new ZipFile(servedPack.toFile())){
            for(String def:definitions)if(zip.getEntry(def)==null)throw new IOException("served source model definition missing: "+def);
        }
        return new PonderDemoData(catalog,timeline,planner);
    }
}
