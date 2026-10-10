package com.jams.relicforge.client.blight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.blight.Anatomy;
import com.jams.relicforge.core.blight.Strain;
import com.jams.relicforge.core.blight.works.Rendering;
import com.jams.relicforge.entity.BlightRendering;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * A creature taken apart over a Siphon's bore (rf219, the Works design section 6 "Rendering"): its own model, read part
 * by part ({@link ModelAnatomy}, so modded creatures work too) and held at rest, its skin Salvaged, lifted, opened out
 * along its seams like an exploded diagram (each piece moved straight out from the middle, further the further out it
 * sits), a thread of light holding each piece from above, then the pieces filed down into the bore one at a time:
 * limbs and the rest first, then the head, the body last ({@link Rendering}).
 */
public class RenderingRenderer extends EntityRenderer<BlightRendering> {
    /** Each part's piece: which part it moves with (a layer goes with what it covers), its direction out, and the order they leave. */
    private record Plan(int[] order, int[] owner, Vector3f[] dir, float[] dist) {}

    private static final Map<Integer, LivingEntity> DUMMIES = new HashMap<>();
    private static final Set<String> BROKEN = new HashSet<>();
    private static final Map<ModelAnatomy, Plan> PLANS = new WeakHashMap<>();

    public RenderingRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    @Override
    public ResourceLocation getTextureLocation(BlightRendering e) {
        return RelicRenderTypes.WHITE;
    }

    @Override
    @SuppressWarnings({"rawtypes", "unchecked"})
    public void render(BlightRendering e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        LivingEntity d = dummy(e);
        if (d == null) return;
        EntityRenderer r = entityRenderDispatcher.getRenderer(d);
        if (!(r instanceof LivingEntityRenderer<?, ?> lr)) return;
        EntityModel<?> model = lr.getModel();
        ModelAnatomy ma = ModelAnatomy.of(model);
        if (ma == null) return;
        ResourceLocation skin;
        try {
            skin = r.getTextureLocation(d);
        } catch (Throwable t) {
            BROKEN.add(e.kind());
            return;
        }
        BlightTextures.Pair tex = skin == null ? null : BlightTextures.get(skin, Strain.SALVAGED);
        Plan plan = PLANS.computeIfAbsent(ma, RenderingRenderer::plan);
        int n = plan.order.length;
        e.pieces = n;
        double t = e.age(partial);
        int c = e.colour();
        float gr = ((c >> 16) & 255) / 255f, gg = ((c >> 8) & 255) / 255f, gb = (c & 255) / 255f;
        float open = (float) Rendering.open(t);

        pose.pushPose();
        pose.translate(0, Rendering.lift(t) * Rendering.LIFT, 0);
        pose.mulPose(Axis.YP.rotationDegrees((float) (t * 0.35) + Math.floorMod(e.getId() * 37, 360)));
        float k = Math.min(1f, 1.8f / Math.max(0.3f, d.getBbHeight()));
        pose.scale(k, k, k);
        pose.scale(-1, -1, 1);
        pose.translate(0, -1.501, 0);
        pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
        Anatomy a = ma.anatomy;
        RenderType[] passes = tex == null ? new RenderType[]{RenderType.entityCutoutNoCull(skin)}
                : new RenderType[]{RenderType.entityCutoutNoCull(skin), RenderType.entityCutoutNoCull(tex.rot()), RenderType.eyes(tex.seams())};
        List<Runnable> threads = new ArrayList<>();
        for (int pass = 0; pass < passes.length; pass++) {
            boolean seams = pass == 2;
            VertexConsumer vc = buffers.getBuffer(passes[pass]);
            for (int j = 0; j < a.parts.size(); j++) {
                int i = plan.owner[j];
                if (i < 0) continue;
                int rank = rank(plan, i);
                double gone = Rendering.gone(t, rank, n);
                if (gone >= 1 || !ma.parts.get(j).visible) continue;
                double[] ctr = a.centre(i);
                float out = (float) Rendering.spread(plan.dist[i]) * open;
                Vector3f o = new Vector3f(plan.dir[i]).mul(out).add(0, (float) (gone * 20), 0);
                float sc = (float) (1 - gone);
                pose.pushPose();
                pose.translate(o.x, o.y, o.z);
                pose.translate((float) ctr[0], (float) ctr[1], (float) ctr[2]);
                pose.scale(sc, sc, sc);
                pose.translate((float) -ctr[0], (float) -ctr[1], (float) -ctr[2]);
                pose.mulPoseMatrix(BlightDraw.matrix(a.frames[j]));
                pose.scale(16, 16, 16);
                try {
                    for (ModelPart.Cube cube : ModelAnatomy.cubes(ma.parts.get(j))) {
                        cube.compile(pose.last(), vc, seams ? 0xF000F0 : light, OverlayTexture.NO_OVERLAY,
                                seams ? gr : 1, seams ? gg : 1, seams ? gb : 1, 1);
                    }
                } catch (IllegalAccessException ex) {
                    // unreadable: drawn without it
                }
                pose.popPose();
                if (pass == 0 && i == j && open > 0.05f) {
                    Vector3f to = new Vector3f((float) ctr[0], (float) ctr[1], (float) ctr[2]).add(o);
                    threads.add(() -> BlightDraw.thread(pose, buffers.getBuffer(RenderType.eyes(RelicRenderTypes.WHITE)),
                            new Vector3f(to.x * 0.3f, (float) a.ground - 56, to.z * 0.3f), to, 0.25f, gr, gg, gb, 0xF000F0, OverlayTexture.NO_OVERLAY));
                }
            }
        }
        for (Runnable th : threads) th.run();
        pose.popPose();
    }

