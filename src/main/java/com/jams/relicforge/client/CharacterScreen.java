package com.jams.relicforge.client;

import com.jams.relicforge.core.stats.Assimilation;
import com.jams.relicforge.core.stats.Attribute;
import com.jams.relicforge.core.stats.StatRules;
import com.jams.relicforge.core.stats.StatSheet;
import com.jams.relicforge.core.stats.Stats;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.OpenCorePacket;
import com.jams.relicforge.network.SpendPointPacket;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.stats.StatValues;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The character sheet (depth pass, step 2): Variant Assimilation level and XP, the six attributes
 * with a + to spend points (shift spends five), and every derived stat with where it comes from
 * (hover a line). Opened with J, or from the Spatial Core screen. Drawn in the forge's walnut and
 * brass ({@link ForgeFrame}), the look relic panels share.
 */
public class CharacterScreen extends Screen {
    private static final int W = 360, H = 216;
    private static final int ROW = 19, STAT_ROW = 11;
    /** Left column (level, attributes) and right column (stats), from the window's left edge. */
    private static final int LEFT = 10, LEFT_W = 146, RIGHT = 170, RIGHT_W = W - RIGHT - 12;
    private static final int ATTR_TOP = 72, STAT_TOP = 40, PLUS = 14;
    private static final int XP_TOP = 0xFFC9A0FF, XP_BOTTOM = 0xFF7A4CC8;

    private int scroll;
    private final long seed = System.identityHashCode(this);
    /** Below 1 when the window is too small for the sheet: it's drawn shrunk in a larger virtual space. */
    private float uiScale = 1;

    public CharacterScreen() {
        super(Component.translatable("screen.relicforge.character"));
    }

    @Override
    protected void init() {
        uiScale = Math.min(1f, Math.min((width - 8) / (float) W, (height - 8) / (float) H));
        if (uiScale < 1) {
            width = (int) Math.ceil(width / uiScale);
            height = (int) Math.ceil(height / uiScale);
        }
    }

    private int left() { return (width - W) / 2; }

    private int top() { return (height - H) / 2; }

    private int statRows() { return (H - STAT_TOP - 22) / STAT_ROW; }

