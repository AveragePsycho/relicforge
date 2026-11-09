package net.createmod.ponder.api.element;

import net.minecraft.world.item.ItemStack;

/** Compile-only stand-in (src/ponderapi/README.md). */
public interface InputElementBuilder {
	InputElementBuilder withItem(ItemStack stack);

	InputElementBuilder rightClick();
}
