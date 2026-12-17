package com.jams.relicforge.client.workshop;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.item.TravellerTooltip;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Workshop guidance T3 (Jams 2026-12-17): the Traveller drawn in a workpiece's tooltip. A pale card with the route's
 * stations as their own block icons, in order, joined by a cord: a done station is punched through and faded, the next
 * one sits in a brass frame, and a station that doesn't stand within 12 blocks of the reader is only a dashed ghost.
 * Holding Shift with the next station missing turns the card over: that station's recipe, drawn as its ingredients.
 * No words anywhere on it.
 */
public final class TravellerCard implements ClientTooltipComponent {
    private static final int CELL = 20, PAD = 4;
    private static final int CARD = 0xFFE6DCC4, CARD_EDGE = 0xFF8A7A5C, CORD = 0xFF6A5A44, HOLE = 0xFF2A2018,
            GHOST = 0xC8E6DCC4, DASH = 0xFF9A8A6C;

    private final List<ItemStack> icons = new ArrayList<>();
    private final List<Boolean> done;
    private final int next;

    public TravellerCard(TravellerTooltip t) {
        for (String id : t.stations()) {
            Block b = ForgeRegistries.BLOCKS.getValue(RelicForge.id(id));
            icons.add(b == null || b == Blocks.AIR ? ItemStack.EMPTY : new ItemStack(b));
        }
        this.done = t.done();
        this.next = t.next();
    }

    @Override
    public int getHeight() {
        return CELL + PAD * 2 + 2 + (back() != null ? 3 * 9 + PAD + 2 : 0);
    }

    @Override
    public int getWidth(Font font) {
        return Math.max(icons.size() * CELL + PAD * 2, back() != null ? 3 * 10 + PAD * 2 + CELL : 0);
    }

    /** The next station's recipe ingredients when it isn't built near and Shift is held, else null. */
    private List<ItemStack> back() {
        if (next < 0 || next >= icons.size() || !Screen.hasShiftDown() || built(next)) return null;
        ItemStack want = icons.get(next);
        var level = Minecraft.getInstance().level;
        if (want.isEmpty() || level == null) return null;
        for (Recipe<?> r : level.getRecipeManager().getRecipes()) {
            ItemStack out = r.getResultItem(level.registryAccess());
            if (out.isEmpty() || out.getItem() != want.getItem()) continue;
            List<ItemStack> grid = new ArrayList<>();
            int w = r instanceof net.minecraft.world.item.crafting.ShapedRecipe s ? s.getWidth() : 3;
            List<Ingredient> ing = r.getIngredients();
            for (int i = 0; i < 9; i++) {
                int col = i % 3, row = i / 3;
                int k = col < w ? row * w + col : -1;
                ItemStack[] options = k >= 0 && k < ing.size() ? ing.get(k).getItems() : new ItemStack[0];
                grid.add(options.length == 0 ? ItemStack.EMPTY : options[0]);
            }
            return grid;
        }
        return null;
    }

    private boolean built(int i) {
        ItemStack s = icons.get(i);
        return s.isEmpty() || Near.has(((net.minecraft.world.item.BlockItem) s.getItem()).getBlock());
    }

