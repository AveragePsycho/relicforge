package com.jams.relicforge.strange;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.CastContext;
import com.jams.relicforge.cast.Props;
import com.jams.relicforge.effect.RelicSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Strange side step 3 (RM1 Redact): for a few seconds a creature is a black box. A block display of black concrete rides
 * it, a little bigger than its body, so the box goes wherever it goes and its model is lost inside; it drops whatever it
 * was fighting, and nothing sets on it ({@link LivingChangeTargetEvent} turned away both ways). A player (PvP only) is
 * never boxed, since the box would close over their own view: mobs just lose them. Kept in memory: a box met after a
 * restart is a prop with nothing behind it and is turned away (cast.Props).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Redactions {
    private Redactions() {}

    private static final class Redaction {
        final LivingEntity who;
        @Nullable Display.BlockDisplay box;
        long until;

        Redaction(LivingEntity who, long until) {
            this.who = who;
            this.until = until;
        }
    }

    private static final Map<UUID, Redaction> REDACTED = new HashMap<>();

    /** Whether {@code e} is redacted now. */
    public static boolean redacted(@Nullable Entity e) {
        return e != null && REDACTED.containsKey(e.getUUID());
    }

    public static void redact(CastContext ctx, LivingEntity target, int ticks) {
        ServerLevel level = ctx.level();
        long until = level.getGameTime() + Math.max(20, ticks);
        Redaction r = REDACTED.get(target.getUUID());
        if (r != null) {
            r.until = Math.max(r.until, until);
            return;
        }
        r = new Redaction(target, until);
        REDACTED.put(target.getUUID(), r);
        if (!(target instanceof Player)) r.box = box(level, target);
        // It forgets what it was fighting, and whatever was after it forgets it.
        if (target instanceof Mob m) m.setTarget(null);
        for (Mob m : level.getEntitiesOfClass(Mob.class, target.getBoundingBox().inflate(32), m -> m.getTarget() == target)) m.setTarget(null);
        RelicSounds.play(level, target.getX(), target.getY(), target.getZ(), SoundEvents.BOOK_PUT, SoundSource.PLAYERS, 1.0f, 0.5f);
    }

    @Nullable
    private static Display.BlockDisplay box(ServerLevel level, LivingEntity on) {
        float w = on.getBbWidth() + 0.2f, h = on.getBbHeight() + 0.15f;
        Display.BlockDisplay d = Props.box(level, on.position(), Blocks.BLACK_CONCRETE.defaultBlockState(), w, h, w,
                (float) on.getPassengersRidingOffset() + 0.05f);
        if (d != null) d.startRiding(on, true);
        return d;
    }

    @SubscribeEvent
    public static void onTarget(LivingChangeTargetEvent event) {
        if (event.getNewTarget() != null && (redacted(event.getEntity()) || redacted(event.getNewTarget()))) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || REDACTED.isEmpty()) return;
        for (Iterator<Redaction> it = REDACTED.values().iterator(); it.hasNext(); ) {
            Redaction r = it.next();
            LivingEntity who = r.who;
            boolean over = who.isRemoved() || !who.isAlive() || who.level().getGameTime() >= r.until;
            if (over) {
                Props.remove(r.box);
                it.remove();
                if (!who.isRemoved()) RelicSounds.play(who.level(), who.getX(), who.getY(), who.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, 1.2f);
                continue;
            }
            if (who instanceof Mob m && m.getTarget() != null) m.setTarget(null);
            // Thrown off (a teleport, a portal): the box climbs back on, or a new one is made where it is.
            if (r.box != null && (r.box.isRemoved() || r.box.getVehicle() != who)) {
                if (!r.box.isRemoved() && r.box.level() == who.level()) r.box.startRiding(who, true);
                else if (who.level() instanceof ServerLevel level) r.box = box(level, who);
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        REDACTED.clear();
    }
}
