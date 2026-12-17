package com.jams.relicforge.core.horde;

import java.util.Random;

/**
 * Runs the three tiers together (brief B) so cost follows what players can see:
 * <ul>
 *   <li><b>city field</b> ({@link CityField}): counts per city cell, far from everyone;</li>
 *   <li><b>flow tier</b> ({@link Horde}): within {@link HordeTuning#flowRadius} of a player the counts become agents,
 *   steered by one {@link FlowField} from all players and noises; past {@link HordeTuning#foldRadius} they fold back;</li>
 *   <li><b>entity tier</b>: within {@link HordeTuning#promoteRadius} agents are handed to the {@link Host} to become
 *   real infected entities (capped per player); the host hands them back with {@link #demote}.</li>
 * </ul>
 * Population is conserved exactly: city counts + agents + the host's live horde entities never changes except by
 * kills and deliberate regrowth. The game drives it once a tick; the offline sim and benchmark drive it too.
 */
public final class HordeDirector {
    /** What the game provides. */
    public interface Host {
        /** Makes a real entity for agent data; false if it can't (then the agent stays an agent). */
        boolean promote(float x, float y, float z, long seed, float hp, int player);

        /** The body seed for an agent first made at a spot, from a random one (the Bloom stamps its kind in it there). */
        default long bodySeed(int x, int y, int z, long raw) {
            return raw;
        }

        /** As above; {@code awake} says whether the body was hunting (a sleeper close by is made without a target). */
        default boolean promote(float x, float y, float z, long seed, float hp, int player, boolean awake) {
            return promote(x, y, z, seed, hp, player);
        }

        /** May a body appear standing here now? (By day the city keeps its crowd indoors: the host says which stands are.) */
        default boolean standOk(int x, int y, int z, boolean night) {
            return true;
        }

        /** Is a body appearing here out of every player's sight? (No one should watch a crowd step out of thin air.) */
        default boolean unseen(int x, int y, int z) {
            return true;
        }

        /** Live horde entities currently counted against player p (only used when the host doesn't {@link #reportsLive}). */
        int entitiesNear(int player);

        /** Whether the host reports its live Bloomed ({@link #live}) and hands them back on {@link #release}. */
        default boolean reportsLive() {
            return false;
        }

        /** Each live Bloomed: a handle, where it stands, whether it hunts, ticks since it was made. */
        default void live(LiveSink sink) {
        }

        /** Hand one back now (the host calls {@link HordeDirector#demote} with its body and removes it). */
        default boolean release(int handle) {
            return false;
        }

        /** As {@link #promote}, carrying the agent's facing (radians, atan2(z, x)) and id so the swap doesn't show. */
        default boolean promote(float x, float y, float z, long seed, float hp, int player, boolean awake, float face, int agentId) {
            return promote(x, y, z, seed, hp, player, awake);
        }

        /** A clear line from player p's eyes to the chest of a body standing at (x, y, z). */
        default boolean clearLine(int player, double x, double y, double z) {
            return true;
        }

        /** Ground height at (x, z) as the far crowd reads it (first free y over the top block), or FarFigures.UNLOADED. */
        default int groundAt(int x, int z) {
            return FarFigures.UNLOADED;
        }

        /** Under a roof (indoors). */
        default boolean roofed(int x, int y, int z) {
            return false;
        }

        interface LiveSink {
            void add(int handle, double x, double y, double z, boolean awake, int age);
        }

        /** May the nav be built for this chunk now (loaded, and within a city or a pursuit's reach)? */
        boolean navAllowed(int cx, int cz);
    }

    public final HordeTuning tune;
    public final NavWorld nav;
    public final FlowField field;
    public final Horde horde;
    public final CityField city;
    private final Host host;
    private final Random rng;
    private int tick;

    // Players this tick.
    private double[] px = new double[4], py = new double[4], pz = new double[4];
    private int players;
    // Noises (x, y, z, strength 0..1, ticks left).
    private double[] noise = new double[0];
    private int noises;

    /** Timings of the last tick, nanoseconds: nav upkeep, field slices, crowd step, tier moves. */
    public long nsNav, nsField, nsHorde, nsTiers;
    public int promotedTotal, foldedTotal, materializedTotal;

    public HordeDirector(HordeTerrain terrain, HordeTuning tune, Host host, long seed) {
        this.tune = tune;
        this.nav = new NavWorld(terrain);
        this.field = new FlowField(nav);
        this.horde = new Horde(nav, field, tune);
        this.city = new CityField();
        this.host = host;
        this.rng = new Random(seed);
    }

    public int tickCount() { return tick; }

    // Each player's look (unit vector) and velocity (blocks a tick), for swapping by sight.
    private double[] lx = new double[4], ly = new double[4], lz = new double[4], pvx = new double[4], pvz = new double[4];

    /** Where player p looks and how fast it moves; set after {@link #setPlayers} (a player with none looks nowhere). */
    public void setView(int p, double lookX, double lookY, double lookZ, double velX, double velZ) {
        if (p >= lx.length) return;
        lx[p] = lookX; ly[p] = lookY; lz[p] = lookZ; pvx[p] = velX; pvz[p] = velZ;
    }

    // How each player is sensed (N2): sight range multiplier (stance, light), how far their steps carry.
    private float[] sightMul = new float[4], hearR = new float[4];
    private double[] senseXyz = new double[12];

    /** Player p's stance as the Bloom senses it; set after {@link #setPlayers} (default: walking, in plain light). */
    public void setSense(int p, float sightMul, float stepRadius) {
        if (p >= this.sightMul.length) return;
        this.sightMul[p] = sightMul;
        hearR[p] = stepRadius;
    }

    public void setPlayers(double[] xyz, int n) {
        if (sightMul.length < n) { sightMul = new float[n * 2]; hearR = new float[n * 2]; }
        for (int i = 0; i < n; i++) { sightMul[i] = 1f; hearR[i] = 5f; }
        if (px.length < n) { px = new double[n * 2]; py = new double[n * 2]; pz = new double[n * 2]; }
        if (lx.length < n) {
            lx = new double[n * 2]; ly = new double[n * 2]; lz = new double[n * 2]; pvx = new double[n * 2]; pvz = new double[n * 2];
        }
        for (int i = 0; i < n; i++) { px[i] = xyz[i * 3]; py[i] = xyz[i * 3 + 1]; pz[i] = xyz[i * 3 + 2]; }
        players = n;
    }

