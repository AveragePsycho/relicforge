package com.seibel.distanthorizons.api.objects.render;

import com.seibel.distanthorizons.api.enums.rendering.EDhApiBlockMaterial;
import com.seibel.distanthorizons.api.objects.math.DhApiVec3d;

/** Compile-only stand-in for Distant Horizons' API type of the same name (see src/dhapi/README.md). */
public class DhApiRenderableBox {
    public DhApiVec3d minPos;
    public DhApiVec3d maxPos;
    public java.awt.Color color;

    public DhApiRenderableBox(DhApiVec3d min, DhApiVec3d max, java.awt.Color color, EDhApiBlockMaterial material) {
    }
}
