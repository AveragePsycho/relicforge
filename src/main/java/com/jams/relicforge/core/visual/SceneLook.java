package com.jams.relicforge.core.visual;

/**
 * What a world effect is made of (plan 04, world effects): one per place or material, so no two places share a look.
 * Each is a body (the thing itself) and an accent (what comes off it), two colours each, a base scale and life in
 * ticks, a gravity (positive falls, negative rises) and whether it glows (additive, plus a light on the bigger verbs).
 * Ordinals travel over the network: append only, at most 64.
 */
public enum SceneLook {
    /**
     * Level 0 and the Custodian: fluorescent tube light. Hard, brief, flickers then dies; the dust under it is carpet
     * fibre, not smoke.
     */
    TUBE_LIGHT(SceneSprite.ARC, 0xF4F0C8, 0xD8CE98, SceneSprite.PUFF, 0xB8A878, 0x7C7050, 0.2f, 8, 0f, true),
    /**
     * Level 0's wet: tea-coloured water out of stained ceiling tiles and soaked carpet. Falls with weight, never bright
     * (the Pool Rooms' clean water is its own look).
     */
    DAMP_CARPET(SceneSprite.DROPLET, 0xA89A66, 0x6E6440, SceneSprite.PUFF, 0x8E8460, 0x5C5440, 0.13f, 18, 1.1f, false);

    public static final int MAX = 64;

    public final SceneSprite body, accent;
    public final int bodyFrom, bodyTo, accentFrom, accentTo;
    public final float scale, gravity;
    public final int life;
    public final boolean glows;

    SceneLook(SceneSprite body, int bodyFrom, int bodyTo, SceneSprite accent, int accentFrom, int accentTo, float scale, int life,
              float gravity, boolean glows) {
        this.body = body;
        this.bodyFrom = bodyFrom;
        this.bodyTo = bodyTo;
        this.accent = accent;
        this.accentFrom = accentFrom;
        this.accentTo = accentTo;
        this.scale = scale;
        this.life = life;
        this.gravity = gravity;
        this.glows = glows;
    }

    public static SceneLook of(int i) {
        SceneLook[] all = values();
        return i >= 0 && i < all.length ? all[i] : TUBE_LIGHT;
    }

    public String id() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public static SceneLook byId(String id) {
        for (SceneLook l : values()) if (l.id().equals(id)) return l;
        return null;
    }
}
