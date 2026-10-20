package com.jams.relicforge.client.archivist.inside;

import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The Scrivener's cues drawn with Lodestone (archivist.inside.guardian.ScrivenerCues), using {@link InsideVfx}'s palette and
 * builders. {@code a} is the cue's anchor, {@code b} its first extra point, {@code p} all extra points as offsets.
 */
final class ScrivenerVfx {
    private ScrivenerVfx() {}

    static void play(Level level, int cue, Vec3 a, Vec3 b, float[] p, float x, float y, int c) {
        switch (cue) {
            default -> {}
        }
    }
}
