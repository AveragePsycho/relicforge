package com.jams.relicforge.core.bloom;

import com.jams.relicforge.core.infected.BloomStrain;

import java.util.Locale;
import java.util.Optional;

/**
 * The Bloom's moves (outbreak thread E, "The Bloom: strain moves and relic versions", Jams answered E1-E8 all A but E6 B):
 * a shared kit every Bloomed has, and one move per strain per stage. A body has every move of its strain up to its stage
 * (a Fruiting one has all three), and each move needs the growth it comes from: shoot that off and the move is gone
 * ({@link BloomMoves#has}).
 *
 * <p>{@link Kind#ACTIVE} moves are picked in a fight as a Facsimile's are: a wind-up you can read (0.5 to 1.5 s), the move,
 * a recovery you can punish. {@link Kind#REACTION} moves answer something done to it (a blow from behind, a noise, a kill),
 * and {@link Kind#PASSIVE} ones change how it is all the time.
 *
 * @param minRange, maxRange blocks to its target's near side (ordinary body)
 * @param windup             the tell, ticks
 * @param active             how long the move lasts, ticks
 * @param recover            open afterwards, ticks
 * @param cooldown           before it may make it again, from the end of the move, ticks
 * @param noise              radius of the noise the move makes (core rules' noise table), 0 for none
 */
public enum BloomMove {
    // --- the shared kit --------------------------------------------------------------------------------------------
    LURCH(null, 1, Kind.ACTIVE, Need.LEGS, 3, 8, 10, 20, 4, 100, true, 4, 0),
    GRAB_BITE(null, 1, Kind.ACTIVE, Need.NONE, 0, 2.4, 10, 30, 14, 140, true, 4, 0),
    CALL(null, 3, Kind.ACTIVE, Need.HEAD, 0, 40, 20, 4, 10, 20 * 60, true, 9, 96),

    // --- Dweller (homes, shops, offices): the ambusher --------------------------------------------------------------
    CORNER_WAIT(BloomStrain.DWELLER, 1, Kind.PASSIVE, Need.TORSO_GROWTH, 0, 2, 0, 0, 0, 0, false, 0, 0),
    STRAND_CURTAIN(BloomStrain.DWELLER, 2, Kind.ACTIVE, Need.HEAD_GROWTH, 0, 24, 24, 6, 8, 20 * 60 * 5, false, 3, 0),
    CAP_BREATH(BloomStrain.DWELLER, 3, Kind.ACTIVE, Need.HEAD_GROWTH, 0, 6, 16, 10, 16, 20 * 20, true, 6, 16),

    // --- Ward (hospitals): the medic and the gas --------------------------------------------------------------------
    RETCH(BloomStrain.WARD, 1, Kind.ACTIVE, Need.TORSO_GROWTH, 3, 8, 18, 2, 12, 120, true, 5, 12),
    SAC_TOSS(BloomStrain.WARD, 2, Kind.ACTIVE, Need.TORSO_GROWTH, 4, 14, 20, 4, 14, 100, true, 6, 24),
    MEND_BLOOM(BloomStrain.WARD, 3, Kind.ACTIVE, Need.TORSO_GROWTH, 0, 40, 14, 8, 10, 120, false, 8, 16),
    LAST_BREATH(BloomStrain.WARD, 3, Kind.REACTION, Need.TORSO_GROWTH, 0, 0, 0, 0, 0, 0, false, 0, 24),

    // --- Stack (industry): fog and shelling --------------------------------------------------------------------------
    HISS(BloomStrain.STACK, 1, Kind.REACTION, Need.TORSO_GROWTH, 0, 0, 0, 0, 0, 60, false, 0, 12),
    SMOKESTACK(BloomStrain.STACK, 2, Kind.ACTIVE, Need.TORSO_GROWTH, 6, 32, 24, 200, 16, 20 * 45, true, 5, 24),
    POD_VOLLEY(BloomStrain.STACK, 3, Kind.ACTIVE, Need.TORSO_GROWTH, 0, 40, 26, 20, 16, 20 * 12, false, 6, 48),

