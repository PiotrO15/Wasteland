package wasteland.common.item;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.QuartPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import wasteland.common.chunk.VerdantChunk;

import java.util.*;
import java.util.function.Predicate;

@SuppressWarnings("unused")
public class SeedMixItem extends Item {
    public static final double ECOSTABILIZER_SKIP_CHANCE = 0.6;
    private static final int Y_SPREAD = 2;

    public enum Placement {
        LAND(false),
        WATER_SURFACE(true),
        FLOATING_WATER(true),
        SHALLOW_WATER(true),
        UNDERWATER(true),
        SHORELINE(false),
        LAND_OR_SHALLOW_WATER(true);

        final boolean water;

        Placement(boolean water) {
            this.water = water;
        }
    }

    private record SeedEntry(
            ResourceLocation blockId, @Nullable ResourceLocation bodyBlockId,
            int weight, int radius, int tries, int minHeight, int maxHeight,
            Placement placement, @Nullable String gradientProperty
    ) {
        boolean isTallColumn() {
            return bodyBlockId != null;
        }
    }

    private final List<SeedEntry> entries = new ArrayList<>();
    private final EnumSet<Placement> usedPlacements = EnumSet.noneOf(Placement.class);
    private boolean hasWaterPlacement = false;
    private int totalWeight = 0;

    public SeedMixItem() {
        super(new Item.Properties());
    }

    public SeedMixItem add(String blockId, int weight, int radius, int tries) {
        return add(blockId, weight, radius, tries, Placement.LAND, null);
    }

    public SeedMixItem add(String blockId, int weight, int radius, int tries, Placement placement) {
        return add(blockId, weight, radius, tries, placement, null);
    }

    public SeedMixItem add(String blockId, int weight, int radius, int tries, Placement placement, @Nullable String gradientProperty) {
        return addEntry(new ResourceLocation(blockId), null, weight, radius, tries, 1, 1, placement, gradientProperty);
    }

    public SeedMixItem addTall(String topBlockId, String bodyBlockId, int weight, int radius, int tries, int minHeight, int maxHeight) {
        return addTall(topBlockId, bodyBlockId, weight, radius, tries, minHeight, maxHeight, Placement.LAND);
    }

    public SeedMixItem addTall(String topBlockId, String bodyBlockId, int weight, int radius, int tries, int minHeight, int maxHeight, Placement placement) {
        int safeMin = Math.max(1, minHeight);
        return addEntry(new ResourceLocation(topBlockId), new ResourceLocation(bodyBlockId), weight, radius, tries, safeMin, Math.max(safeMin, maxHeight), placement, null);
    }

    private SeedMixItem addEntry(
            ResourceLocation blockId, @Nullable ResourceLocation bodyBlockId,
            int weight, int radius, int tries, int minHeight, int maxHeight,
            @Nullable Placement placement, @Nullable String gradientProperty
    ) {
        int safeWeight = Math.max(0, weight);
        Placement safePlacement = placement == null ? Placement.LAND : placement;
        entries.add(new SeedEntry(blockId, bodyBlockId, safeWeight, Math.max(0, radius), Math.max(1, tries), minHeight, maxHeight, safePlacement, gradientProperty));
        if (safeWeight > 0) {
            usedPlacements.add(safePlacement);
            hasWaterPlacement |= safePlacement.water;
            totalWeight += safeWeight;
        }
        return this;
    }

    @Override
    public @NotNull InteractionResult useOn(@NotNull UseOnContext ctx) {
        if (ctx.getHand().equals(InteractionHand.OFF_HAND)) return InteractionResult.PASS;
        Level level = ctx.getLevel();
        BlockPos origin = ctx.getClickedPos().relative(ctx.getClickedFace());
        if (level instanceof ServerLevel serverLevel) {
            return tryApplyManual(serverLevel, origin, ctx.getPlayer(), ctx.getItemInHand())
                    ? InteractionResult.CONSUME
                    : InteractionResult.PASS;
        }
        return canApplyManual(level, origin) ? InteractionResult.SUCCESS : InteractionResult.PASS;
    }

