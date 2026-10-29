package com.seibel.distanthorizons.api.interfaces.render;

import com.seibel.distanthorizons.api.objects.render.DhApiRenderableBox;

/** Compile-only stand-in for Distant Horizons' API type of the same name (see src/dhapi/README.md). */
public interface IDhApiCustomRenderObjectFactory {
    IDhApiRenderableBoxGroup createRelativePositionedGroup(String resourceLocation, com.seibel.distanthorizons.api.objects.math.DhApiVec3d origin, java.util.List<DhApiRenderableBox> boxes);

    IDhApiRenderableBoxGroup createAbsolutePositionedGroup(String resourceLocation, java.util.List<DhApiRenderableBox> boxes);
}
