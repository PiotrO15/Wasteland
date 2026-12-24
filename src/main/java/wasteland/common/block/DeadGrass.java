package wasteland.common.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.common.PlantType;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import wasteland.common.ModTags;

public class DeadGrass extends BushBlock {
    private static final ResourceLocation ARID_SAND_ID = new ResourceLocation("atmospheric", "arid_sand");
    private static final ResourceLocation RED_ARID_SAND_ID = new ResourceLocation("atmospheric", "red_arid_sand");
    private static final ResourceLocation ARID_SPROUTS_ID = new ResourceLocation("atmospheric", "arid_sprouts");
    private static final ResourceLocation SHORT_DRY_GRASS_ID = new ResourceLocation("minecraft", "short_dry_grass");

    private final VoxelShape SHAPE;

    public DeadGrass(int height) {
        super(BlockBehaviour.Properties.of()
                .mapColor(MapColor.COLOR_GRAY)
                .strength(0.0F)
                .noCollission()
                .instabreak()
                .sound(SoundType.GRASS)
                .offsetType(BlockBehaviour.OffsetType.XZ)
                .replaceable()
        );
        SHAPE = Block.box(2.0D, 0.0D, 2.0D, 14.0D, height, 14.0D);
    }

    @Override
    public PlantType getPlantType(BlockGetter world, BlockPos pos) {
        return PlantType.DESERT;
    }

    @Override
    public @NotNull BlockState updateShape(@NotNull BlockState state, @NotNull Direction direction, @NotNull BlockState neighborState, @NotNull LevelAccessor level, @NotNull BlockPos pos, @NotNull BlockPos neighborPos) {
        BlockState transformed = getTransformedState(level.getBlockState(pos.below()));
        if (transformed != null) {
            return transformed;
        }
        return super.updateShape(state, direction, neighborState, level, pos, neighborPos);
    }

    private static @Nullable BlockState getTransformedState(BlockState ground) {
        if (ground.is(Blocks.SAND) || isBlock(ground, ARID_SAND_ID)) {
            return resolveBlockState(ARID_SPROUTS_ID);
        }
        if (ground.is(Blocks.RED_SAND) || isBlock(ground, RED_ARID_SAND_ID) || ground.is(BlockTags.TERRACOTTA)) {
            return resolveBlockState(SHORT_DRY_GRASS_ID);
        }
        if (ground.is(BlockTags.DIRT) && !ground.is(ModTags.Blocks.RUINED_SOIL)) {
            return Blocks.GRASS.defaultBlockState();
        }
        return null;
    }

    private static boolean isBlock(BlockState state, ResourceLocation id) {
        Block block = ForgeRegistries.BLOCKS.getValue(id);
        return block != null && block != Blocks.AIR && state.is(block);
    }

    private static @Nullable BlockState resolveBlockState(ResourceLocation id) {
        Block block = ForgeRegistries.BLOCKS.getValue(id);
        if (block == null || block == Blocks.AIR) {
            return null;
        }
        return block.defaultBlockState();
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader world, BlockPos pos) {
        return world.getBlockState(pos.below()).getBlock() == ModBlocks.CRACKED_SAND.get() || world.getBlockState(pos.below()).is(BlockTags.DIRT);
    }

    @Override
    public @NotNull VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext reader) {
        return SHAPE;
    }
}
