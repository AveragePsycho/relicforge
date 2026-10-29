package com.jams.relicforge.season;

import com.jams.relicforge.RelicForge;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The one thing a veteran carries out of a season (Q6 A): a small mark by their name in the tab list for each season
 * they played before this one. Cosmetic only. Runs before New Leaf's numeral (LeafMarks, lowest), which follows it.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class SeasonMarks {
    private SeasonMarks() {}

    /** The mark's colour: old parchment. */
    static final int INK = 0x8C7B5E;

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onTabName(PlayerEvent.TabListNameFormat event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        int n = SeasonData.of(p.server).pastSeasons(p.getUUID());
        if (n <= 0) return;
        Component base = event.getDisplayName() != null ? event.getDisplayName() : p.getName();
        String mark = n <= 3 ? "✧".repeat(n) : "✧" + n;
        event.setDisplayName(base.copy().append(Component.literal(" " + mark).withStyle(s -> s.withColor(INK))));
    }
}
