package com.jams.relicforge.client.vfx;

import com.jams.relicforge.core.control.DuelRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;

/**
 * Duels on the client (rf96f), all in thrown earth rather than light: the ground closes over the two
 * of them where they stand and drags them under; in the arena the turf heaves as they land and the
 * walls shoulder up course by course, shedding grit; back home the ground bursts open and gives them up.
 */
public final class DuelFx {
    private DuelFx() {}

    /** Taken: clods of the ground they stand on fly up round them, close over them and drop, sucked under. */
    public static void take(ClientLevel level, Vec3 at, float width, float height) {
        BlockPos g = Rubble.groundBlock(level, at);
        BlockState ground = g == null ? Blocks.DIRT.defaultBlockState() : level.getBlockState(g);
        BlockPos from = g == null ? BlockPos.containing(at) : g;
        float r = Math.max(0.6f, width);
        Heave.start(level, at, r + 1.4f, 0.35f);
        int n = 18 + (int) (height * 6);
        for (int i = 0; i < n; i++) {
            double q = RANDOM.nextDouble() * Math.PI * 2, d = r * (0.9 + RANDOM.nextDouble() * 0.6);
            Vec3 p = at.add(Math.cos(q) * d, 0.1, Math.sin(q) * d);
            // Up and inward, so they meet over the head and fall back into the hole.
            Vec3 v = new Vec3(-Math.cos(q) * d * 0.09, 0.22 + RANDOM.nextDouble() * 0.1 + height * 0.04, -Math.sin(q) * d * 0.09);
            Rubble.throwChunk(level, ground, from, p, v, 0.12f + RANDOM.nextFloat() * 0.16f, 6 + RANDOM.nextInt(10));
        }
        // A column of grit down through where the body was: dragged under.
        for (int i = 0; i < 10; i++) {
            Vec3 p = at.add(Fx.jitter(width * 0.5), RANDOM.nextDouble() * height, Fx.jitter(width * 0.5));
            Rubble.throwChunk(level, ground, from, p, new Vec3(0, -0.35, 0), 0.08f + RANDOM.nextFloat() * 0.08f, 2);
        }
        AirDistortion.wave(at.add(0, 0.2, 0), r + 2.5f, 0.5f, true);
        shakeNear(at, 6, 0.45f, 10);
    }

    /**
     * The arena: {@code course} -1 is the landing (the floor heaves under them); 0 and up is a course of
     * the wall coming up out of the floor, grit sliding off it all round.
     */
    public static void arena(ClientLevel level, long seed, List<String> elements, Vec3 center, int radius, int course) {
        DuelRules.Arena arena = DuelRules.arena(elements, seed);
        if (course < 0) {
            Heave.start(level, center, Math.min(6, radius * 0.6f), 0.3f);
            shakeNear(center, radius + 4, 0.5f, 12);
            return;
        }
        BlockState wall = state(arena.theme().wall), pillar = state(arena.theme().pillar);
        int n = Math.max(12, (int) (Math.PI * 2 * radius / 3));
        for (int i = 0; i < n; i++) {
            double q = Math.PI * 2 * (i + RANDOM.nextDouble()) / n;
            Vec3 p = center.add(Math.cos(q) * (radius - 0.2), course + 0.9, Math.sin(q) * (radius - 0.2));
            Vec3 v = new Vec3(-Math.cos(q) * 0.06, 0.12 + RANDOM.nextDouble() * 0.1, -Math.sin(q) * 0.06);
            Rubble.throwChunk(level, wall, BlockPos.containing(p), p, v, 0.08f + RANDOM.nextFloat() * 0.12f, 20 + RANDOM.nextInt(30));
        }
        for (int[] pl : arena.pillars()) {
            if (course >= pl[2]) continue;
            Vec3 p = center.add(pl[0] + 0.5, course + 1, pl[1] + 0.5);
            for (int k = 0; k < 3; k++) {
                Rubble.throwChunk(level, pillar, BlockPos.containing(p), p.add(Fx.jitter(0.5), 0, Fx.jitter(0.5)),
                        new Vec3(Fx.jitter(0.12), 0.14 + RANDOM.nextDouble() * 0.08, Fx.jitter(0.12)), 0.1f + RANDOM.nextFloat() * 0.1f,
                        20 + RANDOM.nextInt(20));
            }
        }
        shakeNear(center, radius + 4, 0.15f, 3);
    }

    /** Given back: the ground at home splits and bursts outward as they're set down in it. */
    public static void giveBack(ClientLevel level, Vec3 at, float width, float height) {
        BlockPos g = Rubble.groundBlock(level, at);
        BlockState ground = g == null ? Blocks.DIRT.defaultBlockState() : level.getBlockState(g);
        BlockPos from = g == null ? BlockPos.containing(at) : g;
        float r = Math.max(0.6f, width);
        Heave.start(level, at, r + 1.8f, 0.45f);
        int n = 16 + (int) (height * 6);
        for (int i = 0; i < n; i++) {
            double q = RANDOM.nextDouble() * Math.PI * 2;
            Vec3 out = new Vec3(Math.cos(q), 0, Math.sin(q));
            Vec3 p = at.add(out.scale(r * 0.5)).add(0, 0.2 + RANDOM.nextDouble() * height * 0.5, 0);
            Rubble.throwChunk(level, ground, from, p, out.scale(0.12 + RANDOM.nextDouble() * 0.12).add(0, 0.2 + RANDOM.nextDouble() * 0.15, 0),
                    0.1f + RANDOM.nextFloat() * 0.18f, 30 + RANDOM.nextInt(40));
        }
        AirDistortion.wave(at.add(0, 0.3, 0), r + 3, 0.6f, true);
        shakeNear(at, 8, 0.5f, 10);
    }

    private static BlockState state(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        Block block = key == null ? null : BuiltInRegistries.BLOCK.get(key);
        return block == null ? Blocks.STONE.defaultBlockState() : block.defaultBlockState();
    }

    private static void shakeNear(Vec3 at, double range, float intensity, int ticks) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.distanceToSqr(at) < range * range) ScreenFx.shake(intensity, ticks);
    }
}
