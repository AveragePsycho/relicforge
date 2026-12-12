package com.jams.relicforge.client.workshop;

import com.jams.relicforge.client.guide.GuiCanvas;
import com.jams.relicforge.core.assembly.Gesture;
import com.jams.relicforge.core.assembly.SeatGame;
import com.jams.relicforge.core.workshop.Fitting;
import com.jams.relicforge.core.workshop.view.AssemblyView;
import com.jams.relicforge.item.FittingItem;
import com.jams.relicforge.network.AssemblyActionPacket;
import com.jams.relicforge.network.AssemblyViewPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.artifact.ArtifactNbt;
import com.jams.relicforge.core.assembly.FitAnchors;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.resources.model.BakedModel;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Instrument family. Assemblies step 3: the Assembly Bench, full screen. The piece in hand stands in the middle (drag to turn it): the same
 * model the smith holds. Its slots are cards round it; click one to see the parts that fit down the left, from the
 * pack and the room's Parts Racks, and hover one to see its ghost on the numbers. Click a part to seat it: its gesture
 * rings the slot on the piece (thread and wind: hold and circle; press and buckle: hold, let go at the stop; pin, set
 * and peen: click as the level crosses the middle). Click a chosen card again to re-seat its part, right-click it to
 * take the part off (only with a vise). Everything here is drawn from what the server last sent (AssemblyViewPacket).
 */
public class AssemblyBenchScreen extends Screen {
    private AssemblyViewPacket view;
    private int selected;
    private double yaw = -25, yawVel = 0;
    private boolean dragging;
    private double lastX;
    private int ticks;
    private double lastSeat = Double.NaN;

    /** A gesture under way: the slot, the part's ref ("" to re-seat what's there), the log so far. */
    private Gesture gesture;
    private int seatIndex = -1;
    private String seatSlot = "", seatRef = "";
    private long seatSeed;
    private final List<SeatGame.Sample> log = new ArrayList<>();
    private double turned, lastAngle = Double.NaN;
    private int held, taps;
    private boolean wasDown, started, crossed;
    private ItemStack seating = ItemStack.EMPTY;

    private AssemblyBenchScreen(AssemblyViewPacket view) {
        super(Component.translatable("block.relicforge.fitters_bench"));
        this.view = view;
    }

