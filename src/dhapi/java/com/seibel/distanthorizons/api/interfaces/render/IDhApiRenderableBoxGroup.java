package com.seibel.distanthorizons.api.interfaces.render;

import com.seibel.distanthorizons.api.objects.render.DhApiRenderableBox;

/** Compile-only stand-in for Distant Horizons' API type of the same name (see src/dhapi/README.md). */
public interface IDhApiRenderableBoxGroup extends java.util.List<DhApiRenderableBox> {
    long getId();

    void setActive(boolean active);

    void setSsaoEnabled(boolean on);

    void triggerBoxChange();

    void setSkyLight(int light);

    void setBlockLight(int light);
}