    @Override
    public @NotNull InteractionResultHolder<ItemStack> use(@NotNull Level level, @NotNull Player player, @NotNull InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (hand.equals(InteractionHand.OFF_HAND) || !hasWaterPlacement) return InteractionResultHolder.pass(stack);

        BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
        if (hit.getType() != HitResult.Type.BLOCK || !isWaterSource(level, hit.getBlockPos())) {
            return InteractionResultHolder.pass(stack);
        }

        BlockPos hitPos = hit.getBlockPos();
        if (level instanceof ServerLevel serverLevel) {
            if (tryApplyManual(serverLevel, hitPos, player, stack)) return InteractionResultHolder.consume(stack);

            BlockPos floor = findWaterFloorFrom(serverLevel, hitPos.getX(), hitPos.getY(), hitPos.getZ());
            if (floor != null && tryApplyManual(serverLevel, floor, player, stack)) return InteractionResultHolder.consume(stack);

            return InteractionResultHolder.pass(stack);
        }

        if (canApplyManual(level, hitPos)) return InteractionResultHolder.success(stack);

        BlockPos floor = findWaterFloorFrom(level, hitPos.getX(), hitPos.getY(), hitPos.getZ());
        if (floor != null && canApplyManual(level, floor)) return InteractionResultHolder.success(stack);

        return InteractionResultHolder.pass(stack);
    }

    private boolean canApplyManual(Level level, BlockPos origin) {
        if (totalWeight <= 0) return false;
        for (SeedEntry entry : entries) {
            if (entry.weight > 0 && findPlantableY(level, origin.getX(), origin.getY(), origin.getZ(), entry) != null) {
                return true;
            }
        }
        return false;
    }

    private boolean tryApplyManual(ServerLevel level, BlockPos origin, @Nullable Player player, ItemStack stack) {
        if (totalWeight <= 0) return false;

        RandomSource random = level.getRandom();
        List<SeedEntry> surviving = new ArrayList<>();
        int sum = 0;
        for (SeedEntry entry : entries) {
            if (entry.weight > 0 && findPlantableY(level, origin.getX(), origin.getY(), origin.getZ(), entry) != null) {
                surviving.add(entry);
                sum += entry.weight;
            }
        }
        if (sum <= 0) return false;

        SeedEntry chosen = pickWeighted(surviving, sum, random);
        if (placePatch(level, origin, chosen, random) <= 0) return false;

        level.playSound(null, origin, SoundEvents.GRASS_PLACE, SoundSource.BLOCKS, 0.6f, 1.0f);
        if (player != null && !player.isCreative()) stack.shrink(1);
        return true;
    }

    public static boolean shouldSkipSubchunk(ServerLevel level, BlockPos subchunkOrigin) {
        int qx = QuartPos.fromBlock(subchunkOrigin.getX());
        int qz = QuartPos.fromBlock(subchunkOrigin.getZ());
        long hash = level.getSeed() ^ 0x6E3B4A91C5D2F107L;
        hash = hash * 6364136223846793005L + qx * 1442695040888963407L;
        hash = hash * 6364136223846793005L + qz * 2685821657736338717L;
        hash ^= (hash >>> 33);
        hash *= 0xff51afd7ed558ccdL;
        hash ^= (hash >>> 33);
        return ((hash >>> 11) * 0x1.0p-53) < ECOSTABILIZER_SKIP_CHANCE;
    }

