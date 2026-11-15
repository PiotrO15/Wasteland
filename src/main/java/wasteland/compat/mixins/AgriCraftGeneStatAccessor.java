package wasteland.compat.mixins;

import com.agricraft.agricraft.api.genetic.GeneStat;
import com.agricraft.agricraft.api.stat.AgriStat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = GeneStat.class, remap = false)
public interface AgriCraftGeneStatAccessor {
    @Accessor("stat")
    AgriStat getStat();
}
