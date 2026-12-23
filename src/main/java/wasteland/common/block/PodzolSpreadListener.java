package wasteland.common.block;

import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.level.AlterGroundEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import wasteland.Wasteland;
import wasteland.common.ModTags;

@Mod.EventBusSubscriber(modid = Wasteland.MOD_ID)
public class PodzolSpreadListener {
    @SubscribeEvent
    public static void onAlterGround(AlterGroundEvent event) {
        if (event.getLevel() instanceof LevelReader reader) {
            BlockState current = reader.getBlockState(event.getPos());
            if (current.is(ModTags.Blocks.RUINED_SOIL)) {
                event.setNewAlteredState(current);
            }
        }
    }
}
