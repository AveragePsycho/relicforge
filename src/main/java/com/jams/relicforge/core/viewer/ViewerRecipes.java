package com.jams.relicforge.core.viewer;

import com.jams.relicforge.core.rune.works.ProcessBook;
import com.jams.relicforge.core.rune.works.WorksRules;

import com.jams.relicforge.core.alchemy.Aspects;
import com.jams.relicforge.core.alchemy.Reagent;
import com.jams.relicforge.core.alchemy.ReagentBook;
import com.jams.relicforge.core.artifact.ArtifactAlloy;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactMaterial;
import com.jams.relicforge.core.artifact.ArtifactPool;
import com.jams.relicforge.core.guide.Draw;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.workshop.Mold;
import com.jams.relicforge.core.workshop.StationLevel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the recipe viewer (JEI, which EMI shows too) lists for the mod's own crafts, worked out from the same data the
 * game uses (create-tier plan 02). Pure: the Minecraft side turns ids into stacks and hands JEI the rows.
 *
 * <p>The viewer shows only what a player learns by working a thing once: what goes in and what comes out, at what odds.
 * Nothing secret is listed here.
 */
public final class ViewerRecipes {
    private ViewerRecipes() {}

    /**
     * One output. {@code source} is the metal a grit-like item carries (its smelted item's id), else empty;
     * {@code chance} is 0 to 1.
     */
    public record Out(String item, String source, int count, double chance) {
        public Out {
            source = source == null ? "" : source;
        }

        public static Out of(WorksRules.Output o) {
            return new Out(o.item(), "", o.count(), o.chance());
        }

        /** The chance as the viewer prints it under the slot ("30%"), or empty for a sure thing. */
        public String chanceLabel() {
            return ViewerRecipes.chanceLabel(chance);
        }
    }

    /**
     * One Runeworks working. {@code inputs} are item ids or "#tag"s, any one of which works ({@code count} of it at a
     * time); {@code source} the metal a grit-like input carries (else empty); {@code rich} when it is the module's
     * Deed III craft, worked with a flask pressed Rich.
     */
    public record WorksRecipe(String op, boolean rich, List<String> inputs, String source, int count, List<Out> outputs) {
        public WorksRecipe {
            inputs = List.copyOf(inputs);
            source = source == null ? "" : source;
            outputs = List.copyOf(outputs);
        }

        public WorksRecipe(String op, boolean rich, List<String> inputs, int count, List<Out> outputs) {
            this(op, rich, inputs, "", count, outputs);
        }
    }

    /** The ore line's items, as the game names them: each carries its metal (GritItem's Source). */
    public static final String GRIT = "relicforge:grit", WASHED = "relicforge:washed_grit", SLURRY = "relicforge:slurry",
            DUST = "relicforge:dust", PURE_DUST = "relicforge:pure_dust";
    /** Everything a furnace smelts back to its metal (GritSmeltingRecipe), in the line's order. */
    public static final List<String> SMELTS = List.of(GRIT, WASHED, DUST, PURE_DUST);

    /** Most outputs a Works row shows (the widest data recipe has three). */
    public static final int MAX_OUTPUTS = 4;

    /** The data's recipes for {@code op} ("crush", "press"...), plain ones first, then its "_rich" ones. */
    public static List<WorksRecipe> works(ProcessBook book, String op) {
        List<WorksRecipe> out = new ArrayList<>();
        for (ProcessBook.Recipe r : book.recipes(op)) out.add(row(op, false, r));
        for (ProcessBook.Recipe r : book.recipes(op + "_rich")) out.add(row(op, true, r));
        return out;
    }

    private static WorksRecipe row(String op, boolean rich, ProcessBook.Recipe r) {
        List<Out> outs = new ArrayList<>();
        for (WorksRules.Output o : r.outputs()) if (outs.size() < MAX_OUTPUTS) outs.add(Out.of(o));
        return new WorksRecipe(op, rich, List.of(r.input()), r.count(), outs);
    }

