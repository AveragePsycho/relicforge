package com.jams.relicforge.artifact;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.axis.AxisType;
import com.jams.relicforge.core.artifact.ArmorClass;
import com.jams.relicforge.core.artifact.ArtifactAffix;
import com.jams.relicforge.core.artifact.ArtifactGenome;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactNames;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.compose.Scope;
import com.jams.relicforge.core.explain.PowerExplainer;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.core.stats.StatFormat;
import com.jams.relicforge.core.stats.Stats;
import com.jams.relicforge.item.RelicItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What an artifact says about itself: rank, kind and how well it was made; its base numbers;
 * every stat (implicits first, then affixes); relic affixes as "your fire relics: +15% damage";
 * gear affixes and set rules in the same words relic motifs use; then its set, with how many
 * pieces the holder wears.
 */
public final class ArtifactTooltip {
    private ArtifactTooltip() {}

    public static void append(ItemStack stack, List<Component> tooltip, TooltipFlag flag) {
        ArtifactGenome g = ArtifactNbt.fromStack(stack).orElse(null);
        ArtifactProfile p = g == null ? null : ArtifactNbt.profile(g);
        if (g == null || p == null) {
            tooltip.add(Component.translatable("tooltip.relicforge.artifact.blank").withStyle(ChatFormatting.DARK_GRAY));
            return;
        }
        com.jams.relicforge.archivist.writing.WritingService.handLine(stack, tooltip); // written on Vellum
        ArmorClass cls = p.armorClass();
        Component rank = Component.translatable("rarity.relicforge." + g.rarity().id());
        Component kind = Component.translatable("artifact.relicforge.kind." + g.kind().id());
        Component quality = Component.translatable("artifact.relicforge.quality." + g.quality().id());
        tooltip.add((cls == null ? Component.translatable("tooltip.relicforge.artifact.rank", rank, kind, quality)
                : Component.translatable("tooltip.relicforge.artifact.rank_class", rank,
                Component.translatable("artifact.relicforge.class." + cls.id()), kind, quality)).withStyle(RelicItem.color(g.rarity())));
        MutableComponent made = Component.translatable("tooltip.relicforge.artifact.material", materialName(p));
        if (!g.element().isEmpty()) made.append(Component.literal(" (")).append(RelicItem.entry(AxisType.ELEMENT, g.element())).append(")");
        tooltip.add(made.withStyle(ChatFormatting.GRAY));
        if (!g.alloy().isEmpty()) alloy(p, tooltip); // rf490

        if (g.kind().utility()) utility(stack, g.kind(), p, tooltip);
        else numbers(g.kind(), p, tooltip);
        for (ArtifactProfile.Line l : p.implicits()) tooltip.add(stat(l).withStyle(ChatFormatting.BLUE));

        RelicGenome relic = p.relic();
        if (p.trait() != null) trait(p.trait(), relic, PropertyMode.of(stack), tooltip); // rf490, rf494 its mode

        for (ArtifactProfile.Rolled r : p.affixes()) {
            for (ArtifactProfile.Line l : r.stats()) tooltip.add(stat(l).withStyle(ChatFormatting.AQUA));
            for (ProfileModifier m : r.modifiers()) tooltip.add(modifier(m).withStyle(ChatFormatting.GOLD));
            ChatFormatting colour = r.affix().kind() == ArtifactAffix.Kind.GEAR ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GOLD;
            for (MotifRule rule : r.rules()) rule(rule, relic, r.affix().kind() == ArtifactAffix.Kind.RELIC, colour, tooltip);
        }

        // rf753: the fittings joined at the Fitter's Bench.
        com.jams.relicforge.core.workshop.Workmanship wm = ArtifactNbt.workmanship(stack);
        if (wm != null && !wm.fittings().isEmpty()) {
            tooltip.add(Component.translatable("tooltip.relicforge.artifact.fittings").withStyle(ChatFormatting.GRAY));
            for (com.jams.relicforge.core.workshop.Fitting f : wm.fittings()) {
                tooltip.add(Component.translatable("tooltip.relicforge.artifact.fitting", com.jams.relicforge.item.FittingItem.describe(f),
                        Math.round(f.quality() * 100) + "%").withStyle(ChatFormatting.DARK_GREEN));
            }
        }

        // rf270: the sigil stones set in it, and how many sockets are left.
        com.jams.relicforge.sigil.SigilTooltip.sockets(p, tooltip);
        for (com.jams.relicforge.core.artifact.SigilProfile sp : p.sigils()) com.jams.relicforge.sigil.SigilTooltip.lines(sp, tooltip, true);

        if (!p.setKey().isEmpty()) set(stack, p, relic, tooltip);
        if (flag.isAdvanced()) {
            tooltip.add(Component.literal(String.format(Locale.ROOT, "seed %016x  %s/%s", g.seed(), g.base(), g.material()))
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    /**
     * rf490: what the alloy is: the named alloy's name, or "Alloy", then each material and its share, base metal first. A
     * material that went in as inclusions is greyed.
     */
    private static void alloy(ArtifactProfile p, List<Component> tooltip) {
        ArtifactGenome.Alloy a = p.genome().alloy();
        MutableComponent line = p.alloy() != null
                ? Component.translatableWithFallback("artifact.relicforge.alloy." + p.alloy().id(), p.alloy().name()).copy()
                        .withStyle(st -> st.withColor(p.alloy().tint() & 0xFFFFFF))
                : Component.translatable("tooltip.relicforge.artifact.alloy").withStyle(ChatFormatting.GRAY);
        line.append(Component.literal(": ").withStyle(ChatFormatting.DARK_GRAY));
        line.append(Component.literal(pct(a.baseShare()) + " ").withStyle(ChatFormatting.GRAY)).append(materialName(p.material(), p.genome().element())
                .copy().withStyle(ChatFormatting.GRAY));
        for (ArtifactGenome.Part part : a.parts()) {
            var m = RelicContent.artifacts().material(part.material()).orElse(null);
            Component name = m == null ? Component.literal(RelicItem.pretty(part.material())) : materialName(m, part.element());
            line.append(Component.literal(", ").withStyle(ChatFormatting.DARK_GRAY));
            line.append(Component.literal(pct(part.share()) + " ").append(name)
                    .withStyle(part.inclusion() ? ChatFormatting.DARK_GRAY : ChatFormatting.GRAY));
        }
        tooltip.add(line);
    }

    private static String pct(double share) {
        return Math.round(share * 100) + "%";
    }

    /** rf490: the property the piece carries, by name, then what it does. */
    private static void trait(ArtifactProfile.Trait t, RelicGenome relic, PropertyMode mode, List<Component> tooltip) {
        MutableComponent head = Component.translatable("tooltip.relicforge.artifact.property",
                Component.translatableWithFallback("artifact.relicforge.property." + t.property().id(), t.property().name()))
                .withStyle(ChatFormatting.YELLOW);
        // rf494: a property muted or off says so; the Mute key over it steps it round.
        if (!t.rules().isEmpty() && mode != PropertyMode.ON)
            head.append(Component.translatable("tooltip.relicforge.artifact.property." + mode.name().toLowerCase(java.util.Locale.ROOT))
                    .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(head);
        for (ArtifactProfile.Line l : t.stats()) tooltip.add(Component.literal("  ").append(stat(l)).withStyle(ChatFormatting.YELLOW));
        for (ProfileModifier m : t.modifiers()) tooltip.add(Component.literal("  ").append(modifier(m)).withStyle(ChatFormatting.YELLOW));
        for (MotifRule rule : t.rules()) rule(rule, relic, false, mode == PropertyMode.OFF ? ChatFormatting.DARK_GRAY : ChatFormatting.YELLOW, tooltip);
        if (!t.rules().isEmpty())
            tooltip.add(com.jams.relicforge.client.KeyText.translatable("tooltip.relicforge.artifact.property.toggle").withStyle(ChatFormatting.DARK_GRAY));
    }

    public static Component materialName(com.jams.relicforge.core.artifact.ArtifactMaterial m, String element) {
        String fallback = m.words().isEmpty() ? RelicItem.pretty(m.id()) : ArtifactNames.fill(m.words().get(0), element);
        return Component.translatableWithFallback("artifact.relicforge.material." + m.id().replace(':', '.'), fallback);
    }

    public static Component materialName(ArtifactProfile p) {
        String fallback = p.material().words().isEmpty() ? RelicItem.pretty(p.material().id())
                : ArtifactNames.fill(p.material().words().get(0), p.genome().element());
        return Component.translatableWithFallback("artifact.relicforge.material." + p.material().id().replace(':', '.'), fallback);
    }

    /** rf322: a utility piece's charges, how fast they come back, its reach and how long it lasts; then how to use it. */
    private static void utility(ItemStack stack, ArtifactKind kind, ArtifactProfile p, List<Component> tooltip) {
        int max = (int) p.number("charges");
        int left = Math.max(0, max - stack.getDamageValue());
        tooltip.add(Component.translatable("tooltip.relicforge.artifact.charges", left, max, StatFormat.num(p.number("recharge")))
                .withStyle(left > 0 ? ChatFormatting.DARK_GREEN : ChatFormatting.RED));
        if (p.number("range") > 0) tooltip.add(Component.translatable("tooltip.relicforge.artifact.utility_range",
                StatFormat.num(p.number("range"))).withStyle(ChatFormatting.DARK_GREEN));
        if (p.number("duration") > 0) tooltip.add(Component.translatable("tooltip.relicforge.artifact.utility_duration",
                StatFormat.num(p.number("duration"))).withStyle(ChatFormatting.DARK_GREEN));
        // Abyss step 3: a Rebreather's breath, in bubbles (30 air each, as the air bar shows them).
        if (p.number("air") > 0) tooltip.add(Component.translatable("tooltip.relicforge.artifact.utility_air",
                StatFormat.num(Math.round(p.number("air") / 3.0) / 10.0)).withStyle(ChatFormatting.DARK_GREEN));
        RelicItem.wrap(tooltip, Component.translatable("tooltip.relicforge.artifact.use." + kind.id()).getString(), "", ChatFormatting.GRAY);
        // A Staff Key found in the Backrooms: the floor on its tag, in that floor's colour.
        com.jams.relicforge.backrooms.BackroomsLevels.Def floor = kind == ArtifactKind.KEY ? com.jams.relicforge.artifact.utility.StaffKey.floor(stack) : null;
        if (floor != null) {
            int colour = com.jams.relicforge.core.backrooms.FloorStock.colour(floor.id());
            tooltip.add(Component.translatable("tooltip.relicforge.artifact.key_tag", Component.translatable("floor.relicforge." + floor.id()))
                    .withStyle(st -> st.withColor(colour).withItalic(true)));
        }
    }

    private static void numbers(ArtifactKind kind, ArtifactProfile p, List<Component> tooltip) {
        if (kind.armor()) {
            tooltip.add(Component.translatable("tooltip.relicforge.artifact.armor", StatFormat.num(p.number("armor")),
                    StatFormat.num(p.number("toughness"))).withStyle(ChatFormatting.DARK_GREEN));
            if (p.number("knockback_resistance") > 0) tooltip.add(Component.translatable("tooltip.relicforge.artifact.steady",
                    "+" + StatFormat.num(p.number("knockback_resistance") * 100) + "%").withStyle(ChatFormatting.DARK_GREEN));
            if (p.number("move_speed") < 0 || p.number("stamina_regen") < 0) tooltip.add(Component.translatable("tooltip.relicforge.artifact.burden",
                    StatFormat.amount(Stats.MOVE_SPEED, p.number("move_speed")),
                    StatFormat.amount(Stats.STAMINA_REGEN, p.number("stamina_regen"))).withStyle(ChatFormatting.RED));
        } else if (kind == ArtifactKind.BOW) {
            tooltip.add(Component.translatable("tooltip.relicforge.artifact.bow", StatFormat.num(p.number("damage") * 100))
                    .withStyle(ChatFormatting.DARK_GREEN));
        } else if (!kind.trinket()) {
            tooltip.add(Component.translatable("tooltip.relicforge.artifact.weapon", StatFormat.num(p.number("damage")),
                    StatFormat.num(p.number("speed"))).withStyle(ChatFormatting.DARK_GREEN));
            if (p.number("reach") > 0) tooltip.add(Component.translatable("tooltip.relicforge.artifact.reach",
                    StatFormat.num(p.number("reach"))).withStyle(ChatFormatting.DARK_GREEN));
            if (p.number("mining_speed") > 0) tooltip.add(Component.translatable("tooltip.relicforge.artifact.mining",
                    StatFormat.num(p.number("mining_speed")), Component.translatable("artifact.relicforge.tier." + (int) p.number("tier")))
                    .withStyle(ChatFormatting.DARK_GREEN));
        }
        if (kind.trinket()) {
            tooltip.add(Component.translatable("tooltip.relicforge.artifact.trinket_slot").withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    public static MutableComponent stat(ArtifactProfile.Line l) {
        return Component.literal(StatFormat.amount(l.stat(), l.value()) + " ").append(statName(l.stat()));
    }

    public static Component statName(String stat) {
        if (StatFormat.isAttribute(stat)) return Component.translatable("attribute.name.relicforge." + stat);
        return Component.translatableWithFallback("stat.relicforge." + stat, RelicItem.pretty(stat));
    }

    /** "Your fire relics: damage +15%". */
    public static MutableComponent modifier(ProfileModifier m) {
        String amount;
        if (m.multiply() != 1) {
            double pct = (m.multiply() - 1) * 100;
            amount = (pct >= 0 ? "+" : "") + StatFormat.num(pct) + "%";
        } else {
            amount = (m.add() >= 0 ? "+" : "") + StatFormat.num(m.add());
        }
        return Component.translatable("tooltip.relicforge.artifact.relic_modifier", scope(m.scope()),
                Component.translatable("artifact.relicforge.pstat." + m.stat()), amount);
    }

    /** Who a scope means: "your relics", "your fire relics", "your projectile relics". */
    public static Component scope(Scope s) {
        List<String> words = new ArrayList<>();
        for (String t : s.any()) words.add(tagWord(t));
        for (String t : s.all()) words.add(tagWord(t));
        words.removeIf(String::isEmpty);
        if (words.isEmpty()) return Component.translatable("tooltip.relicforge.artifact.scope.all");
        return Component.translatable("tooltip.relicforge.artifact.scope", String.join(" / ", words));
    }

    private static String tagWord(String tag) {
        if (tag.equals("relic")) return "";
        int colon = tag.indexOf(':');
        String word = colon < 0 ? tag : tag.substring(colon + 1);
        if (tag.startsWith("element:")) return RelicItem.entry(AxisType.ELEMENT, word).getString();
        return RelicItem.pretty(word).toLowerCase(Locale.ROOT);
    }

    public static void rule(MotifRule rule, RelicGenome relic, boolean forRelics, ChatFormatting colour, List<Component> tooltip) {
        for (PowerExplainer.Line line : PowerExplainer.ruleLines(List.of(rule), relic, RelicContent.pool())) {
            Object[] args = line.args().stream().map(RelicItem::argument).toArray();
            String text = Component.translatable(line.key(), args).getString();
            if (forRelics) text = Component.translatable("tooltip.relicforge.artifact.through_relic", scope(rule.scope()), text).getString();
            RelicItem.wrap(tooltip, text, "", colour);
        }
    }

    private static void set(ItemStack stack, ArtifactProfile p, RelicGenome relic, List<Component> tooltip) {
        int worn = ArtifactLoadout.clientSetCount(p.setKey());
        // rf321: a set that counts materials (the Fixtures) counts them, says so, and shows this piece's own perk first.
        boolean byMaterial = ArtifactProfile.countsMaterials(RelicContent.artifacts(), p.setKey());
        tooltip.add(Component.translatable(byMaterial ? "tooltip.relicforge.artifact.set_materials" : "tooltip.relicforge.artifact.set",
                ArtifactProfile.setName(RelicContent.artifacts(), p.setKey()), worn).withStyle(ChatFormatting.DARK_AQUA));
        List<ArtifactProfile.SetBonus> bonuses = ArtifactProfile.setBonuses(RelicContent.artifacts(), p.setKey(), worn);
        String material = p.genome().material();
        ArtifactProfile.SetBonus own = ArtifactProfile.materialBonus(RelicContent.artifacts(), p.setKey(), material,
                ArtifactLoadout.clientWears(p.setKey(), material));
        if (bonuses.isEmpty() && own == null) {
            tooltip.add(Component.translatable("tooltip.relicforge.artifact.set_unwritten").withStyle(ChatFormatting.DARK_GRAY));
        }
        if (own != null) bonus(own, Component.translatable("tooltip.relicforge.artifact.set_own").getString() + " ", relic, tooltip);
        for (ArtifactProfile.SetBonus b : bonuses) bonus(b, "(" + b.pieces() + ") ", relic, tooltip);
    }

    private static void bonus(ArtifactProfile.SetBonus b, String tag, RelicGenome relic, List<Component> tooltip) {
        ChatFormatting colour = b.active() ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY;
        for (ArtifactProfile.Line l : b.stats()) tooltip.add(Component.literal(tag).append(stat(l)).withStyle(colour));
        for (ProfileModifier m : b.modifiers()) tooltip.add(Component.literal(tag).append(modifier(m)).withStyle(colour));
        for (MotifRule r : b.rules()) {
            for (PowerExplainer.Line line : PowerExplainer.ruleLines(List.of(r), relic, RelicContent.pool())) {
                Object[] args = line.args().stream().map(RelicItem::argument).toArray();
                RelicItem.wrap(tooltip, tag + Component.translatable(line.key(), args).getString(), "", colour);
            }
        }
    }
}