    /** A loud event (gunfire, a blast, glass): hordes within radius come, it lasts {@code ticks}. */
    public void noise(double x, double y, double z, double radius, float strength, int ticks) {
        // Calm crowds (N1, N3): those the noise reaches along paths, within its radius times its strength, go to see;
        // further out, to twice its radius, heads turn.
        if (calm) { horde.hear(x, y, z, radius * strength); horde.stir(x, z, radius * 2); }
        if ((noises + 1) * 5 > noise.length) noise = java.util.Arrays.copyOf(noise, Math.max(20, noise.length * 2));
        int k = noises++ * 5;
        noise[k] = x; noise[k + 1] = y; noise[k + 2] = z; noise[k + 3] = strength; noise[k + 4] = ticks;
        city.noise(x, z, radius * 2, strength);
    }

    /** Total population: city + agents + host entities (the conservation check). */
    public long population(int hostEntities) {
        return city.total() + horde.size() + marching() + hostEntities;
    }

    /** An entity the host lets go (no players near, out of combat) becomes an agent again, or a city count. */
    public void demote(float x, float y, float z, long seed, float hp) {
        demote(x, y, z, seed, hp, Float.NaN, false);
    }

    /** As above, keeping its facing (radians, atan2(z, x); NaN for none) and whether it hunted. Returns the agent id or -1. */
    public int demote(float x, float y, float z, long seed, float hp, float face, boolean awake) {
        int id = horde.add(x, y, z, seed, hp);
        if (id < 0) { city.add(CityField.keyAt(x, z), 1); return -1; }
        if (!Float.isNaN(face)) horde.setFace(id, face);
        if (awake) horde.setState(id, Horde.CHASE);
        swapped.put(id, tick);
        return id;
    }

    /** Folds every agent back into the city (before saving or shutting down). */
    public void foldAll() {
        for (int i = horde.size() - 1; i >= 0; i--) {
            city.add(CityField.keyAt(horde.x(i), horde.z(i)), 1);
            horde.remove(horde.id(i));
        }
        for (March m : marches) city.add(CityField.keyAt(m.x, m.z), m.count);
        marches.clear();
    }

    private boolean calm;
    private boolean nightNow;

    /** City senses (see {@link Horde#setCalm}); calm crowds also give up a hunt past {@link HordeTuning#pursuitReach}. */
    public void setCalm(boolean c) {
        calm = c;
        horde.setCalm(c);
    }

    /**
     * A call answered (a district's pack or horde): wakes up to {@code count} idle bodies nearest (x,z) within the flow
     * tier, then brings the rest out of the nearest city cells, out of sight of every player, already hunting. Returns
     * how many answered (fewer when the city round here has run thin).
     */
    public int call(double x, double y, double z, int count) {
        return call(x, y, z, count, false);
    }

    /**
     * As above; {@code sweep}: they come to see (alerted toward x, z: a horde sweeping to where the alert came from,
     * N6) instead of hunting whoever is nearest.
     */
    public int call(double x, double y, double z, int count, boolean sweep) {
        int answered = 0;
        int n = horde.size();
        long[] idle = new long[n];
        int in = 0;
        for (int i = 0; i < n; i++) {
            byte st = horde.state(i);
            if (st == Horde.CHASE || st == Horde.LEASH) continue;
            double d = Math.hypot(horde.x(i) - x, horde.z(i) - z);
            if (d <= tune.flowRadius) idle[in++] = (long) (d * 16) << 32 | horde.id(i);
        }
        java.util.Arrays.sort(idle, 0, in);
        for (int k = 0; k < in && answered < count; k++) {
            if (sweep) horde.setAlert((int) idle[k], x, z);
            else horde.setState((int) idle[k], Horde.CHASE);
            answered++;
        }
        if (answered >= count || players == 0) return answered;
        // The rest from the city, nearest cells to the call first.
        long[] order = new long[city.cells()];
        int on = 0;
        for (int c = 0; c < city.cells(); c++) {
            if (city.countAt(c) == 0) continue;
            long k = city.keyOf(c);
            double cx = CityField.cellX(k) * CityField.CELL + CityField.CELL / 2.0, cz = CityField.cellZ(k) * CityField.CELL + CityField.CELL / 2.0;
            if (nearestPlayer(cx, cz, null) > tune.flowRadius) continue;
            order[on++] = (long) Math.hypot(cx - x, cz - z) << 32 | c;
        }
        java.util.Arrays.sort(order, 0, on);
        for (int o = 0; o < on && answered < count && horde.size() < tune.globalCap; o++) {
            int c = (int) order[o];
            long k = city.keyOf(c);
            int x0 = CityField.cellX(k) * CityField.CELL, z0 = CityField.cellZ(k) * CityField.CELL;
            while (answered < count && horde.size() < tune.globalCap) {
                int h = figureStand(k);
                if (h == WAIT) break;
                long raw = figRaw;
                if (h < 0) {
                    raw = rng.nextLong();
                    h = nav.anyStand(x0, z0, CityField.CELL, hh -> {
                        double dd = nearestPlayer(nav.x(hh) + 0.5, nav.z(hh) + 0.5, null);
                        return dd >= tune.appearMinDist && dd <= tune.flowRadius && host.unseen(nav.x(hh), nav.y(hh), nav.z(hh));
                    }, rng);
                }
                if (h < 0 || city.take(k, 1) == 0) break;
                int agent = horde.add(h, host.bodySeed(nav.x(h), nav.y(h), nav.z(h), raw));
                if (agent < 0) { city.add(k, 1); break; }
                if (sweep) horde.setAlert(agent, x, z);
                else horde.setState(agent, Horde.CHASE);
                materializedTotal++;
                answered++;
            }
        }
        if (answered < count) answered += march(x, z, count - answered, sweep);
        return answered;
    }

    // ---------------------------------------------------------------- marching groups (L5)

    /** A group on its way across the far tier: a count at a point, walking to a call. */
    public static final class March {
        public final int id;
        public int count;
        public double x, z;
        public final double tx, tz;
        /** Where it was at the last two sends to clients (every 10 ticks): clients draw it eased between them. */
        double sx, sz, ox, oz;
        final boolean sweep;

        March(int id, int count, double x, double z, double tx, double tz, boolean sweep) {
            this.id = id; this.count = count; this.x = x; this.z = z; this.tx = tx; this.tz = tz; this.sweep = sweep;
            sx = ox = x; sz = oz = z;
        }

