package com.jams.relicforge.entity.boss;

import com.jams.relicforge.backrooms.BackroomsCarpetBlock;
import com.jams.relicforge.backrooms.CeilingTileBlock;
import com.jams.relicforge.backrooms.CubiclePartitionBlock;
import com.jams.relicforge.backrooms.FluorescentPanelBlock;
import com.jams.relicforge.backrooms.OfficeDeskBlock;
import com.jams.relicforge.backrooms.OfficeFurnitureBlock;
import com.jams.relicforge.backrooms.WallpaperBlock;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.effect.LentBlocks;
import com.jams.relicforge.entity.DepartmentHead;
import com.jams.relicforge.realm.PlacedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * The Custodian's room moves in the Unfinished Room (rf279, design 3.1): Rearrange (its signature), Lights Out, Damp,
 * Hum, Noclip and Reply All. Moved out of DepartmentHead in rf282 so each level keeps its own.
 *
 * <p>rf724 (audit F9, the first Head most players meet brought up to the others): Lights Out is a hunt (its own panels
 * the only light, it strikes out of the dark where a 1 s glow showed); from its third stage Rearrange presses two walls
 * in on its target to a one-wide gap; the ceiling comes down round the fight from its second stage, faster each stage
 * (tiles and, later, the troffers too, so the room darkens and drips); and Reply All opens copies of the office door
 * round the room with a lesser Facsimile stepping out of each.
 */
public final class LobbyRoom implements RoomMoves {
    /** Its tells' colours (polish 11): the panels' light, wallpaper, damp, the gap it steps through. */
    private static final int LIGHT = 0xF2E68C, PAPER = 0xE8C77A, WATER = 0x7FB8E0, VOID = 0xB070F0;
    /** Rearrange: walls this tall stand this long; Lights Out and Damp last this long. */
    static final int WALL_HEIGHT = 4, WALL_TICKS = 160, DARK_TICKS = 160, DAMP_TICKS = 200, DAMP_RADIUS = 5;
    static final double HUM_RADIUS = 10;
    /** Hum: what its pulse takes, as a share of its attack. */
    static final double HUM_SCALE = 0.4;

    /** Lights Out's hunt: strikes 1 + stage (at most 3), this far apart; each glows this long first, hits this far round. */
    static final int HUNT_FIRST = 25, HUNT_EVERY = 40, HUNT_TELL = 20;
    static final double HUNT_RADIUS = 1.7, HUNT_SCALE = 1.3;

    /** The press (Rearrange from its third stage): the walls start this far either side of you, this long, and step in. */
    static final int PRESS_STAGE = 2, PRESS_OFF = 3, PRESS_HALF = 5, PRESS_STEP = 12;
    static final double PRESS_SCALE = 0.9;

    /** The falling ceiling, from its second stage: one every this many ticks less a share each stage; its tell; its hit. */
    static final int FALL_STAGE = 1, FALL_EVERY = 110, FALL_FASTER = 20, FALL_LEAST = 40, FALL_TELL = 30, HOLE_TICKS = 1200;
    static final double FALL_RADIUS = 1.4, FALL_SCALE = 0.8;

    /** Reply All: doors 2 + stage (at most 4), never past this many lesser ones about; its tell. */
    static final int REPLY_MOST = 4, REPLY_TELL = 30;

    /** What a Custodian has going: its Rearrange walls, the hunt, the press, the ceiling's falls, Reply All's doors. */
    private static final class State {
        /** Rearrange's walls, chosen as its tell starts (a lost one is chosen again as it lands). */
        List<int[]> lines;
        /** The press it will bring in with them: {alongX 1/0, a, b, from, to} (a and b the two walls' lines), or null. */
        int[] pressPlan;
        /** The press standing: the walls' lines now, how long till the next step in, and when they go. */
        int[] press;
        int pressStep;
        long pressDue;
        /** The hunt: strikes left, ticks till the next starts, the one under way (where it glowed, ticks till it lands). */
        int huntLeft, huntWait = -1, strikeTicks = -1;
        Vec3 strikeAt;
        UUID strikeOn;
        /** The ceiling: when the next comes down, and those on their way {ceiling x, y, z, floor y, ticks left}. */
        long nextFall;
        final List<int[]> falls = new ArrayList<>();
        /** Where the ceiling came down this fight (it drips there), and everything it has on loan, to give back. */
        final List<BlockPos> holes = new ArrayList<>();
        final Set<BlockPos> lent = new HashSet<>();
        /** Reply All's doors: {x, y, z, dx, dz}. */
        final List<int[]> doors = new ArrayList<>();
    }

    private static final Map<DepartmentHead, State> STATES = new WeakHashMap<>();

    private static State state(DepartmentHead h) {
        return STATES.computeIfAbsent(h, k -> new State());
    }

    /** What a part is made of, in the room. */
    @Override
    public boolean madeOf(String part, BlockState s) {
        Block b = s.getBlock();
        return switch (BossSheet.id(part)) {
            case "troffer_carapace" -> b instanceof FluorescentPanelBlock || b instanceof CeilingTileBlock;
            case "cubicle_pauldron" -> b instanceof CubiclePartitionBlock;
            case "ceiling_cables" -> b instanceof CeilingTileBlock;
            case "carpet_mantle" -> b instanceof OfficeDeskBlock || b instanceof OfficeFurnitureBlock;
            case "crt_head" -> b instanceof OfficeFurnitureBlock;
            default -> b instanceof FluorescentPanelBlock;
        };
    }

