package com.jams.relicforge.core.horde;

/**
 * Crowd agents fight (horde rework W5): a body hunting a player within reach winds up, lunges and lands a blow, grabs
 * when the crowd round its prey is thick, and waits out a recovery. Hits taken land where they land (head, trunk, an arm,
 * a leg), wear limbs off and knock bodies back along their nav links; deaths carry their killer. Viewers learn of all of
 * it through {@link #log} ({@link AgentEvents} types), which the host sends on.
 *
 * <p>Fairness: at most {@link HordeTuning#attackSlots} bodies wind up on one player at once (two more while that player
 * is held), so a packed crowd of forty round you lands about as often as four zombies would, not forty times as often.
 *
 * <p>Cost: only bodies in the spatial-hash cells round each player are looked at, never the whole crowd, and nothing
 * here allocates once warm (primitive arrays owned by this class and by {@link Horde}).
 */
public final class Combat {
    /** Attack states of a body. */
    public static final byte READY = 0, WINDUP = 1, RECOVER = 2, HOLD = 3;
    /** How a body died or was hurt (deaths by cause in the stats; a blast throws the body back). */
    public static final byte MELEE = 0, SHOT = 1, BLAST = 2, OTHER = 3;

    /** The body's half width (blocks): its box is 0.6 wide, 1.9 tall. */
    static final double BODY_R = 0.3, BODY_H = 1.9;
    /** A grab's bite lands after this many ticks held, at this many times its blow (core.bloom.BloomMoveRules). */
    public static final int GRAB_HOLD = 30;
    public static final double BITE_DAMAGE = 1.6;
    /** Ticks a player rests from grabs after one ends. */
    public static final int GRAB_REST = 200;
    /** A body's answer from the host about a clear line is kept this many ticks. */
    static final int LINE_KEEP = 5;

    /** What the sim asks of the world (HordeService.Instance on a server; a stub in tests and the offline bench). */
    public interface Host {
        /** A clear line from player p's eyes to the chest of a body standing at (x, y, z). */
        boolean clearLine(int player, double x, double y, double z);

        /**
         * A blow landed on player p from body {@code agentId}. {@code grab}: it takes hold instead (the host starts the
         * struggle; the bite comes when the hold runs out). Returns whether it took: the blow hurt, or the hold began.
         */
        boolean agentHit(int player, int agentId, float damage, long seed, boolean grab);

        /** Each tick of a hold: pull player p to the body at (x, y, z) facing {@code face}. False: the hold breaks. */
        default boolean holding(int player, int agentId, float x, float y, float z, float face) {
            return true;
        }

        /** A hold on player p ended (the bite landed, they broke free, the body died or was knocked off). */
        default void released(int player, int agentId) {
        }
    }

    private final Horde h;
    private Host host;

    // Per player (index as in Horde.setSenses): a stable key to notice when the list shifts, whether blows may land,
    // the body holding them (id, 0 none) and until when, when grabs may come again, and the scan's counts.
    private int[] key = new int[8], holder = new int[8], holdEnd = new int[8], grabRest = new int[8];
    private boolean[] hittable = new boolean[8];
    private int keyed = -1;
    // Scratch: bodies in the cells round one player.
    private int[] near = new int[512];

    // Counters for the stats line.
    public long hits, grabs, limbs, lunges;
    public final long[] deaths = new long[4];

    /** Events since the host last drained them: id, type, arg, where (x, z). */
    public final Log log = new Log();

    Combat(Horde h) {
        this.h = h;
    }

    public void setHost(Host host) {
        this.host = host;
    }

    public Host host() {
        return host;
    }

    /**
     * The players this tick, in the order {@link Horde#setSenses} has them: a stable key each (an entity id) and whether
     * blows may land on them (creative players are chased, never hit). A player whose slot now holds someone else
     * loses any hold on them. Without a call every sensed player is fair game.
     */
    public void setPlayers(int n, int[] keys, boolean[] hit) {
        grow(n);
        for (int p = 0; p < n; p++) {
            if (key[p] != keys[p] && holder[p] != 0) endHold(p, false);
            key[p] = keys[p];
            hittable[p] = hit[p];
        }
        for (int p = n; p < key.length; p++) {
            if (holder[p] != 0) endHold(p, false);
            key[p] = 0;
        }
        keyed = n;
    }

