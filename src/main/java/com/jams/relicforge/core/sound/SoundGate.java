package com.jams.relicforge.core.sound;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Keeps repeated effect sounds from looping (rf80). Zones, prisons, channels, auras and fears all
 * re-send their effect every few ticks, and each repeat used to replay its sound at full volume.
 * Every relic, affliction and boon sound now asks this gate first:
 * <ul>
 *   <li>the same sound in the same 4-block cell within {@link Rules#minGap} ticks is dropped
 *       (a burst of hits makes one sound, not five stacked);</li>
 *   <li>each further repeat while it keeps coming (gaps under {@link Rules#quiet} ticks) plays
 *       quieter, by {@link Rules#fade} per repeat down to {@link Rules#floor}, so a lasting effect
 *       settles into the background instead of nagging; a pause of {@code quiet} ticks resets it;</li>
 *   <li>at most {@link Rules#perTick} repeats start in one tick (a fresh sound always plays, so a busy fight
 *       elsewhere in the dimension never silences a new cast).</li>
 * </ul>
 * One gate per side (and per dimension on the server); it only keeps a few hundred recent keys.
 */
public final class SoundGate {

    /**
     * @param minGap  ticks before the same sound may play again in the same cell
     * @param quiet   ticks of silence that count as a fresh start
     * @param fade    volume multiplier per repeat in a streak
     * @param floor   the quietest a repeat gets
     * @param perTick most gated sounds started in a single tick
     */
    public record Rules(int minGap, int quiet, double fade, double floor, int perTick) {
        public static final Rules DEFAULT = new Rules(4, 40, 0.8, 0.4, 8);
    }

    /** What to do with one sound: play it at {@code volume} times its own volume, with a pitch nudge. */
    public record Verdict(boolean play, double volume, double pitch, int streak) {
        static final Verdict DROP = new Verdict(false, 0, 1, 0);
    }

    /** The cell size sounds are grouped by, in blocks. */
    public static final double CELL = 4;

    private static final int PRUNE_ABOVE = 512;

    private static final class Entry {
        long last;
        int streak;
    }

    private final Rules rules;
    private final Map<Long, Entry> entries = new HashMap<>();
    private long tick = Long.MIN_VALUE;
    private int startedThisTick;

    public SoundGate(Rules rules) {
        this.rules = rules;
    }

    public SoundGate() {
        this(Rules.DEFAULT);
    }

    /** Asks to play the sound {@code key} at game time {@code now}. */
    public Verdict admit(long key, long now) {
        return admit(key, now, rules.minGap());
    }

    /**
     * As {@link #admit(long, long)}, with its own gap: long samples (rain, elytra wind) need one about
     * as long as the sample, or repeats pile up on top of each other.
     */
    public Verdict admit(long key, long now, int minGap) {
        if (now != tick) {
            tick = now;
            startedThisTick = 0;
            if (entries.size() > PRUNE_ABOVE) prune(now);
        }
        Entry e = entries.get(key);
        boolean backInTime = e != null && now < e.last; // a new world or dimension: treat as fresh
        if (e != null && !backInTime && now - e.last < minGap) return Verdict.DROP;
        boolean repeat = e != null && !backInTime && now - e.last <= rules.quiet() + Math.max(0, minGap - rules.minGap());
        if (repeat && startedThisTick >= rules.perTick()) return Verdict.DROP;
        if (e == null) {
            e = new Entry();
            entries.put(key, e);
        } else if (!repeat) {
            e.streak = 0;
        } else {
            e.streak++;
        }
        e.last = now;
        if (repeat) startedThisTick++;
        double volume = Math.max(rules.floor(), Math.pow(rules.fade(), e.streak));
        // Repeats wander a little in pitch so a lasting effect never sounds like a machine.
        double pitch = e.streak == 0 ? 1 : 1 + (((e.streak * 0x9E3779B9L) >>> 7) % 9 - 4) * 0.01;
        return new Verdict(true, volume, pitch, e.streak);
    }

    /** Recent keys still tracked (for tests). */
    public int tracked() {
        return entries.size();
    }

    private void prune(long now) {
        Iterator<Map.Entry<Long, Entry>> it = entries.entrySet().iterator();
        while (it.hasNext()) {
            long last = it.next().getValue().last;
            if (now - last > rules.quiet() * 4L || now < last) it.remove();
        }
    }

    /** The key for a sound (its id) at a spot, grouped into {@link #CELL}-block cells. */
    public static long key(String soundId, double x, double y, double z) {
        long h = 0xcbf29ce484222325L; // FNV-1a, so the key never depends on String.hashCode
        for (int i = 0; i < soundId.length(); i++) {
            h ^= soundId.charAt(i);
            h *= 0x100000001b3L;
        }
        long cx = (long) Math.floor(x / CELL), cy = (long) Math.floor(y / CELL), cz = (long) Math.floor(z / CELL);
        h ^= cx * 0x9E3779B97F4A7C15L;
        h *= 0x100000001b3L;
        h ^= cy * 0xC2B2AE3D27D4EB4FL;
        h *= 0x100000001b3L;
        h ^= cz * 0x165667B19E3779F9L;
        return h;
    }
}
