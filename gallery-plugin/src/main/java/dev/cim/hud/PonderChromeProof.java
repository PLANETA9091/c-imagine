package dev.cim.hud;

import java.nio.file.Path;

/** Reproducible source-receipt/served-art and native hit geometry gate. */
public final class PonderChromeProof {
    private PonderChromeProof(){}
    public static void main(String[] args)throws Exception{
        if(args.length!=4)throw new IllegalArgumentException(
                "usage: PonderChromeProof <native-receipt> <model-registry> <served-pack> <native-poses>");
        System.setProperty("cim.ponder.entityPose",args[3]);
        System.setProperty("cim.ponder.nativeChrome","true");
        var data=PonderDemoData.load(Path.of(args[0]),Path.of(args[1]),Path.of(args[2]));
        int icons=0,poses=0,baked=0,plannedBaked=0,sectionParts=0,sectionObservations=0,hits=0,seekHits=0;
        for(int i=0;i<data.timeline().size();i++){
            var frame=data.timeline().seek(i);var metadata=frame.metadata();
            icons+=data.chrome().requireArt(metadata);
            var plan=data.planner().plan(frame);
            poses+=(int)plan.pieces().stream().filter(p->!p.localMatrix().isEmpty()&&p.nativeBlockEntity()!=null).count();
            sectionParts+=(int)plan.pieces().stream().filter(p->p.state().id().equals("c-imagine:observed_section")).count();
            for(var e:frame.elements().values()){
                var mesh=e.data().getAsJsonObject("nativeSectionMesh");
                if(mesh!=null&&mesh.get("status").getAsString().equals("captured"))sectionObservations++;
            }
            plannedBaked+=(int)plan.pieces().stream().filter(p->p.localMatrix().isEmpty()
                    &&p.model()!=null&&p.model().startsWith("c-imagine:ponder_entity/")).count();
            for(var e:frame.elements().values())for(var cell:e.blocks().values())
                if(cell.has("nativeBakedMesh")&&cell.getAsJsonObject("nativeBakedMesh").get("status").getAsString().equals("captured"))baked++;
            int halfX=metadata.get("guiWidth").getAsInt()/2,halfY=metadata.get("guiHeight").getAsInt()/2;
            for(var item:metadata.getAsJsonObject("nativeChrome").getAsJsonArray("widgets")){
                var w=item.getAsJsonObject();
                if(!w.has("visible")||!w.get("visible").getAsBoolean()||!w.get("active").getAsBoolean())continue;
                var e=w.getAsJsonObject("element");
                if(e!=null&&e.has("alpha")&&Math.round(e.get("alpha").getAsDouble()*255)==0)continue;
                var bounds=w.getAsJsonArray("bounds");int x=bounds.get(0).getAsInt()+bounds.get(2).getAsInt()/2-halfX;
                int y=bounds.get(1).getAsInt()+bounds.get(3).getAsInt()/2-halfY;
                if(w.has("progress")){
                    var hit=data.chrome().hit(metadata,x,y);
                    if(hit==null||!hit.role().equals("progress")||Math.abs(hit.fraction()-.5)>.02)
                        throw new AssertionError("actual native seek bounds not interactive");
                    seekHits++;
                }else if(!w.getAsJsonArray("roles").isEmpty()){
                    String role=w.getAsJsonArray("roles").get(0).getAsString();
                    var hit=data.chrome().hit(metadata,x,y);
                    if(hit==null||!role.equals(hit.role()))throw new AssertionError("actual native button hit missing "+role);
                    hits++;
                }
            }
        }
        if(icons==0||poses==0||hits==0||seekHits==0)throw new AssertionError("vacuous native source");
        if(sectionObservations==0&&plannedBaked!=baked)throw new AssertionError("actual native baked observations differ from target plan");
        if(sectionParts<sectionObservations)throw new AssertionError("actual source sections were lost");
        System.out.printf("frames=%d actual icon observations=%d entity part observations=%d baked observations=%d section observations=%d section parts=%d button hits=%d seek hits=%d; target pixels unmeasured%n",
                data.timeline().size(),icons,poses,baked,sectionObservations,sectionParts,hits,seekHits);
    }
}
