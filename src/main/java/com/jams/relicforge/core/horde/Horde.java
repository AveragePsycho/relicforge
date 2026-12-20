package com.jams.relicforge.core.horde;

import java.util.Arrays;
import java.util.Random;

/**
 * The flow tier (brief B): crowd agents as plain data, moved as a liquid. Each tick every agent
 * <ol>
 *   <li>walks down the {@link FlowField} (or wanders / rests with none),</li>
 *   <li>is pushed from crowded cells toward emptier ones (pressure: the "liquid" that fills streets, pours through
 *   doors and backs up at choke points),</li>
 *   <li>keeps a little personal space from bodies next to it,</li>
 *   <li>moves only along nav links, sliding along walls, and</li>
 *   <li>stands on its cell's pile: cells packed past {@link HordeTuning#cellCap} heap up, and a pile tall enough
 *   opens a climb link so the crowd crests a wall the way water rises.</li>
 * </ol>
 * No agent ever runs a path search. Agents are kept in parallel arrays (swap-remove) and named by stable ids.
 */
public final class Horde {
    /**
     * WANDER/REST: not hunting; CHASE: hunting down the field; LEASH: past the city's pursuit reach, gave up the chase;
     * ALERT: heard something, going to see (then searching round it), not hunting anyone yet (N1).
     */
    public static final byte WANDER = 0, CHASE = 1, REST = 2, LEASH = 3, ALERT = 4;

    public final NavWorld nav;
    public final FlowField field;
    public final HordeTuning tune;
    final AgentHash hash = new AgentHash();

    // Agent arrays (index i < size).
    int size;
    float[] x = new float[256], y = new float[256], z = new float[256];
    float[] vx = new float[256], vz = new float[256], vy = new float[256];
    float[] hp = new float[256], speed = new float[256], heading = new float[256];
    int[] node = new int[256], nodeVer = new int[256], id = new int[256];
    long[] seed = new long[256];
    byte[] state = new byte[256];
    // Idle life (IdleLife): the activity now, its stage, a wander goal and the window it was picked in, a sound being
    // listened to (until tick, where), and the facing drawn (turned at a capped rate, apart from the walk heading).
    byte[] act = new byte[256], stage = new byte[256];
    float[] goalX = new float[256], goalZ = new float[256], curX = new float[256], curZ = new float[256], face = new float[256];
    long[] goalWin = new long[256];
    int[] curT = new int[256];
    /** When a body starts turning to what it heard (a stir): staggered by id, so a crowd doesn't turn on one tick. */
    int[] curFrom = new int[256];
    // Senses (N1-N5): suspicion 0..1; where an alert leads, until when, when its search began (0 travelling); last saw prey.
    float[] sus = new float[256], alertX = new float[256], alertZ = new float[256];
    int[] alertUntil = new int[256], alertStart = new int[256], searchFrom = new int[256], seenT = new int[256];
    /** Hunting bodies held back (until this tick) behind a full Bloomed, so the Bloomed keep the front of the pack. */
    int[] holdUntil = new int[256];
    // Fighting (W5, Combat): kind numbers (max health in real hearts x2, armour, blow, knockback resistance), lost parts
    // (AgentEvents.LOST_*), attack state/until/prey, the last player to hurt it (-1 none), wear per limb (arm L, arm R,
    // leg L, leg R: percent of max health taken there), standing still until (a wind-up, a hold, a knock), the combat
    // pass's mark, and the cached clear line to prey (tick, prey, answer).
    float[] maxHp = new float[256], attack = new float[256], kbRes = new float[256];
    byte[] armor = new byte[256], lost = new byte[256], atkState = new byte[256], atkPrey = new byte[256], killer = new byte[256];
    byte[] wear = new byte[256 * 4];
    /** Kept blows (crowd wounds, WoundRecord): {@link WoundRecord#KEEP} HIT args an agent, and how many. */
    int[] hits = new int[256 * WoundRecord.KEEP];
    byte[] nHits = new byte[256];
    int[] atkUntil = new int[256], stillUntil = new int[256], cTick = new int[256], lineT = new int[256];
    byte[] linePrey = new byte[256];
    boolean[] lineOk = new boolean[256];
    // Entity tier (W4): has a hit proxy (reached through its entity: the sim's own rays and areas pass it by), a
    // speed multiplier read off that proxy's effects (slows, roots), and stunned until (no moving, no attacking).
    boolean[] proxied = new boolean[256];
    float[] slow = new float[256];
    int[] stunUntil = new int[256];
    /** The game clock the idle activities are read on (the full Bloomed read the same one); the crowd's tick if unset. */
    private long time = -1;
    /** Milling groups: per region, the sum of members' x, z and their count (from the last tick). */
    private final java.util.HashMap<Long, double[]> mills = new java.util.HashMap<>(), millsNext = new java.util.HashMap<>();
    private final LongIntMap byId = new LongIntMap(512);
    private int nextId = 1;
    int tick;
    /** The fighting (W5): attacks on players, hits taken, events for viewers. */
    final Combat combat = new Combat(this);
    private boolean resting;
    /** Indices shifted (add/remove) since the hash was built. */
    private boolean hashStale = true;

    // Nodes whose count was set this tick, and nodes with a pile (to update/decay).
    private int[] touched = new int[256];
    private int touchedN;
    int[] piled = new int[256];
    int piledN;
    /** R7 B1 part 2: heaps against walls as bodies with roles (brace, climb, crest, drop). */
    final HordeHeaps heaps = new HordeHeaps(this);
    /** Heap roles on (tests compare with the old height-only piles). */
    public boolean heapRoles = true;
    private final LongIntMap piledSet = new LongIntMap(256);

    /** Blocked pushes into walls this tick, by block position (x,y,z packed) -> agent count. */
    private final LongIntMap pushes = new LongIntMap(64);
    private long[] pushKeys = new long[64];
    private int pushN;

    /** Deaths since the last drain: x, y, z, seed per entry. */
    private float[] deadPos = new float[48];
    private long[] deadSeed = new long[16];
    private int deadN;

    public Combat combat() { return combat; }

    public Horde(NavWorld nav, FlowField field, HordeTuning tune) {
        this.nav = nav;
        this.field = field;
        this.tune = tune;
    }

    public int size() { return size; }

    /** Day rest (brief question 9 A): agents out of wake range stand still in place. */
    public void setResting(boolean r) { resting = r; }

    /** Night: every agent chasing runs (by day only the sprinters do). */
    private boolean night;

    public void setNight(boolean n) { night = n; }

    /**
     * City senses (core rules "Senses"): a calm crowd hunts only once it has noticed someone. A body notices a player
     * within {@link HordeTuning#wakeDay} (by day, sleepers) or {@link HordeTuning#wakeNight} (at night, sight) blocks
     * of path, or a noise that reaches it ({@link #wake}); once hunting it keeps on while the field reaches it. The
     * rest stand (by day) or wander the streets (by night). The test yard runs un-calm: every body hunts at night.
     */
    private boolean calm;

    public void setCalm(boolean c) { calm = c; }

    public boolean calm() { return calm; }

    /**
     * The most bodies hunting at once (the director sets it: HordeTuning.huntCap per player). Before the walking cap
     * went from 300 to 450 a player could have at most 300 hunting (all of their crowd); a crowd grown for what
     * players see must not hunt harder, so past this a body that would start hunting stays as it was.
     */
    private int huntCap = Integer.MAX_VALUE, hunting;

    public void setHuntCap(int cap) { huntCap = cap; }

    public int hunting() { return hunting; }

    /** Whether one more body may start hunting now (and counts it). */
    private boolean huntRoom() {
        if (hunting >= huntCap) return false;
        hunting++;
        return true;
    }

    /** Wakes every body within {@code r} of a spot (a noise it heard, a call): they hunt. Returns how many woke. */
    public int wake(double px, double py, double pz, double r) {
        int n = 0;
        double r2 = r * r;
        for (int i = 0; i < size; i++) {
            if (state[i] == CHASE || state[i] == LEASH) continue;
            double dx = x[i] - px, dz = z[i] - pz;
            if (dx * dx + dz * dz <= r2 && Math.abs(y[i] - py) <= r && huntRoom()) { state[i] = CHASE; n++; }
        }
        return n;
    }

    /**
     * A sound too far off to wake them (I5 A): bodies within {@code r} that aren't hunting turn toward it for a few
     * seconds, and the restless ones take some steps its way, then lose interest.
     */
    public void stir(double px, double pz, double r) {
        double r2 = r * r;
        for (int i = 0; i < size; i++) {
            if (state[i] == CHASE || state[i] == LEASH) continue;
            double dx = x[i] - px, dz = z[i] - pz;
            if (dx * dx + dz * dz > r2) continue;
            curFrom[i] = tick + react(i);
            curT[i] = curFrom[i] + 80 + (int) (hash01(seed[i] * 5 + tick) * 120);
            curX[i] = (float) px;
            curZ[i] = (float) pz;
        }
    }

    // ---------------------------------------------------------------- senses (N1-N5, N9)

    // Players as the calm crowd senses them: where, sight range multiplier (stance, light), how far their steps carry.
    double[] spx = new double[0], spy = new double[0], spz = new double[0];
    private float[] sSight = new float[0], sHear = new float[0];
    int sN;
    /** Per 24-block region: tick prey was last seen there by a hunter, and where (x, z): a group's shared knowledge. */
    private final java.util.HashMap<Long, double[]> sightings = new java.util.HashMap<>();

    /** The players the calm crowd senses this tick: xyz triples, sight multipliers, step-noise radii. */
    public void setSenses(int n, double[] xyz, float[] sight, float[] hear) {
        if (spx.length < n) { spx = new double[n]; spy = new double[n]; spz = new double[n]; sSight = new float[n]; sHear = new float[n]; }
        for (int p = 0; p < n; p++) {
            spx[p] = xyz[p * 3]; spy[p] = xyz[p * 3 + 1]; spz[p] = xyz[p * 3 + 2];
            sSight[p] = sight[p]; sHear[p] = hear[p];
        }
        sN = n;
    }

    /** Sends a body to see what made a noise at (px, pz): it walks there, searches, then settles (N1). */
    public void setAlert(int agentId, double px, double pz) {
        int i = byId.get(agentId);
        if (i >= 0) alert(i, px, pz, tune.alertTravel);
    }

    private void alert(int i, double px, double pz, int travel) {
        if (state[i] == CHASE || state[i] == LEASH) return;
        state[i] = ALERT;
        alertX[i] = (float) px;
        alertZ[i] = (float) pz;
        alertStart[i] = tick;
        searchFrom[i] = 0;
        int search = tune.searchMin + (int) (hash01(seed[i] * 11 + tick) * (tune.searchMax - tune.searchMin));
        alertUntil[i] = tick + travel + search;
    }

    /** A body's reaction delay, 0-11 ticks by id: crowd reactions to one event spread over about half a second. */
    private int react(int i) {
        return (int) ((id[i] * 0x9E3779B1L >>> 7) % 12);
    }

