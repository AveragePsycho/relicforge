package net.createmod.ponder.foundation.ui;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Compile-only stand-in (src/ponderapi/README.md). */
public class PonderUI extends net.minecraft.client.gui.screens.Screen {
	public static int ponderTicks;

	protected PonderUI() {
		super(Component.empty());
	}

	public net.createmod.ponder.foundation.PonderScene getActiveScene() {
		throw new UnsupportedOperationException("stand-in");
	}

	public static PonderUI of(ItemStack item) {
		throw new UnsupportedOperationException("stand-in");
	}
}
