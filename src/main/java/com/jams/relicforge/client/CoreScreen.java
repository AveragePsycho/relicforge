package com.jams.relicforge.client;

import com.jams.relicforge.core.relic.Leveling;
import com.jams.relicforge.core.relic.Mutation;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.item.Sacrifice;
import com.jams.relicforge.menu.CoreMenu;
import com.jams.relicforge.spatial.SpatialCore;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;

/**
 * The Spatial Core screen. Left: the ten core slots in a ring around a glowing core. Right: the
 * altar. A relic on the altar is fed by the offerings below it; pressing Sacrifice lifts each
 * offering out of its slot, spirals it into the altar and bursts it into sparks, and only when
 * the last one lands does the server actually consume them. A level up flares rings and a
 * floating "Level N" over the altar.
 */
public class CoreScreen extends AbstractContainerScreen<CoreMenu> {
    private static final int PANEL = 0xFF1A1724, PANEL_EDGE = 0xFF4E4270, SLOT_BG = 0xFF0E0C14, SLOT_EDGE = 0xFF3A3150;
    private static final int ALTAR_EDGE = 0xFFB08A2E, PYRE_EDGE = 0xFF6B2A2A, TRINKET_EDGE = 0xFF3F7F8F;
    private static final int TEXT = 0xFFD8CFEA, MUTED = 0xFF8E84A3;

    // Timing, in milliseconds.
    private static final long FLIGHT = 650, STAGGER = 110, COVER_GRACE = 600, BURST = 1300;

    private record Flight(ItemStack stack, int pyreIndex, float x0, float y0, int color, int order) {}

    private static final class Spark {
        float x, y, vx, vy;
        final int color;
        final long born, life;

        Spark(float x, float y, float vx, float vy, int color, long born, long life) {
            this.x = x; this.y = y; this.vx = vx; this.vy = vy;
            this.color = color; this.born = born; this.life = life;
        }
    }

    private final RandomSource random = RandomSource.create();
    private final List<Flight> flights = new ArrayList<>();
    private final List<Spark> sparks = new ArrayList<>();
    private boolean[] arrived = new boolean[0];
    private long animStart = -1;
    private long coverUntil = -1;
    private boolean sent;

    private long burstStart = -1;
    private int burstColor;
    private Component burstText = Component.empty();
    private boolean burstShift;

    /** Set when a sacrifice is sent: the flare only plays if this relic comes back levelled. */
    private long awaitSeed;
    private int awaitLevel;
    private long awaitUntil = -1;

    private Button sacrificeButton;

    public CoreScreen(CoreMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = CoreMenu.WIDTH;
        imageHeight = CoreMenu.INVENTORY_Y + 58 + 24;
    }

    @Override
    protected void init() {
        super.init();
        sacrificeButton = addRenderableWidget(Button.builder(Component.translatable("screen.relicforge.core.sacrifice"),
                b -> startSacrifice()).bounds(leftPos + CoreMenu.PYRE_X, topPos + CoreMenu.PYRE_Y + 40, 70, 16).build());
        // The character sheet (depth pass, step 2): close the core properly, then open the sheet.
        addRenderableWidget(Button.builder(Component.translatable("screen.relicforge.character.open"), b -> {
            if (minecraft != null && minecraft.player != null) {
                minecraft.player.closeContainer();
                minecraft.setScreen(new CharacterScreen());
            }
        }).bounds(leftPos + imageWidth - 70, topPos - 18, 70, 16).build());
        refreshButton();
    }

    // --- state -------------------------------------------------------------------------------

    private boolean animating() {
        return animStart >= 0;
    }

    private Optional<Sacrifice.Plan> plan() {
        return Sacrifice.preview(menu.altarStack(), menu.offerings());
    }

    private void refreshButton() {
        if (sacrificeButton == null) return;
        Optional<Sacrifice.Plan> plan = plan();
        sacrificeButton.active = !animating() && plan.isPresent() && plan.get().used() > 0;
        int offered = 0;
        for (ItemStack s : menu.offerings()) if (!s.isEmpty()) offered++;
        int unused = plan.isPresent() ? offered - plan.get().used() : 0;
        sacrificeButton.setTooltip(unused > 0
                ? Tooltip.create(Component.translatable("screen.relicforge.core.unused", unused))
                : null);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        refreshButton();
        watchAltar();
        // Embers drift up from offerings waiting on the pyre.
        if (!animating()) {
            List<ItemStack> offerings = menu.offerings();
            for (int i = 0; i < offerings.size(); i++) {
                ItemStack s = offerings.get(i);
                if (s.isEmpty() || random.nextFloat() > 0.12f) continue;
                int[] p = CoreMenu.pyrePos(i);
                float x = leftPos + p[0] + 2 + random.nextFloat() * 12, y = topPos + p[1] + 14;
                sparks.add(new Spark(x, y, (random.nextFloat() - 0.5f) * 0.004f, -0.012f - random.nextFloat() * 0.01f,
                        colorOf(s), Util.getMillis(), 700 + random.nextInt(400)));
            }
        }
    }

