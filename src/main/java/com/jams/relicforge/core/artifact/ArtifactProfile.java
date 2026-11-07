package com.jams.relicforge.core.artifact;

import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.compose.RuleBook;
import com.jams.relicforge.core.compose.Scope;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What one artifact does, worked out from its genome and the pool: its numbers (armour, damage,
 * speed, durability, mining), every stat it grants (implicits, material leanings, stat affixes),
 * the rule book it lends the wearer's relics (relic affixes), the rules it runs itself (gear
 * affixes), and the set it counts towards. Pure, so the tooltip and the runtime can't disagree.
 *
 * @param numbers  "armor", "toughness", "knockback_resistance", "damage", "speed", "reach",
 *                 "knockback", "durability", "mining_speed", "tier"; armour may add a burden
 *                 ({@link #BURDENS}: "move_speed", "stamina_regen", negative)
 * @param stats    stat (or core attribute) id to total, "{element}" filled in
 * @param affixes  each affix as rolled, in order, with its resolved stat values
 * @param setKey   the set it counts towards ("id" or "id/element"), or ""
 * @param sigils   the sigil stones set in it (rf270): their stats are in {@code stats}, their modifiers and relic
 *                 rules in the relic book; their gear rules stay with them (they fire at the stone's rank)
 * @param trait    the property it carries (rf490): its material's when it is made of one, its named alloy's, or null
 * @param alloy    the named alloy it is, or null
 */
public record ArtifactProfile(ArtifactGenome genome, ArtifactBase base, ArtifactMaterial material, Map<String, Double> numbers,
                              Map<String, Double> stats, List<Line> implicits, List<Rolled> affixes, RuleBook relicBook,
                              List<MotifRule> gearRules, String setKey, List<SigilProfile> sigils, Trait trait, ArtifactAlloy alloy) {

    /** A property as this piece carries it (rf490): its stat lines resolved and scaled, its modifiers and rules. */
    public record Trait(ArtifactProperty property, List<Line> stats, List<ProfileModifier> modifiers, List<MotifRule> rules) {}

    /** A stat the piece grants: the stat id (element filled in) and its value. */
    public record Line(String stat, double value) {}

    /** An affix as this piece carries it. */
    public record Rolled(ArtifactAffix affix, String element, List<Line> stats, List<ProfileModifier> modifiers, List<MotifRule> rules) {}

    /** Base numbers an armour piece carries as a fixed cost, unscaled by rank or material: stat ids. */
    public static final List<String> BURDENS = List.of("move_speed", "stamina_regen");

    private static final double[] RARITY_SCALE = {1.0, 1.2, 1.45, 1.75, 2.1};

    public static double rarityScale(Rarity r) {
        return RARITY_SCALE[r.ordinal()];
    }

    /** Null when the base or material is gone (a datapack removed it). */
    public static ArtifactProfile of(ArtifactGenome g, ArtifactPool pool) {
        ArtifactBase base = pool.base(g.base()).orElse(null);
        ArtifactMaterial mat = pool.material(g.material()).orElse(null);
        if (base == null || mat == null) return null;

        double q = g.quality().scale();
        double power = mat.number("power", 1) * q * (1 + 0.04 * g.rarity().ordinal());
        double statScale = rarityScale(g.rarity()) * q;
        Map<String, Double> n = new LinkedHashMap<>();
        ArtifactKind k = g.kind();
        if (k.armor()) {
            n.put("armor", round(base.number("armor") * power));
            n.put("toughness", round((mat.number("toughness", 0) + base.number("toughness")) * q));
            n.put("knockback_resistance", round(mat.number("knockback", 0) + base.number("knockback")));
            // A heavy class's burden, per piece; better work sits lighter (Flawed x1.15 .. Perfect x0.85).
            for (String b : BURDENS) if (base.number(b) != 0) n.put(b, Math.round(base.number(b) * (2 - q) * 1000) / 1000.0);
        }
        if (k.category == ArtifactCategory.WEAPON || k.category == ArtifactCategory.TOOL) {
            n.put("damage", round(base.number("damage") * power));
            if (k != ArtifactKind.BOW) n.put("speed", base.number("speed"));
            if (base.number("reach") != 0) n.put("reach", base.number("reach"));
            if (base.number("knockback") != 0) n.put("knockback", base.number("knockback"));
        }
        if (k.category == ArtifactCategory.TOOL) {
            n.put("mining_speed", round(mat.number("mining_speed", 6) * q));
            n.put("tier", (double) mat.tier());
        }
        if (k.utility()) {
            // rf322: a utility piece's numbers are what it does: better material and work give more charges, faster back,
            // further and longer. Its durability is its charges.
            n.put("charges", (double) Math.max(1, Math.round(base.number("charges") * power)));
            n.put("recharge", round(base.number("recharge") / power));
            if (base.number("range") != 0) n.put("range", round(base.number("range") * power));
            if (base.number("duration") != 0) n.put("duration", round(base.number("duration") * power));
            // Abyss step 3: a Rebreather's breath, in air (a full breath is 300), never more than a full one.
            if (base.number("air") != 0) n.put("air", Math.min(MAX_AIR, round(base.number("air") * power)));
        } else if (k.wears()) {
            double dur = k.armor() ? mat.number("durability", 1) : mat.number("tool_durability", 1);
            n.put("durability", (double) Math.max(1, Math.round(base.number("durability") * dur * q)));
        }

        Map<String, Double> stats = new LinkedHashMap<>();
        List<Line> implicits = new ArrayList<>();
        for (int i = 0; i < base.implicits().size(); i++) {
            StatLine s = base.implicits().get(i);
            implicits.add(add(stats, s.resolve(g.element()), s.value(ArtifactGenome.roll(g.baseRolls(), i), statScale)));
        }
        // A utility piece doesn't fight: its material's leanings (stats while held) don't come with it.
        // rf490: an alloy's materials each lend theirs, weighed by share (Alloying.weights); a pure piece's weigh 1.
        List<Double> weights = Alloying.weights(g.alloy());
        for (int i = 0; i < (k.utility() ? 0 : mat.leanings().size()); i++) {
            StatLine s = mat.leanings().get(i);
            implicits.add(add(stats, s.resolve(g.element()), s.value(ArtifactGenome.roll(g.materialRolls(), i), statScale * weights.get(0))));
        }
        for (int p = 0; p < (k.utility() ? 0 : g.alloy().parts().size()); p++) {
            ArtifactGenome.Part part = g.alloy().parts().get(p);
            ArtifactMaterial pm = pool.material(part.material()).orElse(null);
            if (pm == null) continue;
            String e = part.element().isEmpty() ? g.element() : part.element();
            for (int i = 0; i < pm.leanings().size(); i++) {
                StatLine s = pm.leanings().get(i);
                implicits.add(add(stats, s.resolve(e), s.value(ArtifactGenome.roll(part.rolls(), i), statScale * weights.get(p + 1))));
            }
        }

        List<Rolled> rolled = new ArrayList<>();
        List<ProfileModifier> mods = new ArrayList<>();
        List<MotifRule> relicRules = new ArrayList<>();
        List<MotifRule> gearRules = new ArrayList<>();
        for (ArtifactGenome.Affix a : g.affixes()) {
            ArtifactAffix def = pool.affix(a.id()).orElse(null);
            if (def == null) continue;
            String e = a.element().isEmpty() ? g.element() : a.element();
            List<Line> lines = new ArrayList<>();
            for (int i = 0; i < def.stats().size(); i++) {
                StatLine s = def.stats().get(i);
                lines.add(add(stats, s.resolve(e), s.value(ArtifactGenome.roll(a.rolls(), i), statScale)));
            }
            List<ProfileModifier> m = resolveModifiers(def.modifiers(), e);
            List<MotifRule> r = resolveRules(def.rules(), e);
            if (def.kind() == ArtifactAffix.Kind.GEAR) gearRules.addAll(r);
            else relicRules.addAll(r);
            mods.addAll(m);
            rolled.add(new Rolled(def, e, lines, m, r));
        }
        List<SigilProfile> sigils = new ArrayList<>();
        for (SigilGenome sg : g.sigils()) {
            SigilProfile sp = SigilProfile.of(sg, pool, g.element());
            if (sp == null) continue;
            for (Line l : sp.allStats()) stats.merge(l.stat(), l.value(), Double::sum);
            mods.addAll(sp.modifiers());
            relicRules.addAll(sp.relicRules());
            sigils.add(sp);
        }
        // rf490: a piece of one material carries its material's property, a named alloy its own, a plain mix none.
        ArtifactAlloy named = pool.alloy(g.alloy().named()).orElse(null);
        ArtifactProperty prop = k.utility() ? ArtifactProperty.NONE
                : g.alloy().isEmpty() ? mat.property() : named != null ? named.property() : ArtifactProperty.NONE;
        Trait trait = null;
        if (!prop.isEmpty()) {
            List<Line> lines = new ArrayList<>();
            for (StatLine s : prop.stats()) lines.add(add(stats, s.resolve(g.element()), s.value(0.5, statScale)));
            List<ProfileModifier> m = resolveModifiers(prop.modifiers(), g.element());
            List<MotifRule> r = resolveRules(prop.rules(), g.element());
            mods.addAll(m);
            gearRules.addAll(r);
            trait = new Trait(prop, lines, m, r);
        }
        if (k.utility()) applyUtility(n, stats);
        String setKey = mat.set().isEmpty() ? "" : ArtifactSet.key(mat.set(), mat.elemental() ? g.element() : "");
        RuleBook book = relicRules.isEmpty() && mods.isEmpty() ? RuleBook.EMPTY : new RuleBook(relicRules, mods);
        return new ArtifactProfile(g, base, mat, n, stats, implicits, rolled, book, gearRules, setKey, List.copyOf(sigils), trait, named);
    }

    /** Whether gear rule {@code i} is its property's (rf491): those come last. */
    public boolean propertyRule(int i) {
        return trait != null && i >= gearRules.size() - trait.rules().size();
    }

    /**
     * rf322: the utility affixes' lines (shares: more charges, a faster recharge, further, longer) work on the piece's
     * numbers, not the wearer: they come out of the stats and into the numbers.
     */
    public static final List<String> UTILITY_STATS = List.of("utility_charges", "utility_recharge", "utility_range", "utility_duration",
            "utility_air");

    /** A full breath (vanilla's air supply), the most a Rebreather's breath gives back. */
    public static final double MAX_AIR = 300;

    private static void applyUtility(Map<String, Double> n, Map<String, Double> stats) {
        double charges = stats.getOrDefault("utility_charges", 0.0);
        if (charges != 0) n.put("charges", (double) Math.max(1, Math.round(n.getOrDefault("charges", 1.0) * (1 + charges))));
        double recharge = stats.getOrDefault("utility_recharge", 0.0);
        if (recharge != 0) n.put("recharge", round(n.getOrDefault("recharge", 0.0) * Math.max(0.2, 1 - recharge)));
        for (String key : List.of("range", "duration", "air")) {
            double share = stats.getOrDefault("utility_" + key, 0.0);
            if (share != 0 && n.containsKey(key)) n.put(key, round(n.get(key) * (1 + share)));
        }
        if (n.containsKey("air")) n.put("air", Math.min(MAX_AIR, n.get("air")));
        n.put("durability", n.getOrDefault("charges", 1.0));
        stats.keySet().removeAll(UTILITY_STATS);
    }

    /** The set's bonuses active at this many pieces, element filled in. */
    public static List<SetBonus> setBonuses(ArtifactPool pool, String setKey, int pieces) {
        ArtifactSet set = pool.set(ArtifactSet.idOf(setKey)).orElse(null);
        if (set == null) return List.of();
        String e = ArtifactSet.elementOf(setKey);
        List<SetBonus> out = new ArrayList<>();
        for (Map.Entry<Integer, ArtifactSet.Bonus> b : set.bonuses().entrySet()) out.add(resolve(b.getValue(), b.getKey(), pieces >= b.getKey(), e));
        return out;
    }

    /**
     * rf321: a set's perk for one of its materials (the Fixtures' per-level perks), on while that material is worn; null
     * if the set gives that material none. Its {@code pieces} is 0.
     */
    public static SetBonus materialBonus(ArtifactPool pool, String setKey, String material, boolean worn) {
        ArtifactSet set = pool.set(ArtifactSet.idOf(setKey)).orElse(null);
        ArtifactSet.Bonus bonus = set == null ? null : set.materials().get(material);
        return bonus == null ? null : resolve(bonus, 0, worn, ArtifactSet.elementOf(setKey));
    }

    /** rf321: whether a set counts its different materials rather than its pieces. */
    public static boolean countsMaterials(ArtifactPool pool, String setKey) {
        return pool.set(ArtifactSet.idOf(setKey)).map(ArtifactSet::byMaterial).orElse(false);
    }

    private static SetBonus resolve(ArtifactSet.Bonus bonus, int pieces, boolean active, String e) {
        List<Line> lines = new ArrayList<>();
        for (StatLine s : bonus.stats()) lines.add(new Line(s.resolve(e), s.value(0.5, 1)));
        return new SetBonus(pieces, active, lines, resolveModifiers(bonus.modifiers(), e), resolveRules(bonus.rules(), e));
    }

    /** A set's display name, element filled in. */
    public static String setName(ArtifactPool pool, String setKey) {
        return pool.set(ArtifactSet.idOf(setKey)).map(s -> ArtifactNames.fill(s.name(), ArtifactSet.elementOf(setKey))).orElse(setKey);
    }

    /** One tier of a set's bonus: active once {@code pieces} are worn. Rules are gear rules (the wearer's own). */
    public record SetBonus(int pieces, boolean active, List<Line> stats, List<ProfileModifier> modifiers, List<MotifRule> rules) {
        public RuleBook book() {
            return modifiers.isEmpty() ? RuleBook.EMPTY : new RuleBook(List.of(), modifiers);
        }
    }

    /**
     * The relic the piece's own rules fire as (gear rules need a firing to hang on): no delivery to
     * speak of, the piece's element (or its first elemental affix's), its rarity. Rule damage is a share of what a relic of that rank
     * deals.
     */
    public RelicGenome relic() {
        String e = genome.element();
        for (Rolled r : affixes) if (e.isEmpty() && !r.element().isEmpty()) e = r.element();
        List<String> elements = e.isEmpty() ? List.of() : List.of(e);
        return new RelicGenome(genome.seed(), genome.rarity(), 1, 1.0, "touch", "", List.of(), List.of(), List.of(), elements,
                List.of(), List.of(), genome.name(), com.jams.relicforge.core.role.Roles.DEFAULT, "", "",
                com.jams.relicforge.core.signature.Signature.NONE); // a stand-in: no signature of its own
    }

    /** rf753: this profile with other numbers and stats (a cast piece's workmanship, core.workshop.Workmanship). */
    public ArtifactProfile withNumbers(Map<String, Double> numbers, Map<String, Double> stats) {
        return new ArtifactProfile(genome, base, material, numbers, stats, implicits, affixes, relicBook, gearRules, setKey, sigils, trait, alloy);
    }

    public double number(String key) {
        return numbers.getOrDefault(key, 0.0);
    }

    /** The armour class its base declares, or null. */
    public ArmorClass armorClass() {
        return ArmorClass.of(base);
    }

    public int durability() {
        return (int) Math.round(number("durability"));
    }

    // --- helpers --------------------------------------------------------------------------------

    private static Line add(Map<String, Double> into, String stat, double value) {
        into.merge(stat, value, Double::sum);
        return new Line(stat, value);
    }

    private static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }

    static boolean mentionsElement(Scope s) {
        for (Set<String> set : List.of(s.any(), s.all(), s.none())) for (String t : set) if (t.contains("{element}")) return true;
        return false;
    }

    static Scope resolve(Scope s, String element) {
        if (!mentionsElement(s)) return s;
        return new Scope(fill(s.any(), element), fill(s.all(), element), fill(s.none(), element));
    }

    private static Set<String> fill(Set<String> tags, String element) {
        Set<String> out = new LinkedHashSet<>();
        for (String t : tags) out.add(ArtifactNames.fill(t, element));
        return out;
    }

    static List<ProfileModifier> resolveModifiers(List<ProfileModifier> mods, String element) {
        List<ProfileModifier> out = new ArrayList<>();
        for (ProfileModifier m : mods) out.add(new ProfileModifier(m.stat(), m.add(), m.multiply(), resolve(m.scope(), element)));
        return out;
    }

    static List<MotifRule> resolveRules(List<MotifRule> rules, String element) {
        List<MotifRule> out = new ArrayList<>();
        for (MotifRule r : rules) {
            List<EffectSpec> actions = new ArrayList<>();
            for (EffectSpec a : r.actions()) actions.add(fillSpec(a, element));
            out.add(new MotifRule(r.when(), r.conditions(), actions, resolve(r.scope(), element)));
        }
        return out;
    }

    /** "{element}" in a string parameter (a status effect named for the element, say). */
    private static EffectSpec fillSpec(EffectSpec a, String element) {
        boolean any = false;
        for (Object v : a.params().values()) if (v instanceof String s && s.contains("{element}")) any = true;
        if (!any && a.children().isEmpty()) return a;
        Map<String, Object> p = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : a.params().entrySet()) {
            Object v = e.getValue();
            if (v instanceof String s) v = ArtifactNames.fill(s, element);
            else if (e.getKey().equals("effects")) {
                List<EffectSpec> kids = new ArrayList<>();
                for (EffectSpec c : a.children()) kids.add(fillSpec(c, element));
                v = kids;
            }
            p.put(e.getKey(), v);
        }
        return new EffectSpec(a.type(), p);
    }
}