        /** Heading, radians atan2(z, x). */
        public double heading() { return Math.atan2(tz - z, tx - x); }
    }

    private final java.util.ArrayList<March> marches = new java.util.ArrayList<>();
    private int marchIds;

    public java.util.List<March> marches() { return marches; }

    /** Bodies on the march (counted in neither the city nor the flow tier). */
    public long marching() {
        long t = 0;
        for (March m : marches) t += m.count;
        return t;
    }

    /** Sends up to {@code want} from city cells past the flow tier (nearest the call first, within marchReach) to (x, z). */
    private int march(double x, double z, int want, boolean sweep) {
        long[] order = new long[city.cells()];
        int on = 0;
        for (int c = 0; c < city.cells(); c++) {
            if (city.countAt(c) == 0) continue;
            long k = city.keyOf(c);
            double cx = CityField.cellX(k) * CityField.CELL + CityField.CELL / 2.0, cz = CityField.cellZ(k) * CityField.CELL + CityField.CELL / 2.0;
            double d = Math.hypot(cx - x, cz - z);
            if (d > tune.marchReach || nearestPlayer(cx, cz, null) <= tune.flowRadius) continue;
            order[on++] = (long) d << 32 | c;
        }
        java.util.Arrays.sort(order, 0, on);
        int sent = 0;
        for (int o = 0; o < on && sent < want; o++) {
            long k = city.keyOf((int) order[o]);
            int got = city.take(k, want - sent);
            if (got == 0) continue;
            marches.add(new March(++marchIds, got, CityField.cellX(k) * CityField.CELL + CityField.CELL / 2.0,
                    CityField.cellZ(k) * CityField.CELL + CityField.CELL / 2.0, x, z, sweep));
            sent += got;
        }
        return sent;
    }

    /**
     * Marches walk straight at their call (they are counts: walls don't stop what nobody sees); short of the flow
     * radius they step out as agents, a few at a time, out of sight; one that arrives, or runs out of players, settles
     * into the cell it stands in.
     */
    private void tickMarches() {
        if (marches.isEmpty()) return;
        double speed = nightNow ? tune.runSpeed * 0.8 : tune.walkMax;
        for (int i = marches.size() - 1; i >= 0; i--) {
            March m = marches.get(i);
            double dx = m.tx - m.x, dz = m.tz - m.z, d = Math.hypot(dx, dz);
            if (d > 1e-3) { double s = Math.min(d, speed); m.x += dx / d * s; m.z += dz / d * s; }
            if (tick % 10 == 0) { m.ox = m.sx; m.oz = m.sz; m.sx = m.x; m.sz = m.z; }
            if (tick % tune.marchEvery == 0 && players > 0 && horde.size() < tune.globalCap
                    && nearestPlayer(m.x, m.z, null) <= tune.flowRadius - tune.marchRelease) {
                for (int b = 0; b < tune.marchBatch && m.count > 0 && horde.size() < tune.globalCap; b++) {
                    // The column's last figure steps out where clients draw it (eased between the last two sends).
                    int h = -1;
                    long raw = rng.nextLong();
                    if (m.count <= FarFigures.MARCH_CAP) {
                        double[] p = FarFigures.marchPlace(m.id, m.count - 1, (m.sx + m.ox) / 2, (m.sz + m.oz) / 2, m.heading());
                        double dd = nearestPlayer(p[0], p[1], null);
                        if (dd > tune.flowRadius) break;
                        if (dd >= tune.appearMinDist) {
                            h = nav.anyStand((int) Math.floor(p[0]) - 2, (int) Math.floor(p[1]) - 2, 5, hh -> true, rng);
                            raw = FarFigures.rawSeed(FarFigures.marchHash(m.id, m.count - 1));
                        }
                    }
                    if (h < 0) h = nav.anyStand((int) Math.floor(m.x) - 12, (int) Math.floor(m.z) - 12, 24, hh -> {
                        double dd = nearestPlayer(nav.x(hh) + 0.5, nav.z(hh) + 0.5, null);
                        return dd >= tune.appearMinDist && dd <= tune.flowRadius && host.unseen(nav.x(hh), nav.y(hh), nav.z(hh));
                    }, rng);
                    if (h < 0) break;
                    int agent = horde.add(h, host.bodySeed(nav.x(h), nav.y(h), nav.z(h), raw));
                    if (agent < 0) break;
                    if (m.sweep) horde.setAlert(agent, m.tx, m.tz);
                    else horde.setState(agent, Horde.CHASE);
                    m.count--;
                    materializedTotal++;
                }
            }
            if (m.count <= 0) { marches.remove(i); continue; }
            if (d < 6 || players == 0) {
                city.add(CityField.keyAt(m.x, m.z), m.count);
                marches.remove(i);
            }
        }
    }

    /** Calm crowds: a hunt that runs past the city's pursuit reach gives up; back inside, the body is free again. */
    private void leash() {
        for (int i = 0; i < horde.size(); i++) {
            byte st = horde.state(i);
            if (st != Horde.CHASE && st != Horde.LEASH) continue;
            boolean inReach = city.withinReach(horde.x(i), horde.z(i), tune.pursuitReach);
            if (st == Horde.CHASE && !inReach) horde.setState(horde.id(i), Horde.LEASH);
            else if (st == Horde.LEASH && city.withinReach(horde.x(i), horde.z(i), CityField.CELL)) horde.setState(horde.id(i), Horde.WANDER);
        }
    }

    /** World time for idle activities (I1-I6); set before {@link #tick}. */
    public void setTime(long t) { horde.setTime(t); gameTime = t; }

    private long gameTime = -1;

    private long clock() { return gameTime >= 0 ? gameTime : tick; }

    // ---------------------------------------------------------------- far figure handoff

    /** Far figure spots per cell (as clients place them), when read, and whether every point could be read. */
    private final java.util.HashMap<Long, int[]> figSpots = new java.util.HashMap<>();
    private final java.util.HashMap<Long, Integer> figSpotsAt = new java.util.HashMap<>();
    /** Raw seed for the body made by the last {@link #figureStand} that found a figure. */
    private long figRaw;