    /**
     * A level up is read from the synced altar stack, but only in answer to a sacrifice this
     * screen sent, so placing or swapping relics on the altar never sets it off.
     */
    private void watchAltar() {
        if (awaitUntil < 0) return;
        if (Util.getMillis() > awaitUntil) {
            awaitUntil = -1;
            return;
        }
        Optional<RelicGenome> g = RelicNbt.fromStack(menu.altarStack());
        if (g.isEmpty() || g.get().seed() != awaitSeed) {
            awaitUntil = -1; // the relic was taken off; nothing to celebrate
            return;
        }
        RelicGenome genome = g.get();
        if (genome.level() <= awaitLevel) return; // not synced yet, or fed without levelling
        awaitUntil = -1;
        burstStart = Util.getMillis();
        burstColor = colorOf(menu.altarStack());
        burstText = Component.translatable("screen.relicforge.core.level", genome.level());
        burstShift = false;
        for (Mutation m : genome.dormant()) {
            if (m.unlockLevel() > awaitLevel && m.unlockLevel() <= genome.level()) burstShift = true;
        }
        float cx = altarCx(), cy = altarCy();
        for (int i = 0; i < 40; i++) {
            double a = random.nextDouble() * Math.PI * 2;
            float speed = 0.04f + random.nextFloat() * 0.08f;
            sparks.add(new Spark(cx, cy, (float) Math.cos(a) * speed, (float) Math.sin(a) * speed,
                    i % 3 == 0 ? 0xFFFFFF : burstColor, Util.getMillis(), 500 + random.nextInt(500)));
        }
        play(burstShift ? SoundEvents.TOTEM_USE : SoundEvents.PLAYER_LEVELUP, 1.2f, 0.6f);
    }

    private float altarCx() {
        return leftPos + CoreMenu.ALTAR_X + 8;
    }

    private float altarCy() {
        return topPos + CoreMenu.ALTAR_Y + 8;
    }

    private static int colorOf(ItemStack stack) {
        return RelicNbt.fromStack(stack).map(RelicItemColors::colorOf).orElse(0xFFFFFF) & 0xFFFFFF;
    }

