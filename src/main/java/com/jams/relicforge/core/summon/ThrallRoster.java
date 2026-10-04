package com.jams.relicforge.core.summon;

import java.util.ArrayList;
import java.util.List;

/**
 * One owner's thralls from one relic, in the order they rose: who has to crumble when another rises
 * past the limit, and who has run out of time. Ids are whatever the Minecraft side uses (UUID strings).
 */
public final class ThrallRoster {
    public record Entry(String id, long raisedAt) {}

    private final List<Entry> entries = new ArrayList<>();

    public List<Entry> entries() {
        return List.copyOf(entries);
    }

    public int size() {
        return entries.size();
    }

    /** Adds a thrall raised at {@code now}. @return the ids that must crumble to stay within {@code max} (oldest first) */
    public List<String> admit(String id, long now, int max) {
        entries.removeIf(e -> e.id().equals(id));
        entries.add(new Entry(id, now));
        List<String> out = new ArrayList<>();
        while (entries.size() > Math.max(1, max)) out.add(entries.remove(0).id());
        return out;
    }

    /** Drops and returns the thralls older than {@code lifetimeTicks}. */
    public List<String> expire(long now, int lifetimeTicks) {
        List<String> out = new ArrayList<>();
        entries.removeIf(e -> {
            boolean old = now - e.raisedAt() >= lifetimeTicks;
            if (old) out.add(e.id());
            return old;
        });
        return out;
    }

    /** Forgets one (it died or was dismissed). */
    public boolean remove(String id) {
        return entries.removeIf(e -> e.id().equals(id));
    }

    /** The oldest thrall's id (the one a tithe or a sacrifice takes first), or null. */
    public String oldest() {
        return entries.isEmpty() ? null : entries.get(0).id();
    }
}
