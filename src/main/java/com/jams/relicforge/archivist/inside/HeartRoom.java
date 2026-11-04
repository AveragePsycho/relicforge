package com.jams.relicforge.archivist.inside;

import com.jams.relicforge.archivist.ArchivistSounds;
import com.jams.relicforge.archivist.inside.heart.HeartCues;
import com.jams.relicforge.archivist.inside.heart.TheHeart;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.HeartArena;
import com.jams.relicforge.core.archivist.inside.HeartProgress;
import com.jams.relicforge.core.archivist.inside.heart.HeartMoves;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.jams.relicforge.core.archivist.inside.Bands.HEART_X;
import static com.jams.relicforge.core.archivist.inside.Bands.HEART_Z;
import static com.jams.relicforge.core.archivist.inside.RingPlan.FLOOR;

/**
 * The Heart's chamber at work (blight/archivist-inside-design.md P1A, P2A), as the server runs it: the room's state is
 * {@link HeartProgress#arena}. Each tick it moves what's due ({@link HeartArena#tick}), redraws just what moved, and moves
 * whoever stands on it: lifted onto a rising plate, set on the floor of a shutting pit, shoved off a ram's face. What the
 * room does follows the form: caged, the Heart bucks the floor under players; fallen, the rams beat every four beats,
 * its slams tear plates up, and each plate it sheds opens the pupil; in its last stand the rams creep in and plates rise
 * as cover before each burst. Won, everything settles back at its own pace.
 */
public final class HeartRoom {
    private HeartRoom() {}

    /** What each plate's current tell looks like (HeartCues.SINKS..COVERS). */
    private static final int[] LOOK = new int[HeartArena.PLATES];
    /** Plates whose next rise throws whoever stands on them up (a buck). */
    private static final boolean[] HEAVING = new boolean[HeartArena.PLATES];
    /** Who each ram's thrust has already struck (and whether it struck the Heart). */
    private static final List<Set<UUID>> RAM_STRUCK = new ArrayList<>();
    private static final boolean[] RAM_HIT_HEART = new boolean[HeartArena.RAMS];

    static {
        for (int i = 0; i < HeartArena.RAMS; i++) RAM_STRUCK.add(new HashSet<>());
    }

    static HeartArena arena(MinecraftServer server) {
        return InsideState.of(server).heart.arena;
    }

    // ---- ticking ----------------------------------------------------------------------------------------------------

    /** A tick of the room while the fight runs ({@code here} the players in the chamber, {@code heart} if it's about). */
    static void tick(MinecraftServer server, ServerLevel level, InsideState s, List<ServerPlayer> here, @Nullable TheHeart heart) {
        HeartProgress h = s.heart;
        HeartArena a = h.arena;
        long t = s.time;
        switch (h.form) {
            case HeartProgress.ROOT -> {
                if (t % HeartMoves.BUCK_EVERY == 0 && h.bars == com.jams.relicforge.core.archivist.inside.HeartPlan.BARS) buck(level, a, here);
            }
            case HeartProgress.FALLEN -> {
                if (t % HeartMoves.RAM_EVERY == 0 && t - h.formAt > 60) beatRams(level, a, here, heart);
            }
            case HeartProgress.LAST -> {
                if (t % HeartMoves.CREEP_EVERY == 0 && t - h.formAt > 60) creep(level, a);
            }
            default -> {}
        }
        tells(level, a, t);
        move(level, s, a);
        if (a.pupil > 0) {
            if (t % 8 == 0) HeartCues.pitWash(level, a.pupil);
            if (t % 20 == 0) wash(level, a);
        }
    }

    /** A tick once the fight is over: everything settles back flush. */
    static void settle(ServerLevel level, InsideState s) {
        HeartArena a = s.heart.arena;
        if (!a.unsettled()) return;
        a.settle();
        move(level, s, a);
    }

    /** Tells while they show: each plate, ram and the pupil about to move. */
    private static void tells(ServerLevel level, HeartArena a, long t) {
        if (t % 6 == 0) {
            for (int p = 0; p < HeartArena.PLATES; p++) if (a.telling(p)) HeartCues.plateTell(level, p, LOOK[p]);
        }
        if (t % 5 == 0) {
            for (int i = 0; i < HeartArena.RAMS; i++) {
                if (!a.ramTelling(i)) continue;
                HeartCues.ramTell(level, i, a.thrustTo(i), 1 - a.ramTell[i] / (float) HeartArena.RAM_TELL);
            }
            if (a.pupilTelling()) HeartCues.pupilTell(level, 1 - a.pupilTell / (float) HeartArena.PUPIL_TELL);
        }
        for (int i = 0; i < HeartArena.RAMS; i++) {
            // the beat before the blow: a deep thud from the wall
            if (a.ramTell[i] == HeartArena.RAM_TELL - 1) {
                double[] f = HeartArena.ramFace(i, 0);
                level.playSound(null, BlockPos.containing(f[0], FLOOR + 3, f[1]), ArchivistSounds.HEARTBEAT, SoundSource.HOSTILE, 3f, 0.7f);
            }
        }
    }

