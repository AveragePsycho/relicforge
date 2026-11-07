package net.createmod.ponder.foundation;

import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.SceneRegistryAccess;

/** Compile-only stand-in (src/ponderapi/README.md). */
public class PonderIndex {
	public static void addPlugin(PonderPlugin plugin) {
		throw new UnsupportedOperationException("stand-in");
	}

	public static SceneRegistryAccess getSceneAccess() {
		throw new UnsupportedOperationException("stand-in");
	}
}
