package mezz.jei.api.helpers;

import mezz.jei.api.gui.ITickTimer;
import mezz.jei.api.gui.drawable.IDrawable;
import net.minecraft.world.item.ItemStack;

public interface IGuiHelper {
    IDrawable createBlankDrawable(int width, int height);

    IDrawable createDrawableItemStack(ItemStack ingredient);

    ITickTimer createTickTimer(int ticksPerCycle, int maxValue, boolean countDown);
}
