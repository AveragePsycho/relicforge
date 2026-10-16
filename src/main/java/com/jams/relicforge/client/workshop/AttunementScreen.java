package com.jams.relicforge.client.workshop;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.core.emblem.AttunementGame;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.item.EmblemItem;
import com.jams.relicforge.item.EmblemNbt;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.network.AttunementOpenPacket;
import com.jams.relicforge.network.AttunementResultPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * The Concord's Attunement (Emblems step 3; the rules are {@link AttunementGame}). The blank sits in the middle, its
 * notch at the top; each relic rides its own ring round it. Click or press Space as a relic passes the top: three
 * clean strikes bind it, and a bound ring must be struck again now and then as it passes, or it slips. The emblem is
 * made the moment every ring is bound at once. The server replays the strikes and grades the bind itself.
 */
public class AttunementScreen extends MinigameScreen {
    private final AttunementOpenPacket open;
    private final AttunementGame game;
    private final List<Integer> strikes = new ArrayList<>();
    private final int[] flash;
    private final int metal;
    private int missFlash;

    public AttunementScreen(AttunementOpenPacket open) {
        super(Component.translatable(open.practice() ? "screen.relicforge.attunement.practice" : "screen.relicforge.attunement.title",
                open.purpose().isEmpty() ? Component.translatable("screen.relicforge.attunement.unaligned") : EmblemItem.purposeName(open.purpose())), 1);
        this.open = open;
        // The window this client plays at: the Concord's tier widening times the accessibility setting (this.window).
        this.game = new AttunementGame(open.rings(), RelicContent.synergies(), open.widen() * window, open.seed());
        this.flash = new int[game.rings()];
        this.metal = 0xFF000000 | EmblemNbt.metalColour(open.metal());
        panelW = 320;
        panelH = 262;
    }

    public static void open(AttunementOpenPacket p) {
        Minecraft.getInstance().setScreen(new AttunementScreen(p));
    }

    @Override
    protected BlockPos stationPos() {
        return open.pos();
    }

    @Override
    protected boolean holding(ItemStack inHand) {
        return true;
    }

    @Override
    protected InteractionHand hand() {
        return InteractionHand.MAIN_HAND;
    }

    @Override
    protected boolean practice() {
        return open.practice();
    }

    @Override
    protected Component hint() {
        return Component.translatable("screen.relicforge.attunement.hint");
    }

    @Override
    protected List<Component> aids() {
        List<Component> out = new ArrayList<>();
        if (open.widen() > 1.01) out.add(Component.translatable("screen.relicforge.attunement.aid_tier", Math.round((open.widen() - 1) * 100) + "%"));
        int sing = 0, clash = 0;
        for (int i = 0; i < game.rings(); i++) {
            for (int j = i + 1; j < game.rings(); j++) {
                if (game.link(i, j) > 0) sing++;
                if (game.link(i, j) < 0) clash++;
            }
        }
        if (sing > 0) out.add(Component.translatable("screen.relicforge.attunement.aid_sing", sing));
        if (clash > 0) out.add(Component.translatable("screen.relicforge.attunement.aid_clash", clash));
        return out;
    }

    @Override
    protected void sendSkip() {
        ModNetwork.CHANNEL.sendToServer(new AttunementResultPacket(open.pos(), true, false, window, List.of()));
    }

    @Override
    public void onClose() {
        // Closing before the end is walking away from the bind: it fails (practice sends nothing).
        if (!finished() && !practice()) {
            markSent(true, Component.empty());
            ModNetwork.CHANNEL.sendToServer(new AttunementResultPacket(open.pos(), false, true, window, List.of()));
        }
        super.onClose();
    }

    @Override
    protected void tickGame() {
        if (finished()) return;
        for (int i = 0; i < flash.length; i++) if (flash[i] > 0) flash[i]--;
        if (missFlash > 0) missFlash--;
        int boundBefore = game.boundCount();
        game.tick();
        if (game.boundCount() < boundBefore) sound(SoundEvents.AMETHYST_BLOCK_BREAK, 0.7f, 0.8f);
        if (game.done()) finish();
    }