    /**
     * The ore rule's rows for one metal (no data: any raw ore or ore block whose furnace result is an ingot): a
     * Crushing Wheel makes {@link WorksRules#CRUSH_YIELD} grit of it, and worked Rich, one dust.
     *
     * @param ores the raw ores and ore blocks that smelt to {@code metal}
     */
    public static List<WorksRecipe> oreCrush(List<String> ores, String metal) {
        return List.of(
                new WorksRecipe("crush", false, ores, 1, yieldSlots(GRIT, metal, WorksRules.CRUSH_YIELD)),
                new WorksRecipe("crush", true, ores, 1, List.of(new Out(DUST, metal, 1, 1))));
    }

    /** A Washer's ore rows for one metal: grit to {@link WorksRules#WASH_YIELD} washed grit and sometimes slurry; Rich, all slurry. */
    public static List<WorksRecipe> oreWash(String metal) {
        List<Out> plain = new ArrayList<>(yieldSlots(WASHED, metal, WorksRules.WASH_YIELD));
        plain.add(new Out(SLURRY, metal, 1, WorksRules.SLURRY_CHANCE));
        return List.of(new WorksRecipe("wash", false, List.of(GRIT), metal, 1, plain),
                new WorksRecipe("wash", true, List.of(GRIT), metal, 1, List.of(new Out(SLURRY, metal, 1, 1))));
    }

    /** A Mill's ore row for one metal: washed grit to dust, at a Crude mill's yield (better frames add a little). */
    public static WorksRecipe oreMill(String metal) {
        return new WorksRecipe("mill", false, List.of(WASHED), metal, 1, yieldSlots(DUST, metal, WorksRules.MILL_YIELD[0]));
    }

    /** A Sifter's ore row for one metal: its slurry to the byproducts the data gives that metal (or any slurry's). */
    public static WorksRecipe oreSift(ProcessBook book, String metal) {
        List<Out> outs = new ArrayList<>();
        for (WorksRules.Output o : book.byproducts(metal)) if (outs.size() < MAX_OUTPUTS) outs.add(Out.of(o));
        return new WorksRecipe("sift", false, List.of(SLURRY), metal, 1, outs);
    }

    /**
     * An average yield as slots: one sure slot per whole item, then one at the leftover's odds (1.5 is one grit, and a
     * second at 50%), the way {@link WorksRules#roll} pays it.
     */
    public static List<Out> yieldSlots(String item, String source, double average) {
        int whole = (int) Math.floor(average);
        double rest = average - whole;
        List<Out> out = new ArrayList<>();
        if (whole > 0) out.add(new Out(item, source, whole, 1));
        if (rest > 1e-9) out.add(new Out(item, source, 1, rest));
        return out;
    }

    /** "30%" for 0.3; "<1%" under one percent; empty for a sure thing. */
    public static String chanceLabel(double chance) {
        if (chance >= 1) return "";
        if (chance < 0.01) return "<1%";
        double pct = chance * 100;
        long whole = Math.round(pct);
        if (Math.abs(pct - whole) < 0.05 || pct >= 10) return whole + "%";
        return String.format(java.util.Locale.ROOT, "%.1f%%", pct);
    }

    // --- the kiln ------------------------------------------------------------------------------------

    /** The material id a relic shard melts to (KilnStore.ESSENCE plus its rank). */
    public static final String ESSENCE = "@essence:";
    /** What a kiln's melt looks like when it isn't one metal (a mixed charge, an empty pour). */
    public static final int MOLTEN = 0xFF8A3A;
    /** Heat runs 1 to this; the top step needs lava under the kiln. */
    public static final int MAX_HEAT = StationLevel.MAX;

    /**
     * An item melting in the kiln: any of {@code items} gives {@code units} of {@code material}, once the kiln runs at
     * {@code heat}. {@code tint} is the melt's colour (the Kiln Tank's and the pour's); {@code shard} the rank a relic
     * shard needs to be, for an essence row, else empty.
     */
    public record MeltRecipe(List<String> items, String shard, String material, int units, int heat, int tint) {
        public MeltRecipe {
            items = List.copyOf(items);
            shard = shard == null ? "" : shard;
        }

        public MeltRecipe withItems(List<String> more) {
            List<String> all = new ArrayList<>(items);
            for (String s : more) if (!all.contains(s)) all.add(s);
            return new MeltRecipe(all, shard, material, units, heat, tint);
        }
    }

