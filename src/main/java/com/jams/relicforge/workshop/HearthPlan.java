package com.jams.relicforge.workshop;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactMaterial;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.fusion.ForgeEvaluator;
import com.jams.relicforge.core.fusion.Fusion;
import com.jams.relicforge.core.generation.RelicGenerator;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.stats.Stats;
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
 *   <li>one Exo Schematic and at least {@link #MATERIAL_COUNT} of one material: an Exosuit module at the material's rank,
 *       the anvil's pattern picking which module.</li>
 * </ul>
 */
public record HearthPlan(JobKind kind, Rarity rarity, List<String> elements, String material, Problem problem, long seed,
                         List<String> patterns) {
    public static final int MATERIAL_COUNT = 3;
    public static final int CATALYST_COUNT = 3;

    public enum Problem {
        NONE, EMPTY, MIXED, FEW_RELICS, MANY_RELICS, SPREAD, SHARD_COUNT, SHARD_RANKS, UNKNOWN_ITEM, MIXED_MATERIALS,
        FEW_MATERIALS, NO_PATTERN, SHARD_ARTIFACT, SCHEMATICS;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Problem byIndex(int i) {
            return i >= 0 && i < values().length ? values()[i] : NONE;
        }
    }

    public boolean ok() {
        return problem == Problem.NONE;
    }

    /** The delivery families the anvil can lean a fusion towards. */
    public static final List<String> FAMILIES = List.of("projectile", "area", "touch", "conjured", "channel", "zone", "construct", "dash");

    private static HearthPlan bad(Problem p) {
        return new HearthPlan(JobKind.ARTIFACT, Rarity.COMMON, List.of(), "", p, 0, List.of());
    }

    public static HearthPlan of(List<ItemStack> stacks, long worldSalt) {
        List<RelicGenome> relics = new ArrayList<>();
        List<ItemStack> shards = new ArrayList<>(), others = new ArrayList<>();
        for (ItemStack s : stacks) {
            if (s.isEmpty()) continue;
            Optional<RelicGenome> g = RelicNbt.fromStack(s);
            if (g.isPresent()) relics.add(g.get());
            else if (RelicShardItem.rarity(s).isPresent()) shards.add(s);
            else others.add(s);
        }
        if (relics.isEmpty() && shards.isEmpty() && others.isEmpty()) return bad(Problem.EMPTY);

        if (!relics.isEmpty()) {
            if (!shards.isEmpty() || !others.isEmpty()) return bad(Problem.MIXED);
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
                    Fusion.resultSeed(relics, worldSalt), families);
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
            return new HearthPlan(JobKind.SHARDS, rank, ranked(el), "", Problem.NONE, 0, List.of());
        }

        ArtifactPool pool = RelicContent.artifacts();
        ArtifactMaterial material = null;
        int count = 0, schematics = 0;
        for (ItemStack s : others) {
            if (schematic(s)) {
                schematics += s.getCount();
                continue;
            }
            ArtifactMaterial m = materialOf(pool, s);
            if (m == null) return bad(Problem.UNKNOWN_ITEM);
            if (material != null && !material.id().equals(m.id())) return bad(Problem.MIXED_MATERIALS);
            material = m;
            count += s.getCount();
        }
        if (material == null || count < MATERIAL_COUNT) return bad(Problem.FEW_MATERIALS);
        if (!shards.isEmpty()) return bad(Problem.SHARD_ARTIFACT);
        Map<String, Integer> el = new LinkedHashMap<>();
        Rarity rarity = material.minRarity();
        for (String e : material.elements()) if (Stats.ELEMENTS.contains(e)) el.merge(e, 1, Integer::sum);
        if (schematics > 1) return bad(Problem.SCHEMATICS);
        if (schematics == 1) {
            return new HearthPlan(JobKind.MODULE, rarity, ranked(el), material.id(), Problem.NONE, 0,
                    com.jams.relicforge.core.exo.ExoModule.ids());
        }
        List<String> patterns = new ArrayList<>();
        for (ArtifactKind k : ArtifactKind.values()) {
            final Rarity r = rarity;
            if (material.fits(k) && pool.bases(k).stream().anyMatch(b -> r.atLeast(b.minRarity()))) patterns.add(k.id());
        }
        if (patterns.isEmpty()) return bad(Problem.NO_PATTERN);
        return new HearthPlan(JobKind.ARTIFACT, rarity, ranked(el), material.id(), Problem.NONE, 0, patterns);
    }

    /**
     * How much of each stack a job takes, as copies in the same order (empty where none is taken).
     * Relics and shards go whole (a shard job needs exactly ten); an artifact takes only {@link #MATERIAL_COUNT} of its material and leaves the rest.
     */
    public static List<ItemStack> taken(List<ItemStack> stacks) {
        List<ItemStack> out = new ArrayList<>();
        int material = MATERIAL_COUNT;
        for (ItemStack s : stacks) {
            if (s.isEmpty()) {
                out.add(ItemStack.EMPTY);
            } else if (RelicNbt.fromStack(s).isPresent() || RelicShardItem.rarity(s).isPresent()) {
                out.add(s.copy());
            } else if (schematic(s)) {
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
                || materialOf(RelicContent.artifacts(), s) != null || schematic(s);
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
