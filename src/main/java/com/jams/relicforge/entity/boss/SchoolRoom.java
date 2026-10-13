package com.jams.relicforge.entity.boss;

import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.backrooms.BackroomsVariantBlock;
import com.jams.relicforge.backrooms.OfficeDeskBlock;
import com.jams.relicforge.backrooms.OfficeFurnitureBlock;
import com.jams.relicforge.core.backrooms.LevelPlan;
import com.jams.relicforge.core.backrooms.SchoolLevel;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.backrooms.boss.BossSheet.SchoolMoves;
import com.jams.relicforge.effect.LentBlocks;
import com.jams.relicforge.entity.DepartmentHead;
import com.jams.relicforge.realm.PlacedBlocks;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.registry.ModEffects;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * The Principal's room moves in the School's gym (rf291, design 3.7): The Bell (its signature: the PA crackles, the bell
 * goes, walls slide up across the court like the classrooms changing round it, and it comes back in by another door),
 * Detention (held in a locker in its body until it's hurt enough to let go), Dodgeball (balls that bounce off the gym's
 * walls, quicker each time), Roll Call (everyone Marked, and it hunts whoever has hurt it most) and Pop Quiz (shapes
 * light up on the court; stand in the one on its chalkboard). Its stages take the gym's lockers, its bleachers, then its
 * scoreboard.
 *
 * <p>The doors are the ways onto the court (core.backrooms.SchoolLevel#lairDoors), found once per boss; called up anywhere
 * else it makes do with four spots round its room's edge. Who it holds in Detention and who it's hunting after Roll Call
 * are kept in its saved {@link DepartmentHead#roomData()}, each with an end time, so neither outlasts a reload; balls in
 * flight and a quiz in progress are dropped (the room has nothing of theirs on loan).
 */
public final class SchoolRoom implements RoomMoves {
    private static final DustParticleOptions CHALK = new DustParticleOptions(new Vector3f(0.95f, 0.95f, 0.9f), 1.2f);
    private static final DustParticleOptions RUBBER = new DustParticleOptions(new Vector3f(0.78f, 0.12f, 0.1f), 2.4f);
    private static final DustParticleOptions MARKING = new DustParticleOptions(new Vector3f(1.0f, 0.82f, 0.2f), 1.3f);
    private static final DustParticleOptions LOCKER = new DustParticleOptions(new Vector3f(0.35f, 0.45f, 0.6f), 1.2f);
    /** Its tells' colours (polish 11): chalk, the ball's rubber, the court's markings, a locker's steel, a wrong answer. */
    private static final int WHITE = 0xF2F2E6, RUBBER_RED = 0xC71F1A, GOLD = 0xFFD133, STEEL = 0x59739A, WRONG = 0x8C1A1A;
    /** Slots: the Bell's walls (one per stretch, from here up), where it comes in, the quiz's shapes, the balls in flight. */
    private static final int WALL_SLOT = 10, DOOR_IN = 40, ARRIVAL = 41, QUIZ_SLOT = 42, BALL_SLOT = 50, BALL_SLOTS = 30;

    /** The Bell: its tell (the PA, then the bell); walls this tall stand this long; the blow where it comes back in. */
    static final int BELL_TELL = 50, WALL_HEIGHT = 3, WALL_TICKS = 160;
    static final double BELL_RADIUS = 2.5, BELL_SCALE = 0.8;
    /** Detention: its reach past its own width; held at most this long, squeezed every second; let go past this far. */
    static final double DETAIN_REACH = 3.0, DETAIN_LEASH = 8, SQUEEZE_SCALE = 0.3;
    static final int DETAIN_MOST = 100;
    /** Dodgeball: balls (and one more each stage), how long one lasts, walls it bounces off, speed and the gain per wall. */
    static final int BALLS = 2, BALL_LIFE = 160, BALL_BOUNCES = 6;
    static final double BALL_SPEED = 0.55, BALL_GAIN = 1.15, BALL_TOP = 1.2, BALL_GRAVITY = 0.04, BALL_SCALE = 0.45, BALL_REACH = 0.9;
    /** Roll Call: Marked and hunted this long. */
    static final int ROLL_CALL_TICKS = 200;
    /** Pop Quiz: its tell (time to get there), the shapes' size and how far round its target they're drawn, the hit. */
    static final int QUIZ_TELL = 70;
    static final double QUIZ_SIZE = 2.2, QUIZ_RING = 5, QUIZ_REACH = 12, QUIZ_SCALE = 1.0;
    static final String[] SHAPES = {"circle", "square", "triangle"};

    /** A court door: the court's column in front of the way in (feet height), and the way into the gym. */
    record Door(int x, int y, int z, int dx, int dz) {
        Vec3 centre() {
            return new Vec3(x + 0.5, y, z + 0.5);
        }
    }

    /** One of the Bell's walls: a line across the court ({@code alongX}: it runs along x, at z = {@code at}), a gap in it. */
    record Line(boolean alongX, int at, int from, int to, int gap) {}

    /** A ball in flight. */
    private static final class Ball {
        Vec3 pos, vel;
        int age, bounces, slot;
        final Map<Integer, Integer> struck = new HashMap<>();
    }

    /** A shape on the court: its kind (one of {@link #SHAPES}) and its middle (feet height). */
    record Shape(String kind, Vec3 at) {}

    private static final class State {
        int tell;
        List<Door> doors;
        Door out, in;
        List<Line> lines = List.of();
        final List<Ball> balls = new ArrayList<>();
        List<Shape> quiz = List.of();
        String answer;
        int nextBall;
    }

    private final Map<DepartmentHead, State> states = new WeakHashMap<>();

    private State state(DepartmentHead h) {
        return states.computeIfAbsent(h, k -> new State());
    }

    // --- the room ---------------------------------------------------------------------------------

    @Override
    public boolean madeOf(String part, BlockState s) {
        Block b = s.getBlock();
        return switch (BossSheet.id(part)) {
            case "locker_stack", "locker_bank" -> b == ModBlocks.LOCKER.get();
            case "bleacher_spine" -> b == ModBlocks.SCHOOL_STAIRS.get();
            case "scoreboard", "chalkboard_back" -> b == ModBlocks.CHALKBOARD.get();
            case "chair_stack" -> b instanceof OfficeFurnitureBlock || b instanceof OfficeDeskBlock;
            default -> false;
        };
    }

    /** A board comes off a wall and leaves the wall's cream paint (never a hole); anything else leaves the floor bare. */
    @Override
    public BlockState stripped(ServerLevel sl, BlockPos pos, BlockState was) {
        if (was.getBlock() == ModBlocks.CHALKBOARD.get()) return ModBlocks.SCHOOL_WALL.get().defaultBlockState();
        return RoomMoves.super.stripped(sl, pos, was);
    }

    @Override
    public void onStage(DepartmentHead h, ServerLevel sl, int stage) {
        State st = states.get(h);
        if (st == null) return;
        if (!st.quiz.isEmpty()) {
            // The quiz is called off: its shapes go.
            for (int i = 0; i < st.quiz.size(); i++) Tells.clear(h, QUIZ_SLOT + i);
            Tells.clear(h, Tells.MAIN);
        }
        st.quiz = List.of();
    }

    @Override
    public boolean ready(DepartmentHead h, String move, LivingEntity target) {
        if (!(h.level() instanceof ServerLevel sl)) return false;
        double d = h.distanceTo(target);
        return switch (move) {
            case SchoolMoves.THE_BELL -> d <= 32 && doors(h, sl).size() >= 2;
            case SchoolMoves.DETENTION -> d <= DETAIN_REACH + h.getBbWidth() * 0.5 && detained(h, sl) == null && h.hasLineOfSight(target);
            case SchoolMoves.DODGEBALL -> d <= 24 && h.hasLineOfSight(target);
            case SchoolMoves.ROLL_CALL -> d <= 32 && !h.roomData().contains("Hunt");
            case SchoolMoves.POP_QUIZ -> d <= 20 && target.onGround();
            default -> d <= 24;
        };
    }

    @Override
    public int tellTicks(String move) {
        return switch (move) {
            case SchoolMoves.THE_BELL -> BELL_TELL;
            case SchoolMoves.POP_QUIZ -> QUIZ_TELL;
            case SchoolMoves.ROLL_CALL -> 40;
            case SchoolMoves.DODGEBALL -> 30;
            default -> 24;
        };
    }

    // --- tells ------------------------------------------------------------------------------------

    @Override
    public void startTell(DepartmentHead h, ServerLevel sl, String move) {
        State st = state(h);
        st.tell = 0;
        LivingEntity target = h.getTarget();
        switch (move) {
            case SchoolMoves.THE_BELL -> {
                // Out by the door nearest it, back in by the one nearest its quarry; the walls it'll raise are drawn now.
                List<Door> doors = doors(h, sl);
                st.out = nearest(doors, h.position(), null);
                st.in = target == null ? null : nearest(doors, target.position(), st.out);
                st.lines = lines(h);
                // Each stretch of wall that will rise (either side of its gap), the door it comes back by, and the blow there.
                int slot = WALL_SLOT;
                double y = h.arena() == null ? h.getY() : h.arena()[1] + 1;
                for (Line l : st.lines) {
                    wallGhost(h, slot++, l, l.from(), l.gap() - 1, y);
                    wallGhost(h, slot++, l, l.gap() + 2, l.to(), y);
                }
                if (st.in != null) {
                    Tells.door(h, DOOR_IN, st.in.centre(), st.in.dx(), st.in.dz(), WHITE, BELL_TELL);
                    Vec3 at = spot(sl, st.in, h);
                    if (at != null) Tells.ring(h, ARRIVAL, at, BELL_RADIUS + h.getBbWidth() * 0.5, GOLD, BELL_TELL);
                }
                crackle(h, sl);
            }
            case SchoolMoves.DETENTION -> {
                // The locker in its chest opens toward its quarry, and turns with them.
                if (target != null) Tells.coneAt(h, Tells.MAIN, target, DETAIN_REACH + h.getBbWidth() * 0.5, 30, STEEL, tellTicks(move));
                Tells.cue(h, "school.detention");
            }
            case SchoolMoves.DODGEBALL -> {
                // The fan the balls will go out in, turning with its quarry.
                if (target != null) {
                    double half = (BALLS + h.stage() - 1) / 2.0 * 22 + 10;
                    Tells.coneAt(h, Tells.MAIN, target, 24, half, RUBBER_RED, tellTicks(move));
                }
                Tells.cue(h, "school.dodgeball");
            }
            case SchoolMoves.ROLL_CALL -> {
                Tells.aura(h, Tells.MAIN, h.getBbWidth() * 1.2, GOLD, tellTicks(move));
                if (target != null) Tells.mark(h, target, Tells.CHALK, WHITE, tellTicks(move));
                crackle(h, sl);
            }
            case SchoolMoves.POP_QUIZ -> {
                setQuiz(h, sl, st, target);
                if (st.answer != null) {
                    // Every shape chalked on the court, and the answer on its board overhead.
                    for (int i = 0; i < st.quiz.size(); i++) {
                        Shape s = st.quiz.get(i);
                        Tells.shape(h, QUIZ_SLOT + i, s.at(), kind(s.kind()), QUIZ_SIZE, false, false, GOLD, QUIZ_TELL);
                    }
                    Tells.shape(h, Tells.MAIN, h.position(), kind(st.answer), 0.8, true, false, WHITE, QUIZ_TELL);
                    Tells.cue(h, "school.pop_quiz");
                    announce(h, sl, Component.translatable("message.relicforge.backrooms.boss.principal.pop_quiz",
                            Component.translatable("message.relicforge.backrooms.boss.principal.shape." + st.answer)).withStyle(ChatFormatting.YELLOW));
                }
            }
            default -> {}
        }
    }

    @Override
    public void tell(DepartmentHead h, ServerLevel sl, String move) {
        State st = state(h);
        st.tell++;
        LivingEntity target = h.getTarget();
        if (target != null) h.getLookControl().setLookAt(target, 30, 30);
        switch (move) {
            case SchoolMoves.THE_BELL -> {
                // The PA: a crackle and the two-note chime; chalk lines on the court where the walls will come up; the door
                // it'll come back by lights up for the last second.
                // (The walls' ghosts and the door are the client's, sent at the start.)
                if (h.tickCount % 5 == 0) sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, h.getX(), h.getY() + h.getBbHeight(), h.getZ(), 4, 0.3, 0.2, 0.3, 0.05);
                if (st.tell == 6) chime(h, sl, 1.0f);
                if (st.tell == 14) chime(h, sl, 0.8f);
                if (st.in != null && st.tell > BELL_TELL - 20 && h.tickCount % 5 == 0) doorway(sl, st.in, 8);
            }
            case SchoolMoves.DETENTION -> {
                // A locker in its chest swings open toward its quarry.
                if (target != null && h.tickCount % 4 == 0) {
                    Vec3 at = h.position().add(flat(target.position().subtract(h.position())).scale(h.getBbWidth() * 0.6)).add(0, h.getBbHeight() * 0.5, 0);
                    sl.sendParticles(LOCKER, at.x, at.y, at.z, 6, 0.3, 0.5, 0.3, 0);
                }
                if (st.tell % 8 == 4) Tells.cue(h, "school.locker_rattle");
            }
            case SchoolMoves.DODGEBALL -> {
                // A ball thunking against the floor at its feet, three times.
                if (st.tell % 10 == 1) {
                    if (st.tell > 1) Tells.cue(h, "school.thunk");
                    Vec3 side = flat(h.getLookAngle());
                    sl.sendParticles(RUBBER, h.getX() + side.z * h.getBbWidth() * 0.6, h.getY() + 0.3, h.getZ() - side.x * h.getBbWidth() * 0.6, 8, 0.15, 0.15, 0.15, 0);
                }
            }
            case SchoolMoves.ROLL_CALL -> {
                if (h.tickCount % 5 == 0) sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, h.getX(), h.getY() + h.getBbHeight(), h.getZ(), 4, 0.3, 0.2, 0.3, 0.05);
                if (st.tell % 8 == 0) Tells.cue(sl, h.position(), "school.drum", 0.75f, 1f + st.tell * 0.02f);
            }
            case SchoolMoves.POP_QUIZ -> {
                // The shapes and the answer over its head are the client's (sent at the start); the clock ticks.
                if (st.answer != null && st.tell % 20 == 0) Tells.cue(h, "school.tick");
            }
            default -> {}
        }
    }

    // --- landing ----------------------------------------------------------------------------------

    @Override
    public void land(DepartmentHead h, ServerLevel sl, String move, LivingEntity target) {
        State st = state(h);
        switch (move) {
            case SchoolMoves.THE_BELL -> bell(h, sl, st);
            case SchoolMoves.DETENTION -> detain(h, sl, target);
            case SchoolMoves.DODGEBALL -> dodgeball(h, sl, st, target);
            case SchoolMoves.ROLL_CALL -> rollCall(h, sl);
            case SchoolMoves.POP_QUIZ -> popQuiz(h, sl, st);
            default -> {}
        }
    }

    /**
     * The bell goes: walls slide up across the court along the lines chalked in the tell (all one way, so each strip
     * between them opens onto the next through its gap; never through anyone), it steps out by one door and comes back by
     * the other, and whatever stands where it comes in is knocked flying.
     */
    private void bell(DepartmentHead h, ServerLevel sl, State st) {
        Door out = st.out, in = st.in;
        List<Line> lines = st.lines;
        st.out = null;
        st.in = null;
        st.lines = List.of();
        Tells.cue(h, "school.bell");
        Vec3 at = in == null ? null : spot(sl, in, h);
        raiseWalls(h, sl, lines, at);
        if (at == null) return;
        if (out != null) doorway(sl, out, 12);
        h.getNavigation().stop();
        h.teleportTo(at.x, at.y, at.z);
        doorway(sl, in, 16);
        double r = BELL_RADIUS + h.getBbWidth() * 0.5;
        Tells.impact(h, at, r, GOLD, 0.6);
        Tells.cue(sl, at, "school.bell_land");
        float damage = (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * BELL_SCALE);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r, 3, r))) {
            if (h.spares(e) || e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            if (flat2(e.position().subtract(at)) > r) continue;
            if (e.hurt(sl.damageSources().mobAttack(h), damage)) {
                Vec3 push = flat(e.position().subtract(at));
                e.setDeltaMovement(push.x * 0.8, 0.35, push.z * 0.8);
                e.hurtMarked = true;
            }
        }
    }

    /** The Bell's lines: 2 (one more each stage) running the same way across the court, a few blocks apart, each with a gap. */
    private static List<Line> lines(DepartmentHead h) {
        int[] a = h.arena();
        List<Line> out = new ArrayList<>();
        if (a == null) return out;
        boolean alongX = h.getRandom().nextBoolean();
        int lo = (alongX ? a[2] : a[0]) + 3, hi = (alongX ? a[5] : a[3]) - 3;
        int from = (alongX ? a[0] : a[2]) + 1, to = (alongX ? a[3] : a[5]) - 1;
        if (hi < lo || to - from < 8) return out;
        int want = 2 + h.stage();
        List<Integer> used = new ArrayList<>();
        for (int tries = 0; tries < 24 && out.size() < want; tries++) {
            int at = lo + h.getRandom().nextInt(hi - lo + 1);
            boolean clash = false;
            for (int u : used) clash |= Math.abs(u - at) < 3;
            if (clash) continue;
            used.add(at);
            out.add(new Line(alongX, at, from, to, from + 3 + h.getRandom().nextInt(Math.max(1, to - from - 7))));
        }
        return out;
    }

    /** The walls come up (lent: into open air only, never on anyone, never round the spot it's coming back to). */
    private static void raiseWalls(DepartmentHead h, ServerLevel sl, List<Line> lines, Vec3 keepClear) {
        int[] a = h.arena();
        if (a == null || lines.isEmpty()) return;
        LentBlocks lent = LentBlocks.get(sl);
        PlacedBlocks placed = PlacedBlocks.get(sl);
        BlockState wall = ModBlocks.SCHOOL_WALL.get().defaultBlockState().setValue(BackroomsVariantBlock.VARIANT, 1);
        long due = sl.getGameTime() + WALL_TICKS;
        int y0 = a[1] + 1, y1 = Math.min(a[4] - 1, a[1] + WALL_HEIGHT);
        for (Line l : lines) {
            for (int u = l.from(); u <= l.to(); u++) {
                if (u == l.gap() || u == l.gap() + 1) continue;
                int x = l.alongX() ? u : l.at(), z = l.alongX() ? l.at() : u;
                if (keepClear != null && Math.abs(x + 0.5 - keepClear.x) < 3 && Math.abs(z + 0.5 - keepClear.z) < 3) continue;
                if (!sl.getEntitiesOfClass(LivingEntity.class, new AABB(x, y0, z, x + 1, y1 + 1, z + 1)).isEmpty()) continue;
                for (int y = y0; y <= y1; y++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (!sl.isLoaded(p) || !sl.getBlockState(p).isAir() || placed.placed(p) || lent.lent(p)) break;
                    lent.lendQuietly(sl, p, wall, due + h.getRandom().nextInt(10));
                }
                if ((u & 1) == 0) sl.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, wall), x + 0.5, y0 + 0.1, z + 0.5, 6, 0.4, 0, 0.4, 0);
            }
        }
        Tells.cue(h, "school.walls");
    }

    /** It takes hold of what's in reach and shuts it in a locker in its chest. */
    private void detain(DepartmentHead h, ServerLevel sl, LivingEntity target) {
        if (h.spares(target) || h.distanceTo(target) > DETAIN_REACH + h.getBbWidth() * 0.5 + 1 || !h.hasLineOfSight(target)) return;
        if (target instanceof Player p && (p.isCreative() || p.isSpectator())) return;
        CompoundTag d = h.roomData();
        d.putUUID("Detained", target.getUUID());
        d.putLong("DetainUntil", sl.getGameTime() + DETAIN_MOST);
        d.putFloat("DetainHurt", 0);
        target.hurt(sl.damageSources().mobAttack(h), (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * SQUEEZE_SCALE));
        Tells.clear(h, Tells.MAIN);
        Tells.impact(h, target.position(), 1.2, STEEL, 0.35);
        Tells.cue(h, "school.detained");
        if (target instanceof Player p) {
            p.displayClientMessage(Component.translatable("message.relicforge.backrooms.boss.principal.detention").withStyle(ChatFormatting.YELLOW), true);
        }
    }

    /** Balls off its hands: one at its quarry, the others fanned either side of it. */
    private void dodgeball(DepartmentHead h, ServerLevel sl, State st, LivingEntity target) {
        Vec3 from = h.position().add(0, h.getBbHeight() * 0.6, 0);
        Vec3 aim = flat(target.position().subtract(h.position()));
        int n = BALLS + h.stage();
        for (int i = 0; i < n; i++) {
            double turn = Math.toRadians((i - (n - 1) / 2.0) * 22);
            Vec3 dir = new Vec3(aim.x * Math.cos(turn) - aim.z * Math.sin(turn), 0, aim.x * Math.sin(turn) + aim.z * Math.cos(turn));
            Ball b = new Ball();
            b.pos = from.add(dir.scale(h.getBbWidth() * 0.5 + 0.6));
            b.vel = dir.scale(BALL_SPEED).add(0, 0.25, 0);
            b.slot = BALL_SLOT + st.nextBall++ % BALL_SLOTS;
            st.balls.add(b);
        }
        Tells.cue(h, "school.dodgeball_throw");
    }

    /** Everyone in the gym is named and Marked, and it hunts whoever has hurt it most. */
    private void rollCall(DepartmentHead h, ServerLevel sl) {
        List<Player> present = inRoom(h, sl);
        if (present.isEmpty()) return;
        Player top = null;
        MutableComponent names = Component.empty();
        for (int i = 0; i < present.size(); i++) {
            Player p = present.get(i);
            if (i > 0) names.append(", ");
            names.append(p.getDisplayName());
            p.addEffect(new MobEffectInstance(ModEffects.MARKED.get(), ROLL_CALL_TICKS, 0), h);
            Tells.mark(h, p, Tells.CHALK, GOLD, ROLL_CALL_TICKS);
            if (top == null || h.damageBy(p.getUUID()) > h.damageBy(top.getUUID())) top = p;
        }
        for (Player p : present) {
            p.displayClientMessage(Component.translatable("message.relicforge.backrooms.boss.principal.roll_call", names, top.getDisplayName())
                    .withStyle(ChatFormatting.YELLOW), true);
        }
        h.roomData().putUUID("Hunt", top.getUUID());
        h.roomData().putLong("HuntUntil", sl.getGameTime() + ROLL_CALL_TICKS);
        h.setTarget(top);
        h.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, ROLL_CALL_TICKS, 0, false, false));
        // The one it's hunting is chalked red.
        Tells.mark(h, top, Tells.CHALK, RUBBER_RED, ROLL_CALL_TICKS);
        Tells.cue(h, "school.roll_call");
        sl.sendParticles(MARKING, top.getX(), top.getY() + top.getBbHeight() + 0.5, top.getZ(), 16, 0.3, 0.2, 0.3, 0);
    }

    /** Pencils down: anything near the shapes that isn't standing in the right one takes the hit. */
    private void popQuiz(DepartmentHead h, ServerLevel sl, State st) {
        List<Shape> quiz = st.quiz;
        String answer = st.answer;
        st.quiz = List.of();
        st.answer = null;
        if (quiz.isEmpty() || answer == null) return;
        Vec3 mid = Vec3.ZERO;
        for (Shape s : quiz) mid = mid.add(s.at().scale(1.0 / quiz.size()));
        float damage = (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * QUIZ_SCALE);
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, new AABB(mid, mid).inflate(QUIZ_REACH, 4, QUIZ_REACH))) {
            if (h.spares(e) || e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            if (flat2(e.position().subtract(mid)) > QUIZ_REACH || Math.abs(e.getY() - mid.y) > 3) continue;
            boolean right = false;
            for (Shape s : quiz) if (s.kind().equals(answer) && inside(s, e.position())) right = true;
            if (right) {
                sl.sendParticles(ParticleTypes.HAPPY_VILLAGER, e.getX(), e.getY() + e.getBbHeight() + 0.3, e.getZ(), 6, 0.3, 0.2, 0.3, 0);
                continue;
            }
            if (e.hurt(sl.damageSources().mobAttack(h), damage)) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1), h);
            sl.sendParticles(ParticleTypes.CRIT, e.getX(), e.getY() + e.getBbHeight() * 0.5, e.getZ(), 10, 0.3, 0.4, 0.3, 0.1);
        }
        // Pencils down: the right shape lit white for a moment, the wrong ones dark red.
        for (int i = 0; i < quiz.size(); i++) {
            Shape s = quiz.get(i);
            boolean right = s.kind().equals(answer);
            Tells.shape(h, QUIZ_SLOT + i, s.at(), kind(s.kind()), QUIZ_SIZE, false, right, right ? WHITE : WRONG, 15);
        }
        Tells.clear(h, Tells.MAIN);
        Tells.cue(h, "school.pencils_down");
    }

    // --- every tick -------------------------------------------------------------------------------

    @Override
    public void tick(DepartmentHead h, ServerLevel sl) {
        State st = states.get(h);
        if (st != null && !st.balls.isEmpty()) balls(h, sl, st);
        holdDetained(h, sl);
        hunt(h, sl);
    }

    /** It took a blow: whoever it holds in Detention is that much nearer getting out. */
    @Override
    public float hurt(DepartmentHead h, DamageSource source, float amount) {
        CompoundTag d = h.roomData();
        if (d.hasUUID("Detained")) d.putFloat("DetainHurt", d.getFloat("DetainHurt") + amount);
        return amount;
    }

    @Override
    public void gone(DepartmentHead h, ServerLevel sl) {
        release(h, sl);
        State st = states.get(h);
        if (st != null) st.balls.clear();
    }

    /** What it holds in Detention, or null. */
    private static LivingEntity detained(DepartmentHead h, ServerLevel sl) {
        CompoundTag d = h.roomData();
        return d.hasUUID("Detained") && sl.getEntity(d.getUUID("Detained")) instanceof LivingEntity e ? e : null;
    }

    /**
     * Held in the locker in its chest: pulled to just in front of it (only where it fits, never into a wall), slowed and in
     * the dark, squeezed every second. It lets go when it's been hurt enough since (the Mutant's grab's share of its
     * health), after 5 s at most, or if it's carried off.
     */
    private static void holdDetained(DepartmentHead h, ServerLevel sl) {
        CompoundTag d = h.roomData();
        if (!d.hasUUID("Detained")) return;
        LivingEntity v = detained(h, sl);
        double breakFree = Math.min(24, Math.max(4, h.getMaxHealth() * 0.12));
        if (v == null || !v.isAlive() || sl.getGameTime() >= d.getLong("DetainUntil") || d.getFloat("DetainHurt") >= breakFree
                || h.distanceTo(v) > DETAIN_LEASH || v instanceof Player p && (p.isCreative() || p.isSpectator())) {
            release(h, sl);
            return;
        }
        Vec3 hold = h.position().add(flat(h.getLookAngle()).scale(0.4 + h.getBbWidth() / 2 + v.getBbWidth() / 2))
                .add(0, Math.max(0, h.getBbHeight() * 0.35 - v.getBbHeight() * 0.3), 0);
        if (sl.noCollision(v, v.getBoundingBox().move(hold.subtract(v.position())))) {
            Vec3 pull = hold.subtract(v.position()).scale(0.4);
            v.setDeltaMovement(pull.x, Math.min(v.getDeltaMovement().y, pull.y + 0.05), pull.z);
            v.hurtMarked = true;
            v.fallDistance = 0;
        }
        v.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 10, 4, false, false), h);
        v.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 30, 0, false, false), h);
        if (h.tickCount % 20 == 0) {
            v.hurt(sl.damageSources().mobAttack(h), (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * SQUEEZE_SCALE));
            Tells.cue(sl, v.position(), "school.squeeze");
        }
        if (h.tickCount % 4 == 0) sl.sendParticles(LOCKER, v.getX(), v.getY(0.5), v.getZ(), 3, v.getBbWidth() * 0.5, v.getBbHeight() * 0.4, v.getBbWidth() * 0.5, 0);
    }

    /** The locker swings open and out it comes, shoved clear. */
    private static void release(DepartmentHead h, ServerLevel sl) {
        CompoundTag d = h.roomData();
        if (!d.hasUUID("Detained")) return;
        LivingEntity v = detained(h, sl);
        d.remove("Detained");
        d.remove("DetainUntil");
        d.remove("DetainHurt");
        if (v == null) return;
        Vec3 push = flat(v.position().subtract(h.position()));
        v.setDeltaMovement(push.x * 0.6, 0.3, push.z * 0.6);
        v.hurtMarked = true;
        Tells.cue(sl, v.position(), "school.released");
    }

    /** After Roll Call it keeps after the one it named, until the time's up or they're gone. */
    private static void hunt(DepartmentHead h, ServerLevel sl) {
        CompoundTag d = h.roomData();
        if (!d.hasUUID("Hunt")) return;
        Entity e = sl.getEntity(d.getUUID("Hunt"));
        if (sl.getGameTime() >= d.getLong("HuntUntil") || !(e instanceof LivingEntity v) || !v.isAlive()
                || v instanceof Player p && (p.isCreative() || p.isSpectator()) || h.distanceTo(v) > 48) {
            if (e != null) Tells.unmark(h, e);
            d.remove("Hunt");
            d.remove("HuntUntil");
            return;
        }
        if (h.getTarget() != v) h.setTarget(v);
    }

    /** The balls in flight: falling, bouncing off the floor, off the walls (quicker each time), and off whatever they hit. */
    private static void balls(DepartmentHead h, ServerLevel sl, State st) {
        float base = (float) (h.getAttributeValue(Attributes.ATTACK_DAMAGE) * BALL_SCALE);
        for (int i = st.balls.size() - 1; i >= 0; i--) {
            Ball b = st.balls.get(i);
            if (++b.age > BALL_LIFE || b.bounces > BALL_BOUNCES || !sl.isLoaded(BlockPos.containing(b.pos))) {
                sl.sendParticles(ParticleTypes.POOF, b.pos.x, b.pos.y, b.pos.z, 4, 0.2, 0.2, 0.2, 0.02);
                Tells.clear(h, b.slot);
                st.balls.remove(i);
                continue;
            }
            b.vel = b.vel.add(0, -BALL_GRAVITY, 0);
            for (int step = 0; step < 2; step++) move(sl, b, b.vel.scale(0.5));
            for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, new AABB(b.pos, b.pos).inflate(BALL_REACH))) {
                if (h.spares(e) || e instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
                Integer last = b.struck.get(e.getId());
                if (last != null && b.age - last < 10) continue;
                b.struck.put(e.getId(), b.age);
                if (e.hurt(sl.damageSources().mobAttack(h), base * (float) (1 + 0.15 * b.bounces))) {
                    Vec3 push = flat(b.vel);
                    e.setDeltaMovement(e.getDeltaMovement().add(push.x * 0.6, 0.25, push.z * 0.6));
                    e.hurtMarked = true;
                    Tells.impact(h, e.position(), 1, RUBBER_RED, 0.25);
                }
                // Off it, back the way it came, and counted as a bounce.
                b.vel = new Vec3(-b.vel.x, Math.abs(b.vel.y) * 0.5 + 0.15, -b.vel.z);
                b.bounces++;
                thunk(sl, b.pos);
            }
            Tells.ball(h, b.slot, b.pos, 0.35, RUBBER_RED);
        }
    }

    /** One step of a ball: each way it meets a block it bounces back (off the floor it loses a little; off a wall it gains). */
    private static void move(ServerLevel sl, Ball b, Vec3 d) {
        Vec3 v = b.vel;
        double x = b.pos.x, y = b.pos.y, z = b.pos.z;
        if (solid(sl, x + d.x + Math.signum(d.x) * 0.3, y, z)) {
            v = wall(new Vec3(-v.x, v.y, v.z));
            b.bounces++;
            thunk(sl, b.pos);
        } else {
            x += d.x;
        }
        if (solid(sl, x, y, z + d.z + Math.signum(d.z) * 0.3)) {
            v = wall(new Vec3(v.x, v.y, -v.z));
            b.bounces++;
            thunk(sl, b.pos);
        } else {
            z += d.z;
        }
        if (solid(sl, x, y + d.y + Math.signum(d.y) * 0.3, z)) {
            boolean floor = d.y < 0;
            v = new Vec3(v.x, floor ? Math.max(0.3, -v.y * 0.8) : -v.y * 0.5, v.z);
            if (floor && v.y > 0.2) thunk(sl, b.pos);
        } else {
            y += d.y;
        }
        b.pos = new Vec3(x, y, z);
        b.vel = v;
    }

    /** Off a wall: a little quicker each time, to a point. */
    private static Vec3 wall(Vec3 v) {
        Vec3 out = v.multiply(BALL_GAIN, 1, BALL_GAIN);
        double flat = Math.sqrt(out.x * out.x + out.z * out.z);
        return flat > BALL_TOP ? out.multiply(BALL_TOP / flat, 1, BALL_TOP / flat) : out;
    }

    private static boolean solid(ServerLevel sl, double x, double y, double z) {
        BlockPos p = BlockPos.containing(x, y, z);
        return sl.isLoaded(p) && !sl.getBlockState(p).getCollisionShape(sl, p).isEmpty();
    }

    private static void thunk(ServerLevel sl, Vec3 at) {
        Tells.cue(sl, at, "school.thunk", 0.7f, 1f);
    }

    // --- the quiz ---------------------------------------------------------------------------------

    /** Three shapes on the court round its quarry, a way apart, one of them the answer (where the floor allows). */
    private static void setQuiz(DepartmentHead h, ServerLevel sl, State st, LivingEntity target) {
        st.quiz = List.of();
        st.answer = null;
        if (target == null) return;
        int[] a = h.arena();
        List<String> kinds = new ArrayList<>(List.of(SHAPES));
        java.util.Collections.shuffle(kinds, new java.util.Random(h.getRandom().nextLong()));
        double turn = h.getRandom().nextDouble() * Math.PI * 2;
        List<Shape> out = new ArrayList<>();
        for (int i = 0; i < kinds.size(); i++) {
            double ang = turn + i * Math.PI * 2 / 3;
            double x = target.getX() + Math.cos(ang) * QUIZ_RING, z = target.getZ() + Math.sin(ang) * QUIZ_RING;
            if (a != null) {
                x = Math.max(a[0] + 1 + QUIZ_SIZE, Math.min(a[3] - QUIZ_SIZE, x));
                z = Math.max(a[2] + 1 + QUIZ_SIZE, Math.min(a[5] - QUIZ_SIZE, z));
            }
            Vec3 at = floorAt(sl, x, target.getY(), z);
            if (at != null) out.add(new Shape(kinds.get(i), at));
        }
        if (out.size() < 2) return;
        st.quiz = out;
        st.answer = out.get(h.getRandom().nextInt(out.size())).kind();
    }

    /** Standing room at (x, z) near height y: feet on a floor with two blocks of air above, or null. */
    private static Vec3 floorAt(ServerLevel sl, double x, double y, double z) {
        for (int dy : new int[] {0, 1, -1}) {
            BlockPos feet = BlockPos.containing(x, y + dy, z);
            if (solid(sl, x, feet.getY() - 0.5, z) && !solid(sl, x, feet.getY() + 0.5, z) && !solid(sl, x, feet.getY() + 1.5, z)) {
                return new Vec3(x, feet.getY(), z);
            }
        }
        return null;
    }

    /** Whether a spot (feet) stands in a shape on the court. */
    static boolean inside(Shape s, Vec3 p) {
        double dx = p.x - s.at().x, dz = p.z - s.at().z;
        if (Math.abs(p.y - s.at().y) > 1.5) return false;
        return switch (s.kind()) {
            case "square" -> Math.abs(dx) <= QUIZ_SIZE * 0.85 && Math.abs(dz) <= QUIZ_SIZE * 0.85;
            case "triangle" -> {
                // Point up the z axis: inside all three edges.
                double r = QUIZ_SIZE * 1.15;
                double[][] c = corners(r);
                boolean in = true;
                for (int i = 0; i < 3; i++) {
                    double[] u = c[i], v = c[(i + 1) % 3];
                    in &= (v[0] - u[0]) * (dz - u[1]) - (v[1] - u[1]) * (dx - u[0]) <= 0;
                }
                yield in;
            }
            default -> dx * dx + dz * dz <= QUIZ_SIZE * QUIZ_SIZE;
        };
    }

    /** A triangle's corners round its middle (x, z), clockwise as seen from above. */
    private static double[][] corners(double r) {
        double[][] c = new double[3][];
        for (int i = 0; i < 3; i++) {
            double ang = -Math.PI / 2 - i * Math.PI * 2 / 3;
            c[i] = new double[] {Math.cos(ang) * r, Math.sin(ang) * r};
        }
        return c;
    }

    /** A shape's kind as the client's tells number it (0 circle, 1 square, 2 triangle). */
    private static int kind(String shape) {
        return switch (shape) {
            case "square" -> 1;
            case "triangle" -> 2;
            default -> 0;
        };
    }

    // --- helpers ----------------------------------------------------------------------------------

    /** Its gym's doors, found once from the level's plan (or four spots round the room's edge if it has no lair's). */
    List<Door> doors(DepartmentHead h, ServerLevel sl) {
        State st = state(h);
        if (st.doors != null) return st.doors;
        int[] a = h.arena();
        List<Door> out = new ArrayList<>();
        if (a == null) return out;
        LevelPlan plan = BackroomsLevels.plan(sl);
        if (plan instanceof SchoolLevel school) {
            int rx = plan.regionOf((a[0] + a[3]) / 2), rz = plan.regionOf((a[2] + a[5]) / 2);
            int epoch = BackroomsLevels.epochs(plan.id()).epoch(rx, rz);
            for (int[] d : school.lairDoors(rx, rz, epoch)) {
                int dx = d[3] == Tile.E ? 1 : d[3] == Tile.W ? -1 : 0, dz = d[3] == Tile.S ? 1 : d[3] == Tile.N ? -1 : 0;
                // Only the lair's own: its doors are on this arena's court.
                if (d[1] == a[1] + 1 && d[0] > a[0] && d[0] < a[3] && d[2] > a[2] && d[2] < a[5]) out.add(new Door(d[0], d[1], d[2], dx, dz));
            }
        }
        if (out.isEmpty()) {
            int cx = (a[0] + a[3]) / 2, cz = (a[2] + a[5]) / 2, y = a[1] + 1;
            out.add(new Door(a[0] + 1, y, cz, 1, 0));
            out.add(new Door(a[3] - 1, y, cz, -1, 0));
            out.add(new Door(cx, y, a[2] + 1, 0, 1));
            out.add(new Door(cx, y, a[5] - 1, 0, -1));
        }
        st.doors = out;
        return out;
    }

    /** Where it can stand coming in by a door: the court in front of it, or as far in as it takes for its body to fit. */
    static Vec3 spot(ServerLevel sl, Door d, Entity e) {
        for (int k = 0; k <= 8; k++) {
            double x = d.x() + 0.5 + d.dx() * k, z = d.z() + 0.5 + d.dz() * k;
            for (int dy : new int[] {0, 1, -1}) {
                Vec3 feet = new Vec3(x, d.y() + dy, z);
                BlockPos below = BlockPos.containing(feet).below();
                if (!sl.isLoaded(below) || !sl.getBlockState(below).isFaceSturdy(sl, below, Direction.UP)) continue;
                if (sl.noCollision(e, e.getBoundingBox().move(feet.subtract(e.position())))) return feet;
            }
        }
        return null;
    }

    /** The nearest door to {@code at}, other than {@code not} if there's another. */
    private static Door nearest(List<Door> doors, Vec3 at, Door not) {
        Door best = null;
        double bestD = Double.MAX_VALUE;
        for (Door d : doors) {
            if (d.equals(not) && doors.size() > 1) continue;
            double dist = d.centre().distanceToSqr(at);
            if (dist < bestD) {
                bestD = dist;
                best = d;
            }
        }
        return best;
    }

    /** A wall's ghost along one stretch of a Bell line (blocks {@code u0} to {@code u1} along it), at floor height {@code y}. */
    private static void wallGhost(DepartmentHead h, int slot, Line l, int u0, int u1, double y) {
        if (u1 < u0) return;
        Vec3 a = l.alongX() ? new Vec3(u0, y, l.at() + 0.5) : new Vec3(l.at() + 0.5, y, u0);
        Vec3 b = l.alongX() ? new Vec3(u1 + 1, y, l.at() + 0.5) : new Vec3(l.at() + 0.5, y, u1 + 1);
        Tells.wall(h, slot, a, b, WALL_HEIGHT, WHITE, BELL_TELL);
    }

    /** Light in a doorway. */
    private static void doorway(ServerLevel sl, Door d, int n) {
        sl.sendParticles(CHALK, d.x() + 0.5 - d.dx() * 0.6, d.y() + 1, d.z() + 0.5 - d.dz() * 0.6, n,
                d.dx() != 0 ? 0.1 : 0.5, 0.6, d.dz() != 0 ? 0.1 : 0.5, 0);
    }

    /** The PA crackling into life. */
    private static void crackle(DepartmentHead h, ServerLevel sl) {
        Tells.cue(h, "school.pa");
        sl.sendParticles(ParticleTypes.ELECTRIC_SPARK, h.getX(), h.getY() + h.getBbHeight(), h.getZ(), 10, 0.4, 0.3, 0.4, 0.1);
    }

    /** One note of the PA's chime. */
    private static void chime(DepartmentHead h, ServerLevel sl, float pitch) {
        Tells.cue(sl, h.position(), "school.chime", 1f, pitch);
    }

    /** The players in its gym. */
    private static List<Player> inRoom(DepartmentHead h, ServerLevel sl) {
        int[] a = h.arena();
        AABB box = a == null ? h.getBoundingBox().inflate(16) : new AABB(a[0], a[1], a[2], a[3] + 1, a[4] + 1, a[5] + 1);
        List<Player> out = new ArrayList<>();
        for (Player p : sl.getEntitiesOfClass(Player.class, box)) if (!p.isCreative() && !p.isSpectator() && !h.spares(p)) out.add(p);
        return out;
    }

    /** Over the PA to everyone in the gym. */
    private static void announce(DepartmentHead h, ServerLevel sl, Component line) {
        for (Player p : inRoom(h, sl)) p.displayClientMessage(line, true);
    }

    private static Vec3 flat(Vec3 v) {
        Vec3 f = new Vec3(v.x, 0, v.z);
        return f.lengthSqr() < 1e-6 ? new Vec3(0, 0, 1) : f.normalize();
    }

    private static double flat2(Vec3 v) {
        return Math.sqrt(v.x * v.x + v.z * v.z);
    }
}
