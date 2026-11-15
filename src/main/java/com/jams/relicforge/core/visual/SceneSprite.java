package com.jams.relicforge.core.visual;

/**
 * What a {@link SceneLook} is drawn with: one of the mod's own particle types (by registered name, its texture list in
 * {@code assets/relicforge/particles/<name>.json}), or one of the shared shapes client.vfx.Fx makes without a texture.
 */
public enum SceneSprite {
    ARC("arc"), BUBBLE("bubble"), CRACK("crack"), DROPLET("droplet"), EMBER("ember"), FLAME("flame"), FROST("frost"),
    GLYPH("glyph"), LEAF("leaf"), PUFF("puff"), RIFT("rift"), RIPPLE("ripple"), ROCK("rock"), SHARD("shard"),
    SPLATTER("splatter"),
    /** A soft glowing mote (Lodestone wisp). */
    MOTE(null),
    /** A streak along its velocity (Lodestone spark). */
    STREAK(null);

    /** The registered particle name, or null for a shared shape. */
    public final String particle;

    SceneSprite(String particle) {
        this.particle = particle;
    }

    /** True for a soft cloud sprite: the verbs that hang (PUFF) use whichever role of a look is soft. */
    public boolean soft() {
        return this == PUFF;
    }
}
