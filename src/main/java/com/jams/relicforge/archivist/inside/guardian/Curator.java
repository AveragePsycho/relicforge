package com.jams.relicforge.archivist.inside.guardian;

import com.jams.relicforge.archivist.inside.CuratorStacks;
import com.jams.relicforge.archivist.inside.Inside;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.StacksPlan;
import com.jams.relicforge.core.archivist.inside.guardian.CuratorMoves;
import com.jams.relicforge.core.archivist.inside.layout.Ground;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Ring 2's guardian (G6A), the Curator: a tall many-armed catalogue golem riding a library ladder along its arena's shelf
 * face (the rules and timings are {@link CuratorMoves}). It glides along its rail after whoever it hunts, riding up or
 * down a floor when they do, and wherever its lamp looks no Font pours and no well gives ({@link #silenced}, held by
 * {@link CuratorSilence}). It throws volleys of books ({@link CuratorBook}) and reshelves the arena mid-fight: maze
 * doorways near its quarry shelve shut and walls slide open ({@link CuratorShelves}), and its district's reshelving
 * section moves on. After either it pulls its card drawer open: then every hit lands in full; shut, only a hit on the
 * drawer does, the rest mostly refused.
 */
public class Curator extends Guardian {
    private static final EntityDataAccessor<Integer> MOVE = SynchedEntityData.defineId(Curator.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> RAIL = SynchedEntityData.defineId(Curator.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> LOOK = SynchedEntityData.defineId(Curator.class, EntityDataSerializers.FLOAT);

    /** The Curators fighting now (server side), for {@link #silenced}. */
    private static final Set<Curator> LIVE = Collections.newSetFromMap(new WeakHashMap<>());
    /** When each player was last told they're silenced (server ticks). */
    private static final Map<UUID, Integer> HUSHED = new HashMap<>();

    /** How far round its quarry it looks for walls to reshelve; how near the battery none moves. */
    static final int SHELVE_R = 12, SHELVE_CLEAR = 5;
    /** How far along its rail it rides from the battery at most, and how far out it looks for its shelf face. */
    static final int SPAN = 14, FACE_SEARCH = 12;

    private int move = CuratorMoves.IDLE, age, len = 20, volley = CuratorMoves.TOSS_THROWS;
    private int sinceReshelve = CuratorMoves.RESHELVE_EVERY, alone, quarryIdx;
    private boolean hinted;
    /** Its rail: the z it rides at, which way its shelves are (+1 or -1 in z), the floor it's on and its battery's floor. */
    private double railZ = Double.NaN;
    private int dir = 1, floor = -1, homeFloor;
    /** Each floor's stretch of rail, {low x, high x}, or null where it can't ride. */
    private final int[][] span = new int[StacksPlan.FLOORS][];
    private double rideFrom, rideTo, rideFromX, rideToX;
    private float rail;
    /** Its gaze: turned from its facing, and up or down (radians); where it starts and which way it points (this tick). */
    private double gazeRel, gazeEl;
    private Vec3 gazeAt = Vec3.ZERO, gazeDir = new Vec3(0, 0, 1);
    @Nullable
    private UUID quarry;
    private final List<ServerPlayer> targets = new ArrayList<>();
    private final CuratorShelves shelves = new CuratorShelves();
    private List<CuratorMoves.Edge> plan = List.of();
    private int refusedAt = -100;

    // client: the synced rail and look smoothed per tick, the move's start, the reach eased
    private float railO, railC, lookO, lookC, reachO, reachC;
    private int moveAt;

    public Curator(EntityType<? extends Curator> type, Level level) {
        super(type, level);
        setNoGravity(true);
        noPhysics = true;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, CuratorMoves.BASE_HEALTH).add(Attributes.MOVEMENT_SPEED, 0.25)
                .add(Attributes.ATTACK_DAMAGE, 6).add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.FOLLOW_RANGE, 64);
    }

    @Override
    public int ring() {
        return 2;
    }

    @Override
    protected BossEvent.BossBarColor barColor() {
        return BossEvent.BossBarColor.BLUE;
    }

    @Override
    public double arena() {
        return 22;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(MOVE, CuratorMoves.IDLE);
        entityData.define(RAIL, 0f);
        entityData.define(LOOK, 0f);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (MOVE.equals(key)) moveAt = tickCount;
    }

    // ---- what the renderer reads --------------------------------------------------------------------------------------

    /** Its move ({@link CuratorMoves}). */
    public int move() {
        return entityData.get(MOVE) & 0xFF;
    }

    /** Books in the volley it's throwing. */
    public int volley() {
        return entityData.get(MOVE) >> 8;
    }

    /** Ticks since its move began (client), with the partial tick. */
    public float sinceMove(float partial) {
        return tickCount - moveAt + partial;
    }

    public float rail(float partial) {
        return railO + (railC - railO) * partial;
    }

    public float look(float partial) {
        return lookO + (lookC - lookO) * partial;
    }

    public float reach(float partial) {
        return reachO + (reachC - reachO) * partial;
    }

    // ---- waking ---------------------------------------------------------------------------------------------------

    @Override
    public void wakeAt(Vec3 battery) {
        super.wakeAt(battery);
        if (level().getServer() != null) {
            int n = Inside.onRing(level().getServer(), 2).size();
            AttributeInstance hp = getAttribute(Attributes.MAX_HEALTH);
            if (hp != null) hp.setBaseValue(CuratorMoves.health(n));
        }
        railZ = Double.NaN;
        floor = -1;
        if (ensureRail()) moveTo(restX(), StacksPlan.levelY(floor) + 1, railZ, facing(), 0);
    }

    /** Its facing: away from its shelves, toward the band's middle. */
    float facing() {
        return dir > 0 ? 180f : 0f;
    }

    /** Works out its rail from its battery: the shelf face behind it, and each floor's stretch along it. */
    private boolean ensureRail() {
        if (home == null) return false;
        if (!Double.isNaN(railZ)) return true;
        homeFloor = StacksPlan.floorAt(home.y);
        if (floor < 0) floor = homeFloor;
        double zl = home.z - Bands.TWO_Z;
        dir = zl >= 0 ? 1 : -1;
        int hx = (int) Math.floor(home.x), hz = (int) Math.floor(home.z);
        int face = hz + dir * 6;
        for (int k = 1; k <= FACE_SEARCH; k++) {
            int z = hz + dir * k;
            if (ground(homeFloor, hx, z) != CuratorMoves.Maze.OPEN) {
                face = z;
                break;
            }
        }
        double edge = dir > 0 ? face : face + 1;
        railZ = edge - dir * CuratorMoves.hookBack();
        int rz = (int) Math.floor(railZ);
        for (int f = 0; f < StacksPlan.FLOORS; f++) span[f] = Math.abs(f - homeFloor) <= 1 ? stretch(f, hx, rz) : null;
        if (span[homeFloor] == null) span[homeFloor] = new int[] {hx - 2, hx + 2};
        if (span[floor] == null) floor = homeFloor;
        return true;
    }

    /** Floor {@code f}'s stretch of rail along z {@code rz}: open floor round x {@code hx}, riding through single shelves. */
    private int[] stretch(int f, int hx, int rz) {
        int x0 = Integer.MIN_VALUE;
        for (int k = 0; k <= 10 && x0 == Integer.MIN_VALUE; k++) {
            if (ground(f, hx + k, rz) == CuratorMoves.Maze.OPEN) x0 = hx + k;
            else if (ground(f, hx - k, rz) == CuratorMoves.Maze.OPEN) x0 = hx - k;
        }
        if (x0 == Integer.MIN_VALUE) return null;
        int lo = x0, hi = x0;
        while (hi < hx + SPAN && rides(f, hi + 1, rz)) hi++;
        while (lo > hx - SPAN && rides(f, lo - 1, rz)) lo--;
        return new int[] {lo, hi};
    }

    /** Whether it can ride over x: open floor, or a single shelf with open floor past it. */
    private boolean rides(int f, int x, int rz) {
        int g = ground(f, x, rz);
        if (g == CuratorMoves.Maze.OPEN) return true;
        if (g != CuratorMoves.Maze.SHELF) return false;
        return ground(f, x + 1, rz) == CuratorMoves.Maze.OPEN || ground(f, x - 1, rz) == CuratorMoves.Maze.OPEN;
    }

    /** What block (x, z) of floor {@code f} of ring two is, as the reshelving reads it. */
    static int ground(int f, int x, int z) {
        int zl = z - Bands.TWO_Z;
        if (zl < -Bands.TWO_HALF || zl >= Bands.TWO_HALF) return CuratorMoves.Maze.OTHER;
        int r = StacksPlan.wrap(x);
        Ground g = StacksPlan.layout(StacksPlan.district(r)).ground(f, StacksPlan.local(r), zl);
        return switch (g) {
            case FLOOR, READING -> CuratorMoves.Maze.OPEN;
            case SHELF -> CuratorMoves.Maze.SHELF;
            default -> CuratorMoves.Maze.OTHER;
        };
    }

    /** Where on its rail it rests: the battery's x on its floor's stretch. */
    private double restX() {
        int[] s = span[floor];
        return home == null || s == null ? getX() : clamp(home.x, s[0] + 0.5, s[1] + 0.5);
    }

    // ---- the fight ------------------------------------------------------------------------------------------------

    @Override
    public void tick() {
        noPhysics = true;
        setNoGravity(true);
        super.tick();
        if (level().isClientSide) {
            railO = railC;
            railC = entityData.get(RAIL);
            lookO = lookC;
            lookC = entityData.get(LOOK);
            reachO = reachC;
            int m = move();
            float want = m == CuratorMoves.GLIDE || m == CuratorMoves.RIDE ? 0.8f : m == CuratorMoves.RESHELVE ? 0.3f : 0f;
            reachC += (want - reachC) * 0.12f;
            return;
        }
        if (!isAlive() || !(level() instanceof ServerLevel level) || !ensureRail()) return;
        LIVE.add(this);
        fight(level);
    }

    private void fight(ServerLevel level) {
        if (tickCount % 10 == 0 || targets.isEmpty() && tickCount % 5 == 0) refreshTargets(level);
        sinceReshelve++;
        if (targets.isEmpty()) {
            alone++;
            if (alone >= CuratorMoves.RESET_AFTER && (move != CuratorMoves.IDLE || getHealth() < getMaxHealth() || shelves.active())) rest(level);
        } else {
            alone = 0;
            if (move == CuratorMoves.IDLE) setMove(CuratorMoves.GLIDE);
        }
        age++;
        if (move != CuratorMoves.IDLE && age >= len) nextMove(level);
        ServerPlayer q = quarry(level);
        switch (move) {
            case CuratorMoves.TOSS -> toss(level);
            case CuratorMoves.RESHELVE -> reshelve(level, q);
            case CuratorMoves.DRAWER -> drawer(level);
            case CuratorMoves.RIDE -> ride(level);
            default -> { }
        }
        glide(q);
        ladder();
        gaze(level, q);
        // its body faces out from its shelves; only its lamp turns
        float f = facing();
        setYRot(f);
        setYHeadRot(f);
        yBodyRot = f;
        setDeltaMovement(Vec3.ZERO);
    }

    private void refreshTargets(ServerLevel level) {
        targets.clear();
        if (home == null) return;
        double r = arena() + 8;
        for (ServerPlayer p : level.players()) {
            if (!p.isAlive() || p.isSpectator() || p.isCreative()) continue;
            if (Math.abs(p.getX() - home.x) > r || Math.abs(p.getZ() - home.z) > r || Math.abs(p.getY() - home.y) > 22) continue;
            targets.add(p);
        }
    }

    /** The player it hunts now (kept while they're in its arena). */
    @Nullable
    private ServerPlayer quarry(ServerLevel level) {
        if (targets.isEmpty()) return null;
        if (quarry != null) for (ServerPlayer p : targets) if (p.getUUID().equals(quarry) && p.isAlive()) return p;
        ServerPlayer p = targets.get(Math.floorMod(quarryIdx, targets.size()));
        quarry = p.getUUID();
        return p;
    }

    private void nextMove(ServerLevel level) {
        int was = move;
        int m = CuratorMoves.next(was, sinceReshelve, random.nextDouble());
        if (targets.isEmpty()) m = CuratorMoves.GLIDE;
        if (m == CuratorMoves.GLIDE) {
            // between attacks, a new quarry; if they're mostly on another floor, it rides there first
            quarryIdx++;
            quarry = null;
            int want = wantedFloor();
            if (want != floor && was != CuratorMoves.RIDE) m = CuratorMoves.RIDE;
        }
        setMove(m);
    }

    /** The floor most of its arena's players are on (one it can ride to), else the one it's on. */
    private int wantedFloor() {
        int[] n = new int[StacksPlan.FLOORS];
        for (ServerPlayer p : targets) n[StacksPlan.floorAt(p.getY() + 0.1)]++;
        int best = floor;
        for (int f = 0; f < n.length; f++) if (span[f] != null && n[f] > n[best]) best = f;
        return best;
    }

    private void setMove(int m) {
        boolean hurried = CuratorMoves.hurried(getHealth() / getMaxHealth());
        move = m;
        age = 0;
        len = CuratorMoves.len(m, hurried);
        volley = CuratorMoves.throwsFor(hurried);
        entityData.set(MOVE, m | volley << 8);
        if (m == CuratorMoves.RIDE) {
            rideFrom = getY();
            rideFromX = getX();
            int to = wantedFloor();
            floor = to;
            rideTo = StacksPlan.levelY(to) + 1;
            int[] s = span[to];
            rideToX = s == null ? getX() : clamp(getX(), s[0] + 0.5, s[1] + 0.5);
        }
    }

    /** Nobody's come for it in a while: it heals, puts the shelves back and climbs back to its reading. */
    private void rest(ServerLevel level) {
        shelves.revert(level);
        plan = List.of();
        setHealth(getMaxHealth());
        move = CuratorMoves.IDLE;
        age = 0;
        entityData.set(MOVE, CuratorMoves.IDLE);
        sinceReshelve = CuratorMoves.RESHELVE_EVERY;
        floor = homeFloor;
        alone = 0;
        hinted = false;
        quarry = null;
        moveTo(restX(), StacksPlan.levelY(floor) + 1, railZ, facing(), 0);
        level.playSound(null, blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 2f, 0.6f);
    }

    // ---- moving along its rail ----------------------------------------------------------------------------------------

    private void glide(@Nullable ServerPlayer q) {
        int[] s = span[floor];
        double x = getX(), y = getY();
        if (s != null) {
            double want = q != null ? q.getX() : restX();
            double speed = switch (move) {
                case CuratorMoves.GLIDE -> CuratorMoves.GLIDE_SPEED;
                case CuratorMoves.TOSS -> CuratorMoves.TOSS_GLIDE;
                case CuratorMoves.IDLE -> CuratorMoves.GLIDE_SPEED * 0.5;
                default -> 0;
            };
            want = clamp(want, s[0] + 0.5, s[1] + 0.5);
            x += clamp(want - x, -speed, speed);
            x = clamp(x, s[0] + 0.5, s[1] + 0.5);
        }
        if (move == CuratorMoves.RIDE) {
            double k = ease(Math.min(1, age / (double) CuratorMoves.RIDE_T));
            y = rideFrom + (rideTo - rideFrom) * k;
            x = rideFromX + (rideToX - rideFromX) * k;
        } else {
            y = StacksPlan.levelY(floor) + 1;
        }
        setPos(x, y, railZ);
    }

    /** Up or down its ladder toward where its move wants it (dropping fast when the drawer springs). */
    private void ladder() {
        double want = CuratorMoves.railFor(move);
        double rate = move == CuratorMoves.DRAWER ? 0.09 : CuratorMoves.LADDER_SPEED;
        rail += (float) clamp(want - rail, -rate, rate);
        if (Math.abs(entityData.get(RAIL) - rail) > 1e-4f) entityData.set(RAIL, rail);
    }

    // ---- its lamp's gaze --------------------------------------------------------------------------------------------

    /** Whether its lamp is looking out now (it silences pours): not asleep, nor with its drawer open. */
    boolean gazing() {
        return isAlive() && !targets.isEmpty() && move != CuratorMoves.IDLE && move != CuratorMoves.DRAWER;
    }

    private void gaze(ServerLevel level, @Nullable ServerPlayer q) {
        double[] lamp = CuratorMoves.lamp(rail);
        gazeAt = local(0, lamp[0], lamp[1]);
        double wantRel = 0, wantEl = -0.35;
        if (q != null && gazing()) {
            Vec3 to = q.position().add(0, 1, 0).subtract(gazeAt);
            double yaw = Math.atan2(-to.x, to.z), horiz = Math.sqrt(to.x * to.x + to.z * to.z);
            wantRel = clamp(CuratorMoves.wrapAngle(Math.toRadians(facing()) - yaw), -CuratorMoves.LOOK_MAX, CuratorMoves.LOOK_MAX);
            wantEl = Math.atan2(to.y, horiz);
        }
        gazeRel = clamp(CuratorMoves.turn(gazeRel, wantRel, CuratorMoves.LOOK_RATE), -CuratorMoves.LOOK_MAX, CuratorMoves.LOOK_MAX);
        gazeEl = CuratorMoves.turn(gazeEl, wantEl, CuratorMoves.LOOK_RATE);
        double yw = Math.toRadians(facing()) - gazeRel, ce = Math.cos(gazeEl);
        gazeDir = new Vec3(-Math.sin(yw) * ce, Math.sin(gazeEl), Math.cos(yw) * ce);
        float look = (float) (gazeRel / CuratorMoves.LOOK_MAX);
        if (Math.abs(entityData.get(LOOK) - look) > 1e-3f) entityData.set(LOOK, look);
        if (gazing() && tickCount % 3 == 0) CuratorCues.cone(level, gazeAt, gazeDir, CuratorMoves.CONE_RANGE, CuratorMoves.CONE_HALF);
    }

    /** Whether {@code p} stands in any Curator's gaze now: no Font pours from them, no well gives to them. */
    public static boolean silenced(ServerPlayer p) {
        if (LIVE.isEmpty()) return false;
        Vec3 at = p.position().add(0, 1, 0);
        for (Curator c : LIVE) {
            if (c.isRemoved() || c.level() != p.level() || !c.gazing()) continue;
            if (!CuratorMoves.inCone(c.gazeAt.x, c.gazeAt.y, c.gazeAt.z, c.gazeDir.x, c.gazeDir.y, c.gazeDir.z, at.x, at.y, at.z,
                    CuratorMoves.CONE_HALF, CuratorMoves.CONE_RANGE)) continue;
            // its light doesn't reach through the shelves
            BlockHitResult hit = p.level().clip(new ClipContext(c.gazeAt, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, c));
            if (hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceToSqr(at) < 0.6) return true;
        }
        return false;
    }

    /** Tells {@code p} why nothing poured (now and then: it's asked every time the hand repeats). */
    public static void hush(ServerPlayer p) {
        int now = p.server.getTickCount();
        Integer last = HUSHED.get(p.getUUID());
        if (last != null && now - last < 20 && now >= last) return;
        HUSHED.put(p.getUUID(), now);
        if (HUSHED.size() > 64) HUSHED.clear();
        p.displayClientMessage(Component.translatable("message.relicforge.inside.curator_silenced"), true);
        CuratorCues.silenced(p.serverLevel(), p.position().add(0, 1.1, 0).add(p.getLookAngle().scale(0.6)));
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.CANDLE_EXTINGUISH, SoundSource.HOSTILE, 1.2f, 0.5f);
    }

    // ---- throwing books -----------------------------------------------------------------------------------------------

    private void toss(ServerLevel level) {
        if (targets.isEmpty()) return;
        int c = age % CuratorMoves.TOSS_CYCLE;
        if (age < volley * CuratorMoves.TOSS_CYCLE && c == 0) {
            // the wind-up: a book drawn back overhead
            level.playSound(null, blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 2f, 0.5f);
            level.playSound(null, blockPosition(), SoundEvents.CHISELED_BOOKSHELF_PICKUP, SoundSource.HOSTILE, 1.5f, 0.6f);
            CuratorCues.tossTell(level, hand(0.5f));
        }
        if (!CuratorMoves.releases(age, volley)) return;
        ServerPlayer p = targets.get(Math.floorMod(quarryIdx + CuratorMoves.throwOf(age), targets.size()));
        Vec3 from = hand(0.62f);
        Vec3 aim = p.position().add(0, p.getBbHeight() * 0.6, 0);
        double dist = aim.distanceTo(from), t = dist / CuratorMoves.BOOK_SPEED;
        // lead them a little, and lift for the drop
        aim = aim.add(p.getDeltaMovement().multiply(1, 0, 1).scale(t * 0.6));
        Vec3 d = aim.subtract(from);
        CuratorBook book = new CuratorBook(level, this);
        book.setPos(from.x, from.y, from.z);
        book.shoot(d.x, d.y + 0.5 * 0.03 * t * t, d.z, (float) CuratorMoves.BOOK_SPEED, 2.5f);
        level.addFreshEntity(book);
        level.playSound(null, at(from), SoundEvents.WITCH_THROW, SoundSource.HOSTILE, 2f, 0.6f);
    }

    /** Its right top arm's tongs at toss pose {@code k} (roughly), in the world. */
    private Vec3 hand(float k) {
        double[] c = CuratorMoves.cabinet(rail);
        return k <= 0.5f ? local(1.2, c[0] + 2.6, c[1] - 0.6) : local(1.0, c[0] + 1.4, c[1] + 2.2);
    }

    // ---- reshelving the arena -----------------------------------------------------------------------------------------

    private void reshelve(ServerLevel level, @Nullable ServerPlayer q) {
        int y = StacksPlan.levelY(floor);
        if (age == 1) {
            plan = shelves.plan(level, floor, q != null ? q.position() : position(), targets, home, random);
            level.playSound(null, blockPosition(), SoundEvents.PISTON_CONTRACT, SoundSource.HOSTILE, 2f, 0.4f);
            level.playSound(null, blockPosition(), SoundEvents.CHISELED_BOOKSHELF_INSERT, SoundSource.HOSTILE, 2f, 0.5f);
        }
        if (age == 1 || age == 11 || age == 21) {
            // where the shelves will move grinds first: the tell
            for (CuratorMoves.Edge e : plan) CuratorCues.reshelveTell(level, CuratorShelves.lo(e, y), CuratorShelves.hi(e, y), e.shut());
            CuratorCues.reshelveTell(level, local(-2.5, 0.2, -2.6), local(2.5, 6, -2.4), false);
        }
        if (age != CuratorMoves.RESHELVE_ACT) return;
        sinceReshelve = 0;
        shelves.apply(level, plan, floor, this);
        boolean section = CuratorStacks.reshelve(level, home != null ? home.x : getX());
        level.playSound(null, blockPosition(), SoundEvents.PISTON_EXTEND, SoundSource.HOSTILE, 2.5f, 0.5f);
        level.playSound(null, blockPosition(), SoundEvents.CHISELED_BOOKSHELF_INSERT_ENCHANTED, SoundSource.HOSTILE, 2.5f, 0.4f);
        for (ServerPlayer p : targets) {
            if (!plan.isEmpty() || section) p.displayClientMessage(Component.translatable("message.relicforge.inside.curator_reshelves"), true);
        }
    }

    /** A shelf slid shut on {@code p}: knocked aside into the cell they were nearer. */
    void shoved(ServerPlayer p, Vec3 to) {
        p.teleportTo(to.x, to.y, to.z);
        p.hurt(damageSources().mobAttack(this), CuratorMoves.SHOVE_HIT);
    }

    // ---- the drawer ---------------------------------------------------------------------------------------------------

    private void drawer(ServerLevel level) {
        Vec3 at = drawerAt();
        if (age == 1) {
            level.playSound(null, blockPosition(), SoundEvents.CHEST_OPEN, SoundSource.HOSTILE, 2.5f, 0.5f);
            level.playSound(null, blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 2.5f, 0.7f);
            CuratorCues.drawerOpen(level, at, local(0, 0, 1).subtract(local(0, 0, 0)));
            if (!hinted) {
                hinted = true;
                for (ServerPlayer p : targets) p.displayClientMessage(Component.translatable("message.relicforge.inside.curator_drawer"), true);
            }
        }
        if (age % 6 == 3 && age < len - CuratorMoves.DRAWER_SHUT) CuratorCues.drawerCards(level, at);
        if (age == len - CuratorMoves.DRAWER_SHUT) level.playSound(null, blockPosition(), SoundEvents.CHEST_CLOSE, SoundSource.HOSTILE, 2f, 0.6f);
    }

    /** Its card drawer's front, in the world. */
    Vec3 drawerAt() {
        double[] d = CuratorMoves.drawer(rail);
        return local(0, d[0], d[1] + (move == CuratorMoves.DRAWER ? 0.6 : 0));
    }

    // ---- riding a floor -----------------------------------------------------------------------------------------------

    private void ride(ServerLevel level) {
        if (age % 6 == 1) level.playSound(null, blockPosition(), SoundEvents.LADDER_STEP, SoundSource.HOSTILE, 2f, 0.5f);
        if (age == 1) level.playSound(null, blockPosition(), SoundEvents.CHAIN_PLACE, SoundSource.HOSTILE, 2f, 0.5f);
        if (age % 4 == 2) CuratorCues.ride(level, position(), (float) Math.abs(rideTo - rideFrom));
    }

    // ---- being hurt -----------------------------------------------------------------------------------------------

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurt(source, amount);
        if (level().isClientSide) return false;
        if (source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.CRAMMING) || source.is(DamageTypes.FALL) || source.is(DamageTypes.DROWN)) return false;
        Entity by = source.getEntity();
        if (by instanceof Guardian || source.getDirectEntity() instanceof CuratorBook) return false;
        boolean open = move == CuratorMoves.DRAWER;
        Vec3 hitAt = hitPoint(source);
        boolean onDrawer = hitAt != null && hitAt.distanceTo(drawerAt()) < CuratorMoves.NEAR_DRAWER + (open ? 0.4 : 0);
        float k = (float) CuratorMoves.taken(amount, open, onDrawer);
        if (level() instanceof ServerLevel level && by instanceof Player) {
            Vec3 at = hitAt != null ? hitAt : position().add(0, 3, 0);
            if (!open && !onDrawer) {
                if (tickCount - refusedAt > 6) {
                    refusedAt = tickCount;
                    CuratorCues.refuse(level, at);
                    level.playSound(null, at(at), SoundEvents.SHIELD_BLOCK, SoundSource.HOSTILE, 1.2f, 0.6f);
                    if (by instanceof ServerPlayer p && random.nextInt(3) == 0) p.displayClientMessage(Component.translatable("message.relicforge.inside.curator_refused"), true);
                }
            } else if (onDrawer) {
                CuratorCues.weakHit(level, drawerAt());
                level.playSound(null, at(at), SoundEvents.CHISELED_BOOKSHELF_PICKUP_ENCHANTED, SoundSource.HOSTILE, 2f, 0.7f);
            }
            // struck while asleep: it wakes
            if (move == CuratorMoves.IDLE && by instanceof ServerPlayer p) {
                if (!targets.contains(p)) targets.add(p);
                setMove(CuratorMoves.GLIDE);
            }
        }
        return super.hurt(source, k);
    }

    /** Where a hit lands on it: where the shot or the striker's look enters its box. */
    @Nullable
    private Vec3 hitPoint(DamageSource source) {
        Entity direct = source.getDirectEntity();
        Vec3 from, along;
        if (direct instanceof Projectile pr) {
            Vec3 v = pr.getDeltaMovement();
            if (v.lengthSqr() < 1e-6) return pr.position();
            from = pr.position().subtract(v.normalize().scale(1.5));
            along = v.normalize();
        } else if (direct instanceof LivingEntity l) {
            from = l.getEyePosition();
            along = l.getViewVector(1f);
        } else {
            return null;
        }
        Optional<Vec3> in = getBoundingBox().clip(from, from.add(along.scale(12)));
        if (in.isPresent()) return in.get();
        // already inside its box: the nearest the look comes to the drawer
        Vec3 d = drawerAt();
        double gap = CuratorMoves.rayGap(from.x, from.y, from.z, along.x, along.y, along.z, d.x, d.y, d.z);
        return gap < CuratorMoves.NEAR_DRAWER ? d : from.add(along.scale(2));
    }

    @Override
    public void die(DamageSource cause) {
        if (level() instanceof ServerLevel level) shelves.revert(level);
        LIVE.remove(this);
        super.die(cause);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (level() instanceof ServerLevel level && reason.shouldDestroy()) shelves.revert(level);
        LIVE.remove(this);
        super.remove(reason);
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public void push(Entity e) {}

    @Override
    protected void doPush(Entity e) {}

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    // ---- saving -----------------------------------------------------------------------------------------------------

    @Override
    public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        t.putInt("SinceReshelve", sinceReshelve);
        t.putInt("Floor", floor);
        t.put("Shelves", shelves.save());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        sinceReshelve = t.contains("SinceReshelve") ? t.getInt("SinceReshelve") : CuratorMoves.RESHELVE_EVERY;
        floor = t.contains("Floor") ? t.getInt("Floor") : -1;
        if (floor >= StacksPlan.FLOORS) floor = -1;
        shelves.load(t.getCompound("Shelves"));
        railZ = Double.NaN;
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------

    /** A point in its own frame (x to its right as its model has it, z toward its arena) in the world. */
    Vec3 local(double x, double y, double z) {
        double s = -dir;
        return new Vec3(getX() + s * x, getY() + y, getZ() + s * z);
    }

    private static BlockPos at(Vec3 v) {
        return BlockPos.containing(v);
    }

    static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }

    static double ease(double k) {
        return k * k * (3 - 2 * k);
    }
}
