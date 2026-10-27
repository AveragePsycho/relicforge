package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.cast.CastProfile;
import com.jams.relicforge.core.cast.ResourceKind;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.spatial.SpatialCore;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Selected relic plus framed Mana (blue) and Stamina (gold) bars with "current / max" numbers,
 * left of the hotbar and offhand slot, level with the hotbar. Green pips above the icon count
 * active toggles and channels.
 *
 * <p>Bars ease toward their value; a pale trail shows what was just spent and drains after it.
 * When the window is too narrow to fit beside the hotbar, the panel moves to the top-left corner,
 * so it never covers the hotbar, hearts, hunger, armour, air or the mod's other overlays (the heat
 * timer sits centred above the hotbar, the variant health number left of the hearts).
 *
 * <p>Data resources (rf238, core.resource) in use stack as slim strips over the bars (under them in the corner), each
 * in its own colour with its initial on the cap: a bar with its amount, or pips for a few whole charges. Shared
 * resources always show; a relic's own only while it's picked. An overheated one flashes as it vents.
 *
 * <p>rf258: the picked relic's box shows where its presses stand (client.ClientPresses): a hold filling its frame, a
 * kit's steps and window, a waiting aim mark (with a reticle where the mark lies).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CoreHudOverlay {
    private CoreHudOverlay() {}

    static final int SLOT = 22;         // relic icon box, the hotbar's height
    static final int BAR_H = 11;        // two bars stack to SLOT
    static final int GLYPH = 9;         // room for the small mana/stamina symbol
    static final int BAR_MAX = 76, BAR_MIN = 44;
    /** Left edge of the vanilla offhand slot, measured from the screen centre, plus a gap. */
    static final int HOTBAR_CLEAR = 91 + 29 + 4;

    // Mana: deep to bright blue. Stamina: amber to gold.
    static final int MANA_TOP = 0xFF6FB4FF, MANA_BOTTOM = 0xFF2A5FE0, MANA_TRAIL = 0xFFB9D8FF, MANA_EDGE = 0xFF9CCBFF;
    static final int STAM_TOP = 0xFFFFE07A, STAM_BOTTOM = 0xFFD9921E, STAM_TRAIL = 0xFFFFF0C4, STAM_EDGE = 0xFFFFEAA0;

    /** Eased fill and spent-trail fractions, [mana, stamina]. */
    private static final float[] shown = {-1, -1};
    private static final float[] trail = {-1, -1};
    private static long lastFrame;

    @SubscribeEvent
    public static void register(RegisterGuiOverlaysEvent event) {
        event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "spatial_core", CoreHudOverlay::render);
    }

    private static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = gui.getMinecraft();
        Player player = mc.player;
        if (player == null || mc.options.hideGui || !gui.shouldDrawSurvivalElements()) return;

        double maxMana = SpatialCore.max(player, ResourceKind.MANA);
        double maxStamina = SpatialCore.max(player, ResourceKind.STAMINA);
        boolean resourcesFull = ClientCoreState.mana >= maxMana - 0.01 && ClientCoreState.stamina >= maxStamina - 0.01;
        net.minecraft.world.effect.MobEffectInstance tox = player.getEffect(com.jams.relicforge.registry.AlchemyEffects.TOXICITY.get());
        if (!ClientCoreState.anyEquipped() && resourcesFull && tox == null) {
            shown[0] = shown[1] = trail[0] = trail[1] = -1;
            return;
        }

        long now = Util.getMillis();
        float dt = lastFrame == 0 ? 0 : Math.min(0.25f, (now - lastFrame) / 1000f);
        lastFrame = now;
        ease(0, fraction(ClientCoreState.mana, maxMana), dt);
        ease(1, fraction(ClientCoreState.stamina, maxStamina), dt);

        Layout l = layout(width, height, mc.options.renderDebug);
        int x = l.x + com.jams.relicforge.client.juice.JuiceClient.panelJolt(now), y = l.y; // rf442: a refused press shakes it

        int slot = ClientCoreState.selected;
        ItemStack stack = ClientCoreState.stack(slot);
        slotFrame(g, x, y);
        if (!stack.isEmpty()) {
            g.renderItem(stack, x + 3, y + 3);
            CastProfile profile = ClientCoreState.profile(slot);
            int cd = ClientCoreState.cooldown(slot);
            if (cd > 0 && profile != null && profile.cooldownTicks() > 0) {
                int h = (int) Math.ceil((SLOT - 4) * Math.min(1.0, cd / (double) profile.cooldownTicks()));
                g.fill(x + 2, y + SLOT - 2 - h, x + SLOT - 2, y + SLOT - 2, 0xA0000000);
            }
            // Charred by the Incinerator (step 8): the cell goes black, a few embers still in it.
            if (ClientCoreState.charred == slot) {
                g.fill(x + 2, y + 2, x + SLOT - 2, y + SLOT - 2, 0xD0100C0A);
                for (int e = 0; e < 4; e++) {
                    int ex = x + 4 + (int) ((e * 37 + now / 90) % (SLOT - 8)), ey = y + 4 + (int) ((e * 53 + now / 130) % (SLOT - 8));
                    g.fill(ex, ey, ex + 1, ey + 1, e % 2 == 0 ? 0xFFE8602A : 0xFFFFB446);
                }
            }
        }

        knot(g, x, y, slot);
        juice(g, x, y, slot, now);

        // rf258: a timed press, a kit's steps and an aim mark on the picked relic; each mark also where it lies.
        ClientPresses.drawSlot(g, x, y, SLOT, slot, partialTick, now);
        ClientPresses.drawMarks(g, slot, partialTick, now);

        siblings(g, mc.font, x, y, slot, now);

        int active = Long.bitCount(ClientCoreState.toggledMask) + (ClientCoreState.channeling >= 0 ? 1 : 0);
        for (int i = 0; i < active; i++) g.fill(x + 2 + i * 4, y - 4, x + 5 + i * 4, y - 1, 0xFF55FF77);

        int bx = x + SLOT + 2;
        long pulse = now / 250;
        // rf497: batched, as each unmanaged fill is its own draw call and the glyphs are drawn a pixel at a time.
        g.drawManaged(() -> {
            bar(g, mc.font, bx, y, l.barWidth, 0, ClientCoreState.mana, maxMana, MANA_TOP, MANA_BOTTOM, MANA_TRAIL, MANA_EDGE, pulse);
            bar(g, mc.font, bx, y + BAR_H, l.barWidth, 1, ClientCoreState.stamina, maxStamina, STAM_TOP, STAM_BOTTOM, STAM_TRAIL, STAM_EDGE, pulse);
        });
        for (int i = 0; i < 2; i++) { // rf442: the bar a press couldn't pay for flashes red
            float f = com.jams.relicforge.client.juice.JuiceClient.barRefused(i, now);
            if (f > 0) g.fill(bx + GLYPH, y + i * BAR_H, bx + GLYPH + l.barWidth, y + (i + 1) * BAR_H, ((int) (f * 170) << 24) | 0xE02020);
        }
        if (tox != null) toxicity(g, bx + GLYPH, y - 4, l.barWidth, com.jams.relicforge.core.alchemy.Toxicity.fromTicks(tox.getDuration()), pulse);
        boolean worn = com.jams.relicforge.client.shape.ClientShapes.ownWorn() != null;
        if (worn) biomass(g, bx + GLYPH, y + 2 * BAR_H + 1, l.barWidth);
        resources(g, mc, bx, y, l, width, height, tox != null, worn, pulse, dt);
    }

    /**
     * A Knotted relic (the Dragon's evolution, Nether/End step 8) shares its cell with its partner: the partner small in
     * the cell's corner on a cord-coloured patch, or a frayed grey cord there while the knot is slack.
     */
    private static void knot(GuiGraphics g, int x, int y, int seat) {
        RelicGenome mine = ClientCoreState.genome(seat);
        long seed = mine == null ? 0 : com.jams.relicforge.core.rank.Evolutions.partner(mine);
        if (seed == 0) return;
        int at = -1;
        for (int i = 0; i < SpatialCore.SEATS; i++) {
            RelicGenome o = ClientCoreState.genome(i);
            if (i != seat && o != null && o.seed() == seed) at = i;
        }
        int cx = x + SLOT - 11, cy = y + SLOT - 11;
        if (at < 0) {
            g.fill(cx + 4, cy + 6, cx + 9, cy + 7, 0xFF6A6460);
            g.fill(cx + 7, cy + 4, cx + 8, cy + 9, 0xFF6A6460);
            return;
        }
        g.fill(cx, cy, cx + 9, cy + 9, 0xC0402A1C);
        g.fill(cx - 1, cy + 4, cx, cy + 5, 0xFFC9A46A);
        g.pose().pushPose();
        g.pose().translate(cx + 0.5f, cy + 0.5f, 100);
        g.pose().scale(0.5f, 0.5f, 1);
        g.renderItem(ClientCoreState.stack(at), 0, 0);
        g.pose().popPose();
    }

    /**
     * rf442: the picked relic's slot answers back: a bright rim as it comes off cooldown, a red wash when pressed while it
     * cools, and an overcharge filling along its foot (gold, flashing white once full).
     */
    private static void juice(GuiGraphics g, int x, int y, int seat, long now) {
        float ready = com.jams.relicforge.client.juice.JuiceClient.readyGlow(seat, now);
        if (ready > 0) {
            int c = ((int) (ready * 255) << 24) | 0xFFFFFF;
            int grow = Math.round((1 - ready) * 2);
            g.fill(x - grow, y - grow, x + SLOT + grow, y - grow + 1, c);
            g.fill(x - grow, y + SLOT + grow - 1, x + SLOT + grow, y + SLOT + grow, c);
            g.fill(x - grow, y - grow, x - grow + 1, y + SLOT + grow, c);
            g.fill(x + SLOT + grow - 1, y - grow, x + SLOT + grow, y + SLOT + grow, c);
            g.fill(x + 2, y + 2, x + SLOT - 2, y + SLOT - 2, ((int) (ready * 90) << 24) | 0xFFFFFF);
        }
        float refused = com.jams.relicforge.client.juice.JuiceClient.slotRefused(now);
        if (refused > 0) g.fill(x + 2, y + 2, x + SLOT - 2, y + SLOT - 2, ((int) (refused * 120) << 24) | 0xE02020);
        float charge = com.jams.relicforge.client.juice.JuiceClient.chargeFill(seat, now);
        if (charge >= 0) {
            int w = Math.round((SLOT - 4) * charge);
            boolean full = charge >= 1;
            int c = full ? ((now / 120) % 2 == 0 ? 0xFFFFFFFF : 0xFFFFE07A) : 0xFFFFC040;
            g.fill(x + 2, y + SLOT - 4, x + SLOT - 2, y + SLOT - 2, 0xC0000000);
            g.fill(x + 2, y + SLOT - 4, x + 2 + w, y + SLOT - 2, c);
        }
    }

    // --- emblems (step 4) ---------------------------------------------------------------------------

    /** Until when the picked member's name shows over the relic panel (the Next in emblem key, or a pick in the fan). */
    private static long flashUntil;
    static final long FLASH_MS = 1600;

    /** Shows the picked member's name over the relic panel for a moment. */
    public static void flashPicked() {
        flashUntil = Util.getMillis() + FLASH_MS;
    }

    /**
     * The picked relic's siblings when it sits in an emblem: a column of pips down the left of its slot, one per member
     * in its rank's colour, the picked one lit; and, for a moment after a pick, its name and place over the slot.
     */
    private static void siblings(GuiGraphics g, Font font, int x, int y, int seat, long now) {
        int slot = com.jams.relicforge.core.emblem.Seats.slot(seat), k = ClientCoreState.members(slot);
        if (!ClientCoreState.isEmblem(slot) || k < 2) return;
        int picked = com.jams.relicforge.core.emblem.Seats.member(seat);
        int top = y + (SLOT - (k * 4 - 1)) / 2;
        g.fill(x - 5, top - 1, x - 1, top + k * 4, 0xC0120D09);
        for (int m = 0; m < k; m++) {
            var gm = ClientCoreState.genome(com.jams.relicforge.core.emblem.Seats.seat(slot, m));
            int c = 0xFF000000 | RankColours.of(gm, 0x8A7A60);
            if (m != picked) c = com.jams.relicforge.core.ui.ForgeFrame.mix(c, 0xFF000000, 0.55);
            g.fill(x - 4, top + m * 4, x - 2, top + m * 4 + 3, c);
            if (m == picked) g.fill(x - 5, top + m * 4, x - 4, top + m * 4 + 3, 0xFFFFF4D8);
        }
        if (now >= flashUntil) return;
        var genome = ClientCoreState.genome(seat);
        if (genome == null) return;
        float fade = Math.min(1, (flashUntil - now) / 400f);
        int alpha = Math.max(8, (int) (255 * fade));
        net.minecraft.network.chat.Component name = net.minecraft.network.chat.Component.literal(genome.name() + "  " + (picked + 1) + "/" + k);
        g.drawString(font, name, x, y - 12, alpha << 24 | RankColours.of(genome, 0xFFFFFF), true);
    }

    // --- data resources (rf238) -----------------------------------------------------------------------

    static final int STRIP_H = 9;
    private static final java.util.Map<String, Float> shownResource = new java.util.HashMap<>();

    /** The data resources in use, one strip each: over the bars (and toxicity), or under them (and Biomass) in the corner. */
    private static void resources(GuiGraphics g, Minecraft mc, int bx, int y, Layout l, int width, int height, boolean tox, boolean worn,
                                  long pulse, float dt) {
        Font font = mc.font;
        var held = ClientCoreState.resources();
        if (held.isEmpty()) {
            shownResource.clear();
            return;
        }
        var genome = ClientCoreState.genome(ClientCoreState.selected);
        var pool = com.jams.relicforge.RelicContent.pool();
        int k = 0;
        int above = y - (tox ? 5 : 0) - 1;
        boolean below = above - held.size() * (STRIP_H + 1) < 0;
        int under = y + 2 * BAR_H + (worn ? 5 : 0) + 1;
        // Strips beside the health number (left of the hearts) stop short of its plaque instead of running under it.
        int plaqueTop = VariantHealthOverlay.top(height), plaqueBottom = plaqueTop + VariantHealthOverlay.PLAQUE_H;
        int clearW = Math.max(20, Math.min(l.barWidth, VariantHealthOverlay.left(mc, width) - 2 - (bx + GLYPH)));
        for (var e : held.entrySet()) {
            String key = e.getKey();
            if (!com.jams.relicforge.core.resource.ResourceRules.shown(key, genome == null ? 0 : genome.seed(), genome != null)) continue;
            String id = com.jams.relicforge.core.resource.ResourceRules.idOf(key);
            var spec = pool.get(com.jams.relicforge.core.axis.AxisType.RESOURCE, id).map(com.jams.relicforge.core.axis.AxisEntry::resource).orElse(null);
            if (spec == null || spec.isEmpty()) continue;
            float target = fraction(e.getValue()[0], spec.max());
            float shown = shownResource.getOrDefault(key, target);
            shown += (target - shown) * (1 - (float) Math.exp(-12f * dt));
            if (Math.abs(target - shown) < 0.002f) shown = target;
            shownResource.put(key, shown);
            int sy = below ? under + k * (STRIP_H + 1) : above - (k + 1) * (STRIP_H + 1) + 1;
            boolean beside = !below && sy < plaqueBottom && sy + STRIP_H > plaqueTop;
            strip(g, font, bx, sy, beside ? clearW : l.barWidth, id, spec, e.getValue()[0], shown, e.getValue()[1] > 0, pulse);
            k++;
        }
    }

    private static void strip(GuiGraphics g, Font font, int x, int y, int w, String id, com.jams.relicforge.core.resource.ResourceSpec spec,
                              float value, float shown, boolean venting, long pulse) {
        int rgb = spec.color() >= 0 ? spec.color() : 0xB0B0B0;
        int top = 0xFF000000 | lighten(rgb, 0.35f), bottom = 0xFF000000 | darken(rgb, 0.25f);
        // The cap, with the resource's initial in its colour.
        g.fill(x, y, x + GLYPH + 1, y + STRIP_H, 0xFF0B0B10);
        g.fill(x + 1, y + 1, x + GLYPH, y + STRIP_H - 1, 0xE0181820);
        String name = net.minecraft.network.chat.Component.translatableWithFallback(
                com.jams.relicforge.core.resource.ResourceSpec.langKey(id), spec.displayName(id)).getString();
        String initial = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
        g.pose().pushPose();
        g.pose().translate(x + 1 + (GLYPH - 1 - font.width(initial) * 0.75f) / 2f, y + 2, 0);
        g.pose().scale(0.75f, 0.75f, 1);
        g.drawString(font, initial, 0, 0, 0xFF000000 | rgb, false);
        g.pose().popPose();

        int bx = x + GLYPH;
        boolean flash = venting && (pulse & 1) == 0;
        g.fill(bx, y, bx + w, y + STRIP_H, flash ? 0xFFE06020 : 0xFF0B0B10);
        int ix = bx + 1, iy = y + 1, iw = w - 2, ih = STRIP_H - 2;
        g.fill(ix, iy, ix + iw, iy + ih, 0xE0181820);
        if (spec.pips()) {
            int n = (int) spec.max();
            int whole = (int) Math.floor(value + 0.01);
            float part = value - whole;
            for (int i = 0; i < n; i++) {
                int px0 = ix + iw * i / n, px1 = ix + iw * (i + 1) / n - (i < n - 1 ? 1 : 0);
                if (i < whole) {
                    g.fillGradient(px0, iy, px1, iy + ih, top, bottom);
                    g.fill(px0, iy, px1, iy + 1, 0x60FFFFFF);
                } else if (i == whole && part > 0.01f) { // the next charge coming back
                    g.fill(px0, iy + ih - Math.max(1, Math.round(ih * part)), px1, iy + ih, (bottom & 0x00FFFFFF) | 0x90000000);
                }
            }
            return;
        }
        int fillW = Math.round(iw * shown);
        if (fillW > 0) {
            g.fillGradient(ix, iy, ix + fillW, iy + ih, top, bottom);
            g.fill(ix, iy, ix + fillW, iy + 1, 0x60FFFFFF);
            if (fillW < iw) g.fill(ix + fillW - 1, iy, ix + fillW, iy + ih, 0xFFFFFFFF);
        }
        String text = String.valueOf((int) Math.floor(Math.max(0, value) + 0.01));
        g.pose().pushPose();
        g.pose().translate(ix + iw - font.width(text) * 0.75f - 1, iy + 1, 0);
        g.pose().scale(0.75f, 0.75f, 1);
        g.drawString(font, text, 0, 0, 0xFFFFFFFF, true);
        g.pose().popPose();
    }

    private static int lighten(int rgb, float t) {
        int r = (rgb >> 16) & 255, gr = (rgb >> 8) & 255, b = rgb & 255;
        return ((int) (r + (255 - r) * t) << 16) | ((int) (gr + (255 - gr) * t) << 8) | (int) (b + (255 - b) * t);
    }

    private static int darken(int rgb, float t) {
        int r = (rgb >> 16) & 255, gr = (rgb >> 8) & 255, b = rgb & 255;
        return ((int) (r * (1 - t)) << 16) | ((int) (gr * (1 - t)) << 8) | (int) (b * (1 - t));
    }

    /** A metamorph's Biomass (rf122): a thin dark red strip under the bars while the relic is on. */
    private static void biomass(GuiGraphics g, int x, int y, int w) {
        double share = Math.min(1, com.jams.relicforge.client.shape.ClientShapes.biomass() / com.jams.relicforge.core.shape.ShapeRules.BIOMASS_MAX);
        g.fill(x - 1, y - 1, x + w + 1, y + 3, 0xC0180808);
        int fill = (int) Math.round(w * share);
        boolean apex = share >= com.jams.relicforge.core.shape.ShapeRules.APEX_BIOMASS / com.jams.relicforge.core.shape.ShapeRules.BIOMASS_MAX;
        g.fill(x, y, x + fill, y + 2, apex ? 0xFFC02424 : 0xFF7A1414);
        g.fill(x, y, x + fill, y + 1, 0x30FFFFFF);
    }

    /**
     * Alchemy's toxicity (rf108): a thin strip over the bars, green filling to the cap; past it the strip is full
     * and flashes red.
     */
    private static void toxicity(GuiGraphics g, int x, int y, int w, double tox, long pulse) {
        double share = Math.min(1, tox / com.jams.relicforge.core.alchemy.Toxicity.CAP);
        boolean over = com.jams.relicforge.core.alchemy.Toxicity.poisoned(tox);
        g.fill(x - 1, y - 1, x + w + 1, y + 3, 0xC0101810);
        int fill = (int) Math.round(w * share);
        int colour = over ? ((pulse & 1) == 0 ? 0xFFD03030 : 0xFF801818) : share > 0.75 ? 0xFFB8C030 : 0xFF6CB040;
        g.fill(x, y, x + fill, y + 2, colour);
        g.fill(x, y, x + fill, y + 1, 0x40FFFFFF);
    }

    /** Where the panel goes and how wide its bars are, for a scaled screen size. */
    record Layout(int x, int y, int barWidth) {}

    static Layout layout(int width, int height, boolean debugOpen) {
        int besideHotbar = width / 2 - HOTBAR_CLEAR - 4; // room between the screen edge and the offhand slot
        int barWidth = Math.min(BAR_MAX, besideHotbar - SLOT - 2 - GLYPH);
        if (barWidth >= BAR_MIN) {
            int panel = SLOT + 2 + GLYPH + barWidth;
            return new Layout(width / 2 - HOTBAR_CLEAR - panel, height - SLOT, barWidth);
        }
        // Too narrow: the top-left corner, dropped below the middle while the F3 text is up.
        return new Layout(4, debugOpen ? height / 2 : 8, BAR_MAX);
    }

    static float fraction(double value, double max) {
        double f = max > 0 ? value / max : 0;
        return Double.isFinite(f) ? (float) Math.max(0, Math.min(1, f)) : 0;
    }

    /** Fill catches up fast (rises a little slower than it drops); the spent trail lingers, then drains. */
    private static void ease(int i, float target, float dt) {
        if (shown[i] < 0) { shown[i] = trail[i] = target; return; }
        float rate = target < shown[i] ? 18f : 9f;
        shown[i] += (target - shown[i]) * (1 - (float) Math.exp(-rate * dt));
        if (Math.abs(target - shown[i]) < 0.001f) shown[i] = target;
        if (trail[i] < shown[i]) trail[i] = shown[i];
        else trail[i] = Math.max(shown[i], trail[i] - 0.45f * dt);
    }

    private static void slotFrame(GuiGraphics g, int x, int y) {
        g.fill(x, y, x + SLOT, y + SLOT, 0xFF0B0B10);
        g.fill(x + 1, y + 1, x + SLOT - 1, y + SLOT - 1, 0xFF6A5420);
        g.fill(x + 2, y + 2, x + SLOT - 2, y + SLOT - 2, 0xD0141218);
        g.fill(x + 1, y + 1, x + SLOT - 1, y + 2, 0xFFFFD24A);  // lit top edge
        g.fill(x + 1, y + 1, x + 2, y + SLOT - 1, 0xFFE0B040);  // lit left edge
    }

    private static void bar(GuiGraphics g, Font font, int x, int y, int w, int i, double value, double max,
                            int top, int bottom, int trailColour, int edge, long pulse) {
        // Symbol on a dark cap, then the framed bar.
        g.fill(x, y, x + GLYPH + 1, y + BAR_H, 0xFF0B0B10);
        g.fill(x + 1, y + 1, x + GLYPH, y + BAR_H - 1, 0xE0181820);
        if (i == 0) manaGlyph(g, x + 2, y + 2, top);
        else staminaGlyph(g, x + 2, y + 2, top);

        int bx = x + GLYPH;
        boolean low = shown[i] < 0.2f && (pulse & 1) == 0;
        g.fill(bx, y, bx + w, y + BAR_H, low ? 0xFFB02828 : 0xFF0B0B10);
        int ix = bx + 1, iy = y + 1, iw = w - 2, ih = BAR_H - 2;
        g.fill(ix, iy, ix + iw, iy + ih, 0xE0181820);

        int trailW = Math.round(iw * trail[i]);
        int fillW = Math.round(iw * shown[i]);
        if (trailW > fillW) g.fill(ix + fillW, iy, ix + trailW, iy + ih, trailColour & 0xB0FFFFFF);
        if (fillW > 0) {
            g.fillGradient(ix, iy, ix + fillW, iy + ih, top, bottom);
            g.fill(ix, iy, ix + fillW, iy + 1, edge);                       // highlight
            g.fill(ix, iy + ih - 1, ix + fillW, iy + ih, 0x40000000);       // underside
            if (fillW < iw) g.fill(ix + fillW - 1, iy, ix + fillW, iy + ih, 0xFFFFFFFF); // leading edge
        }
        // Quarter ticks so a glance reads the level even without the numbers.
        for (int q = 1; q < 4; q++) {
            int tx = ix + iw * q / 4;
            g.fill(tx, iy + ih - 2, tx + 1, iy + ih, 0x60000000);
        }

        String text = label(value, max, font, iw - 2);
        int tw = font.width(text);
        if (tw <= iw - 2) {
            g.drawString(font, text, ix + (iw - tw) / 2 + 1, iy + 1, 0xFFFFFFFF, true);
        } else { // very large pools on a narrow bar: shrink to fit rather than spill out
            float s = (iw - 2) / (float) tw;
            g.pose().pushPose();
            g.pose().translate(ix + 1, iy + 1 + (8 - 8 * s) / 2, 0);
            g.pose().scale(s, s, 1);
            g.drawString(font, text, 0, 0, 0xFFFFFFFF, true);
            g.pose().popPose();
        }
    }

    /** "current / max", tightened to "current/max" when the bar is narrow. Current rounds down. */
    static String label(double value, double max, Font font, int room) {
        int cur = (int) Math.floor(Math.max(0, value) + 0.01);
        int cap = (int) Math.round(Math.max(0, max));
        String wide = cur + " / " + cap;
        return font == null || font.width(wide) <= room ? wide : cur + "/" + cap;
    }

    // 5x7 pixel symbols: a mana crystal and a stamina bolt.
    private static final String[] MANA_ICON = {"..#..", ".###.", "##.##", "#####", "##.##", ".###.", "..#.."};
    private static final String[] STAMINA_ICON = {"...##", "..##.", ".##..", "#####", "..##.", ".##..", "##..."};

    private static void manaGlyph(GuiGraphics g, int x, int y, int colour) { glyph(g, x, y, MANA_ICON, colour); }
    private static void staminaGlyph(GuiGraphics g, int x, int y, int colour) { glyph(g, x, y, STAMINA_ICON, colour); }

    private static void glyph(GuiGraphics g, int x, int y, String[] rows, int colour) {
        for (int r = 0; r < rows.length; r++)
            for (int c = 0; c < rows[r].length(); c++)
                if (rows[r].charAt(c) == '#') g.fill(x + c, y + r, x + c + 1, y + r + 1, colour);
    }
}
