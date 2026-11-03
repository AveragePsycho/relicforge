package com.jams.relicforge.core.facsimile;

import java.util.List;
import java.util.Random;

/**
 * When a Facsimile freezes, and when it rushes: its quirks, as a state machine that can't get
 * stuck. Server side, ticked once a tick with what it can sense.
 * <ul>
 *   <li><b>unseen</b> holds perfectly still for as long as anyone is looking at it (that's the
 *       point of it: there is no cap), and rushes while no one is;</li>
 *   <li><b>stare</b> stops dead on first sight of its prey and stares for 3 to 6 seconds, then
 *       rushes; it won't stare again for 20 seconds;</li>
 *   <li><b>mirror</b> moves only while its prey moves (judged over the last stretch of ticks, not
 *       one, since a player's position reaches the server in fits and starts); it never holds
 *       for more than 5 seconds at a time: then it lurches at you anyway;</li>
 *   <li><b>stalker</b> follows at a distance and freezes when its prey looks at it, for no more
 *       than 4 seconds at a time (then it slinks off out of sight); sooner or later it commits,
 *       with a scream, and rushes.</li>
 * </ul>
 * Unseen's act only lasts while it's whole: once it has lost a quarter of its health it drops
 * the act for good ({@link #breakUnseen}) and fights like any other Facsimile, neither freezing
 * under your eyes nor rushing while unwatched.
 * Hurting it breaks any hold but unseen's, for a few seconds. No hold but unseen's lasts more
 * than 10 seconds whatever the reason. Each hold starting is an event (a tell: a creak or a sound)
 * so a freeze always reads as something it chose to do.
 */
public final class Hold {

    /** What it can sense this tick. */
    public record Sense(boolean hasTarget, double distance, boolean sight, boolean watched, boolean targetWatching,
                        boolean targetMoving, boolean hurt) {
        public static final Sense NOTHING = new Sense(false, Double.MAX_VALUE, false, false, false, false, false);
    }

    /** Something worth a sound. */
    public enum Event { NONE, FREEZE, STARE, RELEASE, LURCH, SCREAM, SLINK }

    /**
     * This tick's decision.
     *
     * @param slinking a stalker that has held too long and should slip off out of sight
     */
    public record Result(boolean hold, boolean rush, boolean slinking, Event event) {}

    public static final int STARE_MIN = 60, STARE_SPREAD = 60, STARE_RUSH = 80, STARE_COOLDOWN = 400;
    public static final int MIRROR_MAX = 100, MIRROR_LURCH = 40;
    public static final int STALK_HOLD_MAX = 80, STALK_SLINK = 60, STALK_COMMIT_RUSH = 60;
    public static final int HURT_BREAK = 60, ANY_HOLD_MAX = 200;
    /** Out of its sight this long, it forgets its prey: a stalker starts its stalking over. */
    public static final int FORGET = 2400;

    /** Below this share of its health, unseen drops its act. */
    public static final double UNSEEN_HEALTH = 0.75;

    private final boolean unseen, stare, mirror, stalker;
    private boolean unseenBroken;
    private final Random random;
    private int stareTicks, stareCooldown, rushTicks;
    private int mirrorHeld, mirrorBreak;
    private int stalkTicks, stalkLimit, stalkHeld, slink, lostTicks;
    private boolean committed;
    private int breakTicks, heldFor;
    private boolean wasHolding;

    public Hold(List<String> quirks, long seed) {
        unseen = quirks.contains("unseen");
        stare = quirks.contains("stare");
        mirror = quirks.contains("mirror");
        stalker = quirks.contains("stalker");
        random = new Random(seed);
    }

    public boolean committed() {
        return committed;
    }

    public void setCommitted(boolean c) {
        committed = c;
    }

    /** Whether it has the unseen quirk and still keeps up the act. */
    public boolean unseenActive() {
        return unseen && !unseenBroken;
    }

    public boolean unseenBroken() {
        return unseenBroken;
    }

    /** Drops unseen's act for good (wounded past {@link #UNSEEN_HEALTH}); true if it was still up. */
    public boolean breakUnseen() {
        boolean was = unseenActive();
        unseenBroken = true;
        return was;
    }

