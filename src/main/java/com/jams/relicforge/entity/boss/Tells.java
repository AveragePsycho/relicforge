package com.jams.relicforge.entity.boss;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.backrooms.boss.BossCues;
import com.jams.relicforge.entity.DepartmentHead;
import com.jams.relicforge.network.BossTellPacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.registry.ModSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.registries.RegistryObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * How a Department Head warns and sounds (polish package 11), server side: its tells go to the client as one
 * {@link BossTellPacket} each (drawn by client.backrooms.BossTells, so they show with Particles on Minimal), and its cues
 * ({@link BossCues}) play as layered sounds through the mod's own events, with the subtitles saying what it's doing.
 * Each room's moves call these; slots are per boss, so a room numbers its own shapes.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class Tells {
    private Tells() {}

    /** How far a cue carries: its layers' volume times this (a volume over 1 carries 16 blocks for each). */
    static final float LOUD = 2.0f;

    // --- slots the rooms share (each room numbers its own from 10 up) ----------------------------------------

    /** The tell's main shape, and a second beside it. */
    static final int MAIN = 1, SECOND = 2;
    /** Shapes about a creature (a mark over it, a cord to it): this plus its entity id. */
    static final int ON = 1 << 20;

    // --- shapes -----------------------------------------------------------------------------------------------

    static void send(DepartmentHead h, BossTellPacket p) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> h), p);
    }

    private static void send(DepartmentHead h, int kind, int target, int slot, Vec3 a, Vec3 b, int colour, int ticks, double size, double arg) {
        send(h, new BossTellPacket(kind, h.getId(), target, slot, a, b, colour, ticks, (float) size, (float) arg));
    }

    /** A ring of floor at {@code at}, {@code r} round. */
    static void ring(DepartmentHead h, int slot, Vec3 at, double r, int colour, int ticks) {
        send(h, BossTellPacket.RING, -1, slot, at, at, colour, ticks, r, 0);
    }

    /** A ring on the floor under {@code e}, following it about ({@code floorY}: the floor's height, else NaN for its feet). */
    static void ringOn(DepartmentHead h, int slot, Entity e, double floorY, double r, int colour, int ticks) {
        boolean floor = !Double.isNaN(floorY);
        send(h, BossTellPacket.RING, e.getId(), slot, new Vec3(e.getX(), floor ? floorY : e.getY(), e.getZ()), Vec3.ZERO, colour, ticks, r,
                floor ? 1 : 0);
    }

    /** A fan of floor from {@code from} along {@code dir}, {@code reach} long and {@code halfDeg} either side. */
    static void cone(DepartmentHead h, int slot, Vec3 from, Vec3 dir, double reach, double halfDeg, int colour, int ticks) {
        send(h, BossTellPacket.CONE, -1, slot, from, from.add(dir), colour, ticks, reach, halfDeg);
    }

    /** A fan from the boss that turns to follow {@code at} (till it's sent again fixed). */
    static void coneAt(DepartmentHead h, int slot, Entity at, double reach, double halfDeg, int colour, int ticks) {
        send(h, BossTellPacket.CONE, at.getId(), slot, h.position(), at.position(), colour, ticks, reach, halfDeg);
    }

    /** A strip of floor from {@code a} to {@code b}, {@code half} either side. */
    static void lane(DepartmentHead h, int slot, Vec3 a, Vec3 b, double half, int colour, int ticks) {
        send(h, BossTellPacket.LANE, -1, slot, a, b, colour, ticks, half, 0);
    }

    /** A square of floor blocks, corner to corner, at floor height {@code y} (the top of the floor). */
    static void box(DepartmentHead h, int slot, int x0, double y, int z0, int x1, int z1, int colour, int ticks) {
        send(h, BossTellPacket.BOX, -1, slot, new Vec3(x0, y, z0), new Vec3(x1, y, z1), colour, ticks, 0, 0);
    }

    /** A wall's ghost along a row of blocks (from {@code a} to {@code b}, feet height), {@code height} tall. */
    static void wall(DepartmentHead h, int slot, Vec3 a, Vec3 b, double height, int colour, int ticks) {
        send(h, BossTellPacket.WALL, -1, slot, a, b, colour, ticks, height, 0);
    }

    /** A doorway lit at {@code at} (feet height), {@code dx, dz} the way into the room. */
    static void door(DepartmentHead h, int slot, Vec3 at, int dx, int dz, int colour, int ticks) {
        send(h, BossTellPacket.DOOR, -1, slot, at, new Vec3(dx, 0, dz), colour, ticks, 0, 0);
    }

    /** Ticket, price tag, ink, hush, chalk: the {@link BossTellPacket#MARK} styles. */
    static final int TICKET = 0, TAG = 1, INK = 2, HUSH = 3, CHALK = 4;

    /** A tag over {@code e}'s head (slot {@link #ON} plus its id, so there's one per creature). */
    static void mark(DepartmentHead h, Entity e, int style, int colour, int ticks) {
        send(h, BossTellPacket.MARK, e.getId(), ON + e.getId(), e.position(), e.position(), colour, ticks, 0, style);
    }

    /** Takes the tag off {@code e}. */
    static void unmark(DepartmentHead h, Entity e) {
        send(h, BossTellPacket.MARK, e.getId(), ON + e.getId(), e.position(), e.position(), 0, 0, 0, 0);
    }

    /** Circle, square, triangle: the quiz's shapes. */
    static void shape(DepartmentHead h, int slot, Vec3 at, int kind, double size, boolean upright, boolean answer, int colour, int ticks) {
        send(h, BossTellPacket.SHAPE, -1, slot, at, at, colour, ticks, size, kind + (upright ? 4 : 0) + (answer ? 8 : 0));
    }

    /** A puppet's string, a lane rope, a stream of glyphs: the {@link BossTellPacket#TETHER} styles. */
    static final int STRING = 0, ROPE = 1, GLYPHS = 2;

    /** A cord from the boss to {@code e} (one per creature: its slot is minus one less its id). */
    static void tether(DepartmentHead h, Entity e, int style, int colour, int ticks) {
        send(h, BossTellPacket.TETHER, e.getId(), -1 - e.getId(), e.position(), e.position(), colour, ticks, 0, style);
    }

    /** The barrier arm, swept once round the boss at height {@code y} from {@code angle} radians. */
    static void arm(DepartmentHead h, int slot, double y, double angle, double reach, int ticks) {
        send(h, BossTellPacket.ARM, -1, slot, new Vec3(h.getX(), y, h.getZ()), Vec3.ZERO, 0xE0261A, ticks, reach, angle);
    }

    /** A ball where it is now (sent again each tick it's in flight). */
    static void ball(DepartmentHead h, int slot, Vec3 at, double size, int colour) {
        send(h, BossTellPacket.BALL, -1, slot, at, at, colour, 3, size, 0);
    }

    /** A card flicked from {@code at} at {@code velocity} (blocks a tick), for {@code ticks}. */
    static void card(DepartmentHead h, int slot, Vec3 at, Vec3 velocity, int colour, int ticks) {
        send(h, BossTellPacket.CARD, -1, slot, at, velocity, colour, ticks, 0, 0);
    }

    /** A blow lands at {@code at}: a ring out to {@code r}, a flash, and a shake of {@code shake} (0 to 1) for those near. */
    static void impact(DepartmentHead h, Vec3 at, double r, int colour, double shake) {
        send(h, BossTellPacket.IMPACT, -1, 0, at, at, colour, 1, r, shake);
    }

    /** Light drawn in round the boss, out to {@code r}. */
    static void aura(DepartmentHead h, int slot, double r, int colour, int ticks) {
        send(h, BossTellPacket.AURA, -1, slot, h.position(), h.position(), colour, ticks, r, 0);
    }

    /** A light at {@code top} about to come down on {@code floor}, hitting {@code r} round. */
    static void drop(DepartmentHead h, int slot, Vec3 top, Vec3 floor, double r, int colour, int ticks) {
        send(h, BossTellPacket.DROP, -1, slot, top, floor, colour, ticks, r, 0);
    }

    /** Takes a shape away early. */
    static void clear(DepartmentHead h, int slot) {
        send(h, BossTellPacket.RING, -1, slot, h.position(), h.position(), 0, 0, 0, 0);
    }

    // --- sounds -----------------------------------------------------------------------------------------------

    private record Pending(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch, long due) {}

    private static final List<Pending> PENDING = new ArrayList<>();

    /** Plays a cue at the boss. */
    static void cue(DepartmentHead h, String cue) {
        cue(h.level() instanceof ServerLevel sl ? sl : null, h.position(), cue, 1, 1);
    }

    /** Plays a cue at a place, louder or quieter by {@code loudness}, its pitch scaled by {@code pitch}. */
    public static void cue(ServerLevel sl, Vec3 at, String cue, float loudness, float pitch) {
        if (sl == null) return;
        BossCues.Cue c = BossCues.get(cue);
        RandomSource r = sl.getRandom();
        for (int i = 0; i < c.layers().size(); i++) {
            BossCues.Layer l = c.layers().get(i);
            RegistryObject<SoundEvent> ev = ModSounds.BOSS.get(c.event(i));
            if (ev == null) continue;
            float p = Mth.clamp(l.pitch() * pitch * (0.95f + r.nextFloat() * 0.1f), 0.5f, 2f);
            float v = l.volume() * loudness * LOUD * (0.9f + r.nextFloat() * 0.2f);
            if (l.delay() <= 0) sl.playSound(null, at.x, at.y, at.z, ev.get(), SoundSource.HOSTILE, v, p);
            else PENDING.add(new Pending(sl, at, ev.get(), v, p, sl.getGameTime() + l.delay()));
        }
    }

    static void cue(ServerLevel sl, Vec3 at, String cue) {
        cue(sl, at, cue, 1, 1);
    }

    /** The late layers whose moment has come. */
    @SubscribeEvent
    public static void onTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PENDING.isEmpty() || !(event.level instanceof ServerLevel sl)) return;
        long now = sl.getGameTime();
        Iterator<Pending> it = PENDING.iterator();
        while (it.hasNext()) {
            Pending p = it.next();
            if (p.level() != sl) continue;
            if (p.due() > now) continue;
            it.remove();
            sl.playSound(null, p.at().x, p.at().y, p.at().z, p.sound(), SoundSource.HOSTILE, p.volume(), p.pitch());
        }
        if (PENDING.size() > 512) PENDING.subList(0, PENDING.size() - 512).clear();
    }

    @SubscribeEvent
    public static void onUnload(net.minecraftforge.event.level.LevelEvent.Unload event) {
        PENDING.removeIf(p -> p.level() == event.getLevel());
    }
}
