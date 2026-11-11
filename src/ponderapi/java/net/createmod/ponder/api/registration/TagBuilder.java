package net.createmod.ponder.api.registration;

import net.minecraft.world.level.ItemLike;

/** Compile-only stand-in (src/ponderapi/README.md). */
public interface TagBuilder {
	TagBuilder title(String title);

	TagBuilder description(String description);

	TagBuilder addToIndex();

	TagBuilder idAsIcon();

	TagBuilder item(ItemLike item, boolean useAsIcon, boolean useAsMainItem);

	void register();
}