    /**
     * Every material the kiln melts, one row each, its repair item in (Kilns.feedOf), sorted by heat then name; then a
     * relic shard of each rank melting to that rank's essence. A material whose item is in {@code hidden} is left out.
     */
    public static List<MeltRecipe> melts(ArtifactPool pool, Set<String> hidden) {
        List<MeltRecipe> out = new ArrayList<>();
        for (ArtifactMaterial m : pool.materials()) {
            if (m.id().equals("relic_shard") || m.repair().isEmpty() || hidden.contains(m.repair())) continue;
            out.add(new MeltRecipe(List.of(m.repair()), "", m.id(), 1, StationLevel.meltLevel(m.minRarity(), m.tier()), m.tint() & 0xFFFFFF));
        }
        out.sort(Comparator.comparingInt(MeltRecipe::heat).thenComparing(MeltRecipe::material));
        for (Rarity r : Rarity.values())
            out.add(new MeltRecipe(List.of(SHARD), r.id(), ESSENCE + r.id(), 1, StationLevel.meltLevel(r, 0), Draw.rank(r.ordinal()) & 0xFFFFFF));
        return out;
    }

    /** The relic shard item, which carries its rank. */
    public static final String SHARD = "relicforge:relic_shard";

    /**
     * The metal an ore item melts as (Kilns.oreOf): "raw_iron", "iron_ore", "deepslate_iron_ore" and "nether_gold_ore"
     * are the metal whose material is repaired with "iron_ingot" or "gold_ingot". Null when it isn't one.
     */
    public static String oreMetal(String itemId) {
        String path = itemId.substring(itemId.indexOf(':') + 1), metal = null;
        if (path.startsWith("raw_") && !path.endsWith("_block")) metal = path.substring(4);
        else if (path.endsWith("_ore")) metal = path.substring(0, path.length() - 4).replace("deepslate_", "").replace("nether_", "");
        return metal == null || metal.isEmpty() ? null : metal;
    }

    /** Adds ore items to the rows whose material's repair item is that metal's ingot, as the kiln melts them. */
    public static List<MeltRecipe> withOres(List<MeltRecipe> melts, ArtifactPool pool, List<String> oreItems) {
        List<MeltRecipe> out = new ArrayList<>();
        for (MeltRecipe r : melts) {
            ArtifactMaterial m = pool.material(r.material()).orElse(null);
            List<String> ores = new ArrayList<>();
            if (m != null) for (String ore : oreItems) {
                String metal = oreMetal(ore);
                if (metal != null && m.repair().endsWith(":" + metal + "_ingot")) ores.add(ore);
            }
            out.add(ores.isEmpty() ? r : r.withItems(ores));
        }
        return out;
    }

    /**
     * A named alloy (rf490): each part takes any of its materials' items at a share of the clutch, and the alloy comes
     * out in its own colour. Shown only once the player has made it (the Smith's Guide's own rule).
     */
    public record AlloyRecipe(String id, String name, int tint, List<AlloyPart> parts) {
        public AlloyRecipe {
            parts = List.copyOf(parts);
        }
    }

    /** One part of an alloy: the items that fill it, their melts' colour, and its share of the clutch ("30-50%"). */
    public record AlloyPart(List<String> items, int tint, double min, double max) {
        public AlloyPart {
            items = List.copyOf(items);
        }

        public String share() {
            long lo = Math.round(min * 100), hi = Math.round(max * 100);
            return lo == hi ? lo + "%" : lo + "-" + hi + "%";
        }
    }

