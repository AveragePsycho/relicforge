package com.jams.relicforge.rank;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.rank.ArmouryCalamity;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.RelicProjectile;
import com.jams.relicforge.network.VfxPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * Armoury of Ages (rf124, core.rank.ArmouryCalamity): gates open in a fan in the air behind the caster
 * and stay where they opened; for a few seconds conjured weapons of every form fly out of them at
 * whatever the caster is looking at. Each is a real thrown relic ({@link RelicProjectile}, flying as
 * that form's weapon) carrying the relic's payload at the calamity's share; one that misses lodges in
 * the ground for a moment and crumbles.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Armoury {
    private Armoury() {}

    /** How far behind the caster the fan of gates stands, and how wide and high it spreads. */
    static final double BACK = 1.6, SPREAD = 4.2, RISE = 2.4;
    static final float GATE_HALF = 0.75f;
    /** How far the caster's aim reaches for the weapons. */
    static final double AIM = 48;
    private static final RandomSource RNG = RandomSource.create();

    static final class Volley {
        final CastContext ctx;
        final ServerPlayer caster;
        final Rite rite;
        final List<Vec3> gates = new ArrayList<>();
        final Vec3 facing;
        final long end;
        double owed;

        Volley(CastContext ctx, ServerPlayer caster, Rite rite) {
            this.ctx = ctx;
            this.caster = caster;
            this.rite = rite;
            Vec3 look = caster.getLookAngle();
            Vec3 flat = new Vec3(look.x, 0, look.z);
            this.facing = flat.lengthSqr() < 1e-4 ? new Vec3(0, 0, 1) : flat.normalize();
            Vec3 side = new Vec3(0, 1, 0).cross(facing).normalize();
            int n = Math.max(1, rite.integer("gates", 5));
            Vec3 base = caster.getEyePosition().subtract(facing.scale(BACK));
            for (int i = 0; i < n; i++) {
                // A shallow arc: the middle gates highest and furthest back, the wings lower and forward.
                double t = n == 1 ? 0 : (i / (double) (n - 1)) * 2 - 1;
                Vec3 at = base.add(side.scale(t * SPREAD)).add(0, RISE * (1 - 0.55 * t * t) - 0.4, 0)
                        .add(facing.scale(0.9 * t * t)).add(RNG.nextGaussian() * 0.15, RNG.nextGaussian() * 0.2, 0);
                gates.add(at);
            }
            this.end = ctx.level().getGameTime() + Math.round(rite.num("seconds", 6) * 20);
        }
    }

    private static final List<Volley> ACTIVE = new ArrayList<>();

    static final CalamityHandler HANDLER = (CastContext ctx, Rite c) -> {
        if (!(ctx.caster() instanceof ServerPlayer p)) return false;
        Volley v = new Volley(ctx, p, c);
        ACTIVE.add(v);
        for (Vec3 g : v.gates) open(v, g);
        RelicSounds.play(ctx.level(), p.getX(), p.getY() + 2, p.getZ(), SoundEvents.ENDER_CHEST_OPEN, SoundSource.PLAYERS, 1.6f, 0.5f);
        RelicSounds.play(ctx.level(), p.getX(), p.getY() + 2, p.getZ(), SoundEvents.ARMOR_EQUIP_NETHERITE, SoundSource.PLAYERS, 1.6f, 0.6f);
        return true;
    };

    private static void open(Volley v, Vec3 g) {
        Visuals.send(v.ctx.level(), VfxPacket.Kind.PORTAL, v.ctx.genome(), g, g.add(v.facing), GATE_HALF, GATE_HALF * 1.25f);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) return;
        for (Volley v : List.copyOf(ACTIVE)) {
            long now = v.ctx.level().getGameTime();
            if (now >= v.end || !v.caster.isAlive() || v.caster.level() != v.ctx.level()) {
                close(v);
                continue;
            }
            if (now % 8 == 0) for (Vec3 g : v.gates) open(v, g);
            v.owed += v.rite.num("rate", 6) / 20.0;
            while (v.owed >= 1) {
                v.owed -= 1;
                loose(v);
            }
        }
    }

    /** One weapon out of a gate at what the caster looks at. */
    private static void loose(Volley v) {
        Vec3 gate = v.gates.get(RNG.nextInt(v.gates.size()));
        Vec3 target = aim(v.caster).add(RNG.nextGaussian() * 0.5, RNG.nextGaussian() * 0.35, RNG.nextGaussian() * 0.5);
        Vec3 start = gate.add(v.facing.scale(0.3));
        Vec3 dir = target.subtract(start);
        if (dir.lengthSqr() < 1e-4) dir = v.facing;
        String form = ArmouryCalamity.WEAPON_FORMS.get(RNG.nextInt(ArmouryCalamity.WEAPON_FORMS.size()));
        RelicProjectile.launchArms(v.ctx, start, dir.normalize(), v.rite.num("share", 0.35), form);
        if (RNG.nextFloat() < 0.5f) {
            RelicSounds.play(v.ctx.level(), start.x, start.y, start.z, SoundEvents.TRIDENT_THROW, SoundSource.PLAYERS, 0.7f,
                    0.8f + RNG.nextFloat() * 0.5f);
        }
    }

    /** The point the caster's look meets: a creature in line, else a block, else the far end. */
    private static Vec3 aim(ServerPlayer p) {
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle(), far = eye.add(look.scale(AIM));
        HitResult block = p.level().clip(new net.minecraft.world.level.ClipContext(eye, far, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, p));
        Vec3 end = block.getType() == HitResult.Type.MISS ? far : block.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(p.level(), p, eye, end, new AABB(eye, end).inflate(1.5),
                e -> com.jams.relicforge.cast.Targeting.body(e) instanceof LivingEntity le && le != p && !e.isSpectator() && e.isPickable(), 1.0f);
        if (hit != null) {
            Entity e = hit.getEntity();
            return e.getBoundingBox().getCenter();
        }
        return end;
    }

    private static void close(Volley v) {
        ACTIVE.remove(v);
        for (Vec3 g : v.gates) {
            Visuals.send(v.ctx.level(), VfxPacket.Kind.PORTAL_CLOSE, v.ctx.genome(), g, g.add(v.facing), GATE_HALF, GATE_HALF * 1.25f);
        }
        RelicSounds.play(v.ctx.level(), v.caster.getX(), v.caster.getY() + 2, v.caster.getZ(), SoundEvents.ENDER_CHEST_CLOSE,
                SoundSource.PLAYERS, 1.4f, 0.5f);
        CalamityService.ended(v.caster, v.ctx.genome());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ACTIVE.clear();
    }
}
