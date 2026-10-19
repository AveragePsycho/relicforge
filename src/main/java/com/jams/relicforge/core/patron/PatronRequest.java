package com.jams.relicforge.core.patron;

import com.jams.relicforge.core.random.SeededRandom;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A deed a patron asks for (Fabled and up). It is offered first; the bearer accepts it (sneak-cast or the panel)
 * or refuses it. Once accepted it runs against a deadline: slay so many of a kind, go somewhere, keep a rule for a
 * while, or hand over so many of an item. Done, it pays favour and unlocks the patron's next gift; failed or
 * abandoned, it costs favour and leaves a grievance.
 *
 * @param type     {@link #SLAY}, {@link #VISIT}, {@link #KEEP} or {@link #OFFER}
 * @param target   kill category, place, rule or item id
 * @param needed   kills, items, or seconds the rule is kept (1 for a visit)
 * @param progress kills or items so far (a kept rule counts from {@code since} instead)
 * @param since    game time a kept rule was last taken up (accepting, or after a break)
 * @param deadline game time it runs out (0 while only offered)
 * @param reward   favour it pays
 * @param accepted whether the bearer took it on
 */
public record PatronRequest(String type, String target, int needed, int progress, long since, long deadline, double reward,
                            boolean accepted) {
    public static final String SLAY = "slay", VISIT = "visit", KEEP = "keep", OFFER = "offer";
    /** How long an accepted request runs: three in-game days. */
    public static final long TIME = 3 * 24000L;

    /** Seconds a rule must be kept for. */
    public long kept(long now) {
        return type.equals(KEEP) && accepted ? Math.max(0, (now - since) / 20) : 0;
    }

    /** How far along it is, from 0 to 1. */
    public double fraction(long now) {
        double got = type.equals(KEEP) ? kept(now) : progress;
        return needed <= 0 ? 1 : Math.min(1, got / needed);
    }

    public boolean done(long now) {
        return accepted && fraction(now) >= 1;
    }

    public boolean expired(long now) {
        return accepted && deadline > 0 && now >= deadline;
    }

    public PatronRequest accept(long now) {
        return new PatronRequest(type, target, needed, 0, now, now + TIME, reward, true);
    }

    public PatronRequest advanced(int by) {
        return new PatronRequest(type, target, needed, Math.min(needed, progress + by), since, deadline, reward, accepted);
    }

    /** A kept rule was broken: it starts over from now (the deadline stands). */
    public PatronRequest broken(long now) {
        return new PatronRequest(type, target, needed, 0, now, deadline, reward, accepted);
    }

    /**
     * The next deed {@code patron} asks for. It asks more as more are done ({@code done}), and pays more for it.
     */
    public static PatronRequest next(PatronKind patron, long seed, int done) {
        SeededRandom rng = new SeededRandom(seed ^ (0x9E3779B97F4A7C15L * (done + 1)));
        PatronKind.Ask ask = rng.fork("ask").pickWeighted(patron.asks(), PatronKind.Ask::weight);
        int step = Math.min(done, 6);
        int needed = switch (ask.type()) {
            case SLAY -> 4 + 2 * step + rng.fork("n").nextInt(0, 3);
            case OFFER -> 6 + 3 * step + rng.fork("n").nextInt(0, 4);
            case KEEP -> 180 + 60 * step + 30 * rng.fork("n").nextInt(0, 2);
            default -> 1;
        };
        double reward = 20 + 4 * step;
        return new PatronRequest(ask.type(), ask.target(), needed, 0, 0, 0, reward, false);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", type);
        m.put("target", target);
        m.put("needed", (double) needed);
        m.put("progress", (double) progress);
        m.put("since", (double) since);
        m.put("deadline", (double) deadline);
        m.put("reward", reward);
        m.put("accepted", accepted);
        return m;
    }

    public static PatronRequest fromMap(Map<?, ?> m) {
        return new PatronRequest(str(m.get("type")), str(m.get("target")), (int) num(m.get("needed")), (int) num(m.get("progress")),
                (long) num(m.get("since")), (long) num(m.get("deadline")), num(m.get("reward")), Boolean.TRUE.equals(m.get("accepted")));
    }

    static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    static double num(Object o) {
        return o instanceof Number n ? n.doubleValue() : 0;
    }
}