    private void grow(int n) {
        if (key.length >= n) return;
        int m = n * 2;
        key = java.util.Arrays.copyOf(key, m);
        holder = java.util.Arrays.copyOf(holder, m);
        holdEnd = java.util.Arrays.copyOf(holdEnd, m);
        grabRest = java.util.Arrays.copyOf(grabRest, m);
        hittable = java.util.Arrays.copyOf(hittable, m);
    }

    /** Whether player p is held by a body now. */
    public boolean held(int p) {
        return p >= 0 && p < holder.length && holder[p] != 0;
    }

    /** Player p broke free (their struggle filled): the body lets go and stumbles back. */
    public void free(int p) {
        if (p < 0 || p >= holder.length || holder[p] == 0) return;
        endHold(p, true);
    }

    private void endHold(int p, boolean shaken) {
        int id = holder[p];
        holder[p] = 0;
        grabRest[p] = h.tick + GRAB_REST;
        int i = h.index(id);
        if (i >= 0 && h.atkState[i] == HOLD) {
            h.atkState[i] = RECOVER;
            h.atkUntil[i] = h.tick + (shaken ? 30 : recover(i));
            h.stillUntil[i] = shaken ? h.tick + 10 : h.tick;
        }
        if (host != null) host.released(p, id);
    }

    private int recover(int i) {
        HordeTuning t = h.tune;
        return t.recoverMin + (int) (Horde.hash01(h.seed[i] * 29 + h.tick) * (t.recoverMax - t.recoverMin + 1));
    }

    // ---------------------------------------------------------------- the pass

    /** One tick of fighting (Horde.tick calls it after the crowd moved and the hash was rebuilt). */
    public void tick() {
        if (host == null) return;
        int players = h.sN;
        grow(players);
        if (keyed < 0) for (int p = 0; p < players; p++) hittable[p] = true;
        HordeTuning t = h.tune;
        int now = h.tick;
        // Holds first: the bite, or the hold kept up (pull), or broken.
        for (int p = 0; p < players; p++) {
            if (holder[p] == 0) continue;
            int i = h.index(holder[p]);
            if (i < 0) { endHold(p, false); continue; }
            face(i, p);
            if (now >= holdEnd[p]) {
                float dmg = (float) (h.attack[i] * BITE_DAMAGE * armShare(h.lost[i]));
                if (hittable[p] && host.agentHit(p, h.id[i], dmg, h.seed[i], false)) hits++;
                endHold(p, false);
            } else if (!host.holding(p, h.id[i], h.x[i], h.y[i], h.z[i], h.face[i])) {
                endHold(p, true);
            } else {
                h.stillUntil[i] = now + 2;
            }
        }
        double scan = t.attackScan;
        for (int p = 0; p < players; p++) {
            double px = h.spx[p], py = h.spy[p], pz = h.spz[p];
            int n = h.hash.collect(h, px, pz, scan + 1, near);
            // Pass 1: slots taken on this player now (a body holds its slot from wind-up to the end of its recovery, so a
            // packed crowd lands about attackSlots blows per wind-up + recovery), and bodies pressed close round them (a
            // grab needs a crowd).
            int winding = 0, close = 0;
            for (int k = 0; k < n; k++) {
                int i = near[k];
                byte st = h.atkState[i];
                if ((st == WINDUP || st == RECOVER) && h.atkPrey[i] == p && h.atkUntil[i] > now) winding++;
                double dx = h.x[i] - px, dz = h.z[i] - pz;
                if (dx * dx + dz * dz <= 4 && Math.abs(h.y[i] - py) <= 2) close++;
            }
            int slots = t.attackSlots + (holder[p] != 0 ? 2 : 0);
            // Pass 2: each body once a tick (two players close together see the same ones).
            for (int k = 0; k < n; k++) {
                int i = near[k];
                if (i >= h.size || h.cTick[i] == now) continue;
                h.cTick[i] = now;
                byte st = h.atkState[i];
                if (h.state[i] != Horde.CHASE) {
                    if (st == WINDUP) { h.atkState[i] = READY; h.stillUntil[i] = now; }
                    continue;
                }
                if (st == HOLD) continue;
                if (st == RECOVER) {
                    if (now < h.atkUntil[i]) continue;
                    h.atkState[i] = st = READY;
                }
                if (st == WINDUP) {
                    int q = h.atkPrey[i];
                    if (now < h.atkUntil[i]) {
                        if (q < players) face(i, q);
                        continue;
                    }
                    // The blow comes down: it lands if the prey is still there (a stale wind-up, from a body that left
                    // the scan, is a miss).
                    boolean lands = q < players && now - h.atkUntil[i] <= 2 && reach(i, q, t.reach + 0.5) && line(i, q);
                    h.atkState[i] = RECOVER;
                    h.atkUntil[i] = now + recover(i);
                    if (lands && hittable[q]) land(i, q, close);
                    continue;
                }
                // READY: wind up on this player if a slot is free and it is in reach.
                if (!hittable[p] || winding >= slots) continue;
                if (!reach(i, p, t.reach) || !line(i, p)) continue;
                h.atkState[i] = WINDUP;
                h.atkPrey[i] = (byte) p;
                h.atkUntil[i] = now + t.windup;
                h.stillUntil[i] = now + t.windup;
                winding++;
                lunges++;
                face(i, p);
                log.add(h.id[i], AgentEvents.LUNGE, 0, h.x[i], h.z[i]);
            }
        }
    }

