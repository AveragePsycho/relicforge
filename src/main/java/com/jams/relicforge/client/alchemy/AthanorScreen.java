package com.jams.relicforge.client.alchemy;

import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.alchemy.BrewText;
import com.jams.relicforge.alchemy.Lab;
import com.jams.relicforge.block.AthanorBlockEntity;
import com.jams.relicforge.block.LabStation;
import com.jams.relicforge.core.alchemy.Aspects;
import com.jams.relicforge.core.alchemy.Brew;
import com.jams.relicforge.core.alchemy.BrewEffect;
import com.jams.relicforge.core.alchemy.BrewPlan;
import com.jams.relicforge.core.alchemy.Brewing;
import com.jams.relicforge.core.alchemy.Form;
import com.jams.relicforge.core.workshop.WorkshopTier;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.menu.AthanorMenu;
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

import java.util.ArrayList;
import java.util.List;

/**
 * Instrument family. The Athanor (rf113). Reagents and a base in the two rows, glass bottles beside them; the panel names the brew
 * they make and every effect it would carry (as a Fine brew), its toxicity and how many flasks, which lab stations
 * are in reach and the lab's tier; "Begin" hands out the brew vessel on the right.
 */
public class AthanorScreen extends AbstractContainerScreen<AthanorMenu> {
    // The Spatial Core's walnut and brass (rf310; was a purple slate).
    private static final int SLOT_EDGE = ForgeFrame.BRASS_DARK;
    private static final int TEXT = ForgeFrame.INK, MUTED = ForgeFrame.MUTED, GOOD = ForgeKit.GOOD, BAD = ForgeKit.BAD, EMBER = ForgeKit.ACCENT;
    private static final int TEXT_W = 160;

    private Button start;
    private int ticks;

    public AthanorScreen(AthanorMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 176;
        // 240 tall at most, the height every GUI scale guarantees (rf310: was 252 and cut off the hotbar).
        imageHeight = AthanorMenu.INVENTORY_Y + 58 + 22;
        inventoryLabelY = AthanorMenu.INVENTORY_Y - 11;
    }

