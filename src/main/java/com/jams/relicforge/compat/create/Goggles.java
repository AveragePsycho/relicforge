package com.jams.relicforge.compat.create;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

/** Lines in Create's Goggles readout, indented the way Create's own are. */
final class Goggles {
    private Goggles() {}

    static void line(List<Component> tooltip, int indent, Component text) {
        tooltip.add(Component.literal("    " + " ".repeat(indent)).append(text));
    }

    static void header(List<Component> tooltip, String key) {
        line(tooltip, 0, Component.translatable(key).withStyle(ChatFormatting.GRAY));
    }

    /** "1.25 Mana a second", in aqua. */
    static void rate(List<Component> tooltip, double perSecond) {
        line(tooltip, 1, Component.translatable("relicforge.goggles.mana_rate", number(perSecond)).withStyle(ChatFormatting.AQUA));
    }

    static String number(double v) {
        return v >= 10 ? String.format(Locale.ROOT, "%.0f", v) : String.format(Locale.ROOT, "%.2f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
    }

    static String percent(double fill) {
        return Math.round(Math.max(0, Math.min(1, fill)) * 100) + "%";
    }
}