    @Override
    public void renderImage(Font font, int x, int y, GuiGraphics g) {
        int w = icons.size() * CELL + PAD * 2, h = CELL + PAD * 2;
        // The card, its punched corner hole and the cord that ties it on.
        g.fill(x, y + 1, x + w, y + h + 1, CARD_EDGE);
        g.fill(x + 1, y + 2, x + w - 1, y + h, CARD);
        g.fill(x + 3, y + 4, x + 5, y + 6, HOLE);
        int mid = y + 1 + h / 2;
        g.fill(x + PAD + CELL / 2, mid, x + PAD + (icons.size() - 1) * CELL + CELL / 2, mid + 1, CORD);
        for (int i = 0; i < icons.size(); i++) {
            int cx = x + PAD + i * CELL + 2, cy = y + 1 + PAD + 2;
            boolean isDone = i < done.size() && done.get(i);
            boolean ghost = !isDone && !built(i);
            if (i == next) {
                g.fill(cx - 2, cy - 2, cx + 18, cy + 18, com.jams.relicforge.core.ui.ForgeFrame.BRASS_DARK);
                g.fill(cx - 1, cy - 1, cx + 17, cy + 17, com.jams.relicforge.core.ui.ForgeFrame.BRASS_LIGHT);
                g.fill(cx, cy, cx + 16, cy + 16, CARD);
            } else {
                g.fill(cx, cy, cx + 16, cy + 16, CARD);
            }
            if (!icons.get(i).isEmpty()) g.renderItem(icons.get(i), cx, cy);
            g.pose().pushPose();
            g.pose().translate(0, 0, 200);
            if (isDone) {
                // Punched: the station's stamp faded under the card, a hole through its corner.
                g.fill(cx, cy, cx + 16, cy + 16, 0x99E6DCC4);
                g.fill(cx + 11, cy + 1, cx + 15, cy + 5, HOLE);
                g.fill(cx + 12, cy, cx + 14, cy + 6, HOLE);
                g.fill(cx + 10, cy + 2, cx + 16, cy + 4, HOLE);
            } else if (ghost) {
                // Not built near: a pale ghost in a dashed outline.
                g.fill(cx, cy, cx + 16, cy + 16, GHOST);
                for (int d = 0; d < 16; d += 4) {
                    g.fill(cx + d, cy - 1, cx + d + 2, cy, DASH);
                    g.fill(cx + d, cy + 16, cx + d + 2, cy + 17, DASH);
                    g.fill(cx - 1, cy + d, cx, cy + d + 2, DASH);
                    g.fill(cx + 16, cy + d, cx + 17, cy + d + 2, DASH);
                }
            }
            g.pose().popPose();
        }
        List<ItemStack> back = back();
        if (back == null) return;
        // Turned over: the missing station beside its recipe, in small.
        int by = y + h + 4;
        g.fill(x, by, x + 3 * 10 + PAD * 2 + CELL, by + 3 * 9 + PAD + 1, CARD_EDGE);
        g.fill(x + 1, by + 1, x + 3 * 10 + PAD * 2 + CELL - 1, by + 3 * 9 + PAD, CARD);
        g.pose().pushPose();
        g.pose().translate(x + PAD, by + 2, 0);
        g.pose().scale(0.5f, 0.5f, 1);
        for (int i = 0; i < 9; i++) {
            if (back.get(i).isEmpty()) continue;
            g.renderItem(back.get(i), (i % 3) * 20, (i / 3) * 18);
        }
        g.pose().popPose();
        g.renderItem(icons.get(next), x + PAD + 3 * 10 + 4, by + 6);
    }

    /** Which station blocks stand within 12 blocks of the reader, looked over once a second. */
    static final class Near {
        private static long at = Long.MIN_VALUE / 2;
        private static final Set<Block> FOUND = new HashSet<>();

        static boolean has(Block b) {
            var mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) return true;
            long now = mc.level.getGameTime();
            if (now - at >= 20 || now < at) {
                at = now;
                FOUND.clear();
                BlockPos c = mc.player.blockPosition();
                BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
                for (int dx = -12; dx <= 12; dx++) for (int dy = -6; dy <= 6; dy++) for (int dz = -12; dz <= 12; dz++) {
                    p.set(c.getX() + dx, c.getY() + dy, c.getZ() + dz);
                    Block k = mc.level.getBlockState(p).getBlock();
                    var key = ForgeRegistries.BLOCKS.getKey(k);
                    if (key != null && key.getNamespace().equals(RelicForge.MODID)) FOUND.add(k);
                }
            }
            return FOUND.contains(b);
        }
    }
}
