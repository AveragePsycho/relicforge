package com.jams.relicforge.rune;

import com.jams.relicforge.alchemy.BrewNbt;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.rune.works.Appraisal;
import com.jams.relicforge.core.rune.works.Etching;
import com.jams.relicforge.core.ui.panel.Txt;
import com.jams.relicforge.item.FlaskItem;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.item.RelicShardItem;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Gear in the works (Runeworks step 4, rf353): reading an artifact or relic off a stack, what an Etcher would make of
 * it and what that costs, what steers it, and what an Appraise port thinks of it. The rules are
 * {@link Etching} and {@link Appraisal}; this is their game side.
 */
public final class WorksGear {
    private WorksGear() {}

    /** On an etched piece: how many times it's been etched, and whether a flaw has been scoured off it. */
    public static final String ETCH = "RelicforgeEtch", COUNT = "Count", SCOURED = "Scoured";
    /** On a flask cast from a stilled brew: how many times the brew went through a Still. */
    public static final String STILLED = "RelicforgeStilled";

    public static boolean gear(ItemStack s) {
        return artifact(s).isPresent() || relic(s).filter(g -> !com.jams.relicforge.core.rank.Transcendence.is(g)).isPresent();
    }

    /** A Transcendent relic: every module lets it by untouched (core.rank.Transcendence). */
    public static boolean transcendent(ItemStack s) {
        return relic(s).map(com.jams.relicforge.core.rank.Transcendence::is).orElse(false);
    }

    static Optional<ArtifactGenome> artifact(ItemStack s) {
        return s.isEmpty() || !s.hasTag() ? Optional.empty() : ArtifactNbt.fromStack(s);
    }

    static Optional<RelicGenome> relic(ItemStack s) {
        return s.getItem() instanceof RelicItem ? RelicNbt.fromStack(s) : Optional.empty();
    }

    public static int count(ItemStack s) {
        return s.hasTag() ? s.getTag().getCompound(ETCH).getInt(COUNT) : 0;
    }

    static boolean scoured(ItemStack s) {
        return s.hasTag() && s.getTag().getCompound(ETCH).getBoolean(SCOURED);
    }

    /**
     * A piece etched so often its next price (shards and Lattice Ingots) no longer fits in an Etcher's buffer beside it
     * (rf391): no Etcher will take it again, so an Appraise passes it on and a Cull never sends it back round.
     */
    public static boolean tooDear(ItemStack s) {
        if (count(s) == 0) return false;
        Optional<com.jams.relicforge.core.relic.Rarity> rarity = artifact(s).map(ArtifactGenome::rarity);
        if (rarity.isEmpty()) rarity = relic(s).map(RelicGenome::rarity);
        if (rarity.isEmpty()) return false;
        Etching.Cost cost = Etching.cost(rarity.get(), count(s));
        return cost.shards() + cost.lattice() + 1 > com.jams.relicforge.core.rune.works.WorksRules.BUFFER;
    }

    /**
     * Gear a Kiln won't burn unless a Filter on its Intakes names it (rf391): a relic someone has named, levelled, fed
     * or etched. A plain relic is fuel.
     */
    static boolean kept(ItemStack s) {
        Optional<RelicGenome> r = relic(s);
        if (r.isEmpty()) return false;
        if (s.hasCustomHoverName() || count(s) > 0 || r.get().level() > 1) return true;
        return s.hasTag() && s.getTag().getInt(RelicNbt.PROGRESS) > 0;
    }

    /** What an Etcher takes besides the gear: shards and Lattice Ingots to pay with, and catalysts. */
    static boolean supply(ItemStack s) {
        return s.getItem() instanceof RelicShardItem || s.is(ModItems.LATTICE_INGOT.get()) || catalyst(s);
    }

    /** A catalyst: a flask of a brew with an element. */
    static boolean catalyst(ItemStack s) {
        return s.getItem() instanceof FlaskItem && BrewNbt.fromStack(s).map(b -> !b.element().isEmpty()).orElse(false);
    }

    /** How a catalyst steers: its brew's element, 2x as it was steeped, 3x stilled once, 4x stilled twice or more. */
    static Etching.Steer steer(ItemStack s) {
        if (s == null || !catalyst(s)) return Etching.Steer.NONE;
        String element = BrewNbt.fromStack(s).map(b -> b.element()).orElse("");
        int stilled = s.hasTag() ? s.getTag().getInt(STILLED) : 0;
        return new Etching.Steer(element, 2 + Math.min(2, stilled));
    }

