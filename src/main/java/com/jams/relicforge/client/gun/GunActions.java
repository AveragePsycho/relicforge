package com.jams.relicforge.client.gun;

import com.jams.relicforge.core.assembly.GunRules;
import com.jams.relicforge.core.assembly.GunState;
import com.jams.relicforge.gun.GunService;
import com.jams.relicforge.workshop.Frames;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.annotation.Nullable;

/**
 * A Lockwork gun's moving parts in first person (Jams 2026-12-12, from the approved mockups in mockups/actions/): the bolt
 * carrier runs back in its port on every semi, burst or auto shot and stays locked back when the gun runs dry until a
 * reload's release; a bolt is lifted, drawn and driven home on a rack; a pump's forend runs back and forward after each
 * shot; a jam shows the spent case caught upright in the port, and R racks the charging handle to throw it.
 *
 * <p>Distances are in model pixels (GunModels: a gun unit is half a pixel); times in ticks.
 */
public final class GunActions {
    private GunActions() {}

    /** Where every moving part is this frame. */
    record Pose(float carrier, float bolt, float lift, float charger, float forend, boolean caseShown,
                float boltHand, float chargerHand) {}

    static final float BOLT_TRAVEL = 2.0f, CHARGER_TRAVEL = 2.0f, FOREND_TRAVEL = 1.75f;
    /** How far the carrier closes up its port: on a shot, and held back on an empty gun. */
    static final float CYCLE = 0.8f, LOCKED = 0.85f;
    /** A pump works itself this many ticks after a shot, over {@link #PUMP_TICKS}. */
    static final float PUMP_DELAY = 3, PUMP_TICKS = 9;

    static Pose pose(Player player, ItemStack stack, GunModels.GunModel g, float pt) {
        Minecraft mc = Minecraft.getInstance();
        long now = mc.level == null ? 0 : mc.level.getGameTime();
        double shot = GunClient.since(player.getId(), 0, now) + pt;
        double rack = GunClient.since(player.getId(), 1, now) + pt;
        float rackTicks = rackTicks(stack);
        float tr = (float) (rack / rackTicks);
        boolean racking = tr >= 0 && tr < 1;
        GunState st = GunService.state(stack);
        float carrier = 0, bolt = 0, lift = 0, charger = 0, forend = 0, boltHand = 0, chargerHand = 0;
        boolean caseShown = st.jammed;
        switch (g.lockKind) {
            case "semi", "burst", "auto" -> {
                carrier = cycle(shot / 3.0);
                if (st.rounds <= 0 && !st.jammed) {
                    // run dry: the carrier stays back until the reload's release slaps it home
                    float r = GunModels.reloadProgress(stack, pt);
                    float hold = r >= 0 ? 1 - seg(r, 0.85f, 0.89f) : 1;
                    carrier = Math.max(carrier, LOCKED * hold);
                }
                if (racking) {
                    float pull = seg(tr, 0.15f, 0.4f) - seg(tr, 0.5f, 0.58f);
                    charger = CHARGER_TRAVEL * pull;
                    carrier = Math.max(carrier, LOCKED * pull);
                    caseShown = tr < 0.32f;
                    chargerHand = seg(tr, 0, 0.14f) * (1 - seg(tr, 0.7f, 0.95f));
                }
            }
            case "pump" -> {
                double t = racking ? tr : (shot - PUMP_DELAY) / PUMP_TICKS;
                if (t >= 0 && t <= 1) {
                    float u = (float) t;
                    float back = seg(u, 0.1f, 0.4f) - seg(u, 0.55f, 0.85f);
                    forend = FOREND_TRAVEL * back;
                    carrier = CYCLE * back;
                    if (racking && u < 0.3f) caseShown = true;
                }
            }
            case "bolt" -> {
                if (racking) {
                    lift = seg(tr, 0.05f, 0.25f) - seg(tr, 0.75f, 0.95f);
                    bolt = BOLT_TRAVEL * (seg(tr, 0.3f, 0.5f) - seg(tr, 0.55f, 0.72f));
                    boltHand = seg(tr, 0, 0.1f) * (1 - seg(tr, 0.9f, 1));
                }
            }
            default -> {
            }
        }
        return new Pose(carrier, bolt, lift, charger, forend, caseShown, boltHand, chargerHand);
    }

    /** Ticks a rack takes on this gun (the profile's own, or the rules' default). */
    static float rackTicks(ItemStack stack) {
        var p = Frames.profile(stack);
        int t = p == null ? 0 : p.getInt("rack");
        return t > 0 ? t : GunRules.RACK;
    }

    /** A semi/auto carrier's run on a shot: back fast, home a little slower, over {@code u} 0..1. */
    private static float cycle(double u) {
        if (u < 0 || u > 1) return 0;
        return (float) (u < 0.35 ? CYCLE * u / 0.35 : CYCLE * (1 - (u - 0.35) / 0.65));
    }

    static float seg(double t, float a, float b) {
        float u = Mth.clamp((float) ((t - a) / (b - a)), 0, 1);
        return u * u * (3 - 2 * u);
    }

