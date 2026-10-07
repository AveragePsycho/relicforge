package com.jams.relicforge.client.form;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.RelicRenderTypes;
import com.jams.relicforge.core.form.ArcBody;
import com.jams.relicforge.core.form.BodyFrame;
import com.jams.relicforge.core.form.FormBody;
import com.jams.relicforge.core.form.FormWorld;
import com.jams.relicforge.core.form.VeilForm;
import com.jams.relicforge.core.visual.VisualProfile;
import com.jams.relicforge.form.FormShapes;
import com.jams.relicforge.network.FormFxPacket;
import com.jams.relicforge.network.FormPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Intangible forms on the client (rf87). Each player in a form gets a {@link FormBody} simulated every
 * tick from where their body is; the player model isn't drawn and the form's cloth, gas, arcs or
 * tablets are drawn instead, lit by the world. In first person you see your own form round you (the
 * parts at your head are left out) and no hands. A blow that passes through pushes the form aside;
 * a lightning zip draws its bolt. The thought form hovers your own player over the ground.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientForms {
    private ClientForms() {}

    private static final class Entry {
        final VeilForm form;
        final long seed;
        final FormBody body;
        BodyFrame last;

        Entry(VeilForm form, long seed, FormBody body) {
            this.form = form;
            this.seed = seed;
            this.body = body;
        }
    }

    private static final Map<Integer, Entry> FORMS = new HashMap<>();
    /** Bodies still coming apart (or leaving their burns and trails) after their player left the form. */
    private static final Map<Integer, Entry> FADING = new HashMap<>();

    static final RenderType LIT = RelicRenderTypes.GLASSY;
    static final RenderType GLOW = RelicRenderTypes.additive(RelicRenderTypes.WHITE);
    static final RenderType PUFF = RenderType.entityTranslucent(RelicForge.id("textures/particle/puff_0.png"));

    public static void apply(FormPacket msg) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        Entry had = FORMS.remove(msg.entityId());
        if (msg.form() < 0 || msg.form() >= VeilForm.ALL.size()) {
            if (had != null) {
                had.body.leave();
                FADING.put(msg.entityId(), had);
            }
            FormShapes.setClient(msg.entityId(), null);
        } else {
            VeilForm form = VeilForm.ALL.get(msg.form());
            if (had != null && had.form == form && had.seed == msg.seed()) {
                FORMS.put(msg.entityId(), had);
            } else {
                if (had != null) {
                    had.body.leave();
                    FADING.put(msg.entityId(), had);
                }
                String element = msg.elements().isEmpty() ? "" : msg.elements().get(0);
                VisualProfile look = VisualProfile.of(msg.seed(), msg.elements(), "veil", msg.rarity());
                FORMS.put(msg.entityId(), new Entry(form, msg.seed(),
                        FormBody.of(form, element, msg.seed() ^ msg.entityId(), look.primary(), look.secondary(), look.highlight())));
            }
            FormShapes.setClient(msg.entityId(), form);
        }
        Entity e = level.getEntity(msg.entityId());
        if (e != null) e.refreshDimensions();
    }

    public static void event(FormFxPacket msg) {
        Entry e = FORMS.get(msg.entityId());
        if (e == null) return;
        if (msg.kind() == FormFxPacket.MISS) e.body.impulse(new double[]{msg.x(), msg.y(), msg.z()}, 1.0);
        else if (msg.kind() == FormFxPacket.ZIP && e.body instanceof ArcBody arcs) {
            ClientLevel level = Minecraft.getInstance().level;
            if (level != null) arcs.zip(new double[]{msg.x(), msg.y(), msg.z()}, new double[]{msg.x2(), msg.y2(), msg.z2()}, world(level));
        }
    }

    /** Whether the player is drawn as a form right now (not while it's coming apart). */
    public static boolean inForm(Entity e) {
        return FORMS.containsKey(e.getId());
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) return;
        FORMS.clear();
        FADING.clear();
        FormShapes.clearClient();
    }

    // --- simulation ----------------------------------------------------------------------------

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            FORMS.clear();
            FADING.clear();
            return;
        }
        if (mc.isPaused() || (FORMS.isEmpty() && FADING.isEmpty())) return;
        FormWorld world = world(mc.level);
        tickAll(mc.level, FORMS, world, false);
        tickAll(mc.level, FADING, world, true);
        Entry own = mc.player == null ? null : FORMS.get(mc.player.getId());
        if (own != null && own.form == VeilForm.THOUGHT) hover(mc.player, world);
    }

    private static void tickAll(ClientLevel level, Map<Integer, Entry> map, FormWorld world, boolean fading) {
        Iterator<Map.Entry<Integer, Entry>> it = map.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            Entry f = entry.getValue();
            Entity e = level.getEntity(entry.getKey());
            if (e instanceof Player p && p.isAlive()) f.last = frame(p);
            else if (!fading) {
                // Out of sight or dead: let it come apart where it was.
                f.body.leave();
                it.remove();
                FADING.put(entry.getKey(), f);
                FormShapes.setClient(entry.getKey(), null);
                continue;
            }
            if (f.last != null) f.body.tick(f.last, world);
            if (fading && (f.body.gone() || f.last == null)) it.remove();
        }
    }

    private static BodyFrame frame(Player p) {
        return new BodyFrame(p.getX(), p.getY(), p.getZ(), p.yBodyRot, p.yHeadRot, p.getXRot(),
                p.walkAnimation.position(), p.walkAnimation.speed(), ClientScales.scale(p, 1f), p.isCrouching());
    }

    /** Solid means inside a block's collision box (by height; good enough for cloth and puffs). */
    static FormWorld world(ClientLevel level) {
        return (x, y, z) -> {
            BlockPos pos = BlockPos.containing(x, y, z);
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) return false;
            VoxelShape shape = state.getCollisionShape(level, pos);
            if (shape.isEmpty()) return false;
            double ly = y - pos.getY();
            return ly >= shape.min(Direction.Axis.Y) && ly <= shape.max(Direction.Axis.Y);
        };
    }

    /** The thought form floats {@link VeilForm#HOVER_HEIGHT} over the ground, sinking slowly over deep drops. */
    private static void hover(LocalPlayer player, FormWorld world) {
        // Anything else that moves you up and down wins: flying, swimming, ladders, gliding, riding.
        if (player.getAbilities().flying || player.isSpectator() || player.isPassenger() || player.isFallFlying()
                || player.isInWater() || player.isInLava() || player.onClimbable()) return;
        double ground = Double.NaN;
        for (double d = 0; d <= VeilForm.HOVER_REACH; d += 0.25) {
            if (world.solid(player.getX(), player.getY() - d, player.getZ())) {
                ground = Math.floor(player.getY() - d) + 1;
                // The top of a slab or path is lower than the block's top: search up to it.
                BlockPos pos = BlockPos.containing(player.getX(), player.getY() - d, player.getZ());
                VoxelShape shape = player.level().getBlockState(pos).getCollisionShape(player.level(), pos);
                if (!shape.isEmpty()) ground = pos.getY() + shape.max(Direction.Axis.Y);
                break;
            }
        }
        Vec3 v = player.getDeltaMovement();
        double dy;
        if (Double.isNaN(ground)) dy = Math.max(v.y - 0.01, -0.08);
        else dy = Mth.clamp((ground + VeilForm.HOVER_HEIGHT - player.getY()) * 0.3, -0.25, 0.25);
        // A hop from the hover, never a climb: no higher than a block and a bit over the ground.
        if (player.input.jumping && !Double.isNaN(ground) && player.getY() - ground < VeilForm.HOVER_HEIGHT + 0.1) dy = 0.32;
        if (!Double.isNaN(ground) && player.getY() > ground + VeilForm.HOVER_HEIGHT + 1.25) dy = Math.min(dy, 0);
        player.setDeltaMovement(v.x, dy, v.z);
        // Walking pace, not air pace: the form glides as if it stood.
        if (!Double.isNaN(ground) && player.getY() - ground < VeilForm.HOVER_HEIGHT + 0.15 && dy <= 0.01) player.setOnGround(true);
        player.fallDistance = 0;
    }

    // --- drawing -------------------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        Player p = event.getEntity();
        Entry f = FORMS.get(p.getId());
        Entry fade = FADING.get(p.getId());
        if (f == null && fade == null) return;
        // While the form gathers, the body is still there under it; after that only the form.
        if (f != null && f.body.presence() >= 0.6 && !ClientTruesight.sees(p)) event.setCanceled(true);
        float pt = event.getPartialTick();
        Vec3 origin = new Vec3(Mth.lerp(pt, p.xo, p.getX()), Mth.lerp(pt, p.yo, p.getY()), Mth.lerp(pt, p.zo, p.getZ()));
        FormDraw draw = new FormDraw(event.getPoseStack().last(), event.getMultiBufferSource(), origin,
                Minecraft.getInstance().gameRenderer.getMainCamera(), event.getPackedLight(), 0);
        if (f != null) f.body.draw(draw, pt);
        if (fade != null) fade.body.draw(draw, pt);
    }

    /**
     * Your own form in first person (the player isn't rendered then), and what remains of any form whose
     * player is out of sight: burns, trails and cloth coming apart.
     */
    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || (FORMS.isEmpty() && FADING.isEmpty())) return;
        float pt = event.getPartialTick();
        var camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        PoseStack.Pose pose = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        boolean drew = false;
        if (mc.player != null && mc.options.getCameraType() == CameraType.FIRST_PERSON) {
            for (Map<Integer, Entry> map : java.util.List.of(FORMS, FADING)) {
                Entry own = map.get(mc.player.getId());
                if (own == null) continue;
                int light = LevelRenderer.getLightColor(mc.level, mc.player.blockPosition());
                own.body.draw(new FormDraw(pose, buffers, cam, camera, light, 0.45), pt);
                drew = true;
            }
        }
        for (Map.Entry<Integer, Entry> e : FADING.entrySet()) {
            // A player still in sight is drawn with their own render (above); only orphaned remains are drawn here.
            Entity ent = mc.level.getEntity(e.getKey());
            if (ent == mc.player || (ent != null && ent.isAlive())) continue;
            BodyFrame b = e.getValue().last;
            if (b == null) continue;
            int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(b.x, b.y + 0.5, b.z));
            e.getValue().body.draw(new FormDraw(pose, buffers, cam, camera, light, 0), pt);
            drew = true;
        }
        if (drew) {
            buffers.endBatch(LIT);
            buffers.endBatch(PUFF);
            buffers.endBatch(GLOW);
        }
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        Entry own = mc.player == null ? null : FORMS.get(mc.player.getId());
        if (own != null && own.body.presence() >= 0.6) event.setCanceled(true);
    }
}
