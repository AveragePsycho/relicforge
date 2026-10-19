package com.jams.relicforge.core.puppet;

import com.jams.relicforge.core.data.Json;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.summon.ThrallRecipe;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * A puppeteer's relic: the workbench of frames its kills left, oldest first, the puppets built from them, and the
 * puppet being drafted on the bench (which frame is its body, which frames give it parts, what rig it gets).
 * Immutable: the relic stack keeps it as JSON and every change returns a new one.
 *
 * <p>The difference from a necromancer's ossuary is the point of it: an ossuary is a memory that never runs out
 * and raises the same thrall over and over for a while; a workbench is stock, spent once to build a puppet that
 * is kept, mended and named.
 */
public record Troupe(List<Frame> frames, List<Puppet> puppets, ThrallRecipe draft, String draftRig, long serial) {
    public static final Troupe EMPTY = new Troupe(List.of(), List.of(), ThrallRecipe.NONE, Rigs.BLADES, 0);

    public Troupe {
        frames = List.copyOf(frames);
        puppets = List.copyOf(puppets);
        draft = draft == null ? ThrallRecipe.NONE : draft.within(frames.size());
        draftRig = draftRig == null || !Rigs.ALL.contains(draftRig) ? Rigs.BLADES : draftRig;
    }

    public boolean isEmpty() {
        return frames.isEmpty() && puppets.isEmpty();
    }

    /**
     * Keeps {@code f} on the bench; past {@code capacity} the oldest frame goes (and the draft forgets what pointed
     * at it). The same creature is never kept twice.
     */
    public Troupe withFrame(Frame f, int capacity) {
        if (capacity <= 0) return this;
        for (Frame k : frames) if (k.remains().seed() == f.remains().seed() && k.remains().source().equals(f.remains().source())) return this;
        List<Frame> out = new ArrayList<>(frames);
        out.add(f);
        ThrallRecipe d = draft;
        while (out.size() > capacity) {
            out.remove(0);
            d = d.shifted();
        }
        return new Troupe(out, puppets, d, draftRig, serial);
    }

    public Troupe withDraft(ThrallRecipe d) {
        return new Troupe(frames, puppets, d, draftRig, serial);
    }

    public Troupe withDraftRig(String rig) {
        return new Troupe(frames, puppets, draft, rig, serial);
    }

    public Troupe withPuppet(int i, Puppet p) {
        if (i < 0 || i >= puppets.size()) return this;
        List<Puppet> out = new ArrayList<>(puppets);
        out.set(i, p);
        return new Troupe(frames, out, draft, draftRig, serial);
    }

    public int indexOf(long id) {
        for (int i = 0; i < puppets.size(); i++) if (puppets.get(i).id() == id) return i;
        return -1;
    }

    public Puppet puppet(long id) {
        int i = indexOf(id);
        return i < 0 ? null : puppets.get(i);
    }

    /** The troupe with puppet {@code id} at {@code condition} (it came back, or broke). */
    public Troupe withCondition(long id, double condition) {
        int i = indexOf(id);
        return i < 0 ? this : withPuppet(i, puppets.get(i).withCondition(condition));
    }

    public boolean hasBossPuppet() {
        return puppets.stream().anyMatch(p -> p.frame().boss());
    }

    /** Why the draft can't be built now ({@code panel.relicforge.troupe.why.*}), or null when it can. */
    public String refusal(PuppetSpec spec) {
        if (frames.isEmpty()) return "no_frames";
        if (puppets.size() >= spec.fingers()) return "no_fingers";
        Frame base = frames.get(draft.baseIn(frames.size()));
        if (base.boss() && (!spec.boss() || hasBossPuppet())) return spec.boss() ? "one_boss" : "boss";
        if (!Rigs.allowed(draftRig, spec.rank())) return "rig";
        return null;
    }

    /**
     * Builds the draft: a new puppet wearing {@code body} (the draft's body as the bench built it, genome JSON),
     * spending its frame and every frame it took a part from. Unchanged when it {@link #refusal can't}.
     */
    public Troupe build(PuppetSpec spec, String body) {
        if (refusal(spec) != null) return this;
        int baseIndex = draft.baseIn(frames.size());
        Frame base = frames.get(baseIndex);
        Set<Integer> spent = new TreeSet<>();
        spent.add(baseIndex);
        int grafts = 0;
        for (ThrallRecipe.Graft g : draft.grafts()) {
            if (grafts >= spec.parts()) break;
            if (g.donor() >= 0 && g.donor() < frames.size()) spent.add(g.donor());
            grafts++;
        }
        List<Frame> left = new ArrayList<>();
        for (int i = 0; i < frames.size(); i++) if (!spent.contains(i)) left.add(frames.get(i));
        long next = serial + 1;
        long id = Seeds.combine(base.remains().seed(), next);
        List<Puppet> ps = new ArrayList<>(puppets);
        ps.add(new Puppet(id, "", base, body, draftRig, 1));
        return new Troupe(left, ps, ThrallRecipe.NONE, draftRig, next);
    }

    /** Scraps puppet {@code i}: it's gone, and its frame goes back on the bench if there's room. */
    public Troupe scrap(int i, int capacity) {
        if (i < 0 || i >= puppets.size()) return this;
        List<Puppet> ps = new ArrayList<>(puppets);
        Puppet gone = ps.remove(i);
        Troupe t = new Troupe(frames, ps, draft, draftRig, serial);
        return frames.size() < capacity ? t.withFrame(gone.frame(), capacity) : t;
    }

    /** Puppets past {@code fingers} (the relic was changed under them) stay kept but can't go out. */
    public boolean playable(int index, PuppetSpec spec) {
        return index >= 0 && index < Math.min(puppets.size(), spec.fingers()) && !puppets.get(index).broken();
    }

    public String toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Object> fs = new ArrayList<>();
        for (Frame f : frames) fs.add(f.toMap());
        m.put("frames", fs);
        List<Object> ps = new ArrayList<>();
        for (Puppet p : puppets) ps.add(p.toMap());
        m.put("puppets", ps);
        if (!draft.none()) m.put("draft", draft.toMap());
        m.put("rig", draftRig);
        m.put("serial", Long.toString(serial));
        return Json.write(m);
    }

    public static Troupe fromJson(String text) {
        if (text == null || text.isBlank()) return EMPTY;
        try {
            Map<String, Object> m = Json.parseObject(text);
            List<Frame> fs = new ArrayList<>();
            if (m.get("frames") instanceof List<?> l) for (Object o : l) if (o instanceof Map<?, ?> fm) fs.add(Frame.fromMap(fm));
            List<Puppet> ps = new ArrayList<>();
            if (m.get("puppets") instanceof List<?> l) {
                for (Object o : l) {
                    if (!(o instanceof Map<?, ?> pm)) continue;
                    try {
                        ps.add(Puppet.fromMap(pm));
                    } catch (RuntimeException e) {
                        // one unreadable puppet doesn't cost the rest
                    }
                }
            }
            ThrallRecipe d = m.get("draft") instanceof Map<?, ?> dm ? ThrallRecipe.fromMap(dm) : ThrallRecipe.NONE;
            long serial;
            try {
                serial = Long.parseLong(m.get("serial") instanceof String s ? s : "0");
            } catch (NumberFormatException e) {
                serial = ps.size();
            }
            return new Troupe(fs, ps, d, m.get("rig") instanceof String s ? s : Rigs.BLADES, serial);
        } catch (RuntimeException e) {
            return EMPTY;
        }
    }
}