    public boolean canApplyToSubchunk(ServerLevel level, BlockPos subchunkOrigin) {
        if (totalWeight <= 0 || shouldSkipSubchunk(level, subchunkOrigin)) return false;

        int baseX = subchunkOrigin.getX();
        int baseZ = subchunkOrigin.getZ();
        for (int dx = 0; dx < VerdantChunk.SUBCHUNK_SIZE; dx++) {
            for (int dz = 0; dz < VerdantChunk.SUBCHUNK_SIZE; dz++) {
                for (Placement placement : usedPlacements) {
                    BlockPos pos = findColumnPos(level, baseX + dx, baseZ + dz, placement);
                    if (pos == null) continue;
                    for (SeedEntry entry : entries) {
                        if (entry.weight > 0 && entry.placement == placement && canPlaceEntryAt(level, pos, entry)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    public static void applyEcostabilizerPatch(ServerLevel level, @Nullable BlockPos subchunkOrigin, SeedMixItem seedMix) {
        if (subchunkOrigin == null || seedMix.totalWeight <= 0) return;

        RandomSource random = level.getRandom();
        int baseX = subchunkOrigin.getX();
        int baseZ = subchunkOrigin.getZ();
        Map<SeedEntry, List<BlockPos>> validByEntry = new LinkedHashMap<>();
        int matchingWeight = 0;

        for (int dx = 0; dx < VerdantChunk.SUBCHUNK_SIZE; dx++) {
            for (int dz = 0; dz < VerdantChunk.SUBCHUNK_SIZE; dz++) {
                EnumMap<Placement, BlockPos> spots = new EnumMap<>(Placement.class);
                for (Placement p : seedMix.usedPlacements) {
                    BlockPos pos = findColumnPos(level, baseX + dx, baseZ + dz, p);
                    if (pos != null) spots.put(p, pos);
                }
                if (spots.isEmpty()) continue;

                for (SeedEntry entry : seedMix.entries) {
                    BlockPos spot = entry.weight > 0 ? spots.get(entry.placement) : null;
                    if (spot != null && canPlaceEntryAt(level, spot, entry)) {
                        List<BlockPos> list = validByEntry.get(entry);
                        if (list == null) {
                            list = new ArrayList<>();
                            validByEntry.put(entry, list);
                            matchingWeight += entry.weight;
                        }
                        list.add(spot);
                    }
                }
            }
        }

        if (matchingWeight > 0) {
            SeedEntry chosen = pickWeighted(new ArrayList<>(validByEntry.keySet()), matchingWeight, random);
            List<BlockPos> spots = validByEntry.get(chosen);
            BlockPos center = spots.get(random.nextInt(spots.size()));
            if (seedMix.placePatch(level, center, chosen, random) > 0) {
                level.playSound(null, center, SoundEvents.GRASS_PLACE, SoundSource.BLOCKS, 0.5f, 1.0f);
            }
        }

        VerdantChunk.getChunk(subchunkOrigin, level).setMask(subchunkOrigin, VerdantChunk.MaskType.SEED_MIX);
    }

    private int placePatch(ServerLevel level, BlockPos center, SeedEntry entry, RandomSource random) {
        Block block = resolveBlock(entry.blockId);
        Block bodyBlock = entry.isTallColumn() ? resolveBlock(entry.bodyBlockId) : null;
        if (block == null || (entry.isTallColumn() && bodyBlock == null)) return 0;

        int placed = 0;
        BlockPos.MutableBlockPos loadedCheck = new BlockPos.MutableBlockPos();

        for (int i = 0; i < entry.tries; i++) {
            int dx = (i > 0 && entry.radius > 0) ? random.nextInt(entry.radius + 1) - random.nextInt(entry.radius + 1) : 0;
            int dz = (i > 0 && entry.radius > 0) ? random.nextInt(entry.radius + 1) - random.nextInt(entry.radius + 1) : 0;

            int x = center.getX() + dx;
            int z = center.getZ() + dz;
            loadedCheck.set(x, center.getY(), z);
            if (!level.isLoaded(loadedCheck)) continue;

            BlockPos target = findPlantableY(level, x, center.getY(), z, entry);
            if (target == null) continue;

            double score = centerScore(dx, dz, entry.radius, random);
            if (entry.isTallColumn()) {
                placeTallColumn(level, target, block, bodyBlock, entry, score);
            } else {
                placeSingleOrDouble(level, target, buildState(block, entry, score, random));
            }
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, target.getX() + 0.5, target.getY() + 0.3, target.getZ() + 0.5, 2, 0.2, 0.15, 0.2, 0.0);
            placed++;
        }
        return placed;
    }

    private static void placeSingleOrDouble(ServerLevel level, BlockPos pos, BlockState state) {
        if (isDoublePlant(state)) {
            BlockPos above = pos.above();
            BlockState lower = DoublePlantBlock.copyWaterloggedFrom(level, pos, state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER));
            BlockState upper = DoublePlantBlock.copyWaterloggedFrom(level, above, state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
            level.setBlock(pos, lower, Block.UPDATE_CLIENTS);
            level.setBlock(above, upper, Block.UPDATE_ALL);
            level.blockUpdated(pos, lower.getBlock());
        } else {
            level.setBlock(pos, DoublePlantBlock.copyWaterloggedFrom(level, pos, state), Block.UPDATE_ALL);
        }
    }

    private static void placeTallColumn(ServerLevel level, BlockPos basePos, Block topBlock, Block bodyBlock, SeedEntry entry, double score) {
        int range = entry.maxHeight - entry.minHeight + 1;
        int targetHeight = entry.minHeight + Math.min(range - 1, (int) Math.floor(score * range));

        int height = 1;
        while (height < targetHeight && level.getBlockState(basePos.above(height)).isAir()) {
            height++;
        }

        if (height == 1) {
            BlockState single = setBoolProp(topBlock.defaultBlockState(), "top", false);
            level.setBlock(basePos, DoublePlantBlock.copyWaterloggedFrom(level, basePos, single), Block.UPDATE_ALL);
            return;
        }

        BlockState bottomBody = setBoolProp(bodyBlock.defaultBlockState(), "bottom", true);
        BlockState middleBody = setBoolProp(bodyBlock.defaultBlockState(), "bottom", false);
        BlockState topState = setBoolProp(topBlock.defaultBlockState(), "top", true);

        for (int h = 0; h < height - 1; h++) {
            BlockPos partPos = basePos.above(h);
            level.setBlock(partPos, DoublePlantBlock.copyWaterloggedFrom(level, partPos, h == 0 ? bottomBody : middleBody), Block.UPDATE_CLIENTS);
        }
        BlockPos topPos = basePos.above(height - 1);
        level.setBlock(topPos, DoublePlantBlock.copyWaterloggedFrom(level, topPos, topState), Block.UPDATE_ALL);
        for (int h = 0; h < height - 1; h++) {
            BlockPos partPos = basePos.above(h);
            level.blockUpdated(partPos, level.getBlockState(partPos).getBlock());
        }
    }

    private static BlockState buildState(Block block, SeedEntry entry, double score, RandomSource random) {
        BlockState state = block.defaultBlockState();
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.Plane.HORIZONTAL.getRandomDirection(random));
        }
        if (entry.gradientProperty != null) {
            Property<?> prop = block.getStateDefinition().getProperty(entry.gradientProperty);
            if (prop != null) state = applyGradient(state, prop, score);
        }
        return state;
    }

    private static <T extends Comparable<T>> BlockState applyGradient(BlockState state, Property<T> prop, double score) {
        List<T> values = new ArrayList<>(prop.getPossibleValues());
        if (values.isEmpty()) return state;
        Collections.sort(values);
        return state.setValue(prop, values.get(Math.min(values.size() - 1, (int) Math.floor(score * values.size()))));
    }

    private static double centerScore(int dx, int dz, int radius, RandomSource random) {
        double normDist = radius <= 0 ? 0.0 : Math.min(1.0, Math.hypot(dx, dz) / (radius * 1.15));
        return Mth.clamp((1.0 - normDist) + (random.nextDouble() - 0.5) * 0.45, 0.0, 1.0);
    }

    private static SeedEntry pickWeighted(List<SeedEntry> pool, int weightSum, RandomSource random) {
        int roll = random.nextInt(weightSum);
        for (SeedEntry entry : pool) {
            roll -= entry.weight;
            if (roll < 0) return entry;
        }
        return pool.get(0);
    }

    private static @Nullable Block resolveBlock(@Nullable ResourceLocation id) {
        if (id == null) return null;
        Block block = ForgeRegistries.BLOCKS.getValue(id);
        return (block == null || block == Blocks.AIR) ? null : block;
    }

    private static BlockState setBoolProp(BlockState state, String name, boolean value) {
        return state.getBlock().getStateDefinition().getProperty(name) instanceof BooleanProperty prop
                ? state.setValue(prop, value)
                : state;
    }

    private static @Nullable BlockPos findPlantableY(Level level, int x, int baseY, int z, SeedEntry entry) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(x, baseY, z);
        if (canPlaceEntryAt(level, cursor, entry)) return cursor.immutable();
        for (int dy = 1; dy <= Y_SPREAD; dy++) {
            if (canPlaceEntryAt(level, cursor.set(x, baseY + dy, z), entry)) return cursor.immutable();
            if (canPlaceEntryAt(level, cursor.set(x, baseY - dy, z), entry)) return cursor.immutable();
        }
        return null;
    }

    private static @Nullable BlockPos findColumnPos(ServerLevel level, int x, int z, Placement placement) {
        return switch (placement) {
            case LAND -> findAirAbove(level, x, z, below -> isSolidGround(level.getBlockState(below)));
            case SHORELINE -> findAirAbove(level, x, z, below -> isSolidGround(level.getBlockState(below)) && hasAdjacentWater(level, below));
            case WATER_SURFACE -> findAirAbove(level, x, z, below -> isWaterSource(level, below));
            case FLOATING_WATER -> {
                BlockPos above = findAirAbove(level, x, z, below -> isWaterSource(level, below));
                yield above != null ? above.below() : null;
            }
            case UNDERWATER -> findWaterFloor(level, x, z);
            case SHALLOW_WATER -> findShallowWater(level, x, z);
            case LAND_OR_SHALLOW_WATER -> {
                BlockPos shallow = findShallowWater(level, x, z);
                yield shallow != null ? shallow : findAirAbove(level, x, z, below -> isSolidGround(level.getBlockState(below)));
            }
        };
    }

    private static @Nullable BlockPos findAirAbove(ServerLevel level, int x, int z, Predicate<BlockPos> belowMatches) {
        int minY = level.getMinBuildHeight();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        while (cursor.getY() > minY) {
            BlockState at = level.getBlockState(cursor);
            if (at.isAir()) {
                BlockPos below = cursor.below();
                if (belowMatches.test(below)) return cursor.immutable();
                BlockState belowState = level.getBlockState(below);
                if (!isCover(belowState)) return null;
            } else if (!isCover(at)) {
                return null;
            }
            cursor.move(Direction.DOWN);
        }
        return null;
    }

    private static @Nullable BlockPos findWaterFloor(ServerLevel level, int x, int z) {
        return findWaterFloorFrom(level, x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1, z);
    }

    private static @Nullable BlockPos findWaterFloorFrom(Level level, int x, int startY, int z) {
        int minY = level.getMinBuildHeight();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(x, startY, z);
        while (cursor.getY() > minY) {
            BlockState at = level.getBlockState(cursor);
            if (at.is(Blocks.WATER) && at.getFluidState().isSource()) {
                if (isSolidGround(level.getBlockState(cursor.below()))) return cursor.immutable();
            } else if (!isCover(at) && !at.getFluidState().is(FluidTags.WATER)) {
                return null;
            }
            cursor.move(Direction.DOWN);
        }
        return null;
    }

    private static @Nullable BlockPos findShallowWater(ServerLevel level, int x, int z) {
        BlockPos floor = findWaterFloor(level, x, z);
        return (floor != null && level.getBlockState(floor.above()).isAir()) ? floor : null;
    }

    private static boolean isCover(BlockState state) {
        return state.isAir() || state.is(BlockTags.LEAVES) || state.is(BlockTags.SNOW);
    }

    private static boolean isSolidGround(BlockState state) {
        return !state.isAir() && state.getFluidState().isEmpty()
                && !state.is(BlockTags.LEAVES) && !state.is(BlockTags.SNOW) && !state.canBeReplaced();
    }

    private static boolean isWaterSource(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.is(Blocks.WATER) && state.getFluidState().isSource();
    }

    private static boolean hasAdjacentWater(Level level, BlockPos groundPos) {
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos neighbor = groundPos.relative(dir);
            if (level.getFluidState(neighbor).is(FluidTags.WATER) || level.getBlockState(neighbor).is(Blocks.FROSTED_ICE)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isDoublePlant(BlockState state) {
        return state.getBlock() instanceof DoublePlantBlock || state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF);
    }

    private static boolean matchesEnvironment(Level level, BlockPos pos, Placement placement, boolean doublePlant) {
        return switch (placement) {
            case LAND -> level.getBlockState(pos).isAir() && isSolidGround(level.getBlockState(pos.below()))
                    && (!doublePlant || level.getBlockState(pos.above()).isAir());
            case SHORELINE -> level.getBlockState(pos).isAir() && isSolidGround(level.getBlockState(pos.below()))
                    && hasAdjacentWater(level, pos.below()) && (!doublePlant || level.getBlockState(pos.above()).isAir());
            case WATER_SURFACE -> level.getBlockState(pos).isAir() && isWaterSource(level, pos.below())
                    && (!doublePlant || level.getBlockState(pos.above()).isAir());
            case FLOATING_WATER -> isWaterSource(level, pos) && level.getBlockState(pos.above()).isAir();
            case SHALLOW_WATER -> isWaterSource(level, pos) && isSolidGround(level.getBlockState(pos.below()))
                    && level.getBlockState(pos.above()).isAir();
            case UNDERWATER -> isWaterSource(level, pos) && isSolidGround(level.getBlockState(pos.below()))
                    && (!doublePlant || isWaterSource(level, pos.above()));
            case LAND_OR_SHALLOW_WATER -> matchesEnvironment(level, pos, Placement.LAND, doublePlant)
                    || matchesEnvironment(level, pos, Placement.SHALLOW_WATER, doublePlant);
        };
    }

    private static boolean canPlaceEntryAt(Level level, BlockPos pos, SeedEntry entry) {
        Block block = resolveBlock(entry.blockId);
        if (block == null) return false;
        if (entry.isTallColumn()) {
            if (resolveBlock(entry.bodyBlockId) == null) return false;
            if (!matchesEnvironment(level, pos, entry.placement, false)) return false;
            for (int h = 1; h < entry.minHeight; h++) {
                if (!level.getBlockState(pos.above(h)).isAir()) return false;
            }
            return DoublePlantBlock.copyWaterloggedFrom(level, pos, block.defaultBlockState()).canSurvive(level, pos);
        }

        BlockState state = block.defaultBlockState();
        if (!matchesEnvironment(level, pos, entry.placement, isDoublePlant(state))) return false;
        if (entry.placement == Placement.FLOATING_WATER) return true;

        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
            state = state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER);
        }
        return DoublePlantBlock.copyWaterloggedFrom(level, pos, state).canSurvive(level, pos);
    }
}
