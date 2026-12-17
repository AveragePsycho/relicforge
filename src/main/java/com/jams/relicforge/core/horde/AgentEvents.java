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
    /** Was hit and lived. arg: where, a {@code LOST_*} bit for a limb or 0 for the trunk. */
    public static final byte HIT = 3;
    /** Died. arg: 0 falls where it stood, 1 thrown back (a blast). */
    public static final byte DIED = 4;
    /** Its lost parts changed. arg: the whole mask now ({@code LOST_*} bits). */
    public static final byte LOST = 5;

    /** Bits of an agent's lost-parts mask. */
    public static final int LOST_ARM_L = 1, LOST_ARM_R = 2, LOST_LEG_L = 4, LOST_LEG_R = 8, LOST_HEAD = 16;

    /** The viewer's queue. */
    public static final AgentEvents CLIENT = new AgentEvents(1024);

    public interface Sink {
        void event(int agentId, byte type, int arg, int tick);
    }

    private final int[] id, tick;
    private final byte[] type, arg;
    private final int mask;
    private int head, size;

    /** @param capacity rounded up to a power of two */
    public AgentEvents(int capacity) {
        int n = Integer.highestOneBit(Math.max(2, capacity - 1)) << 1;
        id = new int[n];
        tick = new int[n];
        type = new byte[n];
        arg = new byte[n];
        mask = n - 1;
    }

    /** Adds an event (the server tick it happened on); the oldest is dropped when full. */
    public void add(int agentId, byte t, int a, int serverTick) {
        if (size == id.length) { head = head + 1 & mask; size--; }
        int i = head + size & mask;
        id[i] = agentId;
        type[i] = t;
        arg[i] = (byte) a;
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
            sink.event(id[i], type[i], arg[i] & 0xFF, tick[i]);
        }
    }

    public void clear() {
        head = size = 0;
    }
}
