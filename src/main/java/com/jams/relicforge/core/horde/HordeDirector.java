package com.jams.relicforge.core.horde;

import java.util.Random;

/**
 * Runs the three tiers together (brief B) so cost follows what players can see:
 * <ul>
 *   <li><b>city field</b> ({@link CityField}): counts per city cell, far from everyone;</li>
 *   <li><b>flow tier</b> ({@link Horde}): within {@link HordeTuning#flowRadius} of a player the counts become agents,
 *   steered by one {@link FlowField} from all players and noises; past {@link HordeTuning#foldRadius} they fold back;</li>
 *   <li><b>entity tier</b> (horde rework W4): every body stays an agent; the host gives the nearest ones invisible hit
 *   proxies ({@link ProxyAssign}), and only the elite strains near a player become real entities ({@link #elitePass},
 *   capped per player); the host hands those back with {@link #demote}.</li>
 * </ul>
 * Population is conserved exactly: city counts + agents + the host's elites never changes except by kills and
 * deliberate regrowth. The game drives it once a tick; the offline sim and benchmark drive it too.
 */
public final class HordeDirector {
    /** What the game provides. */
    public interface Host {
        /** The body seed for an agent first made at a spot, from a random one (the Bloom stamps its kind in it there). */
        default long bodySeed(int x, int y, int z, long raw) {
            return raw;
        }

        /**
         * The kind a city cell's far figures are drawn as and step out as (R1): the top 16 bits of a body seed (BloomKind
         * 56-63, BloomSiteHint 48-55), the cell's most common, sent to clients with its count (FarCrowdPacket). A figure's
         * walking body gets exactly these bits over its own dress bits, so the takeover matches by construction.
         */
        default int cellStamp(long cellKey) {
            return 0;
        }

        /** May a body appear standing here now? (By day the city keeps its crowd indoors: the host says which stands are.) */
        default boolean standOk(int x, int y, int z, boolean night) {
            return true;
        }

        /** Is a body appearing here out of every player's sight? (No one should watch a crowd step out of thin air.) */
        default boolean unseen(int x, int y, int z) {
            return true;
        }

        /**
         * Makes an elite (a full Bloomed with its strain's signature moves, horde rework W4) for agent data, hunting
         * player p if {@code awake}; false if it can't (no room for an entity there, in plain view up close: it stays an
         * agent and tries again). {@code face} radians, atan2(z, x). The host hands it back with {@link #demote}.
         */
        default boolean elite(float x, float y, float z, long seed, float hp, int player, boolean awake, float face, int agentId) {
            return false;
        }

        /** Elites the host has out now counted against player p (nearest player), and in all. */
        default int elitesNear(int player) {
            return 0;
        }

        default int elites() {
            return 0;
        }

        /** Street height at (x, z) as the far crowd reads it (FarFigures.street within the nav band), or UNLOADED / NO_STAND. */
        /** As {@link #groundAt(int, int)}, the scan starting no higher than {@code top} (the street under a roof). */
        default int groundAt(int x, int z, int top) {
            int y = groundAt(x, z);
            return y > top && y != FarFigures.UNLOADED && y != FarFigures.NO_STAND ? FarFigures.NO_STAND : y;
        }

