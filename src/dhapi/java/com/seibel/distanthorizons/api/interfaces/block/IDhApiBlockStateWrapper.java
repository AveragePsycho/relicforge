package com.seibel.distanthorizons.api.interfaces.block;

/** Compile-only stand-in for Distant Horizons' API interface of the same name (see src/dhapi/README.md). */
public interface IDhApiBlockStateWrapper {
    Object getWrappedMcObject();

    boolean isAir();
}
