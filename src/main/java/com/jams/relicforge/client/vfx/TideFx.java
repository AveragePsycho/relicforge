package com.jams.relicforge.client.vfx;

import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.visual.ColorMath;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;

/**
 * A tidal wall on the client (rf125, rank.TidalWall), drawn fresh each tick the server sends it. The wall is a
 * curling face of the relic's own stuff: a body of particles in its colours, a white (or ember, or frost) crest
 * spitting spray forward, and chunks of its material (water's is glassy) tumbling off the top. It rises in
 * place for a moment, then rolls; when it breaks it throws its crest forward in a burst and slumps.
 */
final class TideFx {
    private TideFx() {}

    static final float HEIGHT = 3f;

    /** The wall's material: glassy for water and ice, the meteor's stuff otherwise. */
    static BlockState material(List<String> elements) {
        String e = elements.isEmpty() ? "" : ElementBook.base(elements.get(0));
        String id = switch (e) {
            case "water" -> "minecraft:light_blue_stained_glass";
            case "ice" -> "minecraft:ice";
            case "fire" -> "minecraft:magma_block";
            case "earth" -> "minecraft:coarse_dirt";
            default -> "";
        };
        if (id.isEmpty()) return StarfallFx.material(elements);
        return BuiltInRegistries.BLOCK.getOptional(new ResourceLocation(id)).orElse(Blocks.WATER).defaultBlockState();
    }

    /** The crest's foam: white for water, embers for fire, frost for ice, the relic's highlight otherwise. */
    static int foam(Fx f) {
        if (f.is("water")) return 0xF2FAFF;
        if (f.is("ice")) return 0xE0F4FF;
        if (f.is("fire")) return 0xFFC060;
        return ColorMath.mix(f.highlight(), 0xFFFFFF, 0.5f);
    }

    static void front(Fx f, Vec3 at, Vec3 motion, float width, float phase) {
        if (phase < 0) {
            crash(f, at, motion, width);
            return;
        }
        Vec3 dir = motion.lengthSqr() < 1e-6 ? null : motion.normalize();
        Vec3 side = dir == null ? new Vec3(1, 0, 0) : new Vec3(-dir.z, 0, dir.x);
        float h = HEIGHT * phase;
        int foam = foam(f);
        int n = f.count(width * 3);
        for (int i = 0; i < n; i++) {
            double s = (RANDOM.nextDouble() - 0.5) * width;
            double y = RANDOM.nextDouble() * h;
            Vec3 p = at.add(side.scale(s)).add(0, y, 0);
            // The face leans forward toward the top: the curl.
            if (dir != null) p = p.add(dir.scale(y / HEIGHT * 0.8));
            Vec3 v = motion.add(0, 0.02, 0);
            f.body(f.look(), 0.9f, 4 + RANDOM.nextInt(3)).setMotion(v.x, v.y, v.z).spawn(f.level, p.x, p.y, p.z);
        }
        // The crest: foam spat forward and up, and a mist off the back.
        for (int i = 0; i < f.count(width * 1.5); i++) {
            double s = (RANDOM.nextDouble() - 0.5) * width;
            Vec3 p = at.add(side.scale(s)).add(0, h, 0).add(dir == null ? Vec3.ZERO : dir.scale(0.8));
            Vec3 v = (dir == null ? Vec3.ZERO : dir.scale(0.2 + RANDOM.nextDouble() * 0.2)).add(jitter(0.05), 0.08 + RANDOM.nextDouble() * 0.1, jitter(0.05));
            f.glow(0.35f, 10 + RANDOM.nextInt(6)).setColorData(Fx.color(foam, f.highlight())).setMotion(v.x, v.y, v.z).spawn(f.level, p.x, p.y, p.z);
        }
        if (RANDOM.nextFloat() < 0.5f) {
            Vec3 p = at.add(side.scale((RANDOM.nextDouble() - 0.5) * width)).add(0, h * 0.8, 0);
            f.smoke(ColorMath.mix(foam, 0x808890, 0.3f), 1.2f, 0.3f, 24).setMotion(motion.x * 0.5, 0.03, motion.z * 0.5).spawn(f.level, p.x, p.y, p.z);
        }
        // Chunks of its stuff tumbling off the top, now and then.
        if (ClientConfig.physicalVfx() && dir != null && RANDOM.nextFloat() < 0.35f) {
            Vec3 p = at.add(side.scale((RANDOM.nextDouble() - 0.5) * width)).add(0, h, 0).add(dir.scale(0.6));
            Vec3 v = motion.add(dir.scale(0.15)).add(jitter(0.05), 0.15, jitter(0.05));
            Rubble.throwChunk(f.level, material(f.elements), BlockPos.containing(p), p, v, 0.18f + RANDOM.nextFloat() * 0.15f, 20);
        }
        // Churned ground ahead of it.
        if (dir != null && RANDOM.nextFloat() < 0.5f) {
            Vec3 g = f.onGround(at.add(dir.scale(1.2)).add(side.scale((RANDOM.nextDouble() - 0.5) * width)));
            f.smoke(0x9A9080, 0.6f, 0.35f, 20).setMotion(dir.x * 0.1, 0.05, dir.z * 0.1).spawn(f.level, g.x, g.y + 0.1, g.z);
        }
        if (phase < 1 && RANDOM.nextFloat() < 0.3f) WorldFx.edge(at, width * 0.55f, f.primary(), 6);
    }

    private static void crash(Fx f, Vec3 at, Vec3 motion, float width) {
        Vec3 dir = motion.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : motion.normalize();
        Vec3 side = new Vec3(-dir.z, 0, dir.x);
        int foam = foam(f);
        for (int i = 0; i < f.count(width * 8); i++) {
            Vec3 p = at.add(side.scale((RANDOM.nextDouble() - 0.5) * width)).add(0, HEIGHT * RANDOM.nextDouble(), 0);
            Vec3 v = dir.scale(0.25 + RANDOM.nextDouble() * 0.3).add(jitter(0.12), 0.1 + RANDOM.nextDouble() * 0.25, jitter(0.12));
            f.glow(0.5f, 14 + RANDOM.nextInt(10)).setColorData(Fx.color(foam, f.highlight())).setMotion(v.x, v.y, v.z).spawn(f.level, p.x, p.y, p.z);
            if (i % 3 == 0) f.body(f.look(), 1.1f, 10).setMotion(v.x * 0.6, -0.05, v.z * 0.6).spawn(f.level, p.x, p.y, p.z);
        }
        if (ClientConfig.physicalVfx()) {
            BlockState m = material(f.elements);
            for (int i = 0; i < 6 + width; i++) {
                Vec3 p = at.add(side.scale((RANDOM.nextDouble() - 0.5) * width)).add(0, HEIGHT * 0.7, 0);
                Vec3 v = dir.scale(0.2 + RANDOM.nextDouble() * 0.2).add(jitter(0.1), 0.2, jitter(0.1));
                Rubble.throwChunk(f.level, m, BlockPos.containing(p), p, v, 0.2f + RANDOM.nextFloat() * 0.2f, 20);
            }
        }
        WorldFx.shockwave(at.add(dir.scale(1.5)).add(0, 0.1, 0), width * 0.7f, f.primary(), 14);
        AirDistortion.wave(at.add(0, 1, 0), width * 0.6f, 0.4f, true);
        f.sound(() -> SoundEvents.PLAYER_SPLASH_HIGH_SPEED, at, 1.4f, 0.6f);
    }
}
