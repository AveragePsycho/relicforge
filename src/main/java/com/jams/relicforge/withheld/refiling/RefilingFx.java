package com.jams.relicforge.withheld.refiling;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.EffectPrimitives;
import com.jams.relicforge.core.compose.EffectSpec;
import com.jams.relicforge.core.withheld.RefilingRules;
import com.jams.relicforge.effect.RelicScheduler;
import com.jams.relicforge.effect.RelicSounds;
import com.jams.relicforge.support.Allies;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Re-filing suite's payloads, motifs and deliveries in the world (Withheld Index S7): misfiled (sent to a spot near
 * it), cut_and_paste (lifted out and set down in front of you), transposed, wrong_room, cross_referenced, filed_away and
 * filed_under.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class RefilingFx {
    private RefilingFx() {}

    /** Paper flying between two spots: the look of anything re-filed. */
    public static void paper(ServerLevel level, Vec3 a, Vec3 b) {
        Vec3 d = b.subtract(a);
        int n = (int) Math.max(2, Math.min(20, d.length()));
        for (int i = 0; i <= n; i++) {
            Vec3 p = a.add(d.scale(i / (double) n)).add(0, 1, 0);
            SceneFx.play(level, SceneVerb.PUFF, SceneLook.PAPER, p, 0.3f, 1); // was WHITE_ASH
        }
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.PAPER, new Vec3(a.x, a.y + 1, a.z), 0.45f, 2); // was POOF
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.PAPER, new Vec3(b.x, b.y + 1, b.z), 0.45f, 2); // was POOF
        RelicSounds.play(level, b.x, b.y, b.z, SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.2f, 0.7f);
    }

    /** Whether something stands at {@code p}: a floor under it, room for a body. */
    static boolean standable(ServerLevel level, BlockPos p) {
        return level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)
                && level.getBlockState(p).getCollisionShape(level, p).isEmpty()
                && level.getBlockState(p.above()).getCollisionShape(level, p.above()).isEmpty();
    }

    /** A spot to stand near {@code c}, within {@code r} across and a few up or down, or null. */
    @Nullable
    static Vec3 spotNear(ServerLevel level, Vec3 c, int r, boolean far) {
        for (int i = 0; i < 16; i++) {
            int dx = level.random.nextInt(2 * r + 1) - r, dz = level.random.nextInt(2 * r + 1) - r;
            if (far && dx * dx + dz * dz < r * r / 4) continue;
            for (int dy = 3; dy >= -4; dy--) {
                BlockPos q = BlockPos.containing(c.x + dx, c.y + dy, c.z + dz);
                if (standable(level, q)) return Vec3.atBottomCenterOf(q);
            }
        }
        return null;
    }

    static boolean movable(LivingEntity caster, LivingEntity t) {
        return t != caster && t.isAlive() && !EffectPrimitives.boss(t) && !t.isPassenger() && !t.isVehicle() && Allies.pvp(caster, t);
    }

    /** misfiled: it trades places with a spot near it. */
    public static void misfiled(CastContext ctx, LivingEntity t) {
        if (!(t.level() instanceof ServerLevel level) || !movable(ctx.caster(), t)) return;
        Vec3 to = spotNear(level, t.position(), RefilingRules.MISFILE_REACH, true);
        if (to == null) return;
        paper(level, t.position(), to);
        t.teleportTo(to.x, to.y, to.z);
    }

    /** cut_and_paste: it and what stands by it are lifted out and set down in front of you. */
    public static void cutAndPaste(CastContext ctx, LivingEntity t) {
        if (!(t.level() instanceof ServerLevel level) || !movable(ctx.caster(), t)) return;
        LivingEntity caster = ctx.caster();
        List<LivingEntity> cut = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, t.getBoundingBox().inflate(1.5),
                e -> movable(caster, e) && Allies.foe(caster, e)));
        if (!cut.contains(t)) cut.add(t);
        for (LivingEntity e : cut) {
            e.setDeltaMovement(0, 0.35, 0);
            e.hurtMarked = true;
        }
        RelicSounds.play(level, t.getX(), t.getY(), t.getZ(), SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 1f, 0.6f);
        RelicScheduler.later(10, () -> {
            Vec3 ahead = caster.position().add(caster.getLookAngle().multiply(1, 0, 1).normalize().scale(3));
            Vec3 to = standable(level, BlockPos.containing(ahead)) ? Vec3.atBottomCenterOf(BlockPos.containing(ahead)) : spotNear(level, ahead, 2, false);
            if (to == null) return;
            for (LivingEntity e : cut) {
                if (!e.isAlive()) continue;
                paper(level, e.position(), to);
                e.teleportTo(to.x + (level.random.nextDouble() - 0.5) * 0.6, to.y, to.z + (level.random.nextDouble() - 0.5) * 0.6);
                e.setDeltaMovement(0, 0, 0);
                e.hurtMarked = true;
            }
        });
    }

    /** transposed: it trades places with the nearest other foe within {@code radius}. */
    public static void transpose(CastContext ctx, LivingEntity t, double radius) {
        if (!(t.level() instanceof ServerLevel level) || !movable(ctx.caster(), t)) return;
        LivingEntity other = null;
        double best = radius * radius;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, t.getBoundingBox().inflate(radius),
                e -> e != t && movable(ctx.caster(), e) && Allies.foe(ctx.caster(), e))) {
            double d = e.distanceToSqr(t);
            if (d < best) { best = d; other = e; }
        }
        if (other == null) return;
        Vec3 a = t.position(), b = other.position();
        paper(level, a, b);
        t.teleportTo(b.x, b.y, b.z);
        other.teleportTo(a.x, a.y, a.z);
    }

    /** wrong_room: for {@code ticks} it can't find its way (a mob walks off at walls; a player's turned round). */
    public static void wrongRoom(LivingEntity t, int ticks) {
        if (!(t.level() instanceof ServerLevel level) || EffectPrimitives.boss(t)) return;
        if (t instanceof Player p) {
            p.addEffect(new MobEffectInstance(MobEffects.CONFUSION, ticks + 40, 0, false, false, true));
            return;
        }
        if (!(t instanceof Mob m)) return;
        SceneFx.play(level, SceneVerb.PUFF, SceneLook.PAPER, new Vec3(m.getX(), m.getY() + m.getBbHeight(), m.getZ()), 0.45f, 4); // was WHITE_ASH
        for (int i = 0; i < ticks; i += 10) {
            RelicScheduler.later(i, () -> {
                if (!m.isAlive()) return;
                m.setTarget(null);
                Vec3 off = m.position().add(level.random.nextInt(9) - 4, 0, level.random.nextInt(9) - 4);
                m.getNavigation().moveTo(off.x, off.y, off.z, 1.0);
            });
        }
    }

    /** cross_referenced: the last target it hit (within 2 s) and this one are linked, the first taking a share again. */
    private static final Map<UUID, Object[]> CROSS = new ConcurrentHashMap<>();

    public static void crossReference(CastContext ctx, LivingEntity t, double share) {
        if (!(t.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        Object[] was = CROSS.put(ctx.caster().getUUID(), new Object[]{t, now});
        if (was == null || !(was[0] instanceof LivingEntity prev) || prev == t || !prev.isAlive() || prev.level() != level
                || now - (Long) was[1] > RefilingRules.CROSS_WINDOW) return;
        CROSS.remove(ctx.caster().getUUID());
        paper(level, t.position(), prev.position());
        EffectPrimitives.apply(ctx, EffectSpec.of("damage", "share", share), prev, prev.position());
    }

    /** filed_under: a share more if it stands on the same block you do. */
    public static void filedUnder(CastContext ctx, LivingEntity t, double share) {
        LivingEntity c = ctx.caster();
        if (!c.onGround() || !t.onGround()) return;
        if (!c.level().getBlockState(c.getOnPos()).is(t.level().getBlockState(t.getOnPos()).getBlock())) return;
        EffectPrimitives.apply(ctx, EffectSpec.of("damage", "share", share), t, t.position());
        if (t.level() instanceof ServerLevel level)
            SceneFx.play(level, SceneVerb.PUFF, SceneLook.PAPER, new Vec3(t.getX(), t.getY() + 0.1, t.getZ()), 0.6f, 3); // was WHITE_ASH
    }

    // --- filed_away ----------------------------------------------------------------------------------------

    /** The tag on a creature filed away: where it was, and its own flags, to be put back by. */
    static final String FILED = "relicforge_filed_away";

    /** filed_away: gone into a drawer for {@code ticks} (somewhere far over the world, held still), then back. */
    public static void fileAway(CastContext ctx, LivingEntity t, int ticks) {
        if (!(t.level() instanceof ServerLevel level) || !movable(ctx.caster(), t) || t.getPersistentData().contains(FILED)) return;
        if (t instanceof Player p) {
            p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, ticks, 0, false, false, true));
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 2, false, false, true));
            return;
        }
        CompoundTag tag = new CompoundTag();
        tag.putDouble("X", t.getX());
        tag.putDouble("Y", t.getY());
        tag.putDouble("Z", t.getZ());
        tag.putBoolean("NoAI", t instanceof Mob m && m.isNoAi());
        tag.putBoolean("NoGravity", t.isNoGravity());
        tag.putBoolean("Invulnerable", t.isInvulnerable());
        tag.putBoolean("Invisible", t.isInvisible());
        tag.putLong("Until", level.getGameTime() + ticks);
        t.getPersistentData().put(FILED, tag);
        paper(level, t.position(), t.position().add(0, 2, 0));
        RelicSounds.play(level, t.getX(), t.getY(), t.getZ(), SoundEvents.CHISELED_BOOKSHELF_INSERT, SoundSource.PLAYERS, 1.2f, 0.7f);
        if (t instanceof Mob m) m.setNoAi(true);
        t.setNoGravity(true);
        t.setInvulnerable(true);
        t.setInvisible(true);
        t.setDeltaMovement(0, 0, 0);
        t.teleportTo(t.getX(), Math.min(level.getMaxBuildHeight() + 40, t.getY() + 160), t.getZ());
    }

    /** Puts a filed-away creature back where it was, as it was. */
    static void unfile(LivingEntity t) {
        CompoundTag tag = t.getPersistentData().getCompound(FILED);
        t.getPersistentData().remove(FILED);
        if (t instanceof Mob m) m.setNoAi(tag.getBoolean("NoAI"));
        t.setNoGravity(tag.getBoolean("NoGravity"));
        t.setInvulnerable(tag.getBoolean("Invulnerable"));
        t.setInvisible(tag.getBoolean("Invisible"));
        t.teleportTo(tag.getDouble("X"), tag.getDouble("Y"), tag.getDouble("Z"));
        t.setDeltaMovement(0, 0, 0);
        if (t.level() instanceof ServerLevel level) {
            SceneFx.play(level, SceneVerb.PUFF, SceneLook.PAPER, new Vec3(t.getX(), t.getY() + 1, t.getZ()), 0.45f, 3); // was POOF
            RelicSounds.play(level, t.getX(), t.getY(), t.getZ(), SoundEvents.CHISELED_BOOKSHELF_PICKUP, SoundSource.PLAYERS, 1.2f, 0.8f);
        }
    }

    /** A filed-away creature comes back when its time is up (kept on the creature, so a restart can't strand it). */
    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (e.level().isClientSide() || (e.tickCount & 3) != 0 || !e.getPersistentData().contains(FILED)) return;
        if (e.level().getGameTime() >= e.getPersistentData().getCompound(FILED).getLong("Until")) unfile(e);
    }

    @SubscribeEvent
    public static void onStop(ServerStoppingEvent event) {
        CROSS.clear();
    }
}