    private void strike() {
        if (finished() || game.done()) return;
        strikes.add(game.ticks());
        List<Integer> landed = game.strike();
        if (landed.isEmpty()) {
            missFlash = 8;
            hit(0.3f);
            sound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.6f, 0.8f);
        } else {
            for (int i : landed) {
                flash[i] = 8;
                sound(SoundEvents.NOTE_BLOCK_BELL.value(), 0.8f + 0.15f * i, 0.7f);
                if (game.bound(i) && game.phase(i) >= 0.999 && game.steps(i) == AttunementGame.STEPS) {
                    sound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.0f + 0.1f * i, 1f);
                }
            }
        }
        if (game.done()) finish();
    }

    private void finish() {
        if (finished()) return;
        if (!practice()) ModNetwork.CHANNEL.sendToServer(new AttunementResultPacket(open.pos(), false, false, window, List.copyOf(strikes)));
        boolean ok = game.sealed();
        sound(ok ? SoundEvents.ENCHANTMENT_TABLE_USE : SoundEvents.BEACON_DEACTIVATE, ok ? 1f : 0.7f, 1f);
        markSent(!ok, Component.translatable(ok ? "screen.relicforge.attunement.bound" : "screen.relicforge.attunement.failed"), game.report(), "attunement");
    }

    @Override
    protected boolean clicked(double x, double y, int button) {
        if (super.clicked(x, y, button)) return true;
        if (button == 0) {
            strike();
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (!finished() && key == GLFW.GLFW_KEY_SPACE) {
            strike();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    // --- drawing ------------------------------------------------------------------------------

    private int cx() {
        return px + 200;
    }

    private int cy() {
        return py + 128;
    }

    private static double radius(int ring) {
        return 30 + ring * 12;
    }

    private int rankColour(int ring) {
        Rarity r = Rarity.values()[Math.max(0, Math.min(Rarity.values().length - 1, open.rings().get(Math.min(ring, open.rings().size() - 1)).rank()))];
        Integer c = RelicItem.color(r).getColor();
        return 0xFF000000 | (c == null ? 0xFFFFFF : c);
    }

    @Override
    protected void drawGame(GuiGraphics g, int mouseX, int mouseY, float partial) {
        int cx = cx(), cy = cy();
        double outer = radius(game.rings() - 1) + 8;
        // The well, and the line up from the blank's notch where every strike must land.
        int wx = (int) (cx - outer - 4), wy = (int) (cy - outer - 4), ws = (int) (outer * 2 + 8);
        g.fill(wx, wy, wx + ws, wy + ws, WELL);
        ForgeFrame.outline(g::fill, wx - 1, wy - 1, ws + 2, ws + 2, FRAME);
        line(g, cx, cy - 16, cx, cy - outer, missFlash > 0 ? BAD : 0x60FFE6A0, 1);
        for (int i = 0; i < game.rings(); i++) {
            double r = radius(i);
            int colour = rankColour(i);
            boolean bound = game.bound(i);
            double phase = game.phase(i);
            // A bound ring glows, dimming as it slips; an unbound one is a faint track.
            int track = bound ? lerpColour(ForgeFrame.mix(colour, 0xFF000000, 0.75), colour, phase) : ForgeFrame.mix(colour, 0xFF000000, 0.78);
            if (bound && phase < 0.3 && ticks() % 6 < 3) track = BAD;
            ring(g, cx, cy, r, track, bound ? 2 : 1);
            // Its window at the top.
            double w = Math.toRadians(game.window(i));
            int wc = game.open(i) ? GOOD : ForgeFrame.mix(GOOD, 0xFF000000, 0.6);
            for (double a = -w; a <= w; a += 0.04) {
                int x = cx + (int) Math.round(Math.sin(a) * r), y = cy - (int) Math.round(Math.cos(a) * r);
                g.fill(x - 1, y - 1, x + 2, y + 2, wc);
            }
            // The relic riding its notch.
            double a = Math.toRadians(game.angleAt(i, partial));
            int nx = cx + (int) Math.round(Math.sin(a) * r), ny = cy - (int) Math.round(Math.cos(a) * r);
            int glow = flash[i] > 0 ? 0xFFFFFFFF : colour;
            g.fill(nx - 4, ny - 4, nx + 5, ny + 5, ForgeFrame.mix(glow, 0xFF000000, 0.5));
            g.fill(nx - 3, ny - 3, nx + 4, ny + 4, glow);
            if (i < open.relics().size()) {
                g.pose().pushPose();
                g.pose().translate(nx - 5, ny - 5, 0);
                g.pose().scale(0.625f, 0.625f, 1);
                g.renderItem(open.relics().get(i), 0, 0);
                g.pose().popPose();
            }
            // Its steps, as pips down the left.
            int sx = px + 10, sy = py + 30 + i * 12;
            g.fill(sx, sy, sx + 6, sy + 6, colour);
            for (int s = 0; s < AttunementGame.STEPS; s++) {
                int c = s < game.steps(i) ? (bound ? GOOD : WARN) : TRACK;
                g.fill(sx + 10 + s * 7, sy, sx + 15 + s * 7, sy + 6, c);
            }
            if (bound) {
                int pc = phase < 0.3 ? BAD : GOOD;
                ForgeFrame.bar(g::fill, sx + 34, sy + 1, 24, 4, phase, pc, ForgeFrame.mix(pc, 0xFF000000, 0.3));
            }
        }
        // The blank in the middle, in its metal, with its notch at the top.
        ring(g, cx, cy, 14, metal, 3);
        ring(g, cx, cy, 9, ForgeFrame.mix(metal, 0xFF000000, 0.35), 2);
        int bound = game.boundCount();
        for (int k = 0; k < bound; k++) {
            double a = Math.PI * 2 * k / game.rings();
            g.fill(cx + (int) (Math.sin(a) * 5) - 1, cy - (int) (Math.cos(a) * 5) - 1, cx + (int) (Math.sin(a) * 5) + 2, cy - (int) (Math.cos(a) * 5) + 2, GOOD);
        }
        g.fill(cx - 1, cy - 19, cx + 2, cy - 13, missFlash > 0 ? BAD : 0xFFFFE6A0);
        // Time left, along the bottom.
        meter(g, px + 12, py + panelH - 14, panelW - 24, 1 - game.progress(), game.progress() > 0.8 ? BAD : WARN,
                Component.translatable("screen.relicforge.attunement.time", game.boundCount() + "/" + game.rings()));
    }
}