    private void play(net.minecraft.sounds.SoundEvent sound, float pitch, float volume) {
        if (minecraft != null) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    // --- the sacrifice -----------------------------------------------------------------------

    private void startSacrifice() {
        Optional<Sacrifice.Plan> plan = plan();
        if (animating() || plan.isEmpty() || plan.get().used() == 0) return;
        flights.clear();
        List<ItemStack> offerings = menu.offerings();
        int order = 0;
        for (int i = 0; i < offerings.size() && order < plan.get().used(); i++) {
            ItemStack s = offerings.get(i);
            if (RelicNbt.fromStack(s).isEmpty()) continue;
            int[] p = CoreMenu.pyrePos(i);
            flights.add(new Flight(s.copy(), i, leftPos + p[0] + 8, topPos + p[1] + 8, colorOf(s), order++));
        }
        arrived = new boolean[flights.size()];
        animStart = Util.getMillis();
        sent = false;
        play(SoundEvents.SOUL_ESCAPE, 0.8f, 0.8f);
        refreshButton();
    }

    private long totalFlight() {
        return FLIGHT + Math.max(0, flights.size() - 1) * STAGGER;
    }

    /** Advances the animation; sends the real button click once the last offering has landed. */
    private void tickAnimation(long now) {
        if (!animating()) return;
        long elapsed = now - animStart;
        for (Flight f : flights) {
            float t = (elapsed - f.order() * STAGGER) / (float) FLIGHT;
            if (t >= 1 && !arrived[f.order()]) {
                arrived[f.order()] = true;
                absorb(f, now);
            }
        }
        if (elapsed >= totalFlight() && !sent) {
            sent = true;
            RelicNbt.fromStack(menu.altarStack()).ifPresent(g -> {
                awaitSeed = g.seed();
                awaitLevel = g.level();
                awaitUntil = now + 3000;
            });
            if (minecraft != null && minecraft.gameMode != null) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, CoreMenu.BUTTON_SACRIFICE);
            }
            coverUntil = now + COVER_GRACE;
            animStart = -1;
        }
    }

    private void absorb(Flight f, long now) {
        float cx = altarCx(), cy = altarCy();
        for (int i = 0; i < 14; i++) {
            double a = random.nextDouble() * Math.PI * 2;
            float speed = 0.03f + random.nextFloat() * 0.05f;
            sparks.add(new Spark(cx, cy, (float) Math.cos(a) * speed, (float) Math.sin(a) * speed,
                    f.color(), now, 350 + random.nextInt(300)));
        }
        play(SoundEvents.AMETHYST_BLOCK_CHIME, 0.8f + 0.12f * f.order(), 0.9f);
    }

    // --- input -------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (animating()) return true; // hands off while the offerings are in flight
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (animating() && keyCode != GLFW.GLFW_KEY_ESCAPE) return true;
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    // --- drawing -----------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        long now = Util.getMillis();
        tickAnimation(now);
        renderBackground(g);
        super.render(g, mouseX, mouseY, partialTick);

        g.pose().pushPose();
        g.pose().translate(0, 0, 350);
        coverLiftedSlots(g, now);
        drawAltarGlow(g, now);
        drawSparks(g, now);
        g.pose().popPose();
        drawFlights(g, now);
        drawBurst(g, now);

        if (!animating()) renderTooltip(g, mouseX, mouseY);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, PANEL_EDGE);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, PANEL);
        // Divider between the core and the altar.
        g.fill(x + 124, y + 18, x + 125, y + 136, SLOT_EDGE);

        drawCore(g, x + CoreMenu.RING_X, y + CoreMenu.RING_Y);

        for (Slot slot : menu.slots) {
            int sx = x + slot.x, sy = y + slot.y;
            int edge = SLOT_EDGE, pad = 1;
            if (slot.index < SpatialCore.SLOTS) {
                if (slot.index == ClientCoreState.selected) edge = 0xFFE8C860;
                else if (ClientCoreState.isToggled(slot.index)) edge = 0xFF5BC0DE;
            } else if (slot.index == CoreMenu.ALTAR) {
                edge = ALTAR_EDGE;
                pad = 3;
            } else if (slot.index < CoreMenu.INV_FIRST) {
                edge = PYRE_EDGE;
            } else if (slot.index >= CoreMenu.TRINKET_FIRST) {
                edge = TRINKET_EDGE;
            }
            g.fill(sx - pad, sy - pad, sx + 16 + pad, sy + 16 + pad, edge);
            g.fill(sx - pad + 1, sy - pad + 1, sx + 16 + pad - 1, sy + 16 + pad - 1, SLOT_BG);
        }
    }

    /** The core itself: concentric rings and a slow-pulsing orb in the selected relic's colour. */
    private void drawCore(GuiGraphics g, int cx, int cy) {
        ring(g, cx, cy, CoreMenu.RING_R, 0xFF2A2440, 1);
        ring(g, cx, cy, 24, 0xFF2A2440, 1);
        RelicGenome selected = ClientCoreState.genome(ClientCoreState.selected);
        int color = selected == null ? 0x6B5B95 : RelicItemColors.colorOf(selected) & 0xFFFFFF;
        float pulse = 0.5f + 0.5f * Mth.sin(Util.getMillis() / 600f);
        for (int r = 14; r > 0; r--) {
            float k = (14 - r) / 14f;
            int alpha = (int) (40 + 160 * k * (0.6f + 0.4f * pulse));
            disc(g, cx, cy, r, (alpha << 24) | lerpColor(0x1A1724, color, k));
        }
        disc(g, cx, cy, 3, 0xFFFFFFFF);
    }

    private void coverLiftedSlots(GuiGraphics g, long now) {
        if (!animating() && now > coverUntil) return;
        boolean pyreEmpty = true;
        for (Flight f : flights) {
            if (!menu.offerings().get(f.pyreIndex()).isEmpty()) pyreEmpty = false;
        }
        if (!animating() && pyreEmpty) return; // the server has caught up
        for (Flight f : flights) {
            int[] p = CoreMenu.pyrePos(f.pyreIndex());
            g.fill(leftPos + p[0], topPos + p[1], leftPos + p[0] + 16, topPos + p[1] + 16, SLOT_BG);
        }
    }

    private void drawAltarGlow(GuiGraphics g, long now) {
        if (!animating()) return;
        int landed = 0;
        for (boolean a : arrived) if (a) landed++;
        float k = flights.isEmpty() ? 0 : landed / (float) flights.size();
        float flicker = 0.5f + 0.5f * Mth.sin(now / 60f);
        int color = colorOf(menu.altarStack());
        int r = 11 + Math.round(4 * k + flicker);
        ring(g, (int) altarCx(), (int) altarCy(), r, ((int) (120 + 120 * k) << 24) | color, 1);
        ring(g, (int) altarCx(), (int) altarCy(), r + 3, ((int) (50 + 80 * k) << 24) | color, 1);
    }

    /** Each offering rises, spirals along an arc into the altar, spinning and shrinking, with a fading trail. */
    private void drawFlights(GuiGraphics g, long now) {
        if (!animating()) return;
        long elapsed = now - animStart;
        float tx = altarCx(), ty = altarCy();
        for (Flight f : flights) {
            float t = (elapsed - f.order() * STAGGER) / (float) FLIGHT;
            if (t >= 1) continue;
            if (t < 0) { // still waiting its turn: draw it lifted slightly in place
                drawItem(g, f.stack(), f.x0(), f.y0() - 2, 1f, 0);
                continue;
            }
            // Trail first, behind the item.
            g.pose().pushPose();
            g.pose().translate(0, 0, 360);
            for (int k = 1; k <= 6; k++) {
                float tt = t - k * 0.035f;
                if (tt <= 0) break;
                float[] p = pathAt(f, tt, tx, ty);
                int alpha = (int) (170 * (1 - k / 7f));
                int size = k < 3 ? 2 : 1;
                g.fill((int) p[0] - size / 2, (int) p[1] - size / 2, (int) p[0] + size, (int) p[1] + size, (alpha << 24) | f.color());
            }
            g.pose().popPose();
            float[] p = pathAt(f, t, tx, ty);
            float e = ease(t);
            drawItem(g, f.stack(), p[0], p[1], 1f - 0.65f * e, e * 540f * (f.order() % 2 == 0 ? 1 : -1));
        }
    }

    /** Lifts up out of the slot, then curves into the altar on an arc that alternates side by order. */
    private static float[] pathAt(Flight f, float t, float tx, float ty) {
        float lift = Math.min(1, t * 4) * 6;
        float e = ease(t);
        float x = Mth.lerp(e, f.x0(), tx);
        float y = Mth.lerp(e, f.y0() - lift, ty);
        float dx = tx - f.x0(), dy = ty - f.y0();
        float len = Math.max(1, Mth.sqrt(dx * dx + dy * dy));
        float bulge = Mth.sin((float) Math.PI * e) * 22 * (f.order() % 2 == 0 ? 1 : -1);
        return new float[]{x - dy / len * bulge, y + dx / len * bulge};
    }

    private static float ease(float t) {
        t = Mth.clamp(t, 0, 1);
        return t < 0.25f ? 0.5f * t : 0.125f + 0.875f * (float) Math.pow((t - 0.25f) / 0.75f, 2.2);
    }

    private void drawItem(GuiGraphics g, ItemStack stack, float cx, float cy, float scale, float degrees) {
        g.pose().pushPose();
        g.pose().translate(cx, cy, 380);
        g.pose().mulPose(Axis.ZP.rotationDegrees(degrees));
        g.pose().scale(scale, scale, 1);
        g.renderItem(stack, -8, -8);
        g.pose().popPose();
    }

    private void drawSparks(GuiGraphics g, long now) {
        Iterator<Spark> it = sparks.iterator();
        while (it.hasNext()) {
            Spark s = it.next();
            long age = now - s.born;
            if (age >= s.life) {
                it.remove();
                continue;
            }
            float k = age / (float) s.life;
            float drag = 1 - 0.6f * k;
            int x = Math.round(s.x + s.vx * age * drag), y = Math.round(s.y + s.vy * age * drag);
            int alpha = (int) (230 * (1 - k));
            g.fill(x, y, x + (k < 0.4f ? 2 : 1), y + (k < 0.4f ? 2 : 1), (alpha << 24) | s.color);
        }
    }

    private void drawBurst(GuiGraphics g, long now) {
        if (burstStart < 0) return;
        long age = now - burstStart;
        if (age > BURST) {
            burstStart = -1;
            return;
        }
        float k = age / (float) BURST;
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        int cx = (int) altarCx(), cy = (int) altarCy();
        for (int wave = 0; wave < (burstShift ? 3 : 2); wave++) {
            float wk = Mth.clamp(k * 1.6f - wave * 0.18f, 0, 1);
            if (wk <= 0 || wk >= 1) continue;
            ring(g, cx, cy, (int) (10 + wk * (burstShift ? 46 : 32)), ((int) (220 * (1 - wk)) << 24) | burstColor, 2);
        }
        float rise = 20 * k;
        int alpha = (int) (255 * Math.min(1, (1 - k) * 2.5f));
        if (alpha > 8) {
            g.pose().pushPose();
            g.pose().translate(cx, cy - 18 - rise, 0);
            g.pose().scale(1.4f, 1.4f, 1);
            g.drawCenteredString(font, burstText, 0, 0, (alpha << 24) | burstColor);
            if (burstShift) {
                g.pose().scale(0.7f, 0.7f, 1);
                g.drawCenteredString(font, Component.translatable("screen.relicforge.core.awakened"), 0, 14,
                        (alpha << 24) | 0xE070FF);
            }
            g.pose().popPose();
        }
        g.pose().popPose();
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, 8, 6, TEXT, false);
        Component altarLabel = Component.translatable("screen.relicforge.core.altar");
        int ax = CoreMenu.ALTAR_X + 8;
        g.drawString(font, altarLabel, ax - font.width(altarLabel) / 2, 6, MUTED, false);

        ItemStack target = menu.altarStack();
        Optional<RelicGenome> genome = RelicNbt.fromStack(target);
        int barX = CoreMenu.PYRE_X, barW = 70, barY = CoreMenu.ALTAR_Y + 23;
        if (genome.isEmpty()) {
            // Wrapped to the altar column so it never spills over the divider.
            List<net.minecraft.util.FormattedCharSequence> lines =
                    font.split(Component.translatable("screen.relicforge.core.place"), CoreMenu.WIDTH - 132);
            for (int i = 0; i < lines.size(); i++) {
                g.drawString(font, lines.get(i), ax - font.width(lines.get(i)) / 2, barY + i * 10, MUTED, false);
            }
            return;
        }
        Optional<Sacrifice.Plan> plan = plan();
        Leveling.Progress now = RelicNbt.progress(target, genome.get());
        int color = 0xFF000000 | colorOf(target);
        g.fill(barX, barY, barX + barW, barY + 3, SLOT_BG);
        if (!now.maxed()) {
            int filled = Math.round(barW * now.sacrificed() / (float) now.needed());
            if (plan.isPresent() && plan.get().used() > 0 && !animating()) {
                Leveling.Progress after = plan.get().after();
                int preview = after.level() > now.level() ? barW
                        : Math.round(barW * after.sacrificed() / (float) Math.max(1, after.needed()));
                float blink = 0.55f + 0.45f * Mth.sin(Util.getMillis() / 180f);
                g.fill(barX + filled, barY, barX + preview, barY + 3, ((int) (110 * blink) << 24) | (color & 0xFFFFFF));
            }
            g.fill(barX, barY, barX + filled, barY + 3, color);
        } else {
            g.fill(barX, barY, barX + barW, barY + 3, color);
        }

        Component line;
        if (now.maxed()) {
            line = Component.translatable("screen.relicforge.core.maxed", now.level());
        } else if (plan.isPresent() && plan.get().used() > 0 && plan.get().levelled()) {
            Leveling.Progress after = plan.get().after();
            line = Component.translatable("screen.relicforge.core.levels", now.level(), after.level());
        } else {
            Leveling.Progress shown = plan.map(Sacrifice.Plan::after).orElse(now);
            line = Component.translatable("screen.relicforge.core.progress", now.level(), shown.sacrificed(), shown.needed());
        }
        g.drawString(font, line, ax - font.width(line) / 2, barY + 6, TEXT, false);
    }

    // --- primitives --------------------------------------------------------------------------

    private static void ring(GuiGraphics g, int cx, int cy, int r, int argb, int size) {
        int steps = Math.max(24, r * 6);
        for (int i = 0; i < steps; i++) {
            double a = i * Math.PI * 2 / steps;
            int px = cx + (int) Math.round(Math.cos(a) * r), py = cy + (int) Math.round(Math.sin(a) * r);
            g.fill(px, py, px + size, py + size, argb);
        }
    }

    private static void disc(GuiGraphics g, int cx, int cy, int r, int argb) {
        for (int dy = -r; dy <= r; dy++) {
            int dx = (int) Math.sqrt(r * r - dy * dy);
            g.fill(cx - dx, cy + dy, cx + dx + 1, cy + dy + 1, argb);
        }
    }

    private static int lerpColor(int a, int b, float t) {
        int r = (int) Mth.lerp(t, (a >> 16) & 0xFF, (b >> 16) & 0xFF);
        int gr = (int) Mth.lerp(t, (a >> 8) & 0xFF, (b >> 8) & 0xFF);
        int bl = (int) Mth.lerp(t, a & 0xFF, b & 0xFF);
        return (r << 16) | (gr << 8) | bl;
    }
}