    /** For loading: whether the act was already dropped. */
    public void setUnseenBroken(boolean b) {
        unseenBroken = b;
    }

    /** Whether unseen should drop its act at this much of its health (current over max). */
    public static boolean woundedPastUnseen(double health, double max) {
        return max > 0 && health < max * UNSEEN_HEALTH;
    }

    public Result tick(Sense s) {
        Event event = Event.NONE;
        if (breakTicks > 0) breakTicks--;
        if (stareCooldown > 0) stareCooldown--;
        if (rushTicks > 0) rushTicks--;
        if (mirrorBreak > 0) mirrorBreak--;
        if (slink > 0) slink--;
        boolean unseenHold = unseenActive() && s.watched();
        if (s.hurt() && !unseenHold && breakTicks == 0) {
            // Hurt: whatever it was waiting for, it isn't any more.
            breakTicks = HURT_BREAK;
            if (stareTicks > 0) {
                stareTicks = 0;
                rushTicks = STARE_RUSH;
                stareCooldown = STARE_COOLDOWN;
            }
        }

        // stare
        boolean stareHold = false;
        if (stare) {
            if (stareTicks > 0) {
                stareTicks--;
                stareHold = true;
                if (stareTicks == 0) {
                    rushTicks = STARE_RUSH;
                    stareCooldown = STARE_COOLDOWN;
                }
            } else if (s.hasTarget() && s.sight() && s.distance() < 24 && stareCooldown == 0 && rushTicks == 0 && breakTicks == 0) {
                stareTicks = STARE_MIN + random.nextInt(STARE_SPREAD);
                stareHold = true;
                event = Event.STARE;
            }
        }

        // mirror
        boolean mirrorHold = false;
        if (mirror && s.hasTarget() && s.distance() > 3 && s.distance() < 32 && !s.targetMoving() && mirrorBreak == 0) {
            if (++mirrorHeld > MIRROR_MAX) {
                mirrorHeld = 0;
                mirrorBreak = MIRROR_LURCH;
                rushTicks = Math.max(rushTicks, MIRROR_LURCH);
                event = Event.LURCH;
            } else {
                mirrorHold = true;
            }
        } else {
            mirrorHeld = 0;
        }

        // stalker
        boolean stalkHold = false;
        if (s.hasTarget()) lostTicks = 0;
        if (stalker && s.hasTarget() && !committed) {
            if (++stalkTicks == 1) stalkLimit = 600 + random.nextInt(400);
            if (s.distance() < 6 || stalkTicks > stalkLimit || s.hurt()) {
                committed = true;
                rushTicks = STALK_COMMIT_RUSH;
                event = Event.SCREAM;
            } else if (s.targetWatching() && s.distance() > 6 && slink == 0) {
                if (++stalkHeld > STALK_HOLD_MAX) {
                    stalkHeld = 0;
                    slink = STALK_SLINK;
                    event = Event.SLINK;
                } else {
                    stalkHold = true;
                }
            } else if (!s.targetWatching()) {
                stalkHeld = Math.max(0, stalkHeld - 2);
            }
        }
        if (!s.hasTarget()) {
            stalkHeld = 0;
            // Lost them for long enough: the next hunt starts with stalking again. (2026-11-03: it remembers for two
            // minutes, not thirty seconds, and its stalking so far with it: found again, it commits that much sooner.)
            if (++lostTicks > FORGET) {
                committed = false;
                stalkTicks = 0;
            }
        }

        boolean other = breakTicks == 0 && (stareHold || mirrorHold || stalkHold);
        if (other && !unseenHold) {
            if (++heldFor > ANY_HOLD_MAX) {
                // Never stuck: whatever is keeping it, it moves now.
                breakTicks = HURT_BREAK;
                heldFor = 0;
                stareTicks = 0;
                other = false;
                event = Event.RELEASE;
            }
        } else {
            heldFor = 0;
        }
        boolean hold = unseenHold || other;
        boolean rush = !hold && s.hasTarget() && (rushTicks > 0 || unseenActive());
        if (hold && !wasHolding && event == Event.NONE) event = Event.FREEZE;
        if (!hold && wasHolding && event == Event.NONE) event = Event.RELEASE;
        wasHolding = hold;
        return new Result(hold, rush, slink > 0, event);
    }
}
