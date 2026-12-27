package wasteland.common.chunk;

import com.lowdragmc.mbd2.common.machine.MBDMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.util.TriPredicate;
import org.jetbrains.annotations.Nullable;
import wasteland.Wasteland;
import wasteland.common.block.ecostabilizer.AnimalEvents;
import wasteland.common.block.ecostabilizer.AnimalSpawner;
import wasteland.common.block.ecostabilizer.Ecosystem;
import wasteland.common.block.ecostabilizer.EcosystemDefinition;
import wasteland.common.block.ecostabilizer.task.BiomeEcosystemTask;
import wasteland.common.block.ecostabilizer.task.EcosystemTask;
import wasteland.common.item.FertilizerItem;
import wasteland.common.item.SeedMixItem;
import wasteland.common.packet.SyncRadiusMapPacket;
import wasteland.common.registry.AnimalGroupRegistry;
import wasteland.common.registry.BlockGroupRegistry;
import wasteland.config.CommonConfig;

import java.util.*;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

public class ChunkEventSystem {
    private static final Map<Integer, List<int[]>> SPIRAL_CACHE = new HashMap<>();
    private static final int SAMPLE_AREA = 16;
    private static final int MASK_EXHAUSTED_COOLDOWN_TICKS = 100;

    private static final class SpiralMaskState {
        int index;
        int radius;
        long nextRetryTick;
        Object lastSource;
    }

    private static final class PendingUpdates {
        final Map<TagKey<Block>, Integer> blockDeltas = new HashMap<>();
        final EnumMap<BiomeEcosystemTask.BiomeType, Integer> biomeDeltas = new EnumMap<>(BiomeEcosystemTask.BiomeType.class);
        final Map<TagKey<EntityType<?>>, Integer> animalDeltas = new HashMap<>();

        boolean hasNonZeroDelta() {
            for (int delta : blockDeltas.values()) {
                if (delta != 0) return true;
            }
            for (int delta : biomeDeltas.values()) {
                if (delta != 0) return true;
            }
            for (int delta : animalDeltas.values()) {
                if (delta != 0) return true;
            }
            return false;
        }
    }

    private final Map<BlockPos, Map<TagKey<Block>, Integer>> blockData =  new HashMap<>();
    private final Map<BlockPos, EnumMap<BiomeEcosystemTask.BiomeType, Integer>> biomeData = new HashMap<>();
    private final Map<BlockPos, MBDMachine> machineData = new HashMap<>();
    private final Map<BlockPos, Integer> machineRadius = new HashMap<>();
    private final Map<BlockPos, Map<TagKey<EntityType<?>>, Integer>> animalData = new HashMap<>();
    private final Map<BlockPos, List<AnimalSpawner>> cachedAnimalSpawners = new HashMap<>();
    private final Map<BlockPos, EnumMap<VerdantChunk.MaskType, SpiralMaskState>> maskSpiralProgress = new HashMap<>();
    private final Map<BlockPos, PendingUpdates> pendingUpdates = new HashMap<>();

    private static ChunkEventSystem instance;

    public static ChunkEventSystem getInstance() {
        if (instance == null) instance = new ChunkEventSystem();
        return instance;
    }

