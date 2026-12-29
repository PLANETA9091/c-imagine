package dev.cim.scenemod;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.lighting.ChunkSkyLightSources;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import java.util.*;
import java.util.function.BiConsumer;

/**
 * Private proof: independently propagate native 1.21.1 CPU lighting on
 * real original source states, without consuming the original light arrays.
 * The source client supplies the real world snapshot for this test only.
 * A production headless adapter must supply full authoritative source
 * chunk states, block entities and the edge context, not facade-air guesses.
 */
final class NativeSourceLightRecompute {
    private record Column(LevelChunk chunk,ChunkSkyLightSources sky) implements LightChunk {
        @Override public int getHeight(){return chunk.getHeight();}
        @Override public int getMinBuildHeight(){return chunk.getMinBuildHeight();}
        @Override public BlockEntity getBlockEntity(BlockPos pos){return chunk.getBlockEntity(pos);}
        @Override public BlockState getBlockState(BlockPos pos){return chunk.getBlockState(pos);}
        @Override public FluidState getFluidState(BlockPos pos){return chunk.getFluidState(pos);}
        @Override public void findBlockLightSources(BiConsumer<BlockPos,BlockState> sink){chunk.findBlockLightSources(sink);}
        @Override public ChunkSkyLightSources getSkyLightSources(){return sky;}
    }
    private static long key(int x,int z){return ChunkPos.asLong(x,z);}
    static Map<String,Object> run(ClientLevel level,BlockPos center){
        int cx=center.getX()>>4,cz=center.getZ()>>4;
        var columns=new LinkedHashMap<Long,Column>();
        for(int z=cz-1;z<=cz+1;z++)for(int x=cx-1;x<=cx+1;x++){
            LevelChunk chunk=level.getChunkSource().getChunk(x,z,ChunkStatus.FULL,false);
            if(chunk==null)throw new IllegalStateException("source boundary chunk missing "+x+","+z);
            var sky=new ChunkSkyLightSources(level);sky.fillFrom(chunk);
            columns.put(key(x,z),new Column(chunk,sky));
        }
        // New light engine; no copied sky/block light data, GPU or renderer.
        // Every input comes from original source block state and geometry.
        LightChunkGetter getter=new LightChunkGetter(){
            @Override public LightChunk getChunkForLighting(int x,int z){return columns.get(key(x,z));}
            @Override public BlockGetter getLevel(){return level;}
        };
        long t=System.nanoTime();LevelLightEngine candidate=new LevelLightEngine(getter,true,true);
        for(var column:columns.values()){
            var chunk=column.chunk;
            for(int i=0;i<chunk.getSectionsCount();i++){
                int y=chunk.getSectionYFromSectionIndex(i);
                candidate.updateSectionStatus(SectionPos.of(chunk.getPos().x,y,chunk.getPos().z),chunk.getSection(i).hasOnlyAir());
            }
        }
        for(var col:columns.values())candidate.setLightEnabled(col.chunk.getPos(),true);
        for(var col:columns.values())candidate.propagateLightSources(col.chunk.getPos());
        int passes=0,total=0;
        while(candidate.hasLightWork()&&passes<64){total+=candidate.runLightUpdates();passes++;}
        if(candidate.hasLightWork())throw new IllegalStateException("bounded native light solve did not converge");
        var actual=level.getLightEngine();var result=new LinkedHashMap<String,Object>();
        int sy=center.getY()>>4;
        for(var layer:List.of(LightLayer.BLOCK,LightLayer.SKY)){
            var want=actual.getLayerListener(layer);var got=candidate.getLayerListener(layer);int same=0,max=0,sum=0;
            var pos=new BlockPos.MutableBlockPos();
            // The core chunk is separated from the absent outer boundary
            // by one complete neighboring chunk in every horizontal direction.
            for(int y=sy*16;y<sy*16+16;y++)for(int z=cz*16;z<cz*16+16;z++)for(int x=cx*16;x<cx*16+16;x++){
                pos.set(x,y,z);
                int error=Math.abs(want.getLightValue(pos)-got.getLightValue(pos));
                if(error==0)same++;sum+=error;max=Math.max(max,error);
            }
            result.put(layer.toString(),Map.of("actualCenter",want.getLightValue(center),"recomputedCenter",got.getLightValue(center),"cells",4096,"exactCells",same,"maxError",max,"sumError",sum));
        }
        result.put("actualSourceColumns",columns.size());result.put("computePasses",passes);
        result.put("nativeUpdateCount",total);result.put("elapsedMs",(System.nanoTime()-t)/1e6);
        result.put("actualSourceLightArraysCopied",false);result.put("scope","source CPU core chunk section, complete 3x3 original state columns");
        return result;
    }
}
