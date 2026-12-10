package com.jams.relicforge.core.assembly;

/**
 * Assemblies step 4: a Lockwork (or Bellows) piece's working state, kept on its stack so it travels with the gun and
 * shows on the model (heat glows, a jammed bolt sits back): rounds in the feed, heat, a jam, whether a round is
 * chambered, the fire selector, the rotary's spin, when it may next fire, a burst under way, and a reload in hand.
 * Heat is stored as of {@link #at}; {@link #heat(long, double)} cools it to now.
 */
public final class GunState {
    public int rounds;
    public double heat;
    /** Game time {@link #heat} was last set. */
    public long at;
    public boolean jammed;
    /** A bolt or pump lock fires once, then wants racking (Shift + right click; a pump racks itself after a pause). */
    public boolean chambered = true;
    /** Index into the lock's {@link FireMode#selectable()} (B). */
    public int selector;
    /** Rotary spin, in ticks held. */
    public int spin;
    /** Game time it may next fire. */
    public long next;
    /** Shots left in a burst under way. */
    public int burst;
    /** Game time a reload in hand finishes, or 0. */
    public long reloadAt;
    /** The metal of the rounds in the feed ("" for coil feed or none). */
    public String metal = "";

    public double heat(long now, double cool) {
        return Math.max(0, heat - cool * Math.max(0, now - at));
    }

    public void setHeat(double h, long now) {
        heat = Math.max(0, h);
        at = now;
    }

    public boolean reloading(long now) {
        return reloadAt > 0 && now < reloadAt;
    }

    /** rounds|heat|at|jammed|chambered|selector|spin|next|burst|reloadAt|metal */
    public String encode() {
        return rounds + "|" + Math.round(heat * 10000) / 10000.0 + "|" + at + "|" + (jammed ? 1 : 0) + "|" + (chambered ? 1 : 0)
                + "|" + selector + "|" + spin + "|" + next + "|" + burst + "|" + reloadAt + "|" + metal.replace("|", "");
    }

    public static GunState decode(String s) {
        GunState g = new GunState();
        if (s == null || s.isEmpty()) return g;
        String[] p = s.split("\\|", -1);
        if (p.length != 11) return g;
        try {
            g.rounds = Integer.parseInt(p[0]);
            g.heat = Double.parseDouble(p[1]);
            g.at = Long.parseLong(p[2]);
            g.jammed = p[3].equals("1");
            g.chambered = p[4].equals("1");
            g.selector = Integer.parseInt(p[5]);
            g.spin = Integer.parseInt(p[6]);
            g.next = Long.parseLong(p[7]);
            g.burst = Integer.parseInt(p[8]);
            g.reloadAt = Long.parseLong(p[9]);
            g.metal = p[10];
        } catch (NumberFormatException e) {
            return new GunState();
        }
        return g;
    }
}
