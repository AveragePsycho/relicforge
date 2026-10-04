package com.jams.relicforge.client;

import com.jams.relicforge.core.stats.Assimilation;
import com.jams.relicforge.core.stats.Attribute;
import com.jams.relicforge.core.stats.StatRules;
import com.jams.relicforge.core.stats.StatSheet;
import com.jams.relicforge.core.stats.Stats;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.OpenCorePacket;
import com.jams.relicforge.network.SpendPointPacket;
import com.jams.relicforge.stats.StatValues;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The character sheet (depth pass, step 2): Variant Assimilation level and XP, the six attributes
 * with a + to spend points (shift spends five), and every derived stat with where it comes from
 * (hover a line). Opened with J, or from the Spatial Core screen.
 */
public class CharacterScreen extends Screen {
    private static final int W = 360, H = 216;
    private static final int ROW = 22, STAT_ROW = 11;

    private final Map<Attribute, Button> plus = new EnumMap<>(Attribute.class);
    private int scroll;

    public CharacterScreen() {
        super(Component.translatable("screen.relicforge.character"));
    }

    private int left() { return (width - W) / 2; }

    private int top() { return (height - H) / 2; }

    @Override
    protected void init() {
        int x = left(), y = top();
        for (Attribute a : Attribute.values()) {
            int row = y + 50 + a.ordinal() * ROW;
            plus.put(a, addRenderableWidget(Button.builder(Component.literal("+"), b -> spend(a))
                    .bounds(x + 136, row, 16, 16).build()));
        }
        addRenderableWidget(Button.builder(Component.translatable("screen.relicforge.core.open"),
                b -> ModNetwork.CHANNEL.sendToServer(new OpenCorePacket())).bounds(x + 8, y + H - 24, 90, 16).build());
    }

    private void spend(Attribute a) {
        int n = hasShiftDown() ? 5 : 1;
        n = Math.min(n, ClientStats.unspent());
        if (n > 0) ModNetwork.CHANNEL.sendToServer(new SpendPointPacket(a.ordinal(), n));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        for (Button b : plus.values()) b.active = ClientStats.unspent() > 0;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        scroll = Math.max(0, scroll - (int) Math.signum(delta) * 2);
        return true;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        int x = left(), y = top();
        g.fill(x, y, x + W, y + H, 0xE0101018);
        g.renderOutline(x, y, W, H, 0xFF6A4FA0);
        if (minecraft == null || minecraft.player == null) return;

        // Level and XP.
        long xp = ClientStats.xp;
        int level = ClientStats.level();
        g.drawString(font, Component.translatable("screen.relicforge.character.level", level).withStyle(ChatFormatting.LIGHT_PURPLE),
                x + 8, y + 8, 0xFFFFFFFF, true);
        int barW = W - 16;
        double p = Assimilation.progress(xp);
        g.fill(x + 8, y + 20, x + 8 + barW, y + 26, 0xFF2A2236);
        g.fill(x + 8, y + 20, x + 8 + (int) (barW * p), y + 26, 0xFFB07CFF);
        String xpText = level >= Assimilation.MAX_LEVEL ? Component.translatable("screen.relicforge.character.max").getString()
                : (xp - Assimilation.totalFor(level)) + " / " + (Assimilation.totalFor(level + 1) - Assimilation.totalFor(level));
        g.drawCenteredString(font, xpText, x + 8 + barW / 2, y + 28, 0xFFBBAADD);
        int unspent = ClientStats.unspent();
        g.drawString(font, Component.translatable("screen.relicforge.character.points", unspent)
                .withStyle(unspent > 0 ? ChatFormatting.GOLD : ChatFormatting.GRAY), x + 8, y + 38, 0xFFFFFFFF, true);

        // Attributes.
        Map<Attribute, Double> attrs = StatValues.attributes(minecraft.player);
        Attribute hoveredAttr = null;
        for (Attribute a : Attribute.values()) {
            int row = y + 50 + a.ordinal() * ROW;
            double total = attrs.getOrDefault(a, 0.0);
            int spent = ClientStats.spent(a);
            g.drawString(font, Component.translatable("attribute.name.relicforge." + a.id()), x + 10, row + 4, 0xFFE8E0F8, true);
            String value = fmt(total);
            if (Math.abs(total - spent) > 1e-6) value += " (" + spent + (total - spent > 0 ? "+" : "") + fmt(total - spent) + ")";
            g.drawString(font, value, x + 84, row + 4, 0xFFFFD27A, true);
            if (mouseX >= x + 8 && mouseX < x + 134 && mouseY >= row && mouseY < row + ROW) hoveredAttr = a;
        }

        // Derived stats, scrolling.
        int sx = x + 164, sy = y + 46, rows = (H - 56) / STAT_ROW;
        g.drawString(font, Component.translatable("screen.relicforge.character.stats").withStyle(ChatFormatting.GRAY), sx, y + 36, 0xFFFFFFFF, false);
        List<StatSheet.Line> lines = StatSheet.of(attrs, StatValues.derived(minecraft.player));
        scroll = Math.min(scroll, Math.max(0, lines.size() - rows));
        StatSheet.Line hoveredLine = null;
        for (int i = 0; i < rows && i + scroll < lines.size(); i++) {
            StatSheet.Line l = lines.get(i + scroll);
            int ly = sy + i * STAT_ROW;
            g.drawString(font, statName(l.stat()), sx, ly, 0xFFD8D0E8, false);
            g.drawString(font, formatValue(l), sx + 128, ly, 0xFF9FE6A0, false);
            if (mouseX >= sx && mouseX < x + W - 6 && mouseY >= ly && mouseY < ly + STAT_ROW) hoveredLine = l;
        }
        if (lines.isEmpty()) g.drawString(font, Component.translatable("screen.relicforge.character.no_stats"), sx, sy, 0xFF888888, false);

        super.render(g, mouseX, mouseY, partialTick);
        if (hoveredAttr != null) g.renderComponentTooltip(font, attributeTooltip(hoveredAttr), mouseX, mouseY);
        else if (hoveredLine != null) g.renderComponentTooltip(font, lineTooltip(hoveredLine), mouseX, mouseY);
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
