package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import com.jams.relicforge.core.visual.ColorMath;
import com.jams.relicforge.core.visual.GroundMotion;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;

/**
 * A siege engine on the client (rf127, rank.SiegeEngine). Raised: dust where its frame shoves up out of the ground.
 * A ballista shot: a twang of light and a ring of air at the muzzle. A trebuchet's throw: a real boulder of its
 * element (a Rubble chunk, thrown with exactly the velocity that brings it down on the target after the server's
 * flight ticks under Rubble's own gravity and drag) trailing smoke and motes; its landing a blast of thrown
 * earth, a shockwave and a jolt.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class SiegeFx {
    private SiegeFx() {}

    record Arc(Fx f, Vec3 from, Vec3 v0, int ticks, int[] age) {}

    private static final List<Arc> ARCS = new ArrayList<>();

    static void play(Fx f, Vec3 a, Vec3 b, float r, int s) {
        switch (s) {
            case 3 -> raised(f, a, r);
            case 0 -> bolt(f, a, b);
            case 1 -> throwBoulder(f, a, b, Math.max(4, (int) r));
            default -> land(f, a, r);
        }
    }

    private static void raised(Fx f, Vec3 base, float height) {
        for (int i = 0; i < f.count(30); i++) {
            double ang = RANDOM.nextDouble() * Math.PI * 2, d = RANDOM.nextDouble() * 2.5;
            f.smoke(0x847664, 0.7f, 0.5f, 26).setMotion(Math.cos(ang) * 0.04, 0.03, Math.sin(ang) * 0.04)
                    .spawn(f.level, base.x + Math.cos(ang) * d, base.y + 0.1, base.z + Math.sin(ang) * d);
        }
        WorldFx.groundGlow(base, 2.5f, f.primary(), 24);
        WorldFx.pillar(base, height, 1.2f, f.highlight(), 10);
        f.sound(() -> SoundEvents.ANVIL_PLACE, base, 0.7f, 0.6f);
    }

    private static void bolt(Fx f, Vec3 muzzle, Vec3 dir) {
        WorldFx.flash(muzzle, 1.1f, f.highlight(), 4);
        AirDistortion.wave(muzzle, 1.6f, 0.6f, false);
        Vec3[] p = Fx.perpendiculars(dir);
        for (int i = 0; i < f.count(16); i++) {
            double ang = i * Math.PI * 2 / 16;
            Vec3 v = p[0].scale(Math.cos(ang) * 0.12).add(p[1].scale(Math.sin(ang) * 0.12)).add(dir.scale(0.05));
            f.glow(0.3f, 8).setMotion(v.x, v.y, v.z).spawn(f.level, muzzle.x, muzzle.y, muzzle.z);
        }
        var me = Minecraft.getInstance().player;
        if (me != null && me.position().distanceToSqr(muzzle) < 36) ScreenFx.shake(0.2f, 5);
    }

    private static void throwBoulder(Fx f, Vec3 from, Vec3 to, int ticks) {
        // x(T) = v S, y(T) = v0 S - g d/(1-d) (T - S), S = d (1 - d^T) / (1 - d): Rubble's own motion, solved for v.
        double d = GroundMotion.AIR_DRAG, g = GroundMotion.GRAVITY;
        double sum = d * (1 - Math.pow(d, ticks)) / (1 - d);
        Vec3 delta = to.subtract(from);
        double vy = (delta.y + g * d / (1 - d) * (ticks - sum)) / sum;
        Vec3 v0 = new Vec3(delta.x / sum, vy, delta.z / sum);
        if (ClientConfig.physicalVfx()) {
            BlockState stone = boulder(f);
            Rubble.throwChunk(f.level, stone, BlockPos.containing(from), from, v0, 1.1f, 40);
        }
        ARCS.add(new Arc(f, from, v0, ticks, new int[1]));
        WorldFx.flash(from, 1.2f, f.highlight(), 5);
        for (int i = 0; i < f.count(10); i++) {
            f.smoke(0x847664, 0.5f, 0.5f, 18).setMotion(jitter(0.05), 0.03, jitter(0.05)).spawn(f.level, from.x, from.y, from.z);
        }
    }

    private static BlockState boulder(Fx f) {
        if (f.is("fire")) return Blocks.MAGMA_BLOCK.defaultBlockState();
        if (f.is("ice")) return Blocks.PACKED_ICE.defaultBlockState();
        if (f.is("force")) return Blocks.OBSIDIAN.defaultBlockState();
        return Blocks.COBBLESTONE.defaultBlockState();
    }

    private static void land(Fx f, Vec3 at, float radius) {
        if (ClientConfig.physicalVfx()) {
            for (int i = 0; i < 12; i++) {
                double ang = i * Math.PI * 2 / 12;
                Vec3 out = new Vec3(Math.cos(ang), 0, Math.sin(ang));
                BlockPos pos = Rubble.groundBlock(f.level, at.add(out));
                BlockState s = f.level.getBlockState(pos);
                if (!s.isAir()) Rubble.throwChunk(f.level, s, pos, at.add(out.scale(0.6)).add(0, 0.3, 0),
                        out.scale(0.15 + RANDOM.nextDouble() * 0.15).add(0, 0.3 + RANDOM.nextDouble() * 0.2, 0), 0.15f + RANDOM.nextFloat() * 0.15f, 40);
            }
            Rubble.blast(at, radius * 1.2, 0.3);
            Heave.start(f.level, at, radius, 0.35f);
        }
        WorldFx.flash(at.add(0, 0.5, 0), radius * 0.8f, f.highlight(), 6);
        WorldFx.shockwave(at.add(0, 0.1, 0), radius * 1.4f, f.primary(), 14);
        AirDistortion.wave(at, radius * 1.5f, 0.9f, true);
        for (int i = 0; i < f.count(40); i++) {
            Vec3 v = Fx.upward(0.4).scale(0.25 + RANDOM.nextDouble() * 0.2);
            f.body(f.look(), 1.0f, 20).setMotion(v.x, v.y, v.z).spawn(f.level, at.x, at.y + 0.3, at.z);
            if (i % 2 == 0) f.smoke(0x6E6050, 0.9f, 0.55f, 30).setMotion(v.x * 0.4, v.y * 0.3, v.z * 0.4).spawn(f.level, at.x, at.y + 0.3, at.z);
        }
        ScreenFx.impact(at, f.primary(), 1.0f, radius * 6);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ARCS.isEmpty() || Minecraft.getInstance().isPaused()) return;
        double d = GroundMotion.AIR_DRAG, g = GroundMotion.GRAVITY;
        for (Arc arc : List.copyOf(ARCS)) {
            int k = ++arc.age()[0];
            if (k > arc.ticks()) {
                ARCS.remove(arc);
                continue;
            }
            // Where the boulder is after k ticks (the same sums as above).
            double sum = d * (1 - Math.pow(d, k)) / (1 - d);
            Vec3 p = arc.from().add(arc.v0().x * sum, arc.v0().y * sum - g * d / (1 - d) * (k - sum), arc.v0().z * sum);
            Fx f = arc.f();
            f.smoke(ColorMath.mix(0x5A5048, f.secondary(), 0.2f), 0.7f, 0.45f, 24).spawn(f.level, p.x + jitter(0.2), p.y + jitter(0.2), p.z + jitter(0.2));
            f.glow(0.4f, 8).spawn(f.level, p.x, p.y, p.z);
            if (!ClientConfig.physicalVfx()) f.body(f.look(), 1.6f, 3).spawn(f.level, p.x, p.y, p.z);
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        ARCS.clear();
    }
}
