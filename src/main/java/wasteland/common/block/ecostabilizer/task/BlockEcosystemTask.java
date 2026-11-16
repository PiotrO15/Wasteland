package wasteland.common.block.ecostabilizer.task;

import com.lowdragmc.lowdraglib.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib.gui.texture.ItemStackTexture;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import wasteland.common.block.ecostabilizer.AnimalSpawner;
import wasteland.common.registry.BlockGroupRegistry;
import wasteland.common.chunk.ChunkEventSystem;
import wasteland.config.CommonConfig;

import java.util.List;

public record BlockEcosystemTask(int goal, TagKey<Block> blockGroup, boolean optional, List<AnimalSpawner> animalSpawners) implements EcosystemTask {
    public static final ResourceLocation id = new ResourceLocation("wasteland", "block_task");

    public BlockEcosystemTask {
        BlockGroupRegistry.register(blockGroup);
    }

    public static final MapCodec<BlockEcosystemTask> CODEC = RecordCodecBuilder.mapCodec(
            instance -> instance.group(
                    Codec.INT.fieldOf("goal").forGetter(BlockEcosystemTask::goal),
                    TagKey.codec(Registries.BLOCK).fieldOf("block_group").forGetter(BlockEcosystemTask::blockGroup),
                    Codec.BOOL.optionalFieldOf("optional", false).forGetter(BlockEcosystemTask::optional),
                    AnimalSpawner.CODEC.listOf().optionalFieldOf("animal_spawners", List.of()).forGetter(BlockEcosystemTask::animalSpawners)
            ).apply(instance, BlockEcosystemTask::new)
    );

    @Override
    public ResourceLocation id() {
        return id;
    }

    @Override
    public int getGoal() {
        return goal;
    }

    @Override
    public int getProgressValue(BlockPos pos) {
        return ChunkEventSystem.getInstance().getBiodiversity(pos, blockGroup);
    }

    @Override
    public double getProgress(BlockPos pos) {
        return Math.min(1, (double) getProgressValue(pos) / getGoal());
    }

    @Override
    public List<AnimalSpawner> getAnimalSpawners() {
        return animalSpawners;
    }

    @Override
    public IGuiTexture getIcon(RegistryAccess registryAccess) {
        return new ItemStackTexture(BlockGroupRegistry.asItems(blockGroup, registryAccess));
    }

    @Override
    public String[] getTooltip() {
        if (CommonConfig.INSTANCE.taskProgressPercentage.get()) {
            return new String[]{
                    "Ensure enough of these blocks to restore the natural balance"
            };
        } else {
            return new String[]{
                    "Ensure at least " + getGoal() + " blocks of these types in the area"
            };
        }
    }

    public TagKey<Block> getTag() {
        return blockGroup;
    }
}