    /** What's due moves; what moved is redrawn and whoever stands in it is moved with it. */
    private static void move(ServerLevel level, InsideState s, HeartArena a) {
        int[] ramWas = a.ram.clone();
        int pupilWas = a.pupil;
        HeartArena.Moved m = a.tick();
        if (!m.any()) return;
        s.publish();
        for (int p = 0; p < HeartArena.PLATES; p++) {
            if ((m.plates >> p & 1) == 0) continue;
            int[] b = HeartArena.box(p);
            InsideWork.restampHeart(level, b[0], b[1], b[2], b[3], FLOOR + HeartArena.SINK - 1, FLOOR + HeartArena.RISE + 1);
            if (level.getGameTime() % 2 == 0 || a.height[p] == a.target[p]) HeartCues.plateGrind(level, p, a.height[p]);
            if (a.height[p] == a.target[p] && a.height[p] != 0) {
                double[] mid = HeartArena.middle(p);
                level.playSound(null, BlockPos.containing(mid[0], FLOOR + 1, mid[1]), ArchivistSounds.PRESS, SoundSource.BLOCKS, 1.2f, 0.45f);
            } else if (level.getGameTime() % 4 == 0) {
                double[] mid = HeartArena.middle(p);
                level.playSound(null, BlockPos.containing(mid[0], FLOOR + 1, mid[1]), SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 1.4f, 0.4f);
            }
            if (HEAVING[p] && a.height[p] > 0) {
                HEAVING[p] = false;
                heave(level, p);
            }
        }
        if (m.pupil) {
            int r = HeartArena.PUPIL_OPEN + 1;
            InsideWork.restampHeart(level, HEART_X - r, HEART_Z - r, HEART_X + r, HEART_Z + r, FLOOR - HeartArena.PIT_DEEP - 1, FLOOR + 1);
            HeartCues.pupilOpen(level, Math.max(a.pupil, pupilWas), a.pupil > pupilWas);
            if (a.pupil > pupilWas && pupilWas == 0)
                level.playSound(null, BlockPos.containing(HEART_X, FLOOR, HEART_Z), SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 4f, 0.5f);
            if (level.getGameTime() % 4 == 0)
                level.playSound(null, BlockPos.containing(HEART_X, FLOOR, HEART_Z), SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 2.5f, 0.5f);
        }
        for (int i = 0; i < HeartArena.RAMS; i++) {
            if ((m.rams >> i & 1) == 0) continue;
            int[] b = HeartArena.ramBox(i, Math.max(ramWas[i], a.ram[i]) + 1);
            InsideWork.restampHeart(level, b[0], b[1], b[2], b[3], FLOOR, FLOOR + HeartArena.RAM_H + 1);
            if (a.ram[i] > ramWas[i]) shove(level, i, a.ram[i], a.ramOut[i]);
            if (ramWas[i] == 0 && a.ram[i] > 0) {
                RAM_STRUCK.get(i).clear();
                RAM_HIT_HEART[i] = false;
            }
            if ((m.struck >> i & 1) != 0) {
                HeartCues.ramStrike(level, i, a.ram[i]);
                double[] f = HeartArena.ramFace(i, a.ram[i]);
                level.playSound(null, BlockPos.containing(f[0], FLOOR + 3, f[1]), ArchivistSounds.PRESS, SoundSource.HOSTILE, 3f, 0.35f);
                level.playSound(null, BlockPos.containing(f[0], FLOOR + 3, f[1]), SoundEvents.PISTON_EXTEND, SoundSource.HOSTILE, 3f, 0.4f);
                RAM_STRUCK.get(i).clear();
                RAM_HIT_HEART[i] = false;
            }
        }
        lift(level, a);
    }

    // ---- what the room does to whoever is in it ------------------------------------------------------------------------

    /** The top of the floor under (x, z) as the room stands: up on a risen plate, down in a sunk one or the pit. */
    public static double floorTop(HeartArena a, double x, double z) {
        double r = com.jams.relicforge.core.archivist.inside.HeartPlan.reach(x, z);
        int pit = HeartArena.pitDepth(a.pupil, r);
        if (pit > 0) return FLOOR + 1 - pit;
        int p = HeartArena.plateAt(x, z);
        return FLOOR + 1 + (p < 0 ? 0 : a.height[p]);
    }

