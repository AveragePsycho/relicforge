package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;

/**
 * Stopped time on the client (rf118, rank.StillTime). Creatures inside a field stop ticking here too,
 * so they hang mid-step instead of walking on the spot, and so does your own body if you're caught
 * (you can still look around). The world inside drains to grey through {@link StillTimeShader}; when the
 * world stops, the colours invert for a moment as the edge sweeps out. Dust hangs in the air. Blows on
 * anything held leave cracks of light standing where they landed, and all of it lets go at once.
 * A stasis field is also a visible bubble of bent glass.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class StillTimeFx {
    private StillTimeFx() {}

    /** Ticks the edge takes to sweep out, and the colour to come back when it ends. */
    static final int EXPAND = 10, RELEASE = 8;

    record Look(float radius, float width, float grey, float invert, float ripple) {
        static final Look NONE = new Look(0, 0, 0, 0, 0);
    }

    static final class Field {
        final Fx f;
        final Vec3 centre;
        final float radius;
        final int caster;
        final boolean world;
        final long born;
        long closedAt = -1;
        final long until;

        Field(Fx f, Vec3 centre, float radius, int caster, int ticks, boolean world, long now) {
            this.f = f;
            this.centre = centre;
            this.radius = radius;
            this.caster = caster;
            this.world = world;
            this.born = now;
            this.until = now + ticks + 20; // a late close never leaves a field standing for long
        }

        boolean holds(LivingEntity e) {
            return closedAt < 0 && e.getId() != caster && !e.isSpectator()
                    && e.getBoundingBox().getCenter().distanceToSqr(centre) <= radius * radius;
        }

        /** How it looks at {@code now} (game ticks with the partial tick), or null once it's fully gone. */
        Look look(float now) {
            float age = now - born;
            float grow = Math.min(1f, age / EXPAND);
            float eased = 1 - (1 - grow) * (1 - grow) * (1 - grow);
            float r = radius * eased;
            float grey = Math.min(1f, age / 6f) * 0.92f;
            float invert = world ? Math.max(0f, 1f - age / 7f) * 0.95f : 0f;
            float width = Math.max(0.6f, radius * 0.06f);
            float ripple = 0;
            if (closedAt >= 0) {
                float c = (now - closedAt) / RELEASE;
                if (c >= 1) return null;
                grey *= 1 - c;
                ripple = radius * (0.2f + c);
            }
            return new Look(r, width, grey, invert, ripple);
        }
    }

    private static final List<Field> FIELDS = new ArrayList<>();

    static void open(Fx f, Vec3 centre, Vec3 info, float radius, float held) {
        long now = f.level.getGameTime();
        Field field = new Field(f, centre, radius, (int) Math.round(info.x), (int) Math.round(info.y), Math.round(info.z) == 0, now);
        FIELDS.add(field);
        StillTimeShader.add(field);
        if (!field.world) {
            // A stasis field is a bubble you can see from outside: bent glass and a faint skin.
            AirDistortion.lens(() -> field.closedAt < 0 && Minecraft.getInstance().level != null
                    && Minecraft.getInstance().level.getGameTime() < field.until ? field.centre : null, radius, 0.55f);
            WorldFx.dome(centre, radius, f.highlight(), (int) Math.round(info.y), 0.07f, true);
        } else {
            AirDistortion.wave(centre, radius, 0.8f, true);
        }
        ScreenFx.flash(field.world ? 0xF2F2FF : f.highlight(), field.world ? 0.35f : 0.15f, 6);
        WorldFx.flash(centre, 1.6f, 0xFFFFFF, 6);
    }

    static void close(Fx f, Vec3 centre, Vec3 info, float radius) {
        long now = f.level.getGameTime();
        for (Field field : FIELDS) {
            if (field.closedAt < 0 && field.caster == (int) Math.round(info.x) && field.centre.distanceToSqr(centre) < 0.25) {
                field.closedAt = now;
            }
        }
        AirDistortion.wave(centre, radius * 0.9f, 0.6f, false);
        WorldFx.flash(centre, 2.4f, 0xFFFFFF, 5);
        ScreenFx.shake(0.3f, 8);
    }

    /** A held blow: a crack of light standing in the air where it struck; when it lands, it bursts. */
    static void hit(Fx f, Vec3 at, Vec3 from, float weight, boolean lands) {
        if (!lands) {
            Vec3 dir = at.subtract(from);
            dir = dir.lengthSqr() < 1e-4 ? new Vec3(0, 1, 0) : dir.normalize();
            int n = 4 + Math.round(weight * 3);
            for (int i = 0; i < n; i++) {
                // Splinters that hang where the blow met the body, pointing back along it.
                Vec3 p = at.add(jitter(0.25), jitter(0.25), jitter(0.25));
                f.streak(0.9f + RANDOM.nextFloat() * 0.6f, 0.35f, 60)
                        .setMotion(-dir.x * 0.002, -dir.y * 0.002, -dir.z * 0.002).spawn(f.level, p.x, p.y, p.z);
            }
            WorldFx.flash(at, 0.5f + weight * 0.15f, 0xFFFFFF, 3);
            return;
        }
        WorldFx.flash(at, 1.0f + weight * 0.4f, f.highlight(), 5);
        int n = f.count(10 + weight * 6);
        for (int i = 0; i < n; i++) {
            f.debris(f.look(), 0.9f, 18 + RANDOM.nextInt(10)).setMotion(jitter(0.5), 0.1 + RANDOM.nextDouble() * 0.3, jitter(0.5))
                    .spawn(f.level, at.x, at.y, at.z);
        }
        f.sound(() -> SoundEvents.PLAYER_ATTACK_CRIT, at, 1.0f, 0.7f);
        ScreenFx.impact(at, f.highlight(), 0.4f + weight * 0.1f, 16);
    }

    /** Held creatures don't tick on the client either: no walking on the spot, no idle turning. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (FIELDS.isEmpty() || !event.getEntity().level().isClientSide()) return;
        for (Field field : FIELDS) {
            if (field.holds(event.getEntity())) {
                event.setCanceled(true);
                return;
            }
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || FIELDS.isEmpty()) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            FIELDS.clear();
            return;
        }
        long now = level.getGameTime();
        FIELDS.removeIf(field -> now > field.until || (field.closedAt >= 0 && now - field.closedAt > RELEASE));
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        for (Field field : FIELDS) {
            if (field.closedAt >= 0 || !ClientConfig.physicalVfx()) continue;
            // Dust that hangs where it was: a few motes near the camera, still in the air.
            for (int i = 0; i < 3; i++) {
                Vec3 p = cam.add(jitter(9), jitter(4), jitter(9));
                if (p.distanceToSqr(field.centre) > field.radius * field.radius) continue;
                field.f.smoke(0xD8D8E0, 0.12f, 0.35f, 30 + RANDOM.nextInt(30)).setMotion(0, 0, 0).spawn(level, p.x, p.y, p.z);
            }
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) FIELDS.clear();
    }
}
