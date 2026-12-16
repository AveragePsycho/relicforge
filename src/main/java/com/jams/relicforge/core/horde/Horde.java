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
    /** WANDER/REST: not hunting; CHASE: hunting down the field; LEASH: past the city's pursuit reach, gave up the chase. */
    public static final byte WANDER = 0, CHASE = 1, REST = 2, LEASH = 3;

    public final NavWorld nav;
    public final FlowField field;
    public final HordeTuning tune;
    private final AgentHash hash = new AgentHash();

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
    /** The game clock the idle activities are read on (the full Bloomed read the same one); the crowd's tick if unset. */
    private long time = -1;
    /** Milling groups: per region, the sum of members' x, z and their count (from the last tick). */
    private final java.util.HashMap<Long, double[]> mills = new java.util.HashMap<>(), millsNext = new java.util.HashMap<>();
    private final LongIntMap byId = new LongIntMap(512);
    private int nextId = 1;
    private int tick;
    private boolean resting;
    /** Indices shifted (add/remove) since the hash was built. */
    private boolean hashStale = true;

    // Nodes whose count was set this tick, and nodes with a pile (to update/decay).
    private int[] touched = new int[256];
    private int touchedN;
    private int[] piled = new int[256];
    private int piledN;
    private final LongIntMap piledSet = new LongIntMap(256);

    /** Blocked pushes into walls this tick, by block position (x,y,z packed) -> agent count. */
    private final LongIntMap pushes = new LongIntMap(64);
    private long[] pushKeys = new long[64];
    private int pushN;

    /** Deaths since the last drain: x, y, z, seed per entry. */
    private float[] deadPos = new float[48];
    private long[] deadSeed = new long[16];
    private int deadN;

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

    /** Wakes every body within {@code r} of a spot (a noise it heard, a call): they hunt. Returns how many woke. */
    public int wake(double px, double py, double pz, double r) {
        int n = 0;
        double r2 = r * r;
        for (int i = 0; i < size; i++) {
            if (state[i] == CHASE || state[i] == LEASH) continue;
            double dx = x[i] - px, dz = z[i] - pz;
            if (dx * dx + dz * dz <= r2 && Math.abs(y[i] - py) <= r) { state[i] = CHASE; n++; }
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
            curT[i] = tick + 80 + (int) (hash01(seed[i] * 5 + tick) * 120);
            curX[i] = (float) px;
            curZ[i] = (float) pz;
        }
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
        return add(nav.x(h) + 0.5f, nav.y(h), nav.z(h) + 0.5f, s, tune.health);
    }

    /** Adds an agent at a position (a demoted entity, a loaded save); -1 when no nav there. */
    public int add(float px, float py, float pz, long s, float health) {
        int h = nav.nodeAt((int) Math.floor(px), py, (int) Math.floor(pz));
        if (h < 0) return -1;
        if (size == x.length) grow();
        int i = size++;
        x[i] = px; y[i] = Math.max(py, nav.y(h)); z[i] = pz;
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
        node[i] = h;
        nodeVer[i] = nav.chunkOf(h).version;
        state[i] = WANDER;
        id[i] = nextId++;
        byId.put(id[i], i);
        hashStale = true;
        return id[i];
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
            curX[i] = curX[last]; curZ[i] = curZ[last]; face[i] = face[last]; goalWin[i] = goalWin[last]; curT[i] = curT[last];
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
    /** The way it faces (radians, turned at a capped rate). */
    public float face(int i) { return face[i]; }

    public void setTime(long t) { time = t; }

    private long now() { return time >= 0 ? time : tick; }
    public float hp(int i) { return hp[i]; }

    /** Its walking speed (blocks a tick) as it would move now (everyone runs at night). */
    public float pace(int i) { return night ? Math.max(speed[i], (float) tune.runSpeed) : speed[i]; }

    /** Turns one body to a facing at once (a Bloomed handed back keeps the way it faced). */
    public void setFace(int agentId, float f) {
        int i = byId.get(agentId);
        if (i >= 0) { face[i] = f; heading[i] = f; }
    }

    private void grow() {
        int n = x.length * 2;
        x = Arrays.copyOf(x, n); y = Arrays.copyOf(y, n); z = Arrays.copyOf(z, n);
        vx = Arrays.copyOf(vx, n); vz = Arrays.copyOf(vz, n); vy = Arrays.copyOf(vy, n);
        hp = Arrays.copyOf(hp, n); speed = Arrays.copyOf(speed, n); heading = Arrays.copyOf(heading, n);
        node = Arrays.copyOf(node, n); nodeVer = Arrays.copyOf(nodeVer, n); id = Arrays.copyOf(id, n);
        seed = Arrays.copyOf(seed, n); state = Arrays.copyOf(state, n);
        act = Arrays.copyOf(act, n); stage = Arrays.copyOf(stage, n); goalX = Arrays.copyOf(goalX, n); goalZ = Arrays.copyOf(goalZ, n);
        curX = Arrays.copyOf(curX, n); curZ = Arrays.copyOf(curZ, n); face = Arrays.copyOf(face, n);
        goalWin = Arrays.copyOf(goalWin, n); curT = Arrays.copyOf(curT, n);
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
                double tt = rayBox(ox, oy, oz, fdx, fdy, fdz, x[i] - 0.3, y[i], z[i] - 0.3, x[i] + 0.3, y[i] + 1.9, z[i] + 0.3);
                if (tt >= 0 && tt < bestT[0]) { bestT[0] = tt; best[0] = i; }
            });
        }
        return best[0] < 0 ? -1 : id[best[0]];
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

    /** Hurts an agent by id; a kill removes it and records a death (for a corpse). True on a kill. */
    public boolean hurt(int agentId, float amount) {
        int i = byId.get(agentId);
        if (i < 0) return false;
        hp[i] -= amount;
        if (hp[i] > 0) return false;
        if (deadN == deadSeed.length) {
            deadSeed = Arrays.copyOf(deadSeed, deadN * 2);
            deadPos = Arrays.copyOf(deadPos, deadN * 6);
        }
        deadPos[deadN * 3] = x[i]; deadPos[deadN * 3 + 1] = y[i]; deadPos[deadN * 3 + 2] = z[i];
        deadSeed[deadN++] = seed[i];
        removeAt(i);
        return true;
    }

    public interface DeathSink { void dead(float x, float y, float z, long seed); }

    /** Hands over and clears the deaths since the last call. */
    public void drainDeaths(DeathSink sink) {
        for (int k = 0; k < deadN; k++) sink.dead(deadPos[k * 3], deadPos[k * 3 + 1], deadPos[k * 3 + 2], deadSeed[k]);
        deadN = 0;
    }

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
        countCells();
        updatePiles();
        freshHash();
        // Milling groups: last tick's members per region, for drawing together.
        mills.clear();
        mills.putAll(millsNext);
        millsNext.clear();
        for (int i = 0; i < size; i++) steer(i);
        for (int i = 0; i < size; i++) move(i);
        hash.build(this);
    }

    /** Whether body i still stands on a live nav node (re-found after a rebuild); false once its chunk is gone. */
    boolean valid(int i) {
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
        // Listening: a faint sound, or a player at the edge of noticing (within curiousRange times the waking range).
        double lx = Double.NaN, lz = 0;
        if (curT[i] > tick) {
            lx = curX[i] - x[i];
            lz = curZ[i] - z[i];
        } else if (calm && state[i] != LEASH && dist != FlowField.UNKNOWN
                && dist <= (night ? tune.wakeNight : tune.wakeDay) * tune.curiousRange * 10) {
            for (int d = 0; d < 8; d++) {
                int m = c.linkNode[n * 8 + d];
                if (m < 0) continue;
                int md = field.dist(m);
                if (md == FlowField.UNKNOWN || md >= dist) continue;
                if (Double.isNaN(lx)) { lx = 0; lz = 0; }
                lx += UX[d];
                lz += UZ[d];
            }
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
            double wake = night ? tune.wakeNight : tune.wakeDay;
            chase = dist != FlowField.UNKNOWN && state[i] != LEASH && (state[i] == CHASE || dist <= wake * 10);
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
                double sp = night ? Math.max(speed[i], tune.runSpeed) : speed[i];
                wx = (ux * cs - uz * sn) * sp;
                wz = (ux * sn + uz * cs) * sp;
            }
            heading[i] = (float) Math.atan2(wz, wx);
            lookAt = heading[i];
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
        // Personal space.
        double[] sep = sepScratch;
        sep[0] = sep[1] = 0;
        final float xi = x[i], zi = z[i], yi = y[i];
        final double r = tune.radius * 2;
        hash.neighbours(this, i, j -> {
            double dx = xi - x[j], dz = zi - z[j];
            if (Math.abs(yi - y[j]) > 1.5) return;
            double d2 = dx * dx + dz * dz;
            if (d2 >= r * r) return;
            if (d2 < 1e-6) { dx = hash01(seed[i] ^ seed[j]) - 0.5; dz = hash01(seed[j] * 7 + seed[i]) - 0.5; d2 = 1e-3; }
            double d = Math.sqrt(d2), push = (r - d) / r;
            sep[0] += dx / d * push;
            sep[1] += dz / d * push;
        });
        wx += sep[0] * tune.separation;
        wz += sep[1] * tune.separation;
        vx[i] += (float) ((wx - vx[i]) * tune.accel);
        vz[i] += (float) ((wz - vz[i]) * tune.accel);
    }

    private final double[] sepScratch = new double[2];

    private void move(int i) {
        if (node[i] < 0) return;
        float nx = x[i] + vx[i], nz = z[i] + vz[i];
        int cx = (int) Math.floor(x[i]), cz = (int) Math.floor(z[i]);
        int tx = (int) Math.floor(nx), tz = (int) Math.floor(nz);
        int h = node[i];
        if (tx != cx || tz != cz) {
            int to = step(i, h, tx - cx, tz - cz);
            if (to >= 0) {
                h = to;
            } else {
                // Slide: keep whichever axis can still move.
                int toX = tx != cx ? step(i, h, tx - cx, 0) : -2;
                int toZ = tz != cz ? step(i, h, 0, tz - cz) : -2;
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
        double target = c.y[n] + c.pile[n] * frac;
        if (y[i] > target + 0.01) {
            vy[i] -= (float) tune.gravity;
            y[i] = (float) Math.max(target, y[i] + vy[i]);
            if (y[i] <= target) vy[i] = 0;
        } else {
            vy[i] = 0;
            y[i] = (float) Math.min(target, y[i] + tune.climbSpeed);
        }
    }

    /** The node reached stepping (dx,dz) columns from node h, or -1 when that link is shut for this agent. */
    private int step(int i, int h, int dx, int dz) {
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
        } else if (dy == 1 && y[i] < c.y[n] - 0.2) {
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
