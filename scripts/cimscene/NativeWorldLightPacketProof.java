package dev.cim.proof;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.bukkit.command.*;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.plugin.java.JavaPlugin;

/** Isolated localhost proof only. Sends the target's authentic chunk block
 * data and source's authentic light nibble data in the native 26.3 packet.
 * This is not a production plugin, and no existing world light data is edited. */
public final class NativeWorldLightPacketProof extends JavaPlugin {
    private record Layer(byte[][] bytes, byte[] mode){}
    private record Column(int cx,int cz,Layer sky,Layer block){}
    private record Source(int lo,int hi,List<Column> columns){}
    private static Layer readLayer(DataInputStream in,int count)throws IOException{
        var arr=new byte[count][];var mode=new byte[count];
        for(int i=0;i<count;i++){
            int state=in.readUnsignedByte();if(state>2)throw new IOException("unknown source section state");
            mode[i]=(byte)state;if(state==2){arr[i]=in.readNBytes(2048);if(arr[i].length!=2048)throw new EOFException("short native light section");}
        }
        return new Layer(arr,mode);
    }
    private static Source read(Path path)throws IOException{
        if(Files.size(path)>2_500_000)throw new IOException("source light proof too large");
        try(var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(path)))){
            if(in.readInt()!=0x43494d4c||in.readInt()!=1)throw new IOException("unknown proof header");
            int lo=in.readInt(),hi=in.readInt(),cols=in.readInt(),n=hi-lo;
            if(n<=0||n>64||cols<1||cols>9)throw new IOException("bounded light proof extent");
            var out=new ArrayList<Column>();var used=new HashSet<String>();
            for(int i=0;i<cols;i++){
                int x=in.readInt(),z=in.readInt();
                if(Math.abs(x-20)>1||Math.abs(z-20)>1||!used.add(x+":"+z))throw new IOException("only isolated block fixture columns");
                out.add(new Column(x,z,readLayer(in,n),readLayer(in,n)));
            }
            if(in.read()!=-1)throw new IOException("unexpected proof payload tail");
            return new Source(lo,hi,List.copyOf(out));
        }
    }
    private record PacketLayer(BitSet present,BitSet empty,List<byte[]> data){}
    private static PacketLayer merge(BitSet targetPresent,BitSet targetEmpty,List<byte[]> targetData,Layer source){
        var present=new BitSet();var empty=new BitSet();var rows=new ArrayList<byte[]>();
        int old=0;
        for(int i=0;i<source.mode.length;i++){
            byte[] baseline=targetPresent.get(i)?targetData.get(old++):null;
            switch(source.mode[i]){
                case 0 -> {if(baseline!=null){present.set(i);rows.add(baseline.clone());}else if(targetEmpty.get(i))empty.set(i);}
                case 1 -> empty.set(i);
                case 2 -> {present.set(i);rows.add(source.bytes[i].clone());}
                default -> throw new IllegalStateException("unknown source mode");
            }
        }
        if(old!=targetData.size())throw new IllegalStateException("target light section mismatch");
        return new PacketLayer(present,empty,List.copyOf(rows));
    }
    private Source previousDelta;
    private static PacketLayer delta(Layer previous,Layer source){
        var present=new BitSet();var empty=new BitSet();var rows=new ArrayList<byte[]>();
        for(int i=0;i<source.mode.length;i++){
            int mode=source.mode[i];if(mode==0)continue;
            if(previous!=null&&previous.mode[i]==mode&&(mode==1||Arrays.equals(previous.bytes[i],source.bytes[i])))continue;
            if(mode==1)empty.set(i);else{present.set(i);rows.add(source.bytes[i].clone());}
        }
        return new PacketLayer(present,empty,List.copyOf(rows));
    }
    private static int count(PacketLayer l){return l.present.cardinality()+l.empty.cardinality();}
    private static Column column(Source p,int x,int z){
        if(p==null)return null;return p.columns.stream().filter(c->c.cx==x&&c.cz==z).findFirst().orElse(null);
    }
    @Override public boolean onCommand(CommandSender sender,Command command,String label,String[] args){
        boolean deltaMode=command.getName().equals("cimlightproofdelta");
        if(!deltaMode&&!command.getName().equals("cimlightproof"))return false;
        boolean localConsole=sender instanceof ConsoleCommandSender
            || sender instanceof RemoteConsoleCommandSender remote
               && remote.getAddress() instanceof java.net.InetSocketAddress address
               && address.getAddress()!=null && address.getAddress().isLoopbackAddress();
        if(!localConsole||args.length!=0||getServer().getPort()!=25587){
            sender.sendMessage("Refused: private fixture console only");return true;
        }
        var viewer=getServer().getPlayerExact("cimviewer");
        if(!(viewer instanceof CraftPlayer player)){sender.sendMessage("No exact private fixture viewer");return true;}
        try{
            if(getServer().getOnlinePlayers().size()!=1||player.getAddress()==null||player.getAddress().getAddress()==null||!player.getAddress().getAddress().isLoopbackAddress())throw new IllegalStateException("one isolated local viewer required");
            var handle=player.getHandle();ServerLevel level=handle.level();
            LevelLightEngine engine=level.getLightEngine();
            var source=read(getDataFolder().toPath().resolve("native-light-columns.bin"));
            if(engine.getMinLightSection()!=source.lo||engine.getMaxLightSection()!=source.hi)throw new IllegalStateException("source/target height mismatch");
            if(deltaMode){
                var packets=new ArrayList<ClientboundLightUpdatePacket>();int changed=0,bytes=0;
                for(Column c:source.columns){
                    if(level.getChunkSource().getChunkNow(c.cx,c.cz)==null)throw new IllegalStateException("target fixture chunk not loaded");
                    Column prior=column(previousDelta,c.cx,c.cz);
                    var sky=delta(prior==null?null:prior.sky,c.sky);
                    var block=delta(prior==null?null:prior.block,c.block);
                    int n=count(sky)+count(block);if(n==0)continue;
                    changed+=n;bytes+=2048*(sky.data.size()+block.data.size());
                    var exact=new ClientboundLightUpdatePacketData(sky.present,block.present,sky.empty,block.empty,sky.data,block.data);
                    packets.add(new ClientboundLightUpdatePacket(c.cx,c.cz,exact));
                }
                for(var packet:packets)handle.connection.send(packet);
                previousDelta=source;
                sender.sendMessage("CIM_SOURCE_LIGHT_DELTA_SENT columns="+packets.size()+" sections="+changed+" rawBytes="+bytes+"; no chunks resent");
                return true;
            }
            var packets=new ArrayList<ClientboundLevelChunkWithLightPacket>();
            for(Column c:source.columns){
                LevelChunk chunk=level.getChunkSource().getChunkNow(c.cx,c.cz);if(chunk==null)throw new IllegalStateException("target fixture chunk not loaded");
                var original=new ClientboundLevelChunkWithLightPacket(chunk,engine,null,null);
                var light=original.lightData();
                var sky=merge(light.skyYMask(),light.emptySkyYMask(),light.skyUpdates(),c.sky);
                var block=merge(light.blockYMask(),light.emptyBlockYMask(),light.blockUpdates(),c.block);
                var exact=new ClientboundLightUpdatePacketData(sky.present,block.present,sky.empty,block.empty,sky.data,block.data);
                packets.add(new ClientboundLevelChunkWithLightPacket(c.cx,c.cz,original.chunkData(),exact));
            }
            for(var packet:packets)handle.connection.send(packet);
            sender.sendMessage("CIM_SOURCE_LIGHT_SENT columns="+packets.size()+" sections="+(source.hi-source.lo)+"; no server block changes");
        }catch(Exception|LinkageError failure){sender.sendMessage("CIM_SOURCE_LIGHT_FAILED "+failure);}
        return true;
    }
}
