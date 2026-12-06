package com.jams.relicforge.client.crew;

import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.client.CharacterScreen;
import com.jams.relicforge.client.guide.GuiCanvas;
import com.jams.relicforge.core.stats.Assimilation;
import com.jams.relicforge.core.stats.Attribute;
import com.jams.relicforge.core.stats.StatSheet;
import com.jams.relicforge.core.stats.Stats;
import com.jams.relicforge.core.ui.CharacterSheetArt;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.network.InspectPacket;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Inspecting a Crew-mate (Crews, G5A): their character sheet, their Spatial Core and what they wear, read only, from
 * the snapshot the server sent when asked ({@link InspectPacket}). Hover anything for the tooltip it has in their hands.
 * Three tabs over the window; the sheet's own button goes to their core.
 */
public final class InspectScreen extends Screen {
    private static final int W = CharacterSheetArt.W, H = CharacterSheetArt.H, TAB_W = 70, TAB_H = 14, SLOT = 22;

    private enum Tab { SHEET, CORE, GEAR }

    private final InspectPacket data;
    private final Screen back;
    private final long seed = System.identityHashCode(this);
    private Tab tab = Tab.SHEET;
    private int scroll;
    private float uiScale = 1;

    private InspectScreen(InspectPacket data, Screen back) {
        super(Component.literal(data.name()));
        this.data = data;
        this.back = back;
    }

    /** From the packet: opened over the Crew page it came from (or over nothing). */
    public static void open(InspectPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        Screen back = mc.screen instanceof InspectScreen i ? i.back : mc.screen;
        mc.setScreen(new InspectScreen(msg, back));
    }

    @Override
    protected void init() {
        uiScale = Math.min(1f, Math.min((width - 8) / (float) W, (height - 8 - TAB_H) / (float) H));
        if (uiScale < 1) {
            width = (int) Math.ceil(width / uiScale);
            height = (int) Math.ceil(height / uiScale);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(back);
    }

    private int left() {
        return (width - W) / 2;
    }

    private int top() {
        return (height - H + TAB_H) / 2;
    }

    // --- drawing ---------------------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int rawX, int rawY, float pt) {
        g.pose().pushPose();
        g.pose().scale(uiScale, uiScale, 1);
        int mx = (int) (rawX / uiScale), my = (int) (rawY / uiScale);
        renderBackground(g);
        GuiCanvas c = new GuiCanvas(g, mx, my, uiScale);
        tabs(c, g, mx, my);
        List<Component> tip = null;
        ItemStack tipStack = ItemStack.EMPTY;
        switch (tab) {
            case SHEET -> tip = sheet(g, c, mx, my);
            case CORE -> tipStack = core(g, c, mx, my);
            case GEAR -> tipStack = gear(g, c, mx, my);
        }
        if (!tipStack.isEmpty()) g.renderTooltip(font, tipStack, mx, my);
        else if (tip != null) g.renderComponentTooltip(font, tip, mx, my);
        g.pose().popPose();
    }

    private void tabs(GuiCanvas c, GuiGraphics g, int mx, int my) {
        int x = left() + 10, y = top() - TAB_H + 1;
        for (Tab t : Tab.values()) {
            boolean on = t == tab, over = mx >= x && mx < x + TAB_W && my >= y && my < y + TAB_H;
            c.fill(x, y, x + TAB_W, y + TAB_H, on ? ForgeFrame.WOOD_TOP : over ? ForgeFrame.PLATE_HOVER : ForgeFrame.PLATE);
            ForgeFrame.outline(c::fill, x, y, TAB_W, TAB_H + (on ? 1 : 0), on ? ForgeFrame.BRASS : ForgeFrame.BRASS_DARK);
            Component label = Component.translatable("screen.relicforge.crew.inspect.tab." + t.name().toLowerCase(java.util.Locale.ROOT));
            g.drawString(font, label, x + TAB_W / 2 - font.width(label) / 2, y + 3, on ? ForgeFrame.BRASS_LIGHT : ForgeFrame.INK, false);
            x += TAB_W + 3;
        }
    }

