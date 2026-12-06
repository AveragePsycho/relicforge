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
    DAMP_CARPET(SceneSprite.DROPLET, 0xA89A66, 0x6E6440, SceneSprite.PUFF, 0x8E8460, 0x5C5440, 0.13f, 18, 1.1f, false),
    /** The Pool Rooms: clean, bright water that falls fast and rings where it lands. */
    POOL_WATER(SceneSprite.DROPLET, 0x7FE0E8, 0x4FB8C8, SceneSprite.RIPPLE, 0xE6FBFF, 0xA8E8F0, 0.14f, 14, 1.2f, false),
    /** The Boiler Rooms: steam in straight jets that fade at the tip, an ember or two inside. */
    BOILER_STEAM(SceneSprite.PUFF, 0xE8ECEF, 0xB8BEC4, SceneSprite.EMBER, 0xFF8A2B, 0xC84A10, 0.2f, 16, -0.2f, false),
    /** The Parkade: sodium lamp light that sweeps; what breaks is concrete chips with weight. */
    HEADLIGHT(SceneSprite.MOTE, 0xFFB04A, 0xE07A20, SceneSprite.ROCK, 0x8C8C8C, 0x5A5A5A, 0.3f, 10, 1.0f, true),
    /** The School: dry chalk dust that hangs, chalk marks drifting down. */
    CHALK(SceneSprite.PUFF, 0xF2F2EA, 0xD0D0C6, SceneSprite.GLYPH, 0xF2F2EA, 0xC8C8BE, 0.2f, 30, 0.05f, false),
    /** The Library, Confiscation and Re-filing: flat pale flakes that flutter (high spin, low gravity). */
    PAPER(SceneSprite.SHARD, 0xE9DFC8, 0xC8BFA8, SceneSprite.PUFF, 0xC8BFA8, 0x9A9280, 0.16f, 30, 0.15f, false),
    /** The Hotel: slow, heavy, low to the floor; candle-gold points. */
    VELVET(SceneSprite.PUFF, 0x8A1E2A, 0x5A1018, SceneSprite.EMBER, 0xFFD27A, 0xC89040, 0.3f, 40, 0.02f, false),
    /** The Mall: a two-colour neon buzz; glass that falls. */
    NEON(SceneSprite.ARC, 0xFF4FD8, 0xC02AA0, SceneSprite.SHARD, 0x4FE8FF, 0x2AA8C8, 0.2f, 8, 1.0f, true),
    /** The Research Floor: sterile, small, even, slow bubbles; a thin pale arc. */
    SPECIMEN(SceneSprite.BUBBLE, 0x9AF0D0, 0x60C0A0, SceneSprite.ARC, 0xF0F8F8, 0xB0D8E0, 0.12f, 20, -0.1f, false),
    /** The Rigging: wood splinters and sawdust falling from above. */
    ROPE_DUST(SceneSprite.ROCK, 0xD0A868, 0x8A6A38, SceneSprite.PUFF, 0xD8C8A8, 0xA89878, 0.12f, 20, 1.0f, false),
    /** Pipework and the Plenum: a scalding grey vent with orange in it; rises fast. */
    PIPE_HEAT(SceneSprite.PUFF, 0xA8A098, 0x6E6862, SceneSprite.EMBER, 0xFF5A1E, 0xB83010, 0.2f, 14, -0.3f, false),
    /** The Cat's Cradle and the Interstice: lines, not dots; a taut pale strand, snapped ends curling. */
    THREAD(SceneSprite.STREAK, 0xE8D8FF, 0xB8A0E8, SceneSprite.SHARD, 0xB8A0FF, 0x7860C8, 0.1f, 12, 0.6f, true),
    /** Ballast and the Abyss: bubbles rising in columns; pressure, not splash. */
    BRINE(SceneSprite.BUBBLE, 0x4FA8B8, 0x2A7080, SceneSprite.DROPLET, 0xCFF4F8, 0x8AC8D0, 0.14f, 24, -0.4f, false),
    /** Ablative and the Annex Constructs: grinder sparks, fast, straight, green-white; they bounce once. */
    MILL_SPARK(SceneSprite.EMBER, 0xC8FFB0, 0x80C060, SceneSprite.SHARD, 0xE8E8E8, 0xA0A0A0, 0.1f, 10, 1.0f, true),
    /** Extrude: wood chips and planed curls, paper dust behind. */
    DRAWER_WOOD(SceneSprite.ROCK, 0xA87848, 0x6A4828, SceneSprite.PUFF, 0xE8DCC0, 0xB8AC90, 0.13f, 22, 1.0f, false),
    /**
     * The Blight's Works and Hives: brittle plates cracking, spores drifting (tint with the Hive's colour). Little ichor:
     * Jams cut it back on 2026-10-28, so no splatter.
     */
    CHITIN(SceneSprite.CRACK, 0x6E6A50, 0x46422E, SceneSprite.PUFF, 0x3A2A20, 0x2A1E18, 0.16f, 26, 0.6f, false),
    /** Secrets, the Margin and the strange side: black bars and ink that seeps along surfaces, never bursts. */
    HOUSE_INK(SceneSprite.GLYPH, 0x1A1A22, 0x0E0E14, SceneSprite.RIFT, 0xE9DFC8, 0xA8A090, 0.18f, 30, 0f, false);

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
