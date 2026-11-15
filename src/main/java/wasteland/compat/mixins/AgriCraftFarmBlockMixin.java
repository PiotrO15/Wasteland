package wasteland.compat.mixins;

import com.agricraft.agricraft.common.block.CropBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.FarmBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FarmBlock.class)
public class AgriCraftFarmBlockMixin {
    @Inject(method = "shouldMaintainFarmland", at = @At("HEAD"), cancellable = true)
    private static void injectShouldMaintainFarmland(BlockGetter getter, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (getter.getBlockState(pos.above()).getBlock() instanceof CropBlock) {
            cir.setReturnValue(true);
        }
    }
}
