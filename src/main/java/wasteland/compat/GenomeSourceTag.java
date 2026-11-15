package wasteland.compat;

import net.minecraft.nbt.CompoundTag;

public interface GenomeSourceTag {
    CompoundTag wasteland$getSourceTag();
    void wasteland$setSourceTag(CompoundTag tag);
}
