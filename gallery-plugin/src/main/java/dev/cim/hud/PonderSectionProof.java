package dev.cim.hud;

import java.nio.file.Path;

/** Receipt-driven gate for the actual native whole-section renderer plan. */
public final class PonderSectionProof {
    private PonderSectionProof(){}
    public static void main(String[] args)throws Exception{
        if(args.length!=6)throw new IllegalArgumentException(
                "usage: PonderSectionProof <receipt> <model-registry> <pack> <poses> <sections> <model-manifest>");
        System.setProperty("cim.ponder.entityPose",args[3]);
        System.setProperty("cim.ponder.nativeChrome","true");
        System.setProperty("cim.ponder.sectionModels",args[4]);
        System.setProperty("cim.ponder.meshManifest",args[5]);
        var sections=PonderSectionModels.load(Path.of(args[4]),Path.of(args[5]));
        var data=PonderDemoData.load(Path.of(args[0]),Path.of(args[1]),Path.of(args[2]));
        int observations=0,expectedParts=0,actualParts=0,dynamic=0,maxDisplays=0,faceObservations=0;
        for(int i=0;i<data.timeline().size();i++){
            var frame=data.timeline().seek(i);var plan=data.planner().plan(frame);
            int want=0;
            for(var e:frame.elements().values()){
                var source=e.data().getAsJsonObject(sections.sourceField());
                if(source==null||!source.get("status").getAsString().equals("captured"))continue;
                observations++;
                var parts=sections.forMesh(source.get("mesh").getAsString());
                int matchedFaces=parts.stream().mapToInt(PonderSectionModels.Part::faces).sum();
                if(matchedFaces!=source.get("quads").getAsInt())throw new AssertionError("source faces lost");
                faceObservations+=matchedFaces;want+=parts.size();
            }
            int got=0;
            for(var piece:plan.pieces()){
                if(piece.state().id().equals("c-imagine:observed_section")){
                    got++;
                    var m=piece.localMatrix();double scale=m.get(0);
                    if(m.size()!=16||m.get(5)!=scale||m.get(10)!=scale||m.get(12)!=.5*(1-scale)
                            ||m.get(13).doubleValue()!=m.get(12).doubleValue()||m.get(14).doubleValue()!=m.get(12).doubleValue())
                        throw new AssertionError("invalid native section model normalization compensation");
                }else if(piece.nativeBlockEntity()!=null&&!piece.localMatrix().isEmpty())dynamic++;
                else throw new AssertionError("guessed static cell remained in native section plan: "+piece.state());
            }
            if(want!=got)throw new AssertionError("native section parts differ at sample "+i);
            expectedParts+=want;actualParts+=got;maxDisplays=Math.max(maxDisplays,plan.pieces().size());
        }
        if(observations==0||expectedParts==0||dynamic==0)throw new AssertionError("vacuous native section proof");
        System.out.printf("frames=%d source section observations=%d face observations=%d expected parts=%d planned parts=%d dynamic part observations=%d max displays=%d; target pixels unmeasured%n",
                data.timeline().size(),observations,faceObservations,expectedParts,actualParts,dynamic,maxDisplays);
    }
}
