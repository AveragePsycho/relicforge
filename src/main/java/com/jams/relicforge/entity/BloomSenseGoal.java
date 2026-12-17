package com.jams.relicforge.entity;

import com.jams.relicforge.core.horde.HordeTuning;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * A full Bloomed's senses, the same rules as its crowd agent's (core.horde.Horde#sense, N2, N5, N9): sight in front
 * (a cone, a clear line, its range by day or night times the player's stance and light), steps heard close by.
 * What it senses fills a suspicion over a second or two while it stops and turns to look; full, a sight makes the
 * player its prey and a sound sends it to see. By day a sleeper only hears, at half range and half as fast. With prey,
 * it and the Bloomed round it keep track by sight; 15 seconds with none of them seeing it and it goes to search where
 * the prey was last seen.
 */
final class BloomSenseGoal extends Goal {
    private static final HordeTuning T = new HordeTuning();
    private final BloomedFacsimile f;
    private float sus;
    private int next;
    private long seenAt;
    private Vec3 lastSeen;
    private LivingEntity tracked;

    BloomSenseGoal(BloomedFacsimile f) {
        this.f = f;
        setFlags(EnumSet.of(Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        return !f.isThrall() && !f.isPuppet();
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (!(f.level() instanceof ServerLevel level)) return;
        if (--next > 0) return;
        next = T.senseEvery;
        long now = level.getGameTime();
        LivingEntity prey = f.getTarget();
        boolean night = com.jams.relicforge.horde.HordeService.night(level);
        if (prey != null) {
            keepTrack(level, prey, now, night);
            return;
        }
        boolean alerted = f.alertPoint() != null, sleeper = !night && !alerted;
        double fx = -Math.sin(Math.toRadians(f.getYHeadRot())), fz = Math.cos(Math.toRadians(f.getYHeadRot()));
        double gain = 0;
        ServerPlayer saw = null, heard = null;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.isCreative() && !testYard(level) || !p.isAlive()) continue;
            double dx = p.getX() - f.getX(), dz = p.getZ() - f.getZ(), d = Math.sqrt(dx * dx + dz * dz);
            if (d > 48 || Math.abs(p.getY() - f.getY()) > 24) continue;
            float[] st = com.jams.relicforge.horde.HordeService.sense(p);
            double range = sleeper ? 0 : (night ? T.sightNight : T.sightDay) * st[0];
            if (d <= range && (d < 2.5 || (dx * fx + dz * fz) / Math.max(d, 1e-3) >= 0.5) && f.getSensing().hasLineOfSight(p)) {
                double g = (T.susSight + T.susSightNear * (1 - d / range)) * (alerted ? 1.5 : 1);
                if (saw == null || g > gain) { gain = g; saw = p; }
                continue;
            }
            if (saw == null && d <= st[1] * (sleeper ? 0.5 : 1)) {
                double g = T.susHear * (sleeper ? 0.5 : 1);
                if (g > gain) { gain = g; heard = p; }
            }
        }
        if (saw == null && heard == null) {
            sus = (float) Math.max(0, sus - T.susDrain);
            return;
        }
        LivingEntity what = saw != null ? saw : heard;
        sus = (float) Math.min(1, sus + gain);
        // The warning beat: it stops and turns its head to what it sensed.
        f.getNavigation().stop();
        f.getLookControl().setLookAt(what, 20f, 30f);
        if (sus < 1) return;
        sus = 0;
        if (saw != null) {
            f.setTarget(saw);
            seenAt = now;
            lastSeen = saw.position();
        } else {
            f.alertTo(heard.getX(), heard.getZ(), 600);
        }
    }

    /** The testbench yard: creative players count as prey there, so the crowd can be watched hunting while testing. */
    private boolean testYard(ServerLevel level) {
        return com.jams.relicforge.horde.HordeService.inYard(level, f.blockPosition());
    }

    /** Hunting: refreshed by its own sight or a nearby Bloomed's on the same prey; lost after loseTicks unseen. */
    private void keepTrack(ServerLevel level, LivingEntity prey, long now, boolean night) {
        if (!prey.isAlive() || prey instanceof ServerPlayer sp && (sp.isSpectator() || sp.isCreative() && !testYard(level)) || f.distanceToSqr(prey) > 96 * 96) {
            f.setTarget(null);
            return;
        }
        if (prey != tracked || seenAt == 0) { tracked = prey; seenAt = now; lastSeen = prey.position(); }
        if (f.distanceToSqr(prey) < 9 || f.getSensing().hasLineOfSight(prey)) {
            seenAt = now;
            lastSeen = prey.position();
            return;
        }
        for (BloomedFacsimile o : level.getEntitiesOfClass(BloomedFacsimile.class, f.getBoundingBox().inflate(16, 6, 16),
                o -> o != f && o.getTarget() == prey)) {
            if (o.getSensing().hasLineOfSight(prey)) {
                seenAt = now;
                lastSeen = prey.position();
                return;
            }
        }
        if (now - seenAt <= T.loseTicks) return;
        // Lost: off to search where it was last seen.
        f.setTarget(null);
        seenAt = 0;
        if (lastSeen != null) f.alertTo(lastSeen.x, lastSeen.z, T.alertTravel / 2);
    }

    @Override
    public void stop() {
        sus = 0;
    }
}
