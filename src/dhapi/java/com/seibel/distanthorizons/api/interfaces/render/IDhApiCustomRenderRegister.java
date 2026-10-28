package com.seibel.distanthorizons.api.interfaces.render;

/** Compile-only stand-in for Distant Horizons' API type of the same name (see src/dhapi/README.md). */
public interface IDhApiCustomRenderRegister {
    void add(IDhApiRenderableBoxGroup group) throws IllegalArgumentException;

    IDhApiRenderableBoxGroup remove(long id);
}
