package wasteland.common.block;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.ToolAction;
import net.minecraftforge.common.ToolActions;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

public class OvergrownDeadLog extends RotatedPillarBlock {
    private static final ResourceLocation PALE_MOSS_CLUMP_ID = new ResourceLocation("kubejs", "pale_moss_clump");

    public OvergrownDeadLog(Properties properties) {
        super(properties);
    }

    @Override
    public @Nullable BlockState getToolModifiedState(BlockState state, UseOnContext context, ToolAction toolAction, boolean simulate) {
        if (toolAction.equals(ToolActions.AXE_STRIP)) {
            Level level = context.getLevel();
            if (!simulate && !level.isClientSide()) {
                Item moss = ForgeRegistries.ITEMS.getValue(PALE_MOSS_CLUMP_ID);
                if (moss != null && moss != Items.AIR) {
                    popResourceFromFace(level, context.getClickedPos(), context.getClickedFace(), new ItemStack(moss));
                }
            }
            return ModBlocks.DEAD_LOG.get().defaultBlockState().setValue(AXIS, state.getValue(AXIS));
        }
        return super.getToolModifiedState(state, context, toolAction, simulate);
    }
}
