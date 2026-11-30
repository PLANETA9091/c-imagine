package dev.cim.scenemod.mixin;

import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 14-e322 THE TOAST QUEUE SUPPRESS: the inv walk's fill fires the client's
 * recipe-unlock + advancement toasts; the vanilla ToastComponent displays
 * two and queues the rest at ~1-2s per toast, so a 36-item page's queue
 * outlives ANY fixed window (the #675 receipt: the sleep 2->10 cleared the
 * toast red 80 -> 22, but the heavy namespaces' queues outlived the window —
 * mekanism p0/p1, sophisticatedbackpacks p0, supplementaries p1 still red;
 * the e319 measured 5.6s = ONE toast's life, not the queue's). No fixed
 * window can clear a full queue — the suppress = the queue never forms.
 *
 * <p>The truth client alone rides this (-Dcim.quietToasts on the truth
 * launch): the ours leg's paper+CMD carriers unlock nothing and its frames
 * are already clean (the e319 receipt). The toast-free slots' frames stay
 * byte-identical: the mixin touches the toast queue only, the shots' fixed
 * window returns to the #674 one (the sleep 2 restore rides the same
 * change). No gallery lane reads toasts — the gui lane captures the
 * modded screens, the variant lane's subjects hold their own state — so
 * the suppress is honest absence, exactly what ours already renders.
 */
@Mixin(ToastComponent.class)
public class ToastSuppressMixin {
    private static final boolean QUIET = System.getProperty("cim.quietToasts") != null;

    @Inject(method = "addToast", at = @At("HEAD"), cancellable = true)
    private void cimscene$suppress(Toast toast, CallbackInfo ci) {
        if (QUIET) {
            ci.cancel();
        }
    }
}
