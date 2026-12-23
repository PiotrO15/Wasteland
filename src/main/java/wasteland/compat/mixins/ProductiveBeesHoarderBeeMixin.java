package wasteland.compat.mixins;

import cy.jdkdigital.productivebees.common.entity.bee.hive.HoarderBee;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(HoarderBee.class)
public abstract class ProductiveBeesHoarderBeeMixin {

    @ModifyArg(
            method = "dropEquipment",
            at = @At(
                    value = "INVOKE",
                    target = "Lcy/jdkdigital/productivebees/common/entity/bee/hive/HoarderBee;spawnAtLocation(Lnet/minecraft/world/level/ItemLike;)Lnet/minecraft/world/entity/item/ItemEntity;"
            )
    )
    private ItemLike wasteland$replaceDroppedItem(ItemLike original) {
        HoarderBee self = (HoarderBee) (Object) this;
        return self.getBeeName().equals("hoarder") ? Items.SHULKER_SHELL : Items.HOPPER;
    }
}