    /** Their sheet, as theirs draws it (no + plates); the tooltip of what's hovered, or null. */
    private List<Component> sheet(GuiGraphics g, GuiCanvas c, int mx, int my) {
        long xp = data.xp();
        int level = Assimilation.levelFor(xp);
        boolean max = level >= Assimilation.MAX_LEVEL;
        long into = max ? 0 : xp - Assimilation.totalFor(level), need = max ? 0 : Assimilation.totalFor(level + 1) - Assimilation.totalFor(level);
        Map<Attribute, Double> attrs = data.attributes();
        List<CharacterSheetArt.Attr> rows = new ArrayList<>();
        for (Attribute a : Attribute.values()) {
            rows.add(new CharacterSheetArt.Attr(a, Component.translatable("attribute.name.relicforge." + a.id()).getString(), data.spent()[a.ordinal()],
                    attrs.getOrDefault(a, 0.0)));
        }
        List<CharacterSheetArt.Line> lines = new ArrayList<>();
        for (StatSheet.Line l : StatSheet.of(attrs, data.derivedFull())) {
            lines.add(new CharacterSheetArt.Line(l, CharacterScreen.statName(l.stat()).getString(), actual(l.stat())));
        }
        var sheet = new CharacterSheetArt.Sheet(level, into, need, Assimilation.progress(xp), 0, rows, lines);
        CharacterSheetArt.Hover hover = CharacterSheetArt.draw(c, sheet, left(), top(), seed, scroll, false, Util.getMillis(),
                new CharacterSheetArt.Other(data.name()));
        scroll = Math.min(scroll, hover.maxScroll());
        if (hover.line() != null) return CharacterScreen.lineTooltip(hover.line(), actual(hover.line().stat()));
        if (hover.attr() != null) {
            Attribute a = hover.attr();
            List<Component> out = new ArrayList<>();
            out.add(Component.translatable("attribute.name.relicforge." + a.id()).withStyle(ChatFormatting.LIGHT_PURPLE));
            double total = attrs.getOrDefault(a, 0.0);
            int spent = data.spent()[a.ordinal()];
            out.add(Component.translatable("screen.relicforge.character.attr_total", CharacterSheetArt.num(total), spent,
                    (total - spent >= 0 ? "+" : "") + CharacterSheetArt.num(total - spent)).withStyle(ChatFormatting.GRAY));
            return out;
        }
        return null;
    }

    private double actual(String stat) {
        return switch (stat) {
            case Stats.MAX_MANA -> data.pools()[0];
            case Stats.MANA_REGEN -> data.pools()[1];
            case Stats.MAX_STAMINA -> data.pools()[2];
            case Stats.STAMINA_REGEN -> data.pools()[3];
            default -> Double.NaN;
        };
    }

    /** Their Spatial Core: the relic slots in two rows, the trinkets under them. Returns the hovered stack. */
    private ItemStack core(GuiGraphics g, GuiCanvas c, int mx, int my) {
        int x = left(), y = top();
        frame(g, c, Component.translatable("screen.relicforge.crew.inspect.core_title", data.name()));
        ItemStack over = ItemStack.EMPTY;
        int per = SpatialCore.SLOTS / 2, gx = x + W / 2 - (per * (SLOT + 6) - 6) / 2;
        heading(g, c, "screen.relicforge.crew.inspect.relics", x + 14, y + 30);
        for (int i = 0; i < SpatialCore.SLOTS && i < data.core().size(); i++) {
            int sx = gx + (i % per) * (SLOT + 6), sy = y + 46 + (i / per) * (SLOT + 6);
            ItemStack s = data.core().get(i);
            if (slot(g, c, s, sx, sy, mx, my)) over = s;
        }
        heading(g, c, "screen.relicforge.crew.inspect.trinkets", x + 14, y + 112);
        int tx = x + W / 2 - (SpatialCore.TRINKETS * (SLOT + 6) - 6) / 2;
        for (int i = 0; i < SpatialCore.TRINKETS && SpatialCore.SLOTS + i < data.core().size(); i++) {
            ItemStack s = data.core().get(SpatialCore.SLOTS + i);
            if (slot(g, c, s, tx + i * (SLOT + 6), y + 128, mx, my)) over = s;
        }
        if (data.core().stream().allMatch(ItemStack::isEmpty)) {
            Component none = Component.translatable("screen.relicforge.crew.inspect.empty_core");
            g.drawString(font, none, x + W / 2 - font.width(none) / 2, y + 170, ForgeFrame.MUTED, false);
        }
        return over;
    }

