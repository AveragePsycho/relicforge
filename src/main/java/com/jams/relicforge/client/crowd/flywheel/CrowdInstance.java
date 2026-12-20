package com.jams.relicforge.client.crowd.flywheel;

import com.jams.relicforge.core.crowd.gpu.Palette;
import dev.engine_room.flywheel.api.instance.InstanceHandle;
import dev.engine_room.flywheel.api.instance.InstanceType;
import dev.engine_room.flywheel.lib.instance.AbstractInstance;

/**
 * One crowd body on the GPU path (horde rework W3): its part matrices ({@link Palette}), the lost-limb masks, light,
 * overlay, colour and a bounding sphere. Written by {@link InstancedBackend} every frame the body is drawn.
 */
public final class CrowdInstance extends AbstractInstance {
    /** Row-major 3x4 per part, {@link Palette#FLOATS} floats; the first {@link #parts} are written. */
    public final float[] rows = new float[Palette.FLOATS];
    public int parts;
    /** 0xAARRGGBB multiplied into the vertex colour; the alpha is the dither mask (CrowdFrame.maskAlpha). */
    public int argb = 0xFFFFFFFF;
    public int overlay, light;
    /** Part bits: parts not drawn, stumps drawn. */
    public int hidden, stumps;
    /** Bounding sphere relative to the drawing origin (blocks). */
    public float sx, sy, sz, sr;
    /** The share of the mesh's mould and decal lift kept at this body's distance (BodyBaker.liftScale). */
    public float lift = 1;

    public CrowdInstance(InstanceType<?> type, InstanceHandle handle) {
        super(type, handle);
    }

    /** Draws nothing (kept for a while so its mesh stays uploaded): every part hidden, sphere out of any view. */
    public void hide() {
        hidden = -1;
        stumps = 0;
        sx = sz = 0;
        sy = -1.0e5f;
        sr = 0;
        setChanged();
    }
}