        default int groundAt(int x, int z) {
            return FarFigures.UNLOADED;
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
    /** Of nsTiers, the last elite pass (W4, every 5 ticks; 0 between). */
    public long nsElites;
    public int promotedTotal, foldedTotal, materializedTotal;
    /** Elites made and handed back since start. */
    public long elitesMade, elitesBack;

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

    // How each player is sensed (N2): sight range multiplier (stance, light), how far their steps carry.
    private float[] sightMul = new float[4], hearR = new float[4];
    private double[] senseXyz = new double[12];

    /** Player p's stance as the Bloom senses it; set after {@link #setPlayers} (default: walking, in plain light). */
    public void setSense(int p, float sightMul, float stepRadius) {
        if (p >= this.sightMul.length) return;
        this.sightMul[p] = sightMul;
        hearR[p] = stepRadius;
    }

    private double[] lookX = new double[4], lookZ = new double[4];
    private boolean[] hasLook = new boolean[4];

    /** Where player p looks (horizontal, any length); set after {@link #setPlayers}. Without it every way is in view. */
    public void setLook(int p, double lx, double lz) {
        if (p >= players) return;
        double l = Math.hypot(lx, lz);
        if (l < 1e-6) { hasLook[p] = false; return; }
        lookX[p] = lx / l; lookZ[p] = lz / l; hasLook[p] = true;
    }

    /** Whether (x, z) is within player p's view cone (no sight line: walls not counted). */
    boolean inView(int p, double x, double z, boolean unknown) {
        if (!hasLook[p]) return unknown;
        double dx = x - px[p], dz = z - pz[p], d = Math.hypot(dx, dz);
        return d < 1e-6 || (dx * lookX[p] + dz * lookZ[p]) / d >= tune.viewDot;
    }

    /** Whether a player within {@code within} looks toward (x, z); {@code unknown}: the answer for a player with no look set. */
    private boolean inAnyView(double x, double z, double within, boolean unknown) {
        for (int p = 0; p < players; p++) {
            double d = Math.hypot(x - px[p], z - pz[p]);
            if (d <= within && inView(p, x, z, unknown)) return true;
        }
        return false;
    }

    public void setPlayers(double[] xyz, int n) {
        if (hasLook.length < n) { lookX = new double[n * 2]; lookZ = new double[n * 2]; hasLook = new boolean[n * 2]; }
        java.util.Arrays.fill(hasLook, false);
        if (sightMul.length < n) { sightMul = new float[n * 2]; hearR = new float[n * 2]; }
        for (int i = 0; i < n; i++) { sightMul[i] = 1f; hearR[i] = 5f; }
        if (px.length < n) { px = new double[n * 2]; py = new double[n * 2]; pz = new double[n * 2]; }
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

    /** An elite the host lets go (no prey, no players near) becomes an agent again, or a city count. */
    public void demote(float x, float y, float z, long seed, float hp) {
        demote(x, y, z, seed, hp, Float.NaN, false);
    }

    /** As above, keeping its facing (radians, atan2(z, x); NaN for none) and whether it hunted. Returns the agent id or -1. */
    public int demote(float x, float y, float z, long seed, float hp, float face, boolean awake) {
        int id = horde.add(x, y, z, seed, hp);
        if (id < 0) { city.add(CityField.keyAt(x, z), 1); return -1; }
        if (!Float.isNaN(face)) horde.setFace(id, face);
        if (awake) horde.setState(id, Horde.CHASE);
        elitesBack++;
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
                if (h == WAIT || h == NO_STAND && !noStandGiveUp(k)) break;
                long raw = figRaw;
                boolean fig = h >= 0;
                if (h < 0) {
                    raw = rng.nextLong();
                    h = nav.anyStand(x0, z0, CityField.CELL, hh -> {
                        double dd = nearestPlayer(nav.x(hh) + 0.5, nav.z(hh) + 0.5, null);
                        return dd >= tune.appearMinDist && dd <= tune.flowRadius && host.unseen(nav.x(hh), nav.y(hh), nav.z(hh));
                    }, rng);
                }
                if (h < 0 || city.take(k, 1) == 0) break;
                int agent = horde.add(h, fig ? figureSeed(k, raw) : host.bodySeed(nav.x(h), nav.y(h), nav.z(h), raw));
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

    /** A cell's far figure spots as clients place them (x, y, z triples), for the probe command. */
    public int[] figureSpots(long k) {
        return spotsOf(k);
    }

    /** The body seed of a far figure of cell k stepping out: the cell's stamp (Host.cellStamp) over the figure's dress bits. */
    long figureSeed(long k, long raw) {
        return (raw & 0x0000_FFFF_FFFF_FFFFL) | (long) (host.cellStamp(k) & 0xFFFF) << 48;
    }

    /** Whether cell k's far figure spots were read whole (every point loaded). */
    public boolean figureSpotsWhole(long k) {
        spotsOf(k);
        return !figSpotsAt.containsKey(k);
    }

    /** Whether the crowd runs as by night now (far figures out on the streets, milling). */
    public boolean nightNow() {
        return nightNow;
    }

    /** The clock far figures mill by (game time, as clients read it). */
    public long figureClock() {
        return clock();
    }

    private int[] spotsOf(long k) {
        int[] sp = figSpots.get(k);
        Integer at = figSpotsAt.get(k);
        if (sp != null && (at == null || tick - at < 20)) return sp;
        boolean[] whole = {true};
        sp = FarFigures.spots(k, host::groundAt, whole);
        figSpots.put(k, sp);
        if (whole[0]) figSpotsAt.remove(k); else figSpotsAt.put(k, tick);
        return sp;
    }

    static final int NO_FIGURE = -2, WAIT = -3, NO_STAND = -4, NEAR = -5;

    /**
     * Taking one body out of cell k: if that hides one of its far figures (players see them out to 256 blocks), the
     * stand on that figure's own spot, so the walking body takes over right where it stood ({@link #figRaw} its seed);
     * {@link #NO_STAND} if no stand is there; {@link #NO_FIGURE} if no figure goes; {@link #NEAR} if it is nearer than
     * figures are drawn ({@link #figRaw} still its seed);
     * {@link #WAIT} if the figure that would go stands past the flow tier (take from this cell later).
     */
    private int figureStand(long k) {
        // R1: from figureMin, not appearMinDist: a figure 16-40 blocks off is drawn, so it steps out on its own spot
        // (it used to go, and its body came out somewhere else past 40: the figure seemed to vanish).
        return figureStand(k, tune.figureMin, tune.flowRadius);
    }

    /**
     * R1: a figure whose spot has no stand ({@link #NO_STAND}) keeps its place and is tried again, so it never vanishes
     * with its body coming out elsewhere; after figureNoStandWait ticks its cell lets the body out anywhere (a spot that
     * will never have a stand must not hold the cell back for good). True once that wait is over.
     */
    private boolean noStandGiveUp(long k) {
        figureNoStand++;
        // since << 32 | last try: the wait counts unbroken failure only (a spot tried long ago, before the nav there was
        // built, must not let the next try give up at once).
        Long v = noStandSince.get(k);
        long since = v == null ? tick : v >> 32, last = v == null ? tick : v & 0xFFFFFFFFL;
        if (tick - last > 30) since = tick;
        if (tick - since < tune.figureNoStandWait) { noStandSince.put(k, since << 32 | tick); return false; }
        noStandSince.remove(k);
        return true;
    }

    private final java.util.HashMap<Long, Long> noStandSince = new java.util.HashMap<>();
    /** Times a far figure's spot had no stand (kept and retried); for the stats line. */
    public long figureNoStand;

    /** As above, for a figure between minD and maxD of the nearest player (nearer: NEAR, further: WAIT). */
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
        figRaw = FarFigures.rawSeed(FarFigures.hash(k, before - 1));
        double dd = nearestPlayer(f[0], f[2], null);
        if (dd < minD) return NEAR;
        // VIEW (figurePass): out to figureView where a player looks, else only under minD (NEAR, out of sight).
        // By cell (figures leave a cell top index first, so a cell hands over whole): once its nearest edge is within
        // figureView, no figure in it is drawn nearer than that.
        if (maxD == VIEW) {
            double reach = tune.figureView + CityField.CELL * 1.5;
            maxD = cellWithin(k, tune.figureView) && inAnyView(f[0], f[2], reach, true) ? reach : minD;
        }
        if (dd > maxD) return WAIT;
        figX = f[0]; figZ = f[2];
        int h = standNear(f[0], f[1], f[2]);
        if (h >= 0 && !noStandSince.isEmpty()) noStandSince.remove(k);
        return h < 0 ? NO_STAND : h;
    }

    public long figureHandoffs, figureEvictions, figureOverCap;

    /** Whether some player stands within r of cell k's nearest edge. */
    private boolean cellWithin(long k, double r) {
        double x0 = CityField.cellX(k) * CityField.CELL, z0 = CityField.cellZ(k) * CityField.CELL;
        for (int p = 0; p < players; p++) {
            double dx = Math.max(0, Math.max(x0 - px[p], px[p] - (x0 + CityField.CELL)));
            double dz = Math.max(0, Math.max(z0 - pz[p], pz[p] - (z0 + CityField.CELL)));
            if (dx * dx + dz * dz <= r * r) return true;
        }
        return false;
    }
    static final double VIEW = -1;

    /**
     * Why cell k's next far figure is or isn't stepping out now (for /relicforge horde probe): what figurePass would
     * find for it. Reads only (figureStand's bookkeeping aside).
     */
    public String figureWhy(long k) {
        int count = city.count(k);
        if (count <= 0) return "cell empty";
        int before = FarFigures.shown(count, nightNow), c2 = count - 1;
        while (c2 > 0 && FarFigures.shown(c2, nightNow) >= before) c2--;
        double[] f = FarFigures.place(k, before - 1, spotsOf(k), nightNow, clock());
        if (f == null) return "no spots read";
        int[] who = {0};
        double dd = nearestPlayer(f[0], f[2], who);
        int h = figureStand(k, tune.figureMin, VIEW, c2 + 1);
        String what = h >= 0 ? "stand at " + nav.x(h) + " " + nav.y(h) + " " + nav.z(h)
                : h == NO_STAND ? "NO STAND near its spot (waits)" : h == NEAR ? "nearer than figureMin (steps out unseen)"
                : h == WAIT ? "past figureView in view, or figureMin behind (waits)" : "no figure goes";
        int local = 0;
        for (int i = 0; i < horde.size(); i++) {
            int[] w = {0};
            if (nearestPlayer(horde.x(i), horde.z(i), w) <= tune.flowRadius && w[0] == who[0]) local++;
        }
        return String.format("next out: figure %d at %.1f %.0f %.1f, %.0f blocks from a player: %s; that player's crowd %d of "
                        + "cap %d (+%d over), %d agents in all of %d; passes every 5 ticks: %d out, %d kept for no stand, %d over cap",
                before - 1, f[0], f[1], f[2], dd, what, local, tune.localCap, tune.figureExtra, horde.size(), tune.globalCap,
                figureHandoffs, figureNoStand, figureOverCap);
    }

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
            if (!cellWithin(k, Math.max(tune.figureView, tune.figureMin) + 8)) continue;
            int x0 = CityField.cellX(k) * CityField.CELL, z0 = CityField.cellZ(k) * CityField.CELL;
            // A cell handing over in view goes within a second or so (its figures are drawn until they step out).
            int perPass = nightNow && cellWithin(k, tune.figureView) ? 12 : 4;   // by day each figure brings its sleepers
            for (int m = 0; m < perPass && city.count(k) > 0; m++) {
                // By day only a tenth stand outside: hiding one figure takes the indoor bodies that go with it too
                // (they step out as sleepers indoors, out of sight, as the walking crowd's own would).
                int count = city.count(k), before = FarFigures.shown(count, nightNow), c2 = count - 1;
                while (c2 > 0 && FarFigures.shown(c2, nightNow) >= before) c2--;
                int extra = count - 1 - c2;
                int h = figureStand(k, tune.figureMin, VIEW, c2 + 1);
                if (h == NO_STAND && buildUnder(figX, figZ)) h = figureStand(k, tune.figureMin, VIEW, c2 + 1);
                if (h == NO_STAND) { figureNoStand++; break; }   // kept: tried again next pass
                if (h == NEAR) {
                    // The cell's top figure is nearer than clients draw figures: nobody sees it go, but it held back
                    // every figure under it (taken top down), so those stayed drawn as the player walked into them and
                    // vanished at the draw radius. Its body steps out out of sight in the cell instead.
                    h = nav.anyStand(x0, z0, CityField.CELL, hh -> host.unseen(nav.x(hh), nav.y(hh), nav.z(hh))
                            && nearestPlayer(nav.x(hh) + 0.5, nav.z(hh) + 0.5, null) >= tune.figureMin, rng);
                    if (h >= 0) figureNearOut++;
                }
                if (h < 0) break;
                long raw = figRaw;
                int[] extras = new int[extra];
                for (int e = 0; e < extra; e++) {
                    // Indoors and out of sight; a cell with no roof to hide under (R1: by day the figure then never
                    // stepped out and vanished as the player came up) takes any stand out of sight, then the figure's own.
                    extras[e] = nav.anyStand(x0, z0, CityField.CELL, hh -> host.standOk(nav.x(hh), nav.y(hh), nav.z(hh), nightNow)
                            && host.unseen(nav.x(hh), nav.y(hh), nav.z(hh)), rng);
                    if (extras[e] < 0)
                        extras[e] = nav.anyStand(x0, z0, CityField.CELL, hh -> host.unseen(nav.x(hh), nav.y(hh), nav.z(hh)), rng);
                    if (extras[e] < 0) extras[e] = h;
                }
                nearestPlayer(nav.x(h) + 0.5, nav.z(h) + 0.5, who);
                if (local == null) {
                    local = new int[players];
                    int[] w = {0};
                    for (int i = 0; i < horde.size(); i++) if (nearestPlayer(horde.x(i), horde.z(i), w) <= tune.flowRadius) local[w[0]]++;
                }
                boolean room = true;
                // Room for the figure's own body (the indoor sleepers with it may run past the local cap: they lie still).
                while (room && (local[who[0]] + 1 > tune.localCap || horde.size() + 1 > tune.globalCap)) {
                    room = evict(who[0], k);
                    if (room) local[who[0]]--;
                }
                // R1: a crowd all within reach has nothing to fold back; the figure still steps out, up to figureExtra past.
                if (!room && local[who[0]] + 1 <= tune.localCap + tune.figureExtra && horde.size() + 1 <= tune.globalCap + tune.figureExtra) {
                    room = true;
                    figureOverCap++;
                }
                if (!room) break;
                int got = city.take(k, 1 + extra);
                if (got < 1 + extra) { city.add(k, got); break; }
                int made = 0;
                int out = horde.add(h, figureSeed(k, raw));
                if (out >= 0) { made++; viewOut.put(out, tick); }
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
    private boolean evict(int p, long from) {
        int best = -1;
        double bd = -1;
        int[] w = {0};
        for (int i = 0; i < horde.size(); i++) {
            byte st = horde.state(i);
            double d = nearestPlayer(horde.x(i), horde.z(i), w);
            if (w[0] != p || d <= tune.figureReach + 16 || CityField.keyAt(horde.x(i), horde.z(i)) == from || kept(i)) continue;
            double score = d + (st == Horde.CHASE || st == Horde.ALERT ? 0 : 1000);
            if (score > bd) { bd = score; best = i; }
        }
        if (best < 0) {
            // A crowd all within reach (a dense city street, Jams's playtest 2026-12-19): the figure ran out of
            // figureExtra and stayed a statue. Fold back the furthest idle body 48+ blocks off that nobody can see.
            // Furthest first; at most 8 sight checks (each a ray) a call.
            long[] cand = new long[horde.size()];
            int nc = 0;
            for (int i = 0; i < horde.size(); i++) {
                byte st = horde.state(i);
                if (st == Horde.CHASE || st == Horde.ALERT) continue;
                double d = nearestPlayer(horde.x(i), horde.z(i), w);
                // Never into the cell the figure leaves: its count would not drop, and another figure would go.
                if (w[0] != p || d < 48 || CityField.keyAt(horde.x(i), horde.z(i)) == from || kept(i)) continue;
                cand[nc++] = (long) (d * 16) << 32 | i;
            }
            java.util.Arrays.sort(cand, 0, nc);
            for (int c = nc - 1; c >= Math.max(0, nc - 8) && best < 0; c--) {
                int i = (int) cand[c];
                if (host.unseen((int) Math.floor(horde.x(i)), (int) Math.floor(horde.y(i)), (int) Math.floor(horde.z(i)))) best = i;
            }
            if (best < 0) return false;
            figureEvictionsNear++;
        }
        inSight(best, 1);
        city.add(CityField.keyAt(horde.x(best), horde.z(best)), 1);
        horde.remove(horde.id(best));
        figureEvictions++;
        return true;
    }

    public long figureEvictionsNear;

    /** Bodies that stepped out of figures (agent id -> last tick a player looked their way): kept viewKeepTicks after. */
    private final java.util.HashMap<Integer, Integer> viewOut = new java.util.HashMap<>();   // core stays free of libraries (tools/horde_sim)

    /** Never folded back in a player's view, nor within viewKeepTicks of leaving it after stepping out of a figure. */
    private boolean kept(int i) {
        if (inAnyView(horde.x(i), horde.z(i), 128, false)) return true;
        int id = horde.id(i);
        Integer at = viewOut.get(id);
        return at != null && tick - at < tune.viewKeepTicks;
    }

    /** Every 20 ticks: the stepped-out bodies still in someone's view keep their time; gone ones leave the table. */
    private void upkeepViewOut() {
        if (viewOut.isEmpty()) return;
        var it = viewOut.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            int i = horde.index(e.getKey());
            if (i < 0 || tick - e.getValue() > tune.viewKeepTicks * 4) { it.remove(); continue; }
            if (inAnyView(horde.x(i), horde.z(i), 128, false)) e.setValue(tick);
        }
    }

    /**
     * Agents removed (folded back into a count) while a player could see them, by path: 0 fold (past foldRadius or no
     * nav under it), 1 figurePass eviction. A body in view is never removed by design; this says if one is.
     */
    public final long[] removedInSight = new long[2];

    private void inSight(int i, int path) {
        if (nearestPlayer(horde.x(i), horde.z(i), null) > 128) return;
        if (!host.unseen((int) Math.floor(horde.x(i)), (int) Math.floor(horde.y(i)), (int) Math.floor(horde.z(i)))) removedInSight[path]++;
    }

    /** Last figure place {@link #figureStand} looked at. */
    private double figX, figZ;
    public long figureNavBuilds, figureNearOut;

    /**
     * A figure walked up to before the nav round it was built (a player running in outpaces the nav budget) has no
     * stand under it and would vanish at figureMin instead of stepping out: build the chunks it may stand on now,
     * at most one a pass. True if one was built.
     */
    private boolean buildUnder(double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        for (int dz = -2; dz <= 2; dz += 2)
            for (int dx = -2; dx <= 2; dx += 2) {
                int cx = (bx + dx) >> 4, cz = (bz + dz) >> 4;
                if (nav.has(cx, cz) || !host.navAllowed(cx, cz)) continue;
                nav.build(cx, cz);
                figureNavBuilds++;
                return true;
            }
        return false;
    }

    /**
     * The stand nearest a point (within 2 blocks across, 2 up or down), or -1: the figure's own column first, then the
     * nearest column round it (R1: it used to pick one of the 25 at random, up to 2.8 blocks from where the figure stood).
     */
    private int standNear(double x, double y, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        int h = nav.nodeAt(bx, y, bz);
        if (h >= 0 && Math.abs(nav.y(h) - y) <= 2) return h;
        int best = -1;
        double bd = Double.MAX_VALUE;
        for (int dz = -2; dz <= 2; dz++)
            for (int dx = -2; dx <= 2; dx++) {
                if (dx == 0 && dz == 0) continue;
                int c = nav.nodeAt(bx + dx, y + 2, bz + dz);
                if (c < 0 || Math.abs(nav.y(c) - y) > 2) continue;
                double ex = bx + dx + 0.5 - x, ez = bz + dz + 0.5 - z, d = ex * ex + ez * ez;
                if (d < bd) { bd = d; best = c; }
            }
        return best;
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
        if (tick % 20 == 0) { fold(); materialize(); upkeepViewOut(); if (calm) leash(); }
        horde.setHuntCap(tune.huntCap * Math.max(1, players));
        nsElites = 0;
        if (tick % 5 == 0) {
            long e0 = System.nanoTime();
            elitePass();
            nsElites = System.nanoTime() - e0;
            figurePass();
        }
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
                inSight(i, 0);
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
                // Lead ruling 2026-12-20: the flow tier spends the count where players look (figureView), behind only under figureMin.
                int h = figureStand(k, tune.figureMin, VIEW);
                if (h == WAIT || h == NO_STAND && !noStandGiveUp(k)) break;
                long raw = figRaw;
                boolean fig = h >= 0;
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
                if (horde.add(h, fig ? figureSeed(k, raw) : host.bodySeed(nav.x(h), nav.y(h), nav.z(h), raw)) < 0) { city.add(k, 1); break; }
                local[who[0]]++;
                materializedTotal++;
            }
        }
    }