    public static void show(AssemblyViewPacket msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof AssemblyBenchScreen s && s.view.pos().equals(msg.pos())) {
            s.view = msg;
            s.selected = Math.min(s.selected, Math.max(0, msg.slots().size() - 1));
        } else {
            mc.setScreen(new AssemblyBenchScreen(msg));
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private ItemStack piece() {
        var p = Minecraft.getInstance().player;
        return p == null ? ItemStack.EMPTY : p.getItemInHand(view.offhand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
    }

    private String slotId() {
        return selected < view.slots().size() ? view.slots().get(selected).id() : "";
    }

    private List<AssemblyViewPacket.Cand> cands() {
        List<AssemblyViewPacket.Cand> out = new ArrayList<>();
        for (AssemblyViewPacket.Cand c : view.cands()) if (c.slot().equals(slotId())) out.add(c);
        return out;
    }

    private static boolean in(int[] b, double mx, double my) {
        return mx >= b[0] && mx < b[0] + b[2] && my >= b[1] && my < b[1] + b[3];
    }

    private int cardAt(double mx, double my) {
        int n = view.slots().size();
        for (int i = 0; i < n; i++) if (in(AssemblyView.card(width, height, i, n), mx, my)) return i;
        return -1;
    }

    private int candAt(double mx, double my, int count) {
        for (int i = 0; i < Math.min(count, AssemblyView.candRows(width, height)); i++) {
            if (in(AssemblyView.candRow(width, height, i), mx, my)) return i;
        }
        return -1;
    }

    /** Where each slot sits on the piece, on screen: its anchor on the kind's model, turned as the piece is drawn. */
    private List<double[]> hotspots() {
        List<double[]> out = new ArrayList<>();
        int n = view.slots().size();
        String kind = kind();
        var gun = com.jams.relicforge.client.gun.GunModels.of(piece());
        for (int i = 0; i < n; i++) {
            String id = view.slots().get(i).id();
            // a frame (gun, sprayer) knows where each of its parts sits on its own composed model
            double[] a = pose == null ? null : gun != null ? gun.slotAt.get(id) : kind == null ? null : FitAnchors.of(kind, id);
            out.add(a == null ? AssemblyView.spread(width, height, i, n) : project(pose, a[0] / 16, a[1] / 16, a[2] / 16));
        }
        return out;
    }

    /** The piece's kind id when its model is drawn from its fittings (FitAnchors.KINDS), else null. */
    @javax.annotation.Nullable
    private String kind() {
        String id = ArtifactNbt.fromStack(piece()).map(g -> g.kind().id()).orElse(null);
        return id != null && FitAnchors.KINDS.contains(id) ? id : null;
    }

    /** The matrix the piece's model is drawn with this frame (its FIXED transform and centring included), or null. */
    @javax.annotation.Nullable
    private Matrix4f pose;

    private static double[] project(Matrix4f m, double x, double y, double z) {
        Vector4f v = new Vector4f((float) x, (float) y, (float) z, 1).mul(m);
        return new double[]{v.x(), v.y()};
    }

    private double[] gaugeCentre() {
        List<double[]> h = hotspots();
        return seatIndex >= 0 && seatIndex < h.size() ? h.get(seatIndex) : AssemblyView.spread(width, height, 0, 1);
    }

    // --- drawing -------------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        renderBackground(g);
        GuiCanvas canvas = new GuiCanvas(g, mx, my, 1);
        AssemblyView.backdrop(canvas, width, height);
        AssemblyView.stand(canvas, width, height);
        drawPiece(g, pt);
        List<AssemblyViewPacket.Cand> cands = cands();
        int hoverSlot = gesture == null ? cardAt(mx, my) : -1;
        int hoverCand = gesture == null ? candAt(mx, my, cands.size()) : -1;
        List<AssemblyView.Slot> slots = new ArrayList<>();
        for (int i = 0; i < view.slots().size(); i++) {
            AssemblyViewPacket.Slot s = view.slots().get(i);
            slots.add(new AssemblyView.Slot(s.label(), s.filled().isEmpty() ? null : s.filled().getHoverName().getString(), s.seat(), s.depth(),
                    i == selected, i == hoverSlot, s.locked()));
        }
        List<AssemblyView.Cand> rows = new ArrayList<>();
        Set<String> racks = new HashSet<>();
        for (AssemblyViewPacket.Cand c : view.cands()) {
            if (c.ref().startsWith("rack:")) racks.add(c.ref().substring(0, c.ref().lastIndexOf(':')));
        }
        for (int i = 0; i < cands.size(); i++) {
            AssemblyViewPacket.Cand c = cands.get(i);
            rows.add(new AssemblyView.Cand(c.item().getHoverName().getString(), sub(c.item()), c.fits(), i == hoverCand));
        }
        List<AssemblyView.Bar> bars = new ArrayList<>();
        for (int i = 0; i < view.stats().size(); i++) {
            AssemblyViewPacket.Stat st = view.stats().get(i);
            double ghost = hoverCand >= 0 && i < cands.get(hoverCand).ghost().size() ? cands.get(hoverCand).ghost().get(i) : Double.NaN;
            bars.add(new AssemblyView.Bar(st.key(), st.value(), ghost, st.max()));
        }
        List<AssemblyView.Line> record = new ArrayList<>();
        for (AssemblyViewPacket.Line l : view.record()) record.add(new AssemblyView.Line(l.key(), l.share()));
        AssemblyView.Seating st = gesture == null ? null
                : new AssemblyView.Seating(gesture, seatSeed, log.size(), turned, wasDown, held, taps, crossed);
        String fitsFor = selected < view.slots().size() ? view.slots().get(selected).label() : null;
        String source = racks.isEmpty() ? Component.translatable("screen.relicforge.bench.source.pack").getString()
                : Component.translatable("screen.relicforge.bench.source.racks", racks.size()).getString();
        double strain = view.has(AssemblyViewPacket.GAUGE) ? Math.min(1.05, view.strain() / Math.max(1e-6, view.budget())) : Double.NaN;
        AssemblyView.State state = new AssemblyView.State(piece().getHoverName().getString(), record, fitsFor, rows, source, slots, bars,
                view.has(AssemblyViewPacket.BUTT), strain, lastSeat, st);
        AssemblyView.draw(canvas, width, height, state, hotspots(), gesture == null ? null : gaugeCentre(), ticks + pt);
        // the parts' icons: in the cards and in the rows on offer
        for (int i = 0; i < view.slots().size(); i++) {
            ItemStack f = view.slots().get(i).filled();
            int[] b = AssemblyView.card(width, height, i, view.slots().size());
            if (!f.isEmpty()) g.renderItem(f, b[0] + 4, b[1] + 4);
        }
        for (int i = 0; i < Math.min(cands.size(), AssemblyView.candRows(width, height)); i++) {
            int[] r = AssemblyView.candRow(width, height, i);
            g.renderItem(cands.get(i).item(), r[0] + 3, r[1] + 3);
        }
        if (gesture != null && !seating.isEmpty()) {
            // the part rides in to its place on the piece as the gesture goes on
            double[] c = gaugeCentre();
            g.renderItem(seating, (int) c[0] - 8, (int) c[1] - 8);
        }
        if (gesture == null) {
            if (hoverCand >= 0) g.renderTooltip(font, cands.get(hoverCand).item(), mx, my);
            else if (hoverSlot >= 0 && !view.slots().get(hoverSlot).filled().isEmpty())
                g.renderTooltip(font, view.slots().get(hoverSlot).filled(), mx, my);
        }
    }

    /** A part's second line: the material it's made of, when it's a fitting. */
    private static String sub(ItemStack stack) {
        Fitting f = FittingItem.read(stack);
        if (f == null) {
            // a component: its shape (a long barrel, a drum feed)
            com.jams.relicforge.core.assembly.Part p = com.jams.relicforge.item.ComponentItem.read(stack);
            return p == null || p.variant().isEmpty() ? null
                    : Component.translatable("assembly.relicforge.variant." + p.kind().id() + "." + p.variant()).getString();
        }
        return f.material().isEmpty() ? null : FittingItem.material(f.material()).getString();
    }

    /**
     * The piece itself on its stand: the real item model, turned, sized so its kind's whole length fits the stage
     * (the bounds FitAnchors gives; a head before the Soul Font is drawn at a fixed size).
     */
    private void drawPiece(GuiGraphics g, float pt) {
        ItemStack stack = piece();
        pose = null;
        if (stack.isEmpty()) return;
        int[] a = AssemblyView.pieceArea(width, height);
        Minecraft mc = Minecraft.getInstance();
        BakedModel model = ComposedModels.resolved(stack);
        float turn = (float) (yaw + (dragging ? 0 : yawVel * pt));
        // First at unit size, to measure the piece as it's turned now; then scaled and centred into the stage.
        var gun = com.jams.relicforge.client.gun.GunModels.of(stack);
        double[] b = gun != null ? gun.extent() : FitAnchors.bounds(String.valueOf(kind()));
        // A long piece (a blade, a haft) is laid level in the vise, its business end to the right.
        float lay = b != null && b[4] - b[1] > 1.5 * (b[3] - b[0]) ? -135 : 0;
        PoseStack probe = new PoseStack();
        place(probe, model, 0, 0, 1, turn, lay);
        float size = Math.min(a[2], a[3]) * 0.78f;
        double cxo = 0, cyo = 0;
        if (b != null) {
            double x0 = 1e9, x1 = -1e9, y0 = 1e9, y1 = -1e9;
            for (int i = 0; i < 8; i++) {
                double[] p = project(probe.last().pose(), b[(i & 1) == 0 ? 0 : 3] / 16, b[(i & 2) == 0 ? 1 : 4] / 16, b[(i & 4) == 0 ? 2 : 5] / 16);
                x0 = Math.min(x0, p[0]); x1 = Math.max(x1, p[0]); y0 = Math.min(y0, p[1]); y1 = Math.max(y1, p[1]);
            }
            size = (float) Math.min(a[2] * 0.92 / Math.max(1e-3, x1 - x0), a[3] * 0.95 / Math.max(1e-3, y1 - y0));
            cxo = (x0 + x1) / 2 * size;
            cyo = (y0 + y1) / 2 * size;
        }
        double cx = a[0] + a[2] / 2.0 - cxo, cy = a[1] + a[3] / 2.0 - cyo;
        PoseStack at = new PoseStack();
        at.last().pose().set(g.pose().last().pose());
        place(at, model, cx, cy, size, turn, lay);
        pose = new Matrix4f(at.last().pose());
        var gp = g.pose();
        gp.pushPose();
        gp.translate(cx, cy, 150);
        gp.scale(size, -size, size);
        gp.mulPose(Axis.XP.rotationDegrees(-18));
        gp.mulPose(Axis.YP.rotationDegrees(turn));
        gp.mulPose(Axis.ZP.rotationDegrees(lay));
        Lighting.setupFor3DItems();
        mc.getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, net.minecraft.client.renderer.LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY, gp, g.bufferSource(), mc.level, 0);
        g.flush();
        Lighting.setupForFlatItems();
        gp.popPose();
    }

