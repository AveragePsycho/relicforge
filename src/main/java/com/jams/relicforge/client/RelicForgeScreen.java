package com.jams.relicforge.client;

import com.jams.relicforge.block.RelicForgeBlockEntity;
import com.jams.relicforge.block.Station;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.workshop.WorkshopTier;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.menu.RelicForgeMenu;
import com.jams.relicforge.workshop.HearthPlan;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import com.jams.relicforge.client.ui.FitButton;
import com.jams.relicforge.client.ui.WorkshopSkin;
import com.jams.relicforge.core.ui.ForgeFrame;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * The Hearth. Load relics, ten shards, or an artifact material in the two rows; the panel says
 * what that makes, how to make it rarer, which of the five stations the workshop around it has,
 * and its tier; "Begin" hands the workpiece out on the right. Hovering the "?" lists every recipe.
 * Every line of text has the panel's full width and room for two lines, so nothing is cut off.
 */
public class RelicForgeScreen extends AbstractContainerScreen<RelicForgeMenu> {
    // The Spatial Core's walnut and brass (rf310; was a purple slate).
    private static final int SLOT_EDGE = ForgeFrame.BRASS_DARK;
    private static final int TEXT = ForgeFrame.INK, MUTED = ForgeFrame.MUTED, GOOD = 0xFF6BE08A, BAD = 0xFFE0524D, EMBER = 0xFFE89A3C;

    private Button start;
    private final com.jams.relicforge.client.workshop.AnvilArt art = new com.jams.relicforge.client.workshop.AnvilArt();
    private int artTicks;
    private static final int TEXT_W = 160, STATIONS_W = 160;

    public RelicForgeScreen(RelicForgeMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 176;
        imageHeight = RelicForgeMenu.INVENTORY_Y + 58 + 24;
        inventoryLabelY = RelicForgeMenu.INVENTORY_Y - 11;
    }

