package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;

/**
 * A relic usurped (rf118, rank.Usurp). Its colours are pulled out of the one who bore it as a ribbon of light
 * that arcs over to the usurper's hand, while a dark smoke settles where it was (it has gone dim for them).
 * When the one it was taken from dies while it's borrowed, it bursts into glassy shards and one stays.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class UsurpFx {
    private UsurpFx() {}

    /** Ticks the ribbon takes to arc over. */
    static final int FLIGHT = 14;

    static final class Flight {
        final Fx f;
        final Vec3 from;
        final int usurper;
        final Vec3 lift;
        int age;

        Flight(Fx f, Vec3 from, int usurper, Vec3 lift) {
            this.f = f;
            this.from = from;
            this.usurper = usurper;
            this.lift = lift;
        }
    }

    private static final List<Flight> FLIGHTS = new ArrayList<>();

    static void play(Fx f, Vec3 at, Vec3 info, float height) {
        int usurper = (int) Math.round(info.x);
        if (Math.round(info.y) == 1) {
            shatter(f, at, height);
            return;
        }
        // Dimmed: a dark smoke sinks over the one it was taken from.
        int n = f.count(14);
        for (int i = 0; i < n; i++) {
            Vec3 p = at.add(jitter(0.5), jitter(height * 0.5), jitter(0.5));
            f.smoke(0x2A2238, 0.55f, 0.55f, 26 + RANDOM.nextInt(14)).setMotion(jitter(0.02), -0.02, jitter(0.02)).spawn(f.level, p.x, p.y, p.z);
        }
        WorldFx.flash(at, 1.0f, f.highlight(), 5);
        AirDistortion.wave(at, 2.2f, 0.35f, false);
        FLIGHTS.add(new Flight(f, at, usurper, new Vec3(jitter(1.5), 2.5 + RANDOM.nextDouble(), jitter(1.5))));
    }

    private static void shatter(Fx f, Vec3 at, float height) {
        for (int i = 0; i < 14; i++) {
            Vec3 v = new Vec3(jitter(0.35), 0.15 + RANDOM.nextDouble() * 0.3, jitter(0.35));
            Rubble.throwShard(at.add(jitter(0.3), jitter(0.3), jitter(0.3)), v, 0.12f + RANDOM.nextFloat() * 0.12f,
                    i % 2 == 0 ? f.primary() : f.highlight());
        }
        WorldFx.flash(at, 1.8f, f.highlight(), 6);
        WorldFx.shockwave(at.add(0, -height * 0.4, 0), 2.5f, f.primary(), 12);
        f.sound(() -> SoundEvents.AMETHYST_CLUSTER_BREAK, at, 1.2f, 0.8f);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || FLIGHTS.isEmpty()) return;
        var level = Minecraft.getInstance().level;
        if (level == null) {
            FLIGHTS.clear();
            return;
        }
        FLIGHTS.removeIf(fl -> {
            Entity u = level.getEntity(fl.usurper);
            if (!(u instanceof LivingEntity usurper)) return true;
            Vec3 to = hand(usurper);
            fl.age++;
            for (int k = 0; k < 3; k++) {
                double t = Math.min(1, (fl.age - 1 + k / 3.0) / FLIGHT);
                Vec3 p = bezier(fl.from, fl.from.add(to).scale(0.5).add(fl.lift), to, t);
                fl.f.glow(0.9f, 10 + RANDOM.nextInt(6)).spawn(level, p.x, p.y, p.z);
                fl.f.accent(fl.f.anyLook()).setMotion(jitter(0.02), jitter(0.02), jitter(0.02))
                        .spawn(level, p.x + jitter(0.15), p.y + jitter(0.15), p.z + jitter(0.15));
            }
            if (fl.age >= FLIGHT) {
                WorldFx.flash(to, 0.9f, fl.f.highlight(), 6);
                fl.f.sound(() -> SoundEvents.AMETHYST_BLOCK_CHIME, to, 1.0f, 1.4f);
                if (usurper == Minecraft.getInstance().player) ScreenFx.flash(fl.f.highlight(), 0.12f, 6);
                return true;
            }
            return false;
        });
    }

    private static Vec3 hand(LivingEntity e) {
        Vec3 look = e.getLookAngle();
        Vec3 side = new Vec3(-look.z, 0, look.x).normalize();
        return e.getEyePosition().add(look.scale(0.5)).add(side.scale(0.35)).add(0, -0.45, 0);
    }

    private static Vec3 bezier(Vec3 a, Vec3 c, Vec3 b, double t) {
        double u = 1 - t;
        return a.scale(u * u).add(c.scale(2 * u * t)).add(b.scale(t * t));
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) FLIGHTS.clear();
    }
}
