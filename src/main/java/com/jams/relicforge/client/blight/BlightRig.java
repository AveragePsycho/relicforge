package com.jams.relicforge.client.blight;

import com.jams.relicforge.core.blight.Anatomy;
import com.jams.relicforge.core.blight.Mangle;
import com.jams.relicforge.core.blight.Puppet;
import com.jams.relicforge.core.blight.Rot;
import com.jams.relicforge.core.facsimile.BodyFrame;
import com.jams.relicforge.core.facsimile.BodyLimbs;
import com.jams.relicforge.core.facsimile.LimbRig;
import com.jams.relicforge.entity.LevelGround;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a blighted creature's puppet feet are (core.blight.Puppet): the Facsimile's stepping rig
 * (core.facsimile.LimbRig) in the hive gait, so every foot of a Hive steps on the Hive's counts. Client only, one per
 * creature, ticked as it is drawn (a creature nobody sees doesn't step; one seen again puts its feet down afresh).
 * Also turns world points into the model's space for the frame being drawn.
 */
final class BlightRig {
    private static final int MAX_CATCH_UP = 4;

    final List<Puppet.Foot> feet;
    final LimbRig rig;
    private long lastTick = Long.MIN_VALUE;
    private final LevelGround ground;
    /** The renderer's scale for this creature, measured from the frame (1 for most). */
    double scale = 1;

    private BlightRig(List<Puppet.Foot> feet, LivingEntity e) {
        this.feet = feet;
        List<BodyLimbs.Limb> limbs = new ArrayList<>();
        for (Puppet.Foot f : feet) limbs.add(f.limb());
        this.rig = new LimbRig(limbs, "quadruped", false);
        this.ground = new LevelGround(e);
    }

    /** A rig for the plan's puppet feet, or null if it walks on none. */
    static BlightRig of(Anatomy a, Mangle m, LivingEntity e) {
        List<Puppet.Foot> feet = Puppet.feet(a, m);
        return feet.isEmpty() ? null : new BlightRig(feet, e);
    }

    BodyFrame frame(LivingEntity e, float partial) {
        double x = e.xo + (e.getX() - e.xo) * partial, y = e.yo + (e.getY() - e.yo) * partial, z = e.zo + (e.getZ() - e.zo) * partial;
        return new BodyFrame(x, y, z, e.yBodyRotO + (e.yBodyRot - e.yBodyRotO) * partial, scale);
    }

    /** Brings the rig up to the creature's current tick. */
    void update(LivingEntity e, long hive) {
        long now = e.level().getGameTime();
        if (lastTick == Long.MIN_VALUE || now - lastTick > MAX_CATCH_UP) lastTick = now - 1;
        while (lastTick < now) {
            lastTick++;
            rig.beat(Rot.count(lastTick + BlightClock.offset(), 0, Rot.BEAT, Rot.COUNTS)); // on the blocks' beat (rf212)
            boolean grounded = (e.onGround() || e.getVehicle() != null) && !e.isInWater() && e.deathTime <= 0;
            rig.tick(new BodyFrame(e.getX(), e.getY(), e.getZ(), e.yBodyRot, scale), e.getX() - e.xo, e.getZ() - e.zo,
                    grounded, false, "hive", ground);
        }
    }

    /**
     * Turns world points into the model's root space (pixels, as ModelPart positions are) for this frame: from where
     * the renderer put the entity (its pose at RenderLivingEvent.Pre) to where it is drawing the model now.
     */
    static final class ToModel {
        private final Matrix4f m;
        private final double ex, ey, ez;

        ToModel(Matrix4f pre, Matrix4f layer, LivingEntity e, float partial) {
            m = new Matrix4f(layer).invert().mul(pre);
            ex = e.xo + (e.getX() - e.xo) * partial;
            ey = e.yo + (e.getY() - e.yo) * partial;
            ez = e.zo + (e.getZ() - e.zo) * partial;
        }

        Vector3f apply(double[] world) {
            Vector4f v = new Vector4f((float) (world[0] - ex), (float) (world[1] - ey), (float) (world[2] - ez), 1).mul(m);
            return new Vector3f(v.x * 16, v.y * 16, v.z * 16);
        }

        /** How big a block of the world is in the model (the renderer's scale, 1 for most). */
        float scale() {
            Vector3f c = new Vector3f();
            new Matrix4f(m).invert().getColumn(0, c);
            return c.length();
        }
    }
}
