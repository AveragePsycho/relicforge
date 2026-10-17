package com.jams.relicforge.core.archivist.writing;

import com.jams.relicforge.core.archivist.writing.WritingSheet.Line;
import com.jams.relicforge.core.archivist.writing.WritingSheet.Topic;
import com.jams.relicforge.core.axis.AxisEntry;
import com.jams.relicforge.core.axis.AxisPool;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.generation.RelicComposer;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.rank.Bargains;
import com.jams.relicforge.core.rank.CalamityKind;
import com.jams.relicforge.core.rank.Calamities;
import com.jams.relicforge.core.rank.RankTraits;
import com.jams.relicforge.core.relic.Leveling;
import com.jams.relicforge.core.relic.Mutation;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.core.role.Boons;
import com.jams.relicforge.core.role.Roles;
import com.jams.relicforge.core.signature.Signature;
import com.jams.relicforge.core.signature.SignatureGenerator;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Writing a relic with Original Ink (the Archivist finale, section 8; Jams F11 A: everything chosen, up to the top of
 * its rank's range, within the roll rules, Mythic allowed).
 *
 * <p>The lines are the generator's own steps in its own order ({@link com.jams.relicforge.core.generation.RelicGenerator}):
 * rank, roles, delivery, form, trigger, boon, payloads, motifs, modifiers, elements, then the two dormant shifts, potency,
 * a Mythic's calamity, a Fabled or Mythic price, the signature and the name. Each line offers exactly what the generator
 * could have put there given everything above it (every entry {@link AxisEntry#fits fits} the tags so far, a reactive
 * relic takes no held or conjured delivery, a pure passive only its boon's motifs and the modifiers that change its boon,
 * rf259's excludes ride on the entries themselves), so a written relic is always one that could have been rolled: only
 * the luck is gone. Every slot the generator would fill must be filled. An origin's entries (a Backrooms floor's) may be
 * written too; an entry a datapack weighs at 0 may not.
 *
 * <p>Values: potency up to {@link #TOP_POTENCY}, the top of every relic's range. The signature is chosen from
 * {@link #SIGNATURES} candidates the relic's seed deals, turned through like pages; the calamity's numbers are composed
 * from the seed, as a rolled Mythic's are.
 */
public final class RelicWriting {
    public static final double LOW_POTENCY = 0.85, TOP_POTENCY = 1.15;
    /** How many signatures a writing may turn through. */
    public static final int SIGNATURES = 1000;
    public static final int NAME_LENGTH = 60;

    public static final String RANK = "rank", ROLE = "role", DELIVERY = "delivery", FORM = "form", TRIGGER = "trigger", BOON = "boon",
            PAYLOAD = "payload", MOTIF = "motif", MODIFIER = "modifier", ELEMENT = "element", SHIFT = "shift", POTENCY = "potency",
            CALAMITY = "calamity", BARGAIN = "bargain", SIGNATURE = "signature", NAME = "name";

    /** A shift's values: the three plain kinds, or "motif:id" / "modifier:id" for an entry gained. */
    public static final String SHIFT_POTENCY = "potency", SHIFT_EFFICIENCY = "efficiency", SHIFT_TARGET = "extra_target";

    private final AxisPool pool;
    private final RelicComposer composer;

    public RelicWriting(AxisPool pool) {
        this.pool = pool;
        this.composer = new RelicComposer(pool);
    }

    /** Everything a resolved draft decided, enough to build the relic. */
    private record Parts(Rarity rarity, List<String> roles, String delivery, String form, String trigger, String boon,
                         List<String> payloads, List<String> motifs, List<String> modifiers, List<String> elements,
                         List<Mutation> dormant, double potency, String calamity, String bargain, int signature, String name) {}

    private record Resolved(WritingSheet sheet, Parts parts) {}

    /** The draft read through the rules: its lines, what each may take, and the draft with what no longer fits taken out. */
    public WritingSheet resolve(WritingDraft d) {
        return read(d).sheet;
    }

    /**
     * The relic a draft writes, or empty if it isn't finished or anything in it doesn't fit (the server writes only a
     * draft the rules leave exactly as it was sent).
     */
    public Optional<RelicGenome> write(WritingDraft d) {
        Resolved r = read(d);
        if (!r.sheet.complete() || !r.sheet.draft().values().equals(d.values())) return Optional.empty();
        return Optional.of(build(d.seed(), r.parts));
    }

    /** The relic the draft would write as it stands, finished or not (for the screen's preview), or empty with no rank or role yet. */
    public Optional<RelicGenome> preview(WritingDraft d) {
        Resolved r = read(d);
        if (r.parts == null) return Optional.empty();
        try {
            return Optional.of(build(d.seed(), r.parts));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    /** The name a relic written this way takes if the writer gives it none. */
    public String defaultName(WritingDraft d) {
        Resolved r = read(d);
        if (r.parts == null) return "";
        Parts p = r.parts;
        return composer.name(p.delivery, p.form, p.elements, p.motifs, p.roles, p.trigger, p.boon, new SeededRandom(d.seed()).fork("name"));
    }

    /** The signature candidate {@code k} of a draft (0 is the one its seed would have rolled), or empty with no rank or role yet. */
    public Optional<Signature> signature(WritingDraft d, int k) {
        Resolved r = read(d);
        return r.parts == null ? Optional.empty() : Optional.of(signature(d.seed(), r.parts, k));
    }

    // --- reading ------------------------------------------------------------------------------------------------------

    private Resolved read(WritingDraft d) {
        Map<String, String> out = new LinkedHashMap<>();
        List<Line> lines = new ArrayList<>();

        List<String> ranks = new ArrayList<>();
        for (Rarity r : Rarity.values()) ranks.add(r.id());
        String rankId = keep(d.get(RANK), ranks);
        lines.add(Line.choice(RANK, Topic.RANK, 0, ranks, rankId, true));
        put(out, RANK, rankId);
        if (rankId.isEmpty()) return new Resolved(WritingSheet.of(d.kind(), d.seed(), out, lines), null);
        Rarity rarity = Rarity.byId(rankId);

        // How it's used. The second role, from Rare up, is a choice too (the generator's is a chance).
        List<AxisEntry> roleEntries = new ArrayList<>();
        for (AxisEntry e : pool.entries(AxisType.ROLE)) {
            if (Roles.ALL.contains(e.id()) && usable(e) && e.fits(rarity, Set.of())) roleEntries.add(e);
        }
        String first = keep(d.get(ROLE + ":0"), ids(roleEntries));
        lines.add(Line.choice(ROLE + ":0", Topic.ROLE, 0, ids(roleEntries), first, true));
        put(out, ROLE + ":0", first);
        if (first.isEmpty()) return new Resolved(WritingSheet.of(d.kind(), d.seed(), out, lines), null);
        List<String> roles = new ArrayList<>(List.of(first));
        if (Roles.secondRoleChance(rarity) > 0) {
            List<String> seconds = new ArrayList<>();
            for (AxisEntry e : roleEntries) if (Roles.compatible(first, e.id())) seconds.add(e.id());
            String second = keep(d.get(ROLE + ":1"), seconds);
            lines.add(Line.choice(ROLE + ":1", Topic.ROLE, 1, seconds, second, false));
            put(out, ROLE + ":1", second);
            if (!second.isEmpty()) roles.add(second);
        }
        Set<String> roleTags = new LinkedHashSet<>();
        for (String id : roles) pool.get(AxisType.ROLE, id).ifPresent(e -> roleTags.addAll(e.provides()));
        boolean delivered = Roles.needsDelivery(roles);

        Set<String> tags = new LinkedHashSet<>();
        String delivery = "", form = "";
        if (delivered) {
            List<AxisEntry> deliveries = new ArrayList<>();
            for (AxisEntry e : pool.entries(AxisType.DELIVERY)) {
                if (usable(e) && e.fits(rarity, Set.of()) && RelicComposer.deliveryFitsRoles(e, roles)) deliveries.add(e);
            }
            delivery = keep(d.get(DELIVERY), ids(deliveries));
            lines.add(Line.choice(DELIVERY, Topic.DELIVERY, 0, ids(deliveries), delivery, true));
            put(out, DELIVERY, delivery);
            if (!delivery.isEmpty()) tags.addAll(pool.require(AxisType.DELIVERY, delivery).provides());
            if (tags.contains("conjured") || tags.contains("orbiting")) {
                form = one(FORM, Topic.FORM, AxisType.FORM, rarity, tags, d, out, lines);
            }
        }
        tags.addAll(roleTags);
        String trigger = roles.contains(Roles.REACTIVE) ? one(TRIGGER, Topic.TRIGGER, AxisType.TRIGGER, rarity, tags, d, out, lines) : "";
        String boon = roles.contains(Roles.PASSIVE) ? one(BOON, Topic.BOON, AxisType.BOON, rarity, tags, d, out, lines) : "";

        List<String> payloads = new ArrayList<>(), motifs = new ArrayList<>(), modifiers = new ArrayList<>(), elements = new ArrayList<>();
        if (delivered) {
            slots(PAYLOAD, Topic.PAYLOAD, pool.entries(AxisType.PAYLOAD), rarity.payloadSlots, e -> e.fits(rarity, tags), tags, d, out, lines, payloads);
            slots(MOTIF, Topic.MOTIF, pool.entries(AxisType.MOTIF), rarity.motifSlots, e -> e.fits(rarity, tags), tags, d, out, lines, motifs);
            slots(MODIFIER, Topic.MODIFIER, pool.entries(AxisType.MODIFIER), rarity.modifierSlots, e -> e.fits(rarity, tags), tags, d, out, lines, modifiers);
        } else {
            // A pure passive: only its boon's own motifs, and only the modifiers that change its boon (RelicComposer).
            tags.add(Roles.PASSIVE_ONLY);
            List<AxisEntry> own = new ArrayList<>();
            for (AxisEntry e : pool.entries(AxisType.MOTIF)) if (RelicComposer.isBoonMotif(e)) own.add(e);
            slots(MOTIF, Topic.MOTIF, own, Roles.boonMotifSlots(rarity), e -> e.fits(rarity, tags), tags, d, out, lines, motifs);
            Boons.Spec spec = Boons.get(boon).orElse(Boons.fallback(boon));
            slots(MODIFIER, Topic.MODIFIER, pool.entries(AxisType.MODIFIER), rarity.modifierSlots, e -> {
                if (!RelicComposer.relevantToBoon(e, spec) || !rarity.atLeast(e.minRarity())) return false;
                for (String t : e.excludes()) if (tags.contains(t)) return false;
                return true;
            }, tags, d, out, lines, modifiers);
        }
        slots(ELEMENT, Topic.ELEMENT, pool.entries(AxisType.ELEMENT), rarity.elementSlots, e -> e.fits(rarity, tags), tags, d, out, lines, elements);

        List<Mutation> dormant = shifts(rarity, tags, motifs, modifiers, d, out, lines);

        double potency = clamp(d.number(POTENCY, TOP_POTENCY), LOW_POTENCY, TOP_POTENCY);
        lines.add(Line.number(POTENCY, Topic.POTENCY, 0, LOW_POTENCY, TOP_POTENCY, potency, ""));
        out.put(POTENCY, WritingDraft.format(potency));

        String calamity = "";
        if (rarity == Rarity.MYTHIC) {
            List<String> kinds = new ArrayList<>();
            for (CalamityKind k : Calamities.all()) kinds.add(k.id());
            calamity = keep(d.get(CALAMITY), kinds);
            lines.add(Line.choice(CALAMITY, Topic.CALAMITY, 0, kinds, calamity, !kinds.isEmpty()));
            put(out, CALAMITY, calamity);
        }
        String bargain = "";
        if (rarity.atLeast(Rarity.FABLED)) {
            bargain = keep(d.get(BARGAIN), Bargains.ALL);
            lines.add(Line.choice(BARGAIN, Topic.BARGAIN, 0, Bargains.ALL, bargain, false));
            put(out, BARGAIN, bargain);
        }

        int signature = (int) clamp(Math.round(d.number(SIGNATURE, 0)), 0, SIGNATURES - 1);
        lines.add(new Line(SIGNATURE, Topic.SIGNATURE, 0, WritingSheet.Form.CYCLE, List.of(), String.valueOf(signature), false, true,
                0, SIGNATURES - 1, ""));
        out.put(SIGNATURE, String.valueOf(signature));

        String name = cleanName(d.get(NAME));
        lines.add(new Line(NAME, Topic.NAME, 0, WritingSheet.Form.TEXT, List.of(), name, false, true, 0, NAME_LENGTH, ""));
        put(out, NAME, name);

        Parts parts = new Parts(rarity, List.copyOf(roles), delivery, form, trigger, boon, payloads, motifs, modifiers, elements, dormant,
                potency, calamity, bargain, signature, name);
        return new Resolved(WritingSheet.of(d.kind(), d.seed(), out, lines), parts);
    }

    /** One entry of an axis that fits so far: a required line when anything fits, no line when nothing does. Adds its tags. */
    private String one(String key, Topic topic, AxisType axis, Rarity rarity, Set<String> tags, WritingDraft d, Map<String, String> out,
                       List<Line> lines) {
        List<AxisEntry> options = new ArrayList<>();
        for (AxisEntry e : pool.entries(axis)) if (usable(e) && e.fits(rarity, tags)) options.add(e);
        if (options.isEmpty()) return "";
        String pick = keep(d.get(key), ids(options));
        lines.add(Line.choice(key, topic, 0, ids(options), pick, true));
        put(out, key, pick);
        if (!pick.isEmpty()) tags.addAll(pool.require(axis, pick).provides());
        return pick;
    }

    /**
     * Up to {@code count} entries, as {@link RelicComposer#fill} picks them: each slot offers what fits the tags so far and
     * isn't already chosen, and the slots end where nothing more fits. The draft's picks are taken in order; one that no
     * longer fits is dropped and the rest move up.
     */
    private void slots(String key, Topic topic, List<AxisEntry> candidates, int count, Predicate<AxisEntry> fits, Set<String> tags,
                       WritingDraft d, Map<String, String> out, List<Line> lines, List<String> chosen) {
        List<String> wanted = new ArrayList<>();
        for (int i = 0; i < count; i++) if (!d.get(key + ":" + i).isEmpty()) wanted.add(d.get(key + ":" + i));
        int w = 0;
        for (int i = 0; i < count; i++) {
            List<String> options = new ArrayList<>();
            for (AxisEntry e : candidates) if (usable(e) && !chosen.contains(e.id()) && fits.test(e)) options.add(e.id());
            if (options.isEmpty()) return;
            String pick = "";
            while (w < wanted.size() && pick.isEmpty()) {
                String c = wanted.get(w++);
                if (options.contains(c)) pick = c;
            }
            lines.add(Line.choice(key + ":" + i, topic, i, options, pick, true));
            put(out, key + ":" + i, pick);
            if (!pick.isEmpty()) {
                chosen.add(pick);
                AxisType axis = candidates.get(0).axis();
                tags.addAll(pool.require(axis, pick).provides());
            }
        }
    }

    /** The two dormant shifts (levels 5 and 10), offered as {@link RelicComposer#rollMutations} could roll them. */
    private List<Mutation> shifts(Rarity rarity, Set<String> tags, List<String> motifs, List<String> modifiers, WritingDraft d,
                                  Map<String, String> out, List<Line> lines) {
        Set<String> running = new LinkedHashSet<>(tags);
        List<String> runningMotifs = new ArrayList<>(motifs), runningModifiers = new ArrayList<>(modifiers);
        boolean multi = running.contains("projectile") || running.contains("touch") || running.contains("channel") || running.contains("multi");
        boolean passiveOnly = running.contains(Roles.PASSIVE_ONLY);
        List<Mutation> dormant = new ArrayList<>();
        int[] levels = {Leveling.FIRST_SHIFT, Leveling.SECOND_SHIFT};
        for (int i = 0; i < levels.length; i++) {
            List<String> options = new ArrayList<>(List.of(SHIFT_POTENCY, SHIFT_EFFICIENCY));
            if (multi && !passiveOnly) options.add(SHIFT_TARGET);
            for (AxisEntry e : pool.entries(AxisType.MOTIF)) {
                boolean may = passiveOnly ? RelicComposer.isBoonMotif(e) : rarity.atLeast(Rarity.RARE);
                if (may && usable(e) && !runningMotifs.contains(e.id()) && e.fits(rarity, running)) options.add(MOTIF + ":" + e.id());
            }
            if (!passiveOnly) {
                for (AxisEntry e : pool.entries(AxisType.MODIFIER)) {
                    if (usable(e) && !runningModifiers.contains(e.id()) && e.fits(rarity, running)) options.add(MODIFIER + ":" + e.id());
                }
            }
            String key = SHIFT + ":" + i;
            String pick = keep(d.get(key), options);
            lines.add(Line.choice(key, Topic.SHIFT, i, options, pick, true).withDetail(String.valueOf(levels[i])));
            put(out, key, pick);
            if (pick.isEmpty()) continue;
            Mutation m = shift(levels[i], pick);
            dormant.add(m);
            if (m.kind() == Mutation.Kind.ADD_ENTRY) {
                (m.axis() == AxisType.MOTIF ? runningMotifs : runningModifiers).add(m.entryId());
                running.addAll(pool.require(m.axis(), m.entryId()).provides());
            }
        }
        return dormant;
    }

    /** A shift's value as a mutation at {@code level}. */
    public static Mutation shift(int level, String value) {
        if (value.startsWith(MOTIF + ":")) return Mutation.addEntry(level, AxisType.MOTIF, value.substring(MOTIF.length() + 1));
        if (value.startsWith(MODIFIER + ":")) return Mutation.addEntry(level, AxisType.MODIFIER, value.substring(MODIFIER.length() + 1));
        return Mutation.simple(level, switch (value) {
            case SHIFT_EFFICIENCY -> Mutation.Kind.EFFICIENCY;
            case SHIFT_TARGET -> Mutation.Kind.EXTRA_TARGET;
            default -> Mutation.Kind.POTENCY;
        });
    }

    // --- building -----------------------------------------------------------------------------------------------------

    private RelicGenome build(long seed, Parts p) {
        Rite calamity = Rite.NONE;
        if (p.rarity == Rarity.MYTHIC && !p.calamity.isEmpty()) {
            CalamityKind kind = Calamities.get(p.calamity).orElse(null);
            // On the same fork a rolled Mythic's calamity composes on, so its numbers follow the seed the same way.
            if (kind != null) calamity = Calamities.compose(kind, new SeededRandom(seed).fork("calamity"), p.elements);
        }
        String name = p.name.isBlank()
                ? composer.name(p.delivery, p.form, p.elements, p.motifs, p.roles, p.trigger, p.boon, new SeededRandom(seed).fork("name"))
                : p.name.strip();
        return new RelicGenome(seed, p.rarity, 1, p.potency, p.delivery, p.form, p.payloads, p.motifs, p.modifiers, p.elements, p.dormant,
                List.of(), name, p.roles, p.trigger, p.boon, signature(seed, p, p.signature), new RankTraits(calamity, p.bargain));
    }

    private static Signature signature(long seed, Parts p, int k) {
        List<String> components = new ArrayList<>();
        components.add(p.delivery);
        components.add(p.form);
        components.addAll(p.payloads);
        components.addAll(p.motifs);
        components.addAll(p.modifiers);
        components.add(p.boon);
        components.add(p.trigger);
        long s = k == 0 ? seed : Seeds.combine(seed, Seeds.ofString("written#" + k));
        return SignatureGenerator.generate(s, p.rarity, p.roles, p.elements, p.delivery, components);
    }

    // --- helpers ------------------------------------------------------------------------------------------------------

    /** A datapack switches an entry off by weighing it 0; those are never written. */
    private static boolean usable(AxisEntry e) {
        return e.weight() > 0;
    }

    static String keep(String value, List<String> options) {
        return value != null && options.contains(value) ? value : "";
    }

    static void put(Map<String, String> out, String key, String value) {
        if (value != null && !value.isEmpty()) out.put(key, value);
    }

    private static List<String> ids(List<AxisEntry> entries) {
        List<String> out = new ArrayList<>();
        for (AxisEntry e : entries) out.add(e.id());
        return out;
    }

    static double clamp(double v, double lo, double hi) {
        return Double.isNaN(v) ? hi : Math.max(lo, Math.min(hi, v));
    }

    /**
     * A written name: printable characters only, at most {@link #NAME_LENGTH} long. Spaces stay (the writer may be typing
     * one); the relic takes it trimmed, and a blank one leaves the name to the generator.
     */
    public static String cleanName(String raw) {
        if (raw == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length() && sb.length() < NAME_LENGTH; i++) {
            char c = raw.charAt(i);
            if (c >= ' ' && c != '§' && c != 127) sb.append(c);
        }
        return sb.toString();
    }
}