    private static int rank(Plan p, int part) {
        for (int k = 0; k < p.order.length; k++) if (p.order[k] == part) return k;
        return 0;
    }

    /** Pieces of a model: every part with cubes that isn't a layer over another; their direction out from the middle. */
    private static Plan plan(ModelAnatomy ma) {
        Anatomy a = ma.anatomy;
        int n = a.parts.size();
        int[] owner = new int[n];
        for (int j = 0; j < n; j++) owner[j] = a.bounds[j] == null ? -1 : j;
        for (int i = 0; i < n; i++) for (int j : a.twins[i]) if (owner[i] == i) owner[j] = i;
        double[] lo = {1e9, 1e9, 1e9}, hi = {-1e9, -1e9, -1e9};
        for (int j = 0; j < n; j++) {
            if (a.bounds[j] == null) continue;
            for (int q = 0; q < 3; q++) {
                lo[q] = Math.min(lo[q], a.bounds[j][q]);
                hi[q] = Math.max(hi[q], a.bounds[j][q + 3]);
            }
        }
        Vector3f mid = new Vector3f((float) (lo[0] + hi[0]) / 2, (float) (lo[1] + hi[1]) / 2, (float) (lo[2] + hi[2]) / 2);
        Vector3f[] dir = new Vector3f[n];
        float[] dist = new float[n];
        List<Integer> pieces = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            dir[i] = new Vector3f();
            if (owner[i] != i) continue;
            pieces.add(i);
            double[] c = a.centre(i);
            Vector3f v = new Vector3f((float) c[0], (float) c[1], (float) c[2]).sub(mid);
            dist[i] = v.length();
            if (dist[i] > 0.5f) dir[i] = v.normalize();
            else if (a.under(i, a.head)) dir[i] = new Vector3f(0, -1, 0);
        }
        // Limbs and the rest first (outermost first), then the head, the body last.
        pieces.sort((x, y) -> {
            int rx = x == a.body ? 2 : a.under(x, a.head) ? 1 : 0, ry = y == a.body ? 2 : a.under(y, a.head) ? 1 : 0;
            return rx != ry ? Integer.compare(rx, ry) : Float.compare(dist[y], dist[x]);
        });
        return new Plan(pieces.stream().mapToInt(Integer::intValue).toArray(), owner, dir, dist);
    }

    private static LivingEntity dummy(BlightRendering e) {
        String kind = e.kind();
        if (kind.isEmpty() || BROKEN.contains(kind)) return null;
        LivingEntity d = DUMMIES.get(e.getId());
        if (d != null) return d;
        try {
            if ("player".equals(kind)) {
                CompoundTag who = e.who();
                if (!(e.level() instanceof ClientLevel cl)) return null;
                RemotePlayer p = new RemotePlayer(cl, new GameProfile(who.hasUUID("Id") ? who.getUUID("Id") : java.util.UUID.randomUUID(), who.getString("Name")));
                ListTag armour = who.getList("Armour", Tag.TAG_COMPOUND);
                EquipmentSlot[] slots = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};
                for (int i = 0; i < Math.min(4, armour.size()); i++) p.setItemSlot(slots[i], ItemStack.of(armour.getCompound(i)));
                d = p;
            } else {
                Entity made = EntityType.byString(kind).map(t -> t.create(e.level())).orElse(null);
                if (!(made instanceof LivingEntity le)) {
                    BROKEN.add(kind);
                    return null;
                }
                for (EquipmentSlot s : EquipmentSlot.values()) le.setItemSlot(s, ItemStack.EMPTY);
                d = le;
            }
        } catch (Throwable t) {
            RelicForge.LOGGER.debug("Blight: can't render {} apart: {}", kind, t.toString());
            BROKEN.add(kind);
            return null;
        }
        if (DUMMIES.size() > 64) DUMMIES.clear();
        DUMMIES.put(e.getId(), d);
        return d;
    }
}