    private int[] spotsOf(long k) {
        int[] sp = figSpots.get(k);
        Integer at = figSpotsAt.get(k);
        if (sp != null && (at == null || tick - at < 200)) return sp;
        boolean[] whole = {true};
        sp = FarFigures.spots(k, host::groundAt, whole);
        figSpots.put(k, sp);
        if (whole[0]) figSpotsAt.remove(k); else figSpotsAt.put(k, tick);
        return sp;
    }

    static final int NO_FIGURE = -2, WAIT = -3;

    /**
     * Taking one body out of cell k: if that hides one of its far figures (players see them out to 256 blocks), the
     * stand on that figure's own spot, so the walking body takes over right where it stood ({@link #figRaw} its seed);
     * -1 if no stand is there; {@link #NO_FIGURE} if no figure goes (or it is nearer than figures are drawn);
     * {@link #WAIT} if the figure that would go stands past the flow tier (take from this cell later).
     */
    private int figureStand(long k) {
        return figureStand(k, tune.appearMinDist, tune.flowRadius);
    }

    /** As above, for a figure between minD and maxD of the nearest player (nearer: NO_FIGURE, further: WAIT). */
    private int figureStand(long k, double minD, double maxD) {
        return figureStand(k, minD, maxD, city.count(k));
    }

    /** As above, for taking bodies until {@code lowest - 1} are left (the figure that hides then). */
    private int figureStand(long k, double minD, double maxD, int lowest) {
        int count = city.count(k);
        int before = FarFigures.shown(count, nightNow), after = FarFigures.shown(lowest - 1, nightNow);
        if (after >= before) return NO_FIGURE;
        double[] f = FarFigures.place(k, before - 1, spotsOf(k), nightNow, clock());
        if (f == null) return NO_FIGURE;
        double dd = nearestPlayer(f[0], f[2], null);
        if (dd < minD) return NO_FIGURE;
        if (dd > maxD) return WAIT;
        figRaw = FarFigures.rawSeed(FarFigures.hash(k, before - 1));
        return standNear(f[0], f[1], f[2]);
    }

    public long figureHandoffs, figureEvictions;

    /**
     * Far figures a player is walking up to (within figureReach) always become walking bodies before they are lost
     * from view (clients draw them down to 24 blocks): every 5 ticks, on their own spots, the local cap notwithstanding
     * (the furthest idle body of that player's crowd folds back into the count to make room).
     */
    private void figurePass() {
        if (players == 0 || city.cells() == 0) return;
        int[] who = {0};
        int[] local = null;
        for (int c = 0; c < city.cells(); c++) {
            if (city.countAt(c) == 0) continue;
            long k = city.keyOf(c);
            double cx = CityField.cellX(k) * CityField.CELL + CityField.CELL / 2.0, cz = CityField.cellZ(k) * CityField.CELL + CityField.CELL / 2.0;
            if (nearestPlayer(cx, cz, null) > tune.figureReach + 24) continue;
            int x0 = CityField.cellX(k) * CityField.CELL, z0 = CityField.cellZ(k) * CityField.CELL;
            for (int m = 0; m < 4 && city.count(k) > 0; m++) {
                // By day only a tenth stand outside: hiding one figure takes the indoor bodies that go with it too
                // (they step out as sleepers indoors, out of sight, as the walking crowd's own would).
                int count = city.count(k), before = FarFigures.shown(count, nightNow), c2 = count - 1;
                while (c2 > 0 && FarFigures.shown(c2, nightNow) >= before) c2--;
                int extra = count - 1 - c2;
                int h = figureStand(k, tune.figureMin, tune.figureReach, c2 + 1);
                if (h < 0) break;
                long raw = figRaw;
                int[] extras = new int[extra];
                boolean ok = true;
                for (int e = 0; e < extra && ok; e++) {
                    extras[e] = nav.anyStand(x0, z0, CityField.CELL, hh -> host.standOk(nav.x(hh), nav.y(hh), nav.z(hh), nightNow)
                            && host.unseen(nav.x(hh), nav.y(hh), nav.z(hh)), rng);
                    ok = extras[e] >= 0;
                }
                if (!ok) break;
                nearestPlayer(nav.x(h) + 0.5, nav.z(h) + 0.5, who);
                if (local == null) {
                    local = new int[players];
                    int[] w = {0};
                    for (int i = 0; i < horde.size(); i++) if (nearestPlayer(horde.x(i), horde.z(i), w) <= tune.flowRadius) local[w[0]]++;
                }
                boolean room = true;
                // Room for the figure's own body (the indoor sleepers with it may run past the local cap: they lie still).
                while (room && (local[who[0]] + 1 > tune.localCap || horde.size() + 1 > tune.globalCap)) {
                    room = evict(who[0]);
                    if (room) local[who[0]]--;
                }
                if (!room) break;
                int got = city.take(k, 1 + extra);
                if (got < 1 + extra) { city.add(k, got); break; }
                int made = 0;
                if (horde.add(h, host.bodySeed(nav.x(h), nav.y(h), nav.z(h), raw)) >= 0) made++;
                else city.add(k, 1);
                for (int e : extras) {
                    if (horde.add(e, host.bodySeed(nav.x(e), nav.y(e), nav.z(e), rng.nextLong())) >= 0) made++;
                    else city.add(k, 1);
                }
                local[who[0]] += made;
                materializedTotal += made;
                figureHandoffs++;
            }
        }
    }

    /** Folds player p's furthest crowd body past figureReach + 16 (an idle one first) back into the count; false if none. */
    private boolean evict(int p) {
        int best = -1;
        double bd = -1;
        int[] w = {0};
        for (int i = 0; i < horde.size(); i++) {
            byte st = horde.state(i);
            double d = nearestPlayer(horde.x(i), horde.z(i), w);
            if (w[0] != p || d <= tune.figureReach + 16) continue;
            double score = d + (st == Horde.CHASE || st == Horde.ALERT ? 0 : 1000);
            if (score > bd) { bd = score; best = i; }
        }
        if (best < 0) return false;
        city.add(CityField.keyAt(horde.x(best), horde.z(best)), 1);
        horde.remove(horde.id(best));
        figureEvictions++;
        return true;
    }

    /** A stand at or next to a point (within 2 blocks across, 2 up or down), or -1. */
    private int standNear(double x, double y, double z) {
        int h = nav.nodeAt((int) Math.floor(x), y, (int) Math.floor(z));
        if (h >= 0) return h;
        return nav.anyStand((int) Math.floor(x) - 2, (int) Math.floor(z) - 2, 5, hh -> Math.abs(nav.y(hh) - y) <= 2, rng);
    }

