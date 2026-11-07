package com.jams.relicforge.item;

import com.jams.relicforge.core.ui.ForgeKit;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import java.util.List;

/**
 * The Forge Kit's tooltip ladder ({@link ForgeKit.Ladder}) as tooltip lines: call it from {@code appendHoverText}
 * (an item's or a block's) so every Relicforge tooltip has the same shape: name, one grey role line, summary on Shift.
 */
public final class KitTooltips {
    private KitTooltips() {}

    /** Adds {@code ladder}'s lines to {@code tooltip}, reading Shift on the client (a server sees no Shift). */
    public static void append(List<Component> tooltip, ForgeKit.Ladder ladder) {
        for (ForgeKit.Line line : ladder.lines(shift())) tooltip.add(line(line));
    }

    /** A role line and summary keys, without building a Ladder first. */
    public static void append(List<Component> tooltip, String role, String... summary) {
        append(tooltip, ForgeKit.Ladder.of(role, summary));
    }

    static Component line(ForgeKit.Line line) {
        return Component.translatable(line.key(), line.args()).withStyle(Style.EMPTY.withColor(line.colour() & 0xFFFFFF));
    }

    private static boolean shift() {
        Boolean down = DistExecutor.unsafeCallWhenOn(Dist.CLIENT, () -> com.jams.relicforge.client.ClientHooks::shiftDown);
        return down != null && down;
    }
}
