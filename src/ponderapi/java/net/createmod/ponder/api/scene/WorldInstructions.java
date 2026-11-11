package net.createmod.ponder.api.scene;

import net.minecraft.core.Direction;

/** Compile-only stand-in (src/ponderapi/README.md). */
public interface WorldInstructions {
	void showSection(Selection selection, Direction fadeInDirection);

	void toggleRedstonePower(Selection selection);

	void modifyEntity(net.createmod.ponder.api.element.ElementLink<net.createmod.ponder.api.element.EntityElement> link, java.util.function.Consumer<net.minecraft.world.entity.Entity> entityCallBack);

	net.createmod.ponder.api.element.ElementLink<net.createmod.ponder.api.element.EntityElement> createEntity(java.util.function.Function<net.minecraft.world.level.Level, net.minecraft.world.entity.Entity> factory);
}
