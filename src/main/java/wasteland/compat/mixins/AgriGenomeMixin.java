package wasteland.compat.mixins;

import com.agricraft.agricraft.api.genetic.AgriGenePair;
import com.agricraft.agricraft.api.genetic.AgriGenome;
import com.agricraft.agricraft.common.util.LangUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.TooltipFlag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wasteland.compat.GenomeSourceTag;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;

@Mixin(value = AgriGenome.class, remap = false)
public abstract class AgriGenomeMixin implements GenomeSourceTag {

    @Shadow
    public abstract AgriGenePair<String> getSpeciesGene();
    @Shadow
    public abstract Collection<AgriGenePair<Integer>> getStatGenes();

    @Unique
    private CompoundTag wasteland$sourceTag;

    @Override
    public CompoundTag wasteland$getSourceTag() { return this.wasteland$sourceTag; }
    @Override
    public void wasteland$setSourceTag(CompoundTag tag) { this.wasteland$sourceTag = tag; }

    @Inject(method = "fromNBT", at = @At("RETURN"))
    private static void wasteland$rememberTag(CompoundTag tag, CallbackInfoReturnable<AgriGenome> cir) {
        if (cir.getReturnValue() instanceof GenomeSourceTag holder) {
            holder.wasteland$setSourceTag(tag);
        }
    }

    @Inject(method = "appendHoverText", at = @At("HEAD"), cancellable = true)
    private void wasteland$appendRecessive(List<Component> tooltipComponents, TooltipFlag isAdvanced, CallbackInfo ci) {
        CompoundTag source = this.wasteland$sourceTag;
        CompoundTag genes = source != null && source.contains("genes") ? source.getCompound("genes") : null;

        AgriGenePair<String> species = this.getSpeciesGene();
        if (wasteland$has(genes, species.getGene().getId(), "dom")) {
            tooltipComponents.add(wasteland$species(species, wasteland$has(genes, species.getGene().getId(), "rec")));
        }

        this.getStatGenes().stream()
                .sorted(Comparator.comparing(pair -> pair.getGene().getId()))
                .filter(pair -> pair.getGene() instanceof AgriCraftGeneStatAccessor stat
                        && !stat.getStat().isHidden())
                .filter(pair -> wasteland$has(genes, pair.getGene().getId(), "dom"))
                .forEach(pair -> tooltipComponents.add(
                        wasteland$stat(pair, wasteland$has(genes, pair.getGene().getId(), "rec"))));

        ci.cancel();
    }

    @Unique
    private static boolean wasteland$has(CompoundTag genes, String geneId, String key) {
        return genes == null || genes.getCompound(geneId).contains(key);
    }

    @Unique
    private static Component wasteland$species(AgriGenePair<String> species, boolean showRecessive) {
        MutableComponent component = Component.translatable("agricraft.gene.species")
                .append(": ")
                .withStyle(ChatFormatting.GRAY)
                .append(LangUtils.plantName(species.getDominant().trait()).copy().withStyle(ChatFormatting.GRAY));

        if (showRecessive) {
            component.append(Component.literal(" [").withStyle(ChatFormatting.DARK_GRAY))
                    .append(LangUtils.plantName(species.getRecessive().trait()).copy().withStyle(ChatFormatting.DARK_GRAY))
                    .append(Component.literal("]").withStyle(ChatFormatting.DARK_GRAY));
        }

        return component;
    }

    @Unique
    private static Component wasteland$stat(AgriGenePair<Integer> stat, boolean showRecessive) {
        MutableComponent component = Component.translatable("agricraft.stat." + stat.getGene().getId()).withStyle(ChatFormatting.GRAY)
                .append(Component.literal(": " + stat.getDominant().trait()).withStyle(ChatFormatting.GRAY));

        if (showRecessive) {
            component.append(Component.literal(" [" + stat.getRecessive().trait() + "]").withStyle(ChatFormatting.DARK_GRAY));
        }

        return component;
    }
}