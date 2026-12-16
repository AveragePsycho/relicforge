package com.jams.relicforge.entity;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * How a Facsimile gets up walls and along ceilings (server side; the client shows it with
 * core.facsimile.SurfaceFrame, LimbRig and HandRig).
 *
 * Anything with arms, and every centipede, climbs: pressed against a wall on its way somewhere, it goes
 * up it the way a spider does (Minecraft's own climbing: {@link Facsimile#onClimbable()}). One with
 * arms hauls itself up in heaves, hand over hand, quick while it pulls and slow while it reaches; a
 * centipede scurries up steadily. Wings and fins don't climb, nor does a Mutant.
 *
 * A centipede that climbs into a ceiling clings to it, upside down, and crawls along it after its prey
 * wherever the ceiling goes; once it's over its prey it lets go and drops on it. Without prey it hangs
 * there a while, lurking. A hard enough blow can knock it off.
 */
final class FacsimileClimbing {
    private final Facsimile f;
    private boolean clinging;
    private int clingTicks, stuck, lurk, cooldown;
    private Vec3 want = Vec3.ZERO;
    /** The longest it hangs on hunting before it lets go at its prey, ticks. */
    private static final int MAX_HUNT = 240;
    private com.jams.relicforge.core.facsimile.BodyAssembly.Assembled lengthFor;
    private double length;
    private boolean knocked;

    FacsimileClimbing(Facsimile f) {
        this.f = f;
    }

    boolean clinging() {
        return clinging;
    }

    /** Server, every tick before its AI: whether it is on a wall now (Minecraft's climbing reads it). */
    void tickWall() {
        if (cooldown > 0) cooldown--;
        boolean was = f.flag(Facsimile.CLIMBING);
        // (A crab climbs under the water too: Abyss step 3.)
        boolean on = f.climbsNow() && !clinging && cooldown <= 0
                && (!f.isInWater() || f.seaForm() == com.jams.relicforge.core.facsimile.SeaForm.CRAWLER) && !f.isPassenger() && f.isAlive()
                && against() && (f.horizontalCollision || (was && !f.onGround()))
                // (Not up the wall when its way is through a gap in it: it gets down and goes in.)
                && !(f.onGround() && f.gapAhead());
        f.flag(Facsimile.CLIMBING, on);
    }

    /** Touching a wall at its side (not just the floor under it or a ceiling over it). */
    private boolean against() {
        AABB box = f.getBoundingBox();
        double h = box.getYsize();
        return !f.level().noCollision(f, box.inflate(0.08, -Math.min(0.2, h * 0.2), 0.08));
    }

    /**
     * How hard it is rising up the wall this tick, times Minecraft's own climbing speed. Hauling on its
     * arms it comes up in heaves: a quick pull, then a slow reach for the next hold.
     */
    double haul() {
        if (f.isCentipede()) return 1.15;
        double tempo = f.body() == null ? 1 : com.jams.relicforge.core.facsimile.BodyAnimator.tempo(f.body().scale());
        double phase = f.tickCount * 0.45 * tempo + (f.getId() & 7);
        return 0.3 + 1.45 * Math.max(0, Math.sin(phase));
    }

    /** Server, every tick after its AI: takes hold of a ceiling, crawls along it, lets go. */
    void tickCeiling() {
        if (!clinging) {
            // (Long as it is, it lies along the wall above its hitbox: its head reaches the ceiling first.)
            if (f.isCentipede() && f.flag(Facsimile.CLIMBING) && !f.onGround()
                    && ((f.verticalCollision && !f.verticalCollisionBelow) || ceilingOver(f.getBoundingBox(), true))) {
                start();
            }
            return;
        }
        if (!f.isAlive() || f.isInWater() || f.isPassenger() || f.stilled() || !ceilingOver(f.getBoundingBox(), rising())) {
            drop(null);
            return;
        }
        if (knocked) {
            knocked = false;
            if (f.getRandom().nextFloat() < 0.35f) {
                drop(null);
                return;
            }
        }
        clingTicks++;
        f.getNavigation().stop();
        want = Vec3.ZERO;
        if (f.holding()) return;   // frozen up there, like anywhere else
        LivingEntity t = f.getTarget();
        if (t != null && t.isAlive()) {
            double dx = t.getX() - f.getX(), dz = t.getZ() - f.getZ(), flat = Math.sqrt(dx * dx + dz * dz);
            boolean under = t.getY() + t.getBbHeight() < f.getY() + 0.3;
            if (under && flat < 0.5 + (f.getBbWidth() + t.getBbWidth()) * 0.5 && f.getSensing().hasLineOfSight(t)) {
                drop(t);   // right over it
                return;
            }
            if (stuck > 50 || clingTicks > MAX_HUNT || (flat < 0.2 + (f.getBbWidth() + t.getBbWidth()) * 0.5 && f.getSensing().hasLineOfSight(t))) {
                drop(t);   // the ceiling doesn't go its way, it has hung there long enough, or it is as close as it gets: fall at it from here
                return;
            }
            if (flat > 0.2) {
                double speed = f.getAttributeValue(Attributes.MOVEMENT_SPEED) * 0.5;
                want = new Vec3(dx / flat * speed, 0, dz / flat * speed);
            }
        } else if (--lurk <= 0) {
            drop(null);
        }
    }

    private void start() {
        clinging = true;
        clingTicks = 0;
        stuck = 0;
        lurk = 300 + f.getRandom().nextInt(400);
        f.flag(Facsimile.CLIMBING, false);
        f.flag(Facsimile.CLINGING, true);
        f.setNoGravity(true);
        f.setDeltaMovement(Vec3.ZERO);
    }

    /** Put up on a ceiling to wait (a Night-shift ambush): it hangs on longer than one that climbed there. */
    void ambush() {
        start();
        clingTicks = 30;   // already up: not still rising off a wall
        lurk = 900 + f.getRandom().nextInt(600);
    }

    /** Lets go: onto its prey (a shove its way) or just down. */
    void drop(LivingEntity onto) {
        if (!clinging) return;
        clinging = false;
        cooldown = 40;
        f.flag(Facsimile.CLINGING, false);
        f.setNoGravity(false);
        if (onto != null) {
            double dx = onto.getX() - f.getX(), dz = onto.getZ() - f.getZ();
            f.setDeltaMovement(dx * 0.15, -0.2, dz * 0.15);
            f.sounds().play(FacsimileSounds.Cue.LURCH);
        } else {
            f.setDeltaMovement(0, -0.1, 0);
        }
        f.hasImpulse = true;
    }

    void onHurt() {
        if (clinging) knocked = true;
    }

    /**
     * Moving while it clings (instead of walking): along the ceiling, only where the ceiling carries on
     * over where it's going (sliding along whichever way still has one), pressed up into it, facing the
     * way it crawls. Returns false when it isn't clinging.
     */
    boolean travel() {
        if (!clinging) return false;
        AABB box = f.getBoundingBox();
        double mx = want.x, mz = want.z;
        if (!ceilingOver(box.move(mx, 0, mz), rising())) {
            if (Math.abs(mx) > 1e-4 && ceilingOver(box.move(mx, 0, 0), rising())) mz = 0;
            else if (Math.abs(mz) > 1e-4 && ceilingOver(box.move(0, 0, mz), rising())) mx = 0;
            else {
                mx = 0;
                mz = 0;
            }
        }
        if (want.lengthSqr() > 1e-6 && mx * mx + mz * mz < 1e-6) stuck++;
        else if (mx * mx + mz * mz > 1e-6) stuck = Math.max(0, stuck - 1);
        f.move(MoverType.SELF, new Vec3(mx, 0.12, mz));   // (pressed up into it: up to it, if it took hold from below)
        f.setDeltaMovement(mx, 0, mz);
        if (mx * mx + mz * mz > 1e-5) {
            float yaw = (float) (Mth.atan2(mz, mx) * Mth.RAD_TO_DEG) - 90f;
            f.setYRot(Mth.approachDegrees(f.getYRot(), yaw, 12f));
            f.yBodyRot = f.getYRot();
        }
        return true;
    }

    /**
     * Whether there's something solid over this box to hold on to: right over it, or ({@code onWall}: a
     * centipede on a wall, its body running on up past its hitbox) within its length above.
     */
    private boolean ceilingOver(AABB box, boolean onWall) {
        double reach = onWall ? 0.2 + Math.max(0, wallLength() - box.getYsize()) : 0.35;
        AABB over = new AABB(box.minX, box.maxY, box.minZ, box.maxX, box.maxY + reach, box.maxZ).deflate(0.05, 0, 0.05);
        return !f.level().noCollision(f, over);
    }

    /**
     * Just taken hold from a wall, its feet still on their way up to the ceiling its head reached (it
     * pulls itself up 0.12 a tick): the ceiling may be as far over it as its length.
     */
    private boolean rising() {
        return clingTicks < 30;
    }

    /** How far its body runs up a wall past its feet, blocks (worked out once per body). */
    private double wallLength() {
        var body = f.body();
        if (body == null) return 0;
        if (body != lengthFor) {
            lengthFor = body;
            length = com.jams.relicforge.core.facsimile.SurfaceFrame.wallLength(body);
        }
        return length;
    }
}
