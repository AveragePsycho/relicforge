package com.jams.relicforge.core.horde;

/**
 * Things that happen to crowd agents that a viewer should see (horde rework, shared by W5 and W2): a lunge, a grab, a
 * hit taken, a limb lost, a death. The server's combat (W5) sends them; the client's packet handler puts them in
 * {@link #CLIENT}; the crowd renderer (W2) drains that once a frame and plays the matching one-shot clip or changes
 * the body. A fixed ring: adding never allocates, and when it is full the oldest event is dropped (an animation
 * missed, never a stall). One thread per queue (the client's is the main thread: packets and frames both run there).
 */
public final class AgentEvents {
    /** A swing at prey. arg: unused. */
    public static final byte LUNGE = 1;
    /** Took hold of prey. arg: unused. */
    public static final byte GRAB = 2;
    /**
     * Was hit and lived. arg: where, from {@link #hit}: the limb's {@code LOST_*} bit (0 for the trunk) and the point in
     * the body's own space, pixels (16 a block; x to its left, y up from its feet, z to its front).
     */
    public static final byte HIT = 3;
    /** Died. arg: 0 falls where it stood, 1 thrown back (a blast). */
    public static final byte DIED = 4;
    /** Its lost parts changed. arg: the whole mask now ({@code LOST_*} bits). */
    public static final byte LOST = 5;

    /** Bits of an agent's lost-parts mask. */
    public static final int LOST_ARM_L = 1, LOST_ARM_R = 2, LOST_LEG_L = 4, LOST_LEG_R = 8, LOST_HEAD = 16;
    /** Cut in two at the waist (crowd wounds): the upper torso, head and arms gone, as an entity's Bisect. */
    public static final int LOST_HALF = 32;

    /**
     * Packs a HIT's arg: limb bit (or 0) and the hit point in body pixels (x, z -32..31; y 0..63), and what struck it
     * (R5: a WoundStyle and WoundFamily ordinal, 0 when unknown) and whether the limb is Broken now. Layout: limb as an
     * index (3 bits), x, y, z (6 each), style (5), family (4), broken (1); never negative, so a varint stays short.
     */
    public static int hit(int limb, int px, int py, int pz) {
        return hit(limb, px, py, pz, 0, 0, false);
    }

    public static int hit(int limb, int px, int py, int pz, int style, int family, boolean broken) {
        int li = limb == 0 ? 0 : Integer.numberOfTrailingZeros(limb) + 1;
        return li & 7 | (clamp(px + 32) & 63) << 3 | (clamp(py) & 63) << 9 | (clamp(pz + 32) & 63) << 15
                | (style & 31) << 21 | (family & 15) << 26 | (broken ? 1 << 30 : 0);
    }

    public static int hitLimb(int arg) { int li = arg & 7; return li == 0 ? 0 : 1 << (li - 1); }
    public static int hitX(int arg) { return (arg >> 3 & 63) - 32; }
    public static int hitY(int arg) { return arg >> 9 & 63; }
    public static int hitZ(int arg) { return (arg >> 15 & 63) - 32; }
    /** WoundStyle ordinal of a HIT (0 = FAMILY: the family's own look). */
    public static int hitStyle(int arg) { return arg >> 21 & 31; }
    /** WoundFamily ordinal of a HIT (0 = unknown: carve as a cut). */
    public static int hitFamily(int arg) { return arg >> 26 & 15; }
    public static boolean hitBroken(int arg) { return (arg & 1 << 30) != 0; }

    private static int clamp(int v) { return Math.max(0, Math.min(63, v)); }

    /** The viewer's queue. */
    public static final AgentEvents CLIENT = new AgentEvents(1024);

    public interface Sink {
        void event(int agentId, byte type, int arg, int tick);
    }

    private final int[] id, tick, arg;
    private final byte[] type;
    private final int mask;
    private int head, size;

    /** @param capacity rounded up to a power of two */
    public AgentEvents(int capacity) {
        int n = Integer.highestOneBit(Math.max(2, capacity - 1)) << 1;
        id = new int[n];
        tick = new int[n];
        type = new byte[n];
        arg = new int[n];
        mask = n - 1;
    }

    /** Adds an event (the server tick it happened on); the oldest is dropped when full. */
    public void add(int agentId, byte t, int a, int serverTick) {
        if (size == id.length) { head = head + 1 & mask; size--; }
        int i = head + size & mask;
        id[i] = agentId;
        type[i] = t;
        arg[i] = a;
        tick[i] = serverTick;
        size++;
    }

    public int size() {
        return size;
    }

    /** Hands over every event, oldest first, and empties the queue. */
    public void drain(Sink sink) {
        while (size > 0) {
            int i = head;
            head = head + 1 & mask;
            size--;
            sink.event(id[i], type[i], arg[i], tick[i]);
        }
    }

    public void clear() {
        head = size = 0;
    }
}