    /**
     * What an etching would make of {@code gear}, or null when there's nothing to do.
     *
     * @param result the piece as it would come out (count and scoured mark already moved on)
     */
    public record Plan(ItemStack result, Etching.Cost cost, Etching.Change change) {}

    static Plan plan(ItemStack gear, Etching.Op op, Etching.Steer steer, int candidate) {
        int n = count(gear);
        Optional<ArtifactGenome> a = artifact(gear);
        if (a.isPresent()) {
            Etching.Artifact out = Etching.etch(a.get(), RelicContent.artifacts(), op, n, steer, scoured(gear), candidate);
            if (out == null) return null;
            ItemStack result = gear.copyWithCount(1);
            result.getOrCreateTag().put(ArtifactNbt.ROOT, ArtifactNbt.write(out.genome()));
            mark(result, n + 1, scoured(gear) || op == Etching.Op.SCOUR);
            return new Plan(result, Etching.cost(a.get().rarity(), n), out.change());
        }
        Optional<RelicGenome> r = relic(gear);
        if (r.isPresent()) {
            Etching.Relic out = Etching.etch(r.get(), new com.jams.relicforge.core.generation.RelicComposer(RelicContent.pool()), op, n, steer, candidate);
            if (out == null) return null;
            ItemStack result = gear.copyWithCount(1);
            result.getOrCreateTag().put(RelicNbt.ROOT, RelicNbt.write(out.genome()));
            mark(result, n + 1, scoured(gear));
            return new Plan(result, Etching.cost(r.get().rarity(), n), out.change());
        }
        return null;
    }

    private static void mark(ItemStack s, int count, boolean scoured) {
        CompoundTag t = new CompoundTag();
        t.putInt(COUNT, count);
        if (scoured) t.putBoolean(SCOURED, true);
        s.getOrCreateTag().put(ETCH, t);
    }

    /** Whether {@code s} pays shards of {@code cost}'s rank (any affinity). */
    static boolean pays(ItemStack s, Etching.Cost cost) {
        return s.getItem() instanceof RelicShardItem && RelicShardItem.rarity(s).map(x -> x == cost.shardRank()).orElse(false);
    }

    // --- by hand ----------------------------------------------------------------------------------

    /** What a hand etching of the gear in {@code player}'s main hand would cost (null when they hold none), and its candidates. */
    public record Hand(Map<String, Object> cost, List<com.jams.relicforge.core.rune.works.WorksPanel.Hand> choices) {}

    static Hand hand(net.minecraft.server.level.ServerPlayer player, Inscription ins) {
        ItemStack held = player.getMainHandItem();
        if (!gear(held) || ins.module == null || ins.module.shape == null || !ins.module.shape.ok()) return null;
        Etching.Op op = Etching.Op.byId(ins.settings.get(WorksRuntime.OP));
        Etching.Steer steer = steer(player.getOffhandItem());
        List<com.jams.relicforge.core.rune.works.WorksPanel.Hand> choices = new ArrayList<>();
        Etching.Cost cost = null;
        for (int i = 0; i < Etching.handChoices(ins.module.shape.tier()); i++) {
            Plan p = plan(held, op, steer, i);
            if (p == null) break;
            cost = p.cost();
            choices.add(new com.jams.relicforge.core.rune.works.WorksPanel.Hand(describe(p.change()), affordable(player, ins, cost)));
        }
        if (cost == null) cost = Etching.cost(artifact(held).map(ArtifactGenome::rarity).orElseGet(() -> relic(held).orElseThrow().rarity()), count(held));
        return new Hand(costText(cost, steer), choices);
    }

