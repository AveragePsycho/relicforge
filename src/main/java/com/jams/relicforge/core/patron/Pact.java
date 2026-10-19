package com.jams.relicforge.core.patron;

import com.jams.relicforge.core.data.Json;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Where a relic's pact with its patron stands (idea 16): favour, grievances, the gifts it has granted, the deeds
 * done and the one it is asking for now. Saved on the relic's stack, so the pact goes wherever the relic goes.
 * Immutable: every change returns a new pact.
 *
 * <p>Favour fades while the patron is left untended: {@link PatronSpec#decay} a day, worked out from {@code tended}
 * whenever it is read, so nothing ticks it. Its mood is favour less 15 per grievance; gifts are only granted
 * while it's at least {@link Mood#CONTENT}, and a {@link Mood#WRATHFUL} patron answers nothing.
 *
 * @param favour    favour as of {@code tended}
 * @param tended    game time favour was last settled
 * @param grievance failed or abandoned deeds not yet made up for (a deed done takes one away)
 * @param gifts     gifts granted so far, in the patron's order
 * @param done      deeds done (each asks more of the next)
 * @param request   the deed it asks for now, or null
 */
public record Pact(double favour, long tended, int grievance, int gifts, int done, PatronRequest request) {
    public static final Pact NEW = new Pact(0, 0, 0, 0, 0, null);
    /** Mood lost per grievance. */
    public static final double GRIEVANCE = 15;
    /** Favour lost refusing an offered deed, and failing or abandoning one. */
    public static final double REFUSED = 5, FAILED = 15;

    public enum Mood {
        WRATHFUL(0.6), RESTLESS(0.85), CONTENT(1.0), PLEASED(1.15), EXALTED(1.3);

        /** How much longer (or shorter) its boons last. */
        public final double boon;

        Mood(double boon) {
            this.boon = boon;
        }

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public boolean atLeast(Mood other) {
            return ordinal() >= other.ordinal();
        }
    }

    /** What a change did, for messages. */
    public enum Event {
        NONE, OFFERED, ACCEPTED, REFUSED, ADVANCED, DONE, GIFT, FAILED
    }

    /** A changed pact and what happened. */
    public record Outcome(Pact pact, Event event) {}

    public double favourAt(long now, PatronSpec spec) {
        if (tended <= 0 || now <= tended) return favour;
        return Math.max(0, favour - spec.decay() * (now - tended) / 24000.0);
    }

    public Mood mood(long now, PatronSpec spec) {
        double score = favourAt(now, spec) - GRIEVANCE * grievance;
        if (score < 0) return Mood.WRATHFUL;
        if (score < 25) return Mood.RESTLESS;
        if (score < 55) return Mood.CONTENT;
        if (score < 85) return Mood.PLEASED;
        return Mood.EXALTED;
    }

    /** How many of its gifts are granted right now: none unless it's content. */
    public int giftsActive(long now, PatronSpec spec) {
        return mood(now, spec).atLeast(Mood.CONTENT) ? Math.min(gifts, Math.min(spec.gifts(), spec.patron().gifts().size())) : 0;
    }

    private Pact settled(long now, PatronSpec spec) {
        return new Pact(favourAt(now, spec), now, grievance, gifts, done, request);
    }

    private Pact withFavour(double f) {
        return new Pact(Math.max(0, Math.min(PatronSpec.MAX, f)), tended, grievance, gifts, done, request);
    }

    private Pact withRequest(PatronRequest r) {
        return new Pact(favour, tended, grievance, gifts, done, r);
    }

    /** It is given {@code amount} favour (before the rite's own gain). */
    public Pact gain(double amount, long now, PatronSpec spec) {
        Pact p = settled(now, spec);
        return p.withFavour(p.favour + amount * spec.gain());
    }

    /** It spends {@code amount} favour, or null if it hasn't that much. */
    public Pact spend(double amount, long now, PatronSpec spec) {
        Pact p = settled(now, spec);
        if (p.favour + 1e-9 < amount) return null;
        return p.withFavour(p.favour - amount);
    }

    // --- deeds -------------------------------------------------------------------------------------

    /** Asks for a deed if it isn't asking for one (relic {@code seed} picks which). */
    public Outcome petition(PatronSpec spec, long seed) {
        if (!spec.requests() || request != null) return new Outcome(this, Event.NONE);
        return new Outcome(withRequest(PatronRequest.next(spec.patron(), seed, done)), Event.OFFERED);
    }

    public Outcome accept(long now) {
        if (request == null || request.accepted()) return new Outcome(this, Event.NONE);
        return new Outcome(withRequest(request.accept(now)), Event.ACCEPTED);
    }

    /** Turns down the offered deed: a little favour lost. */
    public Outcome refuse(long now, PatronSpec spec) {
        if (request == null || request.accepted()) return new Outcome(this, Event.NONE);
        return new Outcome(settled(now, spec).withFavour(favourAt(now, spec) - REFUSED).withRequest(null), Event.REFUSED);
    }

    /** Gives up the deed taken on: as if it had failed. */
    public Outcome abandon(long now, PatronSpec spec) {
        if (request == null || !request.accepted()) return new Outcome(this, Event.NONE);
        return new Outcome(failed(now, spec), Event.FAILED);
    }

    private Pact failed(long now, PatronSpec spec) {
        Pact p = settled(now, spec);
        return new Pact(Math.max(0, p.favour - FAILED), now, grievance + 1, gifts, done, null);
    }

    /** Something was killed that counts as {@code category}. */
    public Outcome killed(String category, long now, PatronSpec spec) {
        return progress(PatronRequest.SLAY, category, 1, now, spec);
    }

    /** The bearer stands in {@code place}. */
    public Outcome visited(String place, long now, PatronSpec spec) {
        return progress(PatronRequest.VISIT, place, 1, now, spec);
    }

    /** {@code count} of {@code item} were handed over. */
    public Outcome offered(String item, int count, long now, PatronSpec spec) {
        return progress(PatronRequest.OFFER, item, count, now, spec);
    }

    /** A second passed with {@code rule} kept and the relic equipped (the runtime counts only then). */
    public Outcome kept(String rule, long now, PatronSpec spec) {
        return progress(PatronRequest.KEEP, rule, 1, now, spec);
    }

    /** The bearer broke {@code rule}. */
    public Outcome broke(String rule, long now) {
        if (request == null || !request.accepted() || !request.type().equals(PatronRequest.KEEP) || !request.target().equals(rule)) {
            return new Outcome(this, Event.NONE);
        }
        return new Outcome(withRequest(request.broken(now)), Event.NONE);
    }

    private Outcome progress(String type, String target, int by, long now, PatronSpec spec) {
        if (request == null || !request.accepted() || !request.type().equals(type) || !request.target().equals(target)) {
            return new Outcome(this, Event.NONE);
        }
        return check(withRequest(request.advanced(by)), now, spec, Event.ADVANCED);
    }

    /** Settles a deed that's done or run out (a kept rule finishes with time, so this is checked as time passes). */
    public Outcome check(long now, PatronSpec spec) {
        return check(this, now, spec, Event.NONE);
    }

    private static Outcome check(Pact p, long now, PatronSpec spec, Event otherwise) {
        PatronRequest r = p.request;
        if (r == null || !r.accepted()) return new Outcome(p, otherwise);
        if (r.expired(now)) return new Outcome(p.failed(now, spec), Event.FAILED);
        if (r.done(now)) {
            Pact s = p.settled(now, spec);
            boolean gift = s.gifts < Math.min(spec.gifts(), spec.patron().gifts().size());
            Pact out = new Pact(Math.min(PatronSpec.MAX, s.favour + r.reward() * spec.gain()), now, Math.max(0, s.grievance - 1),
                    s.gifts + (gift ? 1 : 0), s.done + 1, null);
            return new Outcome(out, gift ? Event.GIFT : Event.DONE);
        }
        return new Outcome(p, otherwise);
    }

    // --- saving ------------------------------------------------------------------------------------

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("favour", Math.round(favour * 1000) / 1000.0);
        m.put("tended", (double) tended);
        m.put("grievance", (double) grievance);
        m.put("gifts", (double) gifts);
        m.put("done", (double) done);
        if (request != null) m.put("request", request.toMap());
        return Json.write(m);
    }

    public static Pact fromJson(String text) {
        if (text == null || text.isBlank()) return NEW;
        try {
            Map<String, Object> m = Json.parseObject(text);
            PatronRequest r = m.get("request") instanceof Map<?, ?> rm ? PatronRequest.fromMap(rm) : null;
            return new Pact(PatronRequest.num(m.get("favour")), (long) PatronRequest.num(m.get("tended")),
                    (int) PatronRequest.num(m.get("grievance")), (int) PatronRequest.num(m.get("gifts")),
                    (int) PatronRequest.num(m.get("done")), r);
        } catch (RuntimeException e) {
            return NEW;
        }
    }
}
