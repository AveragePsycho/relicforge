package com.jams.relicforge.client;

import com.jams.relicforge.core.ui.ForgeKit;
import com.jams.relicforge.core.relic.Leveling;
import com.jams.relicforge.core.relic.Mutation;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.item.Sacrifice;
import com.jams.relicforge.core.ui.ForgeFrame;
import com.jams.relicforge.menu.CoreMenu;
import com.jams.relicforge.spatial.SpatialCore;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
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
 * Instrument family. The Spatial Core screen. Left: the ten core slots in a ring around a glowing core. Right: the
 * altar. A relic on the altar is fed by the offerings below it; pressing Sacrifice lifts each
 * offering out of its slot, spirals it into the altar and bursts it into sparks, and only when
 * the last one lands does the server actually consume them. A level up flares rings and a
 * floating "Level N" over the altar. Drawn in the forge's walnut and brass ({@link ForgeFrame}), like
 * the character sheet: trinkets sit in the ring's corners, and the way to the sheet and the
 * Sacrifice press are brass plates on one line under the two columns.
 */
public class CoreScreen extends AbstractContainerScreen<CoreMenu> {
    private static final int SLOT_BG = ForgeFrame.FIELD, SELECTED = ForgeKit.SpatialCore.SELECTED, TOGGLED = ForgeKit.SpatialCore.TOGGLED;
    private static final int PYRE_EDGE = ForgeKit.SpatialCore.PYRE_EDGE, TRINKET_EDGE = ForgeKit.SpatialCore.TRINKET_EDGE,
            INV_EDGE = ForgeKit.SpatialCore.INV_EDGE, KIT_EDGE = ForgeKit.SpatialCore.KIT_EDGE;
    /** The column divider, and the line both plate buttons sit on. */
    private static final int DIVIDER = 136, BUTTON_Y = CoreMenu.PYRE_Y + 38, BUTTON_H = 14, BUTTON_W = 70;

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

    private final long seed = System.identityHashCode(this);

    /** The emblem whose members the tray shows (Emblems step 3): the last emblem hovered in the ring, until another slot is. */
    private com.jams.relicforge.item.EmblemNbt.Contents tray;
    private static final int TRAY_CELL = 20;

    public CoreScreen(CoreMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = CoreMenu.WIDTH;
        imageHeight = CoreMenu.HEIGHT;
    }

    /** The Sacrifice plate, as {x, y, w, h}: under the offerings. */
    private int[] sacrificeButton() {
        return new int[] {leftPos + CoreMenu.PYRE_X, topPos + BUTTON_Y, BUTTON_W, BUTTON_H};
    }

    /** The character sheet plate, as {x, y, w, h}: under the ring, on the Sacrifice plate's line. */
    private int[] characterButton() {
        int w = Math.max(BUTTON_W, font.width(Component.translatable("screen.relicforge.character.open")) + 16);
        return new int[] {leftPos + CoreMenu.RING_X - w / 2, topPos + BUTTON_Y, w, BUTTON_H};
    }

    /** The brass cog in the window's top right corner (plan 08): opens the settings. As {x, y, w, h}. */
    private int[] settingsButton() {
        int n = com.jams.relicforge.core.ui.SettingsArt.COG_SIZE;
        return new int[] {leftPos + imageWidth - n - 9, topPos + 5, n, n};
    }

    /** The plate hovered last frame (0 none, 1 Sacrifice, 2 sheet, 3 cog), so moving onto one ticks once. */
    private int hotPlate;

    private static boolean in(double mx, double my, int[] r) {
        return mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
    }

    // --- state -------------------------------------------------------------------------------

    private boolean animating() {
        return animStart >= 0;
    }

    private Optional<Sacrifice.Plan> plan() {
        return Sacrifice.preview(menu.altarStack(), menu.offerings(), com.jams.relicforge.client.ClientStats.has(com.jams.relicforge.core.leaf.Echo.HUNGRY_CORE)
                ? com.jams.relicforge.core.leaf.EchoRules.HUNGRY_SACRIFICE : 1);
    }

    private boolean canSacrifice() {
        Optional<Sacrifice.Plan> plan = plan();
        return !animating() && plan.isPresent() && (plan.get().used() > 0 || touchSlot() >= 0);
    }

