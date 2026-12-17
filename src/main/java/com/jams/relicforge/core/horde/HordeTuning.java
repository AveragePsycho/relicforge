package com.jams.relicforge.core.horde;

/** Every number the crowd runs on, in one place (blocks and ticks). Tuned in the offline sim (tools/horde_sim). */
public final class HordeTuning {
    /** Walking speed range (blocks per tick); a share of the crowd are runners. */
    public double walkMin = 0.07, walkMax = 0.11, runSpeed = 0.17;   // (who runs by day: core.infected.BloomPace)
    /** Wanderers and resters move at this fraction of their speed. */
    public double wanderFactor = 0.35;
    /** How fast velocity turns toward the wanted one (0..1 per tick). */
    public double accel = 0.25;
    /** Crowd pressure: push per agent of density difference between neighbouring cells. */
    public double pressure = 0.03, pressureMax = 0.22;
    /** Body separation (personal space radius and push). */
    public double radius = 0.42, separation = 0.06;
    /** Within spaceRange of a player a hunter won't step onto open ground another body stands on (one body a block). */
    public double spaceRange = 10;
    /** Agents a 1x1 cell holds standing before they start to heap up, and pile height per agent past that. */
    public double cellCap = 1.2, pilePerAgent = 0.7;
    /** Pile growth/decay rate toward its target per tick, and the steepest step a pile keeps between cells. */
    public double pileRate = 0.15, pileDecay = 0.03, pileSlope = 1.5;
    /** Tallest heap on open ground (a body's height: a crowd spreads instead of doming), and how much higher one
     *  against a wall may stand, so the tallest wall a crowd crests is openPile + wallPile + 1 blocks. */
    public double openPile = 1.0, wallPile = 4.0;
    /** Gravity and climb speed (blocks per tick). */
    public double gravity = 0.08, climbSpeed = 0.2;
    /** Agents within this field distance (blocks) wake from rest. */
    public double wakeRange = 24;
    /** City (calm) senses: path blocks at which a body notices a player by day (sleepers) and at night (sight). */
    public double wakeDay = 6, wakeNight = 16;
    /** City: a hunt gives up this far (blocks) past the city's last cell, and noise wakes bodies within its radius. */
    public double pursuitReach = 150;
    /** Turning (radians a tick, about 10 degrees), and how far past the waking range a body still turns to listen. */
    public double turnRate = 0.17, curiousRange = 2.5;
    /**
     * City senses (N1-N9): sight range by day and night (times each player's stance and light), a check every senseEvery
     * ticks; suspicion filled per check by sight (base + close share) or hearing, drained when nothing's there; a hunt
     * a group hasn't seen its prey in for loseTicks goes to search the last place; alerted bodies travel at most
     * alertTravel ticks to a noise, then search searchMin..searchMax ticks round it.
     */
    public double sightDay = 24, sightNight = 12;
    public int senseEvery = 5;
    public double susSight = 0.12, susSightNear = 0.3, susHear = 0.2, susDrain = 0.08;
    public int loseTicks = 300, alertTravel = 600, searchMin = 400, searchMax = 800, lostSearch = 600;
    /** Bounded path search for how far a noise carries (nodes). */
    public int noiseNodes = 30000;
    // ---- tiers (HordeDirector)
    /** Flow tier: city counts become agents within this of a player, and fold back past foldRadius. */
    public double flowRadius = 112, foldRadius = 128;
    /**
     * Marching groups (L5): a call the near city can't fill brings groups from cells out to marchReach blocks; they
     * cross the far tier as counts (drawn by clients as far figures) and become agents marchRelease short of the flow
     * radius, a few every marchEvery ticks.
     */
    public double marchReach = 256, marchRelease = 8;
    public int marchEvery = 2, marchBatch = 3;
    /** Far figures within figureReach of a player become walking bodies on their spots; clients draw them to figureMin. */
    public double figureReach = 72, figureMin = 16;
    /** Far crowd sent to clients (L1): cells within this of a player. */
    public double farRadius = 256;
    /** New agents appear at least this far from every player (out of plain sight). */
    public double appearMinDist = 40;
    /** Entity tier: agents this close to a player become real entities, up to entityCap per player. */
    public double promoteRadius = 24;
    public int entityCap = 40;
    /** Swapping by sight (S1-S6): bodies within this of a player (or where they'll be) are scored for a Bloomed slot. */
    public double swapRadius = 64;
    /** Seconds the score takes off for a body in view, and for one in the same building as the player. */
    public double viewBonus = 4, buildingBonus = 3;
    /** Seconds a Bloomed already made keeps over an agent (so near-equal bodies don't trade places). */
    public double keepBonus = 4;
    /**
     * Always a Bloomed when awake and this many path blocks or seconds from a player, up to forceExtra past the cap
     * (a charging crowd at night runs ~3.4 blocks a second: seconds alone would force the whole front of it).
     */
    public double forcePath = 4, forceSecs = 1.2;
    public int forceExtra = 8;
    /**
     * Front keeping: hunting bodies within frontReach of a hunting Bloomed that is still gaining on its prey, and level
     * with it or ahead along the path (within frontMargin blocks), run at holdPace, so the Bloomed stay at the front.
     * A hunting Bloomed with buriedCount or more hunting bodies within buriedReach ahead of it by a block is buried in the
     * pack: it may go back even in view (the crowd covers it) and scores buriedPenalty seconds worse.
     */
    public double frontReach = 6, frontMargin = 1.5, holdPace = 0.6;
    public int buriedCount = 5;
    public double buriedReach = 5, buriedPenalty = 6;
    /** ...and only after buriedPassesNeeded swap passes in a row, buriedAge ticks old, buriedMinDist from the player,
     *  one per player every buriedEvery ticks. */
    public int buriedPassesNeeded = 4, buriedAge = 200, buriedEvery = 40;
    public double buriedMinDist = 12;
    /** Never handed back while a player can see it this close. */
    public double keepInView = 48;
    /** Ticks a body stays what it became; ticks a close promote in view waits for cover; promotes this close wait. */
    public int settleTicks = 40, coverWait = 10;
    /** A Bloomed is only handed back once this old; one in view at most once every seenReleaseEvery ticks per player. */
    public int releaseAge = 100, seenReleaseEvery = 20;
    /** Within this (blocks, straight line) of a player a body is always a full Bloomed, up to touchExtra past the forced ceiling. */
    public double touchRange = 6;
    public int touchExtra = 16;
    public double coverRange = 16;
    /** Player look-ahead: seconds, at most this many blocks. */
    public double leadSecs = 2.5, leadMax = 40;
    /** Line-of-sight checks a swap pass (one every 5 ticks), each kept 10 ticks. */
    public int sightBudget = 300;
    /** Flow agents allowed within flowRadius of one player, and server-wide. */
    public int localCap = 300, globalCap = 1000;
    /** Most agents one city cell lets out per materialize pass (every 20 ticks). */
    public int cellBatch = 24;
    /** Nav: chunks kept round each player; building and rebuilding stop for the tick once navBudgetMs is spent. */
    public int navRadiusChunks = 8;
    public double navBudgetMs = 0.8;
    /** Field: a fresh build starts every fieldEvery ticks and is worked on for fieldBudgetMs a tick; reach in tenths. */
    public int fieldEvery = 20, fieldMaxCost = 1300;
    public double fieldBudgetMs = 1.2;
    /** Head start (tenths of a block) a full-strength noise gets against a player; weaker noise less. */
    public int noiseLead = 300;

    // ---- fighting (W5, Combat)
    /** Agents fight in the sim (attacks, hits where they land, limbs, knockback); off: the old swap-on-strike. */
    public boolean simCombat = true;
    /** Bodies within attackScan of a player are looked at; a blow reaches reach blocks past the body's edge. */
    public double attackScan = 3.5, reach = 1.5;
    /** Wind-up ticks before a blow lands, recovery ticks after (from the seed, in range). */
    public int windup = 8, recoverMin = 14, recoverMax = 26;
    /** Bodies attacking one player at once, each from its wind-up to the end of its recovery (two more while held). */
    public int attackSlots = 4;
    /** One landed blow in grabOneIn is a grab, when 3+ bodies press round the player and it has both arms. */
    public int grabOneIn = 4;
    /** A limb comes off at a single blow of limbBlow of max health to it, or limbWear of max health taken there. */
    public double limbBlow = 0.35, limbWear = 0.5;
    /** Head blows hurt this much more; a body missing a leg crawls at this share of its pace. */
    public double headMul = 1.5, legLostPace = 0.4;

    /** Health of a flow-tier agent (one unit = one heart of damage, like vanilla). */
    public float health = 20;
}
