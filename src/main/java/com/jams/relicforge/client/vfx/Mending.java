package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.visual.ShellShape;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Healing, made physical: chips of the relic's material (granite, bone, copper, glass...) gather and
 * press into the one being healed, like a wound being filled. Healing someone else throws the chips
 * from your hand in an arc; healing yourself pulls them in from around you. Each chip spins in, sets
 * flush against the body and sinks away; the first to land clicks. Client only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class Mending {
    private Mending() {}

    private static final int MAX_CHIPS = 160, SINK_TICKS = 5;
    private static final List<Chip> CHIPS = new ArrayList<>();

    /**
     * Chips mending whoever stands at {@code feet} ({@code width} by {@code height}), thrown from
     * {@code from} when that's off them. {@code count} chips.
     */
    public static void mend(ClientLevel level, Vec3 feet, Vec3 from, float width, float height, String element, int count) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(feet) > Rubble.RANGE * Rubble.RANGE) return;
        LivingEntity who = level.getEntitiesOfClass(LivingEntity.class, new AABB(feet, feet).inflate(0.6, 0.3, 0.6)).stream()
                .min(Comparator.comparingDouble(e -> e.position().distanceToSqr(feet))).orElse(null);
        boolean thrown = from.distanceToSqr(feet) > 1.5 * 1.5;
        long now = level.getGameTime();
        for (int i = 0; i < count; i++) {
            // Where on the body it lands: a point on its surface, around the chest more than the feet.
            double ang = Fx.RANDOM.nextDouble() * Math.PI * 2;
            double up = 0.25 + Fx.RANDOM.nextDouble() * 0.65;
            Vec3 land = new Vec3(Math.cos(ang) * width * 0.5, up * height, Math.sin(ang) * width * 0.5);
            Vec3 start;
            int flight;
            if (thrown) {
                start = from.add(Fx.jitter(0.15), Fx.jitter(0.15), Fx.jitter(0.15));
                flight = ShellShape.flight(start.distanceTo(feet.add(land))) + Fx.RANDOM.nextInt(4);
            } else {
                double r = 1.1 + Fx.RANDOM.nextDouble() * 0.7;
                start = feet.add(Math.cos(ang) * r, up * height + Fx.jitter(0.5), Math.sin(ang) * r);
                flight = 9 + Fx.RANDOM.nextInt(6);
            }
            float size = 0.045f + Fx.RANDOM.nextFloat() * 0.045f;
            add(new Chip(who, feet, land, start, element, now + (long) (i * (thrown ? 0.7 : 0.4)), flight, size, i == 0));
        }
    }

    private static void add(Chip c) {
        if (CHIPS.size() >= MAX_CHIPS) CHIPS.remove(0);
        CHIPS.add(c);
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) CHIPS.clear();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            CHIPS.clear();
            return;
        }
        if (mc.isPaused() || CHIPS.isEmpty()) return;
        long now = mc.level.getGameTime();
        for (Chip c : CHIPS) {
            if (c.chime && !c.chimed && now >= c.start + c.flight) {
                c.chimed = true;
                SupportDraw.play(mc.level, c.target(0), SupportDraw.of(c.element), SupportDraw.Cue.PLACE, 0.45f, 1.6f);
            }
        }
        CHIPS.removeIf(c -> now > c.start + c.flight + SINK_TICKS);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || CHIPS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        float pt = event.getPartialTick();
        float now = level.getGameTime() + pt;
        Vec3 cam = event.getCamera().getPosition();
        PoseStack.Pose pose = event.getPoseStack().last();
        MultiBufferSource.BufferSource buffers = com.jams.relicforge.client.ShaderPacks.levelBuffers();
        boolean self = mc.options.getCameraType().isFirstPerson();
        for (int pass = 0; pass < 2; pass++) {
            boolean glass = pass == 1;
            VertexConsumer vc = buffers.getBuffer(glass ? RelicRenderTypes.GLASSY : Sheets.cutoutBlockSheet());
            for (Chip c : CHIPS) {
                if (SupportDraw.of(c.element).glass() != glass) continue;
                c.render(level, vc, pose, cam, pt, now, self && c.who == mc.getCameraEntity());
            }
            buffers.endBatch(glass ? RelicRenderTypes.GLASSY : Sheets.cutoutBlockSheet());
        }
    }

    private static final class Chip {
        final LivingEntity who;
        final Vec3 feet, land, from;
        final String element;
        final long start;
        final int flight;
        final float size;
        final boolean chime;
        boolean chimed;
        final double spin;

        Chip(LivingEntity who, Vec3 feet, Vec3 land, Vec3 from, String element, long start, int flight, float size, boolean chime) {
            this.who = who;
            this.feet = feet;
            this.land = land;
            this.from = from;
            this.element = element;
            this.start = start;
            this.flight = flight;
            this.size = size;
            this.chime = chime;
            this.spin = Fx.RANDOM.nextDouble() * 6.3;
        }

        /** Where it lands now: on the body, following it if it moves. */
        Vec3 target(float pt) {
            Vec3 base = who != null && who.isAlive() ? who.getPosition(pt) : feet;
            return base.add(land);
        }

        void render(ClientLevel level, VertexConsumer vc, PoseStack.Pose pose, Vec3 cam, float pt, float now, boolean ownFirstPerson) {
            double age = now - start;
            if (age < 0) return;
            Vec3 end = target(pt);
            Vec3 out = new Vec3(land.x, 0, land.z);
            out = out.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : out.normalize();
            Vec3 at, facing;
            double s = size;
            if (age < flight) {
                double t = age / flight;
                double ease = t * t * (3 - 2 * t);
                double[] q = ShellShape.arc(Shells.arr(from), Shells.arr(end), ease, ShellShape.lift(from.distanceTo(end)) * 0.6);
                at = new Vec3(q[0], q[1], q[2]);
                facing = Shells.rotY(new Vec3(Math.sin(spin + age * 0.7), 0.5, Math.cos(spin + age * 0.7)), age * 0.4)
                        .normalize().scale(1 - ease).add(out.scale(ease)).normalize();
            } else {
                double sink = Math.min(1, (age - flight) / SINK_TICKS);
                at = end.subtract(out.scale(sink * 0.08));
                facing = out;
                s = size * (1 - sink);
            }
            if (s < 0.004) return;
            if (ownFirstPerson && at.y > cam.y - 0.4) return;
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(at));
            SupportDraw.slab(vc, pose, cam, SupportDraw.of(element), light, 0.85f, at, facing, new Vec3(0, 1, 0), s, s * 0.6, 6);
        }
    }
}
