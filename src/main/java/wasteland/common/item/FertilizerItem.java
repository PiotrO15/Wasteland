package wasteland.common.item;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import wasteland.common.ModTags;
import wasteland.common.block.ModBlocks;
import wasteland.common.chunk.VerdantChunk;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@SuppressWarnings("unused")
public class FertilizerItem extends Item {
    private static final int MAX_DEPTH = 10;

    private static final ResourceLocation ARID_SAND_ID = new ResourceLocation("atmospheric", "arid_sand");
    private static final ResourceLocation RED_ARID_SAND_ID = new ResourceLocation("atmospheric", "red_arid_sand");

    private static WaveNoiseCache waveNoiseCache;

    private final FertilizerType type;

    public FertilizerItem(FertilizerType type) {
        super(new Item.Properties());
        this.type = type;
    }

    public FertilizerType getType() {
        return type;
    }

    @Override
    public @NotNull InteractionResult useOn(@NotNull UseOnContext context) {
        Player player = context.getPlayer();

        if (context.getHand().equals(InteractionHand.OFF_HAND)) return InteractionResult.PASS;
        if (player == null) return InteractionResult.PASS;

        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();

        if (!type.canReplace(level.getBlockState(pos))) return InteractionResult.PASS;

        if (level instanceof ServerLevel serverLevel) {
            restoreArea(serverLevel, pos, level.getRandom());
            level.playSound(null, pos, type.sound, SoundSource.BLOCKS, 0.5f, 1.0f);

            if (!player.isCreative()) {
                context.getItemInHand().shrink(1);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    public enum FertilizerType {
        AMETHYST(4, SoundEvents.GRAVEL_PLACE, VerdantChunk.MaskType.SOIL_FERTILIZER) {
            @Override
            public boolean canReplace(BlockState state) {
                return state.is(ModBlocks.CRACKED_SAND.get());
            }

            @Override
            public BlockState getReplacement(ServerLevel level, BlockPos pos, int depth) {
                return ModBlocks.DEPLETED_SOIL.get().defaultBlockState();
            }
        },
        INDUSTRIAL(6, SoundEvents.GRAVEL_PLACE, VerdantChunk.MaskType.SOIL_FERTILIZER) {
            @Override
            public boolean canReplace(BlockState state) {
                return state.is(ModBlocks.CRACKED_SAND.get());
            }

            @Override
            public BlockState getReplacement(ServerLevel level, BlockPos pos, int depth) {
                return ModBlocks.DEPLETED_SOIL.get().defaultBlockState();
            }
        },
        ARID(6, SoundEvents.SAND_PLACE, VerdantChunk.MaskType.SOIL_FERTILIZER) {
            @Override
            public boolean canReplace(BlockState state) {
                return state.is(ModBlocks.CRACKED_SAND.get());
            }

            @Override
            public BlockState getReplacement(ServerLevel level, BlockPos pos, int depth) {
                return selectSand(level, pos, Blocks.SAND, ARID_SAND_ID);
            }
        },
        BADLANDS(6, SoundEvents.SAND_PLACE, VerdantChunk.MaskType.SOIL_FERTILIZER) {
            @Override
            public boolean canReplace(BlockState state) {
                return state.is(ModBlocks.CRACKED_SAND.get());
            }

            @Override
            public BlockState getReplacement(ServerLevel level, BlockPos pos, int depth) {
                if (depth == 0 && pos.getY() <= 74) {
                    return selectSand(level, pos, Blocks.RED_SAND, RED_ARID_SAND_ID);
                }
                return level.getChunkSource().randomState().surfaceSystem()
                        .getBand(pos.getX(), pos.getY(), pos.getZ());
            }
        },
        MUD(6, SoundEvents.MUD_PLACE, VerdantChunk.MaskType.MUD_FERTILIZER) {
            @Override
            public boolean canReplace(BlockState state) {
                return state.is(ModTags.Blocks.MUD_CONVERTIBLE);
            }

            @Override
            public BlockState getReplacement(ServerLevel level, BlockPos pos, int depth) {
                return Blocks.MUD.defaultBlockState();
            }
        },
        COARSE(6, SoundEvents.GRAVEL_PLACE, VerdantChunk.MaskType.COARSE_FERTILIZER) {
            @Override
            public boolean canReplace(BlockState state) {
                return state.is(ModTags.Blocks.MUD_CONVERTIBLE) && !state.is(Blocks.COARSE_DIRT);
            }

            @Override
            public BlockState getReplacement(ServerLevel level, BlockPos pos, int depth) {
                return Blocks.COARSE_DIRT.defaultBlockState();
            }
        };

        public final int size;
        public final SoundEvent sound;
        public final VerdantChunk.MaskType maskType;

        FertilizerType(int size, SoundEvent sound, VerdantChunk.MaskType maskType) {
            this.size = size;
            this.sound = sound;
            this.maskType = maskType;
        }

        public abstract boolean canReplace(BlockState state);

        public abstract BlockState getReplacement(ServerLevel level, BlockPos pos, int depth);
    }

    private static BlockState selectSand(ServerLevel level, BlockPos pos, Block primary, ResourceLocation secondaryId) {
        if (samplePattern(level.getSeed(), pos.getX(), pos.getZ())) {
            return resolveBlockState(secondaryId, primary);
        }
        return primary.defaultBlockState();
    }

    private static boolean samplePattern(long seed, int x, int z) {
        WaveNoiseCache cache = getWaveNoise(seed);
        double sx = x / 1.5;
        double sz = z / 1.5;
        double rotated = sx * 0.85 + sz * 0.52;
        double warp = cache.warpNoise.getValue(sx * 0.055, sz * 0.055) * 4.5;
        double detail = cache.detailNoise.getValue(sx * 0.16, sz * 0.16) * 0.25;
        double wave = Math.sin((rotated + warp) * 0.65) + detail;
        return wave > 0.0;
    }

    private static WaveNoiseCache getWaveNoise(long seed) {
        WaveNoiseCache cache = waveNoiseCache;
        if (cache != null && cache.seed == seed) {
            return cache;
        }
        SimplexNoise warpNoise = new SimplexNoise(new LegacyRandomSource(seed ^ 0x5A17D04EL));
        SimplexNoise detailNoise = new SimplexNoise(new LegacyRandomSource(seed ^ 0x2F3B9C1DL));
        cache = new WaveNoiseCache(seed, warpNoise, detailNoise);
        waveNoiseCache = cache;
        return cache;
    }

    private static BlockState resolveBlockState(ResourceLocation id, Block fallback) {
        Block block = ForgeRegistries.BLOCKS.getValue(id);
        if (block == null || block == Blocks.AIR) {
            return fallback.defaultBlockState();
        }
        return block.defaultBlockState();
    }

    private record WaveNoiseCache(long seed, SimplexNoise warpNoise, SimplexNoise detailNoise) {
    }

    private void restoreArea(ServerLevel level, BlockPos origin, RandomSource random) {
        int size = type.size;

        int min = -(size / 2);
        int max = min + size - 1;
        int guaranteedQuota = (size - 2) * (size - 2);

        double center = (min + max) / 2.0;
        double maxDist = Math.sqrt(2) * (size / 2.0);

        int restoredCount = 0;

        for (int dx = min + 1; dx <= max - 1; dx++) {
            for (int dz = min + 1; dz <= max - 1; dz++) {
                BlockPos columnTop = findSurface(level, origin.offset(dx, 0, dz), type);
                if (columnTop == null) continue;

                restoreColumn(level, columnTop, type);
                restoredCount++;
            }
        }

        List<int[]> outerOffsets = new ArrayList<>();
        for (int dx = min; dx <= max; dx++) {
            for (int dz = min; dz <= max; dz++) {
                if (dx == min || dx == max || dz == min || dz == max) {
                    outerOffsets.add(new int[]{dx, dz});
                }
            }
        }

        for (int i = outerOffsets.size() - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            int[] tmp = outerOffsets.get(i);
            outerOffsets.set(i, outerOffsets.get(j));
            outerOffsets.set(j, tmp);
        }
        outerOffsets.sort(Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1]));

        for (int[] off : outerOffsets) {
            int dx = off[0];
            int dz = off[1];

            BlockPos columnTop = findSurface(level, origin.offset(dx, 0, dz), type);
            if (columnTop == null) continue;

            if (restoredCount >= guaranteedQuota) {
                double dist = Math.sqrt(Math.pow(dx - center, 2) + Math.pow(dz - center, 2));
                double normalized = dist / maxDist;
                double noisy = normalized + (random.nextDouble() - 0.5) * 0.5;
                if (noisy > 0.55) continue;
            }

            restoreColumn(level, columnTop, type);
            restoredCount++;
        }
    }

    public static @Nullable BlockPos findColumnSurface(ServerLevel level, int x, int z, FertilizerType type) {
        int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        int minY = level.getMinBuildHeight();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(x, topY, z);

        while (cursor.getY() >= minY) {
            BlockState state = level.getBlockState(cursor);
            if (type.canReplace(state)) {
                return cursor.immutable();
            }
            if (state.isAir()
                    || !state.getFluidState().isEmpty()
                    || state.is(BlockTags.LEAVES)
                    || state.is(BlockTags.SNOW)
                    || state.is(ModBlocks.DEAD_LOG.get())
                    || state.is(ModBlocks.OVERGROWN_DEAD_LOG.get())
                    || state.is(ModBlocks.DEAD_MUSHROOM_STEM.get())
                    || state.canBeReplaced()) {
                cursor.move(Direction.DOWN);
            } else {
                return null;
            }
        }
        return null;
    }

    public static boolean hasReplaceableInSubchunk(ServerLevel level, BlockPos subchunkOrigin, FertilizerType type) {
        int baseX = subchunkOrigin.getX();
        int baseZ = subchunkOrigin.getZ();

        for (int dx = 0; dx < VerdantChunk.SUBCHUNK_SIZE; dx++) {
            for (int dz = 0; dz < VerdantChunk.SUBCHUNK_SIZE; dz++) {
                if (findColumnSurface(level, baseX + dx, baseZ + dz, type) != null) {
                    return true;
                }
            }
        }
        return false;
    }

    public static void applyEcostabilizerPatch(ServerLevel level, @Nullable BlockPos subchunkOrigin, FertilizerType type) {
        if (subchunkOrigin == null) return;

        RandomSource random = level.getRandom();
        int baseX = subchunkOrigin.getX();
        int baseZ = subchunkOrigin.getZ();

        int min = -1;
        int max = VerdantChunk.SUBCHUNK_SIZE;
        double center = (min + max) / 2.0;
        double maxDist = Math.sqrt(2) * 3.0;

        BlockPos soundPos = null;
        BlockPos.MutableBlockPos loadedCheck = new BlockPos.MutableBlockPos();

        for (int dx = min; dx <= max; dx++) {
            for (int dz = min; dz <= max; dz++) {
                if (dx == min || dx == max || dz == min || dz == max) {
                    double dist = Math.sqrt(Math.pow(dx - center, 2) + Math.pow(dz - center, 2));
                    double normalized = dist / maxDist;
                    double noisy = normalized + (random.nextDouble() - 0.5) * 0.5;
                    if (noisy > 0.65) continue;
                }

                int x = baseX + dx;
                int z = baseZ + dz;
                loadedCheck.set(x, subchunkOrigin.getY(), z);
                if (!level.isLoaded(loadedCheck)) continue;

                BlockPos columnTop = findColumnSurface(level, x, z, type);
                if (columnTop == null) continue;

                restoreColumn(level, columnTop, type);
                if (soundPos == null) {
                    soundPos = columnTop;
                }
            }
        }

        if (soundPos != null) {
            level.playSound(null, soundPos, type.sound, SoundSource.BLOCKS, 0.5f, 1.0f);
        }

        VerdantChunk.getChunk(subchunkOrigin, level).setMask(subchunkOrigin, type.maskType);
    }

    private static BlockPos findSurface(Level level, BlockPos pos, FertilizerType type) {
        for (int dy = 2; dy >= -2; dy--) {
            BlockPos candidate = pos.above(dy);
            if (type.canReplace(level.getBlockState(candidate))
                    && !type.canReplace(level.getBlockState(candidate.above()))) {
                return candidate;
            }
        }
        return null;
    }

    private static void restoreColumn(ServerLevel level, BlockPos pos, FertilizerType type) {
        level.sendParticles(
                ParticleTypes.SCRAPE,
                pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5,
                8, 0.1, 0.25, 0.1, 1
        );

        for (int depth = 0; depth < MAX_DEPTH; depth++) {
            if (type.canReplace(level.getBlockState(pos))) {
                level.setBlockAndUpdate(pos, type.getReplacement(level, pos, depth));
            } else {
                return;
            }

            pos = pos.below();
        }
    }
}
