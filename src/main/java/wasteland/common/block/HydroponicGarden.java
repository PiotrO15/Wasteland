package wasteland.common.block;

import com.agricraft.agricraft.api.AgriApi;
import com.agricraft.agricraft.api.AgriClientApi;
import com.agricraft.agricraft.api.crop.AgriGrowthStage;
import com.agricraft.agricraft.api.genetic.AgriGenome;
import com.agricraft.agricraft.api.plant.AgriPlant;
import com.agricraft.agricraft.common.item.AgriSeedItem;
import com.lowdragmc.mbd2.api.capability.MBDCapabilities;
import com.lowdragmc.mbd2.api.recipe.MBDRecipeBuilder;
import com.lowdragmc.mbd2.api.recipe.RecipeLogic;
import com.lowdragmc.mbd2.api.recipe.content.Content;
import com.lowdragmc.mbd2.api.recipe.content.ContentModifier;
import com.lowdragmc.mbd2.common.capability.recipe.FluidRecipeCapability;
import com.lowdragmc.mbd2.common.capability.recipe.ForgeEnergyRecipeCapability;
import com.lowdragmc.mbd2.common.machine.MBDMachine;
import com.lowdragmc.mbd2.common.machine.definition.config.event.*;
import com.lowdragmc.mbd2.common.trait.item.ItemSlotCapabilityTrait;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;
import wasteland.common.chunk.EcostabilizerEvents;
import wasteland.compat.agricraft.BiomeTypeGrowthCondition;
import wasteland.compat.agricraft.EcosystemGrowthCondition.EcosystemPlantModifier;

import java.util.*;

import static wasteland.common.block.Aquarium.getRotationForFacing;

@SuppressWarnings("unused")
public class HydroponicGarden {
    private static final ResourceLocation machineId = new ResourceLocation("wasteland", "hydroponic_garden");

    private static final ResourceLocation clippingModuleId = new ResourceLocation("kubejs", "clipper_module");
    private static final ResourceLocation biomeTypeModuleId = new ResourceLocation("kubejs", "air_filter_module");

    private static final ResourceLocation warmModuleId = new ResourceLocation("kubejs", "warm_module");
    private static final ResourceLocation coldModuleId = new ResourceLocation("kubejs", "cold_module");
    private static final ResourceLocation temperateModuleId = new ResourceLocation("kubejs", "temperate_module");
    private static final ResourceLocation tropicalModuleId = new ResourceLocation("kubejs", "tropical_module");

    public record ModuleEffect(double powerIncrease, double waterIncrease) {}

    public static final Map<ResourceLocation, ModuleEffect> MODULE_EFFECTS = Map.of(
            clippingModuleId,   new ModuleEffect(0.50, 0.00),
            warmModuleId,       new ModuleEffect(0.25, 0.00),
            coldModuleId,       new ModuleEffect(0.50, 0.00),
            temperateModuleId,  new ModuleEffect(0.25, 0.25),
            tropicalModuleId,   new ModuleEffect(0.00, 0.50),
            biomeTypeModuleId,  new ModuleEffect(1.00, 0.00)
    );

    @SubscribeEvent
    public static void onRecipe(MachineOnRecipeWorkingEvent event) {
        if (!event.getMachine().getDefinition().id().equals(machineId)) return;

        EcostabilizerEvents.setCustomData(event.getMachine(), compoundTag -> compoundTag.putDouble("progress", event.getMachine().getRecipeLogic().getProgressPercent()));
    }

    @SubscribeEvent
    public static void afterRecipe(MachineAfterRecipeWorkingEvent event) {
        if (!event.getMachine().getDefinition().id().equals(machineId)) return;

        EcostabilizerEvents.setCustomData(event.getMachine(), compoundTag -> compoundTag.putDouble("progress", 0.0));
    }

    @SubscribeEvent
    public static void changeItems(MachineRecipeStatusChangedEvent event) {
        if (!event.getMachine().getDefinition().id().equals(machineId)) return;

        if (event.getNewStatus().equals(RecipeLogic.Status.IDLE)) {
            EcostabilizerEvents.setCustomData(event.getMachine(), compoundTag -> compoundTag.putDouble("progress", 0.0));
        }
    }

