package com.jams.relicforge.client;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.ui.StackCellArt;
import com.jams.relicforge.core.ui.StackEntry;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The stack display (rf71): what is stacking on you, as a row of framed glyphs above the relic panel,
 * and on other creatures, floating over their heads. Look straight at a creature and its row opens
 * into a list with names and counts.
 *
 * <p>Each cell ({@link StackCellArt}) is the relic panel's 22px slot: a gold frame for a blessing, a crimson
 * one for anything harmful, the effect's glyph in its element's colours, a segmented bar of stacks along
 * the bottom (a white notch where a payoff fires), the count, and a shade that creeps down from the top
 * as its timer runs out. A full stack waiting to be spent pulses.
 *
 * <p>Creatures are placed by projecting their heads with the frame's own camera matrices (captured in
 * {@link RenderLevelStageEvent}), so the cells are drawn as crisp GUI pixels at any distance.
 */
public final class StackHud {
    private StackHud() {}

    static final int CELL = StackCellArt.CELL, GAP = 2, PER_ROW = 6;
    /** How long a newly gained effect's name shows over your row (ms). */
    static final long NAME_MS = 2600;

    /** A creature's head on screen this frame. */
    record Spot(int entityId, float x, float y, double distance) {}

    private static final List<Spot> SPOTS = new ArrayList<>();
    /** Creatures the player can see (refreshed every few ticks, so a wall hides their stacks). */
    private static final Set<Integer> VISIBLE = new HashSet<>();

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModBus {
        private ModBus() {}

        @SubscribeEvent
        public static void register(RegisterGuiOverlaysEvent event) {
            event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "relic_stacks", StackHud::render);
        }
    }

    @Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
    public static final class ForgeBus {
        private ForgeBus() {}

        @SubscribeEvent
        public static void clientTick(TickEvent.ClientTickEvent event) {
            Minecraft mc = Minecraft.getInstance();
            if (event.phase != TickEvent.Phase.END || mc.level == null || mc.player == null) return;
            if (mc.level.getGameTime() % 40 == 0) ClientStacks.prune();
            if (mc.level.getGameTime() % 4 != 0) return;
            VISIBLE.clear();
            double range = ClientConfig.creatureStackRange();
            for (int id : ClientStacks.all().keySet()) {
                Entity e = mc.level.getEntity(id);
                if (e instanceof LivingEntity l && l != mc.player && l.isAlive() && l.distanceToSqr(mc.player) <= range * range
                        && !l.isInvisibleTo(mc.player) && mc.player.hasLineOfSight(l)) {
                    VISIBLE.add(id);
                }
            }
        }

        /** Where each afflicted creature's head is on screen, with this frame's camera. */
        @SubscribeEvent
        public static void renderLevel(RenderLevelStageEvent event) {
            if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
            SPOTS.clear();
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || VISIBLE.isEmpty() || !ClientConfig.showCreatureStacks()) return;
            Vec3 cam = event.getCamera().getPosition();
            Matrix4f view = event.getPoseStack().last().pose();
            Matrix4f projection = event.getProjectionMatrix();
            float pt = event.getPartialTick();
            int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
            for (int id : VISIBLE) {
                if (!(mc.level.getEntity(id) instanceof LivingEntity e)) continue;
                double x = Mth.lerp(pt, e.xo, e.getX());
                double y = Mth.lerp(pt, e.yo, e.getY()) + e.getBbHeight() + (e.shouldShowName() ? 0.75 : 0.45);
                double z = Mth.lerp(pt, e.zo, e.getZ());
                Vector4f v = new Vector4f((float) (x - cam.x), (float) (y - cam.y), (float) (z - cam.z), 1f);
                v.mul(view);
                v.mul(projection);
                if (v.w() <= 0.1f) continue; // behind the camera
                float nx = v.x() / v.w(), ny = v.y() / v.w();
                if (Math.abs(nx) > 1.2f || Math.abs(ny) > 1.2f) continue;
                SPOTS.add(new Spot(id, (nx * 0.5f + 0.5f) * w, (0.5f - ny * 0.5f) * h, Math.sqrt(e.distanceToSqr(cam))));
            }
            SPOTS.sort(Comparator.comparingDouble(Spot::distance).reversed()); // far first, so near ones draw on top
        }

        @SubscribeEvent
        public static void loggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
            ClientStacks.clear();
            SPOTS.clear();
            VISIBLE.clear();
        }
    }

    // --- drawing ---------------------------------------------------------------------------------

    private static void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = gui.getMinecraft();
        Player player = mc.player;
        if (player == null || mc.level == null || mc.options.hideGui) return;
        long now = mc.level.getGameTime();
        long ms = Util.getMillis();
        if (ClientConfig.showCreatureStacks()) creatures(mc, g, now, partialTick, ms);
        if (ClientConfig.showOwnStacks() && !player.isSpectator()) own(mc, g, width, height, now, partialTick, ms);
    }

    /** Your row, above the relic panel (or under it when the panel sits in the corner). */
    private static void own(Minecraft mc, GuiGraphics g, int width, int height, long now, float pt, long ms) {
        List<ClientStacks.Row> rows = ClientStacks.rows(mc.player.getId());
        if (rows.isEmpty()) return;
        // While chat is open it fills the bottom-left, where this row sits: give the lines to the chat.
        if (mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen) return;
        CoreHudOverlay.Layout l = CoreHudOverlay.layout(width, height, mc.options.renderDebug);
        boolean corner = l.y() != height - CELL; // the panel moved to the top-left corner
        // Above the panel the row stops short of the health number beside the hearts (fewer cells a line, more lines).
        int perRow = PER_ROW;
        if (!corner) perRow = Mth.clamp((VariantHealthOverlay.left(mc, width) - 2 - l.x() + GAP) / (CELL + GAP), 3, PER_ROW);
        int lines = (rows.size() + perRow - 1) / perRow;
        // Above the panel: clear of its toggle pips; rows stack upward. In the corner: below it.
        int top = corner ? l.y() + CELL + 4 : l.y() - 6 - lines * (CELL + GAP);
        ClientStacks.Row newest = null;
        int newestX = 0, newestY = 0;
        for (int i = 0; i < rows.size(); i++) {
            ClientStacks.Row r = rows.get(i);
            int x = l.x() + (i % perRow) * (CELL + GAP);
            int y = top + (i / perRow) * (CELL + GAP);
            cell(g, mc.font, x, y, r, now, pt, ms);
            if (ms - r.firstSeen < NAME_MS && (newest == null || r.firstSeen > newest.firstSeen)) {
                newest = r;
                newestX = x;
                newestY = y;
            }
        }
        // The name of what you just gained, fading out.
        if (newest != null) {
            long age = ms - newest.firstSeen;
            int alpha = age < NAME_MS - 600 ? 255 : (int) (255 * (NAME_MS - age) / 600.0);
            if (alpha > 8) {
                Component name = name(newest.entry);
                int ty = corner ? top + lines * (CELL + GAP) + 2 : top - 11;
                int tx = Math.max(2, Math.min(width - mc.font.width(name) - 2, newestX));
                g.drawString(mc.font, name, tx, ty, (alpha << 24) | (newest.entry.kind().harmful() ? 0xFF9AC0 : 0xFFE08A), true);
            }
        }
    }

    /** Rows over creatures' heads; the one you're looking at opens into a list. */
    private static void creatures(Minecraft mc, GuiGraphics g, long now, float pt, long ms) {
        if (SPOTS.isEmpty()) return;
        Entity aimed = mc.crosshairPickEntity;
        for (Spot s : SPOTS) {
            List<ClientStacks.Row> rows = ClientStacks.rows(s.entityId());
            if (rows.isEmpty()) continue;
            if (aimed != null && aimed.getId() == s.entityId()) {
                list(mc, g, s, rows, now, pt, ms);
                continue;
            }
            float scale = Mth.clamp(7f / (float) s.distance(), 0.45f, 0.8f);
            int n = Math.min(rows.size(), PER_ROW);
            int rowW = n * (CELL + GAP) - GAP;
            int lines = (rows.size() + PER_ROW - 1) / PER_ROW;
            g.pose().pushPose();
            g.pose().translate(s.x(), s.y(), 0);
            g.pose().scale(scale, scale, 1);
            for (int i = 0; i < rows.size(); i++) {
                int x = -rowW / 2 + (i % PER_ROW) * (CELL + GAP);
                int y = -lines * (CELL + GAP) + (i / PER_ROW) * (CELL + GAP);
                cell(g, mc.font, x, y, rows.get(i), now, pt, ms);
            }
            g.pose().popPose();
        }
    }

    /** The detailed list for the creature you're looking at: cell, name and count per line. */
    private static void list(Minecraft mc, GuiGraphics g, Spot s, List<ClientStacks.Row> rows, long now, float pt, long ms) {
        Font font = mc.font;
        List<Component> labels = new ArrayList<>(rows.size());
        int textW = 0;
        for (ClientStacks.Row r : rows) {
            Component c = label(r.entry);
            labels.add(c);
            textW = Math.max(textW, font.width(c));
        }
        int lineH = CELL + 1;
        int w = CELL + 4 + textW, h = rows.size() * lineH - 1;
        float scale = Mth.clamp(9f / (float) s.distance(), 0.6f, 0.85f);
        g.pose().pushPose();
        g.pose().translate(s.x(), s.y(), 0);
        g.pose().scale(scale, scale, 1);
        int x0 = -w / 2, y0 = -h - 2;
        // On a walnut plaque like the other HUD labels, its top line crimson if anything on it is harmful, else gold.
        boolean harmful = rows.stream().anyMatch(r -> r.entry.kind().harmful());
        com.jams.relicforge.core.ui.ForgeFrame.plaque(g::fill, x0 - 4, y0 - 5, w + 8, h + 8, harmful ? 0xC0304A : 0xE0B040);
        for (int i = 0; i < rows.size(); i++) {
            ClientStacks.Row r = rows.get(i);
            int y = y0 + i * lineH;
            cell(g, font, x0, y, r, now, pt, ms);
            int colour = r.entry.ready() ? 0xFFFFD24A : r.entry.kind().harmful() ? 0xFFFFD0E0 : 0xFFFFF0C0;
            g.drawString(font, labels.get(i), x0 + CELL + 4, y + (CELL - 8) / 2, colour, true);
        }
        g.pose().popPose();
    }

    /** One framed cell at (x, y), {@link #CELL} square, with its count. */
    static void cell(GuiGraphics g, Font font, int x, int y, ClientStacks.Row row, long now, float pt, long ms) {
        StackEntry e = row.entry;
        boolean pulse = e.ready() && ((ms - row.readySince) / 250) % 2 == 0;
        // rf497: one batch, not a flush per pixel (an unmanaged GuiGraphics.fill draws at once; a cell is ~40 of them).
        g.drawManaged(() -> StackCellArt.draw(g::fill, x, y, e, row.timeLeft(now, pt), pulse));
        if (e.stacked()) {
            String count = Integer.toString(e.stacks());
            g.drawString(font, count, StackCellArt.countX(x) - font.width(count), y + StackCellArt.COUNT_Y,
                    e.ready() ? StackCellArt.COUNT_READY : StackCellArt.COUNT, true);
        }
    }

    /** Its name, or for a state without one, what the state is called. */
    static Component name(StackEntry e) {
        if (e.kind() == StackEntry.Kind.STATUS || e.kind() == StackEntry.Kind.HEX) return status(e.name());
        if (!e.name().isEmpty()) return Component.literal(e.name());
        return Component.translatable("stack.relicforge." + e.kind().name().toLowerCase(java.util.Locale.ROOT));
    }

    /** A lasting status's name (rf258, core.ui.LastingStatus): its lang line, with its arguments run together. */
    static Component status(String text) {
        java.util.List<String> parts = com.jams.relicforge.core.ui.LastingStatus.parts(text);
        if (parts.size() == 1) return Component.translatableWithFallback(parts.get(0), com.jams.relicforge.core.ui.LastingStatus.fallback(parts.get(0)));
        net.minecraft.network.chat.MutableComponent args = Component.empty();
        for (int i = 1; i < parts.size(); i++) {
            if (i > 1) args.append(", ");
            String key = com.jams.relicforge.core.ui.LastingStatus.key(parts.get(i));
            args.append(key == null ? Component.literal(parts.get(i))
                    : Component.translatableWithFallback(key, com.jams.relicforge.core.ui.LastingStatus.fallback(key)));
        }
        return Component.translatable(parts.get(0), args);
    }

    /** Name plus "stacks/max" (and "ready" when a full stack waits to be spent). */
    static Component label(StackEntry e) {
        Component name = name(e);
        if (!e.stacked()) return name;
        Component count = Component.literal("  " + e.stacks() + "/" + e.max());
        Component out = Component.empty().append(name).append(count);
        return e.ready() ? Component.empty().append(out).append(Component.translatable("stack.relicforge.ready")) : out;
    }
}
