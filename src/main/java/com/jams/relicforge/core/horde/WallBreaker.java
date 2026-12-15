package com.jams.relicforge.core.horde;

import java.util.HashMap;
import java.util.Map;

/**
 * Crowd weight on weak blocks (brief question 6 A: doors, glass and other weak blocks give way inside cities; claimed
 * and settled chunks never do — the game's filter decides which blocks qualify). Pushes from {@link Horde#drainPushes}
 * add up per block and fade when the crowd lets go; a block breaks once its strain passes its toughness.
 */
public final class WallBreaker {
    private final Map<Long, float[]> strain = new HashMap<>();
    /** Strain lost per tick, as a share. */
    public float fade = 0.02f;

    /** Adds one tick of pushing; returns true when the block should break now. */
    public boolean push(int x, int y, int z, int agents, float toughness) {
        long k = Horde.pack(x, y, z);
        float[] s = strain.computeIfAbsent(k, kk -> new float[2]);
        // More bodies push harder, but not linearly: the back rows mostly push each other.
        s[0] += (float) Math.sqrt(agents);
        s[1] = 0;
        if (s[0] >= toughness) { strain.remove(k); return true; }
        return false;
    }

    /** Strain so far on a block (for cracking visuals), 0 when none. */
    public float strain(int x, int y, int z) {
        float[] s = strain.get(Horde.pack(x, y, z));
        return s == null ? 0 : s[0];
    }

    /** Once a tick after the pushes: unpushed blocks relax. */
    public void tick() {
        strain.values().removeIf(s -> {
            s[1]++;
            if (s[1] > 1) s[0] *= 1 - fade;
            return s[0] < 0.5f;
        });
    }
}