    // ---------------------------------------------------------------- elites (W4)

    /** Whether a body of this seed may become an elite: a Bulwark, Quillgunner or Ward grown to stage 2 or 3. */
    public static boolean eliteKind(long seed) {
        com.jams.relicforge.core.infected.BloomKind k = com.jams.relicforge.core.infected.BloomKind.of(seed);
        if (k.stage() < 2) return false;
        com.jams.relicforge.core.infected.BloomStrain s = k.strain();
        return s == com.jams.relicforge.core.infected.BloomStrain.BULWARK || s == com.jams.relicforge.core.infected.BloomStrain.QUILLGUNNER
                || s == com.jams.relicforge.core.infected.BloomStrain.WARD;
    }

    private long[] eliteCand = new long[16];
    private int[] eliteRoom = new int[4];
    private final int[] who1 = {0};

    /**
     * Every 5 ticks: awake (hunting or alerted) elite-kind bodies within {@link HordeTuning#eliteRadius} of a player
     * become elites while that player and the server have room, nearest first. Common strains never do.
     */
    void elitePass() {
        if (players == 0) return;
        int global = tune.eliteGlobalCap - host.elites();
        if (global <= 0) return;
        if (eliteRoom.length < players) eliteRoom = new int[players * 2];
        boolean any = false;
        for (int p = 0; p < players; p++) { eliteRoom[p] = tune.eliteCap - host.elitesNear(p); any |= eliteRoom[p] > 0; }
        if (!any) return;
        int n = horde.size(), c = 0;
        double r = tune.eliteRadius;
        for (int i = 0; i < n; i++) {
            byte st = horde.state(i);
            if (st != Horde.CHASE && st != Horde.ALERT) continue;
            if (!eliteKind(horde.seed(i))) continue;
            double d = nearestPlayer(horde.x(i), horde.z(i), who1);
            if (d > r || eliteRoom[who1[0]] <= 0) continue;
            if (c == eliteCand.length) eliteCand = java.util.Arrays.copyOf(eliteCand, c * 2);
            eliteCand[c++] = (long) (d * 1000) << 32 | horde.id(i);
        }
        if (c == 0) return;
        java.util.Arrays.sort(eliteCand, 0, c);
        for (int k = 0; k < c && global > 0; k++) {
            int agent = (int) eliteCand[k];
            int i = horde.index(agent);
            if (i < 0) continue;
            nearestPlayer(horde.x(i), horde.z(i), who1);
            int p = who1[0];
            if (eliteRoom[p] <= 0) continue;
            if (host.elite(horde.x(i), horde.y(i), horde.z(i), horde.seed(i), horde.hp(i), p, horde.state(i) == Horde.CHASE,
                    horde.face(i), agent)) {
                horde.remove(agent);
                eliteRoom[p]--;
                global--;
                promotedTotal++;
                elitesMade++;
            }
        }
    }
}
