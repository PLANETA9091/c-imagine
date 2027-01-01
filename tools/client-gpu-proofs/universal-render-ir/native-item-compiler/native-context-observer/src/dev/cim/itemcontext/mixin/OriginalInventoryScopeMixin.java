package dev.cim.itemcontext.mixin;
import dev.cim.itemcontext.NativeItemContextFixtureDriver;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
/** Genuine native inventory screen render scope; no HUD/hand stand-in. */
@Mixin(InventoryScreen.class) public class OriginalInventoryScopeMixin {
 @Inject(method="render",at=@At("HEAD")) private void cim$begin(GuiGraphics g,int x,int y,float partial,CallbackInfo ci){NativeItemContextFixtureDriver.inventoryScope(true);}
 @Inject(method="render",at=@At("RETURN")) private void cim$end(GuiGraphics g,int x,int y,float partial,CallbackInfo ci){NativeItemContextFixtureDriver.inventoryScope(false);}
}
