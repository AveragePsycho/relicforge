package com.jams.relicforge.archivist.inside.guardian;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.archivist.beyond.Beyond;
import com.jams.relicforge.archivist.inside.Inside;
import com.jams.relicforge.archivist.inside.InsideCues;
import com.jams.relicforge.core.archivist.inside.Bands;
import com.jams.relicforge.core.archivist.inside.InsideRules;
import com.jams.relicforge.core.archivist.inside.RingPlan;
import com.jams.relicforge.core.archivist.inside.ScriptoriumPlan;
import com.jams.relicforge.core.archivist.inside.guardian.ScrivenerMoves;
import com.jams.relicforge.registry.ModDamageTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.BossEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import static com.jams.relicforge.core.archivist.inside.guardian.ScrivenerMoves.*;

/**
 * Ring 3's guardian (G6A): a giant hand holding a quill, hanging over the guarded inkwell's segment from its sleeve of
 * ink. Its own inkwell stands beside the guarded one (three by three blocks of barrier under the model, so it's solid and
 * can be poured into). Its moves ({@link ScrivenerMoves}), each telegraphed:
 * <ul>
 *   <li>WRITE: a faint guide line shows where (the hand glides there), then the quill draws it across the floor. The nib
 *       strikes whoever it passes over; the line burns (wither, slowness) and every other one rises into a wall of ink
 *       (barrier blocks under the model's wall) for a while. In its second half it writes two at a time.</li>
 *   <li>ERASE: it lays its hand flat over a page near someone (page dust rising off it in warning), then wipes the patch
 *       away for a while. Whoever falls through is spat back up onto the page, hurt.</li>
 *   <li>DIP: every few moves it dips its quill in its inkwell. Pour Font into the well then (use on the well, as at any
 *       inkwell) and at {@link ScrivenerMoves#CHOKE_AT} it CHOKES: it drops the quill and slumps palm up by the well, its
 *       seal open, and hits count in full. Otherwise a hit counts a fifth.</li>
 * </ul>
 * Every block it sets (walls, erased floor, its inkwell's barriers) is remembered with what stood there and put back when
 * it expires, when it dies or is discarded, when the server stops, and on its next load (its save keeps the list). With
 * nobody in its arena for {@link ScrivenerMoves#RESET_T} ticks it goes back to its desk, whole.
 */
