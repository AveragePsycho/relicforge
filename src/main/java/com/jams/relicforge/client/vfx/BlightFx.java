package com.jams.relicforge.client.vfx;

import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.visual.ColorMath;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;

/**
 * Blight on the client (rf126, rank.Blight), one changed column at a time (the server shows a few a tick).
 * Where it starts, the ground pulses and a ring goes out. Where it covers, the new block pushes a burst of its
 * own grit and the element's motes up out of the seam; where it eats, the old block crumbles into chunks
 * that sink and a sour fume rises; where it recedes, the blight flakes off and drifts away.
 */
final class BlightFx {
    private BlightFx() {}

    static void play(Fx f, Vec3 at, Vec3 info, int stateId) {
        if (stateId < 0) {
            start(f, at);
            return;
        }
        BlockState s = Block.stateById(stateId);
        BlockPos pos = BlockPos.containing(at.x, at.y - 0.6, at.z);
        switch ((int) Math.round(info.x)) {
            case 0 -> eat(f, at, pos, s);
            case 1 -> cover(f, at, pos, s);
            default -> recede(f, at, pos, s);
        }
    }

    private static void start(Fx f, Vec3 at) {
        WorldFx.flash(at, 2.2f, f.highlight(), 10);
        WorldFx.shockwave(at.add(0, 0.05, 0), 6f, f.primary(), 18);
        WorldFx.groundGlow(at, 2.5f, f.highlight(), 40);
        if (ClientConfig.physicalVfx()) Heave.start(f.level, at, 3f, 0.3f);
        f.sound(() -> SoundEvents.SCULK_CATALYST_BLOOM, at, 1.2f, 0.7f);
    }

    private static void cover(Fx f, Vec3 at, BlockPos pos, BlockState s) {
        for (int i = 0; i < f.count(3); i++) {
            f.body(f.look(), 0.6f, 14 + RANDOM.nextInt(8)).setMotion(jitter(0.04), 0.06 + RANDOM.nextDouble() * 0.06, jitter(0.04))
                    .spawn(f.level, at.x + jitter(0.5), at.y, at.z + jitter(0.5));
        }
        f.accent(f.look()).setMotion(0, 0.03, 0).spawn(f.level, at.x + jitter(0.4), at.y + 0.05, at.z + jitter(0.4));
        if (ClientConfig.physicalVfx() && RANDOM.nextFloat() < 0.5f) {
            Vec3 v = new Vec3(jitter(0.08), 0.15 + RANDOM.nextDouble() * 0.1, jitter(0.08));
            Rubble.throwChunk(f.level, s, pos, at.add(jitter(0.3), 0.05, jitter(0.3)), v, 0.12f + RANDOM.nextFloat() * 0.08f, 20);
        }
        if (RANDOM.nextFloat() < 0.15f) f.sound(() -> s.getSoundType().getPlaceSound(), at, 0.5f, 0.7f);
    }

    private static void eat(Fx f, Vec3 at, BlockPos pos, BlockState was) {
        if (ClientConfig.physicalVfx()) {
            for (int i = 0; i < 3; i++) {
                Vec3 v = new Vec3(jitter(0.05), 0.05 + RANDOM.nextDouble() * 0.08, jitter(0.05));
                Rubble.throwChunk(f.level, was, pos, Vec3.atCenterOf(pos).add(jitter(0.3), 0.2, jitter(0.3)), v,
                        0.15f + RANDOM.nextFloat() * 0.15f, 10);
            }
        }
        int fume = ColorMath.mix(f.primary(), 0xB8D070, 0.4f);
        for (int i = 0; i < f.count(3); i++) {
            f.smoke(fume, 0.6f, 0.45f, 26 + RANDOM.nextInt(14)).setMotion(jitter(0.02), 0.04, jitter(0.02))
                    .spawn(f.level, at.x + jitter(0.5), at.y - 0.6, at.z + jitter(0.5));
        }
        if (RANDOM.nextFloat() < 0.2f) f.sound(() -> SoundEvents.FIRE_EXTINGUISH, at, 0.4f, 1.4f);
    }

    private static void recede(Fx f, Vec3 at, BlockPos pos, BlockState blight) {
        for (int i = 0; i < f.count(3); i++) {
            f.smoke(ColorMath.mix(f.secondary(), 0xA09888, 0.5f), 0.5f, 0.35f, 30).setMotion(jitter(0.03), 0.05, jitter(0.03))
                    .spawn(f.level, at.x + jitter(0.5), at.y, at.z + jitter(0.5));
        }
        f.accent(f.look()).setMotion(jitter(0.02), 0.08, jitter(0.02)).spawn(f.level, at.x, at.y, at.z);
    }
}
