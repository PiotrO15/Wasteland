package wasteland.common.block.ecostabilizer;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import wasteland.Wasteland;
import wasteland.common.block.ecostabilizer.task.EcosystemTask;
import wasteland.common.registry.AnimalGroupRegistry;
import wasteland.common.registry.ModRegistries;

@Mod.EventBusSubscriber
public record AnimalSpawner(ResourceKey<EntityType<?>> entityType, CompoundTag nbt, TagKey<EntityType<?>> animalGroup, int cap) {

    public AnimalSpawner {
        AnimalGroupRegistry.register(animalGroup);
    }

    public static final Codec<AnimalSpawner> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ResourceKey.codec(Registries.ENTITY_TYPE).fieldOf("id").forGetter(AnimalSpawner::entityType),
            CompoundTag.CODEC.optionalFieldOf("nbt", new CompoundTag()).forGetter(AnimalSpawner::nbt),
            TagKey.codec(Registries.ENTITY_TYPE).fieldOf("animal_group").forGetter(AnimalSpawner::animalGroup),
            Codec.INT.fieldOf("cap").forGetter(AnimalSpawner::cap)
    ).apply(instance, AnimalSpawner::new));

    public boolean isValid() {
        return BuiltInRegistries.ENTITY_TYPE.getHolder(entityType)
                .map(holder -> holder.is(animalGroup))
                .orElse(false);
    }

    public boolean isRegistered() {
        return AnimalGroupRegistry.values().contains(animalGroup);
    }

    @SubscribeEvent
    public static void onTagsUpdated(TagsUpdatedEvent event) {
        if (event.getUpdateCause() != TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) return;

        RegistryAccess access = event.getRegistryAccess();
        access.registryOrThrow(ModRegistries.ECOSYSTEM).entrySet().forEach(entry -> {
            EcosystemDefinition ecosystem = entry.getValue();
            for (int stage = 1; stage <= 5; stage++) {
                ecosystem.getAnimalSpawners(stage).forEach(s -> validate(entry.getKey().location(), s));
                for (EcosystemTask task : ecosystem.tasksForStage(stage, access)) {
                    task.getAnimalSpawners().forEach(s -> validate(entry.getKey().location(), s));
                }
            }
        });
    }

    public static void validate(ResourceLocation source, AnimalSpawner spawner) {
        if (!spawner.isValid()) {
            Wasteland.LOGGER.error("Spawner {} in {}: animal group #{}, does not contain the entity type {}, it would never be able to spawn!",
                    spawner.entityType().location(), source, spawner.animalGroup().location(), spawner.entityType().location());
        }
        if (!spawner.isRegistered()) {
            Wasteland.LOGGER.error("Spawner {} in {}: animal group #{} is not registered in AnimalGroupRegistry, its count is never tracked!",
                    spawner.entityType().location(), source, spawner.animalGroup().location());
        }
    }
}
