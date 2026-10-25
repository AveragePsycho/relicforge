package com.jams.relicforge.client;

import com.jams.relicforge.core.rank.Transcendence;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicItem;
import net.minecraft.Util;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * A relic's rank colour on every screen (rf558, Q33): its rarity's tooltip colour, and for a Transcendent relic the pale
 * gold of its tooltip and drop beam with a slow shimmer toward white, so the rank above Mythic never reads as Mythic in
 * the Core, the radial menu, the Pocket or the HUD. Colours are 0xRRGGBB.
 */
public final class RankColours {
    private RankColours() {}

    /** Shimmer period (ms). */
    private static final double PERIOD = 1600;

    /** The relic's colour, still: its rarity's, or Transcendent's pale gold; {@code fallback} with no relic. */
    public static int still(@Nullable RelicGenome g, int fallback) {
        if (g == null) return fallback;
        if (Transcendence.is(g)) return RelicItem.TRANSCENDENT_RGB;
        Integer c = RelicItem.color(g.rarity()).getColor();
        return c == null ? fallback : c;
    }

    /** As {@link #still}, with the Transcendent shimmer (for screens drawn every frame). */
    public static int of(@Nullable RelicGenome g, int fallback) {
        if (g == null || !Transcendence.is(g)) return still(g, fallback);
        double k = 0.5 + 0.5 * Math.sin(Util.getMillis() / PERIOD * Math.PI * 2);
        return mix(RelicItem.TRANSCENDENT_RGB, 0xFFFFFF, 0.6 * k);
    }

    /** A stack's: a relic's colour (with the shimmer), else {@code fallback}. Only Mythic stacks are read further. */
    public static int of(ItemStack stack, int fallback) {
        if (!(stack.getItem() instanceof RelicItem)) return fallback;
        return com.jams.relicforge.item.RelicNbt.fromStack(stack).map(g -> of(g, fallback)).orElse(fallback);
    }

    private static int mix(int a, int b, double t) {
        int r = (int) Math.round((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
        int gr = (int) Math.round((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
        int bl = (int) Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
        return r << 16 | gr << 8 | bl;
    }
}
