package net.createmod.ponder.api.level;

/** Compile-only stand-in (src/ponderapi/README.md); the real one is a Level (through catnip's SchematicLevel). */
public abstract class PonderLevel extends net.minecraft.world.level.Level {
	protected PonderLevel() {
		super(null, null, null, null, null, false, false, 0L, 0);
	}
}