    /** Every named alloy, its parts opened out to their materials' items (a "#set" to every material in it). */
    public static List<AlloyRecipe> alloys(ArtifactPool pool, Set<String> hidden) {
        Map<String, ArtifactMaterial> mats = pool.materialMap();
        List<AlloyRecipe> out = new ArrayList<>();
        for (ArtifactAlloy a : pool.alloys()) {
            List<AlloyPart> parts = new ArrayList<>();
            boolean ok = true;
            for (ArtifactAlloy.Part part : a.parts()) {
                List<String> items = new ArrayList<>();
                int tint = MOLTEN;
                for (String s : part.materials()) {
                    List<ArtifactMaterial> ms = new ArrayList<>();
                    if (s.startsWith("#")) {
                        for (ArtifactMaterial m : mats.values()) if (m.set().equals(s.substring(1))) ms.add(m);
                        ms.sort(Comparator.comparing(ArtifactMaterial::id));
                    } else if (mats.get(s) != null) {
                        ms.add(mats.get(s));
                    }
                    for (ArtifactMaterial m : ms) {
                        if (m.repair().isEmpty() || hidden.contains(m.repair()) || items.contains(m.repair())) continue;
                        if (items.isEmpty()) tint = m.tint() & 0xFFFFFF;
                        items.add(m.repair());
                    }
                }
                if (items.isEmpty()) ok = false;
                parts.add(new AlloyPart(items, tint, part.min(), part.max()));
            }
            if (ok && !parts.isEmpty()) out.add(new AlloyRecipe(a.id(), a.name(), a.tint() & 0xFFFFFF, parts));
        }
        return out;
    }

    // --- casting -------------------------------------------------------------------------------------

    /** What fills a Casting Table or Basin: a mold of an artifact kind, the Ingot Mold, or the Basin itself. */
    public enum CastShape { KIND, INGOT, BLOCK }

    /** One casting: {@code units} of the kiln's melt poured into a shape ({@code kind} for a mold of one). */
    public record CastRecipe(CastShape shape, String kind, int units) {}

    /** An ingot mold casts one unit back to an ingot; a Casting Basin nine to a block (Kilns.INGOT, BLOCK). */
    public static final int INGOT_UNITS = 1, BLOCK_UNITS = 9;

    /** Every cast: the Ingot Mold, the Basin, then a mold of each artifact kind, smallest first (Mold.units). */
    public static List<CastRecipe> casts() {
        List<CastRecipe> out = new ArrayList<>();
        out.add(new CastRecipe(CastShape.INGOT, "", INGOT_UNITS));
        out.add(new CastRecipe(CastShape.BLOCK, "", BLOCK_UNITS));
        List<ArtifactKind> kinds = new ArrayList<>(List.of(ArtifactKind.values()));
        kinds.sort(Comparator.comparingInt(Mold::units));
        for (ArtifactKind k : kinds) out.add(new CastRecipe(CastShape.KIND, k.id(), Mold.units(k)));
        return out;
    }

    // --- the lab -------------------------------------------------------------------------------------

    /** One aspect a reagent carries, and how strongly (data's value). */
    public record AspectLine(String aspect, String title, double value) {}

    /**
     * A reagent: its item, its aspects strongest first (at most {@link #MAX_ASPECTS}), its element and toxicity. The
     * viewer shows the item always and the rest only to a player who has put that reagent in a brew.
     */
    public record ReagentRecipe(String id, String item, List<AspectLine> aspects, String element, double toxicity) {
        public ReagentRecipe {
            aspects = List.copyOf(aspects);
            element = element == null ? "" : element;
        }
    }

    public static final int MAX_ASPECTS = 4;
    /** The strongest aspect a reagent has in the shipped data; a bar is full at this. */
    public static final double FULL_ASPECT = 2.5;
    /** The highest toxicity a reagent has in the shipped data; the pip row is this long. */
    public static final int MAX_TOXICITY = 8;

    /** Every reagent but the bases (water, honey, spirit: what a brew is made in), sorted by item. */
    public static List<ReagentRecipe> reagents(ReagentBook book, Set<String> hidden) {
        List<ReagentRecipe> out = new ArrayList<>();
        for (Reagent r : book.all()) {
            if (r.isBase() || r.item().isEmpty() || hidden.contains(r.item())) continue;
            List<AspectLine> lines = new ArrayList<>();
            for (Map.Entry<String, Double> e : r.aspects().entrySet()) lines.add(new AspectLine(e.getKey(), Aspects.title(e.getKey()), e.getValue()));
            lines.sort(Comparator.comparingDouble(AspectLine::value).reversed().thenComparing(AspectLine::aspect));
            if (lines.size() > MAX_ASPECTS) lines = lines.subList(0, MAX_ASPECTS);
            out.add(new ReagentRecipe(r.id(), r.item(), lines, r.element(), r.toxicity()));
        }
        out.sort(Comparator.comparing(ReagentRecipe::item));
        return out;
    }
}
