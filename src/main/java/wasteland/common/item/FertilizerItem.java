package wasteland.common.item;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import wasteland.common.block.ModBlocks;

@SuppressWarnings("unused")
public class FertilizerItem extends Item {
    private static final int MAX_DEPTH = 10;

    private final FertilizerType type;

    public FertilizerItem(FertilizerType type) {
        super(new Item.Properties());
        this.type = type;
    }

    @Override
    public @NotNull InteractionResult useOn(@NotNull UseOnContext context) {
        Player player = context.getPlayer();

        if (context.getHand().equals(InteractionHand.OFF_HAND)) return InteractionResult.PASS;
        if (player == null) return InteractionResult.PASS;

        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();

        if (!level.getBlockState(pos).getBlock().equals(ModBlocks.CRACKED_SAND.get())) return InteractionResult.PASS;

        if (level instanceof ServerLevel serverLevel) {
            restoreArea(serverLevel, pos, level.getRandom());
            level.playSound(null, pos, SoundEvents.GRAVEL_PLACE, SoundSource.BLOCKS, 0.5f, 1.0f);

            if (!player.isCreative()) {
                context.getItemInHand().shrink(1);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    public enum FertilizerType {
        AMETHYST(4),
        INDUSTRIAL(6),
        ORGANIC(6);

        public final int size;

        FertilizerType(int size) {
            this.size = size;
        }
    }

    private void restoreArea(ServerLevel level, BlockPos origin, RandomSource random) {
        int size = type.size;

        int min = -(size / 2);
        int max = min + size - 1;

        double center = (min + max) / 2.0;
        double maxDist = Math.sqrt(2) * (size / 2.0);

        for (int dx = min; dx <= max; dx++) {
            for (int dz = min; dz <= max; dz++) {
                if (dx == min || dx == max || dz == min || dz == max) {
                    double dist = Math.sqrt(Math.pow(dx - center, 2) + Math.pow(dz - center, 2));
                    double normalized = dist / maxDist;

                    double noisy = normalized + (random.nextDouble() - 0.5) * 0.5;

                    if (noisy > 0.55) continue;
                }

                BlockPos columnTop = findSurface(level, origin.offset(dx, 0, dz));
                if (columnTop == null) continue;

                restoreColumn(level, columnTop);
            }
        }
    }

    private BlockPos findSurface(Level level, BlockPos pos) {
        for (int dy = 2; dy >= -2; dy--) {
            BlockPos candidate = pos.above(dy);
            if (level.getBlockState(candidate).is(ModBlocks.CRACKED_SAND.get())
                    && !level.getBlockState(candidate.above()).is(ModBlocks.CRACKED_SAND.get())) {
                return candidate;
            }
        }
        return null;
    }

    private void restoreColumn(ServerLevel level, BlockPos pos) {
        level.sendParticles(
                ParticleTypes.SCRAPE,
                pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5,
                8, 0.1, 0.25, 0.1, 1
        );

         for (int depth = 0; depth < MAX_DEPTH; depth++) {
             if (level.getBlockState(pos).getBlock().equals(ModBlocks.CRACKED_SAND.get())) {
                 level.setBlockAndUpdate(pos, ModBlocks.DEPLETED_SOIL.get().defaultBlockState());
             } else {
                 return;
             }

             pos = pos.below();
         }
    }
}