    @Override
    protected void init() {
        super.init();
        start = addRenderableWidget(new FitButton(leftPos + 116, topPos + 48, 54, 14, Component.translatable("screen.relicforge.athanor.start"), b -> {
            if (minecraft != null && minecraft.gameMode != null) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, AthanorBlockEntity.BUTTON_START);
            }
        }));
    }

    private int status() {
        return menu.get(AthanorBlockEntity.DATA_STATUS);
    }

    private WorkshopTier tier() {
        return WorkshopTier.byIndex(menu.get(AthanorBlockEntity.DATA_TIER));
    }

    private BrewPlan plan() {
        return Lab.plan(menu.inputs(), menu.bottles(), tier());
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        ticks++;
        if (start != null) start.active = status() == 0;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        int hx = leftPos + imageWidth - 16, hy = topPos + 4;
        if (mouseX >= hx && mouseX < hx + 12 && mouseY >= hy && mouseY < hy + 11) {
            List<FormattedCharSequence> lines = new ArrayList<>();
            for (int i = 1; i <= 6; i++) lines.addAll(font.split(Component.translatable("screen.relicforge.athanor.help." + i), 220));
            g.renderTooltip(font, lines, mouseX, mouseY);
        }
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        WorkshopSkin.window(g, x, y, imageWidth, imageHeight, 2);
        for (Slot slot : menu.slots) {
            int sx = x + slot.x, sy = y + slot.y;
            boolean output = slot.index == AthanorBlockEntity.OUTPUT;
            boolean bottles = slot.index == AthanorBlockEntity.BOTTLES;
            int edge = output ? ForgeKit.Workshop.OUTPUT_EDGE : bottles ? ForgeKit.Workshop.BOTTLE_EDGE : SLOT_EDGE;
            int pad = output ? 3 : 1;
            WorkshopSkin.slot(g, sx, sy, pad, edge);
        }
        // A thread of vapour rising off the inputs, in the brew's colour when it can start.
        BrewPlan plan = plan();
        int colour = plan.ok() ? ForgeKit.BLACK | com.jams.relicforge.alchemy.BrewColours.of(Brewing.preview(plan, 0)) : ForgeFrame.PLATE;
        for (int i = 0; i < 18; i++) {
            int vx = x + 10 + (int) ((i * 29 + ticks / 2) % 96);
            int vy = y + 56 - (int) ((i * 7 + ticks / 3) % 4);
            g.fill(vx, vy, vx + 2, vy + 1, colour);
        }
        int ay = y + AthanorMenu.OUTPUT_Y + 8;
        int arrow = status() == 0 ? GOOD : SLOT_EDGE;
        g.fill(x + 136, ay - 1, x + 146, ay + 1, arrow);
        for (int i = 0; i < 3; i++) g.fill(x + 146 - i, ay - 1 - i, x + 147 - i, ay + 1 + i, arrow);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, 8, 6, ForgeFrame.BRASS_LIGHT, true);
        g.drawString(font, Component.literal(" · ").append(Component.translatable("workshop.relicforge.tier." + tier().id())), 8 + font.width(title), 6,
                MUTED, false);
        WorkshopSkin.heading(g, font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, imageWidth - 8);
        int hx = imageWidth - 16;
        WorkshopSkin.help(g, font, hx, 4, mouseX - leftPos >= hx && mouseX - leftPos < hx + 12 && mouseY - topPos >= 4 && mouseY - topPos < 15);

        BrewPlan plan = plan();
        WorkshopTier tier = tier();
        int mask = menu.get(AthanorBlockEntity.DATA_STATIONS);
        int sx = 8, sy = 64;
        List<Component> names = new ArrayList<>();
        List<Boolean> have = new ArrayList<>();
        for (LabStation s : LabStation.values()) {
            if (s == LabStation.ATHANOR) continue;
            names.add(Component.translatable("alchemy.relicforge.short." + s.id()));
            have.add((mask & (1 << (s.ordinal() - 1))) != 0);
        }
        if (plan.resonant()) {
            names.add(Component.translatable("workshop.relicforge.short.resonance_altar"));
            have.add((mask & Lab.ALTAR_BIT) != 0);
        }
        for (int i = 0; i < names.size(); i++) {
            String mark = have.get(i) ? "✔ " : "✘ ";
            int w = font.width(mark) + font.width(names.get(i)) + 6;
            if (sx + w > 8 + TEXT_W) {
                sx = 8;
                sy += 10;
            }
            g.drawString(font, mark, sx, sy, have.get(i) ? GOOD : BAD, false);
            g.drawString(font, names.get(i), sx + font.width(mark), sy, have.get(i) ? TEXT : MUTED, false);
            sx += w;
        }

        int y = sy + 13;
        if (plan.ok() || plan.problem() == BrewPlan.Problem.TIER || plan.problem() == BrewPlan.Problem.NO_BOTTLES) {
            Brew b = Brewing.preview(plan, 0);
            MutableComponent head = BrewText.name(b).copy().append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY))
                    .append(Component.translatable("rarity.relicforge." + b.rarity().id()).withStyle(RelicItem.color(b.rarity())));
            y = wrapped(g, head, 8, y, TEXT_W, ForgeKit.WHITE, 1);
            int shown = 0;
            for (BrewEffect e : b.effects()) {
                if (shown++ >= 3) break;
                int c = e.kind() == Aspects.Kind.AFFLICTION ? ForgeKit.Workshop.AFFLICTION : ForgeKit.Workshop.BLESSING;
                y = wrapped(g, Component.literal("• ").append(BrewText.effect(b, e, Form.DRAUGHT)), 8, y, TEXT_W, c, 1);
            }
            y = wrapped(g, Component.translatable("screen.relicforge.athanor.summary", BrewText.pct(b.toxicity() / 100.0),
                    Math.max(1, plan.flasks()), plan.elements().size()), 8, y + 1, TEXT_W, MUTED, 1);
        } else {
            int c = plan.problem() == BrewPlan.Problem.EMPTY ? MUTED : BAD;
            y = wrapped(g, Component.translatable("alchemy.relicforge.problem." + plan.problem().id()), 8, y, TEXT_W, c, 3);
        }
        int status = status();
        Component state = switch (status) {
            case 0 -> Component.translatable("screen.relicforge.hearth.ready").withStyle(ChatFormatting.GREEN);
            case AthanorBlockEntity.STATUS_MISSING -> Component.translatable("screen.relicforge.athanor.missing").withStyle(ChatFormatting.RED);
            case AthanorBlockEntity.STATUS_TIER -> Component.translatable("screen.relicforge.hearth.needs_tier", Component.translatable(
                    "workshop.relicforge.tier." + WorkshopTier.byIndex(menu.get(AthanorBlockEntity.DATA_NEED_TIER)).id())).withStyle(ChatFormatting.RED);
            case AthanorBlockEntity.STATUS_OUTPUT -> Component.translatable("message.relicforge.forge.take_output").withStyle(ChatFormatting.YELLOW);
            default -> null;
        };
        if (state != null && (status == 0 || status >= AthanorBlockEntity.STATUS_MISSING)) {
            wrapped(g, state, 8, Math.min(y + 1, AthanorMenu.INVENTORY_Y - 22), TEXT_W, ForgeKit.WHITE, 1);
        }
    }

    /** Draws wrapped text, at most {@code maxLines}; returns the y under it. */
    private int wrapped(GuiGraphics g, Component text, int x, int y, int width, int colour, int maxLines) {
        List<FormattedCharSequence> lines = font.split(text, width);
        int n = Math.min(maxLines, lines.size());
        for (int i = 0; i < n; i++) g.drawString(font, lines.get(i), x, y + i * 10, colour, false);
        return y + n * 10;
    }
}