    @Override
    public int tellTicks(String move) {
        return switch (move) {
            case BossSheet.Moves.REPLY_ALL -> REPLY_TELL;
            case BossSheet.Moves.REARRANGE -> 25;
            default -> 20;
        };
    }

    @Override
    public boolean ready(DepartmentHead h, String move, LivingEntity target) {
        State st = STATES.get(h);
        // Nothing new while it hunts in the dark or its press is closing.
        if (st != null && (st.huntLeft > 0 || st.strikeTicks >= 0 || st.press != null && st.pressStep >= 0)) return false;
        double d = h.distanceTo(target);
        return switch (move) {
            case BossSheet.Moves.REPLY_ALL -> h.arena() != null && d <= 24 && h.broodAlive((ServerLevel) h.level()) < REPLY_MOST;
            case BossSheet.Moves.HUM -> d <= HUM_RADIUS * h.rangeScale() * 0.75;
            default -> d <= 24;
        };
    }

    @Override
    public void startTell(DepartmentHead h, ServerLevel sl, String move) {
        int ticks = tellTicks(move);
        State st = state(h);
        switch (move) {
            case BossSheet.Moves.REARRANGE -> {
                // The walls are chosen now and drawn where they'll come up: time to get to a gap.
                LivingEntity t = h.getTarget();
                st.lines = plan(h, t);
                st.pressPlan = h.stage() >= PRESS_STAGE && t != null ? pressPlan(h, t) : null;
                int[] a = h.arena();
                int slot = 10;
                if (a != null) {
                    double height = Math.min(a[4] - 1, a[1] + WALL_HEIGHT) - a[1];
                    int gapW = gap(h);
                    for (int[] l : st.lines) {
                        boolean alongX = l[0] == 1;
                        // Two runs: either side of the gap.
                        for (int[] run : new int[][] {{l[2], l[4] - 1}, {l[4] + gapW, l[3]}}) {
                            if (run[1] < run[0]) continue;
                            Tells.wall(h, slot++, runFrom(alongX, l[1], run[0], a[1] + 1), runTo(alongX, l[1], run[1], a[1] + 1), height, PAPER, ticks);
                        }
                    }
                    int[] p = st.pressPlan;
                    if (p != null) {
                        boolean alongX = p[0] == 1;
                        for (int at : new int[] {p[1], p[2]})
                            Tells.wall(h, slot++, runFrom(alongX, at, p[3], a[1] + 1), runTo(alongX, at, p[4], a[1] + 1), height, LIGHT, ticks);
                        // The one-wide strip it'll close to, along its middle.
                        int mid = (p[1] + p[2]) / 2;
                        Tells.lane(h, slot, runFrom(alongX, mid, p[3], a[1] + 1.05), runTo(alongX, mid, p[4], a[1] + 1.05), 0.5, LIGHT, ticks);
                    }
                }
                Tells.cue(h, st.pressPlan != null ? "lobby.press" : "lobby.rearrange");
            }
            case BossSheet.Moves.LIGHTS_OUT -> {
                Tells.aura(h, Tells.MAIN, h.getBbWidth() * 1.4, LIGHT, ticks);
                Tells.cue(h, "lobby.lights_out");
            }
            case BossSheet.Moves.DAMP -> {
                Tells.ringOn(h, Tells.MAIN, h, Double.NaN, DAMP_RADIUS + h.stage(), WATER, ticks);
                Tells.cue(h, "lobby.damp");
            }
            case BossSheet.Moves.HUM -> {
                Tells.ringOn(h, Tells.MAIN, h, Double.NaN, HUM_RADIUS * h.rangeScale() * 0.75, LIGHT, ticks);
                Tells.aura(h, Tells.SECOND, h.getBbWidth(), LIGHT, ticks);
                Tells.cue(h, "lobby.hum");
            }
            case BossSheet.Moves.NOCLIP -> {
                Tells.aura(h, Tells.MAIN, h.getBbWidth() * 1.2, VOID, ticks);
                LivingEntity t = h.getTarget();
                if (t != null) Tells.mark(h, t, Tells.CHALK, VOID, ticks);
                Tells.cue(h, "lobby.noclip");
            }
            case BossSheet.Moves.REPLY_ALL -> {
                pickDoors(h, sl, st);
                int slot = 40;
                for (int[] d : st.doors) Tells.door(h, slot++, new Vec3(d[0] + 0.5, d[1], d[2] + 0.5), d[3], d[4], PAPER, ticks);
                Tells.cue(h, "lobby.reply_all");
            }
            default -> {}
        }
    }

    /** Where a wall run along line {@code at} starts and ends (the ends of block columns {@code u}). */
    private static Vec3 runFrom(boolean alongX, int at, int u, double y) {
        return alongX ? new Vec3(u, y, at + 0.5) : new Vec3(at + 0.5, y, u);
    }

    private static Vec3 runTo(boolean alongX, int at, int u, double y) {
        return alongX ? new Vec3(u + 1, y, at + 0.5) : new Vec3(at + 0.5, y, u + 1);
    }