    public void computeStats(BlockPos stabilizer, int radius, Level level) {
        Wasteland.debugLog("Running computeStats for ecostabilizer at {} with radius {}", stabilizer, radius);
        int chunkRadius = radius / 4;
        Map<TagKey<Block>, Integer> groups = new HashMap<>();

        BlockPos quantized = quantize(stabilizer);
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();

        for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
            for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
                if (Math.sqrt(Math.pow(dx, 2) + Math.pow(dz, 2)) <= chunkRadius) {
                    mutable.set(quantized.getX() + dx * 4, quantized.getY(), quantized.getZ() + dz * 4);
                    VerdantChunk verdantChunk = level.getChunkAt(mutable)
                            .getCapability(Wasteland.VERDANT_CHUNK_CAPABILITY).resolve().orElse(null);

                    if (verdantChunk != null) {
                        for (TagKey<Block> blockGroup : BlockGroupRegistry.values()) {
                            groups.put(blockGroup, groups.getOrDefault(blockGroup, 0) + verdantChunk.getLocalCount(mutable, blockGroup));
                        }
                    }
                }
            }
        }
        blockData.put(stabilizer, groups);
        Wasteland.debugLog("Finished computeStats for ecostabilizer at {} with radius {}", stabilizer, radius);
    }

    public void computeBiomeStats(BlockPos stabilizer, int radius, Level level, TagKey<Biome> tag) {
        int quartRadius = asQuart(radius);
        EnumMap<BiomeEcosystemTask.BiomeType, Integer> counts = new EnumMap<>(BiomeEcosystemTask.BiomeType.class);

        BlockPos quantized = quantize(stabilizer);
        int buildLimit = level.getMaxBuildHeight();

        for (BiomeEcosystemTask.BiomeType type : BiomeEcosystemTask.BiomeType.values()) {
            Set<String> allowedNamespaces = type.allowedNamespaces();
            int count = 0;

            BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();

            for (int dx = -quartRadius; dx <= quartRadius; dx++) {
                for (int dz = -quartRadius; dz <= quartRadius; dz++) {
                    if (dx * dx + dz * dz <= (quartRadius + 0.5) * (quartRadius + 0.5)) {
                        mutable.set(quantized.getX() + dx * 4, buildLimit, quantized.getZ() + dz * 4);

                        int qx = QuartPos.fromBlock(mutable.getX());
                        int qz = QuartPos.fromBlock(mutable.getZ());
                        Holder<Biome> biome = level.getNoiseBiome(qx, 79, qz);
                        boolean namespaceMatches = biome.unwrapKey()
                                .map(key -> allowedNamespaces.contains(key.location().getNamespace()))
                                .orElse(false);

                        if (biome.is(tag) && namespaceMatches) {
                            count++;
                        }
                    }
                }
            }
            counts.put(type, count);
            Wasteland.debugLog("Computed biome stats at {}, found {} of type {}", stabilizer, count, type);
        }
        biomeData.put(stabilizer, counts);
    }

    public void computeAnimalStats(BlockPos stabilizer, int radius, Level level) {
        Map<TagKey<EntityType<?>>, Integer> counts = new HashMap<>();

        int quartRadius = asQuart(radius);
        BlockPos quantized = quantize(stabilizer);
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();

        int minBuildHeight = level.getMinBuildHeight();
        int maxBuildHeight = level.getMaxBuildHeight();

        Set<UUID> seen = new HashSet<>();

        for (int dx = -quartRadius; dx <= quartRadius; dx++) {
            for (int dz = -quartRadius; dz <= quartRadius; dz++) {
                if (dx * dx + dz * dz <= (quartRadius + 0.5) * (quartRadius + 0.5)) {
                    mutable.set(quantized.getX() + dx * 4, maxBuildHeight, quantized.getZ() + dz * 4);

                    AABB box = new AABB(mutable.getX(), minBuildHeight, mutable.getZ(), mutable.getX() + 4, maxBuildHeight, mutable.getZ() + 4);
                    List<Mob> mobs = level.getEntitiesOfClass(Mob.class, box,
                            mob -> withinRadius(stabilizer, mob.blockPosition(), radius) && !seen.contains(mob.getUUID()));

                    for (Mob mob : mobs) {
                        for (TagKey<EntityType<?>> type : AnimalGroupRegistry.values()) {
                            if (AnimalGroupRegistry.matches(type, mob)) {
                                counts.put(type, counts.getOrDefault(type, 0) + 1);
                                AnimalEvents.getInstance().registerInitial(stabilizer, mob);
                            }
                        }
                        seen.add(mob.getUUID());
                    }
                }
            }
        }

        animalData.put(stabilizer, counts);
        counts.forEach((type, count) -> Wasteland.debugLog("Computed mob stats at {}: {} of {}", stabilizer, count, type));
    }

    public void registerListener(MBDMachine stabilizer, int radius) {
        machineData.put(stabilizer.getPos(), stabilizer);
        Integer previousRadius = machineRadius.put(stabilizer.getPos(), radius);
        if (previousRadius == null || previousRadius != radius) {
            maskSpiralProgress.remove(stabilizer.getPos());
        }

        SyncRadiusMapPacket.syncToAll();
    }

    public void clear() {
        blockData.clear();
        biomeData.clear();
        machineData.clear();
        machineRadius.clear();
        animalData.clear();
        cachedAnimalSpawners.clear();
        maskSpiralProgress.clear();
        pendingUpdates.clear();
    }

    public boolean isMachineInLevel(BlockPos pos, Level level) {
        MBDMachine machine = machineData.get(pos);
        return machine != null && machine.getLevel() == level;
    }

    public void unregisterListener(BlockPos entity) {
        blockData.remove(entity);
        machineData.remove(entity);
        biomeData.remove(entity);
        machineRadius.remove(entity);
        animalData.remove(entity);
        cachedAnimalSpawners.remove(entity);
        maskSpiralProgress.remove(entity);
        pendingUpdates.remove(entity);
        AnimalEvents.getInstance().unregisterStabilizer(entity);

        SyncRadiusMapPacket.syncToAll();
    }

    public void notifyIncrease(BlockPos pos, TagKey<Block> blockGroup, int amount, Level level) {
        updateBlockCount(level, pos, blockGroup, amount);
    }

    public void notifyDecrease(BlockPos pos, TagKey<Block> blockGroup, int amount, Level level) {
        updateBlockCount(level, pos, blockGroup, -amount);
    }

    private void updateBlockCount(Level level, BlockPos pos, TagKey<Block> blockGroup, int delta) {
        if (delta == 0) return;

        notify(level, pos, entity -> {
            blockData.computeIfAbsent(entity, k -> new HashMap<>())
                    .merge(blockGroup, delta, Integer::sum);
            pendingUpdates.computeIfAbsent(entity, k -> new PendingUpdates())
                    .blockDeltas.merge(blockGroup, delta, Integer::sum);
        });
    }

    public void notify(BlockPos pos, Consumer<BlockPos> action) {
        for (BlockPos machinePos : machineData.keySet()) {
            Integer radius = machineRadius.get(machinePos);
            if (radius != null && withinRadius(machinePos, pos, radius)) {
                action.accept(machinePos);
            }
        }
    }

    public void notify(Level level, BlockPos pos, Consumer<BlockPos> action) {
        for (Map.Entry<BlockPos, MBDMachine> entry : machineData.entrySet()) {
            MBDMachine machine = entry.getValue();
            if (machine == null || machine.getLevel() != level) continue;
            BlockPos machinePos = entry.getKey();
            Integer radius = machineRadius.get(machinePos);
            if (radius != null && withinRadius(machinePos, pos, radius)) {
                action.accept(machinePos);
            }
        }
    }

    public void flushPendingUpdates(MinecraftServer server) {
        if (pendingUpdates.isEmpty()) return;

        Map<BlockPos, PendingUpdates> snapshot = new HashMap<>(pendingUpdates);
        pendingUpdates.clear();

        for (Map.Entry<BlockPos, PendingUpdates> entry : snapshot.entrySet()) {
            BlockPos machinePos = entry.getKey();
            PendingUpdates updates = entry.getValue();
            if (!updates.hasNonZeroDelta()) continue;

            MBDMachine machine = machineData.get(machinePos);
            if (machine == null || !(machine.getLevel() instanceof ServerLevel serverLevel)) continue;
            if (server != null && serverLevel.getServer() != server) continue;

            if (CommonConfig.isDebugLoggingEnabled()) {
                logBatchedUpdates(machinePos, updates);
            }

            EcostabilizerEvents.recalculateStages(machinePos, machine, serverLevel.registryAccess());
        }
    }

    private void logBatchedUpdates(BlockPos machinePos, PendingUpdates updates) {
        if (!updates.blockDeltas.isEmpty()) {
            Map<TagKey<Block>, Integer> counts = blockData.getOrDefault(machinePos, Map.of());
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<TagKey<Block>, Integer> e : updates.blockDeltas.entrySet()) {
                int delta = e.getValue();
                if (delta == 0) continue;
                if (!sb.isEmpty()) sb.append(", ");
                sb.append(e.getKey().location())
                        .append(delta > 0 ? " +" : " ")
                        .append(delta)
                        .append(" (now ")
                        .append(counts.getOrDefault(e.getKey(), 0))
                        .append(")");
            }
            if (!sb.isEmpty()) {
                Wasteland.debugLog("Ecostabilizer at {} block updates: {}", machinePos, sb);
            }
        }

        if (!updates.biomeDeltas.isEmpty()) {
            EnumMap<BiomeEcosystemTask.BiomeType, Integer> counts = biomeData.get(machinePos);
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<BiomeEcosystemTask.BiomeType, Integer> e : updates.biomeDeltas.entrySet()) {
                int delta = e.getValue();
                if (delta == 0) continue;
                if (!sb.isEmpty()) sb.append(", ");
                int now = counts == null ? 0 : counts.getOrDefault(e.getKey(), 0);
                sb.append(e.getKey())
                        .append(delta > 0 ? " +" : " ")
                        .append(delta)
                        .append(" (now ")
                        .append(now * SAMPLE_AREA)
                        .append(")");
            }
            if (!sb.isEmpty()) {
                Wasteland.debugLog("Ecostabilizer at {} biome updates: {}", machinePos, sb);
            }
        }

        if (!updates.animalDeltas.isEmpty()) {
            Map<TagKey<EntityType<?>>, Integer> counts = animalData.getOrDefault(machinePos, Map.of());
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<TagKey<EntityType<?>>, Integer> e : updates.animalDeltas.entrySet()) {
                int delta = e.getValue();
                if (delta == 0) continue;
                if (!sb.isEmpty()) sb.append(", ");
                sb.append(e.getKey().location())
                        .append(delta > 0 ? " +" : " ")
                        .append(delta)
                        .append(" (now ")
                        .append(counts.getOrDefault(e.getKey(), 0))
                        .append(")");
            }
            if (!sb.isEmpty()) {
                Wasteland.debugLog("Ecostabilizer at {} animal updates: {}", machinePos, sb);
            }
        }
    }

    public int getBiodiversity(BlockPos pos, TagKey<Block> blockGroup) {
        Map<TagKey<Block>, Integer> counts = blockData.get(pos);
        return counts == null ? 0 : counts.getOrDefault(blockGroup, 0);
    }

    public int getAnimalCount(BlockPos pos, TagKey<EntityType<?>> type) {
        Map<TagKey<EntityType<?>>, Integer> counts = animalData.get(pos);
        return counts == null ? 0 : counts.getOrDefault(type, 0);
    }

    public int getBiomeCount(BlockPos stabilizer, BiomeEcosystemTask.BiomeType type) {
        EnumMap<BiomeEcosystemTask.BiomeType, Integer> counts = biomeData.get(stabilizer);
        int samples = counts == null ? 0 : counts.getOrDefault(type, 0);
        return samples * SAMPLE_AREA;
    }

    public void notifyBiomeDelta(BlockPos pos, Holder<Biome> oldBiome, Holder<Biome> newBiome, Level level) {
        notify(level, pos, machinePos -> {
            MBDMachine machine = machineData.get(machinePos);
            Integer radius = machineRadius.get(machinePos);
            if (machine == null || radius == null) return;

            if (!withinRadius(machinePos, pos, radius)) return;

            Ecosystem ecosystem = EcostabilizerEvents.getEcosystem(machine);
            if (ecosystem == null) return;
            TagKey<Biome> tag = ecosystem.getAnchorTag();

            for (BiomeEcosystemTask.BiomeType type : BiomeEcosystemTask.BiomeType.values()) {
                boolean wasMatch = matches(oldBiome, tag, type);
                boolean isMatch = matches(newBiome, tag, type);

                if (wasMatch != isMatch) {
                    int delta = isMatch ? 1 : -1;
                    EnumMap<BiomeEcosystemTask.BiomeType, Integer> counts =
                            biomeData.computeIfAbsent(machinePos, k -> new EnumMap<>(BiomeEcosystemTask.BiomeType.class));
                    counts.merge(type, delta, Integer::sum);
                    pendingUpdates.computeIfAbsent(machinePos, k -> new PendingUpdates())
                            .biomeDeltas.merge(type, delta, Integer::sum);
                }
            }
        });
    }

    public Map<BlockPos, Integer> getMachineRadiusMap() {
        return machineRadius;
    }

    private static boolean matches(Holder<Biome> biome, TagKey<Biome> tag, BiomeEcosystemTask.BiomeType type) {
        boolean namespaceMatches = biome.unwrapKey()
                .map(key -> type.allowedNamespaces().contains(key.location().getNamespace()))
                .orElse(false);
        return biome.is(tag) && namespaceMatches;
    }

    public static boolean withinRadius(BlockPos centerPos, BlockPos pos, int radius) {
        BlockPos origin = quantize(centerPos);
        BlockPos qPos = quantize(pos);
        int dx = (qPos.getX() - origin.getX()) / 4;
        int dz = (qPos.getZ() - origin.getZ()) / 4;
        return dx * dx + dz * dz <= (asQuart(radius) + 0.5) * (asQuart(radius) + 0.5);
    }

    public static BlockPos getRandomPos(BlockPos centerPos, RandomSource random) {
        BlockPos origin = quantize(centerPos);
        int radius = ChunkEventSystem.getInstance().machineRadius.get(centerPos);

        while (true) {
            int dx = random.nextIntBetweenInclusive(-radius, radius);
            int dz = random.nextIntBetweenInclusive(-radius, radius);

            BlockPos randomPos = quantize(new BlockPos(dx + origin.getX(), origin.getY(), dz + origin.getZ()));
            if (withinRadius(randomPos, centerPos, radius)) {
                return randomPos;
            }
        }
    }

    public static BlockPos quantize(BlockPos pos) {
        return new BlockPos(
                QuartPos.toBlock(QuartPos.fromBlock(pos.getX())),
                pos.getY(),
                QuartPos.toBlock(QuartPos.fromBlock(pos.getZ()))
        );
    }

    public static int asQuart(Integer radius) {
        return  radius == null ? 0 : radius / 4;
    }

    private static List<int[]> spiralOffsets(int quartRadius) {
        return SPIRAL_CACHE.computeIfAbsent(quartRadius, r -> {
            List<int[]> offsets = new ArrayList<>();
            int x = 0, z = 0;
            int dx = 0, dz = -1;
            int side = r * 2 + 1;
            int steps = side * side;

            for (int i = 0; i < steps; i++) {
                if (x * x + z * z <= (r + 0.5) * (r + 0.5)) {
                    offsets.add(new int[]{x, z});
                }
                if (x == z || (x < 0 && x == -z) || (x > 0 && x == 1 - z)) {
                    int temp = dx;
                    dx = -dz;
                    dz = temp;
                }
                x += dx;
                z += dz;
            }
            return offsets;
        });
    }

    public static boolean hasNextSpiralPos(BlockPos centerPos, String name, int radius, TriPredicate<Level, BlockPos, TagKey<Biome>> filter) {
        BlockPos origin = quantize(centerPos);
        List<int[]> offsets = spiralOffsets(asQuart(radius));

        MBDMachine machine = ChunkEventSystem.getInstance().machineData.get(centerPos);
        Level level = machine.getLevel();

        Ecosystem ecosystem = EcostabilizerEvents.getEcosystem(machine);
        if (ecosystem == null) return false;

        int index = machine.getCustomData().getInt(name);
        if (index == -1) index = 0;

        for (int i = index; i < offsets.size(); i++) {
            int[] off = offsets.get(i);
            BlockPos candidate = new BlockPos(origin.getX() + off[0] * 4, origin.getY(), origin.getZ() + off[1] * 4);
            if (filter.test(level, candidate, ecosystem.getBiomeTag())) return true;
        }
        return false;
    }

    public static BlockPos getNextSpiralPos(BlockPos centerPos, String name, int radius, TriPredicate<Level, BlockPos, TagKey<Biome>> filter) {
        BlockPos origin = quantize(centerPos);
        List<int[]> offsets = spiralOffsets(asQuart(radius));

        MBDMachine machine = ChunkEventSystem.getInstance().machineData.get(centerPos);
        Level level = machine.getLevel();

        Ecosystem ecosystem = EcostabilizerEvents.getEcosystem(machine);
        if (ecosystem == null) return null;

        int index = machine.getCustomData().getInt(name);
        if (index == -1) index = 0;
        if (index >= offsets.size()) return null;

        while (index < offsets.size()) {
            int[] off = offsets.get(index);

            BlockPos candidate = new BlockPos(origin.getX() + off[0] * 4, origin.getY(), origin.getZ() + off[1] * 4);
            int nextIndex = index + 1;

            if (filter.test(level, candidate, ecosystem.getBiomeTag())) {
                EcostabilizerEvents.setCustomData(machine, compoundTag -> compoundTag.putInt(name, nextIndex));
                return candidate;
            }

            index = nextIndex;
        }

        final int exhausted = index;
        EcostabilizerEvents.setCustomData(machine, compoundTag -> compoundTag.putInt(name, exhausted));
        return null;
    }

    public boolean hasNextMaskPos(MBDMachine machine, VerdantChunk.MaskType maskType, Object sourceKey, BiPredicate<ServerLevel, BlockPos> validator) {
        return findNextMaskPos(machine, maskType, sourceKey, validator, false) != null;
    }

    public @Nullable BlockPos getNextMaskPos(MBDMachine machine, VerdantChunk.MaskType maskType, Object sourceKey, BiPredicate<ServerLevel, BlockPos> validator) {
        return findNextMaskPos(machine, maskType, sourceKey, validator, true);
    }

    public boolean hasNextFertilizerPos(MBDMachine machine, FertilizerItem.FertilizerType type) {
        return hasNextMaskPos(machine, type.maskType, type, (level, pos) -> FertilizerItem.hasReplaceableInSubchunk(level, pos, type));
    }

    public @Nullable BlockPos getNextFertilizerPos(MBDMachine machine, FertilizerItem.FertilizerType type) {
        return getNextMaskPos(machine, type.maskType, type, (level, pos) -> FertilizerItem.hasReplaceableInSubchunk(level, pos, type));
    }

    public boolean hasNextSeedMixPos(MBDMachine machine, SeedMixItem seedMix) {
        return hasNextMaskPos(machine, VerdantChunk.MaskType.SEED_MIX, seedMix, seedMix::canApplyToSubchunk);
    }

    public @Nullable BlockPos getNextSeedMixPos(MBDMachine machine, SeedMixItem seedMix) {
        return getNextMaskPos(machine, VerdantChunk.MaskType.SEED_MIX, seedMix, seedMix::canApplyToSubchunk);
    }

    private @Nullable BlockPos findNextMaskPos(MBDMachine machine, VerdantChunk.MaskType maskType, Object sourceKey, BiPredicate<ServerLevel, BlockPos> validator, boolean advance) {
        if (!(machine.getLevel() instanceof ServerLevel serverLevel)) return null;

        BlockPos machinePos = machine.getPos();
        int radius = EcostabilizerEvents.getRadius(machine);
        List<int[]> offsets = spiralOffsets(asQuart(radius));
        if (offsets.isEmpty()) return null;

        EnumMap<VerdantChunk.MaskType, SpiralMaskState> byMask =
                maskSpiralProgress.computeIfAbsent(machinePos, k -> new EnumMap<>(VerdantChunk.MaskType.class));
        SpiralMaskState state = byMask.computeIfAbsent(maskType, k -> new SpiralMaskState());

        if (state.radius != radius || !Objects.equals(state.lastSource, sourceKey)) {
            state.radius = radius;
            state.lastSource = sourceKey;
            state.index = 0;
            state.nextRetryTick = 0;
        }

        long gameTime = serverLevel.getGameTime();
        if (!advance && gameTime < state.nextRetryTick) {
            return null;
        }

        int startIndex = Math.min(Math.max(state.index, 0), offsets.size() - 1);
        BlockPos origin = quantize(machinePos);

        for (int step = 0; step < offsets.size(); step++) {
            int idx = (startIndex + step) % offsets.size();
            int[] off = offsets.get(idx);
            BlockPos candidate = new BlockPos(origin.getX() + off[0] * 4, origin.getY(), origin.getZ() + off[1] * 4);

            if (!serverLevel.isLoaded(candidate)) continue;
            if (VerdantChunk.getChunk(candidate, serverLevel).hasMask(candidate, maskType)) continue;
            if (!validator.test(serverLevel, candidate)) continue;

            state.index = advance ? (idx + 1) % offsets.size() : idx;
            state.nextRetryTick = 0;
            return candidate;
        }

        state.index = 0;
        state.nextRetryTick = gameTime + MASK_EXHAUSTED_COOLDOWN_TICKS;
        return null;
    }

    public void notifyMobEnter(BlockPos stabilizer, Mob mob) {
        updateMobCount(stabilizer, mob, 1);
    }

    public void notifyMobExit(BlockPos stabilizer, Mob mob) {
        updateMobCount(stabilizer, mob, -1);
    }

    private void updateMobCount(BlockPos stabilizer, Mob mob, int amount) {
        MBDMachine machine = machineData.get(stabilizer);
        if (machine == null || amount == 0) return;

        for (TagKey<EntityType<?>> type : AnimalGroupRegistry.values()) {
            if (AnimalGroupRegistry.matches(type, mob)) {
                animalData.computeIfAbsent(stabilizer, k -> new HashMap<>())
                        .merge(type, amount, Integer::sum);
                pendingUpdates.computeIfAbsent(stabilizer, k -> new PendingUpdates())
                        .animalDeltas.merge(type, amount, Integer::sum);
            }
        }
    }

    public void updateCachedAnimalSpawners(BlockPos blockPos, int stage, EcosystemDefinition ecosystem, Set<EcosystemTask> finishedTasks) {
        List<AnimalSpawner> animalSpawners = new ArrayList<>();

        finishedTasks.forEach(task -> animalSpawners.addAll(task.getAnimalSpawners()));

        animalSpawners.addAll(ecosystem.getAnimalSpawners(stage));

        animalSpawners.removeIf(s -> !s.isValid() || !s.isRegistered());

        cachedAnimalSpawners.put(blockPos, animalSpawners);
    }

    public List<AnimalSpawner> getCachedAnimalSpawners(BlockPos blockPos) {
        return cachedAnimalSpawners.getOrDefault(blockPos, List.of());
    }
}