    @OnlyIn(Dist.CLIENT)
    public static void render(BlockEntity blockEntity, PoseStack stack, MultiBufferSource buffer, int combinedLight, int combinedOverlay) {
        var optional = blockEntity.getCapability(MBDCapabilities.CAPABILITY_MACHINE).resolve();
        if (optional.isEmpty() || !(optional.get() instanceof MBDMachine machine)) return;
        if (!(machine.getTraitByName("item_input") instanceof ItemSlotCapabilityTrait trait)) return;
        if (!(machine.getTraitByName("upgrades") instanceof ItemSlotCapabilityTrait upgrades)) return;

        Direction front = machine.getFrontFacing().orElse(Direction.NORTH);
        var blockRenderer = Minecraft.getInstance().getBlockRenderer();

        stack.pushPose();
        stack.translate(0.5, 0.5, 0.5);
        stack.mulPose(getRotationForFacing(front));
        stack.translate(-0.5, -0.5, -0.5);
        blockRenderer.renderSingleBlock(blockEntity.getBlockState(), stack, buffer, combinedLight, combinedOverlay);
        stack.popPose();

        ItemStack itemStack = trait.storage.getStackInSlot(0);
        if (itemStack.getItem() instanceof AgriSeedItem) {
            int stage = (int) (machine.getCustomData().getDouble("progress") * 8.0);
            BakedModel model = AgriClientApi.getPlantModel(AgriSeedItem.getSpecies(itemStack), stage);

            if (model != null) {
                stack.translate(0, 1, 0);
                int color = Minecraft.getInstance().getBlockColors().getColor(blockEntity.getBlockState(), blockEntity.getLevel(), blockEntity.getBlockPos(), 0);
                if (color == -1) {
                    blockRenderer.getModelRenderer().renderModel(stack.last(), buffer.getBuffer(RenderType.cutoutMipped()), blockEntity.getBlockState(), model, 1.0F, 1.0F, 1.0F, combinedLight, combinedOverlay);
                } else {
                    float r = (float)(color >> 16 & 255) / 255.0F;
                    float g = (float)(color >> 8 & 255) / 255.0F;
                    float b = (float)(color & 255) / 255.0F;
                    blockRenderer.getModelRenderer().renderModel(stack.last(), buffer.getBuffer(RenderType.cutoutMipped()), blockEntity.getBlockState(), model, r, g, b, combinedLight, combinedOverlay);
                }
            }
        }
    }

    // Ensure the seed has any drops
    @SubscribeEvent
    public static void beforeRecipe(MachineBeforeRecipeWorkingEvent event) {
        if (event.getMachine().getLevel().isClientSide()) return;
        if (!event.getMachine().getDefinition().id().equals(machineId)) return;
        if (!(event.getMachine().getTraitByName("item_input") instanceof ItemSlotCapabilityTrait input)) return;
        if (!(event.getMachine().getTraitByName("upgrades") instanceof ItemSlotCapabilityTrait upgrades)) return;

        ItemStack itemStack = input.storage.getStackInSlot(0);

        if (event.getRecipe().getId().toString().equals("wasteland:seeds")) {
            if (itemStack.getItem() instanceof AgriSeedItem) {
                AgriGenome.fromNBT(itemStack.getTag());
                AgriGenome genome = AgriGenome.fromNBT(itemStack.getTag());
                Optional<AgriPlant> optionalPlant = AgriApi.getPlant(AgriSeedItem.getSpecies(itemStack));

                if (genome != null && optionalPlant.isPresent()) {
                    AgriPlant plant = optionalPlant.get();
                    boolean hasModules = hasRequiredEcosystemModule(plant, upgrades)
                            && hasRequiredBiomeTypeModule(plant, upgrades);
                    boolean validDrops = findModule(upgrades, clippingModuleId).isEmpty()
                            || hasClipProducts(plant);

                    if (hasModules && validDrops) {
                        return;
                    }
                }
            }
            event.setCanceled(true);
        }
    }