    public void tick(double night) {
        tick++;
        nightNow = night >= 0.5;
        long t0 = System.nanoTime();
        nav.setClock(tick);
        upkeepNav();
        long t1 = System.nanoTime();
        upkeepField();
        long t2 = System.nanoTime();
        horde.setResting(night < 0.5);
        horde.setNight(night >= 0.5);
        if (senseXyz.length < players * 3) senseXyz = new double[players * 6];
        for (int p = 0; p < players; p++) { senseXyz[p * 3] = px[p]; senseXyz[p * 3 + 1] = py[p]; senseXyz[p * 3 + 2] = pz[p]; }
        horde.setSenses(players, senseXyz, sightMul, hearR);
        horde.tick();
        long t3 = System.nanoTime();
        tickMarches();
        if (tick % 20 == 0) { fold(); materialize(); if (calm) leash(); }
        if (tick % 5 == 0) { promote(); figurePass(); }
        if (tick % 100 == 0) city.drift(night, rng);
        for (int k = 0; k < noises; k++) {
            if (--noise[k * 5 + 4] <= 0) {
                System.arraycopy(noise, (noises - 1) * 5, noise, k * 5, 5);
                noises--;
                k--;
            }
        }
        long t4 = System.nanoTime();
        nsNav = t1 - t0; nsField = t2 - t1; nsHorde = t3 - t2; nsTiers = t4 - t3;
    }

    // ---------------------------------------------------------------- nav

    private void upkeepNav() {
        int r = tune.navRadiusChunks;
        long end = System.nanoTime() + (long) (tune.navBudgetMs * 1e6);
        // Edits first (a wall a player just built matters more than ground further out), then missing chunks,
        // nearest ring first round each player. At least one build a tick so the nav always makes progress.
        int done = 0;
        while (nav.dirtyCount() > 0 && (done == 0 || System.nanoTime() < end)) { nav.rebuildDirty(1); done++; }
        boolean out = false;
        for (int ring = 0; ring <= r && !out; ring++)
            for (int p = 0; p < players && !out; p++) {
                int pcx = (int) Math.floor(px[p]) >> 4, pcz = (int) Math.floor(pz[p]) >> 4;
                for (int dx = -ring; dx <= ring && !out; dx++)
                    for (int dz = -ring; dz <= ring && !out; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                        int cx = pcx + dx, cz = pcz + dz;
                        if (nav.has(cx, cz) || !host.navAllowed(cx, cz)) continue;
                        if (done > 0 && System.nanoTime() >= end) { out = true; break; }
                        nav.build(cx, cz);
                        done++;
                    }
            }
        if (tick % 40 == 0) {
            for (long k : nav.keys()) {
                int cx = (int) (k >> 32), cz = (int) k;
                boolean keep = false;
                for (int p = 0; p < players && !keep; p++) {
                    int pcx = (int) Math.floor(px[p]) >> 4, pcz = (int) Math.floor(pz[p]) >> 4;
                    keep = Math.max(Math.abs(cx - pcx), Math.abs(cz - pcz)) <= r + 2;
                }
                if (!keep || !host.navAllowed(cx, cz)) nav.remove(cx, cz);
            }
            nav.trimSnaps();
        }
    }

    // ---------------------------------------------------------------- field

    private int[] srcH = new int[8], srcC = new int[8];
    private int lastFieldStart = -1000, lastFieldBuild = -1000, lastTopo = -1, lastSrcN = -1;
    private int[] lastSrcH = new int[8], lastSrcC = new int[8];
    /** Field builds skipped because nothing they read had changed (stats). */
    public long fieldReused;

    private void upkeepField() {
        if (!field.running() && tick - lastFieldStart >= tune.fieldEvery) {
            int n = 0;
            for (int p = 0; p < players; p++) {
                int h = nav.nodeAt((int) Math.floor(px[p]), py[p], (int) Math.floor(pz[p]));
                if (h < 0) continue;
                if (n == srcH.length) { srcH = java.util.Arrays.copyOf(srcH, n * 2); srcC = java.util.Arrays.copyOf(srcC, n * 2); }
                srcH[n] = h; srcC[n++] = 0;
            }
            for (int k = 0; k < noises; k++) {
                int h = nav.nodeAt((int) Math.floor(noise[k * 5]), noise[k * 5 + 1], (int) Math.floor(noise[k * 5 + 2]));
                if (h < 0) continue;
                if (n == srcH.length) { srcH = java.util.Arrays.copyOf(srcH, n * 2); srcC = java.util.Arrays.copyOf(srcC, n * 2); }
                // A noise competes with players: louder noise starts nearer to "zero" (but a player beside you still wins).
                srcH[n] = h; srcC[n++] = (int) (tune.noiseLead * (1 - noise[k * 5 + 3]));
            }
            // The field depends only on its sources and the nav's links: with neither changed since the last build,
            // that build still holds (Spark 2026-12-17: 1.2 ms every tick was spent rebuilding the same field).
            int topo = nav.topology();
            boolean same = n == lastSrcN && topo == lastTopo && tick - lastFieldBuild < tune.fieldEvery * 10L;
            for (int i = 0; same && i < n; i++) same = srcH[i] == lastSrcH[i] && srcC[i] == lastSrcC[i];
            if (same) {
                fieldReused++;
                lastFieldStart = tick;
            } else {
                field.start(srcH, srcC, n, tune.fieldMaxCost);
                lastFieldStart = tick;
                lastFieldBuild = tick;
                lastTopo = topo;
                lastSrcN = n;
                if (lastSrcH.length < n) { lastSrcH = new int[srcH.length]; lastSrcC = new int[srcH.length]; }
                System.arraycopy(srcH, 0, lastSrcH, 0, n);
                System.arraycopy(srcC, 0, lastSrcC, 0, n);
            }
        }
        field.runFor((long) (tune.fieldBudgetMs * 1e6));
    }

    // ---------------------------------------------------------------- tiers

    private double nearestPlayer(double x, double z, int[] who) {
        double best = Double.MAX_VALUE;
        for (int p = 0; p < players; p++) {
            double d = (px[p] - x) * (px[p] - x) + (pz[p] - z) * (pz[p] - z);
            if (d < best) { best = d; if (who != null) who[0] = p; }
        }
        return Math.sqrt(best);
    }

