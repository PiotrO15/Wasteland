package wasteland.compat;

import com.blakebr0.mysticalagriculture.MysticalAgriculture;
import com.blakebr0.mysticalagriculture.api.crafting.IEnchanterRecipe;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.SlotWidget;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.EnchantedBookItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentInstance;

import java.util.List;
import java.util.stream.IntStream;

public class EnchanterEmiRecipe implements EmiRecipe {
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(MysticalAgriculture.MOD_ID, "textures/jei/enchanter.png");

    private final IEnchanterRecipe recipe;
    private final Enchantment enchantment;
    private final int maxLevel;

    public EnchanterEmiRecipe(IEnchanterRecipe recipe) {
        this.recipe = recipe;
        this.enchantment = recipe.getEnchantment();
        this.maxLevel = enchantment.getMaxLevel();
    }

    private EmiIngredient input(int slot, int level) {
        return EmiIngredient.of(recipe.getIngredients().get(slot),
                (long) recipe.getIngredientCounts().get(slot) * level);
    }

    private EmiStack output(int level) {
        return EmiStack.of(EnchantedBookItem.createForEnchantment(
                new EnchantmentInstance(enchantment, level)));
    }

    private int currentLevel() {
        return (int) (System.currentTimeMillis() / 1000 % maxLevel) + 1;
    }

    @Override
    public EmiRecipeCategory getCategory() { return ModEmiPlugin.ENCHANTER; }

    @Override
    public ResourceLocation getId() { return recipe.getId(); }

    @Override
    public List<EmiIngredient> getInputs() {
        return List.of(input(0, 1), input(1, 1), EmiStack.of(Items.BOOK));
    }

    @Override
    public List<EmiStack> getOutputs() {
        return IntStream.rangeClosed(1, maxLevel).mapToObj(this::output).toList();
    }

    @Override
    public int getDisplayWidth() { return 144; }

    @Override
    public int getDisplayHeight() { return 26; }

    @Override
    public void addWidgets(WidgetHolder widgets) {
        widgets.addTexture(TEXTURE, 0, 0, 144, 26, 0, 0);

        widgets.add(new LevelSlot(0, 0, 4)).drawBack(false).recipeContext(this);
        widgets.add(new LevelSlot(1, 22, 4)).drawBack(false).recipeContext(this);
        widgets.addSlot(EmiStack.of(Items.BOOK), 62, 4).drawBack(false).recipeContext(this);
        widgets.add(new LevelSlot(3, 122, 4)).drawBack(false).recipeContext(this);
    }

    private class LevelSlot extends SlotWidget {
        private final int index;

        LevelSlot(int index, int x, int y) {
            super(index == 3 ? output(1) : input(index, 1), x, y);
            this.index = index;
        }

        @Override
        public EmiIngredient getStack() {
            int level = currentLevel();
            return index == 3 ? output(level) : input(index, level);
        }
    }
}