public class Scrivener extends Guardian {
    private static final EntityDataAccessor<Integer> MOVE = SynchedEntityData.defineId(Scrivener.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> MOVE_LEN = SynchedEntityData.defineId(Scrivener.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<BlockPos> DESK = SynchedEntityData.defineId(Scrivener.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Float> DESK_YAW = SynchedEntityData.defineId(Scrivener.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> POURED = SynchedEntityData.defineId(Scrivener.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<CompoundTag> LINES = SynchedEntityData.defineId(Scrivener.class, EntityDataSerializers.COMPOUND_TAG);

    /** The live Scriveners on the server (to find whose well is poured into, and to tidy up when it stops). */
    private static final Set<Scrivener> LIVE = Collections.newSetFromMap(new WeakHashMap<>());

    /** How far from its inkwell's middle the guarded inkwell is set down, and the floor's top. */
    static final double DESK_FROM = 6.5;
    static final int FLOOR = RingPlan.FLOOR, STAND = ScriptoriumPlan.STAND;

    // ---- the server's side ------------------------------------------------------------------------------------------
    private int move = IDLE, moveAge, moveLen, seq;
    private int rest = 40, sinceDip, strokesLeft, strokeCount;
    private boolean lastErased;
    /** Its glide into place at the start of a move. */
    private Vec3 glideFrom = Vec3.ZERO, glideTo = Vec3.ZERO;
    private float yawFrom, yawTo;
    private int glideLen;
    /** The stroke it's writing: {x0, z0, x1, z1}; and who its nib has struck this stroke. */
    @Nullable
    private double[] stroke;
    private final Set<UUID> struck = new HashSet<>();
    /** The patch it's wiping: each floor column and its x in its frame (the palm runs down x). */
    private final List<WipeCell> wipe = new ArrayList<>();
    private double[] wipeCorners = new double[8];
    /** Its inkwell (the middle block, at the page's standing height) and how its desk faces; null until set down. */
    @Nullable
    private BlockPos desk;
    private float deskYaw;
    /** Font poured into its well this dip. */
    private double poured;
    /** The lines on the floor. */
    private final List<Line> lines = new ArrayList<>();
    /** Every block it has set, with what stood there before (walls, erased floor, its inkwell's barriers). */
    private final Map<BlockPos, Temp> temps = new LinkedHashMap<>();
    /** Who's in its arena (refreshed every 10 ticks) and how long nobody has been. */
    private final List<ServerPlayer> targets = new ArrayList<>();
    private int alone;
    /** Whether it's whole and at its desk (nothing to reset). */
    private boolean fresh = true;
    /** Its save had blocks to put back: they go back on its first tick. */
    private boolean restoreLoaded;
    /** When each player was last told something (so messages don't spam). */
    private final Map<UUID, Integer> told = new HashMap<>();

    // ---- the client's, for its pose ---------------------------------------------------------------------------------
    private int moveAt;
    private float write, writeO, dip, dipO, erase, eraseO, choke, chokeO;
    /** The lines as last read from their synced tag. */
    @Nullable
    private CompoundTag linesTag;
    @Nullable
    private List<double[]> linesRead;

    record Line(double x0, double z0, double x1, double z1, boolean wall, long risen, long end) {}

    private record WipeCell(BlockPos pos, double mx) {}

    /** A block it set: what stood there, what it put, and until when (game time). */
    private record Temp(BlockState was, BlockState put, long until) {}

    public Scrivener(EntityType<? extends Scrivener> type, Level level) {
        super(type, level);
        setNoGravity(true);
        noPhysics = true;
        // it places and turns itself (see glide); the stock controls would undo that each tick
        moveControl = new MoveControl(this) {
            @Override
            public void tick() {}
        };
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, 0.25)
                .add(Attributes.ATTACK_DAMAGE, 8).add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.FOLLOW_RANGE, 64);
    }

    @Override
    public int ring() {
        return 3;
    }

    @Override
    protected BossEvent.BossBarColor barColor() {
        return BossEvent.BossBarColor.PURPLE;
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(MOVE, IDLE);
        entityData.define(MOVE_LEN, 0);
        entityData.define(DESK, BlockPos.ZERO);
        entityData.define(DESK_YAW, 0f);
        entityData.define(POURED, 0f);
        entityData.define(LINES, new CompoundTag());
    }

    /** Woken at the guarded inkwell: its health by how many are on ring three, its desk set down beside it. */
    @Override
    public void wakeAt(Vec3 battery) {
        super.wakeAt(battery);
        if (level() instanceof ServerLevel level) {
            var hp = getAttribute(Attributes.MAX_HEALTH);
            if (hp != null) hp.setBaseValue(maxHealth(Inside.onRing(level.getServer(), 3).size()));
            setHealth(getMaxHealth());
            chooseDesk(level);
            Vec3 a = deskAnchor();
            moveTo(a.x, a.y, a.z, deskYaw, 0);
            yBodyRot = deskYaw;
            yHeadRot = deskYaw;
        }
    }

    // ---- synced reads -------------------------------------------------------------------------------------------------

    /** What it's doing ({@link ScrivenerMoves#IDLE}...). */
    public int move() {
        return entityData.get(MOVE) & 0xFF;
    }

    public int moveLength() {
        return entityData.get(MOVE_LEN);
    }

    /** Its inkwell's middle block (on the page), or null before it's set down. */
    @Nullable
    public BlockPos desk() {
        BlockPos d = entityData.get(DESK);
        return d.equals(BlockPos.ZERO) ? null : d;
    }

    public float deskYaw() {
        return entityData.get(DESK_YAW);
    }

    /** Font in its well, as a share of what chokes it (0..1). */
    public float pouredShare() {
        return (float) Math.min(1, entityData.get(POURED) / CHOKE_AT);
    }

    /** The lines on the floor, for its renderer: {x0, z0, x1, z1, wall (1/0), risen, end, live (1/0)} each. */
    public List<double[]> lines() {
        CompoundTag tag = entityData.get(LINES);
        if (tag == linesTag && linesRead != null) return linesRead;
        ListTag l = tag.getList("L", Tag.TAG_COMPOUND);
        List<double[]> out = new ArrayList<>(l.size());
        for (int i = 0; i < l.size(); i++) {
            CompoundTag t = l.getCompound(i);
            out.add(new double[] {t.getDouble("x0"), t.getDouble("z0"), t.getDouble("x1"), t.getDouble("z1"), t.getBoolean("w") ? 1 : 0,
                    t.getLong("r"), t.getLong("e"), t.getBoolean("live") ? 1 : 0});
        }
        linesTag = tag;
        linesRead = out;
        return out;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (MOVE.equals(key)) moveAt = tickCount;
    }

    // ---- ticking ----------------------------------------------------------------------------------------------------

    @Override
    protected BodyRotationControl createBodyControl() {
        // its body faces where it turns itself (no lag, no idle drift), on both sides
        return new BodyRotationControl(this) {
            @Override
            public void clientTick() {
                yBodyRot = getYRot();
                yHeadRot = getYRot();
            }
        };
    }

    @Override
    public void tick() {
        setNoGravity(true);
        noPhysics = true;
        super.tick();
        if (level().isClientSide) clientTick();
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public void push(Entity e) {}

    @Override
    protected void pushEntities() {}

    private void clientTick() {
        int m = move();
        float since = tickCount - moveAt;
        writeO = write;
        dipO = dip;
        eraseO = erase;
        chokeO = choke;
        write = m == STROKE ? ScrivenerMoves.write(since) : easeBack(write);
        if (m == DIP) dip = ScrivenerMoves.dip(since);
        else if (m == CHOKE && ScrivenerMoves.choke(m, since) < 0.5f && dip < 1) {
            // held where it was until the slump covers it
        } else dip = easeBack(dip);
        erase = m == WIPE_UP || m == WIPE ? ScrivenerMoves.erase(m, since, moveLength()) : easeBack(erase);
        choke = ScrivenerMoves.choke(m, since);
    }

    /** A pose input after its move: from 1 on to 2 (the model eases the hand back to poise), then 0; cut short, down quickly. */
    private static float easeBack(float v) {
        if (v <= 0) return 0;
        if (v >= 0.9f) {
            v = Math.max(1, v) + 1f / EASE_BACK_T;
            return v >= 2 ? 0 : v;
        }
        return Math.max(0, v - 0.1f);
    }

    // poses for the renderer
    public float write(float p) { return lerpPose(writeO, write, p); }
    public float dip(float p) { return lerpPose(dipO, dip, p); }
    public float erase(float p) { return lerpPose(eraseO, erase, p); }
    public float choke(float p) { return chokeO + (choke - chokeO) * p; }
    /** Ticks (with the partial tick) since its move changed, on the client. */
    public float sinceMove(float p) { return tickCount - moveAt + p; }

    /** Between two pose inputs (a wrap from 2 back to 0 isn't smoothed: both are the rest pose). */
    private static float lerpPose(float o, float v, float p) {
        if (v < o - 0.5f) return v;
        return o + (v - o) * p;
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (!(level() instanceof ServerLevel level) || isDeadOrDying()) return;
        LIVE.add(this);
        setDeltaMovement(Vec3.ZERO);
        if (restoreLoaded) {
            restoreLoaded = false;
            restoreAll(level);
        }
        if (desk == null) {
            chooseDesk(level);
            Vec3 a = deskAnchor();
            setPos(a.x, a.y, a.z);
            setYRot(deskYaw);
        }
        long now = level.getGameTime();
        if (tickCount % 10 == 0) refreshTargets(level);
        if (tickCount % 5 == 0) expire(level, now);
        if (tickCount % 40 == 0) keepDesk(level);
        if (targets.isEmpty()) {
            if (++alone >= RESET_T && !fresh) reset(level);
        } else {
            alone = 0;
        }
        catchFallers(level);
        lineHazards(level, now);
        moveAge++;
        glide();
        boolean second = secondHalf(getHealth() / getMaxHealth());
        switch (move) {
            case IDLE -> idle(level, second);
            case AIM -> aim(level);
            case STROKE -> stroke(level, now, second);
            case WIPE_UP -> wipeUp(level);
            case WIPE -> wipe(level, now, second);
            case DIP -> dip(level, second);
            case CHOKE -> choke(level);
            case RECOVER -> {
                if (moveAge >= moveLen) {
                    sinceDip = 0;
                    setPoured(0);
                    toIdle(second);
                }
            }
            default -> toIdle(second);
        }
    }

    private void setMove(int m, int len) {
        move = m;
        moveAge = 0;
        moveLen = len;
        seq = (seq + 1) & 0xFFFF;
        entityData.set(MOVE, m | seq << 8);
        entityData.set(MOVE_LEN, len);
        if (m != IDLE) fresh = false;
    }

    private void toIdle(boolean second) {
        setMove(IDLE, 0);
        rest = ScrivenerMoves.rest(second);
    }

    /** Glides from where it is to (to) facing {@code yaw} over the first ticks of the move. */
    private void glideTo(Vec3 to, float yaw, int len) {
        glideFrom = position();
        glideTo = to;
        yawFrom = getYRot();
        yawTo = yaw;
        glideLen = Math.max(1, Math.min(GLIDE_T, len));
    }

    private void glide() {
        if (glideLen <= 0) return;
        double k = ease(Math.min(1, moveAge / (double) glideLen));
        Vec3 at = glideFrom.lerp(glideTo, k);
        setPos(at.x, at.y, at.z);
        float y = (float) turnToward(yawFrom, yawTo, k);
        setYRot(y);
        yBodyRot = y;
        yHeadRot = y;
        if (moveAge >= glideLen) glideLen = 0;
    }

    private void refreshTargets(ServerLevel level) {
        targets.clear();
        Vec3 c = home != null ? home : position();
        double r = arena() + 4;
        for (ServerPlayer p : level.players()) {
            if (!p.isAlive() || p.isSpectator() || p.isCreative()) continue;
            if (p.position().distanceToSqr(c) < r * r && Math.abs(p.getY() - c.y) < 16) targets.add(p);
        }
    }

    @Nullable
    private ServerPlayer randomTarget() {
        targets.removeIf(p -> !p.isAlive() || p.isRemoved());
        return targets.isEmpty() ? null : targets.get(random.nextInt(targets.size()));
    }

    // ---- the moves --------------------------------------------------------------------------------------------------

    private void idle(ServerLevel level, boolean second) {
        if (rest > 0) {
            rest--;
            return;
        }
        ServerPlayer t = randomTarget();
        if (t == null) return;
        int next = ScrivenerMoves.pick(sinceDip, lastErased, random.nextDouble());
        if (next == DIP) {
            startDip(level, second);
        } else if (next == WIPE_UP && startWipe(level, t, second)) {
            lastErased = true;
        } else {
            strokesLeft = strokes(second);
            startStroke(level, t, second);
            lastErased = false;
        }
    }

    private void startStroke(ServerLevel level, ServerPlayer t, boolean second) {
        Vec3 h = home != null ? home : position();
        double turn = (random.nextDouble() - 0.5) * 1.2, slide = (random.nextDouble() - 0.5) * 4;
        double[] l = lineAcross(h.x, h.z, arena() - 2, t.getX(), t.getZ(), turn, slide);
        stroke = l;
        float yaw = (float) strokeYaw(l[2] - l[0], l[3] - l[1]);
        double[] a = anchorForStroke(l[0], l[1], yaw);
        int len = windup(AIM_T, second);
        setMove(AIM, len);
        glideTo(new Vec3(a[0], STAND, a[1]), yaw, len);
        struck.clear();
        syncLines(level.getGameTime());
        level.playSound(null, BlockPos.containing(t.position()), SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 2f, 0.5f);
        level.playSound(null, blockPosition(), SoundEvents.INK_SAC_USE, SoundSource.HOSTILE, 2f, 0.6f);
    }

    private void aim(ServerLevel level) {
        if (stroke == null) {
            toIdle(false);
            return;
        }
        if (moveAge % 3 == 1) ScrivenerCues.guide(level, stroke, STAND, moveAge / (float) Math.max(1, moveLen));
        if (moveAge >= moveLen) {
            setMove(STROKE, STROKE_T);
            syncLines(level.getGameTime());
            level.playSound(null, blockPosition(), SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.HOSTILE, 2f, 0.5f);
        }
    }

    private void stroke(ServerLevel level, long now, boolean second) {
        double[] l = stroke;
        if (l == null) {
            toIdle(second);
            return;
        }
        double k = drawn(moveAge);
        double nx = l[0] + (l[2] - l[0]) * k, nz = l[1] + (l[3] - l[1]) * k;
        if (k > 0 && k < 1) {
            if (moveAge % 2 == 0) ScrivenerCues.spatter(level, new Vec3(nx, STAND + 0.1, nz));
            if (moveAge % 6 == 0) level.playSound(null, BlockPos.containing(nx, STAND, nz), SoundEvents.VILLAGER_WORK_CARTOGRAPHER, SoundSource.HOSTILE, 1.6f, 0.5f);
            for (ServerPlayer p : targets) {
                if (struck.contains(p.getUUID()) || !p.isAlive()) continue;
                if (Math.hypot(p.getX() - nx, p.getZ() - nz) > NIB_R || p.getY() < STAND - 0.5 || p.getY() > STAND + 3) continue;
                struck.add(p.getUUID());
                if (p.hurt(damageSources().mobAttack(this), NIB_HIT)) {
                    double dx = p.getX() - nx, dz = p.getZ() - nz, d = Math.max(0.1, Math.hypot(dx, dz));
                    p.push(dx / d * 0.6, 0.35, dz / d * 0.6);
                    p.hurtMarked = true;
                    ScrivenerCues.hit(level, p.position().add(0, 0.8, 0));
                    level.playSound(null, p.blockPosition(), SoundEvents.TRIDENT_HIT, SoundSource.HOSTILE, 1.5f, 0.6f);
                }
            }
        }
        if (moveAge < moveLen) return;
        // written: it burns, or rises into a wall
        boolean wall = ScrivenerMoves.wall(strokeCount++);
        Line done = new Line(l[0], l[1], l[2], l[3], wall, now, now + (wall ? WALL_LIFE : STRIPE_LIFE));
        if (wall) raiseWall(level, done);
        lines.add(done);
        stroke = null;
        syncLines(now);
        if (--strokesLeft > 0) {
            ServerPlayer t = randomTarget();
            if (t != null) {
                startStroke(level, t, second);
                return;
            }
        }
        sinceDip++;
        toIdle(second);
    }

    /** A written line stands up into a wall of ink: barriers where it runs over the page (whoever's in the way is shoved aside). */
    private void raiseWall(ServerLevel level, Line l) {
        Set<BlockPos> cells = new java.util.LinkedHashSet<>();
        double len = Math.hypot(l.x1 - l.x0, l.z1 - l.z0);
        int n = (int) Math.ceil(len / 0.25);
        for (int i = 0; i <= n; i++) {
            double k = i / (double) n;
            cells.add(BlockPos.containing(l.x0 + (l.x1 - l.x0) * k, STAND, l.z0 + (l.z1 - l.z0) * k));
        }
        // shove aside whoever stands on it, to their own side
        double dx = (l.x1 - l.x0) / len, dz = (l.z1 - l.z0) / len;
        for (ServerPlayer p : targets) {
            double d = toSegment(p.getX(), p.getZ(), l.x0, l.z0, l.x1, l.z1);
            if (d > 1.3 || p.getY() < STAND - 0.5 || p.getY() > STAND + WALL_H + 0.5) continue;
            double side = (p.getX() - l.x0) * -dz + (p.getZ() - l.z0) * dx;
            double s = side >= 0 ? 1 : -1, by = 1.6 - d;
            p.teleportTo(p.getX() - dz * s * by, p.getY(), p.getZ() + dx * s * by);
        }
        for (BlockPos c : cells) {
            if (!solid(level, c.below()) || nearInkwells(c.getX() + 0.5, c.getZ() + 0.5, 0.6)) continue;
            for (int y = 0; y < WALL_H; y++) place(level, c.above(y), Blocks.BARRIER.defaultBlockState(), l.end);
        }
        ScrivenerCues.wallRise(level, l);
        level.playSound(null, BlockPos.containing((l.x0 + l.x1) / 2, STAND, (l.z0 + l.z1) / 2), SoundEvents.SCULK_BLOCK_SPREAD, SoundSource.HOSTILE, 2.5f, 0.5f);
        level.playSound(null, BlockPos.containing((l.x0 + l.x1) / 2, STAND, (l.z0 + l.z1) / 2), SoundEvents.DEEPSLATE_PLACE, SoundSource.HOSTILE, 2f, 0.6f);
    }

    /** It lays its hand flat over a patch of page round {@code t}; false if there's too little page there to wipe. */
    private boolean startWipe(ServerLevel level, ServerPlayer t, boolean second) {
        Vec3 h = home != null ? home : position();
        double fx = t.getX() - h.x, fz = t.getZ() - h.z;
        float yaw = Math.hypot(fx, fz) < 1 ? random.nextFloat() * 360 : (float) facingYaw(fx, fz);
        double[] a = anchorForWipe(t.getX(), t.getZ(), yaw);
        wipe.clear();
        long now = level.getGameTime();
        int bx = (int) Math.floor(t.getX()), bz = (int) Math.floor(t.getZ());
        for (int x = bx - 7; x <= bx + 7; x++) {
            for (int z = bz - 7; z <= bz + 7; z++) {
                double[] mm = toModel(yaw, x + 0.5 - a[0], z + 0.5 - a[1]);
                if (!inWipe(mm[0], mm[1])) continue;
                BlockPos f = new BlockPos(x, FLOOR, z);
                if (!erasable(level, f)) continue;
                wipe.add(new WipeCell(f, mm[0]));
            }
        }
        if (wipe.size() < 8) {
            wipe.clear();
            return false;
        }
        double[][] corner = {{ERASE_X0, ERASE_Z0}, {ERASE_X1, ERASE_Z0}, {ERASE_X1, ERASE_Z1}, {ERASE_X0, ERASE_Z1}};
        for (int i = 0; i < 4; i++) {
            double[] w = toWorld(yaw, corner[i][0], corner[i][1]);
            wipeCorners[i * 2] = a[0] + w[0];
            wipeCorners[i * 2 + 1] = a[1] + w[1];
        }
        int len = windup(WIPE_UP_T, second);
        setMove(WIPE_UP, len);
        glideTo(new Vec3(a[0], STAND, a[1]), yaw, len);
        for (ServerPlayer p : targets) tell(p, "message.relicforge.inside.scrivener_erasing", 0);
        level.playSound(null, t.blockPosition(), SoundEvents.BOOK_PUT, SoundSource.HOSTILE, 2.5f, 0.4f);
        level.playSound(null, blockPosition(), SoundEvents.BRUSH_GENERIC, SoundSource.HOSTILE, 2f, 0.5f);
        return true;
    }

    private void wipeUp(ServerLevel level) {
        if (moveAge % 4 == 1) ScrivenerCues.eraseTell(level, wipeCorners, STAND, moveAge / (float) Math.max(1, moveLen));
        if (moveAge >= moveLen) {
            setMove(WIPE, WIPE_T);
            level.playSound(null, blockPosition(), SoundEvents.BRUSH_SAND, SoundSource.HOSTILE, 3f, 0.5f);
        }
    }

    private void wipe(ServerLevel level, long now, boolean second) {
        double palm = ScrivenerMoves.palm(moveAge);
        boolean any = false;
        for (Iterator<WipeCell> it = wipe.iterator(); it.hasNext(); ) {
            WipeCell c = it.next();
            if (c.mx < palm - 0.4) continue;
            it.remove();
            if (eraseColumn(level, c.pos, now + ERASED_T)) any = true;
        }
        if (moveAge % 2 == 0) {
            double[] w = toWorld(getYRot(), palm, (ERASE_Z0 + ERASE_Z1) / 2);
            ScrivenerCues.wipeDust(level, new Vec3(getX() + w[0], STAND + 0.2, getZ() + w[1]), getYRot());
        }
        if (any && moveAge % 4 == 0) level.playSound(null, blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 1.5f, 0.4f);
        if (moveAge < moveLen) return;
        // anything the palm didn't reach (a short wipe) goes too
        for (WipeCell c : wipe) eraseColumn(level, c.pos, now + ERASED_T);
        wipe.clear();
        sinceDip++;
        toIdle(second);
    }

    private void startDip(ServerLevel level, boolean second) {
        setMove(DIP, DIP_T);
        setPoured(0);
        Vec3 a = deskAnchor();
        glideTo(a, deskYaw, GLIDE_T);
        for (ServerPlayer p : targets) tell(p, "message.relicforge.inside.scrivener_dips", 0);
        level.playSound(null, desk != null ? desk : blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 2f, 0.7f);
    }

    private void dip(ServerLevel level, boolean second) {
        Vec3 well = wellMouth();
        if (moveAge == Math.round(DIP_T * 0.42f)) {
            ScrivenerCues.dipSplash(level, well);
            level.playSound(null, BlockPos.containing(well), SoundEvents.BUCKET_FILL, SoundSource.HOSTILE, 2f, 0.5f);
        }
        if (moveAge == Math.round(DIP_T * POUR_FROM)) ScrivenerCues.wellOpen(level, well);
        if (poured > 0 && moveAge % 4 == 0) ScrivenerCues.fontIn(level, well, pouredShare());
        if (moveAge < moveLen) return;
        sinceDip = 0;
        setPoured(0);
        level.playSound(null, BlockPos.containing(well), SoundEvents.BUCKET_EMPTY, SoundSource.HOSTILE, 1.5f, 0.6f);
        toIdle(second);
    }

    /** Font poured into its well while it dips: it chokes. */
    private void startChoke(ServerLevel level) {
        setMove(CHOKE, CHOKE_T);
        Vec3 well = wellMouth();
        ScrivenerCues.chokeBurst(level, well);
        level.playSound(null, BlockPos.containing(well), SoundEvents.PLAYER_HURT_DROWN, SoundSource.HOSTILE, 3f, 0.4f);
        level.playSound(null, BlockPos.containing(well), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 2.5f, 1.4f);
        level.playSound(null, BlockPos.containing(well), SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.HOSTILE, 2f, 0.5f);
        for (ServerPlayer p : targets) tell(p, "message.relicforge.inside.scrivener_chokes", 0);
    }

    private void choke(ServerLevel level) {
        if (moveAge % 4 == 0) ScrivenerCues.fontIn(level, wellMouth(), 1);
        if (moveAge % 6 == 0 && moveAge > 20) ScrivenerCues.seal(level, sealAt());
        if (moveAge % 20 == 10) level.playSound(null, blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 1.5f, 0.3f);
        if (moveAge >= moveLen) {
            setMove(RECOVER, RECOVER_T);
            level.playSound(null, blockPosition(), SoundEvents.BOOK_PUT, SoundSource.HOSTILE, 2f, 0.5f);
        }
    }

    // ---- pouring into its well --------------------------------------------------------------------------------------

    /** Whether {@code pos} is part of its inkwell (its blocks or the page under it). */
    boolean isWell(BlockPos pos) {
        BlockPos d = desk;
        return d != null && Math.abs(pos.getX() - d.getX()) <= 1 && Math.abs(pos.getZ() - d.getZ()) <= 1 && pos.getY() >= FLOOR && pos.getY() <= STAND + 2;
    }

    /** {@code p} pours into its well (at {@code pos}). */
    void pour(ServerPlayer p, BlockPos pos) {
        if (!(level() instanceof ServerLevel level)) return;
        if (move != DIP || !pouring(moveAge)) {
            tell(p, move == CHOKE ? "message.relicforge.inside.scrivener_choking" : "message.relicforge.inside.scrivener_dry", 30);
            return;
        }
        double have = Beyond.share(level.getServer(), p.getUUID());
        if (have <= 1e-6) {
            tell(p, "message.relicforge.inside.no_font", 10);
            return;
        }
        double used = Beyond.spendShare(p, Math.min(have, InsideRules.POUR));
        if (used <= 0) return;
        setPoured(poured + used);
        Vec3 from = p.getEyePosition().add(p.getLookAngle().scale(0.6)).add(0, -0.35, 0);
        InsideCues.pourBeam(level, from, wellMouth());
        if (level.getGameTime() % 8 < 4) level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8f, 1.6f);
        p.displayClientMessage(Component.translatable("message.relicforge.inside.scrivener_poured", Math.round(100 * pouredShare())), true);
        if (poured >= CHOKE_AT - 1e-6) startChoke(level);
    }

    private void setPoured(double v) {
        poured = v;
        entityData.set(POURED, (float) v);
    }

    // ---- hurt -------------------------------------------------------------------------------------------------------

    @Override
    public boolean hurt(DamageSource src, float amount) {
        if (level().isClientSide || src.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurt(src, amount);
        boolean open = move == CHOKE;
        if (!open && src.getEntity() instanceof ServerPlayer p) tell(p, "message.relicforge.inside.scrivener_turns", 120);
        return super.hurt(src, taken(amount, open));
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource src) {
        return SoundEvents.BOOK_PUT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ITEM_BREAK;
    }

    @Override
    protected float getSoundVolume() {
        return 2.5f;
    }

    @Override
    public float getVoicePitch() {
        return 0.5f + random.nextFloat() * 0.1f;
    }

    @Override
    public void die(DamageSource cause) {
        if (level() instanceof ServerLevel level) {
            restoreAll(level);
            lines.clear();
            stroke = null;
            syncLines(level.getGameTime());
        }
        super.die(cause);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (level() instanceof ServerLevel level && reason.shouldDestroy()) restoreAll(level);
        if (!level().isClientSide) LIVE.remove(this);
        super.remove(reason);
    }

    // ---- the floor: lines burning, fallers spat back -----------------------------------------------------------------

    private void lineHazards(ServerLevel level, long now) {
        boolean changed = false;
        for (Iterator<Line> it = lines.iterator(); it.hasNext(); ) {
            Line l = it.next();
            if (now < l.end) continue;
            it.remove();
            changed = true;
            if (l.wall) {
                ScrivenerCues.wallFall(level, l);
                level.playSound(null, BlockPos.containing((l.x0 + l.x1) / 2, STAND, (l.z0 + l.z1) / 2), SoundEvents.SCULK_BLOCK_BREAK, SoundSource.HOSTILE, 2f, 0.5f);
            }
        }
        if (changed) syncLines(now);
        if (tickCount % 6 == 0) for (Line l : lines) ScrivenerCues.burn(level, l, STAND, l.wall);
        if (tickCount % 20 != 0) return;
        double[] live = null;
        if (move == STROKE && stroke != null) {
            double k = drawn(moveAge);
            if (k > 0.05) live = new double[] {stroke[0], stroke[1], stroke[0] + (stroke[2] - stroke[0]) * k, stroke[1] + (stroke[3] - stroke[1]) * k};
        }
        if (lines.isEmpty() && live == null) return;
        for (ServerPlayer p : targets) {
            if (!p.isAlive() || p.getY() < STAND - 0.5 || p.getY() > STAND + 1.5) continue;
            boolean on = live != null && toSegment(p.getX(), p.getZ(), live[0], live[1], live[2], live[3]) < ON_LINE;
            for (Line l : lines) if (!on && toSegment(p.getX(), p.getZ(), l.x0, l.z0, l.x1, l.z1) < ON_LINE) on = true;
            if (!on) continue;
            if (p.hurt(ModDamageTypes.source(level, ModDamageTypes.CORROSIVE, this), BURN)) {
                p.addEffect(new MobEffectInstance(MobEffects.WITHER, BURN_WITHER, 0, false, true, true));
                p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, BURN_SLOW, 1, false, true, true));
                tell(p, "message.relicforge.inside.scrivener_burns", 100);
                level.playSound(null, p.blockPosition(), SoundEvents.FIRECHARGE_USE, SoundSource.HOSTILE, 0.8f, 1.6f);
            }
        }
    }

    /** Whoever has fallen through an erased patch is spat back up onto the page beside it, hurt. */
    private void catchFallers(ServerLevel level) {
        if (temps.isEmpty()) return;
        for (ServerPlayer p : targets) {
            if (!p.isAlive() || p.getY() >= FLOOR - 0.5 || p.getY() < FLOOR - 18) continue;
            AABB b = p.getBoundingBox();
            boolean hole = false;
            for (double x : new double[] {b.minX, b.maxX}) {
                for (double z : new double[] {b.minZ, b.maxZ}) {
                    Temp t = temps.get(BlockPos.containing(x, FLOOR, z));
                    if (t != null && t.put.isAir()) hole = true;
                }
            }
            if (hole) spit(level, p);
        }
    }

    private void spit(ServerLevel level, ServerPlayer p) {
        BlockPos at = standNear(level, p.getX(), p.getZ());
        p.teleportTo(at.getX() + 0.5, STAND, at.getZ() + 0.5);
        p.setDeltaMovement(0, 0.3, 0);
        p.hurtMarked = true;
        p.resetFallDistance();
        p.hurt(ModDamageTypes.source(level, ModDamageTypes.CORROSIVE, this), SPAT);
        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 1, false, true, true));
        ScrivenerCues.spat(level, new Vec3(at.getX() + 0.5, STAND, at.getZ() + 0.5));
        level.playSound(null, at, SoundEvents.SQUID_SQUIRT, SoundSource.HOSTILE, 1.5f, 0.6f);
        p.displayClientMessage(Component.translatable("message.relicforge.inside.scrivener_spat"), true);
    }

