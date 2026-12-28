package dev.cim.paper;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.core.BlockPos;
import io.netty.buffer.Unpooled;
public class CarrierAudioPacketProof {
 static int n;
 static void check(boolean yes,String message){if(!yes)throw new AssertionError(message);n++;}
 public static void main(String[] args)throws Exception{
  SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
  var registry=RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
  var p=new NativeCarrierAudio.Packets(registry);
  var raw=Holder.direct(SoundEvents.SCULK_VEIN_HIT);
  var stock=new ClientboundSoundPacket(raw,SoundSource.BLOCKS,1.5,-59.5,4.125,.25f,.5f,123L);
  check(p.isRaw(stock),"stock raw identity");
  var mapped=(ClientboundSoundPacket)p.alias(stock);
  check(mapped.getSound().value().location().toString().equals(NativeCarrierAudio.ALIAS),"alias identity");
  check(mapped.getX()==stock.getX()&&mapped.getY()==stock.getY()&&mapped.getZ()==stock.getZ(),"position exact");
  check(mapped.getSource()==stock.getSource()&&mapped.getVolume()==stock.getVolume()&&mapped.getPitch()==stock.getPitch()&&mapped.getSeed()==stock.getSeed(),"parameters exact");
  check(!p.isRaw(mapped),"no recursive alias");
  check(!p.isRaw(new ClientboundSoundPacket(Holder.direct(SoundEvents.SCULK_VEIN_BREAK),SoundSource.BLOCKS,1.5,2.5,3.5,1,1,0)),"break remains native");
  var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),registry);
  try{
   SoundEvent.STREAM_CODEC.encode(buf,raw);buf.writeEnum(SoundSource.BLOCKS);buf.writeVarInt(1234);buf.writeFloat(.375f);buf.writeFloat(.75f);buf.writeLong(456L);
   var entity=ClientboundSoundEntityPacket.STREAM_CODEC.decode(buf);
   var alias=(ClientboundSoundEntityPacket)p.alias(entity);
   check(p.isRaw(entity)&&!p.isRaw(alias),"entity alias identity");
   check(alias.getId()==1234&&alias.getSource()==SoundSource.BLOCKS&&alias.getVolume()==.375f&&alias.getPitch()==.75f&&alias.getSeed()==456L,"entity payload preserved");
  }finally{buf.release();}
  var effect=new ClientboundLevelEventPacket(2020,new BlockPos(4,-60,5),1,false);
  var bundle=p.bundle.newInstance(java.util.List.of(effect,mapped));
  check(((Iterable<?>)p.parts.invoke(bundle)).iterator().next()==effect,"native bundle retains terrain event");
  System.out.println("NATIVE_CARRIER_AUDIO_PACKET_PASS checks="+n);
 }
}