    /** Where an alerted body is headed (x, z), or null when it isn't alerted. */
    public float[] alertPoint(int i) {
        return state[i] == ALERT ? new float[]{alertX[i], alertZ[i]} : null;
    }

    /** Suspicion 0..1 (how near it is to noticing someone). */
    public float suspicion(int i) { return sus[i]; }

    /**
     * A noise (N3): bodies it reaches along walkable paths within {@code r} (the noise's radius times its strength:
     * walls muffle, as the way round is longer) go to see. Returns how many it sent.
     */
    public int hear(double px, double py, double pz, double r) {
        if (r <= 0 || size == 0) return 0;
        LongIntMap reach = carry(px, py, pz, r);
        int n = 0;
        double r2 = r * r;
        for (int i = 0; i < size; i++) {
            if (state[i] == CHASE || state[i] == LEASH) continue;
            double dx = x[i] - px, dz = z[i] - pz;
            if (dx * dx + dz * dz > r2 || node[i] < 0) continue;
            int d = reach.get(node[i]);
            if (d < 0 || d > r * 10) continue;
            alert(i, px, pz, tune.alertTravel);
            n++;
        }
        return n;
    }

    // The last noise's reach, kept a second for noises close behind it (a burst of shots).
    private LongIntMap lastReach;
    private double lastRx, lastRz, lastRr;
    private int lastRtick = -100;

    /** Path distance (tenths) from a noise to every node within r of it, bounded by tune.noiseNodes. */
    private LongIntMap carry(double px, double py, double pz, double r) {
        if (lastReach != null && tick - lastRtick < 20 && r <= lastRr && Math.hypot(px - lastRx, pz - lastRz) < 4) return lastReach;
        LongIntMap dist = new LongIntMap(1024);
        int start = nav.nodeAt((int) Math.floor(px), py, (int) Math.floor(pz));
        if (start < 0) start = nav.nodeAt((int) Math.floor(px), py + 2, (int) Math.floor(pz));
        if (start >= 0) {
            java.util.PriorityQueue<long[]> q = new java.util.PriorityQueue<>((a, b) -> Long.compare(a[0], b[0]));
            dist.put(start, 0);
            q.add(new long[]{0, start});
            int limit = (int) (r * 10), visited = 0;
            while (!q.isEmpty() && visited < tune.noiseNodes) {
                long[] e = q.poll();
                int h = (int) e[1], d = (int) e[0];
                if (dist.get(h) < d) continue;
                visited++;
                NavChunk c = nav.slots[h >>> NavWorld.IDX_BITS];
                if (c == null) continue;
                int n = h & NavWorld.IDX_MASK;
                for (int k = 0; k < 8; k++) {
                    int m = c.linkNode[n * 8 + k];
                    if (m < 0) continue;
                    int nd = d + FlowField.cost(c.linkDy[n * 8 + k], k);
                    if (nd > limit) continue;
                    int old = dist.get(m);
                    if (old >= 0 && old <= nd) continue;
                    dist.put(m, nd);
                    q.add(new long[]{nd, m});
                }
            }
        }
        lastReach = dist; lastRx = px; lastRz = pz; lastRr = r; lastRtick = tick;
        return dist;
    }

    private static long region(double x, double z) {
        return (long) Math.floorDiv((int) Math.floor(x), 24) << 32 | (Math.floorDiv((int) Math.floor(z), 24) & 0xFFFFFFFFL);
    }

    /** Line of sight from a body's eyes to a point, by the terrain's opaque blocks (half-block steps). */
    private boolean clearSight(double ax, double ay, double az, double bx, double by, double bz) {
        HordeTerrain t = nav.terrainView();
        double dx = bx - ax, dy = by - ay, dz = bz - az, l = Math.sqrt(dx * dx + dy * dy + dz * dz);
        int steps = (int) (l * 2);
        for (int k = 1; k < steps; k++) {
            double f = k / (double) steps;
            if (t.opaque((int) Math.floor(ax + dx * f), (int) Math.floor(ay + dy * f), (int) Math.floor(az + dz * f))) return false;
        }
        return true;
    }

