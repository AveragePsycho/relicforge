package com.jams.relicforge.core.backrooms;

import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;

import javax.annotation.Nullable;
import java.util.Locale;

/**
 * Strange side OP3 (Jams X3 A): a Redacted floor's House Rule (B30 on). Each such floor rolls one. It is never
 * written down; the floor carries its tells, breaking it never kills on the spot but brings something, and the
 * Casebook files a card for it once someone leaves the floor alive. Pure; the runtime is {@code strange.FloorRules}.
 */
public enum HouseRule {
    /** Sprinting kills the nearest light; every third dark light wakes something. */
    NO_RUNNING,
    /** What hunts here moves only while it's watched. */
    DONT_LOOK_BACK,
    /** Opening a shut door or shutting an open one shuffles that piece away, with you in it. */
    DOORS_AS_FOUND,
    /** Every few minutes the light goes amber a while; anyone moving then is marked for the floor's hunt. */
    QUIET_HOURS,
    /** The floor holds one more of you than it should. */
    HEAD_COUNT;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    @Nullable
    public static HouseRule of(String id) {
        for (HouseRule r : values()) if (r.id().equals(id)) return r;
        return null;
    }

    /** The rule floor {@code f} keeps, or null: only Redacted floors keep one. */
    @Nullable
    public static HouseRule of(OffPlanLevel.Floor f) {
        return f == null || f.stratum != OffPlanLevel.Stratum.REDACTED ? null : roll(f.seed);
    }

    /** The rule a Redacted floor of {@code seed} keeps. */
    public static HouseRule roll(long seed) {
        SeededRandom r = new SeededRandom(Seeds.combine(seed, Seeds.ofString("house_rule")));
        return values()[r.nextInt(values().length)];
    }

    // --- the rules' numbers -------------------------------------------------------------------------

    /** NO_RUNNING: how far a sprint reaches for a light, how often it can take one, and every how many dark lights wake something. */
    public static final int SPRINT_REACH = 12, SPRINT_EVERY = 40, DARK_WAKES = 3;
    /** How long a light a sprint put out stays out, ticks. */
    public static final int DARK_FOR = 12000;

    /** QUIET_HOURS: the cycle, how long the amber lasts, and how long before it the hum drops. */
    public static final int QUIET_EVERY = 3600, QUIET_FOR = 400, QUIET_WARN = 60;

    /** Where in the quiet-hours cycle game time {@code t} is: true while the amber is up. */
    public static boolean amber(long t) {
        return Math.floorMod(t, QUIET_EVERY) >= QUIET_EVERY - QUIET_FOR;
    }

    /** Whether game time {@code t} is the moment the hum drops before the amber. */
    public static boolean warning(long t) {
        return Math.floorMod(t, QUIET_EVERY) == QUIET_EVERY - QUIET_FOR - QUIET_WARN;
    }

    /** How far a player may drift during the amber (a look about, a shuffle) before it counts as moving, blocks per second. */
    public static final double QUIET_DRIFT = 1.0;

    /** DOORS_AS_FOUND: ticks from the door moving to the piece going, and how near to the door others go with you. */
    public static final int DOOR_SHUFFLE = 12;
    public static final double DOOR_TAKES = 4.0;

    /** HEAD_COUNT: ticks alone with it (no one else of yours within reach) before the extra one shows what it is. */
    public static final int ALONE_TICKS = 200;
    public static final double ALONE_REACH = 20;

    /** At most this many things a floor brings for broken rules are up at once. */
    public static final int BROUGHT_CAP = 4;

    // --- SB9, the Tenant ------------------------------------------------------------------------------

    /** How many Redacted floors have a Tenant keeping their rule. */
    public static final double TENANT_CHANCE = 0.5;
    /** Its furniture: carry this many pieces out of its piece and it leaves the floor for good. */
    public static final int FURNITURE = 5;

    /** Whether the Redacted floor of {@code seed} has a Tenant. */
    public static boolean tenant(long seed) {
        return new SeededRandom(Seeds.combine(seed, Seeds.ofString("tenant"))).chance(TENANT_CHANCE);
    }

    /** Which of a floor's {@code pieces} pieces the Tenant lives in. */
    public static int tenantPiece(long seed, int pieces) {
        return new SeededRandom(Seeds.combine(seed, Seeds.ofString("tenant_piece"))).nextInt(Math.max(1, pieces));
    }
}
