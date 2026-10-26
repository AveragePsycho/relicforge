package com.jams.relicforge.client;

import com.jams.relicforge.core.stats.Assimilation;
import com.jams.relicforge.core.stats.Attribute;
import com.jams.relicforge.core.stats.StatRules;
import com.jams.relicforge.core.stats.StatSheet;
import com.jams.relicforge.core.stats.Stats;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.network.OpenCorePacket;
import com.jams.relicforge.network.SpendPointPacket;
import com.jams.relicforge.core.ui.CharacterSheetArt;
import com.jams.relicforge.client.guide.GuiCanvas;
import com.jams.relicforge.registry.ModAttributes;
import com.jams.relicforge.stats.StatValues;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.Util;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The character sheet (depth pass, step 2): Variant Assimilation level and XP, the points to spend, the six
 * attributes with a + to spend points (shift spends five), and every derived stat with where it comes from
 * (hover a line). Opened with J, or from the Spatial Core screen. Drawn by {@link CharacterSheetArt} in the
 * forge's walnut and brass, so the offline preview draws the same sheet; this screen feeds it and handles clicks.
 */
public class CharacterScreen extends Screen {
    private static final int W = CharacterSheetArt.W, H = CharacterSheetArt.H;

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

    private void spend(Attribute a) {
        int n = hasShiftDown() ? 5 : 1;
        n = Math.min(n, ClientStats.unspent());
        if (n > 0) ModNetwork.CHANNEL.sendToServer(new SpendPointPacket(a.ordinal(), n));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static boolean in(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    @Override
    public boolean mouseClicked(double rawX, double rawY, int button) {
        double mx = rawX / uiScale, my = rawY / uiScale;
        if (button == 0) {
            for (Attribute a : Attribute.values()) {
                int[] p = CharacterSheetArt.plusAt(left(), top(), a);
                if (in(mx, my, p[0], p[1], CharacterSheetArt.PLUS, CharacterSheetArt.PLUS) && ClientStats.unspent() > 0) {
                    click();
                    spend(a);
                    return true;
                }
            }
            int[] b = CharacterSheetArt.coreButton(GuiCanvas.fills(null), left(), top());
            if (in(mx, my, b[0], b[1], b[2], b[3])) {
                click();
                ModNetwork.CHANNEL.sendToServer(new OpenCorePacket());
                return true;
            }
            int[] cb = CharacterSheetArt.crewButton(GuiCanvas.fills(null), left(), top());
            if (in(mx, my, cb[0], cb[1], cb[2], cb[3])) {
                click();
                if (minecraft != null) minecraft.setScreen(new com.jams.relicforge.client.crew.CrewScreen(this));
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
        if (minecraft == null || minecraft.player == null) return;
        Player player = minecraft.player;
        long xp = ClientStats.xp;
        int level = ClientStats.level();
        boolean max = level >= Assimilation.MAX_LEVEL;
        long into = max ? 0 : xp - Assimilation.totalFor(level), need = max ? 0 : Assimilation.totalFor(level + 1) - Assimilation.totalFor(level);

        Map<Attribute, Double> attrs = StatValues.attributes(player);
        List<CharacterSheetArt.Attr> rows = new ArrayList<>();
        for (Attribute a : Attribute.values()) {
            rows.add(new CharacterSheetArt.Attr(a, Component.translatable("attribute.name.relicforge." + a.id()).getString(), ClientStats.spent(a),
                    attrs.getOrDefault(a, 0.0)));
        }
        List<CharacterSheetArt.Line> lines = new ArrayList<>();
        for (StatSheet.Line l : StatSheet.of(attrs, StatValues.derived(player))) {
            lines.add(new CharacterSheetArt.Line(l, statName(l.stat()).getString(), actual(player, l.stat())));
        }
        com.jams.relicforge.core.leaf.Path path = com.jams.relicforge.core.leaf.Path.byId(ClientStats.path);
        var sheet = new CharacterSheetArt.Sheet(level, into, need, Assimilation.progress(xp), ClientStats.unspent(), rows, lines,
                ClientStats.leaves, path == null ? 0 : path.ink);
        GuiCanvas canvas = new GuiCanvas(g, mouseX, mouseY, uiScale);
        CharacterSheetArt.Hover hover = CharacterSheetArt.draw(canvas, sheet, left(), top(), seed, scroll, hasShiftDown(), Util.getMillis());
        scroll = Math.min(scroll, hover.maxScroll());

        super.render(g, mouseX, mouseY, partialTick);
        if (hover.attr() != null) g.renderComponentTooltip(font, attributeTooltip(hover.attr(), ClientStats.spent(hover.attr()),
                attrs.getOrDefault(hover.attr(), 0.0)), mouseX, mouseY);
        else if (hover.line() != null) g.renderComponentTooltip(font, lineTooltip(hover.line(), actual(player, hover.line().stat())), mouseX, mouseY);
    }

    /** The real value behind a pool or regen line (Mana 56, 2.4 a second), NaN for stats read as a bonus. */
    private static double actual(Player p, String stat) {
        var attr = switch (stat) {
            case Stats.MAX_MANA -> ModAttributes.MAX_MANA.get();
            case Stats.MANA_REGEN -> ModAttributes.MANA_REGEN.get();
            case Stats.MAX_STAMINA -> ModAttributes.MAX_STAMINA.get();
            case Stats.STAMINA_REGEN -> ModAttributes.STAMINA_REGEN.get();
            default -> null;
        };
        AttributeInstance inst = attr == null ? null : p.getAttribute(attr);
        return inst == null ? Double.NaN : inst.getValue();
    }

    public static Component statName(String stat) {
        return Component.translatableWithFallback("stat.relicforge." + stat, stat);
    }

    /** What a point of this attribute buys, and where its total comes from. */
    private static List<Component> attributeTooltip(Attribute a, int spent, double total) {
        List<Component> out = new ArrayList<>();
        out.add(Component.translatable("attribute.name.relicforge." + a.id()).withStyle(ChatFormatting.LIGHT_PURPLE));
        out.add(Component.translatable("screen.relicforge.character.attr_total", CharacterSheetArt.num(total), spent,
                (total - spent >= 0 ? "+" : "") + CharacterSheetArt.num(total - spent)).withStyle(ChatFormatting.GRAY));
        out.add(Component.translatable("screen.relicforge.character.per_point").withStyle(ChatFormatting.GRAY));
        for (StatRules.Feed f : StatRules.FEEDS.get(a)) {
            out.add(Component.literal("  " + CharacterSheetArt.amount(f.stat(), f.perPoint()) + " ").append(statName(f.stat())).withStyle(ChatFormatting.WHITE));
        }
        out.add(Component.translatable("screen.relicforge.character.shift").withStyle(ChatFormatting.DARK_GRAY));
        return out;
    }

    /** Where a stat's value comes from. */
    public static List<Component> lineTooltip(StatSheet.Line l, double actual) {
        List<Component> out = new ArrayList<>();
        out.add(statName(l.stat()).copy().withStyle(ChatFormatting.LIGHT_PURPLE));
        Stats.Def d = Stats.def(l.stat());
        boolean perSecond = l.stat().equals(Stats.MANA_REGEN) || l.stat().equals(Stats.STAMINA_REGEN);
        double base = CharacterSheetArt.base(l.stat());
        if (base != 0) {
            String b = Double.isNaN(actual) ? CharacterSheetArt.amount(l.stat(), base) : CharacterSheetArt.num(base) + (perSecond ? "/s" : "");
            out.add(Component.translatable("screen.relicforge.character.base", b).withStyle(ChatFormatting.GRAY));
        }
        for (Map.Entry<Attribute, Double> e : l.fromAttributes().entrySet()) {
            out.add(Component.translatable("screen.relicforge.character.from", CharacterSheetArt.amount(l.stat(), e.getValue()),
                    Component.translatable("attribute.name.relicforge." + e.getKey().id())).withStyle(ChatFormatting.GRAY));
        }
        if (l.other() != 0) out.add(Component.translatable("screen.relicforge.character.other", CharacterSheetArt.amount(l.stat(), l.other()))
                .withStyle(ChatFormatting.GRAY));
        if (d.cap() > 0 && Math.abs(l.raw() - l.effective()) > 1e-4) {
            out.add(Component.translatable("screen.relicforge.character.capped", CharacterSheetArt.num(l.raw() * 100),
                    CharacterSheetArt.num(d.cap() * 100)).withStyle(ChatFormatting.YELLOW));
        }
        out.add(Component.translatable("stat.relicforge." + l.stat() + ".desc").withStyle(ChatFormatting.DARK_AQUA));
        return out;
    }
}
