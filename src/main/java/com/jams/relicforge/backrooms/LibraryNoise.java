package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.boss.Hearing;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.entity.DepartmentHead;
import com.jams.relicforge.entity.boss.LibraryRoom;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The noise players make in the Library (rf291, Backrooms bosses step 4), which its Archivist hunts by (design 3.8;
 * the numbers are core.backrooms.boss.Hearing's). Each player there has a meter that sprinting, walking, jumping,
 * casting, breaking blocks and being hit fill and that drains all the time. Kept here on the server only and never
 * saved: after a restart everyone starts quiet, which leaves a fight sane.
 *
 * <p>Also the Library's Quiet Study motif ({@link #hush}): a cast made under it makes no noise (so it neither fills the
 * meter nor wakes the Archivist), and for a moment the creatures that cast strikes that hadn't noticed its caster don't
 * turn on them ({@link #onTarget}). And the last relic each player cast here, for the Archivist's Rewrite. And striking
 * the Archivist gives you away however quietly you did it ({@link #onHurt}).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class LibraryNoise {
    private LibraryNoise() {}

    /** How long the Archivist remembers what you last cast (ticks). */
    public static final int REMEMBERS = 600;

    private static final class Ear {
        double meter, made, cast;
        /** rf291: the cast waiting to land on the meter was a quiet one (Quiet Study): it adds nothing. */
        boolean quiet;
        long castAt = Long.MIN_VALUE / 2;
        @Nullable
        RelicGenome last;
        @Nullable
        Vec3 was;
    }

    private static final Map<UUID, Ear> EARS = new HashMap<>();
    /** Casters (players or bearers) whose quiet cast's hits are still landing until this game time, and for how long it holds. */
    private static final Map<UUID, Hush> HUSHED = new HashMap<>();
    /**
     * rf291: creatures a quiet cast struck before they'd noticed its caster: whom they mustn't turn on, until when. Only
     * these: Quiet Study never stops anything else taking anyone as a target (retaliation for an ordinary blow, a mob
     * that sees you anyway, a Department Head).
     */
    private static final Map<UUID, Hush> UNNOTICED = new HashMap<>();

    private record Hush(UUID who, long until, int ticks) {}

    public static boolean library(Level level) {
        BackroomsLevels.Def d = BackroomsLevels.of(level);
        return d != null && d.id().equals("library");
    }

    /** A player's meter now (0 to Hearing.MAX); 0 for anyone not in the Library. */
    public static double meter(Player p) {
        Ear e = EARS.get(p.getUUID());
        return e == null ? 0 : e.meter;
    }

    /** rf293: sets a player's meter (/relicforge backrooms noise); it drains as ever from there. False outside the Library. */
    public static boolean set(ServerPlayer p, double meter) {
        if (p.isSpectator() || !library(p.level())) return false;
        EARS.computeIfAbsent(p.getUUID(), k -> new Ear()).meter = Math.max(0, Math.min(Hearing.MAX, meter));
        return true;
    }

    /** Noise made in the Library (it lands on the meter at the end of the player's tick). */
    public static void make(Player p, double amount) {
        if (p.level().isClientSide || p.isSpectator() || !library(p.level())) return;
        EARS.computeIfAbsent(p.getUUID(), k -> new Ear()).made += amount;
    }

    /** A cast: noise (unless the cast was a quiet one), and remembered for the Archivist's Rewrite. */
    public static void cast(ServerPlayer p, @Nullable RelicGenome g) {
        if (!library(p.level())) return;
        Ear e = EARS.computeIfAbsent(p.getUUID(), k -> new Ear());
        e.cast = Hearing.CAST;
        if (g != null) {
            e.last = g;
            e.castAt = p.level().getGameTime();
        }
    }

    /**
     * rf291: {@code p} gave themselves away (they struck the Archivist): their meter jumps to at least {@code atLeast} at
     * once, then drains as ever.
     */
    public static void givenAway(ServerPlayer p, double atLeast) {
        if (p.isSpectator() || !library(p.level())) return;
        Ear e = EARS.computeIfAbsent(p.getUUID(), k -> new Ear());
        e.meter = Math.max(e.meter, Math.min(Hearing.MAX, atLeast));
    }

    /** The last relic {@code p} cast in the Library, if within {@link #REMEMBERS}. */
    @Nullable
    public static RelicGenome lastCast(Player p) {
        Ear e = EARS.get(p.getUUID());
        return e == null || e.last == null || p.level().getGameTime() - e.castAt > REMEMBERS ? null : e.last;
    }

    /**
     * Quiet Study, on the cast it's part of: that cast makes no noise (rf291: this one only; the next cast, unless it's
     * quiet too, is heard as ever), and the creatures it strikes within the next {@code ticks} that hadn't noticed
     * {@code caster} don't turn on them for {@code ticks} after (see {@link #onTarget}).
     */
    public static void hush(LivingEntity caster, int ticks) {
        long now = caster.level().getGameTime();
        int t = Math.max(1, ticks);
        if (caster instanceof ServerPlayer p && library(p.level())) EARS.computeIfAbsent(p.getUUID(), k -> new Ear()).quiet = true;
        // Bearers hush too: forget the long-lapsed ones now and then so the maps stay small.
        if (HUSHED.size() > 256) HUSHED.values().removeIf(h -> h.until < now - 200);
        if (UNNOTICED.size() > 256) UNNOTICED.values().removeIf(h -> h.until < now - 200);
        HUSHED.put(caster.getUUID(), new Hush(caster.getUUID(), now + t, t));
    }

    /** Whether {@code e}'s last quiet cast is still landing (its hits now are that cast's). */
    public static boolean hushed(LivingEntity e) {
        Hush h = HUSHED.get(e.getUUID());
        return h != null && e.level().getGameTime() <= h.until;
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        if (!library(p.level()) || p.isSpectator() || p.isCreative()) {
            if (EARS.remove(p.getUUID()) != null) HUSHED.remove(p.getUUID());
            return;
        }
        Ear e = EARS.computeIfAbsent(p.getUUID(), k -> new Ear());
        Vec3 now = p.position();
        boolean walking = e.was != null && now.subtract(e.was).horizontalDistanceSqr() > 0.0025 && p.onGround();
        e.was = now;
        double made = e.made + Hearing.moving(p.isSprinting(), walking, p.isShiftKeyDown()) + (e.quiet ? 0 : e.cast);
        e.meter = Hearing.step(e.meter, made);
        e.made = 0;
        e.cast = 0;
        e.quiet = false;
    }

    @SubscribeEvent
    public static void onJump(LivingEvent.LivingJumpEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) make(p, Hearing.JUMP);
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (event.getPlayer() instanceof ServerPlayer p) make(p, Hearing.BREAK);
    }

    /**
     * Being hit is loud; the Archivist's own blow on someone it has shushed lands harder (LibraryRoom.blow); and a quiet
     * cast's hit on a creature that hadn't noticed its caster is noted for {@link #onTarget}. (Striking the Archivist
     * gives the striker away, from any range and however quietly: LibraryRoom.hurt, {@link #givenAway}.)
     */
    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        if (event.getAmount() <= 0) return;
        LivingEntity victim = event.getEntity();
        DamageSource source = event.getSource();
        if (victim instanceof ServerPlayer p) make(p, Hearing.HURT);
        if (source.getEntity() instanceof DepartmentHead h && h.levelId().equals("library") && h.level() instanceof ServerLevel sl
                && LibraryRoom.ownBlow(h, source)) {
            event.setAmount(LibraryRoom.blow(h, sl, victim, event.getAmount()));
        }
        // rf291: Quiet Study: only the cast's own hits (a projectile's, or a relic's damage), not the caster's sword arm;
        // never a Department Head (it knows who struck it: LibraryRoom.struck), never a creature already after them.
        if (!HUSHED.isEmpty() && source.getEntity() instanceof LivingEntity by && victim instanceof Mob m && !(m instanceof DepartmentHead)
                && m != by && m.getTarget() != by && hushed(by)
                && (source.getDirectEntity() != by || source.is(com.jams.relicforge.registry.ModDamageTypes.VARIANT))) {
            Hush h = HUSHED.get(by.getUUID());
            UNNOTICED.put(m.getUUID(), new Hush(by.getUUID(), m.level().getGameTime() + h.ticks, h.ticks));
        }
    }

    /**
     * rf291: a creature a quiet cast struck before it had noticed the caster doesn't turn on them for a moment. Only
     * that creature and only on that caster; never a Department Head close enough to touch them (Hearing.TOUCH).
     */
    @SubscribeEvent
    public static void onTarget(LivingChangeTargetEvent event) {
        if (UNNOTICED.isEmpty()) return;
        LivingEntity next = event.getNewTarget();
        if (next == null || !(event.getEntity() instanceof Mob m)) return;
        Hush h = UNNOTICED.get(m.getUUID());
        if (h == null) return;
        if (m.level().getGameTime() > h.until) {
            UNNOTICED.remove(m.getUUID());
            return;
        }
        if (!h.who.equals(next.getUUID()) || m.getTarget() == next) return;
        if (m instanceof DepartmentHead && m.distanceTo(next) <= Hearing.TOUCH) return;
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        EARS.remove(event.getEntity().getUUID());
        HUSHED.remove(event.getEntity().getUUID());
        UNNOTICED.values().removeIf(h -> h.who.equals(event.getEntity().getUUID()));
    }
}