    /** The piece's pose as renderStatic will make it: placed, turned, then its model's FIXED transform and centring. */
    private static void place(PoseStack p, BakedModel model, double x, double y, float size, float turn, float lay) {
        p.translate(x, y, 150);
        p.scale(size, -size, size);
        p.mulPose(Axis.XP.rotationDegrees(-18));
        p.mulPose(Axis.YP.rotationDegrees(turn));
        p.mulPose(Axis.ZP.rotationDegrees(lay));
        model.getTransforms().getTransform(ItemDisplayContext.FIXED).apply(false, p);
        p.translate(-0.5f, -0.5f, -0.5f);
    }

    // --- input ---------------------------------------------------------------------------------------

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (gesture != null) return true; // the gesture reads the button itself
        int s = cardAt(mx, my);
        if (s >= 0) {
            AssemblyViewPacket.Slot slot = view.slots().get(s);
            if (button == 1 && !slot.filled().isEmpty() && view.has(AssemblyViewPacket.VISE)) {
                send("take", slot.id(), "", List.of());
                click(0.7f);
            } else if (button == 0 && s == selected && !slot.filled().isEmpty()) {
                begin(s, slot.id(), "", slot.filled(), gestureOf(slot));
            } else if (button == 0) {
                selected = s;
                click(1.2f);
            }
            return true;
        }
        List<AssemblyViewPacket.Cand> cands = cands();
        int c = candAt(mx, my, cands.size());
        if (c >= 0 && button == 0 && selected < view.slots().size()) {
            AssemblyViewPacket.Cand cd = cands.get(c);
            AssemblyViewPacket.Slot slot = view.slots().get(selected);
            if (!cd.fits() || slot.locked()) {
                click(0.5f); // it doesn't slide on
                return true;
            }
            begin(selected, slot.id(), cd.ref(), cd.item(), gestureOf(slot));
            return true;
        }
        if (in(AssemblyView.pieceArea(width, height), mx, my)) {
            dragging = true;
            lastX = mx;
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    private static Gesture gestureOf(AssemblyViewPacket.Slot slot) {
        return Gesture.valueOf(slot.gesture().toUpperCase(Locale.ROOT));
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging) {
            yaw += (mx - lastX) * 1.5;
            yawVel = (mx - lastX) * 0.5;
            lastX = mx;
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = false;
        return super.mouseReleased(mx, my, button);
    }

    private void begin(int index, String slot, String ref, ItemStack item, Gesture g) {
        gesture = g;
        seatIndex = index;
        seatSlot = slot;
        seatRef = ref;
        seatSeed = view.seed();
        seating = item.copy();
        log.clear();
        turned = 0;
        lastAngle = Double.NaN;
        held = taps = 0;
        wasDown = started = crossed = false;
        click(1.0f);
    }

    @Override
    public void tick() {
        ticks++;
        var p = Minecraft.getInstance().player;
        if (p == null || p.distanceToSqr(Vec3.atCenterOf(view.pos())) > 64) {
            onClose();
            return;
        }
        if (!dragging) {
            yaw += yawVel;
            yawVel *= 0.85; // a flick turns it, then it settles where it's left
        }
        if (gesture != null) sample();
    }

    /** One tick of the gesture: the mouse's turn around the gauge and the button, as the server will replay it. */
    private void sample() {
        Minecraft mc = Minecraft.getInstance();
        double scale = mc.getWindow().getGuiScale();
        double mx = mc.mouseHandler.xpos() / scale, my = mc.mouseHandler.ypos() / scale;
        boolean down = GLFW.glfwGetMouseButton(mc.getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        double[] c = gaugeCentre();
        double a = Math.atan2(my - c[1], mx - c[0]);
        double d = Double.isNaN(lastAngle) ? 0 : a - lastAngle;
        while (d > Math.PI) d -= 2 * Math.PI;
        while (d < -Math.PI) d += 2 * Math.PI;
        lastAngle = a;
        int turn = (int) Math.round(d * 100);
        log.add(new SeatGame.Sample(turn, down));
        boolean done = false;
        switch (gesture) {
            case THREAD, WIND -> {
                if (down) {
                    started = true;
                    turned += Math.abs(turn / 100.0);
                    if (gesture == Gesture.THREAD && Math.abs(turn / 100.0) > SeatGame.CROSS * view.window()) crossed = true;
                    if (log.size() % 4 == 0) click(1.4f + (float) Math.min(0.5, turned / 20));
                } else if (started) done = true;
            }
            case PRESS, BUCKLE -> {
                if (down) {
                    started = true;
                    held++;
                } else if (started) done = true;
            }
            case PIN, SET, PEEN -> {
                if (down && !wasDown) {
                    taps++;
                    click(gesture == Gesture.PEEN ? 0.9f : 1.3f);
                    if (taps >= (gesture == Gesture.PEEN ? 3 : 1)) done = true;
                }
            }
        }
        wasDown = down;
        if (done || log.size() >= SeatGame.TICKS) finish();
    }

    private void finish() {
        List<Integer> enc = new ArrayList<>();
        for (SeatGame.Sample s : log) enc.add(s.encode());
        // The meter reads the same replay the server runs, so it shows the seat as soon as the hand lets go.
        lastSeat = SeatGame.replay(gesture, seatSeed, view.window(), log).score();
        send(seatRef.isEmpty() ? "reseat" : "seat", seatSlot, seatRef, enc);
        gesture = null;
        seatIndex = -1;
        seating = ItemStack.EMPTY;
    }

    private void send(String op, String slot, String ref, List<Integer> log) {
        ModNetwork.CHANNEL.sendToServer(new AssemblyActionPacket(view.pos(), op, slot, ref, log));
    }

    private void click(float pitch) {
        com.jams.relicforge.client.UiSounds.click(pitch, 0.25f);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (gesture != null && key == GLFW.GLFW_KEY_ESCAPE) {
            gesture = null; // let go of the part: nothing is seated
            seatIndex = -1;
            seating = ItemStack.EMPTY;
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void removed() {
        send("close", "", "", List.of());
    }
}
