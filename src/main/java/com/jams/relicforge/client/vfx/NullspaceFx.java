package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.visual.ColorMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;

/**
 * The Nullspace on the client (rf445, nullspace.NullspaceService). The field is a sphere of the relic's colour you
 * barely see: glints drifting slowly over its skin, and a ring round your chest that fills in as the field poises.
 * What it stops sparks where it hangs; a shot sent back leaves a bright streak; a poise broken shivers outward.
 * A pull point drinks streaks in on a spiral with the air bent over it, a push point breathes rings out, and an
 * erasure is a singularity's black heart ({@link SingularityFx}) without the torn ground.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class NullspaceFx {
    private NullspaceFx() {}

    static final class Field {
        final Fx f;
        float radius, poise;
        long until;

        Field(Fx f, float radius) {
            this.f = f;
            this.radius = radius;
        }
    }

    static final class Point {
        final Fx f;
        final Vec3 centre;
        final int owner, kind;
        final float radius;
        long until;

        Point(Fx f, Vec3 centre, int owner, int kind, float radius, long until) {
            this.f = f;
            this.centre = centre;
            this.owner = owner;
            this.kind = kind;
            this.radius = radius;
            this.until = until;
        }
    }

    private static final Map<Integer, Field> FIELDS = new HashMap<>();
    private static final List<Point> POINTS = new ArrayList<>();

    static void field(Fx f, Vec3 centre, Vec3 info, float radius, int keep) {
        int id = (int) Math.round(info.x);
        long now = f.level.getGameTime();
        Field fd = FIELDS.get(id);
        if (keep <= 0) {
            if (fd == null) return;
            FIELDS.remove(id);
            // The skin draws in on you and is gone.
            for (int i = 0; i < f.count(24); i++) {
                Vec3 d = Fx.randomDir();
                Vec3 p = centre.add(d.scale(radius));
                Vec3 v = d.scale(-radius / 10.0);
                f.glow(0.35f, 10).setMotion(v.x, v.y, v.z).spawn(f.level, p.x, p.y, p.z);
            }
            return;
        }
        if (fd == null) {
            fd = new Field(f, radius);
            FIELDS.put(id, fd);
            WorldFx.shockwave(centre, radius, f.highlight(), 14);
            AirDistortion.wave(centre, radius, 0.35f, false);
        }
        fd.radius = radius;
        fd.poise = (float) info.y;
        fd.until = now + keep;
    }

    static void stop(Fx f, Vec3 at, Vec3 centre, float size, int how) {
        Vec3 away = at.subtract(centre);
        away = away.lengthSqr() < 1e-6 ? new Vec3(0, 1, 0) : away.normalize();
        switch (how) {
            case 1 -> { // a shot sent back
                WorldFx.flash(at, 0.9f, ColorMath.mix(f.highlight(), 0xFFFFFF, 0.5f), 4);
                for (int i = 0; i < f.count(6); i++) {
                    Vec3 v = away.scale(0.5 + RANDOM.nextDouble() * 0.3).add(jitter(0.08), jitter(0.08), jitter(0.08));
                    f.streak(1.0f, 0.4f, 8).setMotion(v.x, v.y, v.z).spawn(f.level, at.x, at.y, at.z);
                }
            }
            case 2 -> { // unmade, or shut out
                for (int i = 0; i < f.count(10); i++) {
                    Vec3 d = Fx.randomDir();
                    Vec3 p = at.add(d.scale(size));
                    Vec3 v = d.scale(-size / 6.0);
                    f.smoke(0x140A1E, 0.6f, 0.6f, 8).setMotion(v.x, v.y, v.z).spawn(f.level, p.x, p.y, p.z);
                }
                WorldFx.flash(at, size * 1.4f, 0x2A1040, 5);
            }
            case 3 -> { // poise broken
                WorldFx.shockwave(centre, size, f.primary(), 10);
                for (int i = 0; i < f.count(18); i++) {
                    Vec3 d = Fx.randomDir();
                    Vec3 p = centre.add(d.scale(size * 0.9));
                    Vec3 v = d.scale(0.12);
                    f.glow(0.4f, 8).setMotion(v.x, v.y, v.z).spawn(f.level, p.x, p.y, p.z);
                }
                ScreenFx.shake(0.2f, 6);
            }
            default -> { // held where it is
                WorldFx.flash(at, 0.5f, f.highlight(), 3);
                for (int i = 0; i < f.count(5); i++) {
                    Vec3 v = Fx.randomDir().scale(0.04);
                    f.glow(0.3f, 10 + RANDOM.nextInt(6)).setColorData(Fx.color(f.highlight(), f.primary())).setMotion(v.x, v.y, v.z)
                            .spawn(f.level, at.x, at.y, at.z);
                }
            }
        }
    }

    static void point(Fx f, Vec3 centre, Vec3 info, float radius, int ticksLeft) {
        int owner = (int) Math.round(info.x), kind = (int) Math.round(info.y);
        long now = f.level.getGameTime();
        if (kind == 2) SingularityFx.state(f, centre, info, radius, ticksLeft);
        for (Point p : POINTS) {
            if (p.owner == owner && p.kind == kind && p.centre.distanceToSqr(centre) < 0.25) {
                p.until = now + ticksLeft + (ticksLeft > 0 ? 6 : 0);
                if (ticksLeft <= 0) end(p);
                return;
            }
        }
        if (ticksLeft <= 0) return;
        Point p = new Point(f, centre, owner, kind, radius, now + ticksLeft + 6);
        POINTS.add(p);
        WorldFx.flash(centre, 1.4f, f.highlight(), 5);
        if (kind == 0) AirDistortion.lens(() -> live(p) ? p.centre : null, 2.4f, 0.6f);
        else if (kind == 1) AirDistortion.wave(centre, radius * 0.6f, 0.5f, false);
    }

    private static void end(Point p) {
        Fx f = p.f;
        if (p.kind == 0) {
            // A pull lets go with a soft snap inward.
            WorldFx.flash(p.centre, 1.1f, f.highlight(), 4);
            f.sound(() -> SoundEvents.AMETHYST_BLOCK_STEP, p.centre, 0.7f, 0.6f);
        } else if (p.kind == 1) {
            WorldFx.shockwave(p.centre, p.radius * 0.5f, f.primary(), 8);
        }
    }

    private static boolean live(Point p) {
        ClientLevel level = Minecraft.getInstance().level;
        return level != null && level.getGameTime() < p.until;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || (FIELDS.isEmpty() && POINTS.isEmpty())) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            FIELDS.clear();
            POINTS.clear();
            return;
        }
        long now = level.getGameTime();
        FIELDS.entrySet().removeIf(e -> now > e.getValue().until || e.getValue().f.level != level);
        POINTS.removeIf(p -> now > p.until || p.f.level != level);
        for (Map.Entry<Integer, Field> e : FIELDS.entrySet()) {
            Entity who = level.getEntity(e.getKey());
            if (who == null) continue;
            fieldTick(e.getValue(), who.position().add(0, who.getBbHeight() * 0.55, 0), now, who == Minecraft.getInstance().player);
        }
        for (Point p : POINTS) pointTick(p, now);
    }

    private static void fieldTick(Field fd, Vec3 c, long now, boolean own) {
        Fx f = fd.f;
        // Your own field is quieter: it's all round your view.
        double share = own ? 0.4 : 1;
        // Glints drifting over the skin.
        for (int i = 0; i < f.count(2.5 * share); i++) {
            Vec3 d = Fx.randomDir();
            Vec3 p = c.add(d.scale(fd.radius));
            Vec3 side = d.cross(new Vec3(0, 1, 0));
            if (side.lengthSqr() < 1e-4) side = new Vec3(1, 0, 0);
            Vec3 v = side.normalize().scale(0.02);
            f.glow(0.22f, 14 + RANDOM.nextInt(8)).setColorData(Fx.color(f.highlight(), f.primary())).setMotion(v.x, v.y, v.z)
                    .spawn(f.level, p.x, p.y, p.z);
        }
        // The poise ring round the chest: more of it the steadier the field.
        int ring = (int) Math.round(f.count(6 * share) * fd.poise);
        double turn = now * 0.05;
        for (int i = 0; i < ring; i++) {
            double a = turn + RANDOM.nextDouble() * Math.PI * 2 * Math.max(0.15, fd.poise);
            double r = fd.radius * 0.92;
            Vec3 p = c.add(Math.cos(a) * r, Math.sin(a * 3) * 0.08, Math.sin(a) * r);
            f.glow(0.28f, 6).setColorData(Fx.color(0xFFFFFF, f.highlight())).spawn(f.level, p.x, p.y, p.z);
        }
    }

    private static void pointTick(Point p, long now) {
        Fx f = p.f;
        ClientLevel level = f.level;
        switch (p.kind) {
            case 0 -> { // pull: streaks spiralling in, a dim heart
                for (int i = 0; i < f.count(5); i++) {
                    Vec3 at = p.centre.add(Fx.randomDir().scale(p.radius * (0.4 + RANDOM.nextDouble() * 0.5)));
                    Vec3 in = p.centre.subtract(at).normalize();
                    Vec3 v = in.scale(0.45).add(new Vec3(-in.z, 0, in.x).scale(0.25));
                    f.streak(0.8f, 0.35f, 10).setMotion(v.x, v.y, v.z).spawn(level, at.x, at.y, at.z);
                }
                f.glow(0.9f, 4).setColorData(Fx.color(f.highlight(), 0x10061A)).spawn(level, p.centre.x, p.centre.y, p.centre.z);
                if (now % 20 == 0) f.sound(() -> SoundEvents.PORTAL_AMBIENT, p.centre, 0.4f, 1.6f);
            }
            case 1 -> { // push: rings breathing out, a bright heart
                if (now % 6 == 0) {
                    int n = f.count(14);
                    for (int i = 0; i < n; i++) {
                        double a = Math.PI * 2 * i / Math.max(1, n);
                        Vec3 v = new Vec3(Math.cos(a), 0, Math.sin(a)).scale(p.radius / 14.0);
                        f.glow(0.35f, 12).setColorData(Fx.color(0xFFFFFF, f.highlight())).setMotion(v.x, v.y, v.z)
                                .spawn(level, p.centre.x, p.centre.y, p.centre.z);
                    }
                }
                f.glow(0.7f, 4).setColorData(Fx.color(0xFFFFFF, f.highlight())).spawn(level, p.centre.x, p.centre.y, p.centre.z);
                if (now % 20 == 0) f.sound(() -> SoundEvents.BEACON_AMBIENT, p.centre, 0.5f, 1.4f);
            }
            default -> { // erasure: the singularity draws its heart; a ring of the relic's colour round it
                for (int i = 0; i < f.count(4); i++) {
                    double a = RANDOM.nextDouble() * Math.PI * 2;
                    Vec3 at = p.centre.add(Math.cos(a) * 1.6, jitter(0.2), Math.sin(a) * 1.6);
                    f.glow(0.3f, 5).setColorData(Fx.color(f.highlight(), f.primary())).spawn(level, at.x, at.y, at.z);
                }
            }
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            FIELDS.clear();
            POINTS.clear();
        }
    }
}
