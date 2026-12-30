package dev.cim.f2v;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.*;
import java.util.function.BiFunction;

/**
 * Private immutable packet projection. Decode native section palettes; copy byte
 * ranges verbatim for unchanged sections. Heightmaps, light packets, actual
 * server world/physics and original block entity payload are not recomputed.
 * A packet that cannot be handled by the exact target ABI is rejected.
 */
final class NativeStaticChunkSnapshot {
    private final PalettedContainerFactory factory;
    private final int minSection, count;
    private final BlockState calcite, andesite;
    private final Constructor<ClientboundLevelChunkPacketData> ctor;
    private final Field entities;

    NativeStaticChunkSnapshot(PalettedContainerFactory factory,int minSection,int count,
                              BlockState calcite,BlockState andesite) {
        this.factory=Objects.requireNonNull(factory);
        if(count<1||count>128)throw new IllegalArgumentException("section count");
        this.minSection=minSection;this.count=count;this.calcite=calcite;this.andesite=andesite;
        try {
            ctor=ClientboundLevelChunkPacketData.class.getDeclaredConstructor(Map.class,byte[].class,List.class);
            entities=ClientboundLevelChunkPacketData.class.getDeclaredField("blockEntitiesData");
            if(!ctor.trySetAccessible()||!entities.trySetAccessible())throw new IllegalStateException("chunk packet ABI unavailable");
        } catch(ReflectiveOperationException e){throw new IllegalStateException("chunk packet ABI",e);}
    }

    record Result(ClientboundLevelChunkWithLightPacket packet,int sections,int projected,int ordinaryNotes){}

    Result project(ClientboundLevelChunkWithLightPacket packet,Map<Long,BlockState> owned){
        if(!packet.isReady())throw new IllegalStateException("chunk not ready");
        final var data=packet.chunkData();
        final FriendlyByteBuf in=data.getReadBuffer();
        final FriendlyByteBuf out=new FriendlyByteBuf(Unpooled.buffer(in.readableBytes()+512));
        int changed=0,projected=0,ordinary=0;
        try {
            final int baseX=packet.x()<<4,baseZ=packet.z()<<4;
            final Map<Integer,List<Map.Entry<Long,BlockState>>> entries=new HashMap<>();
            for(var e:owned.entrySet()){
                long key=e.getKey();
                if((BlockPos.getX(key)>>4)!=packet.x()||(BlockPos.getZ(key)>>4)!=packet.z())continue;
                entries.computeIfAbsent(BlockPos.getY(key)>>4,k->new ArrayList<>()).add(e);
            }
            for(int idx=0;idx<count;idx++) {
                int start=in.readerIndex(),sy=minSection+idx;
                var sec=new LevelChunkSection(factory);sec.read(in);
                int end=in.readerIndex();
                int before=projected+ordinary;
                // Genuine reserved note states keep the original vanilla model.
                // Remap only these two exact visual collisions, not other notes.
                if(sec.getStates().maybeHas(s->s==calcite||s==andesite)){
                    for(int y=0;y<16;y++)for(int z=0;z<16;z++)for(int x=0;x<16;x++){
                        BlockState s=sec.getBlockState(x,y,z);
                        if(s==calcite||s==andesite){sec.getStates().set(x,y,z,s.setValue(NoteBlock.POWERED,false));ordinary++;}
                    }
                }
                List<Map.Entry<Long,BlockState>> list=entries.get(sy);
                if(list!=null)for(var e:list){
                    long k=e.getKey();int x=BlockPos.getX(k)&15,y=BlockPos.getY(k)&15,z=BlockPos.getZ(k)&15;
                    BlockState source=sec.getBlockState(x,y,z);
                    if(!source.is(Blocks.BARRIER))continue;
                    BlockState target=e.getValue();
                    if(target!=calcite&&target!=andesite)throw new IllegalArgumentException("unregistered projection");
                    sec.getStates().set(x,y,z,target);projected++;
                }
                if(before==projected+ordinary)out.writeBytes(in,start,end-start);
                else {sec.write(out);changed++;}
            }
            if(in.isReadable())throw new IllegalStateException("trailing section bytes "+in.readableBytes());
            if(changed==0)return new Result(packet,0,0,0);
            byte[] replacement=new byte[out.readableBytes()];out.getBytes(out.readerIndex(),replacement);
            Object blockEntities=entities.get(data);
            if(!(blockEntities instanceof List<?> original))throw new IllegalStateException("block entity ABI");
            var copy=ctor.newInstance(data.getHeightmaps(),replacement,original);
            copy.getExtraPackets().addAll(data.getExtraPackets());
            var projectedPacket=new ClientboundLevelChunkWithLightPacket(packet.x(),packet.z(),copy,packet.lightData());
            return new Result(projectedPacket,changed,projected,ordinary);
        } catch(ReflectiveOperationException e){throw new IllegalStateException("chunk snapshot copy",e);}
        finally {in.release();out.release();}
    }
}
