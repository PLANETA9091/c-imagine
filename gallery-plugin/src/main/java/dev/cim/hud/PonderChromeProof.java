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
        int icons=0,poses=0,hits=0,seekHits=0;
        for(int i=0;i<data.timeline().size();i++){
            var frame=data.timeline().seek(i);var metadata=frame.metadata();
            icons+=data.chrome().requireArt(metadata);
            poses+=(int)data.planner().plan(frame).pieces().stream().filter(p->!p.localMatrix().isEmpty()).count();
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
        System.out.printf("frames=%d actual icon observations=%d entity part observations=%d button hits=%d seek hits=%d; target pixels unmeasured%n",
                data.timeline().size(),icons,poses,hits,seekHits);
    }
}
