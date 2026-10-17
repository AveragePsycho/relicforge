package com.jams.relicforge.client.archivist.prelude;

import com.jams.relicforge.core.archivist.Journal;
import com.jams.relicforge.core.archivist.JournalText;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

/** A torn journal page read (rf418): its entry, as the Ledger draws it, into chat. */
public final class TornPages {
    private TornPages() {}

    public static void read(int n) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        mc.player.sendSystemMessage(Component.literal(JournalText.title(I18n.get("archivist.relicforge.journal." + n + ".title"), n))
                .withStyle(ChatFormatting.GOLD));
        for (int i = 1; i <= Journal.lines(n); i++)
            mc.player.sendSystemMessage(Component.literal(JournalText.line(I18n.get("archivist.relicforge.journal." + n + ".line." + i), n, i))
                    .withStyle(ChatFormatting.GRAY));
    }
}
