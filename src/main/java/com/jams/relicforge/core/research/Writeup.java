package com.jams.relicforge.core.research;

import java.util.ArrayList;
import java.util.List;

/**
 * Research (rf398): a deed's write-up as one string, so a title card or a satchel can carry it and the client can put
 * it into words in its own language: {@code "slay|a Hive Lord|half_heart,unarmoured"}.
 */
public record Writeup(Verb verb, String subject, List<String> qualifiers) {
    public Writeup {
        qualifiers = List.copyOf(qualifiers);
    }

    public static Writeup of(Deed d) {
        List<String> qs = new ArrayList<>();
        for (Qualifier q : d.heaviest()) qs.add(q.id());
        return new Writeup(d.verb(), d.subjectName(), qs);
    }

    public static Writeup of(Finding f) {
        return new Writeup(f.verb(), f.subject(), f.qualifiers());
    }

    public String encode() {
        return verb.id() + "|" + subject.replace('|', '/') + "|" + String.join(",", qualifiers);
    }

    /** Null for a string that isn't one. */
    public static Writeup decode(String s) {
        if (s == null) return null;
        String[] p = s.split("\\|", -1);
        if (p.length < 2) return null;
        Verb v = Verb.byId(p[0]);
        if (v == null) return null;
        List<String> qs = new ArrayList<>();
        if (p.length > 2 && !p[2].isEmpty()) for (String q : p[2].split(",")) if (Qualifier.byId(q) != null) qs.add(q);
        return new Writeup(v, p[1], qs);
    }
}
