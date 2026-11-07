package net.createmod.ponder.api.element;

import net.createmod.ponder.api.PonderPalette;
import net.minecraft.world.phys.Vec3;

/** Compile-only stand-in (src/ponderapi/README.md). */
public interface TextElementBuilder {
	TextElementBuilder colored(PonderPalette color);

	TextElementBuilder pointAt(Vec3 vec);

	TextElementBuilder text(String defaultText);

	TextElementBuilder placeNearTarget();

	TextElementBuilder attachKeyFrame();
}
