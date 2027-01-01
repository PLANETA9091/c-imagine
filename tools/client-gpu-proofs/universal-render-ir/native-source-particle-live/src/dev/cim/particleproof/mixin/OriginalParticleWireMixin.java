package dev.cim.particleproof.mixin;
import dev.cim.particleproof.NativeOriginalParticleLifetimeObserver;
import io.netty.buffer.ByteBuf;import io.netty.channel.ChannelHandlerContext;import net.minecraft.network.PacketDecoder;import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import org.spongepowered.asm.mixin.*;import org.spongepowered.asm.mixin.injection.*;import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.List;
@Mixin(PacketDecoder.class) public class OriginalParticleWireMixin {
 @Unique private int cim$startIndex,cim$length,cim$outCount;
 @Inject(method="decode",at=@At("HEAD")) private void cim$begin(ChannelHandlerContext ctx,ByteBuf input,List<Object> out,CallbackInfo ci){cim$startIndex=input.readerIndex();cim$length=input.readableBytes();cim$outCount=out.size();}
 @Inject(method="decode",at=@At("RETURN")) private void cim$decoded(ChannelHandlerContext ctx,ByteBuf input,List<Object> out,CallbackInfo ci){
  if(NativeOriginalParticleLifetimeObserver.enabled()&&out.size()==cim$outCount+1&&input.readerIndex()==cim$startIndex+cim$length&&out.get(cim$outCount) instanceof ClientboundLevelParticlesPacket p)
   NativeOriginalParticleLifetimeObserver.decoded(ctx.channel(),input,cim$startIndex,cim$length,p);
 }
}