    private void fold() {
        for (int i = horde.size() - 1; i >= 0; i--) {
            // Past the fold radius, or standing where the nav has gone (its chunk unloaded or left the city's reach):
            // a body with no ground under it can't move, so it goes back into the count rather than hang there.
            if (nearestPlayer(horde.x(i), horde.z(i), null) > tune.foldRadius || !horde.valid(i)) {
                city.add(CityField.keyAt(horde.x(i), horde.z(i)), 1);
                horde.remove(horde.id(i));
                foldedTotal++;
            }
        }
    }

    private void materialize() {
        if (players == 0) return;
        int[] local = new int[players];
        int[] who = {0};
        for (int i = 0; i < horde.size(); i++) {
            if (nearestPlayer(horde.x(i), horde.z(i), who) <= tune.flowRadius) local[who[0]]++;
        }
        // Nearest cells first, so the crowd a player meets is the one round them, not whichever cell is listed first.
        long[] order = new long[city.cells()];
        int on = 0;
        for (int c = 0; c < city.cells(); c++) {
            if (city.countAt(c) == 0) continue;
            long k = city.keyOf(c);
            double d = nearestPlayer(CityField.cellX(k) * CityField.CELL + CityField.CELL / 2.0,
                    CityField.cellZ(k) * CityField.CELL + CityField.CELL / 2.0, null);
            if (d <= tune.flowRadius) order[on++] = (long) d << 32 | c;
        }
        java.util.Arrays.sort(order, 0, on);
        for (int o = 0; o < on && horde.size() < tune.globalCap; o++) {
            int c = (int) order[o];
            long k = city.keyOf(c);
            double cx = CityField.cellX(k) * CityField.CELL + CityField.CELL / 2.0;
            double cz = CityField.cellZ(k) * CityField.CELL + CityField.CELL / 2.0;
            nearestPlayer(cx, cz, who);
            int room = Math.min(tune.localCap - local[who[0]], tune.globalCap - horde.size());
            if (room <= 0) continue;
            int want = Math.min(Math.min(city.countAt(c), tune.cellBatch), room);
            int x0 = CityField.cellX(k) * CityField.CELL, z0 = CityField.cellZ(k) * CityField.CELL;
            for (int m = 0; m < want; m++) {
                int h = figureStand(k);
                if (h == WAIT) break;
                long raw = figRaw;
                if (h < 0) {
                    raw = rng.nextLong();
                    h = nav.anyStand(x0, z0, CityField.CELL, hh -> {
                        double dd = nearestPlayer(nav.x(hh) + 0.5, nav.z(hh) + 0.5, null);
                        return dd >= tune.appearMinDist && dd <= tune.flowRadius
                                && host.standOk(nav.x(hh), nav.y(hh), nav.z(hh), nightNow) && host.unseen(nav.x(hh), nav.y(hh), nav.z(hh));
                    }, rng);
                }
                if (h < 0) break;
                if (city.take(k, 1) == 0) break;
                if (horde.add(h, host.bodySeed(nav.x(h), nav.y(h), nav.z(h), raw)) < 0) { city.add(k, 1); break; }
                local[who[0]]++;
                materializedTotal++;
            }
        }
    }

    private void promote() {
        if (players == 0) return;
        if (host.reportsLive()) { swap(); return; }
        int[] room = new int[players];
        for (int p = 0; p < players; p++) room[p] = tune.entityCap - host.entitiesNear(p);
        int[] who = {0};
        // Nearest first: gather candidates with their distance.
        int n = horde.size();
        long[] cand = new long[n];
        int cn = 0;
        for (int i = 0; i < n; i++) {
            double d = nearestPlayer(horde.x(i), horde.z(i), who);
            if (d <= tune.promoteRadius && room[who[0]] > 0)
                cand[cn++] = (long) (d * 1000) << 32 | horde.id(i);
        }
        java.util.Arrays.sort(cand, 0, cn);
        for (int k = 0; k < cn; k++) {
            int agent = (int) cand[k];
            int i = horde.index(agent);
            if (i < 0) continue;
            nearestPlayer(horde.x(i), horde.z(i), who);
            if (room[who[0]] <= 0) continue;
            if (host.promote(horde.x(i), horde.y(i), horde.z(i), horde.seed(i), horde.hp(i), who[0], horde.state(i) == Horde.CHASE,
                    horde.face(i), agent)) {
                horde.remove(agent);
                room[who[0]]--;
                promotedTotal++;
            }
        }
    }

    // ---------------------------------------------------------------- swapping by sight (S1-S6 A)

    /** Swap counts since start: promotes, demotes, of those out of every player's view, cover waits, forced promotes. */
    public long swapPromotes, swapDemotes, swapHidden, swapWaits, swapForced;
    /** Agent id -> tick it last changed kind (an agent made from a Bloomed). */
    private final java.util.HashMap<Integer, Integer> swapped = new java.util.HashMap<>();
    /** Agent id -> tick it started waiting for cover. */
    private final java.util.HashMap<Integer, Integer> coverSince = new java.util.HashMap<>();
    /** (body key, player) -> tick << 1 | clear: line-of-sight results, kept 10 ticks. */
    private final java.util.HashMap<Long, Integer> sight = new java.util.HashMap<>();
    private int sightLeft;
    // Scratch for one pass.
    private double[] qx = new double[4], qz = new double[4];

    /** One body's standing for a Bloomed slot (lower score = more deserving). */
    private static final class Rank {
        boolean live, forced, seen, keepSeen, awake, touch, buried;
        int handle, player, age, fd = FlowField.UNKNOWN;
        double score, x, z;
    }

    /** Each hunting Bloomed's path distance at the last pass (tenths), to tell whether it is still gaining. */
    private java.util.HashMap<Integer, Integer> leadFd = new java.util.HashMap<>();
    public long frontHolds, frontBuried;
    /** Hand-backs by why: over the ceiling, seen past keepInView, out of sight (buried ones are frontBuried). */
    public long releaseOver, releaseSeenFar, releaseHidden;
    private int[] seenReleaseAt = new int[4];
    private java.util.HashMap<Integer, Integer> buriedPasses = new java.util.HashMap<>();
    private int[] buriedLast = new int[4];

