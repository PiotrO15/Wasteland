package wasteland.compat.mixins;

import com.agricraft.agricraft.api.crop.AgriCrop;
import com.agricraft.agricraft.api.genetic.AgriGenePair;
import com.agricraft.agricraft.api.requirement.AgriGrowthConditionRegistry;
import com.agricraft.agricraft.api.requirement.AgriGrowthResponse;
import com.agricraft.agricraft.common.util.LangUtils;
import com.agricraft.agricraft.compat.jade.AgriCraftJadePlugin;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

import java.util.Comparator;
import java.util.Objects;

// Copy of AgriCraftJadePlugin with changes to display recessive genes
@Mixin(value = AgriCraftJadePlugin.CropBlockComponentProvider.class, remap = false)
public abstract class AgriCraftJadeMixin {
    @Inject(method = "appendTooltip", at = @At("HEAD"), cancellable = true)
    private void wasteland$appendRecessive(ITooltip iTooltip, BlockAccessor blockAccessor, IPluginConfig iPluginConfig, CallbackInfo ci) {
        BlockEntity var5 = blockAccessor.getBlockEntity();
        if (var5 instanceof AgriCrop crop) {
            if (crop.hasPlant()) {
                iTooltip.add(Component.translatable("agricraft.tooltip.jade.growth", crop.getGrowthPercent() * (double)100.0F));
                if (blockAccessor.getPlayer().isShiftKeyDown()) {
                    iTooltip.add(wasteland$species(crop.getGenome().getSpeciesGene()));
                    crop.getGenome().getStatGenes().stream()
                            .sorted(Comparator.comparing(pair -> pair.getGene().getId()))
                            .filter(pair -> {
                                if (pair.getGene() instanceof AgriCraftGeneStatAccessor stat)
                                    return !stat.getStat().isHidden();
                                return false;
                            })
                            .forEach(pair -> iTooltip.add(wasteland$stat(pair)));

                    Level level = blockAccessor.getLevel();
                    BlockPos pos = blockAccessor.getPosition();

                    if (level.isClientSide) {
                        level.updateSkyBrightness();
                    }

                    AgriGrowthResponse response = crop.getFertilityResponse();
                    String var10001 = response.isLethal() ? "lethal" : (response.isFertile() ? "fertile" : "not_fertile");
                    iTooltip.add(Component.translatable("agricraft.tooltip.magnifying.requirement." + var10001));
                    if (!response.isFertile()) {
                        int strength = crop.getGenome().getStrength();
                        AgriGrowthConditionRegistry.getInstance().stream().filter((condition) -> !condition.check(crop, level, pos, strength).isFertile()).forEach((condition) -> {
                            Objects.requireNonNull(iTooltip);
                            condition.notMetDescription(iTooltip::add);
                        });
                    }
                }
            } else {
                iTooltip.add(Component.translatable("agricraft.tooltip.magnifying.no_plant"));
            }

            if (crop.hasWeeds()) {
                iTooltip.add(Component.translatable("agricraft.tooltip.magnifying.weeds").append(LangUtils.weedName(crop.getWeedId())));
                if (blockAccessor.getPlayer().isShiftKeyDown()) {
                    iTooltip.add(Component.literal("  ").append(Component.translatable("agricraft.tooltip.magnifying.growth", crop.getWeedGrowthStage().index() + 1, crop.getWeedGrowthStage().total())));
                }
            }

            ci.cancel();
        }
    }

    @Unique
    private static Component wasteland$species(AgriGenePair<String> species) {
        Component dominant = LangUtils.plantName(species.getDominant().trait())
                .copy().withStyle(ChatFormatting.GRAY);
        Component recessive = LangUtils.plantName(species.getRecessive().trait())
                .copy().withStyle(ChatFormatting.DARK_GRAY);

        return Component.translatable("agricraft.gene.species")
                .append(": ")
                .withStyle(ChatFormatting.GRAY)
                .append(dominant)
                .append(Component.literal(" [").withStyle(ChatFormatting.DARK_GRAY))
                .append(recessive)
                .append(Component.literal("]").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Unique
    private static Component wasteland$stat(AgriGenePair<Integer> stat) {
        return Component.translatable("agricraft.stat." + stat.getGene().getId()).withStyle(ChatFormatting.GRAY)
                .append(Component.literal(": " + stat.getDominant().trait()).withStyle(ChatFormatting.GRAY))
                .append(Component.literal(" [" + stat.getRecessive().trait() + "]").withStyle(ChatFormatting.DARK_GRAY));
    }
}
