package net.createmod.ponder.api.scene;

import net.minecraft.world.phys.Vec3;

/** Compile-only stand-in (src/ponderapi/README.md). */
public interface VectorUtil {
	Vec3 topOf(int x, int y, int z);

	Vec3 blockSurface(net.minecraft.core.BlockPos pos, net.minecraft.core.Direction face);
}