    // --- Bulwark (military): breaker and shield ------------------------------------------------------------------------
    SHOULDER_SHOVE(BloomStrain.BULWARK, 1, Kind.ACTIVE, Need.TORSO_GROWTH, 0, 2.4, 10, 4, 10, 80, true, 5, 24),
    CHARGE(BloomStrain.BULWARK, 2, Kind.ACTIVE, Need.ANY_GROWTH, 4, 12, 16, 30, 16, 20 * 8, true, 5, 48),
    SHELL_TURN(BloomStrain.BULWARK, 3, Kind.PASSIVE, Need.ANY_GROWTH, 0, 0, 0, 0, 0, 0, false, 0, 0),
    CLUB_SLAM(BloomStrain.BULWARK, 3, Kind.ACTIVE, Need.GROWTH_ARM, 0, 4.5, 20, 4, 18, 20 * 6, false, 6, 48),

    // --- Quillgunner (military): the one that shoots back --------------------------------------------------------------
    QUILL_FLICK(BloomStrain.QUILLGUNNER, 1, Kind.ACTIVE, Need.GROWTH_ARM, 3, 12, 12, 2, 10, 60, true, 5, 12),
    BARREL_BURST(BloomStrain.QUILLGUNNER, 2, Kind.ACTIVE, Need.GROWTH_ARM, 3, 16, 20, 4, 30, 50, true, 7, 48),
    PINNING_SHOT(BloomStrain.QUILLGUNNER, 3, Kind.ACTIVE, Need.TORSO_GROWTH, 4, 18, 24, 2, 12, 20 * 8, false, 5, 24),

    // --- Blind (metro, sewers): hunts by ear ----------------------------------------------------------------------------
    LISTEN_RUSH(BloomStrain.BLIND, 1, Kind.REACTION, Need.HEAD, 0, 0, 20, 40, 0, 0, false, 0, 0),
    LOCKJAW(BloomStrain.BLIND, 2, Kind.ACTIVE, Need.HEAD, 0, 2.2, 8, 60, 16, 20 * 10, false, 6, 12),
    KNOCK(BloomStrain.BLIND, 3, Kind.ACTIVE, Need.HEAD, 0, 32, 20, 100, 10, 20 * 20, false, 4, 16);

    /** What starts a move. */
    public enum Kind { ACTIVE, REACTION, PASSIVE }

    /** The growth (or limb) a move comes from: lose it and the move goes. */
    public enum Need { NONE, LEGS, HEAD, TORSO_GROWTH, HEAD_GROWTH, ANY_GROWTH, GROWTH_ARM }

    /** The strain it belongs to, null for the shared kit. */
    public final BloomStrain strain;
    /** The first stage (1 Turned, 2 Rooted, 3 Fruiting) that has it. */
    public final int stage;
    public final Kind kind;
    public final Need need;
    public final double minRange, maxRange;
    public final int windup, active, recover, cooldown;
    public final boolean needsSight;
    public final int weight;
    public final int noise;

    BloomMove(BloomStrain strain, int stage, Kind kind, Need need, double minRange, double maxRange, int windup, int active,
              int recover, int cooldown, boolean needsSight, int weight, int noise) {
        this.strain = strain;
        this.stage = stage;
        this.kind = kind;
        this.need = need;
        this.minRange = minRange;
        this.maxRange = maxRange;
        this.windup = windup;
        this.active = active;
        this.recover = recover;
        this.cooldown = cooldown;
        this.needsSight = needsSight;
        this.weight = weight;
        this.noise = noise;
    }

    /** "cap_breath". */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public boolean shared() {
        return strain == null;
    }

    /** Whether a body of {@code strain} at {@code stage} has this move (growths aside). */
    public boolean of(BloomStrain strain, int stage) {
        return stage >= this.stage && (this.strain == null || this.strain == strain);
    }

    public static Optional<BloomMove> byId(String id) {
        for (BloomMove m : values()) if (m.id().equals(id)) return Optional.of(m);
        return Optional.empty();
    }
}
