package com.jams.relicforge.client.guide;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.guide.GuideView;
import com.jams.relicforge.registry.ModItems;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.IItemDecorator;
import net.minecraftforge.client.event.RegisterItemDecorationsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The Smith's Guide wears a bookmark ribbon off its top corner while it holds a page the reader hasn't opened (Q3 A). */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class GuideRibbon implements IItemDecorator {
    static final GuideRibbon INSTANCE = new GuideRibbon();

    @SubscribeEvent
    public static void register(RegisterItemDecorationsEvent event) {
        event.register(ModItems.SMITHS_GUIDE.get(), INSTANCE);
    }

    @Override
    public boolean render(GuiGraphics g, Font font, ItemStack stack, int x, int y) {
        if (!GuideReads.anyUnread()) return false;
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        int rx = x + 11, ry = y;
        g.fill(rx, ry, rx + 3, ry + 7, GuideView.RIBBON);
        g.fill(rx, ry, rx + 1, ry + 7, GuideView.RIBBON_LIGHT);
        g.fill(rx, ry + 7, rx + 1, ry + 8, GuideView.RIBBON);
        g.fill(rx + 2, ry + 7, rx + 3, ry + 8, GuideView.RIBBON);
        g.pose().popPose();
        return false;
    }
}
