package com.jams.relicforge.client.vfx;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.client.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

import static com.jams.relicforge.client.vfx.Fx.RANDOM;
import static com.jams.relicforge.client.vfx.Fx.jitter;

/**
 * Inversion on the client (rf124, rank.Inversion). The bubble is a lens of bent air with a faint skin; inside
 * it, thin streaks fall the way gravity points, chips of the floor peel up and tumble onto the ceiling or the
 * far wall ({@link Rubble} asks {@link #gravity}), and dust drifts the same way. You are pulled too if you're
 * caught in someone else's bubble (your own never pulls you): your movement is your client's, so the pull
 * happens here. A creature slamming into what it fell onto throws up a burst of dust and grit.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID, value = Dist.CLIENT)
public final class InversionFx {
    private InversionFx() {}

    /** The pull on a caught player, blocks a tick per tick, and the fastest they fall. */
    static final double PULL = 0.1, TERMINAL = 1.4;
    /** Vanilla's own gravity on a player, cancelled inside a bubble. */
    static final double VANILLA_GRAVITY = 0.08;

    static final class Bubble {
        final Fx f;
        final Vec3 centre;
        final Vec3 down;
        final float radius;
        final int caster;
        long until;
        boolean closed;

        Bubble(Fx f, Vec3 centre, Vec3 down, float radius, int caster, long until) {
            this.f = f;
            this.centre = centre;
            this.down = down;
            this.radius = radius;
            this.caster = caster;
            this.until = until;
        }

        boolean inside(Vec3 p) {
            return !closed && p.distanceToSqr(centre) <= radius * radius;
        }
    }

    private static final List<Bubble> BUBBLES = new ArrayList<>();

    static void state(Fx f, Vec3 a, Vec3 b, float radius, int ticksLeft) {
        if (ticksLeft < 0) {
            slam(f, a, b, radius);
            return;
        }
        double len = b.length();
        if (len < 1.5) return;
        Vec3 down = b.scale(1 / len);
        int caster = (int) Math.round(len) - 2;
        long now = f.level.getGameTime();
        Bubble found = null;
        for (Bubble bu : BUBBLES) if (!bu.closed && bu.caster == caster && bu.centre.distanceToSqr(a) < 0.25) found = bu;
        if (ticksLeft == 0) {
            if (found != null) close(found);
            return;
        }
        if (found != null) {
            found.until = now + ticksLeft + 10;
            return;
        }
        Bubble bu = new Bubble(f, a, down, radius, caster, now + ticksLeft + 10);
        BUBBLES.add(bu);
        open(bu);
    }

    private static void open(Bubble b) {
        Fx f = b.f;
        AirDistortion.lens(() -> !b.closed && Minecraft.getInstance().level != null
                && Minecraft.getInstance().level.getGameTime() < b.until ? b.centre : null, b.radius, 0.4f);
        WorldFx.dome(b.centre, b.radius, f.highlight(), (int) Math.max(1, b.until - f.level.getGameTime()), 0.05f, true);
        AirDistortion.wave(b.centre, b.radius, 0.5f, false);
        WorldFx.flash(b.centre, 1.4f, f.highlight(), 6);
        // The face it all falls towards lights up for a moment.
        Vec3 floor = b.centre.add(b.down.scale(b.radius * 0.9));
        WorldFx.flash(floor, b.radius * 0.6f, f.primary(), 10);
        f.sound(() -> SoundEvents.ILLUSIONER_PREPARE_MIRROR, b.centre, 1.0f, 0.6f);
        // Everything loose on the old floor lifts at once: a first heave of grit.
        if (ClientConfig.physicalVfx()) for (int i = 0; i < 16; i++) peel(b, 0.25 + RANDOM.nextDouble() * 0.2);
    }

    private static void close(Bubble b) {
        b.closed = true;
        AirDistortion.wave(b.centre, b.radius * 0.9f, 0.45f, false);
        WorldFx.flash(b.centre, 1.2f, b.f.highlight(), 4);
        b.f.sound(() -> SoundEvents.ILLUSIONER_MIRROR_MOVE, b.centre, 0.9f, 0.7f);
    }

    /** A creature slamming into the wall or ceiling it fell onto. */
    private static void slam(Fx f, Vec3 at, Vec3 out, float worth) {
        int n = f.count(8 + worth * 10);
        for (int i = 0; i < n; i++) {
            Vec3 v = out.scale(0.08 + RANDOM.nextDouble() * 0.15).add(jitter(0.18), jitter(0.18), jitter(0.18));
            f.smoke(0xB8B0A0, 0.5f, 0.45f, 18 + RANDOM.nextInt(14)).setMotion(v.x, v.y, v.z).spawn(f.level, at.x, at.y, at.z);
        }
        if (ClientConfig.physicalVfx()) {
            BlockPos hit = BlockPos.containing(at.subtract(out.scale(0.6)));
            BlockState s = f.level.getBlockState(hit);
            if (!s.isAir()) {
                for (int i = 0; i < 3 + Math.round(worth * 5); i++) {
                    Vec3 v = out.scale(0.15 + RANDOM.nextDouble() * 0.2).add(jitter(0.2), jitter(0.2), jitter(0.2));
                    Rubble.throwChunk(f.level, s, hit, at.add(jitter(0.3), jitter(0.3), jitter(0.3)), v, 0.12f + RANDOM.nextFloat() * 0.1f, 30);
                }
            }
        }
        ScreenFx.impact(at, f.primary(), 0.25f + worth * 0.3f, 14);
    }

    /** Which way things fall at {@code pos}, or null for the world's own gravity. */
    @Nullable
    public static Vec3 gravity(ClientLevel level, Vec3 pos) {
        if (BUBBLES.isEmpty()) return null;
        for (Bubble b : BUBBLES) if (b.f.level == level && b.inside(pos)) return b.down;
        return null;
    }

    /** A chip of the old floor tears loose and falls the new way. */
    private static void peel(Bubble b, double speed) {
        double r = b.radius * Math.sqrt(RANDOM.nextDouble());
        double ang = RANDOM.nextDouble() * Math.PI * 2;
        Vec3 probe = b.centre.add(Math.cos(ang) * r, 0, Math.sin(ang) * r);
        BlockPos ground = Rubble.groundBlock(b.f.level, new Vec3(probe.x, b.centre.y, probe.z));
        if (ground == null) return;
        Vec3 top = new Vec3(ground.getX() + RANDOM.nextDouble(), ground.getY() + 1.05, ground.getZ() + RANDOM.nextDouble());
        if (!b.inside(top)) return;
        Vec3 v = b.down.scale(speed).add(jitter(0.05), b.down.y > 0.5 ? 0.05 : 0.12, jitter(0.05));
        Rubble.throwChunk(b.f.level, b.f.level.getBlockState(ground), ground, top, v, 0.1f + RANDOM.nextFloat() * 0.14f, 20);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (BUBBLES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            BUBBLES.clear();
            return;
        }
        long now = level.getGameTime();
        if (event.phase == TickEvent.Phase.START) {
            pull(mc.player);
            return;
        }
        BUBBLES.removeIf(b -> b.closed || now > b.until);
        for (Bubble b : BUBBLES) {
            Fx f = b.f;
            // Rain of thin streaks along the new gravity, so you can see which way is down.
            int n = f.count(5 + b.radius);
            for (int i = 0; i < n; i++) {
                Vec3 p = b.centre.add(Fx.randomDir().scale(b.radius * Math.cbrt(RANDOM.nextDouble())));
                Vec3 v = b.down.scale(0.35 + RANDOM.nextDouble() * 0.25);
                f.streak(0.6f, 0.35f, 8 + RANDOM.nextInt(6)).setMotion(v.x, v.y, v.z).spawn(level, p.x, p.y, p.z);
            }
            if (now % 3 == 0) {
                Vec3 p = b.centre.add(Fx.randomDir().scale(b.radius * Math.cbrt(RANDOM.nextDouble())));
                Vec3 v = b.down.scale(0.04);
                f.smoke(0xD0C8B8, 0.25f, 0.3f, 30 + RANDOM.nextInt(20)).setMotion(v.x, v.y, v.z).spawn(level, p.x, p.y, p.z);
            }
            if (ClientConfig.physicalVfx() && b.down.y < 0.5 && RANDOM.nextFloat() < 0.35f) peel(b, 0.12);
        }
    }

    /** Pulls the local player if someone else's bubble holds them. */
    private static void pull(@Nullable LocalPlayer player) {
        if (player == null || player.isSpectator() || player.getAbilities().flying) return;
        Vec3 at = player.getBoundingBox().getCenter();
        for (Bubble b : BUBBLES) {
            if (b.caster == player.getId() || !b.inside(at)) continue;
            Vec3 v = player.getDeltaMovement().add(0, VANILLA_GRAVITY * 0.98, 0);
            double fall = v.dot(b.down);
            if (fall < TERMINAL) v = v.add(b.down.scale(Math.min(PULL, TERMINAL - fall)));
            player.setDeltaMovement(v);
            if (b.down.y >= 0) player.resetFallDistance();
            return;
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) BUBBLES.clear();
    }
}
