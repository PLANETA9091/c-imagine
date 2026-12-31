package dev.cim.f2v;

import com.google.gson.*;
import java.util.*;

/** Convert exact original source optical halo values into stock-client map
 * input records. Unknown/unowned cells stay explicitly unknown, never air.
 * Nothing here chooses a connected texture, mesh, lighting or animation. */
public final class NativeBehaviorOpticalHalo {
    public record Result(String sourceSceneUuid,long sourceSceneRevision,long sourceServerTick,long sourceTick,
                         NativeRawTileEncoder.Extent extent,List<NativeRawTileEncoder.CellUpdate> cells,int unknown) {
        public Result {cells=List.copyOf(cells);}
    }
    private NativeBehaviorOpticalHalo(){}
    public static Result decode(String raw,NativeBehaviorSourceRegistry registry,String expectedDimension,String expectedScene,
                                long expectedRevision,long expectedServerTick){
        return decode(raw,registry,expectedDimension,expectedScene,expectedRevision,expectedServerTick,true);
    }
    static Result decode(String raw,NativeBehaviorSourceRegistry registry,String expectedDimension,String expectedScene,
                         long expectedRevision,long expectedServerTick,boolean full){
        if(raw==null||raw.length()>8*1024*1024)throw new IllegalArgumentException("Native source optical halo extent");
        var root=JsonParser.parseString(raw).getAsJsonObject();registry.scope().check(root);
        if(!"cim.native-scene-optical-halo.v1".equals(root.get("schema").getAsString())
             ||!expectedDimension.equals(root.get("dimension").getAsString())
             ||!expectedScene.equals(root.get("sceneUUID").getAsString())
             ||root.get("sourceSceneRevision").getAsLong()!=expectedRevision
             ||root.get("sourceServerTick").getAsLong()!=expectedServerTick)
            throw new IllegalArgumentException("Stale or foreign native source optical halo");
        if(expectedRevision<0||expectedServerTick<0||root.get("sourceTick").getAsLong()<0)throw new IllegalArgumentException("Invalid raw optical source clock");
        var origin=pos(root.getAsJsonArray("origin"));var size=pos(root.getAsJsonArray("extent"));
        if(size.x()<1||size.x()>18||size.y()<1||size.y()>18||size.z()<1||size.z()>18)
            throw new IllegalArgumentException("Native optical halo must be at most one stock tile");
        var extent=new NativeRawTileEncoder.Extent(origin,size.x(),size.y(),size.z());
        var rows=root.getAsJsonArray("rows");if(rows.size()>size.x()*size.y()*size.z()||(full&&rows.size()!=size.x()*size.y()*size.z()))throw new IllegalArgumentException("Incomplete native halo, unknown rows must be explicit");
        Set<NativeRawTileEncoder.Pos> seen=new HashSet<>();List<NativeRawTileEncoder.CellUpdate> updates=new ArrayList<>(rows.size());int unknown=0;
        for(var item:rows){
            var row=item.getAsJsonObject();var at=pos(row.getAsJsonArray("pos"));
            if((long)at.x()-origin.x()<0||(long)at.x()-origin.x()>=size.x()
                ||(long)at.y()-origin.y()<0||(long)at.y()-origin.y()>=size.y()
                ||(long)at.z()-origin.z()<0||(long)at.z()-origin.z()>=size.z()||!seen.add(at))
                throw new IllegalArgumentException("Duplicate/outside native halo cell");
            NativeRawTileEncoder.Cell c=cell(row,registry);
            if(c.statePlusOne()==0)unknown++;
            updates.add(new NativeRawTileEncoder.CellUpdate(at,c));
        }
        return new Result(expectedScene,expectedRevision,expectedServerTick,root.get("sourceTick").getAsLong(),extent,updates,unknown);
    }
    public static NativeRawTileEncoder.Cell cell(JsonObject row,NativeBehaviorSourceRegistry registry){
        boolean known=row.get("known").getAsBoolean(),stateKnown=row.get("stateKnown").getAsBoolean();
        int rawID=-1;if(stateKnown)rawID=registry.id(row.get("state").getAsString());
        if(stateKnown&&rawID!=row.get("rawStateId").getAsInt())throw new IllegalArgumentException("Source optical state ID mismatch");
        int state=row.get("statePlusOne").getAsInt(),sky=row.get("sky").getAsInt(),block=row.get("block").getAsInt(),
                lightBlock=row.get("lightBlock").getAsInt(),emission=row.get("emission").getAsInt(),flags=row.get("flags").getAsInt();
        long shade=row.get("shadeBrightnessBits").getAsLong();if(shade<Integer.MIN_VALUE||shade>0xffffffffL)throw new IllegalArgumentException("Native optical shade bits");
        if(!known){
            if(state!=0||sky!=0||block!=0||lightBlock!=0||emission!=0||flags!=0||shade!=0)throw new IllegalArgumentException("Unknown source optical tuple is not zero");
            return NativeRawTileEncoder.Cell.unknown();
        }
        if(!stateKnown||!row.get("sourceLightKnown").getAsBoolean()||state!=rawID+1||state>NativeWideOpticalCell.MAX_STATE_PLUS_ONE)
            throw new IllegalArgumentException("Uncertified source optical cell");
        return new NativeRawTileEncoder.Cell(state,sky,block,lightBlock,emission,flags,(int)shade);
    }
    private static NativeRawTileEncoder.Pos pos(JsonArray x){if(x.size()!=3)throw new IllegalArgumentException("Invalid original scene optical coordinate");return new NativeRawTileEncoder.Pos(x.get(0).getAsInt(),x.get(1).getAsInt(),x.get(2).getAsInt());}
}
