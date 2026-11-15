package wasteland.compat.mixins;

import com.agricraft.agricraft.api.genetic.AgriGenePair;
import com.agricraft.agricraft.api.genetic.AgriGenome;
import com.agricraft.agricraft.common.util.LangUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.TooltipFlag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;

@Mixin(value = AgriGenome.class, remap = false)
public abstract class AgriGenomeMixin {

    @Shadow public abstract AgriGenePair<String> getSpeciesGene();
    @Shadow public abstract Collection<AgriGenePair<Integer>> getStatGenes();

    @Inject(method = "appendHoverText", at = @At("HEAD"), cancellable = true)
    private void wasteland$appendRecessive(List<Component> tooltipComponents, TooltipFlag isAdvanced, CallbackInfo ci) {
        tooltipComponents.add(wasteland$species(this.getSpeciesGene()));

        this.getStatGenes().stream()
                .sorted(Comparator.comparing(pair -> pair.getGene().getId()))
                .filter(pair -> {
                    if (pair.getGene() instanceof AgriCraftGeneStatAccessor stat)
                        return !stat.getStat().isHidden();
                    return false;
                })
                .forEach(pair -> tooltipComponents.add(wasteland$stat(pair)));

        ci.cancel();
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