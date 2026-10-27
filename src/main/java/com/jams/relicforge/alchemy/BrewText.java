package com.jams.relicforge.alchemy;

import com.jams.relicforge.core.alchemy.Aspects;
import com.jams.relicforge.core.alchemy.Brew;
import com.jams.relicforge.core.alchemy.BrewEffect;
import com.jams.relicforge.core.alchemy.Brewing;
import com.jams.relicforge.core.alchemy.Form;
import com.jams.relicforge.item.RelicItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** What a brew says about itself (rf108): flask tooltips, an oiled weapon's line, the Athanor's preview. */
public final class BrewText {
    private BrewText() {}

    public static MutableComponent name(Brew b) {
        return Component.literal(b.name()).withStyle(RelicItem.color(b.rarity()));
    }

    /** Every line about a brew under its name. */
    public static List<Component> lines(Brew b, double freshness) {
        List<Component> out = new ArrayList<>();
        out.add(Component.translatable("tooltip.relicforge.brew.rank", title(b.rarity().id()), title(b.quality().id()),
                Component.translatable("tooltip.relicforge.brew.base." + b.base().id())).withStyle(ChatFormatting.GRAY));
        Form form = b.form();
        for (BrewEffect e : b.effects()) {
            if (form == Form.OIL && !Aspects.facet(e.aspect())) continue; // an oil carries only its facets
            out.add(effect(b, e, form).withStyle(e.kind() == Aspects.Kind.AFFLICTION ? ChatFormatting.RED : ChatFormatting.BLUE));
        }
        out.add(Component.translatable("tooltip.relicforge.brew.form." + form.id(),
                form == Form.OIL ? Brewing.OIL_BLOWS[b.rarity().ordinal()] : Brewing.SPLASH_RADIUS).withStyle(ChatFormatting.DARK_GRAY));
        if (form == Form.DRAUGHT) {
            out.add(Component.translatable("tooltip.relicforge.brew.toxicity", fmt(b.toxicity())).withStyle(ChatFormatting.DARK_GREEN));
        }
        if (b.sealed()) {
            out.add(Component.translatable("tooltip.relicforge.brew.sealed", Component.translatable("rune.relicforge.name." + b.sealWhen()))
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
        }
        if (freshness < 0.999) {
            out.add(Component.translatable("tooltip.relicforge.brew.fading", Math.round(freshness * 100)).withStyle(ChatFormatting.GOLD));
        } else {
            out.add(Component.translatable("tooltip.relicforge.brew.keeps", b.keepDays()).withStyle(ChatFormatting.DARK_GRAY));
        }
        return out;
    }

    public static MutableComponent effect(Brew b, BrewEffect e, Form form) {
        Component noun = Component.literal(Brewing.noun(e.aspect()));
        String time = time(form == Form.SPLASH ? (int) Math.round(e.ticks() * Brewing.SPLASH_TIME) : e.ticks());
        return switch (e.kind()) {
            case BLESSING, AFFLICTION -> form == Form.OIL
                    ? Component.translatable("tooltip.relicforge.brew.facet_oil", noun, pct(e.value()), Brewing.OIL_STACKS)
                    : Component.translatable("tooltip.relicforge.brew.facet", noun, pct(e.value()), time);
            case RESERVE -> Component.translatable("tooltip.relicforge.brew.restore", pct(e.value()),
                    Component.translatable("tooltip.relicforge.brew.reserve." + e.aspect()));
            case ELIXIR -> Component.translatable("tooltip.relicforge.brew.elixir", (long) e.value(),
                    Component.translatable("tooltip.relicforge.brew.elixir." + e.aspect()), time);
            case CLEANSE -> Component.translatable("tooltip.relicforge.brew.cleanse", (long) e.value());
            case ODDITY -> switch (e.aspect()) {
                case com.jams.relicforge.core.alchemy.Aspects.BLIGHTWARD -> Component.translatable("tooltip.relicforge.brew.blightward",
                        pct(com.jams.relicforge.core.alchemy.BlightBrews.ward(b.rarity().ordinal())), time);
                case com.jams.relicforge.core.alchemy.Aspects.TAINT -> Component.translatable("tooltip.relicforge.brew.taint", time)
                        .withStyle(ChatFormatting.DARK_AQUA);
                case com.jams.relicforge.core.alchemy.Aspects.BETWEEN -> Component.translatable("tooltip.relicforge.brew.between",
                        pct(com.jams.relicforge.core.alchemy.Brewing.betweenChance(b.rarity().ordinal())), time);
                default -> Component.translatable("tooltip.relicforge.brew.oddity", noun, time);
            };
            case SPECIAL -> Component.literal(e.aspect());
        };
    }

    public static String pct(double share) {
        double p = share * 100;
        return p < 10 ? String.format(Locale.ROOT, "%.1f%%", p) : Math.round(p) + "%";
    }

    public static String time(int ticks) {
        int s = ticks / 20;
        return s / 60 + ":" + String.format(Locale.ROOT, "%02d", s % 60);
    }

    private static String fmt(double v) {
        return v == Math.floor(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.1f", v);
    }

    private static String title(String id) {
        return Aspects.title(id);
    }
}