    /** Pays for and makes hand etching candidate {@code i}: Mana from the Etcher, shards and Lattice Ingots from the pack, the off-hand catalyst. */
    static boolean handEtch(net.minecraft.server.level.ServerPlayer player, Inscription ins, int i) {
        ItemStack held = player.getMainHandItem();
        if (!gear(held) || ins.module == null || ins.module.shape == null || !ins.module.shape.ok()) return false;
        if (i < 0 || i >= Etching.handChoices(ins.module.shape.tier())) return false;
        Etching.Steer steer = steer(player.getOffhandItem());
        Plan p = plan(held, Etching.Op.byId(ins.settings.get(WorksRuntime.OP)), steer, i);
        if (p == null || !affordable(player, ins, p.cost())) return false;
        ins.charge -= p.cost().mana() * ins.module.manaScale;
        var inv = player.getInventory();
        int shards = p.cost().shards(), lattice = p.cost().lattice();
        for (int k = 0; k < inv.getContainerSize() && (shards > 0 || lattice > 0); k++) {
            ItemStack s = inv.getItem(k);
            if (shards > 0 && pays(s, p.cost())) {
                int n = Math.min(shards, s.getCount());
                s.shrink(n);
                shards -= n;
            } else if (lattice > 0 && s.is(ModItems.LATTICE_INGOT.get())) {
                int n = Math.min(lattice, s.getCount());
                s.shrink(n);
                lattice -= n;
            }
        }
        if (steer != Etching.Steer.NONE) player.getOffhandItem().shrink(1);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, p.result());
        return true;
    }

    private static boolean affordable(net.minecraft.server.level.ServerPlayer player, Inscription ins, Etching.Cost cost) {
        if (ins.charge < cost.mana() * ins.module.manaScale) return false;
        int shards = 0, lattice = 0;
        var inv = player.getInventory();
        for (int k = 0; k < inv.getContainerSize(); k++) {
            ItemStack s = inv.getItem(k);
            if (pays(s, cost)) shards += s.getCount();
            if (s.is(ModItems.LATTICE_INGOT.get())) lattice += s.getCount();
        }
        return shards >= cost.shards() && lattice >= cost.lattice();
    }

    private static Map<String, Object> costText(Etching.Cost cost, Etching.Steer steer) {
        Map<String, Object> rank = Txt.of("rarity.relicforge." + cost.shardRank().id());
        Map<String, Object> text = cost.lattice() > 0
                ? Txt.of("works.relicforge.etch.cost_lattice", (double) Math.round(cost.mana()), (double) cost.shards(), rank, (double) cost.lattice())
                : Txt.of("works.relicforge.etch.cost", (double) Math.round(cost.mana()), (double) cost.shards(), rank);
        if (steer == Etching.Steer.NONE) return text;
        return Txt.of("works.relicforge.etch.steered", text, Txt.of("relicforge.element." + steer.element()), (double) steer.strength());
    }

    /** A candidate in words: "Temper Keen: 41% to 77%", "Recast Burning into Vampiric", "Scour off Brittle". */
    static Map<String, Object> describe(Etching.Change c) {
        return switch (c.what()) {
            case "temper" -> Txt.of("works.relicforge.etch.change.temper", line(c.line()), (double) Math.round(c.before() * 100),
                    (double) Math.round(c.after() * 100));
            case "recast" -> Txt.of("works.relicforge.etch.change.recast", Txt.lit(RelicItem.pretty(c.line())), Txt.lit(RelicItem.pretty(c.into())));
            default -> Txt.of("works.relicforge.etch.change.scour", Txt.lit(RelicItem.pretty(c.line())));
        };
    }

    private static Map<String, Object> line(String line) {
        if (line.equals("potency")) return Txt.of("works.relicforge.etch.line.potency");
        if (line.startsWith("base:")) return Txt.of("works.relicforge.etch.line.base");
        if (line.startsWith("material:")) return Txt.of("works.relicforge.etch.line.material");
        int colon = line.indexOf(':');
        return Txt.lit(RelicItem.pretty(colon < 0 ? line : line.substring(0, colon)));
    }

    // --- Appraise ----------------------------------------------------------------------------------

    /** What the items framed on an Appraise or Cull port ask for, at {@code bar}. */
    static Appraisal.Mark mark(List<ItemStack> frames, double bar) {
        List<ArtifactGenome> artifacts = new ArrayList<>();
        List<RelicGenome> relics = new ArrayList<>();
        Set<String> elements = new HashSet<>();
        for (ItemStack f : frames) {
            artifact(f).ifPresent(artifacts::add);
            relic(f).ifPresent(relics::add);
            if (f.getItem() instanceof RelicShardItem) {
                for (String tag : RelicShardItem.affinity(f)) if (ElementBook.all().contains(tag)) elements.add(tag);
            }
            if (catalyst(f)) BrewNbt.fromStack(f).ifPresent(b -> elements.add(b.element()));
        }
        return new Appraisal.Mark(bar, artifacts, relics, elements);
    }

    /** Whether {@code s} hits the mark (anything that isn't gear never does). */
    static boolean hits(ItemStack s, Appraisal.Mark m) {
        Optional<ArtifactGenome> a = artifact(s);
        if (a.isPresent()) return Appraisal.hits(a.get(), m);
        return relic(s).map(r -> Appraisal.hits(r, m)).orElse(false);
    }
}