    /** Rearrange's gaps: two wide, one wide from its third stage. */
    private static int gap(DepartmentHead h) {
        return h.stage() >= PRESS_STAGE ? 1 : 2;
    }

    /** The tell, every tick until it lands: a little dust and spark round it (the warning itself is the shapes). */
    @Override
    public void tell(DepartmentHead h, ServerLevel sl, String move) {
        if (h.tickCount % 6 != 0) return;
        switch (move) {
            // its panels spark
            case BossSheet.Moves.LIGHTS_OUT -> scene(sl, SceneVerb.FLICKER, SceneLook.TUBE_LIGHT, at(h, 0.9), h.getBbWidth() * 0.4f, 2);
            // it drips
            case BossSheet.Moves.DAMP -> scene(sl, SceneVerb.DRIP, SceneLook.DAMP_CARPET, at(h, 0.7), h.getBbWidth() * 0.5f, 3);
            // a haze of light round it
            case BossSheet.Moves.HUM -> scene(sl, SceneVerb.RISE, SceneLook.TUBE_LIGHT, at(h, 0.3), h.getBbWidth() * 0.6f, 3);
            // it starts coming apart into the wall
            case BossSheet.Moves.NOCLIP -> scene(sl, SceneVerb.SWIRL, SceneLook.TUBE_LIGHT, at(h, 0.5), h.getBbWidth() * 0.5f, 3);
            case BossSheet.Moves.REPLY_ALL -> {
                // light leaking round the edge of each door it'll send through
                State st = STATES.get(h);
                if (st != null) for (int[] d : st.doors) {
                    Vec3 foot = new Vec3(d[0] + 0.5 - d[3] * 0.4, d[1], d[2] + 0.5 - d[4] * 0.4);
                    SceneFx.play(sl, SceneVerb.TRAIL, SceneLook.TUBE_LIGHT, foot, foot.add(0, 2, 0), 0.3f, 2);
                }
            }
            default -> {}
        }
    }

    @Override
    public void land(DepartmentHead h, ServerLevel sl, String move, LivingEntity target) {
        switch (move) {
            case BossSheet.Moves.REARRANGE -> rearrange(h, sl, target);
            case BossSheet.Moves.LIGHTS_OUT -> lightsOut(h, sl);
            case BossSheet.Moves.DAMP -> damp(h, sl);
            case BossSheet.Moves.HUM -> hum(h, sl);
            case BossSheet.Moves.NOCLIP -> noclip(h, sl, target);
            case BossSheet.Moves.REPLY_ALL -> replyAll(h, sl);
            default -> {}
        }
    }

    // --- what lasts: the hunt, the press, the ceiling ---------------------------------------------------------------

    @Override
    public void tick(DepartmentHead h, ServerLevel sl) {
        State st = STATES.get(h);
        int[] a = h.arena();
        if (a == null) return;
        boolean fight = h.getTarget() != null && h.inRoom(h.getTarget(), 1);
        if (st == null) {
            if (!fight || h.stage() < FALL_STAGE) return;
            st = state(h);
        }
        if (st.huntLeft > 0 || st.strikeTicks >= 0) hunt(h, sl, st);
        if (st.press != null) press(h, sl, st);
        ceiling(h, sl, st, fight);
        if (h.tickCount % 10 == 0) drips(h, sl, st);
    }

    @Override
    public void onStage(DepartmentHead h, ServerLevel sl, int stage) {
        // The ceiling it shed comes down at once, the first time and each stage after: the room tells you it's worse.
        if (stage >= FALL_STAGE) state(h).nextFall = sl.getGameTime() + 20;
    }

    @Override
    public void gone(DepartmentHead h, ServerLevel sl) {
        State st = STATES.remove(h);
        if (st == null) return;
        LentBlocks lent = LentBlocks.get(sl);
        for (BlockPos p : st.lent) lent.giveBackNow(sl, p);
    }

    // --- Lights Out: the hunt ---------------------------------------------------------------------------------------