    /**
     * Keeps the full Bloomed at the front of a hunting pack: crowd bodies level with or ahead of a hunting Bloomed that is
     * still closing in are held back (they would run past a body that starts from a standstill and steps round
     * obstacles); a Bloomed already buried in the pack (enough hunters a block or more ahead of it close by) may go back
     * even in view, the crowd round it covering the swap, and gives its place to one at the front.
     */
    private void front(java.util.List<Rank> all) {
        java.util.HashMap<Integer, Integer> next = new java.util.HashMap<>(), nextBuried = new java.util.HashMap<>();
        if (buriedLast.length < players) buriedLast = java.util.Arrays.copyOf(buriedLast, players * 2);
        int n = horde.size();
        int[] fdA = null;
        for (Rank r : all) {
            if (!r.live || !r.awake || r.player < 0 || r.fd == FlowField.UNKNOWN) continue;
            if (fdA == null) {
                fdA = new int[n];
                for (int i = 0; i < n; i++)
                    fdA[i] = horde.state(i) == Horde.CHASE && horde.node(i) >= 0 ? field.dist(horde.node(i)) : FlowField.UNKNOWN;
            }
            Integer prev = leadFd.get(r.handle);
            next.put(r.handle, r.fd);
            boolean gaining = prev == null || r.fd < prev;
            double reach = Math.max(tune.frontReach, tune.buriedReach);
            int ahead = 0;
            for (int i = 0; i < n; i++) {
                if (fdA[i] == FlowField.UNKNOWN) continue;
                double dx = horde.x(i) - r.x, dz = horde.z(i) - r.z, d2 = dx * dx + dz * dz;
                if (d2 > reach * reach) continue;
                if (gaining && d2 <= tune.frontReach * tune.frontReach && fdA[i] <= r.fd + tune.frontMargin * 10) {
                    horde.hold(i, 6);
                    frontHolds++;
                }
                if (d2 <= tune.buriedReach * tune.buriedReach && fdA[i] < r.fd - 10) ahead++;
            }
            // Buried only if it stays so for a while, is no fresh body, isn't right by the player (there everyone is "level"
            // round them), and one at a time per player: otherwise the pack's own jostling swaps bodies back and forth.
            int passes = ahead >= tune.buriedCount ? buriedPasses.getOrDefault(r.handle, 0) + 1 : 0;
            if (passes > 0) nextBuried.put(r.handle, passes);
            double toPlayer = Math.hypot(r.x - px[r.player], r.z - pz[r.player]);
            if (passes >= tune.buriedPassesNeeded && r.age >= tune.buriedAge && toPlayer >= tune.buriedMinDist
                    && tick - buriedLast[r.player] >= tune.buriedEvery) {
                r.keepSeen = false;
                r.score += tune.buriedPenalty;
                r.buried = true;
                buriedLast[r.player] = tick;
            }
        }
        leadFd = next;
        buriedPasses = nextBuried;
    }

    /**
     * Picks which bodies near players are full Bloomed: scored by time to reach a player along the field (walls count),
     * in view, awake, sharing a building, with each player looked ahead along their movement; the best take each
     * player's {@link HordeTuning#entityCap} slots. A Bloomed no longer among them goes back out of sight only; a close
     * one in view waits a moment for cover before it swaps. Bodies keep what they became {@link HordeTuning#settleTicks}.
     */
    private void swap() {
        if (qx.length < players) { qx = new double[players * 2]; qz = new double[players * 2]; }
        for (int p = 0; p < players; p++) {
            double vx = pvx[p] * 20 * tune.leadSecs, vz = pvz[p] * 20 * tune.leadSecs, l = Math.hypot(vx, vz);
            if (l > tune.leadMax) { vx *= tune.leadMax / l; vz *= tune.leadMax / l; }
            qx[p] = px[p] + vx;
            qz[p] = pz[p] + vz;
        }
        sightLeft = tune.sightBudget;
        if (tick % 200 == 0) {
            sight.values().removeIf(v -> tick - (v >> 1) > 20);
            swapped.values().removeIf(v -> tick - v > tune.settleTicks);
            coverSince.keySet().removeIf(id -> horde.index(id) < 0);
        }
        java.util.ArrayList<Rank> all = new java.util.ArrayList<>();
        int[] lives = new int[players];
        host.live((handle, x, y, z, awake, age) -> {
            Rank r = rank(x, y, z, awake, tune.runSpeed, -1 - handle);
            if (r == null) {
                // No player anywhere near: it goes back (nobody can see it).
                r = new Rank();
                r.score = Double.MAX_VALUE;
                r.player = -1;
            } else lives[r.player]++;
            r.live = true;
            r.handle = handle;
            r.age = age;
            r.score -= tune.keepBonus;
            r.x = x; r.z = z; r.awake = awake;
            int hn = nav.nodeAt((int) Math.floor(x), y, (int) Math.floor(z));
            r.fd = hn < 0 ? FlowField.UNKNOWN : field.dist(hn);
            all.add(r);
        });
        for (int i = 0; i < horde.size(); i++) {
            int id = horde.id(i);
            Rank r = rank(horde.x(i), horde.y(i), horde.z(i), horde.state(i) == Horde.CHASE, horde.pace(i), id);
            if (r == null) continue;
            r.handle = id;
            all.add(r);
        }
        front(all);
        all.sort((a, b) -> a.forced != b.forced ? (a.forced ? -1 : 1) : Double.compare(a.score, b.score));
        int[] room = new int[players];
        java.util.Arrays.fill(room, tune.entityCap);
        java.util.ArrayList<Rank> in = new java.util.ArrayList<>(), out = new java.util.ArrayList<>();
        for (Rank r : all) {
            if (r.player >= 0 && (room[r.player] > 0 || r.forced && room[r.player] > -tune.forceExtra - (r.touch ? tune.touchExtra : 0))) { room[r.player]--; in.add(r); }
            else out.add(r);
        }
        // Hand back the Bloomed that lost their place, out of sight only, never fresh ones; past the hard ceiling (cap +
        // forceExtra) the worst go back even in view.
        for (int k = out.size() - 1; k >= 0; k--) {
            Rank r = out.get(k);
            boolean over = r.player >= 0 && lives[r.player] > tune.entityCap + tune.forceExtra + tune.touchExtra;
            if (!r.live || (r.keepSeen && !over) || r.forced || r.age < tune.releaseAge) continue;
            // A body someone can see goes back at most once every seenReleaseEvery ticks per player (unless over the
            // ceiling): the swap is meant to happen out of sight; in view it is a last resort, never a stream.
            if (r.seen && !over && r.player >= 0) {
                if (seenReleaseAt.length < players) seenReleaseAt = java.util.Arrays.copyOf(seenReleaseAt, players * 2);
                if (tick - seenReleaseAt[r.player] < tune.seenReleaseEvery) continue;
            }
            if (host.release(r.handle)) {
                swapDemotes++;
                if (r.seen && r.player >= 0) seenReleaseAt[r.player] = tick;
                if (over) releaseOver++; else if (r.buried) { } else if (r.seen) releaseSeenFar++; else releaseHidden++;
                if (r.buried) frontBuried++;
                if (!r.seen) swapHidden++;
                if (r.player >= 0) lives[r.player]--;
            }
        }
        // Make the agents that earned a place, as room frees.
        for (Rank r : in) {
            if (r.live) continue;
            int i = horde.index(r.handle);
            if (i < 0) continue;
            Integer was = swapped.get(r.handle);
            if (!r.forced && was != null && tick - was < tune.settleTicks) continue;
            // Within arm's reach a body is always a Bloomed (it can be hit and hits back), whatever the count.
            if (lives[r.player] >= tune.entityCap + (r.forced ? tune.forceExtra : 0) + (r.touch ? tune.touchExtra : 0)) continue;
            if (!r.forced && r.seen && near(i, r.player) < tune.coverRange) {
                int since = coverSince.computeIfAbsent(r.handle, k -> tick);
                if (tick - since < tune.coverWait) { swapWaits++; continue; }
            }
            if (host.promote(horde.x(i), horde.y(i), horde.z(i), horde.seed(i), horde.hp(i), r.player, horde.state(i) == Horde.CHASE,
                    horde.face(i), r.handle)) {
                horde.remove(r.handle);
                coverSince.remove(r.handle);
                lives[r.player]++;
                promotedTotal++;
                swapPromotes++;
                if (r.forced) swapForced++;
                if (!r.seen) swapHidden++;
            }
        }
    }

