package com.jams.relicforge.client.rune;

import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.rune.Hex;
import com.jams.relicforge.core.rune.Slate;
import com.jams.relicforge.core.rune.Stroke;
import com.jams.relicforge.rune.BodyArray;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/**
 * Runes carved into bodies, drawn on the body (armour and flesh awling). On armour they're engraved: a dark
 * cut line with a bright lip, holding the focus's colour as deep as the piece's charge, on the helmet's brow,
 * the breastplate, the leggings' thigh and the boot. In flesh they're scars: a raw dark line between raised
 * pink welts, with a low ember of blood in them. Both flare when the array fires. A humanoid's runes sit on its
 * model parts (they follow its pose); any other creature's scars sit on its flank.
 */
public class BodyRuneLayer<T extends LivingEntity, M extends EntityModel<T>> extends RenderLayer<T, M> {
    private static final RenderType LINES = RenderType.entityCutoutNoCull(RelicRenderTypes.WHITE);
    /** Pixel, in blocks. */
    private static final float PX = 1 / 16f;
    /** Half a line's width and its lips', as a share of the decal's side. */
    private static final float HALF = 0.026f, LIP = 0.018f;
    private static final int BLOOD = 0xB01818;
    /** Armour slots, feet to head, as the server numbers a body's arrays (rune.BodyArrays). */
    private static final EquipmentSlot[] ARMOUR = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};

    public BodyRuneLayer(RenderLayerParent<T, M> parent) {
        super(parent);
    }

    /** A square on a model part's surface: its centre, the directions u (to the viewer's right) and v (down) run, and its side. */
    private record Decal(float cx, float cy, float cz, Vector3f u, Vector3f v, Vector3f n, float side) {}

    // Humanoid placements, in pixels on the part (the front of a humanoid model faces -z, y runs down).
    private static final Vector3f RIGHT = new Vector3f(1, 0, 0), DOWN = new Vector3f(0, 1, 0), FRONT = new Vector3f(0, 0, -1);
    private static final Decal CHEST_SCAR = front(0, 4.6f, -2.05f, 6.4f);
    private static final Decal HELM = front(0, -6.6f, -5.3f, 4.2f), BREAST = front(0, 4.4f, -3.4f, 7f),
            THIGH = front(0, 3.6f, -2.85f, 3.6f), BOOT = front(0, 9.4f, -3.35f, 3.2f);

    private static Decal front(float x, float y, float z, float side) {
        return new Decal(x * PX, y * PX, z * PX, RIGHT, DOWN, FRONT, side * PX);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, T e, float limbSwing, float limbSwingAmount, float partial,
                       float age, float netHeadYaw, float headPitch) {
        if (e.isInvisible()) return;
        ClientBodyRunes.Flesh flesh = ClientBodyRunes.anyFlesh() ? ClientBodyRunes.flesh(e.getId()) : null;
        M model = getParentModel();
        HumanoidModel<?> humanoid = model instanceof HumanoidModel<?> h ? h : null;
        boolean armour = false;
        if (humanoid != null) for (EquipmentSlot s : ARMOUR) armour |= tag(e.getItemBySlot(s)) != null;
        if (flesh == null && !armour) return;
        float now = e.level().getGameTime() + partial;
        VertexConsumer vc = buffers.getBuffer(LINES);

        if (flesh != null) {
            float flare = ClientBodyRunes.flare(e.getId(), 4, now);
            int glow = flesh.color() == 0 ? BLOOD : mix(BLOOD, flesh.color(), 0.45f);
            if (humanoid != null) {
                pose.pushPose();
                humanoid.body.translateAndRotate(pose);
                scars(vc, pose, light, CHEST_SCAR, flesh.strokes(), glow, 0.3f + 0.7f * flare);
                pose.popPose();
            } else {
                scars(vc, pose, light, flank(e), flesh.strokes(), glow, 0.3f + 0.7f * flare);
            }
        }
        if (armour) {
            for (int i = 0; i < 4; i++) {
                CompoundTag t = tag(e.getItemBySlot(ARMOUR[i]));
                if (t == null) continue;
                List<Stroke> strokes = ClientBodyRunes.worn(t);
                if (strokes.isEmpty()) continue;
                ModelPart part = switch (i) {
                    case 0 -> humanoid.leftLeg;
                    case 1 -> humanoid.rightLeg;
                    case 2 -> humanoid.body;
                    default -> humanoid.head;
                };
                Decal d = switch (i) {
                    case 0 -> BOOT;
                    case 1 -> THIGH;
                    case 2 -> BREAST;
                    default -> HELM;
                };
                pose.pushPose();
                part.translateAndRotate(pose);
                engraving(vc, pose, light, d, strokes, t.getInt("Color"), ClientBodyRunes.fill(t), ClientBodyRunes.flare(e.getId(), i, now));
                pose.popPose();
            }
        }
    }

    private static CompoundTag tag(ItemStack stack) {
        return stack.isEmpty() || !(stack.getItem() instanceof ArmorItem) ? null : stack.getTagElement(BodyArray.TAG);
    }

    /**
     * A creature's flank, in the model space a layer draws in (y down from 1.501 blocks above its feet; its left
     * side at +x): a square on its side, about the middle of its body.
     */
    private static Decal flank(LivingEntity e) {
        float w = e.getBbWidth(), h = e.getBbHeight();
        float side = Math.min(0.75f, Math.min(h * 0.5f, w * 0.85f));
        return new Decal(w / 2 + 0.02f, 1.501f - h * 0.55f, 0, new Vector3f(0, 0, 1), DOWN, new Vector3f(1, 0, 0), side);
    }

    /** Scars: raised welts either side of a raw dark line, an ember of blood in it. */
    private static void scars(VertexConsumer vc, PoseStack pose, int light, Decal d, List<Stroke> strokes, int glow, float bright) {
        segments(vc, pose, d, strokes, -HALF - LIP * 1.4f, HALF + LIP * 1.4f, 0.0025f, 0xC97A70, light, 1f);
        segments(vc, pose, d, strokes, -HALF, HALF, 0.005f, 0x3A0A0A, light, 1f);
        segments(vc, pose, d, strokes, -HALF * 0.45f, HALF * 0.45f, 0.0075f, mix(0x3A0A0A, glow, bright), LightTexture.FULL_BRIGHT, 1f);
    }

    /** Engraved lines: a bright lip, a dark cut, and the focus's colour in as much of it as the charge fills. */
    private static void engraving(VertexConsumer vc, PoseStack pose, int light, Decal d, List<Stroke> strokes, int color, float fill, float flare) {
        segments(vc, pose, d, strokes, -HALF - LIP, HALF + LIP, 0.0025f, 0xE8E4D8, light, 1f);
        segments(vc, pose, d, strokes, -HALF, HALF, 0.005f, 0x1C1A1E, light, 1f);
        int c = color == 0 ? 0x9FC4E8 : color;
        float lit = Math.max(fill, flare);
        if (lit > 0.001f) segments(vc, pose, d, strokes, -HALF * 0.6f, HALF * 0.6f, 0.0075f, mix(mix(0x1C1A1E, c, 0.75f), 0xFFFFFF, flare * 0.5f),
                LightTexture.FULL_BRIGHT, lit);
    }

    /**
     * Each stroke as bands from {@code w0} to {@code w1} across its line, {@code lift} off the surface; only the first
     * {@code share} of the runes' length (in the order cut) when filling.
     */
    private static void segments(VertexConsumer vc, PoseStack pose, Decal d, List<Stroke> strokes, float w0, float w1, float lift, int rgb,
                                 int light, float share) {
        double total = 0;
        if (share < 1) for (Stroke s : strokes) total += length(s);
        double left = share >= 1 ? Double.MAX_VALUE : total * share;
        Matrix4f m = pose.last().pose();
        Matrix3f nm = pose.last().normal();
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        for (Stroke s : strokes) {
            List<Hex> pts = s.points();
            for (int i = 0; i + 1 < pts.size() && left > 0; i++) {
                double[] a = Slate.uv(pts.get(i)), c = Slate.uv(pts.get(i + 1));
                double len = Math.hypot(c[0] - a[0], c[1] - a[1]);
                if (len < 1e-6) continue;
                double t = Math.min(1, left / len);
                left -= len;
                double du = (c[0] - a[0]) / len, dv = (c[1] - a[1]) / len, pu = -dv, pv = du;
                double ext = (w1 - w0) * 0.5;
                double[] a0 = {a[0] - du * ext, a[1] - dv * ext};
                double[] b0 = {a[0] + (c[0] - a[0]) * t + du * ext * t, a[1] + (c[1] - a[1]) * t + dv * ext * t};
                double[][] quad = {
                        {a0[0] + pu * w0, a0[1] + pv * w0}, {b0[0] + pu * w0, b0[1] + pv * w0},
                        {b0[0] + pu * w1, b0[1] + pv * w1}, {a0[0] + pu * w1, a0[1] + pv * w1}};
                for (double[] q : quad) {
                    float u = (float) ((q[0] - 0.5) * d.side()), v = (float) ((q[1] - 0.5) * d.side());
                    float x = d.cx() + d.u().x * u + d.v().x * v + d.n().x * lift;
                    float y = d.cy() + d.u().y * u + d.v().y * v + d.n().y * lift;
                    float z = d.cz() + d.u().z * u + d.v().z * v + d.n().z * lift;
                    vc.vertex(m, x, y, z).color(r, g, b, 255).uv(0.5f, 0.5f).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                            .normal(nm, d.n().x, d.n().y, d.n().z).endVertex();
                }
            }
        }
    }

    private static double length(Stroke s) {
        double n = 0;
        for (int i = 0; i + 1 < s.points().size(); i++) {
            double[] a = Slate.uv(s.points().get(i)), b = Slate.uv(s.points().get(i + 1));
            n += Math.hypot(b[0] - a[0], b[1] - a[1]);
        }
        return n;
    }

    private static int mix(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        int r = (int) (((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
        int g = (int) (((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
        int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
        return r << 16 | g << 8 | bl;
    }
}