    /** Draws the moving parts where {@code pose} has them, in the gun's first-person pose {@code m}. */
    static void draw(PoseStack ps, MultiBufferSource buffers, int light, ItemStack stack, GunModels.GunModel g, Matrix4f m, Pose pose) {
        if (g.moving.isEmpty()) return;
        double s = g.scale();
        var vc = buffers.getBuffer(Sheets.cutoutBlockSheet());
        GunModels.Moving boltPart = find(g, "bolt");
        for (GunModels.Moving mv : g.moving) {
            if (mv.role().equals("case") && !pose.caseShown()) continue;
            ps.pushPose();
            ps.mulPoseMatrix(m);
            ps.mulPose(Axis.YP.rotationDegrees(90));
            ps.scale((float) (s * 16), (float) (s * 16), (float) (s * 16));
            ps.translate(-g.hold[0] / 16, -g.hold[1] / 16, -g.hold[2] / 16);
            var b = mv.box();
            switch (mv.role()) {
                case "carrier" -> {
                    // closes up toward the port's back edge, so the dark port opens ahead of it
                    float rear = (float) b.min[0] / 16;
                    ps.translate(rear, 0, 0);
                    ps.scale(Math.max(0.05f, 1 - pose.carrier()), 1, 1);
                    ps.translate(-rear, 0, 0);
                }
                case "bolt" -> ps.translate(-pose.bolt() / 16, 0, 0);
                case "handle" -> {
                    ps.translate(-pose.bolt() / 16, 0, 0);
                    double[] pv = pivot(boltPart, b);
                    ps.translate(0, pv[0] / 16, pv[1] / 16);
                    ps.mulPose(Axis.XP.rotationDegrees(-75 * pose.lift()));
                    ps.translate(0, -pv[0] / 16, -pv[1] / 16);
                }
                case "charger" -> ps.translate(-pose.charger() / 16, 0, 0);
                case "forend" -> ps.translate(-pose.forend() / 16, 0, 0);
                default -> {
                }
            }
            for (BakedQuad q : mv.quads()) {
                int c = q.isTinted() ? GunModels.tint(stack, q.getTintIndex()) : -1;
                float red = (c >> 16 & 255) / 255f, green = (c >> 8 & 255) / 255f, blue = (c & 255) / 255f;
                vc.putBulkData(ps.last(), q, red, green, blue, light, OverlayTexture.NO_OVERLAY);
            }
            ps.popPose();
        }
    }

    /** The handle turns about the bolt's line: its middle height, at the frame's side. {y, z} in model pixels. */
    private static double[] pivot(@Nullable GunModels.Moving bolt, GunModels.Bounds handle) {
        if (bolt == null) return new double[]{(handle.min[1] + handle.max[1]) / 2, handle.min[2]};
        return new double[]{(bolt.box().min[1] + bolt.box().max[1]) / 2, bolt.box().min[2]};
    }

    @Nullable
    static GunModels.Moving find(GunModels.GunModel g, String role) {
        for (GunModels.Moving mv : g.moving) if (mv.role().equals(role)) return mv;
        return null;
    }

    /**
     * Where the off hand goes for a rack this frame (first-person pose space), or null: on the bolt's knob as it's worked,
     * or on the charging handle's T. {@code w} (out) is how far it has gone there.
     */
    @Nullable
    static Vector3f hand(GunModels.GunModel g, Matrix4f m, Pose pose, float[] w) {
        if (pose.boltHand() > 0) {
            GunModels.Moving h = find(g, "handle");
            if (h == null) return null;
            var b = h.box();
            double[] pv = pivot(find(g, "bolt"), b);
            double y = (b.min[1] + b.max[1]) / 2 - pv[0], z = b.max[2] - 0.3 - pv[1];
            double a = Math.toRadians(-75 * pose.lift());
            double y2 = y * Math.cos(a) - z * Math.sin(a), z2 = y * Math.sin(a) + z * Math.cos(a);
            w[0] = pose.boltHand();
            return g.firstPerson(m, new double[]{(b.min[0] + b.max[0]) / 2 - pose.bolt(), pv[0] + y2 - 0.6, pv[1] + z2});
        }
        if (pose.chargerHand() > 0) {
            GunModels.Moving c = find(g, "charger");
            if (c == null) return null;
            var b = c.box();
            w[0] = pose.chargerHand();
            // Jams 2026-12-15 shot: a hand on the T's middle sent the off arm up through the gun. The off hand takes the
            // T's wing on its own side, the fist just outside the receiver's left face, so the arm stays outside the gun.
            double out = 0.07 / Math.max(1e-4, g.scale());
            return g.firstPerson(m, new double[]{b.min[0] + 0.2 - pose.charger(), b.max[1] - 0.2, b.min[2] - out});
        }
        return null;
    }

    /** A pump's forend carries the off hand with it: how far back, in model pixels. */
    static float handBack(GunModels.GunModel g, Pose pose) {
        return g.lockKind.equals("pump") ? pose.forend() : 0;
    }
}
