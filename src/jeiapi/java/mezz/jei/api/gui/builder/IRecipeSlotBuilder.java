package mezz.jei.api.gui.builder;

import java.util.List;
import net.minecraft.world.item.ItemStack;

public interface IRecipeSlotBuilder {
    IRecipeSlotBuilder addItemStack(ItemStack itemStack);

    IRecipeSlotBuilder addItemStacks(List<ItemStack> itemStacks);
}
