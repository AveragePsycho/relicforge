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
    /**
     * R7 B1, no merging: after the move, bodies on one layer (heights within layerGap) closer than 2 x bodyR are put
     * apart, each half the overlap (a held body, stillUntil, a quarter), hardPasses times, never off their nav links.
     * The soft push above stays as the comfort zone outside that. bodyR 0 turns the pass off.
     */
    public double bodyR = 0.28, layerGap = 0.6, heldShare = 0.25;
    public int hardPasses = 3;
    /**
     * Steering: a body doesn't close on one in touch (within 2 x bodyR + touchMargin, its layer) faster than that one
     * walks away. In a doorway or a one-wide alley (shut both sides) bodies squeeze to 2 x squeeze apart.
     */
    public double touchMargin = 0.08, squeeze = 0.15;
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
    /**
     * Far figures in a player's view (within the cos viewDot cone of where they look) step out as bodies from this
     * far (lead ruling 2026-12-20: full bodies are drawn to 64, so statues inside that range showed); behind the player
     * only under figureMin, out of sight. ServerConfig horde.figureView.
     */
    public double figureView = 48, viewDot = 0.34;
    /** A body that stepped out for a player's view doesn't fold back until this long after it left every view. */
    public int viewKeepTicks = 200;
    /** Most bodies hunting at once per player present (all a player's crowd could hunt at the old walking cap 300). */
    public int huntCap = 300;
    /**
     * R1: when a player's crowd is full and none of it stands past figureReach + 16 to fold back, figures walked up to
     * still step out, up to this many past localCap (the server sends that many more).
     */
    public int figureExtra = 24;
    /** Ticks a figure whose spot has no stand keeps its place (retried) before its cell lets a body out elsewhere. */
    public int figureNoStandWait = 100;
    /** Far crowd sent to clients (L1): cells within this of a player. */
    public double farRadius = 256;
    /** New agents appear at least this far from every player (out of plain sight). */
    public double appearMinDist = 40;
    /**
     * Entity tier (horde rework W4). Hit proxies: per player the nearest proxyCap bodies within proxyRadius get an
     * invisible hitbox entity; one keeps it until past proxyKeep of every player or ranked past proxyKeepRank; at most
     * proxyGlobalCap server-wide, and at most proxyNewPerTick new entities made a tick (the rest reuse the pool).
     */
    public double proxyRadius = 24, proxyKeep = 28;
    public int proxyCap = 48, proxyKeepRank = 64, proxyGlobalCap = 192, proxyNewPerTick = 4;
    /**
     * Elites: awake Bulwark, Quillgunner and Ward bodies at stage 2+ within eliteRadius of a player become full
     * Bloomed (their signature moves), at most eliteCap a player and eliteGlobalCap server-wide; one goes back after
     * eliteGiveUp ticks with no target, or once past eliteFar of every player. Until bodies and entities draw from the
     * same bake (W7), the change happens out of every player's sight or eliteUnseen blocks or more from them.
     */
    public double eliteRadius = 32, eliteFar = 64, eliteUnseen = 20;
    public int eliteCap = 6, eliteGlobalCap = 16, eliteGiveUp = 200;
    /** Hunting bodies held back (Horde.hold) run at this share of their pace. */
    public double holdPace = 0.6;
    /** Flow agents allowed within flowRadius of one player, and server-wide. */
    public int localCap = 450, globalCap = 1000;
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
    /** Agents fight in the sim (attacks, hits where they land, limbs, knockback); off: bodies don't attack (strikes still land). */
    public boolean simCombat = true;
    /** Bodies within attackScan of a player are looked at; a blow reaches reach blocks past the body's edge. */
    public double attackScan = 3.5, reach = 1.5;
    /** Wind-up ticks before a blow lands, recovery ticks after (from the seed, in range). */
    public int windup = 8, recoverMin = 14, recoverMax = 26;
    /** Bodies attacking one player at once, each from its wind-up to the end of its recovery (two more while held). */
    public int attackSlots = 4;
    /** One landed blow in grabOneIn is a grab, when 3+ bodies press round the player and it has both arms. */
    public int grabOneIn = 4;
    /**
     * Limbs as the entity gore rules have them (R5; core/gore LimbRules, Jams Q4 B): a limb's health is a share of max
     * health (limbArm, limbLeg); spending it Breaks the limb, and the next blow there takes it off; a single blow of
     * oneBlow times the limb's health takes a whole limb at once. A killing blow with overkill of max health left over
     * takes the limb it hit, and a cutting kill to the head the head.
     */
    public double limbArm = 0.15, limbLeg = 0.20, oneBlow = 2.5, overkill = 0.5;
    /** Head blows hurt this much more; a body missing a leg crawls at this share of its pace. */
    public double headMul = 1.5, legLostPace = 0.4;
    /** A Broken leg limps (crowd wounds): its pace. A killing cut on the trunk of bisectShare of max health takes the body in two, bisectChance of the time (as ServerConfig gore.bisect*). */
    public double legBrokenPace = 0.7, bisectShare = 0.4, bisectChance = 0.5;

    /** Health of a flow-tier agent (one unit = one heart of damage, like vanilla). */
    public float health = 20;
}
