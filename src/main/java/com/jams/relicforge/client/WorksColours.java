package com.jams.relicforge.client;

import com.jams.relicforge.item.GritItem;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;

/**
 * The tint of Runeworks' grit, washed grit and slurry: the average colour of the metal's own smelted item as it's
 * drawn (an iron ingot's grey, gold's yellow, a modded ingot's whatever), so any metal looks like itself with no data.
 * Worked out once per metal. Client only.
 */
public final class WorksColours {
    private WorksColours() {}

    private static final Map<Item, Integer> CACHE = new HashMap<>();
    private static final int GREY = 0xB4B4B4;

    public static int of(ItemStack stack) {
        Item source = GritItem.sourceItem(stack);
        if (source == null) return GREY;
        return CACHE.computeIfAbsent(source, WorksColours::average);
    }

    /** A metal's own colour, from its smelted item. */
    public static int ofItem(Item source) {
        return source == null ? GREY : CACHE.computeIfAbsent(source, WorksColours::average);
    }

    /**
     * A fluid's colour as the works draw it: molten metal is its metal run hot (blended toward a forge glow), a brew
     * its potion's colour, anything else its own tint (water's blue, lava's orange).
     */
    public static int of(net.minecraftforge.fluids.FluidStack stack) {
        if (stack.isEmpty()) return GREY;
        if (com.jams.relicforge.rune.WorksFluids.isMolten(stack)) {
            int c = ofItem(com.jams.relicforge.rune.WorksFluids.sourceItem(stack));
            int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
            return Math.min(255, (int) (r * 0.55 + 255 * 0.45)) << 16 | Math.min(255, (int) (g * 0.55 + 140 * 0.45)) << 8 | (int) (b * 0.55 + 40 * 0.45);
        }
        if (com.jams.relicforge.rune.WorksFluids.isBrew(stack)) {
            return com.jams.relicforge.rune.WorksFluids.brewOf(stack).map(com.jams.relicforge.alchemy.BrewColours::of).orElse(0x9A6FD0);
        }
        if (stack.getFluid().isSame(net.minecraft.world.level.material.Fluids.LAVA)) return 0xFF7A1E;
        if (stack.getFluid().isSame(net.minecraft.world.level.material.Fluids.WATER)) return 0x3F76E4;
        int tint = net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions.of(stack.getFluid()).getTintColor(stack);
        return tint & 0xFFFFFF;
    }

    private static int average(Item item) {
        try {
            TextureAtlasSprite sprite = Minecraft.getInstance().getItemRenderer().getModel(new ItemStack(item), null, null, 0).getParticleIcon();
            NativeImage img = sprite.contents().getOriginalImage();
            long r = 0, g = 0, b = 0, n = 0;
            for (int y = 0; y < sprite.contents().height(); y++) {
                for (int x = 0; x < sprite.contents().width(); x++) {
                    int abgr = img.getPixelRGBA(x, y);
                    if ((abgr >>> 24) < 128) continue;
                    r += abgr & 0xFF;
                    g += (abgr >> 8) & 0xFF;
                    b += (abgr >> 16) & 0xFF;
                    n++;
                }
            }
            if (n == 0) return GREY;
            // A little lighter than the average: the models' grey textures darken it again.
            int rr = (int) Math.min(255, r / n * 1.15), gg = (int) Math.min(255, g / n * 1.15), bb = (int) Math.min(255, b / n * 1.15);
            return rr << 16 | gg << 8 | bb;
        } catch (RuntimeException e) {
            return GREY;
        }
    }

    /** Resource packs reloaded: work the colours out afresh. */
    public static void clear() {
        CACHE.clear();
    }
}
