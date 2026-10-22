package com.jams.relicforge.artifact;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.RuleBook;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything a creature's artifacts add up to (either side; the client works it out for its own
 * tooltips and numbers): the pieces that count (armour in its slots, a weapon or tool in the main
 * hand, the Spatial Core's trinkets and any worn in Curios slots), how many of each set, the rule book they lend relics (relic
 * affixes and set modifiers), the rules they run themselves (gear affixes and set rules), and the
 * stats that don't come through the item's own attribute modifiers (trinkets and set bonuses).
 */
public record ArtifactLoadout(List<Piece> pieces, Map<String, Integer> setCounts, RuleBook book, List<GearRule> gearRules,
                              Map<String, Double> extraStats, Map<String, java.util.Set<String>> setMaterials) {
    public static final ArtifactLoadout EMPTY = new ArtifactLoadout(List.of(), Map.of(), RuleBook.EMPTY, List.of(), Map.of(), Map.of());

    /**
     * A piece that counts, and where: "head", "chest", "legs", "feet", "mainhand", or "trinket0".."trinket3"
     * for the core's slots and "trinket4" on for pieces worn in Curios slots, or (rf398) "title0".."title2" for worn
     * titles.
     */
    /** A worn piece; {@code mode} is its property's (rf494, PropertyMode). */
    public record Piece(ArtifactProfile profile, String where, PropertyMode mode) {
        public Piece(ArtifactProfile profile, String where) {
            this(profile, where, PropertyMode.ON);
        }
    }

    /**
     * A rule a piece (or a set) runs for its wearer.
     *
     * @param source the piece whose rank and element the rule's numbers come from
     * @param key    stable per rule, for its cooldown
     * @param as     the relic it fires as when not the piece's own (a sigil stone's rules fire at the stone's rank,
     *               rf270), or null
     */
    public record GearRule(MotifRule rule, ArtifactProfile source, String key, @javax.annotation.Nullable com.jams.relicforge.core.relic.RelicGenome as,
                           boolean silent) {
        public GearRule(MotifRule rule, ArtifactProfile source, String key, @javax.annotation.Nullable com.jams.relicforge.core.relic.RelicGenome as) {
            this(rule, source, key, as, false);
        }

        public GearRule(MotifRule rule, ArtifactProfile source, String key) {
            this(rule, source, key, null, false);
        }

        /** The relic the rule fires as. */
        public com.jams.relicforge.core.relic.RelicGenome relic() {
            return as != null ? as : source.relic();
        }

        /** Whether it came from a sigil stone ("<where>/sigil<n>/<i>"). */
        public boolean sigil() {
            return key.contains("/sigil");
        }

        /**
         * What its cooldown is kept under: its key, except a sigil's, which is shared by every piece carrying that
         * sigil ("sigil/<id>/<i>"), so the same sigil on two pieces doesn't fire twice as often.
         */
        public String cooldownKey() {
            if (!sigil()) return key;
            int at = key.indexOf("/sigil");
            int id = key.indexOf('/', at + 1);
            return "sigil" + key.substring(id);
        }

        /** Where the piece it came from is: "mainhand", "head", "trinket0"... */
        public String where() {
            int slash = key.indexOf('/');
            return slash < 0 ? key : key.substring(0, slash);
        }
    }

    private static final EquipmentSlot[] WORN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND};

    public static ArtifactLoadout of(LivingEntity e, List<ItemStack> trinkets) {
        trinkets = com.jams.relicforge.compat.CuriosCompat.withCurios(e, trinkets);
        List<Piece> pieces = new ArrayList<>();
        for (EquipmentSlot slot : WORN) {
            ItemStack stack = e.getItemBySlot(slot);
            if (!(stack.getItem() instanceof ArtifactItem item) || ArtifactItem.slotOf(item.kind()) != slot) continue;
            ArtifactProfile p = ArtifactNbt.profile(stack);
            if (p != null) pieces.add(new Piece(p, slot.getName(), PropertyMode.of(stack)));
        }
        for (int i = 0; i < trinkets.size(); i++) {
            ItemStack stack = trinkets.get(i);
            if (!(stack.getItem() instanceof ArtifactItem item) || !item.kind().trinket()) continue;
            ArtifactProfile p = ArtifactNbt.profile(stack);
            if (p != null) pieces.add(new Piece(p, "trinket" + i, PropertyMode.of(stack)));
        }
        // rf398: worn titles count as pieces too.
        if (e instanceof net.minecraft.world.entity.player.Player player) pieces.addAll(com.jams.relicforge.research.TitleLoadout.pieces(player));
        if (pieces.isEmpty()) return EMPTY;

        Map<String, Integer> sets = new LinkedHashMap<>();
        Map<String, java.util.Set<String>> materials = new LinkedHashMap<>();
        Map<String, ArtifactProfile> materialSource = new HashMap<>();
        Map<String, ArtifactProfile> setSource = new HashMap<>();
        RuleBook book = RuleBook.EMPTY;
        List<GearRule> rules = new ArrayList<>();
        Map<String, Double> extra = new LinkedHashMap<>();
        for (Piece piece : pieces) {
            ArtifactProfile p = piece.profile();
            book = book.plus(p.relicBook());
            for (int i = 0; i < p.gearRules().size(); i++) {
                // rf494: a piece's property can be set silent or off (PropertyMode).
                boolean property = p.propertyRule(i);
                if (property && piece.mode() == PropertyMode.OFF) continue;
                rules.add(new GearRule(p.gearRules().get(i), p, piece.where() + "/" + i, null, property && piece.mode() == PropertyMode.SILENT));
            }
            // rf270: a sigil stone's rules fire at the stone's own rank and element.
            for (int n = 0; n < p.sigils().size(); n++) {
                com.jams.relicforge.core.artifact.SigilProfile sp = p.sigils().get(n);
                com.jams.relicforge.core.relic.RelicGenome as = sp.relic();
                for (int i = 0; i < sp.gearRules().size(); i++) {
                    rules.add(new GearRule(sp.gearRules().get(i), p, piece.where() + "/sigil" + n + "/" + sp.def().id() + "/" + i, as));
                }
            }
            if (p.genome().kind().trinket()) p.stats().forEach((k, v) -> extra.merge(k, v, Double::sum));
            if (!p.setKey().isEmpty()) {
                sets.merge(p.setKey(), 1, Integer::sum);
                setSource.merge(p.setKey(), p, (a, b) -> a.genome().rarity().ordinal() >= b.genome().rarity().ordinal() ? a : b);
                materials.computeIfAbsent(p.setKey(), k -> new java.util.LinkedHashSet<>()).add(p.genome().material());
                materialSource.merge(p.setKey() + "|" + p.genome().material(), p,
                        (a, b) -> a.genome().rarity().ordinal() >= b.genome().rarity().ordinal() ? a : b);
            }
        }
        // rf321: a set that counts materials (the Fixtures: Backrooms levels) counts each material once, and gives each its perk.
        for (Map.Entry<String, java.util.Set<String>> s : materials.entrySet()) {
            if (!ArtifactProfile.countsMaterials(RelicContent.artifacts(), s.getKey())) continue;
            sets.put(s.getKey(), s.getValue().size());
            for (String material : s.getValue()) {
                ArtifactProfile.SetBonus b = ArtifactProfile.materialBonus(RelicContent.artifacts(), s.getKey(), material, true);
                if (b == null) continue;
                for (ArtifactProfile.Line l : b.stats()) extra.merge(l.stat(), l.value(), Double::sum);
                book = book.plus(b.book());
                for (int i = 0; i < b.rules().size(); i++) {
                    rules.add(new GearRule(b.rules().get(i), materialSource.get(s.getKey() + "|" + material), "set/" + s.getKey() + "/" + material + "/" + i));
                }
            }
        }
        for (Map.Entry<String, Integer> s : sets.entrySet()) {
            for (ArtifactProfile.SetBonus b : ArtifactProfile.setBonuses(RelicContent.artifacts(), s.getKey(), s.getValue())) {
                if (!b.active()) continue;
                for (ArtifactProfile.Line l : b.stats()) extra.merge(l.stat(), l.value(), Double::sum);
                book = book.plus(b.book());
                for (int i = 0; i < b.rules().size(); i++) {
                    rules.add(new GearRule(b.rules().get(i), setSource.get(s.getKey()), "set/" + s.getKey() + "/" + b.pieces() + "/" + i));
                }
            }
        }
        Map<String, java.util.Set<String>> worn = new LinkedHashMap<>();
        materials.forEach((k, v) -> worn.put(k, java.util.Set.copyOf(v)));
        return new ArtifactLoadout(List.copyOf(pieces), Map.copyOf(sets), book, List.copyOf(rules), Map.copyOf(extra), Map.copyOf(worn));
    }

    /** How many of a set count: pieces, or (rf321) different materials for a set that counts those. */
    public int setCount(String key) {
        return setCounts.getOrDefault(key, 0);
    }

    /** rf321: whether a piece of this material of this set is on. */
    public boolean wears(String setKey, String material) {
        return setMaterials.getOrDefault(setKey, java.util.Set.of()).contains(material);
    }

    /** Whether the local player wears this set's material (false off the client). */
    public static boolean clientWears(String setKey, String material) {
        return com.jams.relicforge.client.ClientCoreState.artifacts().wears(setKey, material);
    }

    /** How many pieces of a set the local player has on (0 off the client). */
    public static int clientSetCount(String key) {
        return com.jams.relicforge.client.ClientCoreState.artifacts().setCount(key);
    }

    public boolean has(ArtifactKind kind) {
        for (Piece p : pieces) if (p.profile().genome().kind() == kind) return true;
        return false;
    }
}