    // Modify seed drops
    @SubscribeEvent
    public static void beforeModifyRecipe(MachineRecipeModifyEvent.Before event) {
        if (!event.getMachine().getDefinition().id().equals(machineId)) return;
        if (!event.getRecipe().getId().toString().equals("wasteland:seeds")) return;
        if (!(event.getMachine().getTraitByName("item_input") instanceof ItemSlotCapabilityTrait input)) return;
        if (!(event.getMachine().getTraitByName("upgrades") instanceof ItemSlotCapabilityTrait upgrades)) return;

        ItemStack itemStack = input.storage.getStackInSlot(0);

        if (itemStack.getItem() instanceof AgriSeedItem) {
            List<ItemStack> drops = new ArrayList<>();

            AgriGenome genome = AgriGenome.fromNBT(itemStack.getTag());
            if (genome == null) return;

            AgriPlant plant = AgriApi.getPlant(AgriSeedItem.getSpecies(itemStack)).orElseThrow();
            AgriGrowthStage matureStage = new AgriGrowthStage(7, 8);
            var random = event.getMachine().getLevel().random;

            Optional<ItemStack> clipper = findModule(upgrades, clippingModuleId);

            if (clipper.isPresent()) {
                plant.getClipProducts(drops::add, clipper.get(), matureStage, genome, random);
            } else {
                for (int trials = (genome.getGain() + 3) / 3; trials > 0; --trials) {
                    plant.getHarvestProducts(drops::add, matureStage, genome, random);
                }
            }

            MBDRecipeBuilder builder = new MBDRecipeBuilder(event.getRecipe(), event.getMachine().getRecipeType());

            builder.output.clear();
            drops.forEach(builder::outputItems);

            double powerMultiplier = 1.0;
            double waterMultiplier = 1.0;
            for (ResourceLocation moduleId : getInstalledModules(upgrades)) {
                ModuleEffect effect = MODULE_EFFECTS.get(moduleId);
                if (effect != null) {
                    powerMultiplier *= (1.0 + effect.powerIncrease());
                    waterMultiplier *= (1.0 + effect.waterIncrease());
                }
            }

            if (powerMultiplier != 1.0) {
                List<Content> energy = builder.input.get(ForgeEnergyRecipeCapability.CAP);
                if (energy != null && !energy.isEmpty()) {
                    ContentModifier modifier = ContentModifier.multiplier(powerMultiplier);
                    energy.replaceAll(c -> c.copy(ForgeEnergyRecipeCapability.CAP, modifier));
                }
            }

            if (waterMultiplier != 1.0) {
                List<Content> fluid = builder.input.get(FluidRecipeCapability.CAP);
                if (fluid != null && !fluid.isEmpty()) {
                    ContentModifier modifier = ContentModifier.multiplier(waterMultiplier);
                    fluid.replaceAll(c -> c.copy(FluidRecipeCapability.CAP, modifier));
                }
            }

            int growth = genome.getGrowth();

            if (growth > 1) {
                double durationMultiplier = 1.0 - (Math.min(growth, 10) - 1) * (0.5 / 9.0);
                builder.duration(Math.max(1, (int) Math.round(builder.duration * durationMultiplier)));
            }

            event.setRecipe(builder.buildRawRecipe());
        }
    }

    private static Optional<ItemStack> findModule(ItemSlotCapabilityTrait upgrades, ResourceLocation moduleId) {
        for (int i = 0; i < upgrades.storage.getSlots(); i++) {
            ItemStack stack = upgrades.storage.getStackInSlot(i);
            if (!stack.isEmpty() && moduleId.equals(ForgeRegistries.ITEMS.getKey(stack.getItem()))) {
                return Optional.of(stack);
            }
        }
        return Optional.empty();
    }

    private static boolean hasRequiredEcosystemModule(AgriPlant plant, ItemSlotCapabilityTrait upgrades) {
        Optional<EcosystemPlantModifier> modifier = plant.getModifiers()
                .filter(EcosystemPlantModifier.class::isInstance)
                .map(EcosystemPlantModifier.class::cast)
                .findFirst();

        return modifier.map(ecosystemPlantModifier -> ecosystemPlantModifier.ecosystems().stream()
                .map(ecosystem -> new ResourceLocation("kubejs",  ecosystem.getFriendlyName() + "_module"))
                .anyMatch(moduleId -> findModule(upgrades, moduleId).isPresent())).orElse(true);
    }

    private static boolean hasRequiredBiomeTypeModule(AgriPlant plant, ItemSlotCapabilityTrait upgrades) {
        boolean requiresBiomeType = plant.getModifiers()
                .anyMatch(BiomeTypeGrowthCondition.BiomeTypePlantModifier.class::isInstance);

        return !requiresBiomeType || findModule(upgrades, biomeTypeModuleId).isPresent();
    }

    private static boolean hasClipProducts(AgriPlant plant) {
        boolean[] hasDrops = {false};
        plant.getAllPossibleClipProducts(stack -> {
            if (!stack.isEmpty()) {
                hasDrops[0] = true;
            }
        });
        return hasDrops[0];
    }

    private static Set<ResourceLocation> getInstalledModules(ItemSlotCapabilityTrait upgrades) {
        Set<ResourceLocation> installed = new HashSet<>();
        for (int i = 0; i < upgrades.storage.getSlots(); i++) {
            ItemStack stack = upgrades.storage.getStackInSlot(i);
            if (!stack.isEmpty()) {
                ResourceLocation key = ForgeRegistries.ITEMS.getKey(stack.getItem());
                if (key != null) {
                    installed.add(key);
                }
            }
        }
        return installed;
    }
}