    /**
     * One body's senses, every few ticks (N2, N9): sight in front (a cone, a clear line, its range by day or night times
     * the player's stance and light), steps heard close by. What it senses fills its suspicion over a second or two,
     * while it stops and turns to look; full, a sight starts a hunt and a sound sends it to see. By day a sleeper only
     * hears, at half range and half as fast. A hunter keeps the group's sighting fresh, or loses its prey (N5).
     */
    private void sense(int i) {
        if (sN == 0 || (id[i] + tick) % tune.senseEvery != 0) return;
        boolean hunting = state[i] == CHASE, sleeper = !night && (state[i] == REST || state[i] == WANDER);
        double fx = Math.cos(face[i]), fz = Math.sin(face[i]);
        double gain = 0, sx = 0, sz = 0;
        boolean saw = false;
        for (int p = 0; p < sN; p++) {
            double dx = spx[p] - x[i], dy = spy[p] - y[i], dz = spz[p] - z[i];
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d > 48 || Math.abs(dy) > 24) continue;
            double range = sleeper ? 0 : (night ? tune.sightNight : tune.sightDay) * sSight[p] * (hunting ? 1.5 : 1);
            if (d <= range) {
                boolean inCone = d < 2.5 || (dx * fx + dz * fz) / Math.max(d, 1e-3) >= 0.5 || hunting && d < 6;
                if (inCone && clearSight(x[i], y[i] + 1.6, z[i], spx[p], spy[p] + 1.5, spz[p])) {
                    double g = tune.susSight + tune.susSightNear * (1 - d / range);
                    if (state[i] == ALERT) g *= 1.5;
                    if (g > gain || !saw) { gain = Math.max(gain, g); sx = spx[p]; sz = spz[p]; }
                    saw = true;
                    continue;
                }
            }
            double hearR = sHear[p] * (sleeper ? 0.5 : 1);
            if (!saw && d <= hearR) {
                double g = tune.susHear * (sleeper ? 0.5 : 1);
                if (g > gain) { gain = g; sx = spx[p]; sz = spz[p]; }
            }
        }
        if (hunting) {
            if (saw) {
                seenT[i] = tick;
                sightings.put(region(x[i], z[i]), new double[]{tick, sx, sz});
            }
            return;
        }
        if (gain <= 0) {
            sus[i] = (float) Math.max(0, sus[i] - tune.susDrain);
            return;
        }
        sus[i] = (float) Math.min(1, sus[i] + gain);
        // The warning beat: it stops and turns to what it sensed.
        curT[i] = tick + tune.senseEvery * 3;
        curFrom[i] = tick;   // sense runs on (id + tick) % senseEvery already
        curX[i] = (float) sx;
        curZ[i] = (float) sz;
        if (sus[i] < 1) return;
        if (saw && huntRoom()) {
            state[i] = CHASE;
            seenT[i] = tick;
            sightings.put(region(x[i], z[i]), new double[]{tick, sx, sz});
        } else {
            alert(i, sx, sz, tune.alertTravel);
        }
        sus[i] = 0;
    }

    /** A hunter whose group has gone loseTicks without seeing prey goes to search where it was last seen (N5). */
    private boolean lost(int i) {
        if (tick - seenT[i] <= tune.loseTicks) return false;
        long rk = region(x[i], z[i]);
        int rx = (int) (rk >> 32), rz = (int) rk;
        double[] best = null;
        for (int a = -1; a <= 1; a++)
            for (int b = -1; b <= 1; b++) {
                double[] s = sightings.get((long) (rx + a) << 32 | ((rz + b) & 0xFFFFFFFFL));
                if (s != null && (best == null || s[0] > best[0])) best = s;
            }
        if (best != null && tick - best[0] <= tune.loseTicks) {
            seenT[i] = (int) best[0];
            return false;
        }
        state[i] = WANDER;
        double lx = best != null ? best[1] : x[i], lz = best != null ? best[2] : z[i];
        alert(i, lx, lz, tune.alertTravel / 2);
        alertUntil[i] = tick + tune.alertTravel / 2 + tune.lostSearch;
        return true;
    }

    /** An alerted body: to the noise along the links that bring it nearest, then a search round it, then it settles. */
    private void alertSteer(int i, NavChunk c, int n) {
        idleV[0] = idleV[1] = 0;
        idleV[2] = Double.NaN;
        if (tick >= alertUntil[i]) {
            state[i] = resting ? REST : WANDER;
            sus[i] = 0;
            return;
        }
        // A beat before it goes (staggered by id): a noise alerts a whole street on one tick, and it set off together.
        if (tick - alertStart[i] < react(i)) return;
        double dx = alertX[i] - x[i], dz = alertZ[i] - z[i], d = Math.sqrt(dx * dx + dz * dz);
        if (searchFrom[i] == 0 && (d < 3 || tick - alertStart[i] > tune.alertTravel)) searchFrom[i] = tick;
        double sp = speed[i];
        if (searchFrom[i] == 0) {
            // Greedy along the links: whichever open neighbour is nearest the noise.
            double best = d, bx = 0, bz = 0;
            for (int k = 0; k < 8; k++) {
                int m = c.linkNode[n * 8 + k];
                if (m < 0 || c.linkDy[n * 8 + k] >= 2) continue;
                double mx = nav.x(m) + 0.5 - alertX[i], mz = nav.z(m) + 0.5 - alertZ[i], md = Math.sqrt(mx * mx + mz * mz);
                if (md < best - 0.1) { best = md; bx = UX[k]; bz = UZ[k]; }
            }
            if (bx == 0 && bz == 0) { bx = dx / Math.max(d, 1e-3); bz = dz / Math.max(d, 1e-3); }
            idleV[0] = bx * sp;
            idleV[1] = bz * sp;
        } else {
            // Searching: poking about within a few blocks of the spot, a new way every few seconds.
            long w = (tick - searchFrom[i]) / 60;
            double a = hash01(seed[i] * 17 + w) * Math.PI * 2, rr = 2 + hash01(seed[i] * 5 + w) * 5;
            double gx = alertX[i] + Math.cos(a) * rr - x[i], gz = alertZ[i] + Math.sin(a) * rr - z[i], gd = Math.sqrt(gx * gx + gz * gz);
            if (gd > 1) { idleV[0] = gx / gd * sp * 0.6; idleV[1] = gz / gd * sp * 0.6; }
            else idleV[2] = a;
        }
        heading[i] = (float) Math.atan2(idleV[1], idleV[0]);
    }

    /** Sets one body's state by id (CHASE for a called body, LEASH for one past pursuit, WANDER to let it go). */
    public void setState(int agentId, byte st) {
        int i = byId.get(agentId);
        if (i >= 0) state[i] = st;
    }

    // ---------------------------------------------------------------- agents in and out

    /** Adds an agent standing on node h; returns its id (or -1 if h is gone). */
    public int add(int h, long s) {
        if (h < 0 || nav.chunkOf(h) == null) return -1;
        return add(nav.x(h) + 0.5f, nav.footY(h), nav.z(h) + 0.5f, s, tune.health);
    }

    /** Adds an agent at a position (a demoted entity, a loaded save); -1 when no nav there. */
    public int add(float px, float py, float pz, long s, float health) {
        int h = nav.nodeAt((int) Math.floor(px), py, (int) Math.floor(pz));
        if (h < 0) return -1;
        if (size == x.length) grow();
        int i = size++;
        heaps.reset(i);
        x[i] = px; y[i] = Math.max(py, nav.footY(h)); z[i] = pz;
        vx[i] = vz[i] = vy[i] = 0;
        hp[i] = health;
        seed[i] = s;
        Random r = new Random(s);
        // Sprinters by day are the Bloom's own (core.infected.BloomPace: the same first draw); the rest walk, and at
        // night everyone runs (see night).
        speed[i] = (float) (r.nextDouble() < com.jams.relicforge.core.infected.BloomPace.DAY_SPRINTERS ? tune.runSpeed
                : tune.walkMin + (tune.walkMax - tune.walkMin) * r.nextDouble());
        heading[i] = (float) (r.nextDouble() * Math.PI * 2);
        face[i] = heading[i];
        stage[i] = (byte) com.jams.relicforge.core.infected.BloomKind.of(s).stage();
        act[i] = IdleLife.STAND;
        goalWin[i] = Long.MIN_VALUE;
        curT[i] = 0;
        curFrom[i] = 0;
        sus[i] = 0;
        alertUntil[i] = alertStart[i] = searchFrom[i] = 0;
        seenT[i] = tick;
        holdUntil[i] = 0;
        proxied[i] = false;
        slow[i] = 1f;
        stunUntil[i] = 0;
        stats(i, s);
        node[i] = h;
        nodeVer[i] = nav.chunkOf(h).version;
        state[i] = WANDER;
        id[i] = nextId++;
        byId.put(id[i], i);
        hashStale = true;
        return id[i];
    }

    /**
     * The kind's own numbers (core.infected.BloomStats, the same the Bloomed entity takes), and a fresh body: no wounds,
     * ready to attack. Health stays in {@link HordeTuning#health} units as a share (so promote/demote/fold carry it);
     * damage is scaled by the kind's real max health.
     */
    private void stats(int i, long s) {
        com.jams.relicforge.core.infected.BloomStats st = com.jams.relicforge.core.infected.BloomStats.of(com.jams.relicforge.core.infected.BloomKind.of(s));
        maxHp[i] = (float) st.health();
        attack[i] = (float) st.attack();
        kbRes[i] = (float) st.knockbackResistance();
        armor[i] = (byte) Math.min(30, Math.round(st.armor()));
        lost[i] = 0;
        atkState[i] = Combat.READY;
        atkPrey[i] = 0;
        killer[i] = -1;
        wear[i * 4] = wear[i * 4 + 1] = wear[i * 4 + 2] = wear[i * 4 + 3] = 0;
        nHits[i] = 0;
        atkUntil[i] = stillUntil[i] = cTick[i] = lineT[i] = 0;
        linePrey[i] = -1;
        lineOk[i] = false;
    }

    /** Removes an agent by id (promoted, folded back into the city count); false if unknown. */
    public boolean remove(int agentId) {
        int i = byId.get(agentId);
        if (i < 0) return false;
        removeAt(i);
        return true;
    }

    private void removeAt(int i) {
        hashStale = true;
        byId.remove(id[i]);
        int last = --size;
        if (i != last) {
            x[i] = x[last]; y[i] = y[last]; z[i] = z[last];
            vx[i] = vx[last]; vz[i] = vz[last]; vy[i] = vy[last];
            hp[i] = hp[last]; speed[i] = speed[last]; heading[i] = heading[last];
            node[i] = node[last]; nodeVer[i] = nodeVer[last]; id[i] = id[last]; seed[i] = seed[last];
            state[i] = state[last];
            act[i] = act[last]; stage[i] = stage[last]; goalX[i] = goalX[last]; goalZ[i] = goalZ[last];
            curX[i] = curX[last]; curZ[i] = curZ[last]; face[i] = face[last]; goalWin[i] = goalWin[last]; curT[i] = curT[last]; curFrom[i] = curFrom[last];
            sus[i] = sus[last]; alertX[i] = alertX[last]; alertZ[i] = alertZ[last]; alertUntil[i] = alertUntil[last];
            alertStart[i] = alertStart[last]; searchFrom[i] = searchFrom[last]; seenT[i] = seenT[last];
            holdUntil[i] = holdUntil[last];
            maxHp[i] = maxHp[last]; attack[i] = attack[last]; kbRes[i] = kbRes[last]; armor[i] = armor[last];
            lost[i] = lost[last]; atkState[i] = atkState[last]; atkPrey[i] = atkPrey[last]; killer[i] = killer[last];
            System.arraycopy(wear, last * 4, wear, i * 4, 4);
            System.arraycopy(hits, last * WoundRecord.KEEP, hits, i * WoundRecord.KEEP, WoundRecord.KEEP);
            nHits[i] = nHits[last];
            atkUntil[i] = atkUntil[last]; stillUntil[i] = stillUntil[last]; cTick[i] = cTick[last]; lineT[i] = lineT[last];
            linePrey[i] = linePrey[last]; lineOk[i] = lineOk[last];
            proxied[i] = proxied[last]; slow[i] = slow[last]; stunUntil[i] = stunUntil[last];
            heaps.moveFrom(last, i);
            byId.put(id[i], i);
        }
    }

    public int index(int agentId) { return byId.get(agentId); }
    public int id(int i) { return id[i]; }
    public float x(int i) { return x[i]; }
    public float y(int i) { return y[i]; }
    public float z(int i) { return z[i]; }
    public float vx(int i) { return vx[i]; }
    public float vz(int i) { return vz[i]; }
    public long seed(int i) { return seed[i]; }
    public byte state(int i) { return state[i]; }
    /** The idle activity it is at (IdleLife), for drawing. */
    public byte act(int i) { return act[i]; }
    /** The act bits on the wire: the idle activity, or while hunting the heap role + 1 (0 none; HordeHeaps). */
    public byte wireAct(int i) { return state[i] == CHASE ? (byte) (heaps.role[i] + 1) : act[i]; }
    /** Heap role (HordeHeaps.NONE -1, BRACE 0, CLIMB 1, CREST 2, DROP 3). */
    public byte pileRole(int i) { return heaps.role[i]; }
    /** A brace's slot (layer x 3 + row) and its heap's wall cell (node), or -1. */
    public int pileSlot(int i) { return heaps.role[i] == HordeHeaps.BRACE ? heaps.slotL[i] * HordeHeaps.ROWS + heaps.slotR[i] : -1; }
    public int pileHeap(int i) { return heaps.role[i] < 0 ? -1 : heaps.heapW[i]; }
    /** Whether body i stands in a heap's cells this tick (the wall cell or the one behind), and was not just let go. */
    public boolean inHeap(int i) { return node[i] >= 0 && heaps.heapAt(node[i]) && heaps.since[i] <= tick; }
    /** The way it faces (radians, turned at a capped rate). */
    public float face(int i) { return face[i]; }

    public void setTime(long t) { time = t; }

    private long now() { return time >= 0 ? time : tick; }
    public float hp(int i) { return hp[i]; }
    /** Its lost parts (AgentEvents.LOST_* bits; 0 whole). */
    public byte lostParts(int i) { return lost[i]; }
    /** Its Broken limbs (AgentEvents.LOST_ARM_L..LOST_LEG_R bits). */
    public int brokenParts(int i) { return WoundRecord.broken(wear, i * 4) & ~lost[i]; }
    /** Its kept blows (crowd wounds): how many, and the k-th HIT arg. */
    public int keptHits(int i) { return nHits[i]; }
    public int keptHit(int i, int k) { return hits[i * WoundRecord.KEEP + k]; }

    private int keep(int i, int arg) {
        nHits[i] = (byte) WoundRecord.push(hits, i * WoundRecord.KEEP, nHits[i], arg);
        return arg;
    }
    /** Its attack state (Combat.READY, WINDUP, RECOVER, HOLD). */
    public byte attackState(int i) { return atkState[i]; }
    /** The kind's max health (real hearts x2, as BloomStats). */
    public float maxHealth(int i) { return maxHp[i]; }

    /** Its walking speed (blocks a tick) as it would move now (everyone runs at night). */
    /** Blocks a tick it walks now: its pace, held back while it holds, and slowed by a lost or Broken leg (it limps). */
    public double movePace(int i) {
        double sp = night ? Math.max(speed[i], tune.runSpeed) : speed[i];
        if (holdUntil[i] > tick) sp *= tune.holdPace;
        if ((lost[i] & (AgentEvents.LOST_LEG_L | AgentEvents.LOST_LEG_R)) != 0) sp *= tune.legLostPace;
        else if ((WoundRecord.broken(wear, i * 4) & (AgentEvents.LOST_LEG_L | AgentEvents.LOST_LEG_R)) != 0) sp *= tune.legBrokenPace;
        return sp;
    }

    public float pace(int i) { return night ? Math.max(speed[i], (float) tune.runSpeed) : speed[i]; }

    /** The nav node it stands on. */
    public int node(int i) { return node[i]; }

    /** Holds a hunting body back for some ticks (it runs at {@link HordeTuning#holdPace} of its pace). */
    public void hold(int i, int ticks) { holdUntil[i] = Math.max(holdUntil[i], tick + ticks); }

    // ---------------------------------------------------------------- entity tier (W4)

    /** Whether a hit proxy stands in for this body (by index): blows reach it through that entity only. */
    public boolean proxied(int i) { return proxied[i]; }

    /** Marks a body as having (or no longer having) a hit proxy; false if unknown. */
    public boolean setProxied(int agentId, boolean on) {
        int i = byId.get(agentId);
        if (i < 0) return false;
        proxied[i] = on;
        if (!on) { slow[i] = 1f; stunUntil[i] = 0; }
        return true;
    }

    /** Its speed share from slows on its proxy (1 none, 0 rooted). */
    public float slowOf(int i) { return slow[i]; }

    /** Sets the speed share its proxy's effects leave it (slowness, roots, freezes): 0..1. */
    public void setSlow(int agentId, float mul) {
        int i = byId.get(agentId);
        if (i >= 0) slow[i] = Math.max(0f, Math.min(1f, mul));
    }

    /**
     * Stunned for {@code ticks}: it stands, its wind-up is broken and it starts no attack (a hold it has lets go), as a
     * Facsimile under a stun does. Calling it again only ever lengthens it.
     */
    public void stun(int agentId, int ticks) {
        int i = byId.get(agentId);
        if (i < 0 || ticks <= 0) return;
        int until = tick + ticks;
        if (until <= stunUntil[i]) return;
        stunUntil[i] = until;
        stillUntil[i] = Math.max(stillUntil[i], until);
        if (atkState[i] == Combat.HOLD) combat.free(atkPrey[i]);
        // Recovering until the stun ends, holding no player's slot (prey -1 counts against nobody).
        atkState[i] = Combat.RECOVER;
        atkPrey[i] = -1;
        atkUntil[i] = Math.max(atkUntil[i], until);
    }

    /** Whether it is stunned now (by index). */
    public boolean stunned(int i) { return stunUntil[i] > tick; }

    /** Sets its health as a share of a whole body (0..1): a proxy that was healed (a Ward's mending) passes it on. */
    public void setHealthShare(int agentId, float share) {
        int i = byId.get(agentId);
        if (i >= 0) hp[i] = Math.max(0.01f, Math.min(1f, share)) * tune.health;
    }

    /**
     * Removes a body whose death was paid for elsewhere (its hit proxy died as an entity: loot, XP and the death event
     * went that way): a DIED event, the death counted by cause, no death record (nothing drains it, so nothing pays
     * twice). False if unknown.
     */
    public boolean removeKilled(int agentId, byte cause, boolean headOff) {
        int i = byId.get(agentId);
        if (i < 0) return false;
        if (headOff && (lost[i] & AgentEvents.LOST_HEAD) == 0) {
            lost[i] |= AgentEvents.LOST_HEAD;
            combat.log.add(id[i], AgentEvents.LOST, lost[i] & 0xFF, x[i], z[i]);
        }
        combat.log.add(id[i], AgentEvents.DIED, cause == Combat.BLAST ? 1 : 0, x[i], z[i]);
        combat.deaths[Math.min(3, cause)]++;
        if (atkState[i] == Combat.HOLD) combat.free(atkPrey[i]);
        removeAt(i);
        return true;
    }

    /** Indices (not ids) of the bodies standing in the blocks within r of (px, pz), into out; how many. No allocation. */
    public int indicesNear(double px, double pz, double r, int[] out) {
        freshHash();
        return hash.collect(this, px, pz, r, out);
    }

    /** Turns one body to a facing at once (a Bloomed handed back keeps the way it faced). */
    public void setFace(int agentId, float f) {
        int i = byId.get(agentId);
        if (i >= 0) { face[i] = f; heading[i] = f; }
    }

    private void grow() {
        int n = x.length * 2;
        heaps.grow(n);
        x = Arrays.copyOf(x, n); y = Arrays.copyOf(y, n); z = Arrays.copyOf(z, n);
        vx = Arrays.copyOf(vx, n); vz = Arrays.copyOf(vz, n); vy = Arrays.copyOf(vy, n);
        hp = Arrays.copyOf(hp, n); speed = Arrays.copyOf(speed, n); heading = Arrays.copyOf(heading, n);
        node = Arrays.copyOf(node, n); nodeVer = Arrays.copyOf(nodeVer, n); id = Arrays.copyOf(id, n);
        seed = Arrays.copyOf(seed, n); state = Arrays.copyOf(state, n);
        act = Arrays.copyOf(act, n); stage = Arrays.copyOf(stage, n); goalX = Arrays.copyOf(goalX, n); goalZ = Arrays.copyOf(goalZ, n);
        curX = Arrays.copyOf(curX, n); curZ = Arrays.copyOf(curZ, n); face = Arrays.copyOf(face, n);
        goalWin = Arrays.copyOf(goalWin, n); curT = Arrays.copyOf(curT, n); curFrom = Arrays.copyOf(curFrom, n); holdUntil = Arrays.copyOf(holdUntil, n);
        sus = Arrays.copyOf(sus, n); alertX = Arrays.copyOf(alertX, n); alertZ = Arrays.copyOf(alertZ, n);
        alertUntil = Arrays.copyOf(alertUntil, n); alertStart = Arrays.copyOf(alertStart, n);
        searchFrom = Arrays.copyOf(searchFrom, n); seenT = Arrays.copyOf(seenT, n);
        maxHp = Arrays.copyOf(maxHp, n); attack = Arrays.copyOf(attack, n); kbRes = Arrays.copyOf(kbRes, n);
        armor = Arrays.copyOf(armor, n); lost = Arrays.copyOf(lost, n); atkState = Arrays.copyOf(atkState, n);
        atkPrey = Arrays.copyOf(atkPrey, n); killer = Arrays.copyOf(killer, n); wear = Arrays.copyOf(wear, n * 4);
        hits = Arrays.copyOf(hits, n * WoundRecord.KEEP); nHits = Arrays.copyOf(nHits, n);
        atkUntil = Arrays.copyOf(atkUntil, n); stillUntil = Arrays.copyOf(stillUntil, n); cTick = Arrays.copyOf(cTick, n);
        lineT = Arrays.copyOf(lineT, n); linePrey = Arrays.copyOf(linePrey, n); lineOk = Arrays.copyOf(lineOk, n);
        proxied = Arrays.copyOf(proxied, n); slow = Arrays.copyOf(slow, n); stunUntil = Arrays.copyOf(stunUntil, n);
    }

    // ---------------------------------------------------------------- damage

    private void freshHash() {
        if (hashStale) { hash.build(this); hashStale = false; }
    }

    /** Ids of every agent whose body (0.6 wide, 1.9 tall) is within r of a point (an area power, a blast). */
    public int[] within(double px, double py, double pz, double r) {
        freshHash();
        int[] out = new int[16];
        int[] n = {0};
        int[][] box = {out};
        hash.query(this, px, pz, r + 0.3, i -> {
            double dx = x[i] - px, dz = z[i] - pz;
            double dy = py < y[i] ? y[i] - py : py > y[i] + 1.9 ? py - y[i] - 1.9 : 0;
            if (dx * dx + dz * dz + dy * dy > (r + 0.3) * (r + 0.3)) return;
            if (n[0] == box[0].length) box[0] = Arrays.copyOf(box[0], n[0] * 2);
            box[0][n[0]++] = id[i];
        });
        return Arrays.copyOf(box[0], n[0]);
    }

    /**
     * The first agent a ray hits (a shot), or -1. Bodies are boxes 0.6 wide and 1.9 tall; the ray is walked through
     * the hash in half-block steps, so cost grows with the shot's length, not the crowd's size.
     */
    public int raycast(double ox, double oy, double oz, double dx, double dy, double dz, double max) {
        return raycast(ox, oy, oz, dx, dy, dz, max, null);
    }

    /** As above; {@code hit} (when not null, 3 long) gets the point where the ray met the body. */
    public int raycast(double ox, double oy, double oz, double dx, double dy, double dz, double max, double[] hit) {
        freshHash();
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-9) return -1;
        dx /= len; dy /= len; dz /= len;
        int[] best = {-1};
        double[] bestT = {max};
        long lastCell = Long.MIN_VALUE;
        for (double t = 0; t <= Math.min(max, bestT[0]) + 0.5; t += 0.5) {
            double px = ox + dx * t, pz = oz + dz * t;
            long cell = AgentHash.cellKey((int) Math.floor(px), (int) Math.floor(pz));
            if (cell == lastCell) continue;
            lastCell = cell;
            final double fdx = dx, fdy = dy, fdz = dz;
            hash.query(this, px, pz, 1.0, i -> {
                if (proxied[i]) return;   // W4: its hit proxy takes the blow as an entity
                double tt = rayBox(ox, oy, oz, fdx, fdy, fdz, x[i] - 0.3, y[i], z[i] - 0.3, x[i] + 0.3, y[i] + 1.9, z[i] + 0.3);
                if (tt >= 0 && tt < bestT[0]) { bestT[0] = tt; best[0] = i; }
            });
        }
        if (best[0] < 0) return -1;
        if (hit != null) { hit[0] = ox + dx * bestT[0]; hit[1] = oy + dy * bestT[0]; hit[2] = oz + dz * bestT[0]; }
        return id[best[0]];
    }

    private static double rayBox(double ox, double oy, double oz, double dx, double dy, double dz,
                                 double x0, double y0, double z0, double x1, double y1, double z1) {
        double tmin = 0, tmax = Double.MAX_VALUE;
        double[] o = {ox, oy, oz}, d = {dx, dy, dz}, lo = {x0, y0, z0}, hi = {x1, y1, z1};
        for (int a = 0; a < 3; a++) {
            if (Math.abs(d[a]) < 1e-12) {
                if (o[a] < lo[a] || o[a] > hi[a]) return -1;
            } else {
                double t1 = (lo[a] - o[a]) / d[a], t2 = (hi[a] - o[a]) / d[a];
                if (t1 > t2) { double t = t1; t1 = t2; t2 = t; }
                tmin = Math.max(tmin, t1);
                tmax = Math.min(tmax, t2);
                if (tmin > tmax) return -1;
            }
        }
        return tmin;
    }

    /**
     * Hurts an agent by id with no hit point (a blast, a spell): struck in the chest, from nowhere in particular.
     * A kill removes it and records a death. True on a kill.
     */
    public boolean hurt(int agentId, float amount) {
        int i = byId.get(agentId);
        if (i < 0) return false;
        return hurtAt(agentId, amount, x[i], y[i] + 1.2, z[i], 0, 0, -1, Combat.OTHER);
    }

    /** A blast at (cx, cy, cz) hurting an agent: chest hit, thrown away from the centre, a {@link Combat#BLAST} death. */
    public boolean hurtBlast(int agentId, float amount, double cx, double cy, double cz, int killer) {
        int i = byId.get(agentId);
        if (i < 0) return false;
        double dx = x[i] - cx, dz = z[i] - cz, l = Math.sqrt(dx * dx + dz * dz);
        if (l > 1e-3) { dx /= l; dz /= l; }
        boolean dead = hurtAt(agentId, amount, x[i], y[i] + 1.2, z[i], dx, dz, killer, Combat.BLAST);
        if (!dead) knock(agentId, dx, dz, 1.5);
        return dead;
    }

    /** {@link #hurtAt(int, float, double, double, double, double, double, int, byte)} as a melee blow. */
    public boolean hurtAt(int agentId, float amount, double hx, double hy, double hz, double dirX, double dirZ, int killer) {
        return hurtAt(agentId, amount, hx, hy, hz, dirX, dirZ, killer, Combat.MELEE);
    }

    /**
     * A blow landing on an agent at a world point (W5): armour takes its share, the zone hit (head x{@link
     * HordeTuning#headMul}, trunk, an arm or a leg, read in the body's own frame) decides where it lands, a heavy blow
     * or enough wear takes a limb off, and a blow of a fifth of its health breaks a wind-up. A hit wakes it and the
     * bodies round it. {@code dirX/dirZ}: the way the blow travels (unused here but for a held player's rescue);
     * {@code killer}: the player index (as in setSenses) or -1. Events go to {@link Combat#log}. True on a kill.
     */
    public boolean hurtAt(int agentId, float amount, double hx, double hy, double hz, double dirX, double dirZ, int killer, byte cause) {
        return hurtAt(agentId, amount, hx, hy, hz, dirX, dirZ, killer, cause, false);
    }

    /** As above; {@code armourDone}: the amount already has the body's armour taken off (a hit proxy's vanilla hurt). */
    public boolean hurtAt(int agentId, float amount, double hx, double hy, double hz, double dirX, double dirZ, int killer, byte cause,
                          boolean armourDone) {
        int i = byId.get(agentId);
        if (i < 0 || amount <= 0) return false;
        if (!armourDone) amount *= 1f - Math.min(20, armor[i]) / 25f;
        // The hit point in the body's own frame: forward along its facing, left of it, up from its feet.
        double rx = hx - x[i], rz = hz - z[i], ry = hy - y[i];
        double fx = Math.cos(face[i]), fz = Math.sin(face[i]);
        double fwd = rx * fx + rz * fz, side = rx * fz - rz * fx;   // left of (fx, fz) is (fz, -fx)
        double fy = ry / Combat.BODY_H;
        int limb = 0;
        boolean head = false;
        if (fy > 0.8) { head = true; amount *= (float) tune.headMul; }
        else if (fy < 0.45) limb = side >= 0 ? AgentEvents.LOST_LEG_L : AgentEvents.LOST_LEG_R;
        else if (Math.abs(side) > 0.2) limb = side >= 0 ? AgentEvents.LOST_ARM_L : AgentEvents.LOST_ARM_R;
        if ((lost[i] & limb) != 0) limb = 0;   // a stump: the blow lands on the trunk
        int before = lost[i];
        boolean broken = wound(i, limb, amount);
        if (lost[i] != before) combat.limbs++;
        if (killer >= 0) this.killer[i] = (byte) killer;
        hp[i] -= amount * tune.health / Math.max(1f, maxHp[i]);
        int px = (int) Math.round(side * 16), pz = (int) Math.round(fwd * 16), py = (int) Math.round(ry * 16);
        int hitArg = keep(i, AgentEvents.hit(limb, px, py, pz, blowStyle, blowFamily, broken));
        if (hp[i] <= 0) {
            int wounded = lost[i];
            killBlow(i, limb, head, -hp[i] * maxHp[i] / tune.health, amount);
            if (lost[i] != wounded) combat.limbs++;
            combat.log.add(id[i], AgentEvents.HIT, hitArg, x[i], z[i]);   // (the killing wound shows on the corpse)
            if (lost[i] != before) combat.log.add(id[i], AgentEvents.LOST, lost[i] & 0xFF, x[i], z[i]);
            combat.log.add(id[i], AgentEvents.DIED, cause == Combat.BLAST ? 1 : 0, x[i], z[i]);
            combat.deaths[Math.min(3, cause)]++;
            die(i, cause);
            return true;
        }
        combat.log.add(id[i], AgentEvents.HIT, hitArg, x[i], z[i]);
        blowStyle = blowFamily = 0;
        if (lost[i] != before) combat.log.add(id[i], AgentEvents.LOST, lost[i] & 0xFF, x[i], z[i]);
        // A heavy blow breaks a wind-up (the slot frees); anyone else's blow on a body holding someone frees them.
        if (atkState[i] == Combat.WINDUP && amount >= 0.2f * maxHp[i]) {
            atkState[i] = Combat.RECOVER;
            atkUntil[i] = tick + 10;
            stillUntil[i] = tick;
        }
        if (atkState[i] == Combat.HOLD && killer != atkPrey[i]) combat.free(atkPrey[i]);
        wakeNear(i, 6);
        return false;
    }

    /** What the next blow is (R5): a WoundStyle and WoundFamily ordinal, for its HIT (the server sets it per blow). */
    private int blowStyle, blowFamily;

    /** Says what the next {@link #hurtAt} blow is: its weapon's wound style and family (ordinals; 0 unknown). */
    public void blow(int style, int family) {
        blowStyle = style;
        blowFamily = family;
    }

    /** Cutting styles that can take a body in two (WoundStyle SLASH, CLEAVE, CHOP, SLICE). */
    private static boolean cleaving(int style) {
        return style == com.jams.relicforge.core.gore.WoundStyle.SLASH.ordinal() || style == com.jams.relicforge.core.gore.WoundStyle.CLEAVE.ordinal()
                || style == com.jams.relicforge.core.gore.WoundStyle.CHOP.ordinal() || style == com.jams.relicforge.core.gore.WoundStyle.SLICE.ordinal();
    }

    /** WoundFamily ordinals the kill rules read (core.gore.WoundFamily: NONE, CUT, ...). */
    static final int FAMILY_CUT = 1;

    /**
     * A blow of {@code amount} on limb {@code limb} (a LOST_* bit, 0 for the trunk or head): the entity's limb rules
     * (see {@link HordeTuning#limbArm}). Wear per limb is the share of its health spent, in percent; 100 = Broken.
     * Takes the limb off into {@code lost}; true if the limb is Broken (or gone) after it.
     */
    private boolean wound(int i, int limb, float amount) {
        if (limb == 0 || limb == AgentEvents.LOST_HEAD) return false;
        boolean leg = limb == AgentEvents.LOST_LEG_L || limb == AgentEvents.LOST_LEG_R;
        double limbMax = Math.max(0.5, (leg ? tune.limbLeg : tune.limbArm) * maxHp[i]);
        double frac = amount / limbMax;
        int k = i * 4 + Integer.numberOfTrailingZeros(limb);
        int spent = wear[k] & 0xFF;
        boolean wasBroken = spent >= 100;
        double left = (wasBroken ? 0.01 : 1 - spent / 100.0) - frac;
        if (left <= 0) {
            if (wasBroken || frac >= tune.oneBlow) lost[i] |= (byte) limb;
            wear[k] = 100;
            return true;
        }
        wear[k] = (byte) Math.min(99, (int) Math.round((1 - left) * 100));
        return false;
    }

    /**
     * A killing blow's gore (impact pass V8, as LimbRules.overkill): the limb it hit is wounded by it as ever, and
     * goes if {@code over} (health past death) is at least {@link HordeTuning#overkill} of max; a blow on the head
     * takes the head when it is a cut or has that much over. Sets the lost bits; the caller logs LOST and DIED.
     */
    private void killBlow(int i, int limb, boolean head, double over, double amount) {
        float max = Math.max(1f, maxHp[i]);
        // Cut in two (as an entity's Bisect): a killing cut on the trunk of at least bisectShare of max, half the time.
        if (limb == 0 && !head && blowFamily == FAMILY_CUT && amount >= tune.bisectShare * max && cleaving(blowStyle)
                && hash01(seed[i] * 31 + tick) < tune.bisectChance) lost[i] |= AgentEvents.LOST_HALF;
        if (limb != 0 && limb != AgentEvents.LOST_HEAD) {
            wound(i, limb, (float) (over + 0.01));
            if (over >= tune.overkill * max) lost[i] |= (byte) limb;
        }
        if (head && (blowFamily == FAMILY_CUT || over >= tune.overkill * max)) lost[i] |= AgentEvents.LOST_HEAD;
        blowStyle = blowFamily = 0;
    }

    /**
     * A killing blow that killed it elsewhere (a hit proxy's vanilla death, R5): where it landed decides what it takes
     * off, as {@link #hurtAt}'s own kills do; then {@link #removeKilled} logs it. {@code over}: health past death.
     */
    public void killedAt(int agentId, double hx, double hy, double hz, double over) {
        killedAt(agentId, hx, hy, hz, over, over);
    }

    /** As above; {@code amount}: the blow itself (a cut-in-two needs a heavy one). */
    public void killedAt(int agentId, double hx, double hy, double hz, double over, double amount) {
        int i = byId.get(agentId);
        if (i < 0) return;
        double rx = hx - x[i], rz = hz - z[i], ry = hy - y[i];
        double fx = Math.cos(face[i]), fz = Math.sin(face[i]);
        double side = rx * fz - rz * fx, fwd = rx * fx + rz * fz;
        double fy = ry / Combat.BODY_H;
        int limb = 0;
        boolean head = false;
        if (fy > 0.8) head = true;
        else if (fy < 0.45) limb = side >= 0 ? AgentEvents.LOST_LEG_L : AgentEvents.LOST_LEG_R;
        else if (Math.abs(side) > 0.2) limb = side >= 0 ? AgentEvents.LOST_ARM_L : AgentEvents.LOST_ARM_R;
        if ((lost[i] & limb) != 0) limb = 0;
        int before = lost[i];
        int hitArg = keep(i, AgentEvents.hit(limb, (int) Math.round(side * 16), (int) Math.round(ry * 16), (int) Math.round(fwd * 16),
                blowStyle, blowFamily, false));
        killBlow(i, limb, head, over, amount);
        combat.log.add(id[i], AgentEvents.HIT, hitArg, x[i], z[i]);
        if (lost[i] != before) {
            combat.limbs++;
            combat.log.add(id[i], AgentEvents.LOST, lost[i] & 0xFF, x[i], z[i]);
        }
    }

    private int[] wakeScratch = new int[256];

    /** A hit body and those within r of it hunt (the hash's cells only, no allocation). */
    private void wakeNear(int i, double r) {
        if (state[i] != LEASH && (state[i] == CHASE || huntRoom())) state[i] = CHASE;
        seenT[i] = tick;
        freshHash();
        float cx = x[i], cy = y[i], cz = z[i];
        int n = hash.collect(this, cx, cz, r, wakeScratch);
        for (int k = 0; k < n; k++) {
            int j = wakeScratch[k];
            if (state[j] == CHASE || state[j] == LEASH) continue;
            double dx = x[j] - cx, dz = z[j] - cz;
            if (dx * dx + dz * dz <= r * r && Math.abs(y[j] - cy) <= r && huntRoom()) { state[j] = CHASE; seenT[j] = tick; }
        }
    }

    /**
     * Knocks an agent back (W5): it stands still 6 ticks times its strength times (1 - knockback resistance), and a
     * strong enough knock moves it one block along a level nav link the way the blow went, if that cell has room;
     * never off a drop or through a wall (agents only ever move along links).
     */
    public void knock(int agentId, double dirX, double dirZ, double strength) {
        int i = byId.get(agentId);
        if (i < 0 || node[i] < 0) return;
        double s = strength * (1 - kbRes[i]);
        if (s <= 0) return;
        stillUntil[i] = Math.max(stillUntil[i], tick + (int) Math.round(6 * s));
        vx[i] = vz[i] = 0;
        double l = Math.sqrt(dirX * dirX + dirZ * dirZ);
        if (s < 0.5 || l < 1e-6 || !valid(i)) return;
        dirX /= l; dirZ /= l;
        int best = -1;
        double bestDot = 0.7;
        for (int d = 0; d < 8; d++) {
            double dot = UX[d] * dirX + UZ[d] * dirZ;
            if (dot > bestDot) { bestDot = dot; best = d; }
        }
        if (best < 0) return;
        int h = node[i];
        NavChunk c = nav.slots[h >>> NavWorld.IDX_BITS];
        int n = h & NavWorld.IDX_MASK;
        int m = c.linkNode[n * 8 + best];
        if (m < 0 || c.linkDy[n * 8 + best] != 0) return;
        NavChunk mc = nav.slots[m >>> NavWorld.IDX_BITS];
        if (mc == null || mc.count[m & NavWorld.IDX_MASK] > tune.cellCap) return;
        x[i] = nav.x(m) + (x[i] - (float) Math.floor(x[i]));
        z[i] = nav.z(m) + (z[i] - (float) Math.floor(z[i]));
        y[i] = Math.max(nav.footY(m), y[i]);
        node[i] = m;
        nodeVer[i] = mc.version;
        hashStale = true;
    }

    // Deaths since the last drain: x, y, z, seed, id, killer, cause, lost parts.
    private int[] deadId = new int[16];
    private byte[] deadKiller = new byte[16], deadCause = new byte[16], deadLost = new byte[16];

    private void die(int i, byte cause) {
        if (deadN == deadSeed.length) {
            int m = deadN * 2;
            deadSeed = Arrays.copyOf(deadSeed, m);
            deadPos = Arrays.copyOf(deadPos, m * 3);
            deadId = Arrays.copyOf(deadId, m);
            deadKiller = Arrays.copyOf(deadKiller, m);
            deadCause = Arrays.copyOf(deadCause, m);
            deadLost = Arrays.copyOf(deadLost, m);
        }
        deadPos[deadN * 3] = x[i]; deadPos[deadN * 3 + 1] = y[i]; deadPos[deadN * 3 + 2] = z[i];
        deadId[deadN] = id[i];
        deadKiller[deadN] = killer[i];
        deadCause[deadN] = cause;
        deadLost[deadN] = lost[i];
        deadSeed[deadN++] = seed[i];
        removeAt(i);
    }

    public interface DeathSink { void dead(float x, float y, float z, long seed); }

    /** A death with what killed it (W5): the player index (-1 none) and the cause (Combat.MELEE, SHOT, BLAST, OTHER). */
    public interface KillSink { void dead(int agentId, float x, float y, float z, long seed, int killer, byte cause, byte lost); }

    /** Hands over and clears the deaths since the last call. */
    public void drainDeaths(DeathSink sink) {
        for (int k = 0; k < deadN; k++) sink.dead(deadPos[k * 3], deadPos[k * 3 + 1], deadPos[k * 3 + 2], deadSeed[k]);
        deadN = 0;
    }

    /** As above, with each death's killer, cause and lost parts. */
    public void drainDeaths(KillSink sink) {
        for (int k = 0; k < deadN; k++)
            sink.dead(deadId[k], deadPos[k * 3], deadPos[k * 3 + 1], deadPos[k * 3 + 2], deadSeed[k], deadKiller[k], deadCause[k], deadLost[k]);
        deadN = 0;
    }

    /**
     * Ids of the agents whose body is within r of a point, into {@code out} (no allocation); returns how many (at most
     * out.length). For area damage on the tick (within() allocates).
     */
    public int forNear(double px, double py, double pz, double r, int[] out) {
        freshHash();
        if (nearScratch.length < out.length) nearScratch = new int[out.length];
        int n = hash.collect(this, px, pz, r + 0.3, nearScratch), m = 0;
        double rr = (r + 0.3) * (r + 0.3);
        for (int k = 0; k < n && m < out.length; k++) {
            int i = nearScratch[k];
            if (proxied[i]) continue;   // W4: reached through its hit proxy
            double dx = x[i] - px, dz = z[i] - pz;
            double dy = py < y[i] ? y[i] - py : py > y[i] + 1.9 ? py - y[i] - 1.9 : 0;
            if (dx * dx + dz * dz + dy * dy <= rr) out[m++] = id[i];
        }
        return m;
    }

    private int[] nearScratch = new int[256];

    public interface PushSink { void push(int x, int y, int z, int agents); }

    /** Walls the crowd shoved this tick (feet-level block of each blocked face), with how many agents shoved. */
    public void drainPushes(PushSink sink) {
        for (int k = 0; k < pushN; k++) {
            long p = pushKeys[k];
            sink.push(unpackX(p), unpackY(p), unpackZ(p), pushes.get(p));
            pushes.remove(p);
        }
        pushN = 0;
    }

    static long pack(int x, int y, int z) {
        return ((long) x & 0x3FFFFFF) << 38 | ((long) z & 0x3FFFFFF) << 12 | (y & 0xFFF);
    }
    static int unpackX(long p) { return (int) (p << 0 >> 38); }
    static int unpackZ(long p) { return (int) (p << 26 >> 38); }
    static int unpackY(long p) { return (int) (p << 52 >> 52); }

    // ---------------------------------------------------------------- the tick

    public void tick() {
        tick++;
        hunting = 0;
        for (int i = 0; i < size; i++) if (state[i] == CHASE) hunting++;
        countCells();
        updatePiles();
        freshHash();
        // Milling groups: last tick's members per region, for drawing together.
        mills.clear();
        mills.putAll(millsNext);
        millsNext.clear();
        if (tick % 200 == 0) sightings.values().removeIf(v -> tick - v[0] > tune.loseTicks * 2);
        // Who stands in a doorway this tick (squeezes closer), and who is within spaceRange of a player (taken()): once
        // a body a tick, not once a pair or a step.
        if (narrowB.length < size) { narrowB = new boolean[Math.max(size, narrowB.length * 2)]; nearP = new boolean[narrowB.length]; }
        for (int i = 0; i < size; i++) {
            narrowB[i] = tune.bodyR > 0 && node[i] >= 0 && narrow(node[i]);
            nearP[i] = spaced(x[i], z[i]);
        }
        for (int i = 0; i < size; i++) {
            steer(i);
            // Braced or cresting: the heap places it (it still senses, hunts, turns its role over).
            if (heaps.owned(i)) { vx[i] = vz[i] = 0; }
        }
        for (int i = 0; i < size; i++) if (!heaps.owned(i)) move(i);
        if (tune.bodyR > 0) {
            // The passes find neighbours by the columns they stood in after the move (AgentHash.near): one build.
            hash.build(this);
            for (int p = 0; p < tune.hardPasses; p++) if (!space(p == 0)) break;
        }
        // Heap roles last: slots and scripts place their bodies over whatever the walk and the shoves did.
        if (heapRoles) heaps.tick();
        hash.build(this);
        hashStale = false;
        if (tune.simCombat) combat.tick();
    }

    /** Whether body i still stands on a live nav node (re-found after a rebuild); false once its chunk is gone. */
    public boolean valid(int i) {
        int h = node[i];
        NavChunk c = h < 0 ? null : nav.slots[h >>> NavWorld.IDX_BITS];
        if (c != null && c.version == nodeVer[i]) return true;
        h = nav.nodeAt((int) Math.floor(x[i]), y[i], (int) Math.floor(z[i]));
        node[i] = h;
        if (h < 0) return false;
        nodeVer[i] = nav.chunkOf(h).version;
        return true;
    }

    private void countCells() {
        for (int k = 0; k < touchedN; k++) {
            int h = touched[k];
            NavChunk c = nav.slots[h >>> NavWorld.IDX_BITS];
            if (c != null && (h & NavWorld.IDX_MASK) < c.count.length) c.count[h & NavWorld.IDX_MASK] = 0;
        }
        touchedN = 0;
        for (int i = 0; i < size; i++) {
            if (!valid(i)) continue;
            int h = node[i];
            NavChunk c = nav.slots[h >>> NavWorld.IDX_BITS];
            int n = h & NavWorld.IDX_MASK;
            if (c.count[n]++ == 0) {
                if (touchedN == touched.length) touched = Arrays.copyOf(touched, touchedN * 2);
                touched[touchedN++] = h;
            }
        }
    }

    private void updatePiles() {
        // New piles start where a cell is packed past its cap.
        for (int k = 0; k < touchedN; k++) {
            int h = touched[k];
            NavChunk c = nav.slots[h >>> NavWorld.IDX_BITS];
            if (c.count[h & NavWorld.IDX_MASK] > tune.cellCap && piledSet.get(h) < 0) {
                piledSet.put(h, 1);
                if (piledN == piled.length) piled = Arrays.copyOf(piled, piledN * 2);
                piled[piledN++] = h;
            }
        }
        for (int k = 0; k < piledN; k++) {
            int h = piled[k];
            NavChunk c = nav.slots[h >>> NavWorld.IDX_BITS];
            int n = h & NavWorld.IDX_MASK;
            if (c == null || n >= c.pile.length) { dropPiled(k--); continue; }
            double target = Math.max(0, c.count[n] - tune.cellCap) * tune.pilePerAgent;
            // How high a heap may stand here. Open ground never heaps past openPile: a crowd round its prey
            // spreads out flat instead of doming over it. Only a wall (a climb or a shut side) holds a tall heap,
            // up to wallPile above that, and open cells beside a tall heap ramp down from it by pileSlope a block.
            // Nothing leans on a ramp cell's own height, so heaps never prop each other up higher and higher.
            boolean wall = false;
            for (int d = 0; d < 8; d += 2) if (c.linkDy[n * 8 + d] >= 2 || c.linkDy[n * 8 + d] == NavChunk.NO_LINK) wall = true;
            double cap;
            if (wall) {
                cap = tune.openPile + tune.wallPile;
            } else {
                double hi = 0;
                for (int d = 0; d < 8; d += 2) {
                    int m = c.linkNode[n * 8 + d];
                    short dy = c.linkDy[n * 8 + d];
                    if (m < 0 || dy > 1) continue;
                    NavChunk mc = nav.slots[m >>> NavWorld.IDX_BITS];
                    hi = Math.max(hi, mc.pile[m & NavWorld.IDX_MASK] + mc.y[m & NavWorld.IDX_MASK] - c.y[n]);
                }
                cap = Math.max(tune.openPile, hi - tune.pileSlope);
            }
            target = Math.min(target, cap);
            float p = c.pile[n];
            // Above what the ground here can hold, a heap slumps fast; a thinning crowd lets it down slowly.
            double fall = p > cap ? tune.pileRate : tune.pileDecay;
            p += (float) (target > p ? Math.min(tune.pileRate, target - p) : -Math.min(fall, p - target));
            c.pile[n] = Math.max(0, p);
            if (c.pile[n] <= 0 && c.count[n] <= tune.cellCap) dropPiled(k--);
        }
    }

    private void dropPiled(int k) {
        piledSet.remove(piled[k]);
        piled[k] = piled[--piledN];
    }

    private static final double[] UX = new double[8], UZ = new double[8];
    static {
        for (int d = 0; d < 8; d++) {
            double l = Math.sqrt(NavWorld.DX[d] * NavWorld.DX[d] + NavWorld.DZ[d] * NavWorld.DZ[d]);
            UX[d] = NavWorld.DX[d] / l;
            UZ[d] = NavWorld.DZ[d] / l;
        }
    }

    /** idle()'s answer: wanted velocity x, z, and a way to face when standing (NaN: keep facing). */
    private final double[] idleV = new double[3];

    /** What a body that isn't hunting does now (IdleLife activities; I4 groups, I5 listening, I6 sleepers). */
    private void idle(int i, NavChunk c, int n, int dist) {
        long t = now();
        double rest = IdleLife.restless(seed[i]);
        double base = speed[i] * tune.wanderFactor * (0.6 + 0.8 * rest);
        idleV[0] = idleV[1] = 0;
        idleV[2] = Double.NaN;
        byte a = state[i] == LEASH ? IdleLife.WANDER : IdleLife.activity(seed[i], t, night, stage[i]);
        act[i] = a;
        // Listening: a faint sound, or something it half-sensed (the suspicion beat, see sense).
        double lx = Double.NaN, lz = 0;
        if (curT[i] > tick && tick >= curFrom[i]) {
            lx = curX[i] - x[i];
            lz = curZ[i] - z[i];
        }
        if (!Double.isNaN(lx)) {
            double l = Math.sqrt(lx * lx + lz * lz);
            if (l > 1e-3) {
                idleV[2] = Math.atan2(lz, lx);
                // The restless ones take some steps its way; the rest only turn their heads.
                if (rest > 0.6 && l > 3) { idleV[0] = lx / l * base * 0.7; idleV[1] = lz / l * base * 0.7; }
                return;
            }
        }
        switch (a) {
            case IdleLife.SHUFFLE -> {
                int stp = IdleLife.shuffleStep(seed[i], t);
                heading[i] += (float) ((hash01(seed[i] + t / 60) - 0.5) * 0.04);
                idleV[0] = Math.cos(heading[i]) * stp * base * 0.6;
                idleV[1] = Math.sin(heading[i]) * stp * base * 0.6;
                idleV[2] = heading[i];
            }
            case IdleLife.WANDER -> {
                long win = IdleLife.windowAt(seed[i], t);
                if (goalWin[i] != win) {
                    double[] g = IdleLife.goal(seed[i], win);
                    goalX[i] = (float) (x[i] + g[0]);
                    goalZ[i] = (float) (z[i] + g[1]);
                    goalWin[i] = win;
                }
                double dx = goalX[i] - x[i], dz = goalZ[i] - z[i], d = Math.sqrt(dx * dx + dz * dz);
                if (d > 1.5) { idleV[0] = dx / d * base; idleV[1] = dz / d * base; }
            }
            case IdleLife.MILL -> {
                int rx = Math.floorDiv((int) Math.floor(x[i]), IdleLife.REGION), rz = Math.floorDiv((int) Math.floor(z[i]), IdleLife.REGION);
                long rk = (long) rx << 32 | (rz & 0xFFFFFFFFL);
                double gh = IdleLife.groupHeading(rx, rz, t);
                double ux = Math.cos(gh), uz = Math.sin(gh);
                double[] m = mills.get(rk);
                if (m != null && m[2] > 1) {
                    double cx = m[0] / m[2] - x[i], cz = m[1] / m[2] - z[i], cd = Math.sqrt(cx * cx + cz * cz);
                    if (cd > 2) { ux += cx / cd * 0.8; uz += cz / cd * 0.8; }
                }
                double l = Math.sqrt(ux * ux + uz * uz);
                idleV[0] = ux / l * base * 0.8;
                idleV[1] = uz / l * base * 0.8;
                double[] next = millsNext.computeIfAbsent(rk, k -> new double[3]);
                next[0] += x[i];
                next[1] += z[i];
                next[2]++;
            }
            case IdleLife.LEAN -> {
                // Beside a wall: stands facing it. Otherwise walks on until it meets one.
                if (c.edge[n] != 0) {
                    for (int d = 0; d < 8; d += 2) {
                        if (c.linkNode[n * 8 + d] < 0 || c.linkDy[n * 8 + d] >= 2) { idleV[2] = Math.atan2(UZ[d], UX[d]); break; }
                    }
                } else {
                    idleV[0] = Math.cos(heading[i]) * base * 0.7;
                    idleV[1] = Math.sin(heading[i]) * base * 0.7;
                    heading[i] += (float) ((hash01(seed[i] + t / 40) - 0.5) * 0.06);
                }
            }
            default -> { } // STAND: sways where it is (drawn), facing as it was
        }
    }

    private void steer(int i) {
        if (node[i] < 0) return;
        int h = node[i];
        NavChunk c = nav.slots[h >>> NavWorld.IDX_BITS];
        int n = h & NavWorld.IDX_MASK;
        double wx = 0, wz = 0, lookAt = Double.NaN;
        int dist = field.dist(h);
        boolean chase;
        if (calm) {
            // Senses decide (N2): a hunt starts by sight, ends by losing the prey (N5) or the city's reach (LEASH).
            if (state[i] != LEASH) sense(i);
            if (state[i] == CHASE && dist != FlowField.UNKNOWN && dist <= 30) seenT[i] = tick; // close enough to touch
            if (state[i] == CHASE) lost(i);
            chase = dist != FlowField.UNKNOWN && state[i] == CHASE;
        } else {
            chase = dist != FlowField.UNKNOWN && (!resting || dist <= tune.wakeRange * 10 || state[i] == CHASE);
        }
        if (chase) {
            state[i] = CHASE;
            // Downhill: weight each linked neighbour by how much nearer it is.
            for (int d = 0; d < 8; d++) {
                int m = c.linkNode[n * 8 + d];
                if (m < 0) continue;
                int md = field.dist(m);
                if (md == FlowField.UNKNOWN || md >= dist) continue;
                double gain = (dist - md) / (double) FlowField.cost(c.linkDy[n * 8 + d], d);
                wx += UX[d] * gain;
                wz += UZ[d] * gain;
            }
            double l = Math.sqrt(wx * wx + wz * wz);
            if (l > 1e-6) {
                // Each body leans off the ideal line a little, slowly changing: streams spread like a crowd.
                double lean = (hash01(seed[i] * 13 + (tick + (seed[i] & 63)) / 64) - 0.5) * 0.7;
                double cs = Math.cos(lean), sn = Math.sin(lean);
                double ux = wx / l, uz = wz / l;
                double sp = movePace(i);
                wx = (ux * cs - uz * sn) * sp;
                wz = (ux * sn + uz * cs) * sp;
            }
            heading[i] = (float) Math.atan2(wz, wx);
            lookAt = heading[i];
        } else if (state[i] == ALERT) {
            alertSteer(i, c, n);
            wx = idleV[0];
            wz = idleV[1];
            lookAt = idleV[2];
            if (state[i] != ALERT) {
                idle(i, c, n, dist);
                wx = idleV[0];
                wz = idleV[1];
                lookAt = idleV[2];
            }
        } else {
            if (state[i] != LEASH) state[i] = resting ? REST : WANDER;
            idle(i, c, n, dist);
            wx = idleV[0];
            wz = idleV[1];
            lookAt = idleV[2];
        }
        // Facing (I2 A): toward where it walks, or what it looks at, turned at most turnRate a tick; never spun by
        // the small shoves of a packed crowd.
        double want = Math.sqrt(wx * wx + wz * wz) > 0.012 ? Math.atan2(wz, wx) : lookAt;
        if (!Double.isNaN(want)) {
            double d = Math.IEEEremainder(want - face[i], Math.PI * 2);
            face[i] = (float) Math.IEEEremainder(face[i] + Math.max(-tune.turnRate, Math.min(tune.turnRate, d)), Math.PI * 2);
        }
        // Pressure: from this cell toward emptier walkable neighbours.
        int here = c.count[n];
        if (here > 1) {
            double px = 0, pz = 0;
            for (int d = 0; d < 8; d++) {
                int m = c.linkNode[n * 8 + d];
                if (m < 0 || c.linkDy[n * 8 + d] > 1) continue;
                int there = nav.slots[m >>> NavWorld.IDX_BITS].count[m & NavWorld.IDX_MASK];
                double diff = here - there;
                if (diff <= 0) continue;
                px += UX[d] * diff;
                pz += UZ[d] * diff;
            }
            px *= tune.pressure;
            pz *= tune.pressure;
            double pl = Math.sqrt(px * px + pz * pz);
            if (pl > tune.pressureMax) { px *= tune.pressureMax / pl; pz *= tune.pressureMax / pl; }
            wx += px;
            wz += pz;
        }
        // Personal space (the soft push, out to 2 x radius) and, R7 B1, touch: no walking into a body in touch on its
        // layer (the front rank stops at its prey, the rest stop behind it and slide round the sides instead of shoving
        // into it; the spacing pass then only fixes what is left). One neighbour query for both, no allocation.
        double sx = 0, sz = 0;
        final float xi = x[i], zi = z[i], yi = y[i];
        final double r = tune.radius * 2, wide = tune.bodyR * 2 + tune.touchMargin, tight = tune.squeeze * 2 + tune.touchMargin;
        final boolean hard = tune.bodyR > 0, ni = hard && narrowB[i];
        int[] buf = spaceBuf;
        int nn = hash.near(xi, zi, Math.max(r, wide), buf);
        for (int k = 0; k < nn; k++) {
            int j = buf[k];
            if (j == i) continue;
            double dy = Math.abs(yi - y[j]);
            if (dy > 1.5) continue;
            double dx = xi - x[j], dz = zi - z[j], d2 = dx * dx + dz * dz;
            if (d2 < r * r) {
                double ex = dx, ez = dz, e2 = d2;
                if (e2 < 1e-6) { ex = hash01(seed[i] ^ seed[j]) - 0.5; ez = hash01(seed[j] * 7 + seed[i]) - 0.5; e2 = 1e-3; }
                double d = Math.sqrt(e2), push = (r - d) / r;
                sx += ex / d * push;
                sz += ez / d * push;
            }
            if (!hard || dy >= tune.layerGap || node[j] < 0 || d2 < 1e-8) continue;
            double touch = ni || narrowB[j] ? tight : wide;
            if (d2 >= touch * touch) continue;
            // Only the closing speed: following a body that walks on (a queue through a door) keeps its pace.
            double d = Math.sqrt(d2), ux = dx / d, uz = dz / d, into = (wx - vx[j]) * ux + (wz - vz[j]) * uz;
            if (into < 0) { wx -= into * ux; wz -= into * uz; }
        }
        if (stillUntil[i] > tick) {
            // Winding up, holding someone, knocked back: it stands (only the crowd's shoves move it, and those less).
            wx = 0;
            wz = 0;
            sx *= 0.5;
            sz *= 0.5;
        }
        if (slow[i] < 1f) {   // W4: its proxy is slowed or rooted
            wx *= slow[i];
            wz *= slow[i];
        }
        wx += sx * tune.separation;
        wz += sz * tune.separation;
        vx[i] += (float) ((wx - vx[i]) * tune.accel);
        vz[i] += (float) ((wz - vz[i]) * tune.accel);
    }

    /** Within spaceRange of a player (where bodies keep more room). */
    private boolean spaced(float xi, float zi) {
        for (int p = 0; p < sN; p++)
            if ((spx[p] - xi) * (spx[p] - xi) + (spz[p] - zi) * (spz[p] - zi) < tune.spaceRange * tune.spaceRange) return true;
        return false;
    }

    /**
     * Near a player a hunter doesn't step onto open ground another body already stands on (it waits, it doesn't heap
     * onto them); against walls it still may, so heaps still crest a wall to reach someone on top. Everything this close
     * is a full Bloomed: a heap round someone caught in the middle would be a wall of them.
     */
    private boolean taken(int i, int to) {
        if (state[i] != CHASE || !nearP[i]) return false;
        NavChunk c = nav.slots[to >>> NavWorld.IDX_BITS];
        int n = to & NavWorld.IDX_MASK;
        return c.count[n] >= 1 && c.edge[n] == 0;
    }

    private void move(int i) {
        if (node[i] < 0) return;
        float nx = x[i] + vx[i], nz = z[i] + vz[i];
        int cx = (int) Math.floor(x[i]), cz = (int) Math.floor(z[i]);
        int tx = (int) Math.floor(nx), tz = (int) Math.floor(nz);
        int h = node[i];
        if (tx != cx || tz != cz) {
            int to = climb(i, h, tx - cx, tz - cz);
            if (to == CRESTING) return;
            if (to >= 0 && taken(i, to)) {
                nx = x[i]; nz = z[i]; vx[i] *= 0.3f; vz[i] *= 0.3f;
            } else if (to >= 0) {
                h = to;
            } else {
                // Slide: keep whichever axis can still move.
                int toX = tx != cx ? climb(i, h, tx - cx, 0) : -2;
                if (toX == CRESTING) return;
                int toZ = tz != cz ? climb(i, h, 0, tz - cz) : -2;
                if (toZ == CRESTING) return;
                if (toX >= 0) { nz = z[i]; vz[i] *= 0.3f; h = toX; }
                else if (toZ >= 0) { nx = x[i]; vx[i] *= 0.3f; h = toZ; }
                else {
                    if (tx != cx) { push(cx + (tx - cx), (int) Math.floor(y[i]), cz); nx = x[i]; vx[i] = 0; }
                    if (tz != cz) { push(cx, (int) Math.floor(y[i]), cz + (tz - cz)); nz = z[i]; vz[i] = 0; }
                }
            }
        }
        x[i] = nx;
        z[i] = nz;
        node[i] = h;
        NavChunk c = nav.slots[h >>> NavWorld.IDX_BITS];
        int n = h & NavWorld.IDX_MASK;
        // Stand on the pile; bodies spread over its height so a heap reads as bodies on bodies.
        double frac = 0.55 + 0.45 * hash01(seed[i]);
        double target = c.y[n] - c.drop[n] / 16.0 + c.pile[n] * frac;
        if (y[i] > target + 0.01) {
            vy[i] -= (float) tune.gravity;
            y[i] = (float) Math.max(target, y[i] + vy[i]);
            if (y[i] <= target) vy[i] = 0;
        } else {
            vy[i] = 0;
            y[i] = (float) Math.min(target, y[i] + tune.climbSpeed);
        }
    }

    private int[] spaceBuf = new int[256];

    /**
     * R7 B1: one hard spacing pass. Bodies on one layer closer than 2 x bodyR move apart (half the overlap each, a held
     * body heldShare), so a crowd is shoulder to shoulder at most, never inside one another (the soft push alone, 0.06,
     * was walked straight through at 0.11-0.17 a tick). Bodies a layerGap or more apart in height (on a heap) don't
     * collide. No allocation.
     */
    private boolean space(boolean first) {
        final double wide = tune.bodyR * 2, layer = tune.layerGap;
        int[] buf = spaceBuf;
        // Later passes look only at bodies the pass before found in touch (most of a crowd isn't).
        if (first) {
            if (activeMark.length < size) activeMark = new boolean[Math.max(size, activeMark.length * 2)];
            java.util.Arrays.fill(activeMark, 0, size, true);
        }
        if (nextMark.length < activeMark.length) nextMark = new boolean[activeMark.length];
        java.util.Arrays.fill(nextMark, 0, size, false);
        boolean any = false;
        for (int i = 0; i < size; i++) {
            if (node[i] < 0 || !activeMark[i]) continue;
            boolean ni = narrowB[i];
            int n = hash.near(x[i], z[i], wide, buf);
            for (int k = 0; k < n; k++) {
                int j = buf[k];
                if (j == i || j < i && activeMark[j] || node[j] < 0) continue;
                boolean nar = ni || narrowB[j];
                if (Math.abs(y[i] - y[j]) >= layer) continue;
                double min = nar ? tune.squeeze * 2 : wide;
                double dx = x[i] - x[j], dz = z[i] - z[j], d2 = dx * dx + dz * dz;
                if (d2 >= min * min) continue;
                double ux, uz, over;
                if (d2 < 1e-8) {
                    double a = hash01(seed[i] ^ seed[j] * 31) * Math.PI * 2;
                    ux = Math.cos(a);
                    uz = Math.sin(a);
                    over = min;
                } else {
                    double d = Math.sqrt(d2);
                    ux = dx / d;
                    uz = dz / d;
                    over = min - d;
                }
                boolean oi = heaps.owned(i), oj = heaps.owned(j);
                if (oi && oj) continue;   // slotted and scripted bodies are placed by the heap
                double wi = oi ? 0 : stillUntil[i] > tick ? tune.heldShare : 0.5, wj = oj ? 0 : stillUntil[j] > tick ? tune.heldShare : 0.5;
                // What i can't take (a wall, a held node by a player) j takes, and the other way round.
                float bx = x[i], bz = z[i];
                shift(i, ux * over * wi, uz * over * wi);
                double left = over * wi - ((x[i] - bx) * ux + (z[i] - bz) * uz);
                double mj = over * wj + Math.max(0, left);
                bx = x[j]; bz = z[j];
                shift(j, -ux * mj, -uz * mj);
                left = mj + ((x[j] - bx) * ux + (z[j] - bz) * uz);
                if (left > 1e-3) shift(i, ux * left, uz * left);
                nextMark[i] = nextMark[j] = true;
                any = true;
            }
        }
        boolean[] t = activeMark;
        activeMark = nextMark;
        nextMark = t;
        return any;
    }

    private boolean[] activeMark = new boolean[256], nextMark = new boolean[256], narrowB = new boolean[256], nearP = new boolean[256];

    /**
     * A doorway or a one-wide alley: shut (or a climb) on both sides, east and west or north and south. Bodies squeeze
     * through these closer (tune.squeeze), shoulders turned, so a crowd still pours through a door.
     */
    private boolean narrow(int h) {
        NavChunk c = nav.slots[h >>> NavWorld.IDX_BITS];
        if (c == null) return false;
        int o = (h & NavWorld.IDX_MASK) * 8;
        return shut(c, o) && shut(c, o + 4) || shut(c, o + 2) && shut(c, o + 6);
    }

    private static boolean shut(NavChunk c, int link) {
        return c.linkNode[link] < 0 || c.linkDy[link] >= 2;
    }

    /** A node body i may be shoved onto: not one near a player another body already holds (taken), as for walking. */
    private int room(int i, int to) {
        return to >= 0 && taken(i, to) ? -1 : to;
    }

    /** step() for a shove: never up a climb (2+ blocks: a shove pushed bodies up through the wall's blocks). */
    private int shove(int i, int h, int dx, int dz) {
        int m = step(i, h, dx, dz);
        if (m < 0) return m;
        NavChunk c = nav.slots[h >>> NavWorld.IDX_BITS];
        return c.linkDy[(h & NavWorld.IDX_MASK) * 8 + dir(dx, dz)] >= 2 ? -1 : m;
    }

    /** Moves body i by (ax, az) along its nav links only: into a column it may step to, else sliding, else within its own. */
    void shift(int i, double ax, double az) {
        float nx = (float) (x[i] + ax), nz = (float) (z[i] + az);
        int cx = (int) Math.floor(x[i]), cz = (int) Math.floor(z[i]);
        int tx = (int) Math.floor(nx), tz = (int) Math.floor(nz);
        if (tx == cx && tz == cz) { x[i] = nx; z[i] = nz; return; }
        int h = node[i];
        int to = room(i, shove(i, h, tx - cx, tz - cz));
        if (to >= 0) { x[i] = nx; z[i] = nz; node[i] = to; return; }
        int toX = tx != cx ? room(i, shove(i, h, tx - cx, 0)) : -2;
        if (toX >= 0) {
            x[i] = nx;
            z[i] = inside(nz, cz);
            node[i] = toX;
            return;
        }
        int toZ = tz != cz ? room(i, shove(i, h, 0, tz - cz)) : -2;
        if (toZ >= 0) {
            z[i] = nz;
            x[i] = inside(nx, cx);
            node[i] = toZ;
            return;
        }
        // Shut both ways (a wall, or near a player a held node): as far as its own column goes.
        x[i] = inside(nx, cx);
        z[i] = inside(nz, cz);
    }

    /** v kept inside column c (a hair off its edges). */
    private static float inside(float v, int c) {
        return Math.max(c + 0.02f, Math.min(c + 0.98f, v));
    }

    private static final int CRESTING = -3;

    /**
     * step(), but a hunting body taking an open climb (2+ blocks) crests the wall instead (HordeHeaps.crest: scripted
     * up and over, never through the top block): CRESTING then, and the body doesn't move this tick. A diagonal climb
     * reads as shut (the slide tries the straight ones).
     */
    private int climb(int i, int h, int dx, int dz) {
        int m = step(i, h, dx, dz);
        if (m < 0 || !heapRoles) return m;
        int d = dir(dx, dz);
        NavChunk c = nav.slots[h >>> NavWorld.IDX_BITS];
        if (c.linkDy[(h & NavWorld.IDX_MASK) * 8 + d] < 2) return m;
        // Only hunters go over walls (an idle body used to rise up through the wall's blocks here).
        if (state[i] != CHASE) return -1;
        return heaps.crest(i, h, d, m) ? CRESTING : -1;
    }

    /** The node reached stepping (dx,dz) columns from node h, or -1 when that link is shut for this agent. */
    int step(int i, int h, int dx, int dz) {
        int d = dir(dx, dz);
        if (d < 0) return -1;
        NavChunk c = nav.slots[h >>> NavWorld.IDX_BITS];
        int n = h & NavWorld.IDX_MASK;
        int m = c.linkNode[n * 8 + d];
        if (m < 0) return -1;
        short dy = c.linkDy[n * 8 + d];
        if (dy >= 2) {
            // A climb: open only once the pile here (plus a step) reaches the top.
            double top = c.y[n] + c.pile[n] + 1.0;
            if (top < c.y[n] + dy) return -1;
        } else if (dy == 1 && y[i] < c.y[n] - c.drop[n] / 16.0 - 0.2) {
            return -1;
        }
        return m;
    }

    private void push(int bx, int by, int bz) {
        long p = pack(bx, by, bz);
        int v = pushes.get(p);
        if (v < 0) {
            pushes.put(p, 1);
            if (pushN == pushKeys.length) pushKeys = Arrays.copyOf(pushKeys, pushN * 2);
            pushKeys[pushN++] = p;
        } else {
            pushes.put(p, v + 1);
        }
    }

    static int dir(int dx, int dz) {
        for (int d = 0; d < 8; d++) if (NavWorld.DX[d] == dx && NavWorld.DZ[d] == dz) return d;
        return -1;
    }

    static double hash01(long v) {
        v ^= v >>> 33; v *= 0xff51afd7ed558ccdL; v ^= v >>> 33; v *= 0xc4ceb9fe1a85ec53L; v ^= v >>> 33;
        return (v >>> 11) * 0x1.0p-53;
    }

    /** Pile height (blocks) on the node under column (bx,bz) at about height by (for drawing). */
    public float pileAt(int bx, double by, int bz) {
        int h = nav.nodeAt(bx, by, bz);
        return h < 0 ? 0 : nav.pile(h);
    }
}