    /** The pyre slot of a Lattice Ingot that would touch the altar's relic (the Annex, step 7c), or -1. */
    private int touchSlot() {
        return Sacrifice.touchSlot(menu.altarStack(), menu.offerings());
    }

    /** Offerings on the pyre the relic can't take (it would hit the level cap). */
    private int unusedOfferings() {
        Optional<Sacrifice.Plan> plan = plan();
        if (plan.isEmpty()) return 0;
        int offered = 0, touch = touchSlot();
        List<ItemStack> offerings = menu.offerings();
        for (int i = 0; i < offerings.size(); i++) if (!offerings.get(i).isEmpty() && i != touch) offered++; // a touching ingot is used
        return offered - plan.get().used();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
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
                    i % 3 == 0 ? ForgeKit.rgb(ForgeKit.WHITE) : burstColor, Util.getMillis(), 500 + random.nextInt(500)));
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
        if (Sacrifice.touches(stack)) return ForgeKit.rgb(ForgeKit.SpatialCore.LATTICE); // a Lattice Ingot: the Hive's blue
        return ForgeKit.rgb(RelicNbt.fromStack(stack).map(RelicItemColors::colorOf).orElse(ForgeKit.WHITE));
    }

    private void play(net.minecraft.sounds.SoundEvent sound, float pitch, float volume) {
        if (minecraft != null) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    // --- the sacrifice -----------------------------------------------------------------------

    private void startSacrifice() {
        Optional<Sacrifice.Plan> plan = plan();
        int touch = touchSlot();
        if (animating() || plan.isEmpty() || (plan.get().used() == 0 && touch < 0)) return;
        flights.clear();
        List<ItemStack> offerings = menu.offerings();
        int order = 0, relics = 0;
        for (int i = 0; i < offerings.size(); i++) {
            ItemStack s = offerings.get(i);
            if (i != touch) {
                if (RelicNbt.fromStack(s).isEmpty() || relics >= plan.get().used()) continue;
                relics++;
            }
            int[] p = CoreMenu.pyrePos(i);
            flights.add(new Flight(s.copy(), i, leftPos + p[0] + 8, topPos + p[1] + 8, colorOf(s), order++));
        }
        arrived = new boolean[flights.size()];
        animStart = Util.getMillis();
        sent = false;
        play(SoundEvents.SOUL_ESCAPE, 0.8f, 0.8f);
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
        if (tray != null && in(mouseX, mouseY, trayBox())) return true; // view only: time-locked
        if (button == 0 && in(mouseX, mouseY, sacrificeButton())) {
            if (canSacrifice()) {
                UiSounds.click(1f, 1f);
                startSacrifice();
            }
            return true;
        }
        if (button == 0 && in(mouseX, mouseY, settingsButton())) {
            // Plan 08: close the core properly (as the sheet does), then open the settings over the game.
            UiSounds.click(1f, 1f);
            if (minecraft != null && minecraft.player != null) {
                minecraft.player.closeContainer();
                minecraft.setScreen(new com.jams.relicforge.client.ui.SettingsScreen(null));
            }
            return true;
        }
        if (button == 0 && in(mouseX, mouseY, characterButton())) {
            // The character sheet (depth pass, step 2): close the core properly, then open the sheet.
            UiSounds.click(1f, 1f);
            if (minecraft != null && minecraft.player != null) {
                minecraft.player.closeContainer();
                minecraft.setScreen(new CharacterScreen());
            }
            return true;
        }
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

        if (animating()) return;
        ItemStack member = drawTray(g, mouseX, mouseY);
        if (!member.isEmpty()) {
            g.renderTooltip(font, member, mouseX, mouseY);
            return;
        }
        renderTooltip(g, mouseX, mouseY);
        if (in(mouseX, mouseY, settingsButton())) {
            g.renderTooltip(font, Component.translatable("screen.relicforge.core.settings"), mouseX, mouseY);
            return;
        }
        int unused = unusedOfferings();
        if (in(mouseX, mouseY, sacrificeButton()) && unused > 0) {
            g.renderTooltip(font, Component.translatable("screen.relicforge.core.unused", unused), mouseX, mouseY);
        } else if (hoveredSlot != null && !hoveredSlot.hasItem() && hoveredSlot.index >= CoreMenu.KIT_FIRST) {
            // An empty Kit slot (sundries): what it takes, and the key that fans it.
            g.renderComponentTooltip(font, List.of(
                    Component.translatable("screen.relicforge.core.kit_slot").withStyle(net.minecraft.ChatFormatting.GOLD),
                    Component.translatable("screen.relicforge.core.kit_slot.hint",
                            com.jams.relicforge.client.ModKeys.KIT.getTranslatedKeyMessage()).withStyle(net.minecraft.ChatFormatting.GRAY)),
                    mouseX, mouseY);
        } else if (hoveredSlot != null && !hoveredSlot.hasItem() && hoveredSlot.index >= CoreMenu.TRINKET_FIRST) {
            // An empty trinket slot says what it takes.
            int i = hoveredSlot.index - CoreMenu.TRINKET_FIRST;
            List<Component> tip = new java.util.ArrayList<>(List.of(
                    Component.translatable("artifact.relicforge.kind." + SpatialCore.trinketKind(i).id()).withStyle(net.minecraft.ChatFormatting.GOLD),
                    Component.translatable("screen.relicforge.core.trinket_slot").withStyle(net.minecraft.ChatFormatting.GRAY)));
            // rf292: the charm slot also takes a name badge, for show.
            if (SpatialCore.trinketKind(i) == com.jams.relicforge.core.artifact.ArtifactKind.CHARM)
                tip.add(Component.translatable("screen.relicforge.core.badge_slot").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
            g.renderComponentTooltip(font, tip, mouseX, mouseY);
        }
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        ForgeFrame.window(g::fill, x, y, imageWidth, imageHeight, seed);
        // The line between the core and the altar, and the rule over the inventory.
        g.fill(x + DIVIDER, y + 22, x + DIVIDER + 1, y + BUTTON_Y + BUTTON_H, ForgeFrame.BRASS_DARK);
        g.fill(x + DIVIDER + 1, y + 22, x + DIVIDER + 2, y + BUTTON_Y + BUTTON_H, ForgeKit.light(0x14));
        ForgeFrame.rule(g::fill, x + 10, x + imageWidth - 10, y + CoreMenu.INVENTORY_Y - 7);

        drawCore(g, x + CoreMenu.RING_X, y + CoreMenu.RING_Y);
        drawAltarHalo(g);

        for (Slot slot : menu.slots) {
            int sx = x + slot.x, sy = y + slot.y;
            if (slot.index < SpatialCore.SLOTS) {
                boolean selected = slot.index == ClientCoreState.selectedSlot();
                if (selected) ForgeFrame.outline(g::fill, sx - 3, sy - 3, 22, 22, ForgeKit.alpha(SELECTED, 0x60));
                slotFrame(g, sx, sy, selected ? SELECTED : ClientCoreState.slotActive(slot.index) ? TOGGLED : ForgeFrame.BRASS_DARK);
            } else if (slot.index == CoreMenu.ALTAR) {
                altarFrame(g, sx, sy);
            } else if (slot.index < CoreMenu.INV_FIRST) {
                slotFrame(g, sx, sy, PYRE_EDGE);
            } else if (slot.index >= CoreMenu.KIT_FIRST) {
                slotFrame(g, sx, sy, KIT_EDGE); // the Kit: sundries at hand, plain frames (carried, not worn)
            } else if (slot.index >= CoreMenu.TRINKET_FIRST) {
                slotFrame(g, sx, sy, TRINKET_EDGE);
                // Brass brackets on the slot's outer corners mark it as worn, not carried.
                int c = ForgeFrame.BRASS;
                for (int[] k : new int[][] {{sx - 3, sy - 3, 1, 1}, {sx + 18, sy - 3, -1, 1}, {sx - 3, sy + 18, 1, -1}, {sx + 18, sy + 18, -1, -1}}) {
                    g.fill(Math.min(k[0], k[0] + k[2] * 3), k[1], Math.max(k[0], k[0] + k[2] * 3) + 1, k[1] + 1, c);
                    g.fill(k[0], Math.min(k[1], k[1] + k[3] * 3), k[0] + 1, Math.max(k[1], k[1] + k[3] * 3) + 1, c);
                }
            } else {
                slotFrame(g, sx, sy, INV_EDGE);
            }
        }

        int[] sac = sacrificeButton(), sheet = characterButton();
        boolean busy = animating();
        plate(g, sac, Component.translatable("screen.relicforge.core.sacrifice"), canSacrifice(), !busy && in(mouseX, mouseY, sac));
        plate(g, sheet, Component.translatable("screen.relicforge.character.open"), !busy, !busy && in(mouseX, mouseY, sheet));
        int[] cog = settingsButton();
        boolean hot = !busy && in(mouseX, mouseY, cog);
        int plate = busy ? 0 : in(mouseX, mouseY, sac) ? 1 : in(mouseX, mouseY, sheet) ? 2 : hot ? 3 : 0;
        if (plate != 0 && plate != hotPlate) UiSounds.hover();
        hotPlate = plate;
        com.jams.relicforge.core.ui.SettingsArt.cog(com.jams.relicforge.client.guide.GuiCanvas.fills(g), cog[0], cog[1], hot);
    }

    /** Where the emblem tray sits: a column off the window's left side (inside it on a narrow screen). */
    private int[] trayBox() {
        int n = tray == null ? 0 : tray.members().size();
        int h = 18 + n * TRAY_CELL, x = leftPos >= TRAY_CELL + 12 ? leftPos - TRAY_CELL - 8 : leftPos + 4;
        return new int[] {x, topPos + 22, TRAY_CELL + 4, h};
    }

    /**
     * The emblem tray (Emblems step 3): hovering an emblem in the ring opens its members in a column beside the window,
     * in fan order, each in its rank's colour. View only: emblems are time-locked. Returns the member under the mouse.
     */
    private ItemStack drawTray(GuiGraphics g, int mouseX, int mouseY) {
        if (hoveredSlot != null && hoveredSlot.index < SpatialCore.SLOTS) {
            tray = com.jams.relicforge.item.EmblemNbt.fromStack(hoveredSlot.getItem()).orElse(null);
        }
        if (tray == null || tray.members().isEmpty()) return ItemStack.EMPTY;
        int[] b = trayBox();
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        ForgeFrame.window(g::fill, b[0], b[1], b[2], b[3], tray.purpose().hashCode());
        int colour = com.jams.relicforge.RelicContent.purposes().get(tray.purpose()).map(com.jams.relicforge.core.emblem.Purpose::colour).orElse(ForgeKit.rgb(ForgeKit.SpatialCore.EMBLEM));
        disc(g, b[0] + b[2] / 2, b[1] + 8, 4, ForgeKit.BLACK | colour);
        ItemStack hovered = ItemStack.EMPTY;
        for (int i = 0; i < tray.members().size(); i++) {
            ItemStack m = tray.members().get(i);
            int sx = b[0] + 4, sy = b[1] + 16 + i * TRAY_CELL;
            int edge = RelicNbt.fromStack(m).map(gm -> {
                return ForgeKit.BLACK | RankColours.of(gm, ForgeKit.rgb(ForgeKit.WHITE));
            }).orElse(ForgeFrame.BRASS_DARK);
            boolean over = mouseX >= sx - 1 && mouseX < sx + 17 && mouseY >= sy - 1 && mouseY < sy + 17;
            slotFrame(g, sx, sy, over ? ForgeKit.WHITE : edge);
            g.renderItem(m, sx, sy);
            if (over) hovered = m;
        }
        g.pose().popPose();
        return hovered;
    }

    /** A slot sunk into the wood: a coloured rim, a dark well with a shadowed top, a lit lip below. */
    private static void slotFrame(GuiGraphics g, int sx, int sy, int edge) {
        g.fill(sx - 1, sy - 1, sx + 17, sy + 17, edge);
        g.fill(sx, sy, sx + 16, sy + 16, SLOT_BG);
        g.fill(sx, sy, sx + 16, sy + 1, ForgeKit.shade(0x60));
        g.fill(sx - 1, sy + 17, sx + 17, sy + 18, ForgeKit.light(0x18));
    }

    /** The altar's setting: a wider well inside a brass band with studs at its corners. */
    private static void altarFrame(GuiGraphics g, int sx, int sy) {
        g.fill(sx - 4, sy - 4, sx + 20, sy + 20, ForgeFrame.EDGE);
        g.fill(sx - 3, sy - 3, sx + 19, sy + 19, ForgeFrame.BRASS);
        g.fill(sx - 3, sy - 3, sx + 19, sy - 2, ForgeFrame.BRASS_LIGHT);
        g.fill(sx - 2, sy - 2, sx + 18, sy + 18, SLOT_BG);
        g.fill(sx - 2, sy - 2, sx + 18, sy - 1, ForgeKit.shade(0x60));
        for (int[] c : new int[][] {{sx - 4, sy - 4}, {sx + 18, sy - 4}, {sx - 4, sy + 18}, {sx + 18, sy + 18}}) {
            g.fill(c[0], c[1], c[0] + 2, c[1] + 2, ForgeFrame.BRASS_LIGHT);
            g.fill(c[0] + 1, c[1] + 1, c[0] + 2, c[1] + 2, ForgeFrame.BRASS_DARK);
        }
        g.fill(sx - 4, sy + 21, sx + 20, sy + 22, ForgeKit.light(0x18));
    }

    /** A relic on the altar lights the wood around it in its colour. */
    private void drawAltarHalo(GuiGraphics g) {
        ItemStack stack = menu.altarStack();
        if (RelicNbt.fromStack(stack).isEmpty()) return;
        int color = colorOf(stack);
        float pulse = 0.5f + 0.5f * Mth.sin(Util.getMillis() / 500f);
        int cx = (int) altarCx(), cy = (int) altarCy();
        for (int r = 22; r > 13; r--) {
            int alpha = (int) ((22 - r) * (2.2f + 1.4f * pulse));
            disc(g, cx, cy, r, (alpha << 24) | color);
        }
    }

    /** A brass plate button, as the character sheet draws its own: dimmed while it can't be pressed. */
    private void plate(GuiGraphics g, int[] r, Component text, boolean enabled, boolean over) {
        over &= enabled;
        g.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], !enabled ? ForgeKit.SpatialCore.PLATE_OFF : over ? ForgeFrame.PLATE_HOVER : ForgeFrame.PLATE);
        if (enabled) g.fill(r[0] + 1, r[1] + 1, r[0] + r[2] - 1, r[1] + 2, ForgeKit.light(0x18));
        ForgeFrame.outline(g::fill, r[0], r[1], r[2], r[3], !enabled ? ForgeFrame.PLATE : over ? ForgeFrame.BRASS : ForgeFrame.BRASS_DARK);
        g.drawCenteredString(font, text, r[0] + r[2] / 2, r[1] + 3,
                !enabled ? ForgeKit.SpatialCore.LABEL_OFF : over ? ForgeFrame.BRASS_LIGHT : ForgeFrame.INK);
    }

    /**
     * The core itself, drawn like an astrolabe: a brass track the slots sit on, spokes out to each
     * slot, an inner ring, and a slow-pulsing orb in the selected relic's colour.
     */
    private void drawCore(GuiGraphics g, int cx, int cy) {
        for (int i = 0; i < SpatialCore.SLOTS; i++) {
            double a = -Math.PI / 2 + i * (Math.PI * 2 / SpatialCore.SLOTS);
            for (int r = 27; r < CoreMenu.RING_R - 12; r += 2) {
                int px = cx + (int) Math.round(Math.cos(a) * r), py = cy + (int) Math.round(Math.sin(a) * r);
                g.fill(px, py, px + 1, py + 1, ForgeKit.alpha(ForgeKit.BRASS_DARK, 0x70));
            }
        }
        ring(g, cx, cy, CoreMenu.RING_R, ForgeFrame.PLATE, 2);
        ring(g, cx, cy, CoreMenu.RING_R + 1, ForgeKit.alpha(ForgeKit.BRASS_DARK, 0x30), 1);
        ring(g, cx, cy, 24, ForgeFrame.BRASS_DARK, 1);
        ring(g, cx, cy, 26, ForgeKit.alpha(ForgeKit.BRASS_DARK, 0x30), 1);
        RelicGenome selected = ClientCoreState.genome(ClientCoreState.selected);
        int color = selected == null ? ForgeKit.rgb(ForgeFrame.BRASS) : ForgeKit.rgb(RelicItemColors.colorOf(selected));
        float pulse = 0.5f + 0.5f * Mth.sin(Util.getMillis() / 600f);
        for (int r = 16; r > 0; r--) {
            float k = (16 - r) / 16f;
            int alpha = (int) (30 + 170 * k * (0.6f + 0.4f * pulse));
            disc(g, cx, cy, r, (alpha << 24) | lerpColor(ForgeKit.rgb(ForgeFrame.WOOD_TOP), color, k));
        }
        disc(g, cx, cy, 3, ForgeKit.SpatialCore.HEART);
        g.fill(cx - 1, cy - 2, cx + 1, cy - 1, ForgeKit.WHITE);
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
                        ForgeKit.alpha(ForgeKit.SpatialCore.SACRIFICE, alpha));
            }
            g.pose().popPose();
        }
        g.pose().popPose();
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        // Title between two rules, as the character sheet has it.
        int w = imageWidth;
        g.drawCenteredString(font, title, w / 2, 8, ForgeFrame.BRASS_LIGHT);
        int tw = font.width(title) / 2 + 8;
        ForgeFrame.rule(g::fill, 10, w / 2 - tw, 12);
        ForgeFrame.rule(g::fill, w / 2 + tw, w - 12 - com.jams.relicforge.core.ui.SettingsArt.COG_SIZE - 4, 12); // stops short of the cog

        int cx = DIVIDER + 8, cw = w - 10 - cx, ax = CoreMenu.ALTAR_X + 8;
        heading(g, Component.translatable("screen.relicforge.core.altar"), cx, 22, cw);
        heading(g, Component.translatable("screen.relicforge.core.offerings"), cx, 81, cw);

        ItemStack target = menu.altarStack();
        Optional<RelicGenome> genome = RelicNbt.fromStack(target);
        int barX = CoreMenu.PYRE_X + 1, barW = 68, barY = CoreMenu.ALTAR_Y + 25;
        if (genome.isEmpty()) {
            // Wrapped to the altar column so it never spills over the divider.
            List<net.minecraft.util.FormattedCharSequence> lines =
                    font.split(Component.translatable("screen.relicforge.core.place"), cw);
            for (int i = 0; i < lines.size(); i++) {
                g.drawString(font, lines.get(i), ax - font.width(lines.get(i)) / 2, barY - 2 + i * 9, ForgeFrame.MUTED, false);
            }
            return;
        }
        Optional<Sacrifice.Plan> plan = plan();
        Leveling.Progress now = RelicNbt.progress(target, genome.get());
        int color = ForgeKit.BLACK | colorOf(target);
        int dark = ForgeFrame.mix(color, ForgeKit.BLACK, 0.45);
        if (!now.maxed()) {
            ForgeFrame.bar(g::fill, barX, barY, barW, 4, now.sacrificed() / (double) now.needed(), color, dark);
            if (plan.isPresent() && plan.get().used() > 0 && !animating()) {
                // What the offerings would add, blinking past the current fill.
                Leveling.Progress after = plan.get().after();
                int filled = Math.round(barW * now.sacrificed() / (float) now.needed());
                int preview = after.level() > now.level() ? barW
                        : Math.round(barW * after.sacrificed() / (float) Math.max(1, after.needed()));
                float blink = 0.55f + 0.45f * Mth.sin(Util.getMillis() / 180f);
                if (preview > filled) g.fill(barX + filled, barY, barX + preview, barY + 4, ((int) (130 * blink) << 24) | ForgeKit.rgb(color));
            }
        } else {
            ForgeFrame.bar(g::fill, barX, barY, barW, 4, 1, color, dark);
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
        boolean rising = plan.isPresent() && plan.get().used() > 0;
        g.drawString(font, line, ax - font.width(line) / 2, barY + 8, rising ? ForgeFrame.VALUE : ForgeFrame.INK, false);
    }

    /** A brass heading with a rule running to the column's edge. */
    private void heading(GuiGraphics g, Component text, int x, int y, int w) {
        g.drawString(font, text, x, y, ForgeFrame.BRASS_LIGHT, true);
        ForgeFrame.rule(g::fill, x + font.width(text) + 4, x + w, y + 4);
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
