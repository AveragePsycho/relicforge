package com.jams.relicforge.client.sundry;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.registry.ModItems;
import com.jams.relicforge.sundry.SundryNbt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.IItemDecorator;
import net.minecraftforge.client.event.RegisterItemDecorationsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * A sundry's icon (design v2.1): its uses as pips along the bottom (lit for each one left, dark for each spent), not a
 * durability bar that reads as "about to break", and its wait between uses as the grey sweep vanilla cooldowns draw.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class SundryDecorator implements IItemDecorator {
    static final SundryDecorator INSTANCE = new SundryDecorator();

    @SubscribeEvent
    public static void register(RegisterItemDecorationsEvent event) {
        for (var item : ModItems.SUNDRIES.values()) event.register(item.get(), INSTANCE);
    }

    @Override
    public boolean render(GuiGraphics g, Font font, ItemStack stack, int x, int y) {
        int max = SundryNbt.maxUses(stack), uses = SundryNbt.uses(stack);
        if (max <= 0) return false;
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        // The wait: the white sweep vanilla cooldowns draw, sinking as it runs out.
        var level = Minecraft.getInstance().level;
        long now = level == null ? 0 : level.getGameTime();
        long ready = SundryNbt.readyAt(stack), used = SundryNbt.usedAt(stack);
        if (ready > now && ready > used) {
            float left = (ready - now) / (float) (ready - used);
            int top = y + Math.round(16 * (1 - left));
            g.fill(x, top, x + 16, y + 16, 0x7FFFFFFF);
        }
        // The pips: one per use, two pixels wide with a gap, centred under the icon.
        int w = max * 2 + (max - 1);
        int px = x + (16 - w) / 2, py = y + 14;
        for (int i = 0; i < max; i++) {
            int colour = i < uses ? (SundryNbt.armed(stack) ? 0xFFFFB040 : 0xFFF2E6C8) : 0xFF3A3430;
            g.fill(px + i * 3, py, px + i * 3 + 2, py + 2, 0xFF000000);
            g.fill(px + i * 3, py, px + i * 3 + 2, py + 1, colour);
        }
        g.pose().popPose();
        return false;
    }
}
