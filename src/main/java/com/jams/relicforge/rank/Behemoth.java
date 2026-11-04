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
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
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
 *
 * <p>rf135: its body is the calamity's ({@link BehemothCalamity#body}). A winged one takes off and climbs while
 * jump is held and flies the way its rider looks; a cast makes it dive on what's below and slam where it hits. A
 * sea one swims the way its rider looks (jump held rises), and its rider breathes water for the whole ride. A
 * line over the hotbar says how long is left and what cast and jump do now. Coming off one high up, the rider
 * drifts down; coming off one under water, they keep breathing a little while.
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
        final String body;
        long nextSlam, nextLeap;
        boolean mounted;

        Mount(CastContext ctx, ServerPlayer rider, MutantFacsimile beast, double slam, long until, String body) {
            this.body = body;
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
        String body = BehemothCalamity.body(c);
        // Abyss step 6 (Q104 A): a relic the Leviathan gave raises a small Leviathan.
        if (leviathan(ctx)) body = BehemothCalamity.LEVIATHAN;
        MutantFacsimile beast = MutantFacsimile.behemoth(level, p, body);
        if (beast == null) return false;
        beast.setCustomName(ctx.genome().rank().calamity().none() ? net.minecraft.network.chat.Component.translatable("calamity.relicforge.behemoth")
                : net.minecraft.network.chat.Component.literal(com.jams.relicforge.core.rank.Calamities.name(ctx.genome().rank().calamity())));
        int ticks = (c.integer("seconds", 25) * 20) + MutantFacsimile.MOUNT_RISE;
        MOUNTS.put(p.getUUID(), new Mount(ctx.withIntensity(1.0), p, beast, c.num("slam", 1.5), level.getGameTime() + ticks, body));
        // In its chest from the start (rf159): they rise out of the ground inside it, rather than climbing in at the top.
        if (p.startRiding(beast, true)) com.jams.relicforge.advancement.CodeAdvancements.award(p, "field/behemoth");
        Visuals.send(level, VfxPacket.Kind.BEHEMOTH, ctx.genome(), p.position(), Vec3.ZERO, beast.getBbWidth(), 1);
        com.jams.relicforge.entity.MobVoice.playAt(level, p.getX(), p.getY(), p.getZ(), Behemoth.RISE, SoundSource.PLAYERS, 1f, 1f);
        return true;
    };

    /**
     * A cast press while riding: it slams the ground ahead; on the wing it dives the way its rider looks and
     * slams where it hits; swimming, it slams the water ahead of it. True if the press was this.
     */
    public static boolean press(ServerPlayer p) {
        Mount m = MOUNTS.get(p.getUUID());
        if (m == null || !m.mounted || m.beast.emerging()) return m != null;
        long now = p.level().getGameTime();
        if (now < m.nextSlam || m.beast.mountLeaping() || m.beast.mountDiving()) return true;
        m.nextSlam = now + BehemothCalamity.SLAM_EVERY;
        if (m.beast.mountFlying()) {
            m.beast.mountDive(p.getLookAngle());
            return true;
        }
        if (m.body.equals(BehemothCalamity.LEVIATHAN)) {
            coil(m);
            return true;
        }
        float pitch = m.beast.mountSwimming() ? p.getXRot() : 0;
        Vec3 ahead = Vec3.directionFromRotation(pitch, m.beast.getYRot()).scale(SLAM_AHEAD + m.beast.getBbWidth() / 2);
        slam(m, m.beast.position().add(ahead), SLAM_RADIUS, m.slam);
        return true;
    }

    /** Its slam and leap are ready again (rf152: /relicforge refill). */
    public static void refill(ServerPlayer p) {
        Mount m = MOUNTS.get(p.getUUID());
        if (m == null) return;
        m.nextSlam = 0;
        m.nextLeap = 0;
    }

    /** The jump key going down while riding: it leaps (a winged or swimming one climbs instead). True if it was this. */
    public static boolean jump(ServerPlayer p) {
        return jump(p, true);
    }

    /** The jump key going down or up while riding (rf135: held, a winged one climbs and a swimming one rises). */
    public static boolean jump(ServerPlayer p, boolean down) {
        Mount m = MOUNTS.get(p.getUUID());
        if (m == null || !m.mounted || m.beast.emerging()) return m != null;
        m.beast.mountClimb(down);
        if (!down || m.beast.mountWinged() || m.beast.mountSwimming()) return true;
        long now = p.level().getGameTime();
        if (now < m.nextLeap || !m.beast.onGround()) return true;
        m.nextLeap = now + LEAP_EVERY;
        Vec3 ahead = Vec3.directionFromRotation(0, m.beast.getYRot()).scale(LEAP);
        m.beast.mountLeap(m.beast.position().add(ahead));
        return true;
    }

    /** Whether the relic cast is one the Leviathan gave (it carries an Abyss entry), or carries its boon. */
    static boolean leviathan(CastContext ctx) {
        if ("leviathan".equals(ctx.genome().boon())) return true;
        return com.jams.relicforge.core.axis.Provenance.originsOf(ctx.genome(), com.jams.relicforge.RelicContent.pool())
                .contains(com.jams.relicforge.core.axis.Provenance.ABYSS);
    }

    /** How far a small Leviathan's coil reaches round it, and how long what it catches is held. */
    static final double COIL_RADIUS = 6;
    static final int COIL_HOLD = 30;

    /**
     * A small Leviathan's cast (Abyss step 6, instead of a slam): it whips round in a ring of its own body, and what's in
     * the ring is dragged in against it, held and squeezed (the relic's payloads at its slam).
     */
    private static void coil(Mount m) {
        ServerLevel level = m.ctx.level();
        Vec3 at = m.beast.position().add(0, m.beast.getBbHeight() * 0.4, 0);
        m.beast.mountSlam(at, COIL_RADIUS);
        for (LivingEntity e : Targeting.inArea(m.ctx, at, COIL_RADIUS)) {
            if (e == m.beast || e == m.rider) continue;
            PayloadApplier.applyTo(m.ctx.withIntensity(m.slam), e);
            Vec3 in = at.subtract(e.position());
            e.setDeltaMovement(in.scale(0.25));
            e.hurtMarked = true;
            e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, COIL_HOLD, 3, false, true, true));
        }
        Visuals.send(level, VfxPacket.Kind.BEHEMOTH, m.ctx.genome(), at, Vec3.ZERO, (float) COIL_RADIUS, 2);
        com.jams.relicforge.entity.MobVoice.playAt(level, at.x, at.y, at.z, COIL, SoundSource.PLAYERS, 1f, 1f);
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
        com.jams.relicforge.entity.MobVoice.playAt(level, at.x, at.y, at.z, SLAM, SoundSource.PLAYERS, 1f, 1f);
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
            if (beast.mountDived()) slam(m, beast.position(), SLAM_RADIUS, m.slam);
            if (!m.mounted) continue;
            long now = p.level().getGameTime();
            if (sea(m.body) && now % 20 == 0) {
                p.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 60, 0, true, false, true));
            }
            if (now % 5 == 0) p.displayClientMessage(readout(m, now), true);
        }
    }

    private static boolean sea(String body) {
        return body.equals(BehemothCalamity.SEA) || body.equals(BehemothCalamity.LEVIATHAN);
    }

    /** The line over the hotbar: its name, the seconds left, and what cast and jump do right now. */
    private static Component readout(Mount m, long now) {
        MutantFacsimile beast = m.beast;
        String cast = beast.mountFlying() ? "dive" : m.body.equals(BehemothCalamity.LEVIATHAN) ? "coil" : "slam";
        Component castPart = now < m.nextSlam || beast.mountDiving()
                ? Component.translatable("message.relicforge.behemoth.wait", Component.translatable("message.relicforge.behemoth." + cast),
                        String.format(java.util.Locale.ROOT, "%.1f", Math.max(0, m.nextSlam - now) / 20.0))
                : Component.translatable("message.relicforge.behemoth." + cast);
        String jumpKey = beast.mountSwimming() ? "rise" : beast.mountFlying() ? "climb" : beast.mountWinged() ? "take_off" : "leap";
        Component jumpPart = jumpKey.equals("leap") && now < m.nextLeap
                ? Component.translatable("message.relicforge.behemoth.wait", Component.translatable("message.relicforge.behemoth.leap"),
                        String.format(java.util.Locale.ROOT, "%.1f", (m.nextLeap - now) / 20.0))
                : Component.translatable("message.relicforge.behemoth." + jumpKey);
        return Component.translatable("message.relicforge.behemoth.ride", beast.getDisplayName(), Math.max(0, (m.until - now + 19) / 20),
                castPart, jumpPart);
    }

    /** Polish P6: the Behemoth's own lead layers (tools/gen_flesh_sounds.py) where the Warden and the Ravager led. */
    private static net.minecraft.sounds.SoundEvent own(String id) {
        return net.minecraft.sounds.SoundEvent.createVariableRangeEvent(com.jams.relicforge.RelicForge.id(id));
    }

    // rf557 (audit P11 E): the Behemoth is a Mutant body, so it speaks as one (layered, subtitled cues), not "Explosion".
    private static final com.jams.relicforge.entity.MobVoice.Cue RISE = com.jams.relicforge.entity.MobVoice.cue("behemoth.rise",
            com.jams.relicforge.entity.MobVoice.l(own("behemoth.rise"), 2.0f, 1f, 0),
            com.jams.relicforge.entity.MobVoice.l(SoundEvents.ROOTED_DIRT_BREAK, 1.2f, 0.5f, 4));
    private static final com.jams.relicforge.entity.MobVoice.Cue COIL = com.jams.relicforge.entity.MobVoice.cue("behemoth.coil",
            com.jams.relicforge.entity.MobVoice.l(own("behemoth.coil"), 1.6f, 1f, 0),
            com.jams.relicforge.entity.MobVoice.l(SoundEvents.CHAIN_PLACE, 1.6f, 0.5f, 0),
            com.jams.relicforge.entity.MobVoice.l(SoundEvents.HONEY_BLOCK_SLIDE, 1.0f, 0.5f, 2));
    private static final com.jams.relicforge.entity.MobVoice.Cue SLAM = com.jams.relicforge.entity.MobVoice.cue("behemoth.slam",
            com.jams.relicforge.entity.MobVoice.l(own("behemoth.slam"), 1.8f, 1f, 0),
            com.jams.relicforge.entity.MobVoice.l(SoundEvents.DEEPSLATE_BREAK, 1.4f, 0.5f, 0),
            com.jams.relicforge.entity.MobVoice.l(SoundEvents.BONE_BLOCK_BREAK, 1.0f, 0.5f, 2));
    private static final com.jams.relicforge.entity.MobVoice.Cue SINK = com.jams.relicforge.entity.MobVoice.cue("behemoth.sink",
            com.jams.relicforge.entity.MobVoice.l(own("behemoth.sink"), 1.8f, 1f, 0),
            com.jams.relicforge.entity.MobVoice.l(SoundEvents.ROOTED_DIRT_BREAK, 1.5f, 0.5f, 0),
            com.jams.relicforge.entity.MobVoice.l(SoundEvents.BONE_BLOCK_BREAK, 1.0f, 0.5f, 6));

    /**
     * rf557 (audit P11 E): whether {@code beast} is a living Behemoth with its rider's timer running. The mount lives only
     * in memory, so after a crash a saved beast came back with no timer, no shield and nothing to end it, and re-seated
     * its owner on a free Mutant to steer: such a beast now crumbles at once (MutantFacsimile.tickMount).
     */
    public static boolean active(@javax.annotation.Nullable java.util.UUID rider, net.minecraft.world.entity.Entity beast) {
        Mount m = rider == null ? null : MOUNTS.get(rider);
        return m != null && m.beast == beast;
    }

    /** It crumbles back into the ground and its rider drops. */
    private static void crumble(Mount m) {
        if (MOUNTS.remove(m.rider.getUUID()) == null) return;
        MutantFacsimile beast = m.beast;
        if (m.rider.getVehicle() == beast) m.rider.stopRiding();
        if (beast.level() instanceof ServerLevel level && !beast.isRemoved()) {
            Visuals.send(level, VfxPacket.Kind.BEHEMOTH, m.ctx.genome(), beast.position(), new Vec3(0, beast.getBbHeight(), 0), beast.getBbWidth(), 0);
            com.jams.relicforge.entity.MobVoice.playAt(level, beast.getX(), beast.getY(), beast.getZ(), SINK, SoundSource.PLAYERS, 1f, 1f);
        }
        // Off one high up, they drift down; off one under water, they keep breathing long enough to come up.
        if (!beast.onGround() && !beast.isInWater()) m.rider.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 120, 0, true, false, true));
        if (sea(m.body)) m.rider.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 200, 0, true, false, true));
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
