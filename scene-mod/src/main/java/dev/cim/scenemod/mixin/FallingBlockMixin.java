package dev.cim.scenemod.mixin;

import dev.cim.scenemod.CimSceneMod;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * THE WALL'S OWN LAW EXTENDED TO SCHEDULED FALLS (15-e83, the falling-sett
 * le class's own fix): the wall shows every state AS GIVEN — the placement
 * flags already suppress the support pops (UPDATE_KNOWN_SHAPE), but a
 * FallingBlock's onPlace schedules the fall tick at +getDelayAfterPlace(),
 * and by tick time the packed wall has made canSurvive false (measured
 * 51602987049: every supplementaries:raked_gravel state settled into
 * vanilla gravel — the block demands non-solid above, the packed wall never
 * offers it; RakedGravelBlock.tick's own canSurvive check turned the cell
 * to gravel and the modded look never seated, the manifest honestly carried
 * the CONVERTED state). While {@link CimSceneMod#GALLERY_WALL_PLACING} is
 * armed this mixin cancels ONLY the fall schedule — anywhere else falls run
 * vanilla-true (desert sand, the entity spawn sweep's falling_block receipt,
 * every world outside the wall).
 */
@Mixin(FallingBlock.class)
public class FallingBlockMixin {
    @Inject(method = "onPlace", at = @At("HEAD"), cancellable = true)
    private void cimscene$suppressWallFall(BlockState state, Level level, BlockPos pos,
                                           BlockState oldState, boolean movedByPiston,
                                           CallbackInfo ci) {
        if (CimSceneMod.GALLERY_WALL_PLACING) {
            ci.cancel();
        }
    }
}
