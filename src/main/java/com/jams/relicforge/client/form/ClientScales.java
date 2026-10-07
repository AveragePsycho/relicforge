package com.jams.relicforge.client.form;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.vfx.AirDistortion;
import com.jams.relicforge.client.vfx.Heave;
import com.jams.relicforge.client.vfx.Rubble;
import com.jams.relicforge.client.vfx.ScreenFx;
import com.jams.relicforge.core.form.BodyScale;
import com.jams.relicforge.form.BodyScales;
import com.jams.relicforge.network.ScalePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Shrink and Grow on the client (rf88): each resized creature eases to the size the server sends, its
 * model is drawn scaled from the feet, and its box follows ({@link BodyScales}). Growing heaves the
 * ground under it and throws up chunks of it; shrinking gives a small pop of air and a scatter of grit;
 * a giant's footfalls kick up the ground and shake the view of anyone close.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class ClientScales {
    private ClientScales() {}

    private static final class Size {
        double now = 1, last = 1, target = 1;
        int lastStep;
        /** The walk cycle's position as this class last left it (NaN before the first tick). */
        float walk = Float.NaN;
    }

    private static final Map<Integer, Size> SIZES = new HashMap<>();
    private static final Set<Integer> PUSHED = new HashSet<>();
    private static final Random RANDOM = new Random();

    public static void apply(ScalePacket msg) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        Size s = SIZES.computeIfAbsent(msg.entityId(), k -> new Size());
        double was = s.target;
        s.target = msg.scale();
        Entity e = level.getEntity(msg.entityId());
        // A change of course: growth breaks the ground, shrinking pops.
        if (e instanceof LivingEntity living && Math.abs(s.target - was) > 0.15 && Math.abs(s.now - was) < 0.02) {
            if (s.target > was) grow(level, living, s.target);
            else shrink(level, living);
        }
    }

    /** Size of {@code e} drawn this frame. */
    public static float scale(Entity e, float partial) {
        Size s = SIZES.get(e.getId());
        return s == null ? 1f : (float) Mth.lerp(partial, s.last, s.now);
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) return;
        SIZES.clear();
        BodyScales.clearClient();
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SIZES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            SIZES.clear();
            return;
        }
        if (mc.isPaused()) return;
        Iterator<Map.Entry<Integer, Size>> it = SIZES.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            Size s = entry.getValue();
            Entity e = mc.level.getEntity(entry.getKey());
            s.last = s.now;
            s.now = BodyScale.ease(s.now, s.target);
            BodyScales.setClient(entry.getKey(), s.now);
            if (e == null) {
                it.remove();
                BodyScales.setClient(entry.getKey(), 1);
                continue;
            }
            if (s.now != s.last) e.refreshDimensions();
            if (s.now == 1 && s.target == 1) {
                it.remove();
                continue;
            }
            if (e instanceof LivingEntity living) {
                pace(living, s);
                if (s.now >= BodyScale.QUAKE_FROM) stomp(mc.level, living, s);
            }
        }
    }

    /**
     * Runs the walk cycle at the size's cadence: of what vanilla advanced it this tick, keeps
     * {@link BodyScale#cadence} of it. The animation state has no setter for its position, so it is moved
     * with one extra {@code update} at full blend, then the swing speed is put back as it was.
     */
    private static void pace(LivingEntity e, Size s) {
        var walk = e.walkAnimation;
        float pos = walk.position();
        if (!Float.isNaN(s.walk)) {
            float advanced = pos - s.walk;
            float extra = (float) (advanced * (BodyScale.cadence(s.now) - 1));
            if (Math.abs(advanced) < 2 && extra != 0) {
                float speed = walk.speed();
                walk.update(extra, 1f);
                walk.setSpeed(speed);
            }
        }
        s.walk = walk.position();
    }

    // --- drawing: scaled from the feet ------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void preRender(RenderLivingEvent.Pre<?, ?> event) {
        float s = scale(event.getEntity(), event.getPartialTick());
        if (Math.abs(s - 1) < 1e-3) return;
        event.getPoseStack().pushPose();
        event.getPoseStack().scale(s, s, s);
        PUSHED.add(event.getEntity().getId());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void postRender(RenderLivingEvent.Post<?, ?> event) {
        if (PUSHED.remove(event.getEntity().getId())) event.getPoseStack().popPose();
    }

    // --- the ground answers ------------------------------------------------------------------------------

    private static void grow(ClientLevel level, LivingEntity e, double to) {
        Vec3 feet = e.position();
        float radius = (float) Math.max(1.2, e.getBbWidth() * to * 0.9);
        Heave.start(level, feet, radius, (float) Math.min(0.45, 0.12 * to));
        chunks(level, feet, radius * 0.6f, 6 + (int) (to * 4), 0.25 + 0.05 * to);
        AirDistortion.wave(feet.add(0, 0.3, 0), radius * 1.5f, 0.5f, true);
        if (near(e, 16)) ScreenFx.shake((float) (0.15 * to), 8);
    }

    private static void shrink(ClientLevel level, LivingEntity e) {
        Vec3 mid = e.position().add(0, e.getBbHeight() * 0.5, 0);
        AirDistortion.wave(mid, 1.4f, 0.35f, false);
        chunks(level, e.position(), 0.6f, 5, 0.12);
    }

    /** A footfall of a giant: ground kicked up under the foot, and the view of anyone near shakes. */
    private static void stomp(ClientLevel level, LivingEntity e, Size s) {
        float pos = e.walkAnimation.position();
        int step = (int) Math.floor(pos * 0.6662 / Math.PI);
        if (step == s.lastStep) return;
        s.lastStep = step;
        if (e.walkAnimation.speed() < 0.25f || !e.onGround()) return;
        double yaw = Math.toRadians(e.yBodyRot);
        int side = (step & 1) == 0 ? 1 : -1;
        double off = 0.12 * s.now * 2;
        Vec3 foot = e.position().add(Math.cos(yaw) * off * side, 0, Math.sin(yaw) * off * side);
        chunks(level, foot, (float) (0.2 * s.now), 2 + (int) s.now, 0.12 + 0.04 * s.now);
        level.playLocalSound(foot.x, foot.y, foot.z, SoundEvents.RAVAGER_STEP, SoundSource.NEUTRAL,
                (float) Math.min(1, 0.25 * s.now), 0.7f + RANDOM.nextFloat() * 0.15f, false);
        if (near(e, 4 + 4 * s.now) && e != Minecraft.getInstance().player) ScreenFx.shake((float) (0.05 * s.now), 4);
    }

    private static void chunks(ClientLevel level, Vec3 at, float spread, int n, double lift) {
        if (!com.jams.relicforge.client.ClientConfig.physicalVfx()) return;
        for (int i = 0; i < n; i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2, r = Math.sqrt(RANDOM.nextDouble()) * spread;
            Vec3 from = at.add(Math.cos(ang) * r, 0, Math.sin(ang) * r);
            BlockPos src = Rubble.groundBlock(level, from);
            if (src == null) continue;
            BlockState state = level.getBlockState(src);
            Vec3 vel = new Vec3(Math.cos(ang) * 0.06, lift * (0.6 + RANDOM.nextDouble() * 0.6), Math.sin(ang) * 0.06);
            float size = 0.06f + RANDOM.nextFloat() * 0.12f;
            Rubble.throwChunk(level, state, src, from.add(0, size, 0), vel, size, 40 + RANDOM.nextInt(40));
        }
    }

    private static boolean near(Entity e, double range) {
        var p = Minecraft.getInstance().player;
        return p != null && p.distanceToSqr(e) < range * range;
    }
}