    /** What they wear and hold, and the titles they wear. Returns the hovered stack. */
    private ItemStack gear(GuiGraphics g, GuiCanvas c, int mx, int my) {
        int x = left(), y = top();
        frame(g, c, Component.translatable("screen.relicforge.crew.inspect.gear_title", data.name()));
        ItemStack over = ItemStack.EMPTY;
        heading(g, c, "screen.relicforge.crew.inspect.worn", x + 14, y + 30);
        List<ItemStack> gear = data.gear();
        for (int i = 0; i < Math.min(6, gear.size()); i++) {
            int sx = x + 20 + i * (SLOT + 6) + (i >= 4 ? 12 : 0);
            if (slot(g, c, gear.get(i), sx, y + 46, mx, my)) over = gear.get(i);
        }
        if (gear.size() > 6) {
            heading(g, c, "screen.relicforge.crew.inspect.curios", x + 14, y + 80);
            for (int i = 6; i < gear.size(); i++) {
                int k = i - 6, sx = x + 20 + (k % 11) * (SLOT + 6), sy = y + 96 + (k / 11) * (SLOT + 6);
                if (slot(g, c, gear.get(i), sx, sy, mx, my)) over = gear.get(i);
            }
        }
        int ty = y + 150;
        heading(g, c, "screen.relicforge.crew.inspect.titles", x + 14, ty);
        if (data.titles().isEmpty()) {
            g.drawString(font, Component.translatable("screen.relicforge.crew.inspect.no_titles"), x + 20, ty + 16, ForgeFrame.MUTED, false);
        }
        for (int i = 0; i < data.titles().size(); i++) {
            int colour = ForgeKit.BLACK | (i < data.titleColours().length ? data.titleColours()[i] : 0xE8C77A);
            g.drawString(font, Component.literal(data.titles().get(i)).withStyle(ChatFormatting.ITALIC), x + 20 + (i % 2) * 160, ty + 16 + (i / 2) * 11,
                    colour, false);
        }
        return over;
    }

    private void frame(GuiGraphics g, GuiCanvas c, Component title) {
        int x = left(), y = top();
        ForgeFrame.window(c::fill, x, y, W, H, seed);
        int tw = font.width(title);
        g.drawString(font, title, x + W / 2 - tw / 2, y + 9, ForgeFrame.BRASS_LIGHT, true);
        ForgeFrame.rule(c::fill, x + 10, x + W / 2 - tw / 2 - 8, y + 13);
        ForgeFrame.rule(c::fill, x + W / 2 + tw / 2 + 8, x + W - 10, y + 13);
    }

    private void heading(GuiGraphics g, GuiCanvas c, String key, int x, int y) {
        Component t = Component.translatable(key);
        g.drawString(font, t, x, y, ForgeFrame.BRASS, false);
        ForgeFrame.rule(c::fill, x + font.width(t) + 4, left() + W - 14, y + 3);
    }

    /** A slot frame with its stack; true if the mouse is over it. */
    private boolean slot(GuiGraphics g, GuiCanvas c, ItemStack s, int x, int y, int mx, int my) {
        boolean over = mx >= x && mx < x + SLOT && my >= y && my < y + SLOT;
        c.fill(x - 1, y - 1, x + SLOT + 1, y + SLOT + 1, over ? ForgeFrame.BRASS : ForgeFrame.BRASS_DARK);
        c.fill(x, y, x + SLOT, y + SLOT, ForgeFrame.FIELD);
        if (!s.isEmpty()) {
            g.renderItem(s, x + 3, y + 3);
            g.renderItemDecorations(font, s, x + 3, y + 3);
        }
        return over && !s.isEmpty();
    }

    // --- input ------------------------------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double rawX, double rawY, int button) {
        double mx = rawX / uiScale, my = rawY / uiScale;
        if (button != 0) return super.mouseClicked(rawX, rawY, button);
        int x = left() + 10, y = top() - TAB_H + 1;
        for (Tab t : Tab.values()) {
            if (mx >= x && mx < x + TAB_W && my >= y && my < y + TAB_H) {
                click();
                tab = t;
                return true;
            }
            x += TAB_W + 3;
        }
        if (tab == Tab.SHEET) {
            int[] b = CharacterSheetArt.coreButton(GuiCanvas.fills(null), left(), top());
            if (mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3]) {
                click();
                tab = Tab.CORE;
                return true;
            }
        }
        return super.mouseClicked(rawX, rawY, button);
    }

    private void click() {
        if (minecraft != null) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        scroll = Math.max(0, scroll - (int) Math.signum(delta) * 2);
        return true;
    }
}
