package com.jams.relicforge.rank;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.PayloadApplier;
import com.jams.relicforge.cast.Targeting;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.rank.BehemothCalamity;
import com.jams.relicforge.core.rite.Rite;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.entity.MutantFacsimile;
import com.jams.relicforge.network.VfxPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Behemoth in play (rf127, core.rank.BehemothCalamity): a Mutant Facsimile body rises out of the ground under the
 * caster ({@link MutantFacsimile#behemoth}) and they ride it for the calamity's seconds. It goes where they steer;
 * a cast press makes it slam the ground in front (the relic's payloads at {@code slam}, everything near thrown
 * away), at most every {@link BehemothCalamity#SLAM_EVERY} ticks; jump makes it leap the way they face, and its
 * landing is a smaller slam. Blows meant for the rider land on the beast. When its time is up, or the rider gets
 * off, it crumbles into the ground. In memory only.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Behemoth {
    private Behemoth() {}

    /** The slam's reach and how far ahead of the beast it lands; how far a leap goes; a landing's share of a slam. */
    static final double SLAM_RADIUS = 4.5, SLAM_AHEAD = 2.5, LEAP = 9, LANDING = 0.6;
    static final int LEAP_EVERY = 40;

    static final class Mount {
        final CastContext ctx;
        final ServerPlayer rider;
        final MutantFacsimile beast;
        final double slam;
        final long until;
        long nextSlam, nextLeap;
        boolean mounted;

        Mount(CastContext ctx, ServerPlayer rider, MutantFacsimile beast, double slam, long until) {
            this.ctx = ctx;
            this.rider = rider;
            this.beast = beast;
            this.slam = slam;
            this.until = until;
        }
    }

    private static final Map<UUID, Mount> MOUNTS = new HashMap<>();

    static final CalamityHandler HANDLER = (CastContext ctx, Rite c) -> {
        if (!(ctx.caster() instanceof ServerPlayer p) || MOUNTS.containsKey(p.getUUID()) || Possession.possessing(p)) return false;
        ServerLevel level = p.serverLevel();
        p.stopRiding();
        MutantFacsimile beast = MutantFacsimile.behemoth(level, p);
        if (beast == null) return false;
        beast.setCustomName(net.minecraft.network.chat.Component.literal(ctx.genome().rank().calamity().none() ? "Behemoth"
                : com.jams.relicforge.core.rank.Calamities.name(ctx.genome().rank().calamity())));
        int ticks = (c.integer("seconds", 25) * 20) + MutantFacsimile.MOUNT_RISE;
        MOUNTS.put(p.getUUID(), new Mount(ctx.withIntensity(1.0), p, beast, c.num("slam", 1.5), level.getGameTime() + ticks));
        // Lifted clear as it comes up under them.
        p.setDeltaMovement(0, 0.6, 0);
        p.hurtMarked = true;
        Visuals.send(level, VfxPacket.Kind.BEHEMOTH, ctx.genome(), p.position(), Vec3.ZERO, beast.getBbWidth(), 1);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.WARDEN_EMERGE, SoundSource.PLAYERS, 2.0f, 0.7f);
        RelicSounds.play(level, p.getX(), p.getY(), p.getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.2f, 0.5f);
        return true;
    };

    /** A cast press while riding: it slams. True if the press was this. */
    public static boolean press(ServerPlayer p) {
        Mount m = MOUNTS.get(p.getUUID());
        if (m == null || !m.mounted) return m != null;
        long now = p.level().getGameTime();
        if (now < m.nextSlam || m.beast.mountLeaping()) return true;
        m.nextSlam = now + BehemothCalamity.SLAM_EVERY;
        Vec3 ahead = Vec3.directionFromRotation(0, m.beast.getYRot()).scale(SLAM_AHEAD + m.beast.getBbWidth() / 2);
        slam(m, m.beast.position().add(ahead), SLAM_RADIUS, m.slam);
        return true;
    }

    /** The jump key while riding: it leaps. True if it was this. */
    public static boolean jump(ServerPlayer p) {
        Mount m = MOUNTS.get(p.getUUID());
        if (m == null || !m.mounted) return m != null;
        long now = p.level().getGameTime();
        if (now < m.nextLeap || !m.beast.onGround()) return true;
        m.nextLeap = now + LEAP_EVERY;
        Vec3 ahead = Vec3.directionFromRotation(0, m.beast.getYRot()).scale(LEAP);
        m.beast.mountLeap(m.beast.position().add(ahead));
        return true;
    }

    private static void slam(Mount m, Vec3 at, double radius, double share) {
        ServerLevel level = m.ctx.level();
        m.beast.mountSlam(at, radius);
        for (LivingEntity e : Targeting.inArea(m.ctx, at, radius)) {
            if (e == m.beast || e == m.rider) continue;
            PayloadApplier.applyTo(m.ctx.withIntensity(share), e);
            Vec3 out = e.position().subtract(at).multiply(1, 0, 1);
            out = out.lengthSqr() < 1e-4 ? Vec3.directionFromRotation(0, m.beast.getYRot()) : out.normalize();
            e.setDeltaMovement(e.getDeltaMovement().add(out.scale(1.1)).add(0, 0.55, 0));
            e.hurtMarked = true;
        }
        Visuals.send(level, VfxPacket.Kind.BEHEMOTH, m.ctx.genome(), at, Vec3.ZERO, (float) radius, 2);
        RelicSounds.play(level, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.4f, 0.6f);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || MOUNTS.isEmpty()) return;
        for (Mount m : List.copyOf(MOUNTS.values())) {
            ServerPlayer p = m.rider;
            MutantFacsimile beast = m.beast;
            if (!m.mounted && p.getVehicle() == beast) m.mounted = true;
            boolean over = p.level().getGameTime() >= m.until || p.isRemoved() || !p.isAlive() || beast.isRemoved() || !beast.isAlive()
                    || m.mounted && p.getVehicle() != beast;
            if (over) {
                crumble(m);
                continue;
            }
            if (beast.mountLanded()) slam(m, beast.position(), SLAM_RADIUS * 0.8, m.slam * LANDING);
        }
    }

    /** It crumbles back into the ground and its rider drops. */
    private static void crumble(Mount m) {
        if (MOUNTS.remove(m.rider.getUUID()) == null) return;
        MutantFacsimile beast = m.beast;
        if (m.rider.getVehicle() == beast) m.rider.stopRiding();
        if (beast.level() instanceof ServerLevel level && !beast.isRemoved()) {
            Visuals.send(level, VfxPacket.Kind.BEHEMOTH, m.ctx.genome(), beast.position(), new Vec3(0, beast.getBbHeight(), 0), beast.getBbWidth(), 0);
            RelicSounds.play(level, beast.getX(), beast.getY(), beast.getZ(), SoundEvents.WARDEN_DIG, SoundSource.PLAYERS, 1.8f, 0.6f);
            RelicSounds.play(level, beast.getX(), beast.getY(), beast.getZ(), SoundEvents.ROOTED_DIRT_BREAK, SoundSource.PLAYERS, 1.5f, 0.5f);
        }
        if (!beast.isRemoved()) beast.discard();
        m.rider.fallDistance = 0;
        CalamityService.ended(m.rider, m.ctx.genome());
    }

    /** What was meant for the rider lands on the beast; the beast never hurts its rider. */
    @SubscribeEvent
    public static void onAttack(LivingAttackEvent event) {
        if (MOUNTS.isEmpty() || event.getEntity().level().isClientSide()) return;
        if (event.getEntity() instanceof ServerPlayer p) {
            Mount m = MOUNTS.get(p.getUUID());
            if (m == null || !m.mounted || event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
            event.setCanceled(true);
            if (event.getSource().getEntity() != m.beast && event.getSource().getEntity() != p) m.beast.hurt(event.getSource(), event.getAmount());
        } else if (event.getEntity() instanceof MutantFacsimile beast && beast.isMount()
                && event.getSource().getEntity() != null && event.getSource().getEntity().getUUID().equals(beast.mountOf())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        Mount m = MOUNTS.get(event.getEntity().getUUID());
        if (m != null) crumble(m);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        for (Mount m : List.copyOf(MOUNTS.values())) crumble(m);
    }
}
