package dev.cim.scenemod.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Dispatch through the real source client's mouse event pipeline, only from
 * the private proof. This does not call an inferred widget callback. */
@Mixin(MouseHandler.class)
public interface NativeMouseInvoker {
    @Invoker("onMove") void cimscene$nativeMove(long window,double x,double y);
    @Invoker("onScroll") void cimscene$nativeScroll(long window,double x,double y);
    @Invoker("onPress") void cimscene$nativePress(long window,int button,int action,int mods);
}
