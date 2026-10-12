package com.jams.relicforge.sigil;

import com.jams.relicforge.artifact.ArtifactTooltip;
import com.jams.relicforge.core.artifact.ArtifactCategory;
import com.jams.relicforge.core.artifact.ArtifactKind;
import com.jams.relicforge.core.artifact.ArtifactProfile;
import com.jams.relicforge.core.artifact.SigilDef;
import com.jams.relicforge.core.artifact.SigilProfile;
import com.jams.relicforge.core.artifact.Sigils;
import com.jams.relicforge.core.compose.MotifRule;
import com.jams.relicforge.core.compose.ProfileModifier;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * A sigil stone in words (rf269), loose or set: its name, its stat lines, what it lends relics, its rules (invoke
 * rules say "When you invoke the sigil"), its power, and a Blighted stone's costs and Mark.
 */
public final class SigilTooltip {
    private SigilTooltip() {}

    /** Blighted stones' seams: the Annex's blue. */
    public static final int BLIGHT_BLUE = 0x3FD0FF;

    /** "Sigil sockets: 1 of 2 filled" on an artifact. */
    public static void sockets(ArtifactProfile p, List<Component> tooltip) {
        int n = Sigils.sockets(p.genome().rarity());
        tooltip.add(Component.translatable("tooltip.relicforge.sigil.sockets", p.genome().sigils().size(), n).withStyle(ChatFormatting.DARK_AQUA));
    }

    /**
     * Everything one stone does.
     *
     * @param set whether it's set in an artifact (a header line with its name), or a loose stone (the item name says it)
     */
    public static void lines(SigilProfile sp, List<Component> tooltip, boolean set) {
        SigilDef def = sp.def();
        ChatFormatting rankColour = RelicItem.color(sp.genome().rarity());
        if (set) {
            tooltip.add(Component.literal("◆ ").append(Component.literal(sp.name()))
                    .append(Component.literal(" (")).append(Component.translatable("rarity.relicforge." + sp.genome().rarity().id())).append(")")
                    .withStyle(def.blighted() ? ChatFormatting.AQUA : rankColour));
        }
        String indent = set ? "  " : "";
        for (ArtifactProfile.Line l : sp.stats()) tooltip.add(Component.literal(indent).append(ArtifactTooltip.stat(l)).withStyle(ChatFormatting.AQUA));
        for (ProfileModifier m : sp.modifiers()) tooltip.add(Component.literal(indent).append(ArtifactTooltip.modifier(m)).withStyle(ChatFormatting.GOLD));
        RelicGenome relic = sp.relic();
        List<Component> rules = new ArrayList<>();
        for (MotifRule r : sp.gearRules()) ArtifactTooltip.rule(r, relic, false, ChatFormatting.LIGHT_PURPLE, rules);
        for (MotifRule r : sp.relicRules()) ArtifactTooltip.rule(r, relic, true, ChatFormatting.GOLD, rules);
        for (Component c : rules) tooltip.add(Component.literal(indent).append(c));
        if (def.power().equals("grow")) {
            tooltip.add(Component.literal(indent).append(Component.translatable("tooltip.relicforge.sigil.power.grow",
                    pct(def.param("damage", 0.5)), num(def.param("reach", 1.5)), pct(def.param("share", 0.45))))
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        for (ArtifactProfile.Line l : sp.costs()) {
            tooltip.add(Component.literal(indent).append(Component.translatable("tooltip.relicforge.sigil.cost", ArtifactTooltip.stat(l)))
                    .withStyle(ChatFormatting.RED));
        }
        if (def.blighted()) tooltip.add(Component.literal(indent).append(Component.translatable("tooltip.relicforge.sigil.mark"))
                .withStyle(ChatFormatting.DARK_RED));
    }

    /** A loose stone: rank and kind, what it sets into, then its lines and how to set it. */
    public static void stone(SigilProfile sp, List<Component> tooltip) {
        SigilDef def = sp.def();
        tooltip.add(Component.translatable(def.blighted() ? "tooltip.relicforge.sigil.rank_blighted" : "tooltip.relicforge.sigil.rank",
                Component.translatable("rarity.relicforge." + sp.genome().rarity().id())).withStyle(RelicItem.color(sp.genome().rarity())));
        tooltip.add(Component.translatable("tooltip.relicforge.sigil.fits", fits(def)).withStyle(ChatFormatting.GRAY));
        lines(sp, tooltip, false);
        if (def.invokes()) tooltip.add(Component.translatable("tooltip.relicforge.sigil.invoke_hint").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("tooltip.relicforge.sigil.how", Sigils.anvilCost(sp.genome().rarity())).withStyle(ChatFormatting.DARK_GRAY));
    }

    /** "weapons", "boots, leggings", "weapons, trinkets". */
    public static Component fits(SigilDef def) {
        List<String> words = new ArrayList<>();
        if (!def.kinds().isEmpty()) {
            for (ArtifactKind k : ArtifactKind.values()) {
                if (def.kinds().contains(k)) words.add(Component.translatable("artifact.relicforge.kind." + k.id()).getString());
            }
        } else {
            for (ArtifactCategory c : ArtifactCategory.values()) {
                if (def.categories().contains(c)) words.add(Component.translatable("tooltip.relicforge.sigil.category." + c.id()).getString());
            }
        }
        return Component.literal(String.join(", ", words));
    }

    private static String pct(double v) {
        return Math.round(v * 100) + "%";
    }

    private static String num(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(Math.round(v * 10) / 10.0);
    }
}
