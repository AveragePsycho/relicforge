package com.jams.relicforge.core.visual;

/**
 * How a world effect moves (plan 04, world effects): half the theme of a {@link PowerCue#SCENE} cue, the other half a
 * {@link SceneLook}. A boss, a Vault, a Blight Works or a secret says what happened as a verb and what its place is made
 * of as a look; client.vfx.SceneVfx draws the pair. Ordinals travel over the network: append only, at most 16.
 */
public enum SceneVerb {
    /** Out from a point (a), as far as radius. */
    BURST,
    /** A soft cloud that hangs round a, radius wide. */
    PUFF,
    /** A stream from a toward b. */
    JET,
    /** Falls from a, spread over radius. */
    DRIP,
    /** Drifts up from an area of radius round a. */
    RISE,
    /** A ring on the floor at a, radius wide. */
    RING,
    /** Points along a to b. */
    TRAIL,
    /** Fast, short sparks that fall, from a. */
    SPARKS,
    /** Debris with weight and a flash, from a. */
    SHATTER,
    /** One or two frames of light at a. */
    FLICKER,
    /** Orbits a at radius, closing in. */
    SWIRL,
    /** Creeps out along the surface under a, as far as radius. */
    SEEP;

    public static final int MAX = 16;

    public static SceneVerb of(int i) {
        SceneVerb[] all = values();
        return i >= 0 && i < all.length ? all[i] : BURST;
    }

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public static SceneVerb byId(String id) {
        for (SceneVerb v : values()) if (v.id().equals(id)) return v;
        return null;
    }
}
