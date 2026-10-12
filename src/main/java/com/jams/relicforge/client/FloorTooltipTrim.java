package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.FloorStock;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicNbt;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * rf281 (Jams, 93A): a Backrooms floor relic's tooltip is trimmed in its floor's colour (the Parkade's sodium orange, the
 * Hotel's claret), fading to a darker shade at the bottom as the vanilla border does.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class FloorTooltipTrim {
    private FloorTooltipTrim() {}

    @SubscribeEvent
    public static void onColor(RenderTooltipEvent.Color event) {
        if (!(event.getItemStack().getItem() instanceof RelicItem)) return;
        RelicNbt.fromStack(event.getItemStack()).ifPresent(g -> {
            FloorStock.Floor floor = RelicItem.floorOf(g);
            if (floor == null) return;
            int rgb = floor.colour();
            event.setBorderStart(0xF0000000 | rgb);
            event.setBorderEnd(0xF0000000 | darker(rgb));
        });
    }

    /** Half as bright. */
    static int darker(int rgb) {
        return (rgb >> 1) & 0x7F7F7F;
    }
}
