package net.createmod.ponder.api.scene;

import net.minecraft.core.BlockPos;

import java.util.function.Predicate;

/** Compile-only stand-in (src/ponderapi/README.md). */
public interface Selection extends Iterable<BlockPos>, Predicate<BlockPos> {
	Selection add(Selection other);
}