    private void spend(Attribute a) {
        int n = hasShiftDown() ? 5 : 1;
        n = Math.min(n, ClientStats.unspent());
        if (n > 0) ModNetwork.CHANNEL.sendToServer(new SpendPointPacket(a.ordinal(), n));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** The + beside an attribute, as {x, y}. */
    private int[] plusAt(Attribute a) {
        return new int[] {left() + LEFT + LEFT_W - PLUS - 2, top() + ATTR_TOP + a.ordinal() * ROW + 2};
    }

    /** The Spatial Core button, as {x, y, w, h}. */
    private int[] coreButton() {
        int w = font.width(Component.translatable("screen.relicforge.core.open")) + 16;
        return new int[] {left() + LEFT, top() + H - 22, Math.max(80, w), 14};
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public boolean mouseClicked(double rawX, double rawY, int button) {
        double mx = rawX / uiScale, my = rawY / uiScale;
        if (button == 0) {
            for (Attribute a : Attribute.values()) {
                int[] p = plusAt(a);
                if (in(mx, my, p[0], p[1], PLUS, PLUS) && ClientStats.unspent() > 0) {
                    click();
                    spend(a);
                    return true;
                }
            }
            int[] b = coreButton();
            if (in(mx, my, b[0], b[1], b[2], b[3])) {
                click();
                ModNetwork.CHANNEL.sendToServer(new OpenCorePacket());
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

    @Override
    public void render(GuiGraphics g, int rawX, int rawY, float partialTick) {
        g.pose().pushPose();
        g.pose().scale(uiScale, uiScale, 1);
        draw(g, (int) (rawX / uiScale), (int) (rawY / uiScale), partialTick);
        g.pose().popPose();
    }

    private void draw(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        int x = left(), y = top();
        ForgeFrame.window(g::fill, x, y, W, H, seed);
        if (minecraft == null || minecraft.player == null) return;

        // Title between two rules, and the line between the columns.
        g.drawCenteredString(font, title, x + W / 2, y + 9, ForgeFrame.BRASS_LIGHT);
        int tw = font.width(title) / 2 + 8;
        ForgeFrame.rule(g::fill, x + 10, x + W / 2 - tw, y + 13);
        ForgeFrame.rule(g::fill, x + W / 2 + tw, x + W - 10, y + 13);
        g.fill(x + RIGHT - 8, y + 26, x + RIGHT - 7, y + H - 10, ForgeFrame.BRASS_DARK);
        g.fill(x + RIGHT - 7, y + 26, x + RIGHT - 6, y + H - 10, 0x14FFFFFF);

        // Level and XP.
        int lx = x + LEFT;
        long xp = ClientStats.xp;
        int level = ClientStats.level();
        g.drawString(font, Component.translatable("screen.relicforge.character.level", level), lx, y + 26, 0xFFC9A0FF, true);
        ForgeFrame.bar(g::fill, lx + 1, y + 38, LEFT_W - 2, 5, Assimilation.progress(xp), XP_TOP, XP_BOTTOM);
        String xpText = level >= Assimilation.MAX_LEVEL ? Component.translatable("screen.relicforge.character.max").getString()
                : (xp - Assimilation.totalFor(level)) + " / " + (Assimilation.totalFor(level + 1) - Assimilation.totalFor(level));
        g.drawString(font, xpText, lx + LEFT_W - font.width(xpText), y + 47, ForgeFrame.MUTED, false);
        int unspent = ClientStats.unspent();
        g.drawString(font, Component.translatable("screen.relicforge.character.points", unspent), lx, y + 47,
                unspent > 0 ? ForgeFrame.VALUE : ForgeFrame.MUTED, false);

        // Attributes: a plate each, the total right-aligned before its +.
        heading(g, Component.translatable("screen.relicforge.character.attributes"), lx, y + ATTR_TOP - 12, LEFT_W);
        Map<Attribute, Double> attrs = StatValues.attributes(minecraft.player);
        Attribute hoveredAttr = null;
        for (Attribute a : Attribute.values()) {
            int row = y + ATTR_TOP + a.ordinal() * ROW;
            boolean over = in(mouseX, mouseY, lx, row, LEFT_W, ROW - 1);
            if (over) hoveredAttr = a;
            g.fill(lx, row, lx + LEFT_W, row + ROW - 1, over ? ForgeFrame.PLATE_HOVER : ForgeFrame.PLATE);
            g.fill(lx, row, lx + LEFT_W, row + 1, 0x18FFFFFF);
            g.fill(lx, row + ROW - 2, lx + LEFT_W, row + ROW - 1, 0x40000000);
            g.drawString(font, Component.translatable("attribute.name.relicforge." + a.id()), lx + 5, row + 5, ForgeFrame.INK, true);

            double total = attrs.getOrDefault(a, 0.0);
            int spent = ClientStats.spent(a);
            int[] p = plusAt(a);
            int vx = p[0] - 4;
            if (Math.abs(total - spent) > 1e-6) { // points spent, plus what gear and effects add
                String extra = (total - spent > 0 ? "+" : "") + fmt(total - spent);
                vx -= font.width(extra);
                g.drawString(font, extra, vx, row + 5, ForgeFrame.GOOD, false);
                vx -= 3;
            }
            String value = String.valueOf(spent);
            if (Math.abs(total - spent) <= 1e-6) value = fmt(total);
            g.drawString(font, value, vx - font.width(value), row + 5, ForgeFrame.VALUE, true);
            plus(g, p[0], p[1], unspent > 0, in(mouseX, mouseY, p[0], p[1], PLUS, PLUS));
        }

        // Derived stats: a scrolling list, values right-aligned, long names trimmed.
        int sx = x + RIGHT, sw = RIGHT_W - 6, sy = y + STAT_TOP, rows = statRows();
        heading(g, Component.translatable("screen.relicforge.character.stats_title"), sx, y + 26, RIGHT_W);
        List<StatSheet.Line> lines = StatSheet.of(attrs, StatValues.derived(minecraft.player));
        scroll = Math.min(scroll, Math.max(0, lines.size() - rows));
        StatSheet.Line hoveredLine = null;
        for (int i = 0; i < rows && i + scroll < lines.size(); i++) {
            StatSheet.Line l = lines.get(i + scroll);
            int ly = sy + i * STAT_ROW;
            boolean over = in(mouseX, mouseY, sx - 2, ly - 1, sw + 4, STAT_ROW);
            if (over) hoveredLine = l;
            if (over) g.fill(sx - 2, ly - 1, sx + sw + 2, ly + STAT_ROW - 1, ForgeFrame.PLATE_HOVER);
            else if ((i + scroll) % 2 == 0) g.fill(sx - 2, ly - 1, sx + sw + 2, ly + STAT_ROW - 1, 0x10FFFFFF);
            String value = formatValue(l).getString();
            int vw = font.width(value);
            String name = statName(l.stat()).getString();
            int room = sw - vw - 6;
            if (font.width(name) > room) name = font.plainSubstrByWidth(name, room - font.width("…")) + "…";
            g.drawString(font, name, sx, ly + 1, over ? ForgeFrame.INK : 0xFFD0C6B0, false);
            g.drawString(font, value, sx + sw - vw, ly + 1, ForgeFrame.GOOD, false);
        }
        if (lines.isEmpty()) {
            int ny = sy;
            for (var line : font.split(Component.translatable("screen.relicforge.character.no_stats"), sw)) {
                g.drawString(font, line, sx, ny, ForgeFrame.MUTED, false);
                ny += 10;
            }
        } else {
            g.drawString(font, font.plainSubstrByWidth(Component.translatable("screen.relicforge.character.stats").getString(), RIGHT_W),
                    sx, y + H - 19, 0xFF6A6050, false);
        }
        if (lines.size() > rows) { // the scrollbar
            int bx = x + W - 9, view = rows * STAT_ROW, h = Math.max(10, view * rows / lines.size());
            int by = sy - 1 + (view - h) * scroll / Math.max(1, lines.size() - rows);
            g.fill(bx, sy - 1, bx + 2, sy - 1 + view, 0x40000000);
            g.fill(bx, by, bx + 2, by + h, ForgeFrame.BRASS);
        }

        // The way back to the Spatial Core.
        int[] b = coreButton();
        boolean overCore = in(mouseX, mouseY, b[0], b[1], b[2], b[3]);
        g.fill(b[0], b[1], b[0] + b[2], b[1] + b[3], overCore ? ForgeFrame.PLATE_HOVER : ForgeFrame.PLATE);
        g.renderOutline(b[0], b[1], b[2], b[3], overCore ? ForgeFrame.BRASS : ForgeFrame.BRASS_DARK);
        g.drawCenteredString(font, Component.translatable("screen.relicforge.core.open"), b[0] + b[2] / 2, b[1] + 3,
                overCore ? ForgeFrame.BRASS_LIGHT : ForgeFrame.INK);

        super.render(g, mouseX, mouseY, partialTick);
        if (hoveredAttr != null) g.renderComponentTooltip(font, attributeTooltip(hoveredAttr), mouseX, mouseY);
        else if (hoveredLine != null) g.renderComponentTooltip(font, lineTooltip(hoveredLine), mouseX, mouseY);
    }

    /** A brass heading with a rule running to the column's edge. */
    private void heading(GuiGraphics g, Component text, int x, int y, int w) {
        g.drawString(font, text, x, y, ForgeFrame.BRASS_LIGHT, true);
        ForgeFrame.rule(g::fill, x + font.width(text) + 4, x + w, y + 4);
    }

    /** The + plate: lit while there are points to spend. */
    private void plus(GuiGraphics g, int x, int y, boolean enabled, boolean over) {
        g.fill(x, y, x + PLUS, y + PLUS, ForgeFrame.EDGE);
        g.fill(x + 1, y + 1, x + PLUS - 1, y + PLUS - 1, !enabled ? 0xFF241A12 : over ? 0xFF5A4630 : 0xFF3A2C1F);
        int c = !enabled ? 0xFF4A4038 : over ? 0xFFFFE6A0 : ForgeFrame.BRASS_LIGHT;
        int m = PLUS / 2;
        g.fill(x + 3, y + m - 1, x + PLUS - 3, y + m + 1, c);
        g.fill(x + m - 1, y + 3, x + m + 1, y + PLUS - 3, c);
        if (enabled) g.fill(x + 1, y + 1, x + PLUS - 1, y + 2, 0x30FFFFFF);
    }

    private static Component statName(String stat) {
        return Component.translatableWithFallback("stat.relicforge." + stat, stat);
    }

    /** What a point of this attribute buys. */
    private static List<Component> attributeTooltip(Attribute a) {
        List<Component> out = new ArrayList<>();
        out.add(Component.translatable("attribute.name.relicforge." + a.id()).withStyle(ChatFormatting.LIGHT_PURPLE));
        out.add(Component.translatable("screen.relicforge.character.per_point").withStyle(ChatFormatting.GRAY));
        for (StatRules.Feed f : StatRules.FEEDS.get(a)) {
            out.add(Component.literal("  " + amount(f.stat(), f.perPoint()) + " ").append(statName(f.stat())).withStyle(ChatFormatting.WHITE));
        }
        out.add(Component.translatable("screen.relicforge.character.shift").withStyle(ChatFormatting.DARK_GRAY));
        return out;
    }

    /** Where a stat's value comes from. */
    private static List<Component> lineTooltip(StatSheet.Line l) {
        List<Component> out = new ArrayList<>();
        out.add(statName(l.stat()).copy().withStyle(ChatFormatting.LIGHT_PURPLE));
        Stats.Def d = Stats.def(l.stat());
        if (d.base() != 0) out.add(Component.translatable("screen.relicforge.character.base", amount(l.stat(), d.base())).withStyle(ChatFormatting.GRAY));
        for (Map.Entry<Attribute, Double> e : l.fromAttributes().entrySet()) {
            out.add(Component.translatable("screen.relicforge.character.from", amount(l.stat(), e.getValue()),
                    Component.translatable("attribute.name.relicforge." + e.getKey().id())).withStyle(ChatFormatting.GRAY));
        }
        if (l.other() != 0) out.add(Component.translatable("screen.relicforge.character.other", amount(l.stat(), l.other())).withStyle(ChatFormatting.GRAY));
        if (d.cap() > 0 && Math.abs(l.raw() - l.effective()) > 1e-4) {
            out.add(Component.translatable("screen.relicforge.character.capped", pct(l.raw()), pct(d.cap())).withStyle(ChatFormatting.YELLOW));
        }
        out.add(Component.translatable("stat.relicforge." + l.stat() + ".desc").withStyle(ChatFormatting.DARK_AQUA));
        return out;
    }

    private static MutableComponent formatValue(StatSheet.Line l) {
        return Component.literal(amount(l.stat(), l.effective()));
    }

    /** A stat amount as it reads: shares and multipliers as percentages, flat stats as numbers. */
    static String amount(String stat, double v) {
        Stats.Def d = Stats.def(stat);
        String sign = v >= 0 ? "+" : "";
        return d.kind() == Stats.Kind.FLAT ? sign + fmt(v) : sign + pct(v) + "%";
    }

    private static String pct(double v) {
        return fmt(v * 100);
    }

    private static String fmt(double v) {
        return Math.abs(v - Math.rint(v)) < 1e-6 ? String.valueOf((long) Math.rint(v)) : String.format(Locale.ROOT, "%.1f", v);
    }
}