    @Override
    protected void init() {
        super.init();
        start = addRenderableWidget(new FitButton(leftPos + 124, topPos + 58, 46, 16, Component.translatable("screen.relicforge.hearth.start"), b -> {
            if (minecraft != null && minecraft.gameMode != null) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, RelicForgeBlockEntity.BUTTON_START);
            }
        }));
    }

    private boolean overHelp(int mouseX, int mouseY) {
        int hx = leftPos + imageWidth - 16, hy = topPos + 4;
        return mouseX >= hx && mouseX < hx + 12 && mouseY >= hy && mouseY < hy + 11;
    }

    private int status() {
        return menu.get(RelicForgeBlockEntity.DATA_STATUS);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (start != null) start.active = status() == 0;
        artTicks++;
        art.tick();
        if (status() == 0 && artTicks % 40 == 0) art.strike(0.4f);
    }

    private static final int HELP_LINES = 8;

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        if (overHelp(mouseX, mouseY)) {
            List<FormattedCharSequence> lines = new ArrayList<>();
            // P13: styled here rather than with colour codes in the lang lines; the heading gold, the guide pointer grey.
            for (int i = 1; i <= HELP_LINES; i++) {
                String key = "screen.relicforge.hearth.help." + i;
                net.minecraft.ChatFormatting style = i == 1 ? net.minecraft.ChatFormatting.GOLD
                        : i == HELP_LINES ? net.minecraft.ChatFormatting.GRAY : net.minecraft.ChatFormatting.WHITE;
                lines.addAll(font.split(Component.translatable(key).withStyle(style), 220));
            }
            g.renderTooltip(font, lines, mouseX, mouseY);
        }
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        WorkshopSkin.window(g, x, y, imageWidth, imageHeight, 1);
        for (Slot slot : menu.slots) {
            int sx = x + slot.x, sy = y + slot.y;
            boolean output = slot.index == RelicForgeBlockEntity.OUTPUT;
            int edge = output ? ForgeFrame.BRASS : SLOT_EDGE;
            int pad = output ? 3 : 1;
            WorkshopSkin.slot(g, sx, sy, pad, edge);
        }
        // Embers under the inputs, brighter when the work can start.
        long t = minecraft != null && minecraft.level != null ? minecraft.level.getGameTime() : 0;
        alloySheen(g, x, y, t + partialTick);
        int glow = status() == 0 ? EMBER : 0xFF5A3A22;
        for (int i = 0; i < 24; i++) {
            int ex = x + 12 + (int) ((i * 37 + t / 3) % 98);
            int ey = y + 56 + (i * 13) % 2;
            g.fill(ex, ey, ex + 2, ey + 1, glow);
        }
        // Arrow to the output.
        int ay = y + RelicForgeMenu.OUTPUT_Y + 8;
        int arrow = status() == 0 ? EMBER : SLOT_EDGE;
        g.fill(x + 116, ay - 1, x + 140, ay + 1, arrow);
        for (int i = 0; i < 4; i++) g.fill(x + 140 - i, ay - 1 - i, x + 141 - i, ay + 1 + i, arrow);
    }

    /**
     * The wordless alloy tell (audit finding 12): a clutch in the shares of a named alloy shines a pale-gold sheen across
     * its material slots; the right materials in the wrong shares only catch a faint glint now and then. Never a name.
     */
    private void alloySheen(GuiGraphics g, int x, int y, float t) {
        List<ItemStack> inputs = new ArrayList<>();
        for (int i = 0; i < RelicForgeBlockEntity.INPUTS; i++) inputs.add(menu.getSlot(i).getItem());
        HearthPlan plan = HearthPlan.of(inputs, 0);
        if (!plan.alloy()) return;
        int hint = com.jams.relicforge.core.artifact.Alloying.hint(com.jams.relicforge.RelicContent.artifacts(), plan.clutch());
        if (hint == com.jams.relicforge.core.artifact.Alloying.HINT_NONE) return;
        boolean named = hint == com.jams.relicforge.core.artifact.Alloying.HINT_NAMED;
        float period = named ? 40f : 90f;
        float phase = (t % period) / period;
        if (!named && phase > 0.35f) return;
        float sweep = named ? phase : phase / 0.35f;
        int alpha = named ? 0x70 : 0x30;
        for (int i = 0; i < RelicForgeBlockEntity.INPUTS; i++) {
            Slot slot = menu.getSlot(i);
            if (slot.getItem().isEmpty() || HearthPlan.materialOf(com.jams.relicforge.RelicContent.artifacts(), slot.getItem()) == null) continue;
            int sx = x + slot.x, sy = y + slot.y;
            // A diagonal band crossing the slot, a little later in each slot so it reads as one sweep.
            float local = sweep * 1.6f - i * 0.06f;
            int band = (int) (local * 40) - 12;
            for (int row = 0; row < 16; row++) {
                int c0 = band - row / 2, c1 = c0 + 5;
                int a = Math.max(0, c0), b = Math.min(16, c1);
                if (a < b) g.fill(sx + a, sy + row, sx + b, sy + row + 1, (alpha << 24) | 0xFFF2C2);
            }
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, 8, 6, ForgeFrame.BRASS_LIGHT, true);
        WorkshopSkin.heading(g, font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, imageWidth - 8);
        art.draw(g, 118, 7, 1, artTicks, status() == 0 ? 0xFFB040 : -1, false);
        // The help mark.
        int hx = imageWidth - 16;
        WorkshopSkin.help(g, font, hx, 4, mouseX - leftPos >= hx && mouseX - leftPos < hx + 12 && mouseY - topPos >= 4 && mouseY - topPos < 15);

        // Tier and stations.
        WorkshopTier tier = WorkshopTier.byIndex(menu.get(RelicForgeBlockEntity.DATA_TIER));
        g.drawString(font, Component.translatable("screen.relicforge.hearth.tier", Component.translatable("workshop.relicforge.tier." + tier.id())),
                8, 60, TEXT, false);
        int mask = menu.get(RelicForgeBlockEntity.DATA_STATIONS);
        int sx = 8, sy = 78;
        for (Station s : Station.values()) {
            if (s == Station.HEARTH || !s.oldPath()) continue;
            boolean has = (mask & (1 << (s.ordinal() - 1))) != 0;
            Component name = Component.translatable("workshop.relicforge.short." + s.id());
            String mark = has ? "✔ " : "✘ ";
            int w = font.width(mark) + font.width(name) + 6;
            if (sx + w > 8 + STATIONS_W) {
                sx = 8;
                sy += 10;
            }
            g.drawString(font, mark, sx, sy, has ? GOOD : BAD, false);
            g.drawString(font, name, sx + font.width(mark), sy, has ? TEXT : MUTED, false);
            sx += w;
        }

        // What the contents make, or what's wrong.
        List<ItemStack> inputs = new ArrayList<>();
        for (int i = 0; i < RelicForgeBlockEntity.INPUTS; i++) inputs.add(menu.getSlot(i).getItem());
        HearthPlan plan = HearthPlan.of(inputs, 0);
        int status = status();
        Component line;
        int colour;
        if (plan.ok()) {
            MutableComponent l = Component.translatable("screen.relicforge.hearth.plan", Component.translatable("rarity.relicforge." + plan.rarity().id())
                    .withStyle(RelicItem.color(plan.rarity())), Component.translatable("workshop.relicforge.job." + plan.kind().id()));
            if (!plan.material().isEmpty()) {
                l.append(Component.literal(" (")).append(Component.translatableWithFallback("artifact.relicforge.material." + plan.material(),
                        RelicItem.pretty(plan.material()))).append(")");
            }
            if (!plan.elements().isEmpty()) {
                l.append(Component.literal(" · ")).append(Component.translatable("screen.relicforge.hearth.rings", plan.elements().size()));
            }
            line = l;
            colour = TEXT;
        } else {
            line = Component.translatable("workshop.relicforge.problem." + plan.problem().id());
            colour = plan.problem() == HearthPlan.Problem.EMPTY ? MUTED : BAD;
        }
        drawWrapped(g, line, 8, 99, TEXT_W, colour, 2);
        Component tip = tip(plan, tier);
        
        Component state = switch (status) {
            case 0 -> Component.translatable("screen.relicforge.hearth.ready").withStyle(ChatFormatting.GREEN);
            case RelicForgeBlockEntity.STATUS_MISSING -> Component.translatable("screen.relicforge.hearth.missing").withStyle(ChatFormatting.RED);
            case RelicForgeBlockEntity.STATUS_TIER -> Component.translatable("screen.relicforge.hearth.needs_tier", Component.translatable(
                    "workshop.relicforge.tier." + WorkshopTier.byIndex(menu.get(RelicForgeBlockEntity.DATA_NEED_TIER)).id())).withStyle(ChatFormatting.RED);
            case RelicForgeBlockEntity.STATUS_OUTPUT -> Component.translatable("message.relicforge.forge.take_output").withStyle(ChatFormatting.YELLOW);
            default -> null;
        };
        // Below the plan: what's stopping it, or else how to take it further.
        if (state != null && status != 0) drawWrapped(g, state, 8, 121, TEXT_W, 0xFFFFFFFF, 2);
        else if (tip != null) drawWrapped(g, tip, 8, 121, TEXT_W, MUTED, 2);
        if (!menu.getSlot(RelicForgeBlockEntity.OUTPUT).hasItem() && plan.ok()) {
            Rarity r = plan.rarity();
            Component c = Component.translatable("rarity.relicforge." + r.id()).withStyle(RelicItem.color(r));
            g.drawString(font, c, 147 - font.width(c) / 2, 48, 0xFFFFFFFF, false);
        }
    }

    /** How to take what's loaded further, or for an artifact, where its rank comes from. */
    private static Component tip(HearthPlan plan, WorkshopTier tier) {
        if (!plan.ok()) {
            return plan.problem() == HearthPlan.Problem.EMPTY ? Component.translatable("screen.relicforge.hearth.tip.empty") : null;
        }
        return switch (plan.kind()) {
            case FUSION -> Component.translatable("screen.relicforge.hearth.tip.fusion");
            case SHARDS -> Component.translatable("screen.relicforge.hearth.tip.shards");
            case MODULE -> Component.translatable("screen.relicforge.hearth.tip.module");
            case SUNDRY -> Component.translatable("screen.relicforge.hearth.tip.sundry." + plan.material().substring("sundry:".length()));
            case ARTIFACT -> {
                // rf325: shards no longer raise an artifact's rank; its material sets it.
                if (plan.rarity() == Rarity.MYTHIC) yield Component.translatable("screen.relicforge.hearth.tip.top");
                yield Component.translatable(plan.rarity().atLeast(Rarity.FABLED) ? "screen.relicforge.hearth.tip.artifact_fabled"
                        : "screen.relicforge.hearth.tip.artifact");
            }
        };
    }

    private void drawWrapped(GuiGraphics g, Component text, int x, int y, int width, int colour, int maxLines) {
        List<FormattedCharSequence> lines = font.split(text, width);
        for (int i = 0; i < Math.min(maxLines, lines.size()); i++) g.drawString(font, lines.get(i), x, y + i * 10, colour, false);
    }
}
