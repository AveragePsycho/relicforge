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
            int rgb;
            if (floor != null) rgb = floor.colour();
            else if (bloom(g)) rgb = bloomColour(event.getItemStack());
            else return;
            event.setBorderStart(0xF0000000 | rgb);
            event.setBorderEnd(0xF0000000 | darker(rgb));
        });
    }

    /** The Bloom's relics (zombie outbreak thread E): trimmed in the colours of the city they came out of. */
    public static final int OVERGROWN = 0x7E9A3C, ASHEN = 0xD46A34;

    static boolean bloom(com.jams.relicforge.core.relic.RelicGenome g) {
        for (String o : com.jams.relicforge.core.axis.Provenance.originsOf(g, com.jams.relicforge.RelicContent.pool())) {
            if (com.jams.relicforge.core.axis.Provenance.isBloom(o)) return true;
        }
        return false;
    }

    static int bloomColour(net.minecraft.world.item.ItemStack st) {
        return st.getTag() != null && st.getTag().getByte(com.jams.relicforge.bloom.relic.BloomDrops.BIOME) == 1 ? ASHEN : OVERGROWN;
    }

    /** Half as bright. */
    static int darker(int rgb) {
        return (rgb >> 1) & 0x7F7F7F;
    }
}