    /** Everyone sunk into the floor where it rose under them is set on top of it (a plate rising, the pit shutting). */
    private static void lift(ServerLevel level, HeartArena a) {
        AABB box = new AABB(HEART_X - Bands.HEART_R, FLOOR - HeartArena.PIT_DEEP - 1, HEART_Z - Bands.HEART_R, HEART_X + Bands.HEART_R + 1,
                FLOOR + HeartArena.RISE + 2, HEART_Z + Bands.HEART_R + 1);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && !e.isPassenger() && !e.noPhysics)) {
            double top = floorTop(a, e.getX(), e.getZ());
            if (e.getY() < top - 0.02 && e.getY() > top - 8) {
                e.teleportTo(e.getX(), top, e.getZ());
                e.setDeltaMovement(e.getDeltaMovement().x, Math.max(0, e.getDeltaMovement().y), e.getDeltaMovement().z);
                e.hurtMarked = true;
            }
        }
    }

    /** A bucked plate heaves up under people: thrown up, a little hurt. */
    private static void heave(ServerLevel level, int plate) {
        double[] mid = HeartArena.middle(plate);
        HeartCues.plateHeave(level, plate);
        level.playSound(null, BlockPos.containing(mid[0], FLOOR + 1, mid[1]), ArchivistSounds.BURST, SoundSource.HOSTILE, 1.6f, 0.6f);
        int[] b = HeartArena.box(plate);
        AABB box = new AABB(b[0], FLOOR - 1, b[1], b[2] + 1, FLOOR + HeartArena.RISE + 3, b[3] + 1);
        for (Player p : level.getEntitiesOfClass(Player.class, box, HeartRoom::fair)) {
            if (HeartArena.plateAt(p.getX(), p.getZ()) != plate) continue;
            p.hurt(level.damageSources().magic(), HeartMoves.BUCK_HIT);
            p.setDeltaMovement(p.getDeltaMovement().x * 0.5, HeartMoves.BUCK_LIFT, p.getDeltaMovement().z * 0.5);
            p.hurtMarked = true;
        }
    }

    /** A ram coming out shoves whoever is in front of its face along with it; on a thrust it hurts them, and staggers the Heart. */
    private static void shove(ServerLevel level, int ram, int out, boolean thrust) {
        double ang = HeartArena.ramAngle(ram), c = Math.cos(ang), s = Math.sin(ang);
        int[] b = HeartArena.ramBox(ram, out + 2);
        AABB box = new AABB(b[0], FLOOR, b[1], b[2] + 1, FLOOR + 1 + HeartArena.RAM_H + 1, b[3] + 1);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && !e.isPassenger())) {
            double half = e.getBbWidth() * 0.5;
            double[] f = HeartArena.ramFrame(ram, e.getX(), e.getZ());
            if (Math.abs(f[1]) > HeartArena.RAM_HALF + 0.5 + half) continue;
            double face = Bands.HEART_R - out;
            if (f[0] + half <= face || e.getY() > FLOOR + 1 + HeartArena.RAM_H) continue;
            // put it in front of the face, carried in
            double back = f[0] + half - face + 0.05;
            e.teleportTo(e.getX() - c * back, e.getY(), e.getZ() - s * back);
            if (!thrust) continue;
            if (e instanceof TheHeart heart) {
                if (!RAM_HIT_HEART[ram]) {
                    RAM_HIT_HEART[ram] = true;
                    heart.rammed(new Vec3(-c, 0, -s));
                }
                continue;
            }
            if (!RAM_STRUCK.get(ram).add(e.getUUID())) continue;
            if (e instanceof Player p && !fair(p)) continue;
            e.hurt(level.damageSources().magic(), HeartMoves.RAM_HIT);
            e.setDeltaMovement(-c * 1.1, 0.35, -s * 1.1);
            e.hurtMarked = true;
        }
    }

    /** The open pit's Blight burns whoever is down in it. */
    private static void wash(ServerLevel level, HeartArena a) {
        double r = a.pupil;
        AABB box = new AABB(HEART_X - r, FLOOR - HeartArena.PIT_DEEP - 1, HEART_Z - r, HEART_X + r + 1, FLOOR + 0.5, HEART_Z + r + 1);
        for (Player p : level.getEntitiesOfClass(Player.class, box, HeartRoom::fair)) {
            if (com.jams.relicforge.core.archivist.inside.HeartPlan.reach(p.getX(), p.getZ()) >= r || p.getY() > FLOOR) continue;
            p.hurt(level.damageSources().magic(), HeartMoves.WASH);
        }
    }

    private static boolean fair(Player p) {
        return p.isAlive() && !p.isCreative() && !p.isSpectator();
    }

    // ---- what the Heart does to the room -----------------------------------------------------------------------------

    /** Caged, it bucks the floor: the plates under a few players heave up after a tell. */
    private static void buck(ServerLevel level, HeartArena a, List<ServerPlayer> here) {
        List<Integer> under = new ArrayList<>();
        for (ServerPlayer p : here) {
            int plate = HeartArena.plateAt(p.getX(), p.getZ());
            if (plate >= 0 && !a.busy(plate) && a.height[plate] == 0 && !under.contains(plate)) under.add(plate);
        }
        Collections.shuffle(under, new java.util.Random(level.random.nextLong()));
        int n = Math.min(under.size(), HeartMoves.bucks(here.size()));
        for (int i = 0; i < n; i++) {
            int p = under.get(i);
            if (a.move(p, HeartArena.RISE, HeartArena.TELL, HeartArena.HEAVE, HeartMoves.BUCK_STAY)) {
                LOOK[p] = HeartCues.RISES;
                HEAVING[p] = true;
                HeartCues.plateTell(level, p, LOOK[p]);
            }
        }
        if (n > 0) level.playSound(null, BlockPos.containing(HEART_X, FLOOR + 1, HEART_Z), ArchivistSounds.HEARTBEAT, SoundSource.HOSTILE, 4f, 0.35f);
    }

    /** The rams beat: the ones with the Heart or players in their way, else one at random now and then. */
    private static void beatRams(ServerLevel level, HeartArena a, List<ServerPlayer> here, @Nullable TheHeart heart) {
        int[] score = new int[HeartArena.RAMS];
        for (int i = 0; i < HeartArena.RAMS; i++) {
            int reach = a.thrustTo(i) + 2;
            if (heart != null && HeartArena.underRam(i, reach + 2, heart.getX(), heart.getZ())) score[i] += 3;
            for (ServerPlayer p : here) if (HeartArena.underRam(i, reach, p.getX(), p.getZ())) score[i]++;
        }
        int fired = 0;
        for (int k = 0; k < HeartMoves.RAMS_AT_ONCE; k++) {
            int best = -1;
            for (int i = 0; i < HeartArena.RAMS; i++) if (score[i] > 0 && !a.ramBusy(i) && (best < 0 || score[i] > score[best])) best = i;
            if (best < 0) break;
            score[best] = 0;
            if (a.thrust(best)) fired++;
        }
        if (fired == 0 && level.random.nextBoolean()) a.thrust(level.random.nextInt(HeartArena.RAMS));
    }

    /** The last stand: the ram with the least crept in comes another step in. */
    private static void creep(ServerLevel level, HeartArena a) {
        int best = -1;
        for (int i = 0; i < HeartArena.RAMS; i++) if (best < 0 || a.ramRest[i] < a.ramRest[best]) best = i;
        if (best >= 0 && a.creep(best)) {
            double[] f = HeartArena.ramFace(best, 0);
            level.playSound(null, BlockPos.containing(f[0], FLOOR + 3, f[1]), SoundEvents.PISTON_EXTEND, SoundSource.HOSTILE, 4f, 0.3f);
            HeartCues.ramTell(level, best, a.ramRest[best], 1);
        }
    }

    /** The Fallen's slam tears up the plates round where it lands (not the one it landed on, nor the one it stands on): they rear up as walls. */
    public static void tearUp(ServerLevel level, Vec3 at, TheHeart heart) {
        HeartArena a = arena(level.getServer());
        int own = HeartArena.plateAt(heart.getX(), heart.getZ()), hit = HeartArena.plateAt(at.x, at.z);
        List<int[]> near = new ArrayList<>();
        for (int p = 0; p < HeartArena.PLATES; p++) {
            if (p == own || p == hit || a.busy(p) || a.height[p] != 0) continue;
            double[] m = HeartArena.middle(p);
            double d = Math.hypot(m[0] - at.x, m[1] - at.z);
            if (d <= HeartMoves.TEAR_R) near.add(new int[] {p, (int) (d * 100)});
        }
        near.sort((x, y) -> Integer.compare(x[1], y[1]));
        for (int i = 0; i < Math.min(2, near.size()); i++) {
            int p = near.get(i)[0];
            if (a.move(p, HeartArena.RISE, HeartMoves.TEAR_TELL, HeartArena.HEAVE, HeartMoves.TEAR_STAY)) {
                LOOK[p] = HeartCues.RISES;
                HeartCues.plateTell(level, p, LOOK[p]);
            }
        }
    }

    /** The Fallen walked into a risen plate: it smashes it back down. */
    public static void smash(ServerLevel level, int plate) {
        HeartArena a = arena(level.getServer());
        if (plate < 0 || a.height[plate] <= 0) return;
        a.flatten(plate);
        HEAVING[plate] = false;
        HeartCues.plateHeave(level, plate);
        double[] m = HeartArena.middle(plate);
        level.playSound(null, BlockPos.containing(m[0], FLOOR + 2, m[1]), SoundEvents.ANVIL_BREAK, SoundSource.HOSTILE, 2.5f, 0.5f);
    }

    /** A tendril's slam lands on a risen plate: it's beaten back down. */
    public static void slammed(ServerLevel level, double x, double z) {
        int p = HeartArena.plateAt(x, z);
        if (p >= 0 && arena(level.getServer()).height[p] > 0) smash(level, p);
    }

    /** The Fallen tears a slab out of the floor in front of it to throw: that plate is left a pit for a while. */
    public static void rip(ServerLevel level, double x, double z) {
        HeartArena a = arena(level.getServer());
        int p = HeartArena.plateAt(x, z);
        if (p < 0 || a.busy(p)) return;
        if (a.height[p] > 0) a.flatten(p);
        else if (a.move(p, HeartArena.SINK, 0, HeartArena.HEAVE, HeartMoves.TEAR_STAY)) LOOK[p] = HeartCues.SINKS;
    }

    /** Each plate it sheds, the pupil opens a while. */
    public static void shed(ServerLevel level) {
        HeartArena a = arena(level.getServer());
        if (a.openPupil(HeartMoves.PUPIL_STAY))
            level.playSound(null, BlockPos.containing(HEART_X, FLOOR, HEART_Z), ArchivistSounds.INHALE, SoundSource.HOSTILE, 3f, 0.4f);
    }

    /** Whether (x, y, z) is down in the open pupil's pit. */
    public static boolean inPit(MinecraftServer server, double x, double y, double z) {
        HeartArena a = arena(server);
        return a.pupil > 0 && com.jams.relicforge.core.archivist.inside.HeartPlan.reach(x, z) < a.pupil - 1.5 && y < FLOOR + 0.5;
    }

    /** Whether (x, z) is over the open pupil (where a charge would carry it in). */
    public static boolean overPit(MinecraftServer server, double x, double z) {
        HeartArena a = arena(server);
        return a.pupil > HeartArena.PUPIL_FROM && com.jams.relicforge.core.archivist.inside.HeartPlan.reach(x, z) < a.pupil - 2;
    }

    /** Before each burst of its last stand: last time's cover settles and new plates rise round the hall as cover. */
    public static void cover(ServerLevel level, int stay) {
        HeartArena a = arena(level.getServer());
        List<Integer> free = new ArrayList<>();
        for (int p = HeartArena.SECTORS; p < HeartArena.PLATES; p++) if (!a.busy(p) && a.height[p] == 0) free.add(p);
        Collections.shuffle(free, new java.util.Random(level.random.nextLong()));
        for (int i = 0; i < Math.min(HeartMoves.COVER, free.size()); i++) {
            int p = free.get(i);
            if (a.move(p, HeartArena.RISE, 10, 2, stay)) LOOK[p] = HeartCues.COVERS;
        }
    }

    /** The Heart lands from its cage: the inner ring of plates heaves round it and settles. */
    public static void landed(ServerLevel level) {
        HeartArena a = arena(level.getServer());
        for (int p = 0; p < HeartArena.SECTORS; p++) {
            if (a.move(p, 2, 0, HeartArena.HEAVE, 30)) {
                LOOK[p] = HeartCues.RISES;
                HEAVING[p] = true;
            }
        }
    }

    /** Its last stand begins: the pupil shuts under it and the rams start to creep. */
    public static void lastStand(ServerLevel level) {
        HeartArena a = arena(level.getServer());
        a.shutPupil();
    }

    /** The whole floor redrawn (the fight begun again over a room left out of place). */
    static void redrawAll(ServerLevel level) {
        int r = Bands.HEART_R;
        InsideWork.restampHeart(level, HEART_X - r, HEART_Z - r, HEART_X + r, HEART_Z + r, FLOOR - HeartArena.PIT_DEEP - 1, FLOOR + HeartArena.RAM_H + 1);
    }
}