    /** A landed blow: a grab when the crowd is thick round them and it has both arms, else a hit. */
    private void land(int i, int p, int close) {
        HordeTuning t = h.tune;
        int now = h.tick;
        float dmg = (float) (h.attack[i] * armShare(h.lost[i]));
        boolean arms = (h.lost[i] & (AgentEvents.LOST_ARM_L | AgentEvents.LOST_ARM_R)) == 0;
        if (arms && holder[p] == 0 && now >= grabRest[p] && close >= 3 && t.grabOneIn > 0
                && Horde.hash01(h.seed[i] * 41 + now) * t.grabOneIn < 1) {
            if (host.agentHit(p, h.id[i], dmg, h.seed[i], true)) {
                holder[p] = h.id[i];
                holdEnd[p] = now + GRAB_HOLD;
                h.atkState[i] = HOLD;
                h.atkPrey[i] = (byte) p;
                h.stillUntil[i] = now + 2;
                grabs++;
                log.add(h.id[i], AgentEvents.GRAB, 0, h.x[i], h.z[i]);
                return;
            }
        }
        if (host.agentHit(p, h.id[i], dmg, h.seed[i], false)) hits++;
    }

    /** Blow share by arms left: both 1, one 0.6, none 0.35 (a bite only). */
    static double armShare(int lost) {
        int gone = ((lost & AgentEvents.LOST_ARM_L) != 0 ? 1 : 0) + ((lost & AgentEvents.LOST_ARM_R) != 0 ? 1 : 0);
        return gone == 0 ? 1 : gone == 1 ? 0.6 : 0.35;
    }

    private boolean reach(int i, int p, double r) {
        double dx = h.x[i] - h.spx[p], dz = h.z[i] - h.spz[p], rr = r + BODY_R;
        return dx * dx + dz * dz <= rr * rr && Math.abs(h.y[i] - h.spy[p]) <= 1.5;
    }

    /** The host's clear line, kept LINE_KEEP ticks per body and prey. */
    private boolean line(int i, int p) {
        int now = h.tick;
        if (h.linePrey[i] == p && now - h.lineT[i] < LINE_KEEP && h.lineT[i] != 0) return h.lineOk[i];
        boolean ok = host.clearLine(p, h.x[i], h.y[i], h.z[i]);
        h.lineT[i] = now;
        h.linePrey[i] = (byte) p;
        h.lineOk[i] = ok;
        return ok;
    }

    private void face(int i, int p) {
        double dx = h.spx[p] - h.x[i], dz = h.spz[p] - h.z[i];
        if (dx * dx + dz * dz > 1e-6) h.face[i] = (float) Math.atan2(dz, dx);
    }

    // ---------------------------------------------------------------- events out

    /** Events for viewers since the last drain (the host sends them on as HordeEventPacket, then clears). */
    public static final class Log {
        public int n;
        public int[] id = new int[256], arg = new int[256];
        public byte[] type = new byte[256];
        public float[] x = new float[256], z = new float[256];

        void add(int agentId, byte t, int a, float px, float pz) {
            if (n == id.length) {
                if (n >= 8192) return;   // a runaway tick: drop the rest rather than grow without end
                int m = n * 2;
                id = java.util.Arrays.copyOf(id, m); arg = java.util.Arrays.copyOf(arg, m);
                type = java.util.Arrays.copyOf(type, m);
                x = java.util.Arrays.copyOf(x, m); z = java.util.Arrays.copyOf(z, m);
            }
            id[n] = agentId; type[n] = t; arg[n] = a; x[n] = px; z[n] = pz;
            n++;
        }

        public void clear() {
            n = 0;
        }
    }
}
