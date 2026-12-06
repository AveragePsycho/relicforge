package com.jams.relicforge.strange;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.cast.Props;
import com.jams.relicforge.core.backrooms.boss.StrangeBosses;
import com.jams.relicforge.core.backrooms.boss.StrangeBosses.Stop;
import com.jams.relicforge.entity.DepartmentHead;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Strange side SB6, the Lift Operator: its room is a lift car that never stops. The car hums and the shaft streams
 * past its walls; every {@link StrangeBosses#STOP_TICKS} a bell, and the doors (a pair of iron panels on one wall) part
 * on a floor that brings something into the car for a while ({@link Stop}: water across the floor, hot tiles, the lights
 * failing, a draught dragging everyone to the doors). After the doors shut the counterweight passes: the Operator comes
 * down through the car from its ceiling to its floor and on under it, the only time it can be hit, swinging at whoever
 * is near and crushing whoever is under it as it reaches the floor (its shadow on the floor first). The rest of the time
 * it's out of sight in the shaft. Held by the Head; never saved.
 */
public final class LiftOperator {
    private final DepartmentHead head;
    private int t, stopNo;
    @Nullable private Stop stop;
    /** The wall the doors are on this stop: 0 north, 1 east, 2 south, 3 west. */
    private int doorWall;
    private final List<Display> props = new ArrayList<>();
    private final List<Vec3> hot = new ArrayList<>();
    private int swingIn;

    public LiftOperator(DepartmentHead head) {
        this.head = head;
    }

    /** Whether the counterweight is going through the car now (it can be hit, and is seen). */
    public boolean passing() {
        return t >= StrangeBosses.PASS_FROM && t < StrangeBosses.PASS_FROM + StrangeBosses.PASS_TICKS;
    }

    public void tick(ServerLevel sl) {
        int[] a = head.arena();
        if (a == null) return;
        List<ServerPlayer> in = players(sl);
        ride(sl, a);
        if (t == 0) open(sl, a);
        if (stop != null && t < StrangeBosses.DOORS_SHUT) floor(sl, a, in);
        if (t == StrangeBosses.DOORS_SHUT) shut(sl);
        boolean was = head.isInvisible();
        head.setInvisible(!passing());
        head.setNoGravity(true);
        if (passing()) pass(sl, a, in, was);
        else head.teleportTo(cx(a), a[4] + 1 - head.getBbHeight(), cz(a));   // up in the shaft, unseen, out of reach
        if (++t >= StrangeBosses.STOP_TICKS) {
            t = 0;
            stopNo++;
        }
    }

    // --- the ride ----------------------------------------------------------------------------------

    /** The shaft streaming past: dust rising along the walls, a hum, a clank now and then. */
    private void ride(ServerLevel sl, int[] a) {
        if (head.tickCount % 4 == 0) {
            double[] w = wallPoint(a, head.getRandom().nextInt(4), head.getRandom().nextDouble());
            SceneFx.play(sl, SceneVerb.DRIP, SceneLook.ROPE_DUST, new Vec3(w[0], a[1] + 0.2 + head.getRandom().nextDouble() * (a[4] - a[1]), w[1]), 0.9f, 4); // was four ASH
        }
        if (head.tickCount % 80 == 0) sl.playSound(null, cx(a), a[1] + 1, cz(a), SoundEvents.MINECART_INSIDE, SoundSource.HOSTILE, 0.5f, 0.5f);
        if (head.tickCount % 140 == 70) sl.playSound(null, cx(a), a[4], cz(a), SoundEvents.CHAIN_PLACE, SoundSource.HOSTILE, 1.2f, 0.5f);
    }

    private void open(ServerLevel sl, int[] a) {
        clearProps();
        stop = StrangeBosses.stop(head.seed(), stopNo);
        doorWall = Math.floorMod(stopNo * 3 + (int) (head.seed() & 3), 4);
        double[] d = wallPoint(a, doorWall, 0.5);
        sl.playSound(null, d[0], a[1] + 1, d[1], com.jams.relicforge.secret.BuildingSounds.CHIME, SoundSource.HOSTILE, 2.0f, 0.8f);
        sl.playSound(null, d[0], a[1] + 1, d[1], com.jams.relicforge.secret.BuildingSounds.GRIND, SoundSource.HOSTILE, 1.5f, 0.6f);
        // The doors: two iron panels standing apart where they parted.
        boolean ns = doorWall % 2 == 0;
        for (int side = -1; side <= 1; side += 2) {
            Vec3 at = new Vec3(d[0] + (ns ? side * 1.6 : 0), a[1] + 1.0, d[1] + (ns ? 0 : side * 1.6));
            Display p = Props.box(sl, at, Blocks.IRON_BLOCK.defaultBlockState(), ns ? 1.0f : 0.15f, 2.2f, ns ? 0.15f : 1.0f, 1.0f);
            if (p != null) props.add(p);
        }
        if (stop == Stop.FLOODED) {
            Display w = Props.box(sl, new Vec3(cx(a), a[1] + 1.0, cz(a)), Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState(),
                    a[3] - a[0] + 1, 0.4f, a[5] - a[2] + 1, 0);
            if (w != null) props.add(w);
            sl.playSound(null, d[0], a[1] + 1, d[1], SoundEvents.GENERIC_SPLASH, SoundSource.HOSTILE, 1.6f, 0.6f);
        }
        if (stop == Stop.HOT) {
            hot.clear();
            int n = 4 + head.stage() * 2;
            for (int i = 0; i < n; i++)
                hot.add(new Vec3(a[0] + 1 + head.getRandom().nextInt(Math.max(1, a[3] - a[0] - 1)), a[1] + 1,
                        a[2] + 1 + head.getRandom().nextInt(Math.max(1, a[5] - a[2] - 1))));
        }
    }

    private void shut(ServerLevel sl) {
        int[] a = head.arena();
        double[] d = wallPoint(a, doorWall, 0.5);
        sl.playSound(null, d[0], a[1] + 1, d[1], com.jams.relicforge.secret.BuildingSounds.GRIND, SoundSource.HOSTILE, 1.5f, 0.6f);
        clearProps();
        hot.clear();
        stop = null;
    }

    /** What the floor through the doors brings in, every tick the doors stand open. */
    private void floor(ServerLevel sl, int[] a, List<ServerPlayer> in) {
        double dmg = head.getAttributeValue(Attributes.ATTACK_DAMAGE);
        switch (stop) {
            case FLOODED -> {
                for (ServerPlayer p : in) {
                    if (p.getY() > a[1] + 1.5 || !p.onGround()) continue;   // up on something: out of the water
                    p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 10, 1, false, false));
                    if (t % 20 == 10) p.hurt(head.damageSources().drown(), (float) (dmg * 0.15));
                    if (t % 5 == 0) SceneFx.play(sl, SceneVerb.RING, SceneLook.POOL_WATER, new Vec3(p.getX(), p.getY() + 0.3, p.getZ()), 0.45f, 1); // was SPLASH
                }
            }
            case HOT -> {
                boolean live = t >= 30;
                for (Vec3 h : hot) {
                    if (t % 4 == 0) SceneFx.play(sl, live ? SceneVerb.SPARKS : SceneVerb.PUFF, SceneLook.PIPE_HEAT, new Vec3(h.x + 0.5, h.y + 0.05, h.z + 0.5), 0.5f, 1); // was FLAME / SMOKE
                    if (t == 30) {
                        Display tile = Props.box(sl, new Vec3(h.x + 0.5, h.y + 0.01, h.z + 0.5), Blocks.MAGMA_BLOCK.defaultBlockState(), 1, 0.04f, 1, 0);
                        if (tile != null) props.add(tile);
                    }
                }
                if (live && t % 10 == 0) {
                    for (ServerPlayer p : in) for (Vec3 h : hot) {
                        if (p.getBlockX() == (int) h.x && p.getBlockZ() == (int) h.z && Math.abs(p.getY() - h.y) < 1) {
                            p.hurt(head.damageSources().hotFloor(), (float) (dmg * 0.2));
                            p.setSecondsOnFire(2);
                        }
                    }
                }
            }
            case DARK -> {
                if (t % 40 == 0) {
                    sl.playSound(null, cx(a), a[4], cz(a), com.jams.relicforge.secret.BuildingSounds.BURNOUT, SoundSource.HOSTILE, 1.2f, 0.6f);
                    for (ServerPlayer p : in) p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 50, 0, false, false));
                }
                if (t % 60 == 30) for (ServerPlayer p : in) p.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 20, 0, false, false));
            }
            case DRAUGHT -> {
                double[] d = wallPoint(a, doorWall, 0.5);
                for (ServerPlayer p : in) {
                    Vec3 to = new Vec3(d[0] - p.getX(), 0, d[1] - p.getZ());
                    double len = to.length();
                    if (len < 1.2) {
                        if (t % 20 == 0) {
                            p.hurt(head.damageSources().fall(), (float) (dmg * 0.4));   // half out of the car, the shaft's edge
                            Vec3 back = new Vec3(cx(a) - p.getX(), 0.3, cz(a) - p.getZ()).normalize().scale(1.2);
                            p.setDeltaMovement(back);
                            p.hurtMarked = true;
                        }
                        continue;
                    }
                    if (t % 2 == 0) {
                        p.push(to.x / len * 0.05, 0, to.z / len * 0.05);
                        p.hurtMarked = true;
                    }
                }
                if (t % 3 == 0) SceneFx.play(sl, SceneVerb.PUFF, SceneLook.BOILER_STEAM, new Vec3(cx(a), a[1] + 1.2, cz(a)), 3f, 1); // was CLOUD
                if (t % 40 == 0) sl.playSound(null, d[0], a[1] + 1, d[1], SoundEvents.ELYTRA_FLYING, SoundSource.HOSTILE, 0.4f, 0.6f);
            }
        }
    }

    // --- the counterweight -------------------------------------------------------------------------

    private void pass(ServerLevel sl, int[] a, List<ServerPlayer> in, boolean wasHidden) {
        int k = t - StrangeBosses.PASS_FROM;
        double f = (double) k / StrangeBosses.PASS_TICKS;
        double top = a[4] + 1 - head.getBbHeight(), bottom = a[1] + 1;
        // Down through the car: slow across the middle (where it can be fought), quick in and out.
        double y = f < 0.2 ? top - (top - bottom) * 0.5 * (f / 0.2) * 0.4
                : f < 0.85 ? top - (top - bottom) * (0.2 + 0.8 * (f - 0.2) / 0.65)
                : bottom - (f - 0.85) / 0.15 * 4;
        if (f >= 0.2 && f < 0.85) y = Math.max(bottom, y);
        head.teleportTo(cx(a), y, cz(a));
        head.setDeltaMovement(Vec3.ZERO);
        if (wasHidden) sl.playSound(null, cx(a), top, cz(a), SoundEvents.ANVIL_PLACE, SoundSource.HOSTILE, 1.4f, 0.5f);
        // Its shadow on the floor under it, and the crush as it reaches it.
        if (k % 3 == 0 && f < 0.6)
            SceneFx.play(sl, SceneVerb.RING, SceneLook.HOUSE_INK, new Vec3(cx(a), bottom + 0.05, cz(a)), (float) StrangeBosses.CRUSH_REACH, 2); // was twelve SQUID_INK
        if (k == (int) (StrangeBosses.PASS_TICKS * 0.6)) {
            sl.playSound(null, cx(a), bottom, cz(a), com.jams.relicforge.secret.BuildingSounds.SETTLE, SoundSource.HOSTILE, 2.0f, 0.4f);
            for (ServerPlayer p : in)
                if (Math.hypot(p.getX() - cx(a), p.getZ() - cz(a)) < StrangeBosses.CRUSH_REACH && p.getY() < bottom + 1.5)
                    p.hurt(head.damageSources().mobAttack(head), (float) (head.getAttributeValue(Attributes.ATTACK_DAMAGE) * StrangeBosses.CRUSH_SHARE));
        }
        // Swinging at whoever is near as it goes by.
        if (--swingIn <= 0) {
            swingIn = 20;
            for (ServerPlayer p : in) {
                if (p.distanceTo(head) < 2.2 + head.getBbWidth() / 2) {
                    head.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                    head.doHurtTarget(p);
                    break;
                }
            }
        }
    }

    // --- helpers ---------------------------------------------------------------------------------

    private static double cx(int[] a) {
        return (a[0] + a[3] + 1) / 2.0;
    }

    private static double cz(int[] a) {
        return (a[2] + a[5] + 1) / 2.0;
    }

    /** A point {@code along} (0-1) a wall's inner face: 0 north, 1 east, 2 south, 3 west. */
    private static double[] wallPoint(int[] a, int wall, double along) {
        double x0 = a[0] + 0.6, z0 = a[2] + 0.6, x1 = a[3] + 0.4, z1 = a[5] + 0.4;
        return switch (wall) {
            case 0 -> new double[] {x0 + (x1 - x0) * along, z0};
            case 1 -> new double[] {x1, z0 + (z1 - z0) * along};
            case 2 -> new double[] {x0 + (x1 - x0) * along, z1};
            default -> new double[] {x0, z0 + (z1 - z0) * along};
        };
    }

    private List<ServerPlayer> players(ServerLevel sl) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : sl.players()) if (p.isAlive() && !p.isSpectator() && head.inRoom(p, 0)) out.add(p);
        return out;
    }

    private void clearProps() {
        for (Display d : props) Props.remove(d);
        props.clear();
    }

    /** Nobody to fight: it steps out of the shaft and stands in its car again, seen, as any Head waits. */
    public void rest() {
        if (!head.isNoGravity() && !head.isInvisible()) return;
        clear();
        head.setNoGravity(false);
        head.setInvisible(false);
        int[] a = head.arena();
        if (a != null) head.teleportTo(cx(a), a[1] + 1, cz(a));
    }

    /** Everything it put up taken down, and the ride back to its first stop (a reset, its end). */
    public void clear() {
        clearProps();
        hot.clear();
        stop = null;
        t = 0;
    }
}
