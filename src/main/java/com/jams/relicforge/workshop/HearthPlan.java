package com.jams.relicforge.workshop;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.artifact.Alloying;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactMaterial;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.fusion.ForgeEvaluator;
import com.jams.relicforge.core.fusion.Fusion;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.stats.Stats;
import com.jams.relicforge.core.sundry.SundryRules;
import com.jams.relicforge.core.workshop.JobKind;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.item.RelicShardItem;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * What the Hearth's contents would make, worked out the same way on both sides so the screen
 * can say it before the player commits:
 * <ul>
 *   <li>two to five relics (and nothing else): a fusion; the inputs can't be more than two ranks apart;</li>
 *   <li>exactly ten shards of one rank: a relic formed from them;</li>
 *   <li>at least {@link #MATERIAL_COUNT} of one artifact material (iron, diamond, a Facsimile's plates...):
 *       an artifact at its material's rank. Relic shards don't go in (rf325: no shard pile buys a Fabled or Mythic
 *       piece; Lattice Ingots are the one sure way).</li>
 *   <li>rf490: a clutch of two or three materials, 4 to 8 units ({@link Alloying}): an alloy. The base metal (strictly
 *       the most units, at least three) is {@code material} and sets the rank; the whole clutch is taken.</li>
 *   <li>one Exo Schematic and at least {@link #MATERIAL_COUNT} of one material: an Exosuit module at the material's rank,
 *       the anvil's pattern picking which module.</li>
 *   <li>sundries (design v2.1, S5/S6/S15 A): exactly three shards make a batch of three from one roll, the shards steering
 *       it; one relic alone is pressed into three of its own ability; both stop at Uncommon. A Mainspring with either makes
 *       one sundry that keeps its uses, at the Mainspring's rank. {@code material} says which ({@link #SUNDRY_BATCH}...).</li>
 * </ul>
 *
 * @param clutch an artifact's materials and units (rf490), base metal included; one entry for a pure piece
 */
public record HearthPlan(JobKind kind, Rarity rarity, List<String> elements, String material, Problem problem, long seed,
                         List<String> patterns, Map<String, Integer> clutch) {
    public static final int MATERIAL_COUNT = 3;
    public static final int CATALYST_COUNT = 3;
    /** What a sundry job is made from (its {@code material}). */
    public static final String SUNDRY_BATCH = "sundry:batch", SUNDRY_PRESS = "sundry:press", SUNDRY_WOUND = "sundry:wound";

    public enum Problem {
        NONE, EMPTY, MIXED, FEW_RELICS, MANY_RELICS, SPREAD, SHARD_COUNT, SHARD_RANKS, UNKNOWN_ITEM, MIXED_MATERIALS,
        FEW_MATERIALS, NO_PATTERN, SHARD_ARTIFACT, SCHEMATICS,
        // rf490: alloys
        ALLOY_MATERIALS, ALLOY_UNITS, ALLOY_TIE,
        // 2026-10-24: a Transcendent relic is never forged
        TRANSCENDENT,
        // sundries: a Mainspring goes with one relic or three shards, alone
        MAINSPRING;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Problem byIndex(int i) {
            return i >= 0 && i < values().length ? values()[i] : NONE;
        }
    }

    public HearthPlan {
        clutch = clutch == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(clutch));
    }

    /** Whether the work is an alloy (rf490). */
    public boolean alloy() {
        return clutch.size() > 1;
    }

    public boolean ok() {
        return problem == Problem.NONE;
    }

    /** The delivery families the anvil can lean a fusion towards. */
    public static final List<String> FAMILIES = List.of("projectile", "area", "touch", "conjured", "channel", "zone", "construct", "dash");

    private static HearthPlan bad(Problem p) {
        return new HearthPlan(JobKind.ARTIFACT, Rarity.COMMON, List.of(), "", p, 0, List.of(), Map.of());
    }

    public static HearthPlan of(List<ItemStack> stacks, long worldSalt) {
        List<RelicGenome> relics = new ArrayList<>();
        List<ItemStack> shards = new ArrayList<>(), others = new ArrayList<>();
        ItemStack spring = ItemStack.EMPTY;
        int springs = 0;
        for (ItemStack s : stacks) {
            if (s.isEmpty()) continue;
            Optional<RelicGenome> g = RelicNbt.fromStack(s);
            if (g.isPresent()) relics.add(g.get());
            else if (RelicShardItem.rarity(s).isPresent()) shards.add(s);
            else if (mainspring(s)) {
                spring = s;
                springs += s.getCount();
            } else others.add(s);
        }
        if (relics.isEmpty() && shards.isEmpty() && others.isEmpty() && springs == 0) return bad(Problem.EMPTY);
        int shardCount = 0;
        for (ItemStack s : shards) shardCount += s.getCount();
        boolean pressing = relics.size() == 1 && shards.isEmpty(), batch = relics.isEmpty() && shardCount == SundryRules.BATCH_SHARDS;
        if (springs > 0) {
            // A Mainspring sets the rank; the relic or the shards choose the ability.
            if (springs > 1 || !others.isEmpty() || !(pressing || batch)) return bad(Problem.MAINSPRING);
            if (pressing && !com.jams.relicforge.core.rank.Transcendence.allows(relics.get(0), com.jams.relicforge.core.rank.Transcendence.Use.FORGE)) {
                return bad(Problem.TRANSCENDENT);
            }
            return sundry(com.jams.relicforge.sundry.MainspringItem.rank(spring), SUNDRY_WOUND, relics, shards);
        }
        if (others.isEmpty() && pressing) {
            if (!com.jams.relicforge.core.rank.Transcendence.allows(relics.get(0), com.jams.relicforge.core.rank.Transcendence.Use.FORGE)) return bad(Problem.TRANSCENDENT);
            return sundry(SundryRules.pressedRank(relics.get(0).rarity()), SUNDRY_PRESS, relics, shards);
        }
        if (others.isEmpty() && batch) {
            List<Rarity> ranks = new ArrayList<>();
            for (ItemStack s : shards) ranks.add(RelicShardItem.rarity(s).orElseThrow());
            return sundry(SundryRules.madeRank(ranks), SUNDRY_BATCH, relics, shards);
        }

        if (!relics.isEmpty()) {
            if (!shards.isEmpty() || !others.isEmpty()) return bad(Problem.MIXED);
            for (RelicGenome g : relics) {
                if (!com.jams.relicforge.core.rank.Transcendence.allows(g, com.jams.relicforge.core.rank.Transcendence.Use.FORGE)) return bad(Problem.TRANSCENDENT);
            }
            if (relics.size() < Fusion.MIN_INPUTS) return bad(Problem.FEW_RELICS);
            if (relics.size() > Fusion.MAX_INPUTS) return bad(Problem.MANY_RELICS);
            int lo = 9, hi = -1;
            for (RelicGenome g : relics) {
                lo = Math.min(lo, g.rarity().ordinal());
                hi = Math.max(hi, g.rarity().ordinal());
            }
            if (hi - lo > ForgeEvaluator.MAX_TIER_SPREAD) return bad(Problem.SPREAD);
            Map<String, Integer> el = new LinkedHashMap<>();
            for (RelicGenome g : relics) for (String e : g.elements()) el.merge(e, 1, Integer::sum);
            List<String> families = new ArrayList<>();
            for (RelicGenome g : relics) {
                if (!g.hasDelivery()) continue;
                RelicContent.pool().get(com.jams.relicforge.core.axis.AxisType.DELIVERY, g.delivery()).ifPresent(d -> {
                    for (String f : FAMILIES) if (d.provides().contains(f) && !families.contains(f)) families.add(f);
                });
            }
            return new HearthPlan(JobKind.FUSION, Fusion.resultRarity(relics), ranked(el), "", Problem.NONE,
                    Fusion.resultSeed(relics, worldSalt), families, Map.of());
        }

        if (others.isEmpty()) {
            int count = 0;
            Rarity rank = null;
            Map<String, Integer> el = new LinkedHashMap<>();
            List<RelicGenerator.Shard> list = new ArrayList<>();
            for (ItemStack s : shards) {
                Rarity r = RelicShardItem.rarity(s).orElseThrow();
                if (rank != null && rank != r) return bad(Problem.SHARD_RANKS);
                rank = r;
                count += s.getCount();
                for (String a : RelicShardItem.affinity(s)) if (a.startsWith("element:")) el.merge(a.substring(8), s.getCount(), Integer::sum);
            }
            if (count != RelicGenerator.SHARDS_PER_RELIC) return bad(Problem.SHARD_COUNT);
            return new HearthPlan(JobKind.SHARDS, rank, ranked(el), "", Problem.NONE, 0, List.of(), Map.of());
        }

        ArtifactPool pool = RelicContent.artifacts();
        Map<String, Integer> clutch = new LinkedHashMap<>();
        int schematics = 0;
        for (ItemStack s : others) {
            if (schematic(s)) {
                schematics += s.getCount();
                continue;
            }
            ArtifactMaterial m = materialOf(pool, s);
            if (m == null) return bad(Problem.UNKNOWN_ITEM);
            clutch.merge(m.id(), s.getCount(), Integer::sum);
        }
        if (clutch.isEmpty()) return bad(Problem.FEW_MATERIALS);
        if (!shards.isEmpty()) return bad(Problem.SHARD_ARTIFACT);
        if (schematics > 1) return bad(Problem.SCHEMATICS);
        // rf490: two or three materials are an alloy (an Exosuit module stays one metal).
        if (clutch.size() > 1) {
            if (schematics > 0) return bad(Problem.MIXED_MATERIALS);
            switch (Alloying.check(clutch)) {
                case TOO_MANY_MATERIALS -> {
                    return bad(Problem.ALLOY_MATERIALS);
                }
                case TOO_MANY_UNITS -> {
                    return bad(Problem.ALLOY_UNITS);
                }
                case NO_BASE -> {
                    return bad(Problem.FEW_MATERIALS);
                }
                case BASE_TIE -> {
                    return bad(Problem.ALLOY_TIE);
                }
                default -> {
                }
            }
        }
        ArtifactMaterial material = pool.material(Alloying.base(clutch)).orElse(null);
        if (material == null || clutch.get(material.id()) < MATERIAL_COUNT) return bad(Problem.FEW_MATERIALS);
        Map<String, Integer> el = new LinkedHashMap<>();
        Rarity rarity = material.minRarity();
        for (Map.Entry<String, Integer> e : clutch.entrySet()) {
            ArtifactMaterial m = pool.material(e.getKey()).orElse(null);
            if (m != null) for (String x : m.elements()) if (Stats.ELEMENTS.contains(x)) el.merge(x, e.getValue(), Integer::sum);
        }
        if (schematics == 1) {
            return new HearthPlan(JobKind.MODULE, rarity, ranked(el), material.id(), Problem.NONE, 0,
                    com.jams.relicforge.core.exo.ExoModule.ids(), clutch);
        }
        List<String> patterns = patterns(pool, material, rarity, clutch.size() > 1);
        if (patterns.isEmpty()) return bad(Problem.NO_PATTERN);
        return new HearthPlan(JobKind.ARTIFACT, rarity, ranked(el), material.id(), Problem.NONE, 0, patterns, clutch);
    }

    private static HearthPlan sundry(Rarity rank, String how, List<RelicGenome> relics, List<ItemStack> shards) {
        Map<String, Integer> el = new LinkedHashMap<>();
        for (RelicGenome g : relics) for (String e : g.elements()) el.merge(e, 1, Integer::sum);
        for (ItemStack s : shards) {
            for (String a : RelicShardItem.affinity(s)) if (a.startsWith("element:")) el.merge(a.substring(8), s.getCount(), Integer::sum);
        }
        return new HearthPlan(JobKind.SUNDRY, rank, ranked(el), how, Problem.NONE, 0, List.of(), Map.of());
    }

    /** A Mainspring (sundries, S15 A). */
    public static boolean mainspring(ItemStack s) {
        return !s.isEmpty() && s.getItem() == com.jams.relicforge.registry.ModItems.MAINSPRING.get();
    }

    /** The kinds an artifact of this base metal and rank can be shaped into; an alloy is never a utility piece (rf490). */
    public static List<String> patterns(ArtifactPool pool, ArtifactMaterial material, Rarity rarity, boolean alloy) {
        List<String> patterns = new ArrayList<>();
        for (ArtifactKind k : ArtifactKind.values()) {
            if (alloy && k.utility()) continue;
            if (material.fits(k) && pool.bases(k).stream().anyMatch(b -> rarity.atLeast(b.minRarity()))) patterns.add(k.id());
        }
        return patterns;
    }

    /**
     * How much of each stack a job takes, as copies in the same order (empty where none is taken).
     * Relics and shards go whole (a shard job needs exactly ten); an artifact takes only {@link #MATERIAL_COUNT} of its material and leaves the rest.
     * An alloy (rf490) takes its whole clutch: the units are its recipe.
     */
    public static List<ItemStack> taken(List<ItemStack> stacks) {
        List<ItemStack> out = new ArrayList<>();
        java.util.Set<String> kinds = new java.util.HashSet<>();
        for (ItemStack s : stacks) {
            ArtifactMaterial m = s.isEmpty() ? null : materialOf(RelicContent.artifacts(), s);
            if (m != null) kinds.add(m.id());
        }
        int material = kinds.size() > 1 ? Integer.MAX_VALUE : MATERIAL_COUNT;
        for (ItemStack s : stacks) {
            if (s.isEmpty()) {
                out.add(ItemStack.EMPTY);
            } else if (RelicNbt.fromStack(s).isPresent() || RelicShardItem.rarity(s).isPresent()) {
                out.add(s.copy());
            } else if (schematic(s) || mainspring(s)) {
                out.add(s.copyWithCount(1));
            } else {
                int n = Math.min(material, s.getCount());
                material -= n;
                out.add(n > 0 ? s.copyWithCount(n) : ItemStack.EMPTY);
            }
        }
        return out;
    }

    /** The artifact material an item is, by the item an anvil repairs that material with. */
    public static ArtifactMaterial materialOf(ArtifactPool pool, ItemStack s) {
        var key = ForgeRegistries.ITEMS.getKey(s.getItem());
        if (key == null) return null;
        String id = key.toString();
        for (ArtifactMaterial m : pool.materials()) if (m.repair().equals(id) && !m.id().equals("relic_shard")) return m;
        return null;
    }

    /** Whether the Hearth takes this item at all. */
    public static boolean accepts(ItemStack s) {
        return RelicNbt.fromStack(s).isPresent() || RelicShardItem.rarity(s).isPresent()
                || materialOf(RelicContent.artifacts(), s) != null || schematic(s) || mainspring(s);
    }

    /** An Exo Schematic: with metal, the work becomes an Exosuit module. */
    public static boolean schematic(ItemStack s) {
        return !s.isEmpty() && s.getItem() == com.jams.relicforge.exo.ExoRegistry.SCHEMATIC.get();
    }

    private static List<String> ranked(Map<String, Integer> counts) {
        List<Map.Entry<String, Integer>> l = new ArrayList<>(counts.entrySet());
        l.sort(Map.Entry.<String, Integer>comparingByValue().reversed());
        List<String> out = new ArrayList<>();
        // The altar has room for five rings: the work's five most common elements.
        for (Map.Entry<String, Integer> e : l) if (out.size() < 5) out.add(e.getKey());
        return out;
    }
}