    /** Every light in the room goes out for a while, and it hunts in the dark: its own panels are all that's lit. */
    private static void lightsOut(DepartmentHead h, ServerLevel sl) {
        int[] a = h.arena();
        if (a == null) return;
        LentBlocks lent = LentBlocks.get(sl);
        int dark = DARK_TICKS + 20 * h.stage();
        long due = sl.getGameTime() + dark;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = a[1]; y <= a[4]; y++)
            for (int x = a[0] - 1; x <= a[3] + 1; x++)
                for (int z = a[2] - 1; z <= a[5] + 1; z++) {
                    p.set(x, y, z);
                    BlockState s = sl.getBlockState(p);
                    if (!(s.getBlock() instanceof FluorescentPanelBlock) || !s.getValue(FluorescentPanelBlock.LIT) || lent.lent(p)) continue;
                    lent.lendQuietly(sl, p.immutable(), s.setValue(FluorescentPanelBlock.LIT, false).setValue(FluorescentPanelBlock.FLICKERS, false), due);
                }
        State st = state(h);
        st.huntLeft = 1 + Math.min(2, h.stage());
        st.huntWait = HUNT_FIRST;
        st.strikeTicks = -1;
        Tells.cue(h, "lobby.lights_out_land");
    }

    /**
     * The hunt: it picks someone in the room, its panels glow where it'll come out (a second's warning), then it's there
     * and strikes. Off the glow by then, it finds nothing.
     */
    private static void hunt(DepartmentHead h, ServerLevel sl, State st) {
        if (st.strikeTicks >= 0) {
            h.getNavigation().stop();
            if (--st.strikeTicks > 0) return;
            st.strikeTicks = -1;
            strike(h, sl, st);
            return;
        }
        // In the dark its own panels are all that's lit: a flicker on it now and then.
        if (h.tickCount % 8 == 0) scene(sl, SceneVerb.FLICKER, SceneLook.TUBE_LIGHT, at(h, 0.85), h.getBbWidth() * 0.35f, 1);
        if (--st.huntWait > 0) return;
        List<Player> in = inRoom(h, sl);
        if (in.isEmpty()) {
            st.huntLeft = 0;
            return;
        }
        Player prey = in.get(h.getRandom().nextInt(in.size()));
        st.huntLeft--;
        st.huntWait = HUNT_EVERY;
        st.strikeTicks = HUNT_TELL;
        st.strikeAt = prey.position();
        st.strikeOn = prey.getUUID();
        Tells.ring(h, Tells.SECOND, st.strikeAt, HUNT_RADIUS, LIGHT, HUNT_TELL);
        Tells.aura(h, Tells.MAIN, h.getBbWidth() * 1.1, LIGHT, HUNT_TELL);
        Tells.cue(sl, st.strikeAt, "lobby.hunt");
    }

    private static void strike(DepartmentHead h, ServerLevel sl, State st) {
        Vec3 at = st.strikeAt;
        if (at == null) return;
        // It comes out of the dark beside the glow, facing in (behind whoever it hunted, if they're still on it).
        Vec3 face = sl.getEntity(st.strikeOn) instanceof LivingEntity prey ? prey.getLookAngle().multiply(1, 0, 1) : Vec3.ZERO;
        if (face.lengthSqr() < 1e-4) face = h.position().subtract(at).multiply(1, 0, 1).scale(-1);
        if (face.lengthSqr() < 1e-4) face = new Vec3(0, 0, 1);
        face = face.normalize();
        Vec3 from = h.position();
        for (double back : new double[] {1.6, 2.4, 1.0, 3.2}) {
            Vec3 to = at.subtract(face.scale(back + h.getBbWidth() * 0.3));
            if (!sl.noCollision(h, h.getBoundingBox().move(to.subtract(from)))) continue;
            // carpet dust where it stood
            scene(sl, SceneVerb.PUFF, SceneLook.TUBE_LIGHT, from.add(0, h.getBbHeight() * 0.5, 0), h.getBbWidth() * 0.8f, 6);
            h.teleportTo(to.x, to.y, to.z);
            h.setYRot((float) Math.toDegrees(Math.atan2(-face.x, face.z)));
            h.yBodyRot = h.getYRot();
            break;
        }
        float hit = (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * HUNT_SCALE);
        boolean any = false;
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(HUNT_RADIUS + 0.5, 2, HUNT_RADIUS + 0.5))) {
            if (h.spares(e) || e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            if (e.position().subtract(at).horizontalDistanceSqr() > HUNT_RADIUS * HUNT_RADIUS || Math.abs(e.getY() - at.y) > 2) continue;
            if (e.hurt(sl.damageSources().mobAttack(h), hit)) {
                Vec3 out = e.position().subtract(at).multiply(1, 0, 1);
                if (out.lengthSqr() < 1e-4) out = face;
                out = out.normalize();
                e.setDeltaMovement(out.x * 0.6, 0.3, out.z * 0.6);
                e.hurtMarked = true;
                any = true;
            }
        }
        h.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        Tells.impact(h, at, HUNT_RADIUS, LIGHT, any ? 0.4 : 0.15);
        Tells.cue(sl, at, "lobby.hunt_strike");
    }

    // --- Rearrange and its press ------------------------------------------------------------------------------------

    /**
     * Where Rearrange's walls will come up (chosen as its tell starts, so the tell can show them): 2 lines (one more
     * each stage) across the room, each {alongX 1/0, at, from, to, gap}; one always falls between it and its target, so
     * the room splits where it matters.
     */
    private static List<int[]> plan(DepartmentHead h, LivingEntity target) {
        int[] a = h.arena();
        List<int[]> out = new ArrayList<>();
        if (a == null) return out;
        int lines = 2 + h.stage();
        for (int i = 0; i < lines; i++) {
            boolean alongX = h.getRandom().nextBoolean();
            int lo = alongX ? a[2] + 2 : a[0] + 2, hi = alongX ? a[5] - 2 : a[3] - 2;
            if (hi <= lo) continue;
            int at;
            if (i == 0 && target != null) {
                double mid = alongX ? (h.getZ() + target.getZ()) / 2 : (h.getX() + target.getX()) / 2;
                at = Math.max(lo, Math.min(hi, (int) Math.floor(mid)));
            } else {
                at = lo + h.getRandom().nextInt(hi - lo + 1);
            }
            int from = alongX ? a[0] : a[2], to = alongX ? a[3] : a[5];
            int gap = from + 2 + h.getRandom().nextInt(Math.max(1, to - from - 4));
            out.add(new int[] {alongX ? 1 : 0, at, from, to, gap});
        }
        return out;
    }

    /** The press: two walls either side of its target, {@link #PRESS_OFF} out, {@link #PRESS_HALF} each way along. */
    private static int[] pressPlan(DepartmentHead h, LivingEntity t) {
        int[] a = h.arena();
        if (a == null) return null;
        boolean alongX = h.getRandom().nextBoolean();
        int across = (int) Math.floor(alongX ? t.getZ() : t.getX()), along = (int) Math.floor(alongX ? t.getX() : t.getZ());
        int lo = alongX ? a[2] : a[0], hi = alongX ? a[5] : a[3];
        int wa = Math.max(lo, across - PRESS_OFF), wb = Math.min(hi, across + PRESS_OFF);
        if (wb - wa < 4) return null;
        int from = Math.max(alongX ? a[0] : a[2], along - PRESS_HALF), to = Math.min(alongX ? a[3] : a[5], along + PRESS_HALF);
        return new int[] {alongX ? 1 : 0, wa, wb, from, to};
    }

    /**
     * Walls slide up out of the floor along the lines its tell showed, cutting the room into corridors for a while,
     * each with a gap (one wide from its third stage); never through anyone standing in the way. From its third stage
     * a press comes up with them and closes in.
     */
    private static void rearrange(DepartmentHead h, ServerLevel sl, LivingEntity target) {
        int[] a = h.arena();
        State st = state(h);
        List<int[]> lines = st.lines;
        st.lines = null;
        if (a == null) return;
        if (lines == null) lines = plan(h, target);
        long due = sl.getGameTime() + WALL_TICKS;
        int gapW = gap(h);
        for (int[] l : lines) {
            boolean alongX = l[0] == 1;
            BlockState wall = paper(alongX);
            for (int u = l[2]; u <= l[3]; u++) {
                if (u >= l[4] && u < l[4] + gapW) continue;
                column(h, sl, st, alongX, l[1], u, wall, due, false);
            }
        }
        int[] p = st.pressPlan;
        st.pressPlan = null;
        if (p != null) {
            boolean alongX = p[0] == 1;
            BlockState wall = paper(alongX);
            for (int u = p[3]; u <= p[4]; u++) {
                column(h, sl, st, alongX, p[1], u, wall, due, false);
                column(h, sl, st, alongX, p[2], u, wall, due, false);
            }
            st.press = p.clone();
            st.pressStep = PRESS_STEP;
            st.pressDue = due;
        }
        Tells.cue(h, "lobby.rearrange_land");
    }

    private static BlockState paper(boolean alongX) {
        return com.jams.relicforge.registry.ModBlocks.BACKROOMS_WALLPAPER.get().defaultBlockState()
                .setValue(WallpaperBlock.AXIS, alongX ? Direction.Axis.X : Direction.Axis.Z);
    }

    /**
     * One column of wall up at line {@code at}, place {@code u}, until {@code due}. With someone standing there it
     * waits (false), or, when {@code crush}, they're struck and thrown inward first. True if the column stands.
     */
    private static boolean column(DepartmentHead h, ServerLevel sl, State st, boolean alongX, int at, int u, BlockState wall, long due, boolean crush) {
        int[] a = h.arena();
        int y0 = a[1] + 1, y1 = Math.min(a[4] - 1, a[1] + WALL_HEIGHT);
        int x = alongX ? u : at, z = alongX ? at : u;
        AABB box = new AABB(x, y0, z, x + 1, y1 + 1, z + 1);
        List<LivingEntity> there = sl.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && !(e instanceof Player p && p.isSpectator()));
        if (!there.isEmpty()) {
            if (!crush) return false;
            float hit = (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * PRESS_SCALE);
            int[] p = st.press;
            double mid = p == null ? at : (p[1] + p[2]) / 2.0 + 0.5;
            for (LivingEntity e : there) {
                if (h.spares(e) || e instanceof Player pl && pl.isCreative()) continue;
                double side = Math.signum(mid - (at + 0.5));
                if (e.hurt(sl.damageSources().mobAttack(h), hit)) Tells.cue(sl, e.position(), "lobby.press_hit");
                e.setDeltaMovement(alongX ? e.getDeltaMovement().x : side * 0.7, 0.2, alongX ? side * 0.7 : e.getDeltaMovement().z);
                e.hurtMarked = true;
            }
            return false;
        }
        LentBlocks lent = LentBlocks.get(sl);
        PlacedBlocks placed = PlacedBlocks.get(sl);
        boolean up = false;
        for (int y = y0; y <= y1; y++) {
            BlockPos q = new BlockPos(x, y, z);
            if (!sl.getBlockState(q).isAir() || placed.placed(q)) break;
            lent.lendQuietly(sl, q, wall, due + h.getRandom().nextInt(10));
            st.lent.add(q);
            up = true;
        }
        if (up && (u & 1) == 0) sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, wall), x + 0.5, y0 + 0.1, z + 0.5, 6, 0.6, 0, 0.6, 0);
        return up;
    }

    /** Takes one column of a wall it lent back down. */
    private static void lower(DepartmentHead h, ServerLevel sl, State st, boolean alongX, int at, int u) {
        int[] a = h.arena();
        LentBlocks lent = LentBlocks.get(sl);
        int x = alongX ? u : at, z = alongX ? at : u;
        for (int y = a[1] + 1; y <= Math.min(a[4] - 1, a[1] + WALL_HEIGHT); y++) {
            BlockPos q = new BlockPos(x, y, z);
            if (st.lent.remove(q)) lent.giveBackNow(sl, q);
        }
    }

    /** The press steps in a block a side every {@link #PRESS_STEP} ticks till there's one block between its walls. */
    private static void press(DepartmentHead h, ServerLevel sl, State st) {
        int[] p = st.press;
        if (sl.getGameTime() >= st.pressDue) {
            st.press = null;
            return;
        }
        if (st.pressStep < 0 || --st.pressStep > 0) return;
        boolean alongX = p[0] == 1;
        if (p[2] - p[1] <= 2) {
            st.pressStep = -1;   // closed: one wide, it stands till the walls go
            return;
        }
        BlockState wall = paper(alongX);
        // Each wall a block in; a column that held somebody back stays where it was (they're struck and thrown in).
        for (int w = 1; w <= 2 && p[2] - p[1] > 2; w++) {
            int from = p[w], to = w == 1 ? from + 1 : from - 1;
            boolean moved = false;
            for (int u = p[3]; u <= p[4]; u++) {
                if (!column(h, sl, st, alongX, to, u, wall, st.pressDue, true)) continue;
                lower(h, sl, st, alongX, from, u);
                moved = true;
            }
            if (moved) p[w] = to;
        }
        st.pressStep = PRESS_STEP;
        Tells.cue(sl, h.position(), "lobby.press_step");
    }

    // --- the ceiling coming down ------------------------------------------------------------------------------------

    /**
     * From its second stage the ceiling comes down round the fight (every {@link #FALL_EVERY} ticks, faster each stage):
     * a tile, and from its third stage a troffer now and then, so the room goes darker. Each shows where it'll land.
     */
    private static void ceiling(DepartmentHead h, ServerLevel sl, State st, boolean fight) {
        long now = sl.getGameTime();
        for (int i = st.falls.size() - 1; i >= 0; i--) {
            int[] f = st.falls.get(i);
            if (--f[4] > 0) continue;
            st.falls.remove(i);
            fall(h, sl, st, f);
        }
        if (!fight || h.stage() < FALL_STAGE || now < st.nextFall) return;
        st.nextFall = now + Math.max(FALL_LEAST, FALL_EVERY - FALL_FASTER * h.stage());
        List<Player> in = inRoom(h, sl);
        if (in.isEmpty()) return;
        Player p = in.get(h.getRandom().nextInt(in.size()));
        int[] a = h.arena();
        boolean troffer = h.stage() >= PRESS_STAGE && h.getRandom().nextInt(3) == 0;
        for (int tries = 0; tries < 6; tries++) {
            int x = p.getBlockX() + h.getRandom().nextInt(5) - 2, z = p.getBlockZ() + h.getRandom().nextInt(5) - 2;
            if (x < a[0] || x > a[3] || z < a[2] || z > a[5]) continue;
            BlockPos top = ceilingAt(sl, a, x, z, troffer);
            if (top == null || LentBlocks.get(sl).lent(top)) continue;
            int floor = floorUnder(sl, a, top);
            if (floor < 0) continue;
            st.falls.add(new int[] {top.getX(), top.getY(), top.getZ(), floor, FALL_TELL});
            Tells.drop(h, 30 + (int) (now % 8), Vec3.atCenterOf(top), new Vec3(x + 0.5, floor, z + 0.5), FALL_RADIUS, troffer ? LIGHT : PAPER, FALL_TELL);
            Tells.cue(sl, Vec3.atCenterOf(top), "lobby.ceiling");
            return;
        }
    }

    /** The ceiling tile (or with {@code troffer} a lit panel, else a tile) over {@code x, z}, or null. */
    private static BlockPos ceilingAt(ServerLevel sl, int[] a, int x, int z, boolean troffer) {
        BlockPos tile = null;
        for (int y = a[4] + 1; y >= a[1] + 3; y--) {
            BlockPos q = new BlockPos(x, y, z);
            BlockState s = sl.getBlockState(q);
            if (s.getBlock() instanceof FluorescentPanelBlock && s.getValue(FluorescentPanelBlock.LIT) && troffer) return q;
            if (s.getBlock() instanceof CeilingTileBlock && s.getValue(CeilingTileBlock.TILE) != CeilingTileBlock.Kind.MISSING) {
                tile = q;
                break;
            }
            if (!s.isAir() && !(s.getBlock() instanceof FluorescentPanelBlock)) break;
        }
        if (tile == null && troffer) return ceilingAt(sl, a, x, z, false);
        return tile;
    }

    /** The y a body stands at under {@code top}, or -1. */
    private static int floorUnder(ServerLevel sl, int[] a, BlockPos top) {
        for (int y = top.getY() - 1; y >= a[1]; y--) {
            BlockPos q = new BlockPos(top.getX(), y, top.getZ());
            if (!sl.getBlockState(q).getCollisionShape(sl, q).isEmpty()) return y + 1;
        }
        return -1;
    }

    /** It comes down: what's under it is struck, the carpet there soaks, and the hole above drips for the fight. */
    private static void fall(DepartmentHead h, ServerLevel sl, State st, int[] f) {
        BlockPos top = new BlockPos(f[0], f[1], f[2]);
        BlockState was = sl.getBlockState(top);
        LentBlocks lent = LentBlocks.get(sl);
        long now = sl.getGameTime();
        BlockState hole;
        if (was.getBlock() instanceof CeilingTileBlock) hole = was.setValue(CeilingTileBlock.TILE, CeilingTileBlock.Kind.MISSING);
        else if (was.getBlock() instanceof FluorescentPanelBlock) hole = was.setValue(FluorescentPanelBlock.LIT, false).setValue(FluorescentPanelBlock.FLICKERS, false);
        else return;
        if (!lent.lent(top)) {
            lent.lendQuietly(sl, top, hole, now + HOLE_TICKS);
            st.lent.add(top);
            st.holes.add(top);
        }
        Vec3 at = new Vec3(f[0] + 0.5, f[3], f[2] + 0.5);
        sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, was), at.x, at.y + 0.2, at.z, 30, 0.6, 0.2, 0.6, 0.15);
        // the water the tile held, splashed out round it
        scene(sl, SceneVerb.RING, SceneLook.DAMP_CARPET, at.add(0, 0.1, 0), (float) FALL_RADIUS * 0.7f, 4);
        float hit = (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * FALL_SCALE);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(FALL_RADIUS + 0.5, 2.5, FALL_RADIUS + 0.5))) {
            if (h.spares(e) || e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            if (e.position().subtract(at).horizontalDistanceSqr() > FALL_RADIUS * FALL_RADIUS) continue;
            if (e.hurt(sl.damageSources().fallingBlock(h), hit)) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 1), h);
        }
        // The carpet soaks under it.
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos c = new BlockPos(f[0] + dx, f[3] - 1, f[2] + dz);
                BlockState s = sl.getBlockState(c);
                if (!(s.getBlock() instanceof BackroomsCarpetBlock) || s.getValue(BackroomsCarpetBlock.DAMP) == 2 || lent.lent(c)) continue;
                lent.lendQuietly(sl, c, s.setValue(BackroomsCarpetBlock.DAMP, 2), now + HOLE_TICKS / 2);
                st.lent.add(c);
            }
        Tells.impact(h, at, FALL_RADIUS, PAPER, 0.25);
        Tells.cue(sl, at, "lobby.ceiling_land");
    }

    /** Water runs out of the holes the ceiling left. */
    private static void drips(DepartmentHead h, ServerLevel sl, State st) {
        if (st.holes.isEmpty()) return;
        for (BlockPos p : st.holes) {
            if (h.getRandom().nextInt(3) != 0) continue;
            // one hole, one drip
            scene(sl, SceneVerb.DRIP, SceneLook.DAMP_CARPET, new Vec3(p.getX() + 0.5, p.getY() - 0.05, p.getZ() + 0.5), 0.3f, 1);
        }
    }

    /** Plan 04: the Lobby's own effects (tube light, and the wet out of its ceiling and carpet), one cue each. */
    private static void scene(ServerLevel sl, SceneVerb verb, SceneLook look, Vec3 a, float radius, int strength) {
        SceneFx.play(sl, verb, look, a, a, radius, strength);
    }

    /** A point up its middle, {@code frac} of its height off its feet. */
    private static Vec3 at(DepartmentHead h, double frac) {
        return new Vec3(h.getX(), h.getY(frac), h.getZ());
    }

    // --- Reply All --------------------------------------------------------------------------------------------------

    /** Copies of the office door in the room's walls, near whoever it's fighting: {x, y, z (the floor inside), dx, dz}. */
    private static void pickDoors(DepartmentHead h, ServerLevel sl, State st) {
        st.doors.clear();
        int[] a = h.arena();
        if (a == null) return;
        int want = Math.min(REPLY_MOST - h.broodAlive(sl), 2 + Math.min(2, h.stage()));
        int y = a[1] + 1;
        for (int tries = 0; tries < 24 && st.doors.size() < want; tries++) {
            int side = h.getRandom().nextInt(4);
            int x, z, dx = 0, dz = 0;
            switch (side) {
                case 0 -> { x = a[0]; z = a[2] + 1 + h.getRandom().nextInt(Math.max(1, a[5] - a[2] - 1)); dx = 1; }
                case 1 -> { x = a[3]; z = a[2] + 1 + h.getRandom().nextInt(Math.max(1, a[5] - a[2] - 1)); dx = -1; }
                case 2 -> { z = a[2]; x = a[0] + 1 + h.getRandom().nextInt(Math.max(1, a[3] - a[0] - 1)); dz = 1; }
                default -> { z = a[5]; x = a[0] + 1 + h.getRandom().nextInt(Math.max(1, a[3] - a[0] - 1)); dz = -1; }
            }
            BlockPos in = new BlockPos(x, y, z), behind = in.offset(-dx, 0, -dz);
            if (!sl.getBlockState(in).isAir() || !sl.getBlockState(in.above()).isAir()) continue;
            if (sl.getBlockState(behind).isAir() || sl.getBlockState(in.below()).isAir()) continue;
            boolean near = false;
            for (int[] d : st.doors) near |= Math.abs(d[0] - x) + Math.abs(d[2] - z) < 4;
            if (!near) st.doors.add(new int[] {x, y, z, dx, dz});
        }
    }

    /** The doors open and a lesser one steps out of each, sent on to the fight. */
    private static void replyAll(DepartmentHead h, ServerLevel sl) {
        State st = state(h);
        for (int[] d : st.doors) {
            if (h.broodAlive(sl) >= REPLY_MOST) break;
            Vec3 at = new Vec3(d[0] + 0.5, d[1], d[2] + 0.5);
            var f = h.brood(sl, at);
            if (f != null && h.getTarget() != null) f.setTarget(h.getTarget());
            // dust shaken out of the door as it opens
            scene(sl, SceneVerb.PUFF, SceneLook.TUBE_LIGHT, new Vec3(at.x - d[3] * 0.4, at.y + 1, at.z - d[4] * 0.4), 0.6f, 3);
            Tells.cue(sl, at, "lobby.reply_all_land");
        }
        st.doors.clear();
    }

    // --- the rest ---------------------------------------------------------------------------------------------------

    /** The carpet soaks through round it: it slows anything walking it, and its own steps go quiet. */
    private static void damp(DepartmentHead h, ServerLevel sl) {
        LentBlocks lent = LentBlocks.get(sl);
        long due = sl.getGameTime() + DAMP_TICKS;
        int r = DAMP_RADIUS + h.stage();
        BlockPos c = h.blockPosition();
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++) {
                if (dx * dx + dz * dz > r * r) continue;
                for (int dy = -2; dy <= 0; dy++) {
                    BlockPos p = c.offset(dx, dy, dz);
                    BlockState s = sl.getBlockState(p);
                    if (!(s.getBlock() instanceof BackroomsCarpetBlock) || s.getValue(BackroomsCarpetBlock.DAMP) == 2 || lent.lent(p)) continue;
                    lent.lendQuietly(sl, p, s.setValue(BackroomsCarpetBlock.DAMP, 2), due + h.getRandom().nextInt(20));
                    break;
                }
            }
        // the soak spreading out to its edge
        scene(sl, SceneVerb.RING, SceneLook.DAMP_CARPET, h.position(), r, 0);
        Tells.impact(h, h.position(), r, WATER, 0);
        Tells.cue(h, "lobby.damp_land");
    }

    /** A pulse of the hum: it stings, and leaves you sick and weak, out to ten blocks. */
    private static void hum(DepartmentHead h, ServerLevel sl) {
        double r = HUM_RADIUS * h.rangeScale() * 0.75;
        float sting = (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * HUM_SCALE);
        for (Player p : sl.getEntitiesOfClass(Player.class, h.getBoundingBox().inflate(r))) {
            if (p.isCreative() || p.isSpectator() || p.distanceTo(h) > r || h.spares(p)) continue;
            p.hurt(sl.damageSources().indirectMagic(h, h), sting);
            p.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 120, 0), h);
            p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 120, 0), h);
        }
        // the hum's light filling its reach
        scene(sl, SceneVerb.RISE, SceneLook.TUBE_LIGHT, h.position().add(0, 0.3, 0), (float) r * 0.6f, 10);
        Tells.impact(h, h.position(), r, LIGHT, 0.3);
        Tells.cue(h, "lobby.hum_land");
    }

    /** It steps through a wall and comes out behind its target, out of the way of its eyes. */
    private static void noclip(DepartmentHead h, ServerLevel sl, LivingEntity target) {
        Vec3 look = target.getLookAngle().multiply(1, 0, 1);
        if (look.lengthSqr() < 1e-4) look = new Vec3(0, 0, 1);
        look = look.normalize();
        Vec3 from = h.position();
        for (double back : new double[] {2.5, 3.5, 1.8, 4.5}) {
            Vec3 at = target.position().subtract(look.scale(back + h.getBbWidth() * 0.5));
            AABB box = h.getBoundingBox().move(at.subtract(from));
            if (!sl.noCollision(h, box)) continue;
            // it folds out of where it stood...
            scene(sl, SceneVerb.SWIRL, SceneLook.TUBE_LIGHT, from.add(0, h.getBbHeight() * 0.5, 0), h.getBbWidth() * 0.6f, 8);
            h.teleportTo(at.x, at.y, at.z);
            h.setYRot((float) Math.toDegrees(Math.atan2(-look.x, look.z)));
            h.yBodyRot = h.getYRot();
            // ...and out of the wall behind them in a burst of tube light
            scene(sl, SceneVerb.BURST, SceneLook.TUBE_LIGHT, at.add(0, h.getBbHeight() * 0.5, 0), h.getBbWidth() * 0.8f, 6);
            Tells.impact(h, at, 2.5, VOID, 0.2);
            Tells.cue(sl, at, "lobby.noclip_land");
            return;
        }
    }

    /** The players in its room. */
    private static List<Player> inRoom(DepartmentHead h, ServerLevel sl) {
        int[] a = h.arena();
        AABB box = a == null ? h.getBoundingBox().inflate(16) : new AABB(a[0], a[1], a[2], a[3] + 1, a[4] + 1, a[5] + 1);
        List<Player> out = new ArrayList<>();
        for (Player p : sl.getEntitiesOfClass(Player.class, box)) if (!p.isCreative() && !p.isSpectator() && p.isAlive()) out.add(p);
        return out;
    }
}