    /** The nearest standable page block to (x, z): solid page, room over it, not erased. */
    private BlockPos standNear(ServerLevel level, double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        for (int r = 1; r <= 14; r++) {
            BlockPos best = null;
            double bestD = Double.MAX_VALUE;
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    BlockPos f = new BlockPos(bx + dx, FLOOR, bz + dz);
                    if (!solid(level, f) || !level.getBlockState(f.above()).isAir() || !level.getBlockState(f.above(2)).isAir()) continue;
                    double d = dx * dx + dz * dz;
                    if (d < bestD) {
                        bestD = d;
                        best = f;
                    }
                }
            }
            if (best != null) return best;
        }
        Vec3 h = home != null ? home : position();
        return BlockPos.containing(h.x + 4, FLOOR, h.z);
    }

    // ---- its blocks -------------------------------------------------------------------------------------------------

    private boolean solid(ServerLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return !s.isAir() && !s.getCollisionShape(level, pos).isEmpty();
    }

    /** A plain page column at floor {@code f}: page under, room over, nothing of ours or the inkwells' there. */
    private boolean erasable(ServerLevel level, BlockPos f) {
        if (temps.containsKey(f) || temps.containsKey(f.above())) return false;
        if (nearInkwells(f.getX() + 0.5, f.getZ() + 0.5, 1.2)) return false;
        BlockState s = level.getBlockState(f);
        if (s.isAir() || s.is(Blocks.BARRIER) || !solid(level, f)) return false;
        return level.getBlockState(f.above()).isAir();
    }

    /** Whether (x, z) is within {@code pad} of the guarded inkwell or its own. */
    private boolean nearInkwells(double x, double z, double pad) {
        if (home != null && Math.hypot(x - home.x, z - home.z) < ScriptoriumPlan.INKWELL_R + 1.0 + pad) return true;
        BlockPos d = desk;
        return d != null && Math.abs(x - d.getX() - 0.5) < 1.5 + pad && Math.abs(z - d.getZ() - 0.5) < 1.5 + pad;
    }

    /** Erases a page column (its face and the block under it) until {@code until}; true if anything went. */
    private boolean eraseColumn(ServerLevel level, BlockPos f, long until) {
        boolean any = false;
        for (int y = 0; y >= -1; y--) {
            BlockPos at = f.above(y);
            BlockState s = level.getBlockState(at);
            if (s.isAir() || s.is(Blocks.BARRIER) || temps.containsKey(at)) continue;
            temps.put(at.immutable(), new Temp(s, Blocks.AIR.defaultBlockState(), until));
            level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
            any = true;
        }
        return any;
    }

    /** Sets {@code state} at {@code pos} (only into air, never into a player) until {@code until}. */
    private boolean place(ServerLevel level, BlockPos pos, BlockState state, long until) {
        BlockState s = level.getBlockState(pos);
        if (!s.isAir() || temps.containsKey(pos)) return false;
        AABB box = new AABB(pos);
        for (ServerPlayer p : level.players()) if (p.getBoundingBox().intersects(box)) return false;
        temps.put(pos.immutable(), new Temp(s, state, until));
        level.setBlock(pos, state, 3);
        return true;
    }

    /** Puts back what stood at {@code pos}, if what's there is still what it set. */
    private void restore(ServerLevel level, BlockPos pos, Temp t) {
        if (level.getBlockState(pos) == t.put) level.setBlock(pos, t.was, 3);
    }

    /** Blocks whose time is up go back (an erased patch written back in, a wall dissolving). */
    private void expire(ServerLevel level, long now) {
        if (temps.isEmpty()) return;
        List<BlockPos> back = new ArrayList<>();
        for (Iterator<Map.Entry<BlockPos, Temp>> it = temps.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<BlockPos, Temp> e = it.next();
            Temp t = e.getValue();
            if (now < t.until || !level.isLoaded(e.getKey())) continue;
            if (t.put.isAir()) {
                // nobody left inside the page as it's written back
                AABB box = new AABB(e.getKey());
                boolean blocked = false;
                for (ServerPlayer p : targets) if (p.getBoundingBox().intersects(box)) blocked = true;
                if (blocked) continue;
                if (e.getKey().getY() == FLOOR) back.add(e.getKey());
            }
            restore(level, e.getKey(), t);
            it.remove();
        }
        if (!back.isEmpty()) {
            ScrivenerCues.rewrite(level, back, STAND);
            level.playSound(null, back.get(0), SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 1.5f, 0.8f);
        }
    }

    /** Everything it set goes back, now (it died, was discarded, the server stops, or it reloaded). */
    void restoreAll(ServerLevel level) {
        for (Map.Entry<BlockPos, Temp> e : temps.entrySet()) restore(level, e.getKey(), e.getValue());
        temps.clear();
        wipe.clear();
    }

    /** It goes back to its desk, whole: nobody has been in its arena for a while. */
    private void reset(ServerLevel level) {
        restoreAll(level);
        lines.clear();
        stroke = null;
        syncLines(level.getGameTime());
        setHealth(getMaxHealth());
        setPoured(0);
        sinceDip = 0;
        strokeCount = 0;
        lastErased = false;
        Vec3 a = deskAnchor();
        moveTo(a.x, a.y, a.z, deskYaw, 0);
        glideLen = 0;
        setMove(IDLE, 0);
        rest = 40;
        fresh = true;
        keepDesk(level);
    }

    // ---- its desk ---------------------------------------------------------------------------------------------------

    /** Where its inkwell goes: beside the guarded one, on whole page, facing it. */
    private void chooseDesk(ServerLevel level) {
        Vec3 h = home != null ? home : position();
        BlockPos pick = null;
        for (int k = 0; k < 8 && pick == null; k++) {
            double a = Math.PI / 4 * k + Math.PI / 8;
            BlockPos c = BlockPos.containing(h.x + Math.cos(a) * DESK_FROM, STAND, h.z + Math.sin(a) * DESK_FROM);
            boolean ok = true;
            for (int dx = -1; dx <= 1 && ok; dx++) {
                for (int dz = -1; dz <= 1 && ok; dz++) {
                    BlockPos q = c.offset(dx, 0, dz);
                    if (!solid(level, q.below()) || !level.getBlockState(q).isAir() || !level.getBlockState(q.above()).isAir()) ok = false;
                }
            }
            if (ok) pick = c;
        }
        if (pick == null) pick = BlockPos.containing(h.x + DESK_FROM, STAND, h.z);
        desk = pick;
        double fx = h.x - (pick.getX() + 0.5), fz = h.z - (pick.getZ() + 0.5);
        deskYaw = (float) facingYaw(fx, fz);
        entityData.set(DESK, pick);
        entityData.set(DESK_YAW, deskYaw);
        keepDesk(level);
    }

    /** Its inkwell's barriers stand (a redraw of the ring may have cleared them). */
    private void keepDesk(ServerLevel level) {
        BlockPos d = desk;
        if (d == null) return;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int y = 0; y < 2; y++) {
                    BlockPos q = d.offset(dx, y, dz);
                    Temp t = temps.get(q);
                    if (t != null && level.getBlockState(q) != t.put) temps.remove(q);
                    if (!temps.containsKey(q)) place(level, q, Blocks.BARRIER.defaultBlockState(), Long.MAX_VALUE);
                }
            }
        }
    }

    /** Where its anchor stands at its desk. */
    Vec3 deskAnchor() {
        BlockPos d = desk;
        if (d == null) return position();
        double[] a = anchorForWell(d.getX() + 0.5, d.getZ() + 0.5, deskYaw);
        return new Vec3(a[0], STAND, a[1]);
    }

    /** Its well's mouth in the world. */
    Vec3 wellMouth() {
        BlockPos d = desk;
        if (d == null) return position();
        return new Vec3(d.getX() + 0.5, STAND + 2.4, d.getZ() + 0.5);
    }

    /** Its seal (on its palm) where it slumps choking. */
    Vec3 sealAt() {
        double[] w = toWorld(getYRot(), SLUMP_X, SLUMP_Z);
        return new Vec3(getX() + w[0], getY() + SLUMP_Y + 0.4, getZ() + w[1]);
    }

    // ---- telling, syncing, saving -----------------------------------------------------------------------------------

    private void tell(ServerPlayer p, String key, int every) {
        Integer last = told.get(p.getUUID());
        if (every > 0 && last != null && tickCount - last < every) return;
        told.put(p.getUUID(), tickCount);
        p.displayClientMessage(Component.translatable(key), true);
    }

    private void syncLines(long now) {
        ListTag l = new ListTag();
        for (Line x : lines) l.add(lineTag(x.x0, x.z0, x.x1, x.z1, x.wall, x.risen, x.end, false));
        if (stroke != null) l.add(lineTag(stroke[0], stroke[1], stroke[2], stroke[3], false, now, Long.MAX_VALUE, true));
        CompoundTag t = new CompoundTag();
        t.put("L", l);
        entityData.set(LINES, t);
    }

    private static CompoundTag lineTag(double x0, double z0, double x1, double z1, boolean wall, long risen, long end, boolean live) {
        CompoundTag t = new CompoundTag();
        t.putDouble("x0", x0);
        t.putDouble("z0", z0);
        t.putDouble("x1", x1);
        t.putDouble("z1", z1);
        t.putBoolean("w", wall);
        t.putLong("r", risen);
        t.putLong("e", end);
        t.putBoolean("live", live);
        return t;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag t) {
        super.addAdditionalSaveData(t);
        if (desk != null) {
            t.putLong("Desk", desk.asLong());
            t.putFloat("DeskYaw", deskYaw);
        }
        ListTag l = new ListTag();
        for (Map.Entry<BlockPos, Temp> e : temps.entrySet()) {
            CompoundTag c = new CompoundTag();
            c.putLong("P", e.getKey().asLong());
            c.put("Was", NbtUtils.writeBlockState(e.getValue().was));
            c.put("Put", NbtUtils.writeBlockState(e.getValue().put));
            l.add(c);
        }
        t.put("Temps", l);
        t.putInt("SinceDip", sinceDip);
        t.putInt("Strokes", strokeCount);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag t) {
        super.readAdditionalSaveData(t);
        if (t.contains("Desk")) {
            desk = BlockPos.of(t.getLong("Desk"));
            deskYaw = t.getFloat("DeskYaw");
            entityData.set(DESK, desk);
            entityData.set(DESK_YAW, deskYaw);
        }
        temps.clear();
        ListTag l = t.getList("Temps", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) {
            CompoundTag c = l.getCompound(i);
            temps.put(BlockPos.of(c.getLong("P")), new Temp(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), c.getCompound("Was")),
                    NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), c.getCompound("Put")), 0));
        }
        // whatever it had set goes back as it loads; its inkwell's barriers are set again on its next look
        restoreLoaded = !temps.isEmpty();
        sinceDip = t.getInt("SinceDip");
        strokeCount = t.getInt("Strokes");
    }

    // ---- events -----------------------------------------------------------------------------------------------------

    @Mod.EventBusSubscriber(modid = RelicForge.MODID)
    public static final class Events {
        private Events() {}

        /** Use on its inkwell: the Font goes into its well (before the ring's own pouring sees it). */
        @SubscribeEvent(priority = EventPriority.HIGH)
        public static void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
            if (!(event.getEntity() instanceof ServerPlayer p) || event.getHand() != InteractionHand.MAIN_HAND || p.isSpectator() || p.isShiftKeyDown()) return;
            if (!Inside.in(p.level()) || Bands.ring(event.getPos().getZ() + 0.5) != 3) return;
            ItemStack held = p.getMainHandItem();
            if (!held.isEmpty() && held.getItem() instanceof BlockItem) return;
            for (Scrivener s : new ArrayList<>(LIVE)) {
                if (s.level() != p.level() || !s.isAlive() || !s.isWell(event.getPos())) continue;
                s.pour(p, event.getPos());
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
                return;
            }
        }

        /** The server stops: every block a Scrivener set goes back before the world is saved. */
        @SubscribeEvent
        public static void onStopping(ServerStoppingEvent event) {
            for (Scrivener s : new ArrayList<>(LIVE)) if (s.level() instanceof ServerLevel level) s.restoreAll(level);
            LIVE.clear();
        }
    }
}