    /** Makes one agent a Bloomed now for player p (it was struck, or must be: arm's reach), whatever the count. */
    public boolean promoteNow(int agentId, int p) {
        int i = horde.index(agentId);
        if (i < 0 || p < 0 || p >= players) return false;
        if (!host.promote(horde.x(i), horde.y(i), horde.z(i), horde.seed(i), horde.hp(i), p, true, horde.face(i), agentId)) return false;
        horde.remove(agentId);
        coverSince.remove(agentId);
        promotedTotal++;
        swapPromotes++;
        swapForced++;
        return true;
    }

    private double near(int i, int p) {
        return Math.hypot(horde.x(i) - px[p], horde.z(i) - pz[p]);
    }

    /** A body's best standing over all players, or null if none is within {@link HordeTuning#swapRadius}. */
    private Rank rank(double x, double y, double z, boolean awake, double pace, int key) {
        boolean any = false;
        for (int p = 0; p < players && !any; p++)
            any = Math.min(Math.hypot(x - px[p], z - pz[p]), Math.hypot(x - qx[p], z - qz[p])) <= tune.swapRadius;
        if (!any) return null;
        int h = nav.nodeAt((int) Math.floor(x), y, (int) Math.floor(z));
        int fd = h < 0 ? FlowField.UNKNOWN : field.dist(h);
        int roofedHere = -1; // asked only when a player is close
        Rank best = null;
        for (int p = 0; p < players; p++) {
            double dx = x - px[p], dy = y - py[p], dz = z - pz[p];
            double e = Math.min(Math.sqrt(dx * dx + dz * dz), Math.hypot(x - qx[p], z - qz[p]));
            if (e > tune.swapRadius || Math.abs(dy) > tune.swapRadius) continue;
            // Path length: the field (walls, doors, floors) unless it reads less than the straight line (a noise
            // nearer than the player); unknown = far round.
            double path = fd == FlowField.UNKNOWN ? e * 2 + 16 : Math.max(e, fd / 10.0);
            double secs = path / Math.max(0.02, pace * 20) + (awake ? 0 : 8);
            boolean seen = false;
            double straight = Math.sqrt(dx * dx + dz * dz);
            if (straight <= tune.swapRadius) {
                double ex = dx, ey = dy + 1.5 - 1.62, ez = dz, l = Math.sqrt(ex * ex + ey * ey + ez * ez);
                if (l < 2 || (ex * lx[p] + ey * ly[p] + ez * lz[p]) / l >= 0.34) seen = clear(p, x, y, z, key);
            }
            double score = secs - (seen ? tune.viewBonus : 0);
            if (straight <= 24 && roofedHere < 0) roofedHere = host.roofed((int) Math.floor(x), (int) Math.floor(y + 1), (int) Math.floor(z)) ? 1 : 0;
            if (roofedHere == 1 && straight <= 24 && path < straight * 1.5 + 4
                    && host.roofed((int) Math.floor(px[p]), (int) Math.floor(py[p] + 1), (int) Math.floor(pz[p]))) score -= tune.buildingBonus;
            boolean touch = straight <= tune.touchRange && Math.abs(dy) < 3;
            boolean forced = touch || awake && (path <= tune.forcePath || secs <= tune.forceSecs);
            if (best == null) best = new Rank();
            else if (!(forced && !best.forced) && score >= best.score) {
                best.seen |= seen;
                best.keepSeen |= seen && straight <= tune.keepInView;
                continue;
            }
            boolean anySeen = best.seen | seen, keep = best.keepSeen | (seen && straight <= tune.keepInView);
            best.score = score;
            best.player = p;
            best.forced |= forced;
            best.touch |= touch;
            best.seen = anySeen;
            best.keepSeen = keep;
        }
        return best;
    }

    /** Line of sight from player p to a body, cached 10 ticks; past the pass's budget, the last answer (or not seen). */
    private boolean clear(int p, double x, double y, double z, int key) {
        long k = (long) key << 8 | p;
        Integer v = sight.get(k);
        if (v != null && (tick - (v >> 1) < 10 || sightLeft <= 0)) return (v & 1) != 0;
        if (sightLeft <= 0) return false;
        sightLeft--;
        boolean c = host.clearLine(p, x, y, z);
        sight.put(k, tick << 1 | (c ? 1 : 0));
        return c;
    }
}
