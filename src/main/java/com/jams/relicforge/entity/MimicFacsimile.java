package com.jams.relicforge.entity;

import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyTraits;
import com.jams.relicforge.core.facsimile.Disguise;
import com.jams.relicforge.core.facsimile.Surroundings;
import com.jams.relicforge.registry.ModEntities;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Mimic Facsimile: a Facsimile trying to be a thing, and getting it slightly wrong. It sits
 * still as a few real-looking blocks (an ore seam in a nook, a door in a doorway, a pillar among
 * pillars, the wall carrying on across a gap, a seat or a barrel against a wall, a young tree
 * among trees), copied from what's around it
 * (core.facsimile.Disguise). Each disguise has one flaw, and you can't target it the way you would
 * a block: looking at it draws no block outline.
 *
 * <ul>
 *   <li>Disguised, it is solid like a block (you can stand on it, bump into it) and makes no
 *       sound, casts no shadow and shows no name.</li>
 *   <li>It comes out when its prey gets within {@link #NEAR} blocks, or turns its back on it
 *       within {@link #BEHIND}, uses it (opens the door), or hits it (mining it is hitting it). The
 *       blocks crack apart and the body unfolds out of them; its first blow is an ambush.</li>
 *   <li>Once nothing has hunted it for a while, it finds a new spot out of sight and settles into
 *       it again. It spawns already settled.</li>
 *   <li>Out and about, its skin takes on the block it's pressed closest against, like a chameleon:
 *       it comes in while it keeps still and thins to a shimmer while it moves (MimicCamoLayer). Its
 *       eyes, mouths and teeth don't change.</li>
 * </ul>
 */
public class MimicFacsimile extends Facsimile {
    private static final EntityDataAccessor<String> DISGUISE = SynchedEntityData.defineId(MimicFacsimile.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> REVEALING = SynchedEntityData.defineId(MimicFacsimile.class, EntityDataSerializers.BOOLEAN);
    /** Out of its disguise, the block its skin takes on (core.facsimile.Disguise#camo), or "" before it has looked. */
    private static final EntityDataAccessor<String> CAMO = SynchedEntityData.defineId(MimicFacsimile.class, EntityDataSerializers.STRING);

    /** What it can pretend to be: every form the picker knows (ore, door, pillar, wall, chair, barrel, tree). */
    public static final Set<Disguise.Form> FORMS = Disguise.LAND;
    /** It comes out when its prey is this close (blocks, to its edge), or this close with its back turned. */
    public static final double NEAR = 2.5, BEHIND = 5;
    /** Ticks the unfolding takes. */
    public static final int REVEAL_TICKS = 16;
    /** Its first blow, straight out of the disguise, times its usual. */
    public static final float AMBUSH = 1.5f;
    /** Ticks with nothing to hunt before it looks for somewhere to settle; between looks; and how long it tries to get there. */
    private static final int CALM = 200, LOOK_EVERY = 100, SETTLE_TIMEOUT = 300;
    /** Quirks that would have it freeze and rush in the open: a mimic's whole act is keeping still, so it doesn't roll these. */
    private static final Set<String> NO_QUIRKS = Set.of("unseen", "stalker", "stare", "mirror");

    @Nullable
    private Disguise disguise;
    private String disguiseFrom = "";
    /** Server: the block it sits in, disguised. */
    @Nullable
    private BlockPos home;
    private int revealLeft, calm, nextLook, turnCheck, floorCheck;
    /** Server, disguised: whether there was something solid under it when it settled (null until it has looked). */
    @Nullable
    private Boolean floorHeld;
    @Nullable
    private BlockPos settleAt;
    @Nullable
    private Disguise settleTo;
    private int settleTicks;
    /** Client: when (by its own clock) it was seen starting to unfold. */
    private int revealSeen;
    /** How opaque its camouflage is, 0 to 1 (client), last tick and now; and how long it has kept still. */
    private float camo, camoBefore;
    private int stillTicks;
    /** Server: ticks until it next looks at what it's pressed against. */
    private int camoLook;

    /** Camouflage it settles into keeping still, and keeps while it moves (shimmering about it). */
    public static final float CAMO_STILL = 0.95f, CAMO_MOVING = 0.4f;
    /** Ticks still before its camouflage starts to come in; how fast it comes in and goes out a tick. */
    private static final int CAMO_SETTLE = 10;
    private static final float CAMO_IN = 0.035f, CAMO_OUT = 0.08f;

    public MimicFacsimile(EntityType<? extends MimicFacsimile> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(DISGUISE, "");
        entityData.define(REVEALING, false);
        entityData.define(CAMO, "");
    }

    // --- what it is -------------------------------------------------------------------------------

    /** One of the Abyss's (Abyss step 3): it hides in open water as what hangs there, and is a fish underneath. */
    private boolean sea;

    /** Makes it one of the Abyss's water mimics, before it's spawned. */
    public void growAtSea() {
        sea = true;
    }

    public boolean atSea() {
        return sea;
    }

    /** One of the Plenum's pipework mimics (Nether step 2): it hides as plant against a Main's or a Valve Hall's wall. */
    private boolean plant;

    /** Makes it a pipework mimic, before it's spawned. */
    public void growInPlant() {
        plant = true;
    }

    public boolean inPlant() {
        return plant;
    }

    @Override
    public boolean fireImmune() {
        return plant || super.fireImmune();
    }

    /** One of the Interstice's mimics (End step 5): it hides as a binding on a Strand, a chorus plant or an end rod. */
    private boolean strand;

    /** Makes it an Interstice mimic, before it's spawned. */
    public void growOnStrand() {
        strand = true;
    }

    public boolean onStrand() {
        return strand;
    }

    @Override
    public String variant() {
        return sea ? "aquatic" : super.variant();
    }

    /** How deep the water a water mimic's fish is grown for (no megalodon folds itself into a buoy). */
    static final double SEA_ROOM = 7;

    /** An ordinary body, kept to the ground, without the quirks that freeze it in the open (or a fish's, at sea). */
    @Override
    protected BodyGenome rollBody(BodyPool pool, long seed) {
        BodyGenome g = sea ? BodyGenerator.sea(pool, seed, SEA_ROOM) : BodyGenerator.generate(pool, seed);
        for (int i = 1; i < 8 && BodyTraits.of(pool, g).winged(); i++) g = BodyGenerator.generate(pool, seed + i);
        List<String> quirks = g.quirks().stream().filter(q -> !NO_QUIRKS.contains(q)).toList();
        return new BodyGenome(g.seed(), g.plan(), g.torso(), g.segments(), g.head(), g.armL(), g.armR(), g.legL(), g.legR(),
                g.growths(), g.skin(), g.gait(), quirks, g.scale(), g.tint(), g.fixtures());
    }

    @Override
    public net.minecraft.resources.ResourceLocation getDefaultLootTable() {
        return ModEntities.FACSIMILE.get().getDefaultLootTable();
    }

    /** What it's pretending to be (while disguised or unfolding), else null. */
    @Nullable
    public Disguise disguise() {
        String s = entityData.get(DISGUISE);
        if (!s.equals(disguiseFrom)) {
            disguiseFrom = s;
            disguise = s.isEmpty() ? null : Disguise.fromJson(s).orElse(null);
        }
        return disguise;
    }

    /** Sitting still as its disguise (not unfolding). */
    public boolean disguised() {
        return shownDisguise() && !entityData.get(REVEALING);
    }

    /** Its disguise is drawn: sitting still as it, or unfolding out of it. */
    public boolean shownDisguise() {
        try {
            return !entityData.get(DISGUISE).isEmpty();
        } catch (RuntimeException e) {
            return false; // still constructing
        }
    }

    /** A mimic whose disguise is drawn gives nothing away: no relic motes, auras or role visuals. */
    public static boolean hiding(net.minecraft.world.entity.Entity e) {
        return e instanceof MimicFacsimile m && m.shownDisguise();
    }

    public boolean revealing() {
        return shownDisguise() && entityData.get(REVEALING);
    }

    /** Client: how far it has unfolded, 0 (still a disguise) to 1 (out), this frame. */
    public float revealProgress(float partial) {
        if (!revealing()) return 0;
        return Math.min(1, (tickCount - revealSeen + partial) / REVEAL_TICKS);
    }

    @Override
    public boolean stilled() {
        return super.stilled() || shownDisguise();
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DISGUISE.equals(key)) refreshDimensions();
        if (REVEALING.equals(key) && entityData.get(REVEALING)) revealSeen = tickCount;
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        Disguise d = shownDisguise() ? disguise() : null;
        if (d != null) return EntityDimensions.fixed(0.98f, d.height());
        return super.getDimensions(pose);
    }

    // --- being a block ----------------------------------------------------------------------------

    @Override
    public boolean canBeCollidedWith() {
        return shownDisguise() || super.canBeCollidedWith();
    }

    @Override
    public boolean isPushable() {
        return !shownDisguise() && super.isPushable();
    }

    @Override
    public boolean shouldShowName() {
        return !shownDisguise() && super.shouldShowName();
    }

    @Override
    public void playAmbientSound() {
        if (!shownDisguise()) super.playAmbientSound();
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (!disguised()) return super.mobInteract(player, hand);
        if (!level().isClientSide() && !player.isCreative() && !player.isSpectator()) {
            setTarget(player);
            reveal();
        }
        return InteractionResult.sidedSuccess(level().isClientSide());
    }

    /** Share of a blow that gets through while it unfolds: the blocks it's cracking out of still cover most of it. */
    public static final float UNFOLDING_SHARE = 0.35f;

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (revealing() && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) amount *= UNFOLDING_SHARE;
        boolean hit = super.hurt(source, amount);
        if (hit && !level().isClientSide() && disguised()) {
            if (source.getEntity() instanceof LivingEntity by && !(by instanceof Player p && (p.isCreative() || p.isSpectator()))) setTarget(by);
            if (source.getEntity() instanceof net.minecraft.server.level.ServerPlayer sp) com.jams.relicforge.advancement.CodeAdvancements.award(sp, "field/camo");
            reveal();
        }
        return hit;
    }

    /** Sitting as its disguise (or unfolding out of it), it doesn't chase, search or lie in wait elsewhere. */
    @Override
    boolean huntsFreely() {
        return !shownDisguise();
    }

    // --- ticking ----------------------------------------------------------------------------------

    @Override
    public void aiStep() {
        if (!level().isClientSide() && shownDisguise() && home != null) {
            // Pinned where it sits, like the block it's pretending to be.
            setPos(home.getX() + 0.5, home.getY(), home.getZ() + 0.5);
            setDeltaMovement(Vec3.ZERO);
        }
        super.aiStep();
        if (level().isClientSide()) {
            tickCamo();
            tickPocketClient();
            return;
        }
        if (!isAlive()) return;
        if (!sea && !shownDisguise() && --camoLook <= 0) {
            camoLook = 20;
            String c = Disguise.camo(new LevelSurroundings(level(), blockPosition()));
            if (!c.equals(entityData.get(CAMO))) entityData.set(CAMO, c);
        }
        if (revealing()) {
            if (--revealLeft <= 0) finishReveal();
            return;
        }
        if (disguised()) {
            tickDisguised();
            return;
        }
        tickSettling();
    }

    /** Sitting still: waiting for its prey to come close (or turn its back), and turning a door to face it. */
    private void tickDisguised() {
        Disguise d = disguise();
        if (d == null || home == null) {
            entityData.set(DISGUISE, "");
            setNoGravity(false);
            return;
        }
        // Whatever it sits on mined out from under it: it can't hang there like a block, so it comes out (and drops).
        // (Out in the water, nothing holds it up: it hangs there as what it's pretending to be does.)
        if (!d.form().water() && --floorCheck <= 0) {
            floorCheck = 10;
            BlockPos below = home.below();
            boolean solid = !level().getBlockState(below).getCollisionShape(level(), below).isEmpty();
            if (floorHeld == null) {
                floorHeld = solid;
            } else if (floorHeld && !solid) {
                reveal();
                return;
            }
        }
        LivingEntity t = getTarget();
        if (t != null && t.isAlive() && !(t instanceof Player p && (p.isCreative() || p.isSpectator()))) {
            double near = edgeDistance(t);
            if (near < NEAR || (near < BEHIND && t instanceof Player p && !watchedBy(p) && hasLineOfSight(p))) {
                reveal();
                return;
            }
        }
        tickCreep(d);
        if (d.flaw() == Disguise.Flaw.TURNS && --turnCheck <= 0) {
            turnCheck = 40;
            Player p = level().getNearestPlayer(this, 16);
            if (p != null && !watchedBy(p)) {
                String to = d.towards(p.getX() - getX(), p.getZ() - getZ());
                if (!to.equals(d.facing())) entityData.set(DISGUISE, d.facing(to).toJson());
            }
        }
    }

    private int creepCheck = 200;

    /**
     * 2026-11-03 (threat package, idea 7): while nobody is looking, it settles again a block or two nearer whoever is
     * near by, as the same kind of thing. The pillar by the far wall is in the middle of the room now; nothing was heard.
     */
    private void tickCreep(Disguise d) {
        if (--creepCheck > 0 || home == null || d.form().water()) return;
        creepCheck = 200 + getRandom().nextInt(200);
        Player near = null;
        double bd = 16 * 16;
        for (Player p : level().players()) {
            if (p.isSpectator() || p.isCreative()) continue;
            double dd = p.distanceToSqr(this);
            if (dd < bd) {
                bd = dd;
                near = p;
            }
        }
        if (near == null || bd < (BEHIND + 1) * (BEHIND + 1) || watchedByAnyone()) return;
        Player prey = near;
        double from = Math.sqrt(bd);
        com.jams.relicforge.core.facsimile.Squeeze q = squeeze();
        boolean nooks = q != null && q.fits(0.98, 0.98);
        Optional<Disguise> pick = Disguise.pick(new LevelSurroundings(level(), home), getRandom().nextLong(), java.util.EnumSet.of(d.form()),
                c -> (c.x() != 0 || c.z() != 0) && Math.abs(c.x()) <= 2 && Math.abs(c.z()) <= 2 && Math.abs(c.y()) <= 1
                        && (nooks || c.form() != Disguise.Form.ORE_VEIN)
                        && Math.sqrt(prey.distanceToSqr(Vec3.atBottomCenterOf(home.offset(c.x(), c.y(), c.z())))) <= from - 1
                        && (c.form() != Disguise.Form.WORKSTATION || outskirts(level(), home.offset(c.x(), c.y(), c.z())))
                        && c.blocks().stream().allMatch(b -> state(b.state()).isPresent()));
        if (pick.isEmpty()) return;
        BlockPos to = home.offset(pick.get().x(), pick.get().y(), pick.get().z());
        BlockPos old = home;
        home = null;   // (its own cells don't count against the new spot)
        if (fits(to, pick.get())) settle(to, pick.get());
        else home = old;
    }

    /** Out and about: once nothing has hunted it for a while and nobody is looking, it finds a spot and settles. */
    private void tickSettling() {
        LivingEntity t = getTarget();
        if (t != null && t.isAlive()) {
            calm = 0;
            settleAt = null;
            return;
        }
        calm++;
        if (settleAt != null) {
            settleTicks++;
            Vec3 c = Vec3.atBottomCenterOf(settleAt);
            double dx = getX() - c.x, dz = getZ() - c.z;
            if (blockPosition().getY() == settleAt.getY() && dx * dx + dz * dz < 0.36 && (onGround() || sea && isInWater())) {
                if (fits(settleAt, settleTo)) settle(settleAt, settleTo);
                settleAt = null;
            } else if (settleTicks > SETTLE_TIMEOUT || getNavigation().isDone() && settleTicks > 20) {
                settleAt = null;
            } else if (settleTicks % 20 == 1) {
                getNavigation().moveTo(c.x, c.y, c.z, 1.0);
            }
            return;
        }
        if (calm < CALM || --nextLook > 0 || !(onGround() || sea && isInWater())) return;
        nextLook = LOOK_EVERY;
        if (watchedByAnyone()) return;
        Optional<Disguise> pick = pick(level(), blockPosition(), getRandom().nextLong());
        if (pick.isEmpty()) return;
        settleTo = pick.get();
        settleAt = blockPosition().offset(settleTo.x(), settleTo.y(), settleTo.z());
        settleTicks = 0;
    }

    /** Becomes its disguise, sitting in {@code at}. */
    private void settle(BlockPos at, Disguise d) {
        getNavigation().stop();
        home = at.immutable();
        floorHeld = null;
        floorCheck = 0;
        setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        setDeltaMovement(Vec3.ZERO);
        setNoGravity(true);
        turnCheck = 40;
        entityData.set(REVEALING, false);
        entityData.set(DISGUISE, d.toJson());
        refreshDimensions();
    }

    /** rf408: an Aegis Ward's Unmask: out of its disguise, and its skin stops taking on what's round it for a while. */
    public void unmask() {
        reveal();
        camoLook = 60;
        if (!entityData.get(CAMO).isEmpty()) entityData.set(CAMO, "");
    }

    /** Starts to unfold: the blocks crack (each its own break sound and dust) and it shrieks. */
    public void reveal() {
        Disguise d = disguise();
        if (!disguised() || d == null) return;
        revealLeft = REVEAL_TICKS;
        entityData.set(REVEALING, true);
        BlockPos at = blockPosition();
        for (Disguise.Shown b : d.body()) {
            state(b.state()).ifPresent(st -> level().levelEvent(2001, at.offset(b.x(), b.y(), b.z()), Block.getId(st)));
        }
        sounds().play(FacsimileSounds.Cue.UNMASK);
        FacsimileHunt.call(this);   // its shriek carries: the others come
    }

    /** Out: its own body again, stepped out of the nook or doorway if it doesn't fit there, and its first blow lands. */
    private void finishReveal() {
        Disguise d = disguise();
        BlockPos at = home != null ? home : blockPosition();
        entityData.set(REVEALING, false);
        entityData.set(DISGUISE, "");
        setNoGravity(false);
        home = null;
        calm = 0;
        refreshDimensions();
        // Out where it sat if it fits, standing, stooped or squeezed down to its torso (a nook in the rock is
        // a tight spot: it crawls out); else a step out the way it faced, or back.
        net.minecraft.core.Direction out = d == null ? null : net.minecraft.core.Direction.byName(d.facing());
        List<BlockPos> spots = new ArrayList<>();
        spots.add(at);
        if (out != null) {
            spots.add(at.relative(out));
            spots.add(at.relative(out, 2));
            spots.add(at.relative(out.getOpposite()));
        }
        place:
        for (BlockPos p : spots) {
            Vec3 c = Vec3.atBottomCenterOf(p);
            Pose[] poses = {Pose.STANDING, Pose.CROUCHING, Pose.SWIMMING};
            for (int i = 0; i < poses.length; i++) {
                if (i > 0 && squeeze() == null) continue;
                if (fitsAs(poses[i], c)) {
                    setPos(c.x, c.y, c.z);
                    if (i > 0) setStoop(i);
                    break place;
                }
            }
        }
        if (out != null) {
            // Facing out of where it hid, so it crawls out head first.
            setYRot(out.toYRot());
            yBodyRot = yHeadRot = out.toYRot();
        }
        LivingEntity t = getTarget();
        if (t != null && t.isAlive() && edgeDistance(t) < NEAR + 0.5 && hasLineOfSight(t)) {
            swing(InteractionHand.MAIN_HAND);
            float dmg = (float) getAttributeValue(Attributes.ATTACK_DAMAGE) * AMBUSH;
            t.hurt(damageSources().mobAttack(this), dmg);
        }
    }

    // --- camouflage -------------------------------------------------------------------------------

    /** Client: its camouflage comes in while it keeps still and thins to a shimmer while it moves (gone in its disguise). */
    private void tickCamo() {
        camoBefore = camo;
        Vec3 v = getDeltaMovement();
        boolean moving = v.x * v.x + v.z * v.z > 0.0004 || Math.abs(v.y) > 0.08 && !onGround();
        stillTicks = moving ? 0 : stillTicks + 1;
        float goal = shownDisguise() || camoBlock().isEmpty() || deathTime > 0 ? 0
                : moving || hurtTime > 0 ? CAMO_MOVING : stillTicks > CAMO_SETTLE ? CAMO_STILL : camo;
        camo = goal > camo ? Math.min(goal, camo + CAMO_IN) : Math.max(goal, camo - CAMO_OUT);
    }

    /** Client: how opaque its camouflage is this frame, 0 to 1. */
    public float camo(float partial) {
        return camoBefore + (camo - camoBefore) * partial;
    }

    /** The block its skin takes on (out of its disguise), if it has looked yet. */
    public Optional<BlockState> camoBlock() {
        String c = entityData.get(CAMO);
        return c.isEmpty() ? Optional.empty() : state(c);
    }

    // --- spawning ---------------------------------------------------------------------------------

    @Nullable
    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType reason,
                                        @Nullable SpawnGroupData data, @Nullable CompoundTag tag) {
        SpawnGroupData out = super.finalizeSpawn(level, difficulty, reason, data, tag);
        // It arrives already hidden, wherever around here suits it.
        pick(level, blockPosition(), level.getRandom().nextLong()).ifPresent(d -> {
            BlockPos at = blockPosition().offset(d.x(), d.y(), d.z());
            if (fits(at, d)) settle(at, d);
        });
        return out;
    }

    /**
     * Natural spawns out of the sky's sight (caves, under roofs), where the things it pretends to be are; under the
     * sky only among trees, to stand as one of them.
     */
    public static boolean checkMimicSpawnRules(EntityType<MimicFacsimile> type, ServerLevelAccessor level, MobSpawnType reason,
                                               BlockPos pos, RandomSource random) {
        if (!Monster.checkMonsterSpawnRules(type, level, reason, pos, random)) return false;
        if (reason != MobSpawnType.NATURAL && reason != MobSpawnType.CHUNK_GENERATION) return true;
        return !level.canSeeSky(pos) || amongTrees(level, pos);
    }

    /** A trunk within four blocks along any of the four ways, at foot to head height. */
    private static boolean amongTrees(LevelReader level, BlockPos pos) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            for (int i = 1; i <= 4; i++) {
                for (int y = 0; y < 3; y++) {
                    if (level.getBlockState(p.setWithOffset(pos, d.getStepX() * i, y, d.getStepZ() * i)).is(BlockTags.LOGS)) return true;
                }
            }
        }
        return false;
    }

    // --- saving -----------------------------------------------------------------------------------

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (sea) tag.putBoolean("Sea", true);
        if (plant) tag.putBoolean("Plant", true);
        if (strand) tag.putBoolean("Strand", true);
        // (Saved part way out, it comes back out.)
        if (disguised() && home != null) {
            tag.putString("Disguise", entityData.get(DISGUISE));
            tag.putLong("Home", home.asLong());
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        sea = tag.getBoolean("Sea");
        plant = tag.getBoolean("Plant");
        strand = tag.getBoolean("Strand");
        super.readAdditionalSaveData(tag);
        if (tag.contains("Disguise") && tag.contains("Home")) {
            home = BlockPos.of(tag.getLong("Home"));
            setNoGravity(true);
            entityData.set(REVEALING, false);
            entityData.set(DISGUISE, tag.getString("Disguise"));
            refreshDimensions();
        }
    }

    // --- helpers ----------------------------------------------------------------------------------

    /** How far {@code e} is from its edge (not its middle), in blocks. */
    private double edgeDistance(LivingEntity e) {
        AABB b = getBoundingBox();
        Vec3 p = e.position().add(0, e.getBbHeight() * 0.5, 0);
        double dx = Math.max(0, Math.max(b.minX - p.x, p.x - b.maxX));
        double dy = Math.max(0, Math.max(b.minY - p.y, p.y - b.maxY));
        double dz = Math.max(0, Math.max(b.minZ - p.z, p.z - b.maxZ));
        return Math.sqrt(dx * dx + dy * dy + dz * dz) - e.getBbWidth() * 0.5;
    }

    private boolean watchedByAnyone() {
        for (Player p : level().players()) {
            if (!p.isSpectator() && p.distanceToSqr(this) < 48 * 48 && watchedBy(p)) return true;
        }
        return false;
    }

    /** Whether every block of the disguise would sit in empty space at {@code at} (open water, for a water one). */
    private boolean fits(BlockPos at, Disguise d) {
        for (Disguise.Shown b : d.blocks()) {
            BlockPos p = at.offset(b.x(), b.y(), b.z());
            if (d.form().water() ? !openWater(level(), p) : !empty(level(), p)) return false;
        }
        return true;
    }

    static boolean openWater(BlockGetter level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.getFluidState().is(net.minecraft.tags.FluidTags.WATER) && s.getCollisionShape(level, p).isEmpty();
    }

    /**
     * Client: an air pocket's tell. Bubbles come off it as off a real one, but they don't rise: they sink, or hang there.
     */
    private void tickPocketClient() {
        Disguise d = disguised() ? disguise() : null;
        if (d == null || d.form() != Disguise.Form.AIR_POCKET || tickCount % 4 != 0) return;
        double x = getX() + (getRandom().nextDouble() - 0.5) * 1.6, z = getZ() + (getRandom().nextDouble() - 0.5) * 1.6;
        level().addParticle(net.minecraft.core.particles.ParticleTypes.BUBBLE, x, getY() - 1.1 - getRandom().nextDouble() * 0.4, z, 0, -0.07, 0);
    }

    /** The disguise it takes from {@code at}: only its forms, only of blocks that exist here, and only where it can get out again. */
    private Optional<Disguise> pick(LevelReader level, BlockPos at, long seed) {
        // A nook is one block: it hides in one only if it can squeeze its torso out of it again.
        com.jams.relicforge.core.facsimile.Squeeze q = squeeze();
        boolean nooks = q != null && q.fits(0.98, 0.98);
        return Disguise.pick(new LevelSurroundings(level, at), seed, sea ? Disguise.WATER : plant ? Disguise.PLANT : strand ? Disguise.STRAND : FORMS,
                d -> (nooks || d.form() != Disguise.Form.ORE_VEIN && d.form() != Disguise.Form.MAGMA)
                        && (d.form() != Disguise.Form.WORKSTATION || outskirts(level, at.offset(d.x(), d.y(), d.z())))
                        && d.blocks().stream().allMatch(b -> b.state().equals(Disguise.POCKET) || state(b.state()).isPresent()));
    }

    /**
     * Where a mimic may pass for one of the players' own workstations: in the dark, and not in a settled chunk (a base's
     * edges, its tunnels and mines; never the middle of a home, 2026-11-03).
     */
    private static boolean outskirts(LevelReader level, BlockPos p) {
        if (level.getMaxLocalRawBrightness(p) > 7) return false;
        net.minecraft.server.level.ServerLevel sl = level instanceof net.minecraft.server.level.ServerLevel s ? s
                : level instanceof ServerLevelAccessor a ? a.getLevel() : null;
        return sl == null || !com.jams.relicforge.realm.PlacedBlocks.get(sl).settled(p);
    }

    private static final Map<String, Optional<BlockState>> STATES = new ConcurrentHashMap<>();

    /** A block state from its text ({@code id[prop=value,...]}); empty if there's no such block (a datapack's, gone). */
    public static Optional<BlockState> state(String text) {
        return STATES.computeIfAbsent(text, s -> {
            try {
                return Optional.of(BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), s, false).blockState());
            } catch (Exception e) {
                return Optional.empty();
            }
        });
    }

    static boolean empty(BlockGetter level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return (s.isAir() || s.canBeReplaced()) && s.getFluidState().isEmpty();
    }

    /** What a mimic will copy of what players build (Disguise.Form.WORKSTATION): blocks drawn whole by their model. */
    static final Set<net.minecraft.world.level.block.Block> STATIONS = Set.of(
            net.minecraft.world.level.block.Blocks.CRAFTING_TABLE, net.minecraft.world.level.block.Blocks.FURNACE,
            net.minecraft.world.level.block.Blocks.BLAST_FURNACE, net.minecraft.world.level.block.Blocks.SMOKER,
            net.minecraft.world.level.block.Blocks.LOOM, net.minecraft.world.level.block.Blocks.CARTOGRAPHY_TABLE,
            net.minecraft.world.level.block.Blocks.FLETCHING_TABLE, net.minecraft.world.level.block.Blocks.SMITHING_TABLE,
            net.minecraft.world.level.block.Blocks.STONECUTTER, net.minecraft.world.level.block.Blocks.COMPOSTER,
            net.minecraft.world.level.block.Blocks.BOOKSHELF, net.minecraft.world.level.block.Blocks.JUKEBOX,
            net.minecraft.world.level.block.Blocks.NOTE_BLOCK, net.minecraft.world.level.block.Blocks.BARREL);

    /** The world around a spot, as the disguise picker sees it, with kinds from block tags. */
    static final class LevelSurroundings implements Surroundings {
        private final LevelReader level;
        private final BlockPos at;
        private final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();

        LevelSurroundings(LevelReader level, BlockPos at) {
            this.level = level;
            this.at = at;
        }

        private BlockState get(int x, int y, int z) {
            return level.getBlockState(p.set(at.getX() + x, at.getY() + y, at.getZ() + z));
        }

        @Override
        public String block(int x, int y, int z) {
            return BuiltInRegistries.BLOCK.getKey(get(x, y, z).getBlock()).toString();
        }

        @Override
        public String state(int x, int y, int z) {
            return net.minecraft.commands.arguments.blocks.BlockStateParser.serialize(get(x, y, z));
        }

        @Override
        public boolean solid(int x, int y, int z) {
            BlockState s = get(x, y, z);
            return s.isCollisionShapeFullBlock(level, p);
        }

        @Override
        public boolean empty(int x, int y, int z) {
            get(x, y, z);
            return MimicFacsimile.empty(level, p);
        }

        @Override
        public boolean is(int x, int y, int z, String kind) {
            BlockState s = get(x, y, z);
            return switch (kind) {
                case "stone" -> s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.BASE_STONE_NETHER);
                case "soil" -> s.is(BlockTags.DIRT);
                case "log" -> s.is(BlockTags.LOGS);
                case "leaves" -> s.is(BlockTags.LEAVES);
                case "door" -> s.is(BlockTags.DOORS);
                case "stairs" -> s.is(BlockTags.STAIRS);
                case "station" -> STATIONS.contains(s.getBlock());
                default -> false;
            };
        }

        @Override
        public boolean water(int x, int y, int z) {
            get(x, y, z);
            return openWater(level, p);
        }

        @Override
        public boolean sky(int x, int y, int z) {
            return level.canSeeSky(p.set(at.getX() + x, at.getY() + y, at.getZ() + z));
        }
    }
}
