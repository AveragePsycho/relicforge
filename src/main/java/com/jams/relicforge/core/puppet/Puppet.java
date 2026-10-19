package com.jams.relicforge.core.puppet;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One built puppet: kept on the relic for good. It goes out on its strings and comes back; it breaks (condition 0)
 * and is mended; it is never lost unless its puppeteer scraps it.
 *
 * @param id        stable identity within its troupe (the entity carries it while it's out)
 * @param name      what its puppeteer called it ("" for "Marionette of a Zombie")
 * @param frame     what it was built on: its numbers, and where its frame goes if it's scrapped
 * @param body      its body, as body genome JSON (the frame's body with its grafts, built once on the bench)
 * @param rig       what it's loaded with ({@link Rigs})
 * @param condition 0 (broken) to 1 (whole): its health the last time it was out
 */
public record Puppet(long id, String name, Frame frame, String body, String rig, double condition) {
    /** Most characters in a puppet's name. */
    public static final int NAME_MAX = 24;
    /** String spent mending a whole puppet from broken (less in proportion). */
    public static final int MEND_STRING = 10;

    public Puppet {
        name = name == null ? "" : name.length() > NAME_MAX ? name.substring(0, NAME_MAX) : name;
        body = body == null ? "" : body;
        rig = rig == null || !Rigs.ALL.contains(rig) ? Rigs.BLADES : rig;
        condition = Math.max(0, Math.min(1, condition));
    }

    public boolean broken() {
        return condition <= 0;
    }

    /** String it takes to mend it whole: one per tenth missing, rounded up. */
    public int mendCost() {
        return (int) Math.ceil((1 - condition) * MEND_STRING - 1e-9);
    }

    public Puppet withCondition(double c) {
        return new Puppet(id, name, frame, body, rig, c);
    }

    public Puppet withRig(String r) {
        return new Puppet(id, name, frame, body, r, condition);
    }

    public Puppet withName(String n) {
        return new Puppet(id, n.strip(), frame, body, rig, condition);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", Long.toString(id));
        if (!name.isEmpty()) m.put("name", name);
        m.put("frame", frame.toMap());
        m.put("body", body);
        m.put("rig", rig);
        m.put("condition", condition);
        return m;
    }

    public static Puppet fromMap(Map<?, ?> m) {
        long id;
        try {
            id = Long.parseLong(m.get("id") instanceof String s ? s : "0");
        } catch (NumberFormatException e) {
            id = 0;
        }
        Frame f = m.get("frame") instanceof Map<?, ?> fm ? Frame.fromMap(fm) : null;
        if (f == null) throw new IllegalArgumentException("a puppet needs its frame");
        return new Puppet(id, m.get("name") instanceof String s ? s : "", f, m.get("body") instanceof String s ? s : "",
                m.get("rig") instanceof String s ? s : Rigs.BLADES, m.get("condition") instanceof Number n ? n.doubleValue() : 1);
    }
}
