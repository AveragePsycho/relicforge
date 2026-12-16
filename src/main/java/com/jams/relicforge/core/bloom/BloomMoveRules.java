package com.jams.relicforge.core.bloom;

/**
 * The numbers behind the Bloom's moves (the design doc's starting values), in one place for tuning. Ticks unless said.
 */
public final class BloomMoveRules {
    private BloomMoveRules() {}

    // --- shared -------------------------------------------------------------------------------------------------------
    /** Lurch: speed while it bursts (times its own). */
    public static final double LURCH_SPEED = 2.1;
    /** Grab and Bite: held this long at most, then the bite lands at this many times its blow. */
    public static final int GRAB_HOLD = 30;
    public static final double BITE_DAMAGE = 1.6;
    /** Call: once a Fruiting body has seen a player, it may call (once a minute at most). */
    public static final double CALL_RADIUS = 96;

    // --- Dweller --------------------------------------------------------------------------------------------------------
    /** Corner Wait: a sleeper beside a doorway grabs whoever passes this close with no arm-raise. */
    public static final double CORNER_REACH = 2;
    /** Strand Curtain: lasts this long; walking through slows this much for this long, and twangs this loud. */
    public static final int STRAND_LIFE = 20 * 60 * 5;
    public static final double STRAND_SLOW = 0.4;
    public static final int STRAND_SLOW_TICKS = 20;
    public static final int STRAND_NOISE = 16;
    /** Cap Breath: rolls this far along the floor and hangs this long; inside, sight is cut to about this far. */
    public static final double CAP_RADIUS = 6;
    public static final int CAP_SECONDS = 8;
    public static final double CAP_SIGHT = 6;

    // --- Ward -------------------------------------------------------------------------------------------------------------
    /** Retch: the puddle's size and life, and how much it slows. */
    public static final double RETCH_PUDDLE = 1.5;
    public static final int RETCH_SECONDS = 4;
    public static final double RETCH_SLOW = 0.2;
    /** Sac Toss: carries this many, regrows one each this often; the cloud's size and life. */
    public static final int SACS = 3;
    public static final int SAC_REGROW = 20 * 30;
    public static final double SAC_RADIUS = 3;
    public static final int SAC_SECONDS = 6;
    /** Mend Bloom: sprays this often, within this range: kin heal this share and regrow lost limbs over this long. */
    public static final double MEND_RANGE = 8, MEND_SHARE = 0.10;
    public static final int MEND_REGROW = 20 * 10;
    /** Last Breath: a melee kill bursts it into a cloud this big. */
    public static final double LAST_BREATH_RADIUS = 4;
    public static final int LAST_BREATH_SECONDS = 5;

    // --- Stack ------------------------------------------------------------------------------------------------------------
    /** Hiss: a blow from behind vents a puff this big for this long. */
    public static final double HISS_RADIUS = 2;
    public static final int HISS_SECONDS = 3;
    /** Smokestack: a plume this high; the haze lane it lays lasts this long and runs this far downwind. */
    public static final double PLUME_HEIGHT = 12;
    public static final int HAZE_SECONDS = 30;
    public static final double HAZE_LENGTH = 24, HAZE_RADIUS = 3;
    /** Pod Volley: 3 to 5 pods at the last loud noise heard within this long; each bursts this big. */
    public static final int PODS_MIN = 3, PODS_MAX = 5;
    public static final int NOISE_MEMORY = 20 * 10;
    public static final double POD_RADIUS = 2, POD_KNOCK = 0.5;
    public static final int POD_SECONDS = 4;

    // --- Bulwark ------------------------------------------------------------------------------------------------------------
    /** Shoulder Shove: a raised shield is down this long. */
    public static final int SHIELD_DOWN = 40;
    public static final double SHOVE_KNOCK = 1.2;
    /** Charge: runs this far at this speed, throws players this far aside; a miss into a wall stuns it this long. */
    public static final double CHARGE_RANGE = 12, CHARGE_SPEED = 0.55, CHARGE_KNOCK = 1.6;
    public static final int CHARGE_STUN = 40;
    /** Shell Turn: blows from behind and above land at this share. */
    public static final double SHELL_SHARE = 0.3;
    /** Club Slam: a shockwave this far (half with one club), knocking up, slowing this long. */
    public static final double SLAM_RADIUS = 5, SLAM_UP = 0.6;
    public static final int SLAM_SLOW = 30;

    // --- Quillgunner -----------------------------------------------------------------------------------------------------------
    /** Quill Flick: a light dart that stays in you this long. */
    public static final double QUILL_DAMAGE = 0.6;
    public static final int QUILL_STUCK = 200;
    /** Barrel Burst: this many quills in a cone this wide (degrees), this far; this many shots before the bandolier regrows. */
    public static final int BURST_QUILLS = 6;
    public static final double BURST_CONE = 30, BURST_RANGE = 16;
    public static final int BURST_SHOTS = 5, RELOAD = 30, BANDOLIER_REGROW = 20 * 40;
    /** Pinning Shot: pins a foot this long; the puffball it lobs at cover flies this far. */
    public static final int PIN_TICKS = 30;
    public static final double PUFFBALL_RANGE = 18;

    // --- Blind -------------------------------------------------------------------------------------------------------------------
    /** Listen and Rush: hears this many times further than the others, and ignores what stands still. */
    public static final double BLIND_HEARING = 2;
    /** Lockjaw: holds this long, then bites this share of max health. */
    public static final int LOCKJAW_HOLD = 60;
    public static final double LOCKJAW_SHARE = 0.35;
    /** Knock: for this long every Blind within this range hears every moving player within it. */
    public static final int KNOCK_TICKS = 100;
    public static final double KNOCK_RANGE = 32;

    // --- calm pace --------------------------------------------------------------------------------------------------------------
    /** One spore cloud per this many blocks at once (a new one nearer than this to a live one waits). */
    public static final double CLOUD_SPACING = 6;
}
