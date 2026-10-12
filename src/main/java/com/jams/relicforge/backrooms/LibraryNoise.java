package com.jams.relicforge.backrooms;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.boss.Hearing;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.entity.DepartmentHead;
import com.jams.relicforge.entity.boss.LibraryRoom;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
 * <p>Also the Library's Quiet Study motif ({@link #hush}): a cast made under it makes no noise, and for a moment the
 * creatures it hits that hadn't noticed its caster don't turn on them. And the last relic each player cast here, for the
 * Archivist's Rewrite.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class LibraryNoise {
    private LibraryNoise() {}

    /** How long the Archivist remembers what you last cast (ticks). */
    public static final int REMEMBERS = 600;

    private static final class Ear {
        double meter, made, cast;
        long castAt = Long.MIN_VALUE / 2;
        @Nullable
        RelicGenome last;
        @Nullable
        Vec3 was;
    }

    private static final Map<UUID, Ear> EARS = new HashMap<>();
    /** Casters (players or bearers) whose casts are silent until this game time. */
    private static final Map<UUID, Long> HUSHED = new HashMap<>();

    public static boolean library(Level level) {
        BackroomsLevels.Def d = BackroomsLevels.of(level);
        return d != null && d.id().equals("library");
    }

    /** A player's meter now (0 to Hearing.MAX); 0 for anyone not in the Library. */
    public static double meter(Player p) {
        Ear e = EARS.get(p.getUUID());
        return e == null ? 0 : e.meter;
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

    /** The last relic {@code p} cast in the Library, if within {@link #REMEMBERS}. */
    @Nullable
    public static RelicGenome lastCast(Player p) {
        Ear e = EARS.get(p.getUUID());
        return e == null || e.last == null || p.level().getGameTime() - e.castAt > REMEMBERS ? null : e.last;
    }

    /** Quiet Study: {@code caster}'s casts are silent for the next {@code ticks}. */
    public static void hush(LivingEntity caster, int ticks) {
        // Bearers hush too: forget the long-lapsed ones now and then so the map stays small.
        if (HUSHED.size() > 256) HUSHED.values().removeIf(t -> t < caster.level().getGameTime() - 200);
        HUSHED.put(caster.getUUID(), caster.level().getGameTime() + Math.max(1, ticks));
    }

    public static boolean hushed(LivingEntity e) {
        Long until = HUSHED.get(e.getUUID());
        return until != null && e.level().getGameTime() <= until;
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
        double made = e.made + Hearing.moving(p.isSprinting(), walking, p.isShiftKeyDown()) + (hushed(p) ? 0 : e.cast);
        e.meter = Hearing.step(e.meter, made);
        e.made = 0;
        e.cast = 0;
    }

    @SubscribeEvent
    public static void onJump(LivingEvent.LivingJumpEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) make(p, Hearing.JUMP);
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (event.getPlayer() instanceof ServerPlayer p) make(p, Hearing.BREAK);
    }

    /** Being hit is loud; and the Archivist's blow on someone it has shushed lands harder (LibraryRoom). */
    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        if (event.getAmount() <= 0) return;
        if (event.getEntity() instanceof ServerPlayer p) make(p, Hearing.HURT);
        if (event.getSource().getEntity() instanceof DepartmentHead h && h.levelId().equals("library")
                && h.level() instanceof ServerLevel sl) {
            event.setAmount(LibraryRoom.blow(h, sl, event.getEntity(), event.getAmount()));
        }
    }

    /** A quiet cast's hit doesn't turn a creature that hadn't noticed its caster on them. */
    @SubscribeEvent
    public static void onTarget(LivingChangeTargetEvent event) {
        LivingEntity next = event.getNewTarget();
        if (next == null || !(event.getEntity() instanceof Mob m) || m.getTarget() != null || HUSHED.isEmpty()) return;
        if (hushed(next)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        EARS.remove(event.getEntity().getUUID());
        HUSHED.remove(event.getEntity().getUUID());
    }
}
