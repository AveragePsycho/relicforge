package com.jams.relicforge.client.crowd;

import com.jams.relicforge.core.crowd.CrowdFrame;
import net.minecraftforge.client.event.RenderLevelStageEvent;

/**
 * Draws posed baked bodies (horde rework W2). One implementation batches into vanilla buffers ({@link BatchedBackend});
 * W3 adds an instanced one. {@code body(...)} (from {@link CrowdFrame.Draw}): one body; {@code world} is parts*12
 * floats from Pose (pixels, body space); {@code x, y, z} the body's feet relative to the camera; yaw in radians as the
 * crowd keeps it (atan2(z, x)); {@code lostMask} hides limb parts. Every opaque body of a frame comes before any faint
 * one (alpha below 1).
 */
public interface CrowdBackend extends CrowdFrame.Draw {
    /** Start of the horde's draw for this stage and pass. */
    void begin(RenderLevelStageEvent event, boolean shadowPass);

    void end();

    /** Vertices written since begin (for the counters). */
    int vertices();
}
