package wasteland.compat.mixins;

import fr.rakambda.fallingtree.common.tree.TreePartType;
import fr.rakambda.fallingtree.common.tree.builder.ToAnalyzePos;
import fr.rakambda.fallingtree.common.tree.builder.TreeBuilder;
import fr.rakambda.fallingtree.common.wrapper.IBlock;
import fr.rakambda.fallingtree.common.wrapper.IBlockPos;
import fr.rakambda.fallingtree.common.wrapper.ILevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wasteland.common.block.ModBlocks;

@Mixin(TreeBuilder.class)
public class FallingTreeDeadLogCompat {

    @Inject(method = "getLeavesAround", at = @At("HEAD"), cancellable = true, remap = false)
    public void wasteland$getLeavesAround(ILevel level, IBlockPos blockPos, CallbackInfoReturnable<Long> cir) {
        if (wasteland$isDeadLog(level.getBlockState(blockPos).getBlock().getRaw())) {
            cir.setReturnValue(1L);
        }
    }

    @Inject(method = "isSameTree", at = @At("HEAD"), cancellable = true, remap = false)
    public void wasteland$isSameTree(IBlock parentLogBlock, ToAnalyzePos check, CallbackInfoReturnable<Boolean> cir) {
        if (check.treePartType() == TreePartType.LOG
                && wasteland$isDeadLog(parentLogBlock.getRaw())
                && wasteland$isDeadLog(check.checkBlock().getRaw())) {
            cir.setReturnValue(true);
        }
    }

    @Unique
    private static boolean wasteland$isDeadLog(Object block) {
        return block.equals(ModBlocks.DEAD_LOG.get()) || block.equals(ModBlocks.OVERGROWN_DEAD_LOG.get());
    }
}
