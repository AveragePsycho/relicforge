package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.visual.ColorMath;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Block;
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
 * Undoing on the client (rf127, rank.Undoing). While it winds back, the view goes sepia, a faint sphere marks its
 * reach, and streaks of light circle it the wrong way like clock hands running back. Where a block comes back,
 * dust and grit fly in to it from all round instead of out (an explosion played backwards).
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class UndoingFx {
    private UndoingFx() {}

    static final int SEPIA = 0xC8A070;

    record Wind(Fx f, Vec3 centre, float radius, long until) {}

    private static final List<Wind> WINDS = new ArrayList<>();

    static void play(Fx f, Vec3 at, float radius, int s) {
        if (s < 0) {
            unbreak(f, at, Block.stateById(-1 - s));
            return;
        }
        long now = f.level.getGameTime();
        WINDS.add(new Wind(f, at, radius, now + s));
        WorldFx.dome(at, radius, ColorMath.mix(f.highlight(), SEPIA, 0.5f), s + 6, 0.05f, true);
        AirDistortion.wave(at, radius, 0.6f, false);
        var p = Minecraft.getInstance().player;
        if (p != null && p.position().distanceToSqr(at) <= radius * radius) {
            ScreenFx.flash(SEPIA, 0.3f, s);
            ScreenFx.shake(0.15f, s);
        }
        f.sound(() -> SoundEvents.BEACON_DEACTIVATE, at, 1.0f, 0.4f);
    }

    private static void unbreak(Fx f, Vec3 at, BlockState s) {
        int n = f.count(10);
        for (int i = 0; i < n; i++) {
            Vec3 from = at.add(Fx.randomDir().scale(1.5 + RANDOM.nextDouble()));
            Vec3 v = at.subtract(from).scale(1 / 10.0);
            f.smoke(0xA89880, 0.4f, 0.45f, 10).setMotion(v.x, v.y, v.z).spawn(f.level, from.x, from.y, from.z);
        }
        f.glow(0.6f, 6).setColorData(Fx.color(SEPIA, f.highlight())).spawn(f.level, at.x, at.y, at.z);
        if (RANDOM.nextFloat() < 0.3f) f.sound(() -> s.getSoundType().getPlaceSound(), at, 0.6f, 0.6f);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || WINDS.isEmpty()) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            WINDS.clear();
            return;
        }
        long now = level.getGameTime();
        WINDS.removeIf(w -> now > w.until());
        for (Wind w : WINDS) {
            Fx f = w.f();
            // Clock hands running back: streaks circling the wrong way at a few heights.
            for (int i = 0; i < f.count(8); i++) {
                double a = -now * 0.3 + RANDOM.nextDouble() * Math.PI * 2, r = w.radius() * (0.3 + RANDOM.nextDouble() * 0.6);
                Vec3 p = w.centre().add(Math.cos(a) * r, jitter(3) + 1, Math.sin(a) * r);
                Vec3 v = new Vec3(Math.sin(a), 0, -Math.cos(a)).scale(0.6);
                f.streak(1.0f, 0.4f, 8).setColorData(Fx.color(0xFFF0D0, SEPIA)).setMotion(v.x, v.y, v.z).spawn(level, p.x, p.y, p.z);
            }
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) WINDS.clear();
    }
}
