package com.seibel.distanthorizons.api.interfaces.world;

/** Compile-only stand-in for Distant Horizons' API interface of the same name (see src/dhapi/README.md). */
public interface IDhApiLevelWrapper {
    String getDimensionName();

    com.seibel.distanthorizons.api.interfaces.render.IDhApiCustomRenderRegister getRenderRegister();
}
