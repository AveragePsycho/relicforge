package com.jams.relicforge.entity;

import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.bloom.BloomSites;
import com.jams.relicforge.city.CityBiomes;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyStats;
import com.jams.relicforge.core.infected.BloomBodies;
import com.jams.relicforge.core.infected.BloomKind;
import com.jams.relicforge.core.infected.BloomStats;
import com.jams.relicforge.core.infected.BloomStrain;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;

import java.util.Locale;

/**
 * One of the Bloomed (outbreak thread A): a body the Bloom took in a city, built as a Facsimile from the strain, stage and
 * biome stamped in its seed (core.infected). It carries no relics (its powers are the fungus's, thread E) and its numbers
 * come from its kind, not its parts. The horde makes its elite strains into these near players (horde rework W4), and
 * they go back to being agents with the same seed; every other body stays a crowd agent.
 */
public class BloomedFacsimile extends Facsimile implements com.jams.relicforge.bloom.moves.BloomBody, BloomedLike {
    public BloomedFacsimile(EntityType<? extends Facsimile> type, Level level) {
        super(type, level);
        // A window or a wooden door is a way through when it hunts in a city (bloom.BloomBreach), at a price.
        setPathfindingMalus(net.minecraft.world.level.pathfinder.BlockPathTypes.BREACH, com.jams.relicforge.bloom.BloomBreach.PATH_COST);
    }

    /** Its bashing and its lunges through glass (bloom.BloomBreach); made on first use. */
    @javax.annotation.Nullable
    private com.jams.relicforge.bloom.BloomBreach.State breach;

    /** Makes it the body {@code seed} (already stamped with a kind) carries, before it's in the world. */
    public void bloom(long seed) {
        setBody(BloomBodies.genome(seed));
        BodyStats s = stats();
        if (s != null) applyStats(s);
        setHealth(getMaxHealth());
        RelicBearer.get(this).ifPresent(RelicBearer::markRolled);
    }

    @Override
    public void readAdditionalSaveData(net.minecraft.nbt.CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        // Saved before the wardrobe (2026-12-16): its old clothes parts are gone, so it's dressed again from its seed.
        BodyGenome g = genome();
        // Likewise one whose kind has been redrawn since (the Dweller's head, 2026-12-17): a head that isn't its kind's.
        if (g != null && BloomBodies.bloomed(g) && (body() == null || !g.head().equals(BloomBodies.genome(g.seed()).head())))
            setBody(BloomBodies.genome(g.seed()));
    }

    // --- the crowd body it was (an elite, horde rework W4) ------------------------------------------------------

    private static final net.minecraft.network.syncher.EntityDataAccessor<Integer> HORDE_ID =
            net.minecraft.network.syncher.SynchedEntityData.defineId(BloomedFacsimile.class, net.minecraft.network.syncher.EntityDataSerializers.INT);
    /** Client: called with the crowd id on its first tick, so the crowd body is dropped as the entity appears. */
    public static java.util.function.IntConsumer clientClaim = id -> {};
    private boolean claimed;

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(HORDE_ID, 0);
    }

    /** The crowd agent it was made from (0 if none). */
    public void setHordeId(int id) {
        entityData.set(HORDE_ID, id);
    }

    @Override
    public void tick() {
        if (!level().isClientSide()) {
            tickBody();
            return;
        }
        // The horde benchmark (W0): time in Bloomed ticks on the client, summed over the client tick.
        com.jams.relicforge.core.perf.PerfProbe.CLIENT_TICK.begin(com.jams.relicforge.core.perf.BenchSections.CLIENT_TICK);
        try {
            tickBody();
        } finally {
            com.jams.relicforge.core.perf.PerfProbe.CLIENT_TICK.end(com.jams.relicforge.core.perf.BenchSections.CLIENT_TICK);
        }
    }

    private void tickBody() {
        if (level().isClientSide() && !claimed) {
            claimed = true;
            int id = entityData.get(HORDE_ID);
            if (id != 0) clientClaim.accept(id);
        }
        super.tick();
        if (!level().isClientSide()) pickNavigation();
        pace(this, bodySeed());
        if (!level().isClientSide()) {
            moves().tick();
            if (breach == null) breach = new com.jams.relicforge.bloom.BloomBreach.State();
            com.jams.relicforge.bloom.BloomBreach.tick(this, breach);
            flag(5, getTarget() != null);
        } else {
            easeHunt();
        }
    }

    // --- hunting moves (A2: core.crowd.HuntLayer, the crowd's hunt and scramble clips) ---------------------------------

    /** Ticks over which it goes over to hunting, and between the hunting walk and the scramble. */
    private static final float HUNT_TICKS = 8, RUN_TICKS = 6;
    /** Client: how far over to hunting (0..1) and how much of that is the scramble, this tick and last. */
    private float huntW, huntWo, runW, runWo;

    /** Whether it has someone to hunt (synced: the server's target). */
    public boolean hunting() {
        return flag(5);
    }

    private void easeHunt() {
        huntWo = huntW;
        runWo = runW;
        double dx = getX() - xo, dz = getZ() - zo;
        boolean moving = dx * dx + dz * dz > 0.02 * 0.02;
        String gait = gait();
        // Its own moves (a lunge, a grab, a wind-up), lying down or holding still: the hunt lets go.
        boolean want = hunting() && moving && move() == null && !windingUp() && !holding() && !gait.equals("gore_crawl");
        huntW = step(huntW, want ? 1 : 0, 1 / HUNT_TICKS);
        runW = step(runW, gait.equals("sprint") ? 1 : 0, 1 / RUN_TICKS);
    }

    private static float step(float v, float goal, float by) {
        return v < goal ? Math.min(goal, v + by) : Math.max(goal, v - by);
    }

    /** How far over to hunting it is (client, 0..1, smoothstepped so it eases in and out). */
    public float huntWeight(float partial) {
        float v = huntWo + (huntW - huntWo) * partial;
        return v * v * (3 - 2 * v);
    }

    /** How much of its hunting is the scramble (client, 0..1, smoothstepped). */
    public float runWeight(float partial) {
        float v = runWo + (runW - runWo) * partial;
        return v * v * (3 - 2 * v);
    }

    // --- its moves (outbreak thread E: core.bloom, bloom.moves.BloomMoveSet) ---------------------------------------

    /** Made on first use: goals are registered from the constructor, before this class's fields are set. */
    @javax.annotation.Nullable
    private com.jams.relicforge.bloom.moves.BloomMoveSet moves;

    public com.jams.relicforge.bloom.moves.BloomMoveSet moves() {
        if (moves == null) moves = new com.jams.relicforge.bloom.moves.BloomMoveSet(this);
        return moves;
    }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        goalSelector.addGoal(2, moves().goal());
        // Idle life (I3-I6 A): the Facsimile's random stroll and look-around made them spin and pace like clockwork.
        goalSelector.removeAllGoals(g -> g instanceof net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal
                || g instanceof net.minecraft.world.entity.ai.goal.LookAtPlayerGoal
                || g instanceof net.minecraft.world.entity.ai.goal.RandomLookAroundGoal);
        goalSelector.addGoal(5, new BloomIdleGoal(this));
        // Senses (N2, N5): it notices players by sight and sound over a beat, and loses them, instead of always knowing.
        targetSelector.removeAllGoals(g -> g instanceof net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal);
        targetSelector.addGoal(2, new BloomSenseGoal(this));
    }

    // --- what it heard (N1) -------------------------------------------------------------------------------------

    double alertX, alertZ;
    long alertUntil, alertStart;

    /** Something to go and see at (x, z): it walks there, searches round it, then settles ({@link BloomIdleGoal}). */
    public void alertTo(double x, double z, int travel) {
        if (getTarget() != null) return;
        long now = level().getGameTime();
        alertX = x;
        alertZ = z;
        alertStart = now;
        alertUntil = now + travel + 400 + getRandom().nextInt(400);
    }

    /** Where it is going to look, or null. */
    @javax.annotation.Nullable
    public double[] alertPoint() {
        return level().getGameTime() < alertUntil && getTarget() == null ? new double[]{alertX, alertZ} : null;
    }

    // --- how it moves (I1-I2 A) -------------------------------------------------------------------------------------

    /** Up walls only after prey: idle, it walks round them like anyone (I1 A). */
    @Override
    boolean climbsNow() {
        return canClimb() && getTarget() != null;
    }

    private net.minecraft.world.entity.ai.navigation.PathNavigation climbNav, walkNav;

    /**
     * Idle, it paths like anyone on foot. The climbing navigation (a spider's) walks straight at its goal once the path
     * runs out, so an idle body whose stroll ended at a wall or a tree pressed into it, hands braced, hopping in place.
     */
    private void pickNavigation() {
        if (navigation instanceof net.minecraft.world.entity.ai.navigation.WallClimberNavigation && navigation != walkNav)
            climbNav = navigation;   // (made again whenever its body changes)
        if (climbNav == null) return;
        net.minecraft.world.entity.ai.navigation.PathNavigation want = getTarget() != null ? climbNav
                : walkNav != null ? walkNav : (walkNav = createNavigation(level()));
        if (navigation != want) {
            navigation.stop();
            navigation = want;
        }
    }

    /** Most it turns in a tick (degrees): a body with weight to it, never a spin on the spot (I2 A). */
    float turnCap() {
        if (getTarget() != null) return 14f;
        return getAttributeValue(Attributes.MOVEMENT_SPEED) < 0.2 ? 6f : 10f;
    }

    private float yawFrom;
    private int yawFromTick = -1;

    /** Server: each tick's turning is capped round the facing it started the tick with, whoever turns it. */
    @Override
    public void setYRot(float yaw) {
        if (level() != null && !level().isClientSide() && tickCount > 0 && isAlive() && !isPassenger()) {
            if (yawFromTick != tickCount) {
                yawFromTick = tickCount;
                yawFrom = getYRot();
            }
            float cap = turnCap();
            yaw = yawFrom + net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(yaw - yawFrom), -cap, cap);
        }
        super.setYRot(yaw);
    }

    /**
     * Server: speed eases up over about ten ticks and down over three, and drops while the way it wants to go is well off
     * the way it faces, so it slows into a sharp turn and swings round it instead of pivoting.
     */
    @Override
    public void setSpeed(float speed) {
        if (level() == null || level().isClientSide() || tickCount <= 0) {
            super.setSpeed(speed);
            return;
        }
        if (speed > 0 && getMoveControl().hasWanted()) {
            double wx = getMoveControl().getWantedX() - getX(), wz = getMoveControl().getWantedZ() - getZ();
            if (wx * wx + wz * wz > 0.04) {
                float want = (float) (net.minecraft.util.Mth.atan2(wz, wx) * (180 / Math.PI)) - 90f;
                float off = Math.abs(net.minecraft.util.Mth.wrapDegrees(want - getYRot()));
                if (off > 60) speed *= 0.35f;
                else if (off > 30) speed *= 0.7f;
            }
        }
        float max = (float) Math.max(0.05, getAttributeValue(Attributes.MOVEMENT_SPEED));
        float cur = getSpeed();
        super.setSpeed(speed > cur ? Math.min(speed, cur + max * 0.1f) : Math.max(speed, cur - max * 0.34f));
    }

    /** Shows one of its moves on the body (a Facsimile pose the client already draws), or none. */
    public void showMove(@javax.annotation.Nullable com.jams.relicforge.core.facsimile.FacsimileKit.Move pose,
                         com.jams.relicforge.core.facsimile.FacsimileKit.Phase phase) {
        setMove(pose, phase);
    }

    /** Its numbers come from its kind; its moves from the Bloom (bloom.moves), never a Facsimile's kit. */
    @Override
    protected BodyStats computeStats(BodyPool pool, BodyGenome g, com.jams.relicforge.core.facsimile.BodyAssembly.Assembled a) {
        BodyStats s = super.computeStats(pool, g, a);
        return new BodyStats(s.health(), s.speed(), s.armor(), s.attack(), s.knockbackResistance(), s.followRange(), s.affinity(),
                s.width(), s.height(), s.eyeHeight(), java.util.EnumSet.noneOf(com.jams.relicforge.core.facsimile.FacsimileKit.Move.class));
    }

    @javax.annotation.Nullable
    private com.jams.relicforge.core.bloom.BloomMoves.Body moveBody;
    @javax.annotation.Nullable
    private BodyGenome moveBodyFor;
    private long moveBodyLimbs = -1;
    /** Its grown arms still working (a Bulwark's clubs). */
    private int grownArms;

    /** What is left of its body, as its moves need it (growths shot off, limbs broken). */
    public com.jams.relicforge.core.bloom.BloomMoves.Body moveBody() {
        BodyGenome g = genome();
        com.jams.relicforge.gore.Limbs limbs = com.jams.relicforge.gore.Limbs.get(this);
        long state = limbs == null ? 0 : limbs.state();
        if (moveBody != null && g == moveBodyFor && state == moveBodyLimbs) return moveBody;
        moveBodyFor = g;
        moveBodyLimbs = state;
        if (g == null) return moveBody = com.jams.relicforge.core.bloom.BloomMoves.Body.whole(0, 0);
        int[] now = com.jams.relicforge.core.infected.BloomGrowths.count(g);
        int[] start = com.jams.relicforge.core.infected.BloomGrowths.grown(kind());
        boolean head = true, legs = true;
        int arms = 0, armLimbs = 0;
        boolean leftGrown = com.jams.relicforge.core.infected.BloomGrowths.grownArm(g.armL()), rightGrown = com.jams.relicforge.core.infected.BloomGrowths.grownArm(g.armR());
        int grown = 0;
        int leftSide = leftArmSide();
        com.jams.relicforge.core.gore.BodyPlan plan = limbs == null ? null : limbs.plan();
        if (plan != null) {
            for (int i = 0; i < plan.size(); i++) {
                var limb = plan.limb(i);
                int st = com.jams.relicforge.core.gore.LimbState.stage(state, i);
                switch (limb.role()) {
                    case HEAD -> head &= st < com.jams.relicforge.core.gore.LimbState.GONE;
                    case LEG -> legs &= st < com.jams.relicforge.core.gore.LimbState.BROKEN;
                    case ARM -> {
                        armLimbs++;
                        boolean working = st < com.jams.relicforge.core.gore.LimbState.BROKEN;
                        if (working) arms++;
                        boolean left = limb.side() == leftSide;
                        if (working && (left ? leftGrown : rightGrown)) grown++;
                    }
                    default -> {}
                }
            }
        }
        if (armLimbs == 0) {
            arms = 2;
            grown = (leftGrown ? 1 : 0) + (rightGrown ? 1 : 0);
        }
        grownArms = grown;
        if (com.jams.relicforge.core.infected.BloomBodies.PLAIN) return moveBody = plainMoveBody(plan, state, head, arms, legs);
        return moveBody = new com.jams.relicforge.core.bloom.BloomMoves.Body(now[0], start[0], now[1], start[1], head, arms, grown > 0, legs);
    }

    /**
     * A plain body has no growths to shoot off (Jams 2026-12-19, "moves by limbs"): a move goes with the limb it is made
     * with once that limb is Broken or gone, head moves (the Dweller's curtain and breath) with the head, body moves (its
     * Corner Wait) with the trunk. The strains whose moves needed a grown arm have none now (BloomMoves.NO_OWN_MOVES).
     */
    private com.jams.relicforge.core.bloom.BloomMoves.Body plainMoveBody(@javax.annotation.Nullable com.jams.relicforge.core.gore.BodyPlan plan,
                                                                        long state, boolean head, int arms, boolean legs) {
        boolean trunk = true, headWorks = head;
        if (plan != null) {
            for (int i = 0; i < plan.size(); i++) {
                boolean working = com.jams.relicforge.core.gore.LimbState.stage(state, i) < com.jams.relicforge.core.gore.LimbState.BROKEN;
                switch (plan.limb(i).role()) {
                    case TRUNK -> trunk &= working;
                    case HEAD -> headWorks &= working;
                    default -> {}
                }
            }
        }
        grownArms = 0;
        return new com.jams.relicforge.core.bloom.BloomMoves.Body(trunk ? 1 : 0, 1, headWorks ? 1 : 0, 1, headWorks, arms, false, legs);
    }

    /** Its grown arms still working (one club or two). */
    public int grownArms() {
        moveBody();
        return grownArms;
    }

    /** Which gore side (core.gore.BodyPlan, +1 or -1) its left arm (the genome's armL) is on. */
    private int leftArmSide() {
        var body = body();
        if (body == null) return -1;
        var world = com.jams.relicforge.core.facsimile.BodyPose.fk(body, null).world();
        var bones = body.bones();
        for (int i = 0; i < bones.size(); i++) {
            var p = bones.get(i);
            if (p.kind() != com.jams.relicforge.core.facsimile.BodyAssembly.Kind.ARM || p.side() >= 0) continue;
            if (p.parent() >= 0 && bones.get(p.parent()).kind() == com.jams.relicforge.core.facsimile.BodyAssembly.Kind.ARM) continue;
            return world[i].apply(0, 0, 0)[0] > 0 ? 1 : -1;
        }
        return -1;
    }

    // --- sprinters and shamblers (core.infected.BloomPace) --------------------------------------------------------

    private static final java.util.UUID SHAMBLE_ID = java.util.UUID.fromString("6f1c2a5e-8b3d-4e71-9a0c-5d2b7e4f1a36");

    /** By day most shamble at half their speed; at night all of them sprint. Checked once a second. */
    static void pace(net.minecraft.world.entity.LivingEntity e, long seed) {
        if (!(e.level() instanceof ServerLevel sl) || e.tickCount % 20 != 0) return;
        boolean shamble = !com.jams.relicforge.core.infected.BloomPace.sprints(seed, com.jams.relicforge.horde.HordeService.night(sl));
        net.minecraft.world.entity.ai.attributes.AttributeInstance a = e.getAttribute(Attributes.MOVEMENT_SPEED);
        if (a == null || (a.getModifier(SHAMBLE_ID) != null) == shamble) return;
        a.removeModifier(SHAMBLE_ID);
        if (shamble) a.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(SHAMBLE_ID, "Bloom shamble",
                com.jams.relicforge.core.infected.BloomPace.SHAMBLE - 1, net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    /** A Bloomed that loses a leg goes down and drags itself on by its arms. */
    @Override
    protected boolean crawlsOnOneLeg() {
        return true;
    }

    /** Whether it was running last tick (client): it keeps running till it has slowed well down. */
    private boolean running;

    /**
     * A shambler always shambles; a sprinter runs once it gets going (its feet let go and its legs swing through) and
     * shambles otherwise. (Jams 2026-12-16: the old stutter and offbeat gaits read as hopping.)
     */
    @Override
    protected boolean leansIntoChase() {
        // (Its sprint has its own capped lean, BodyAnimator.SPRINT_LEAN: the chase's burst/crouch tip on top of it laid
        // runners out at oblique angles, Jams 2026-12-16.)
        return false;
    }

    @Override
    protected String footGait(String genomeGait, double speed) {
        net.minecraft.world.entity.ai.attributes.AttributeInstance a = getAttribute(Attributes.MOVEMENT_SPEED);
        boolean shambler = a != null && a.getModifier(SHAMBLE_ID) != null;
        running = !shambler && speed > (running ? 0.08 : 0.11);
        return running ? "sprint" : genomeGait;
    }

    /** What it is: from its body's seed. */
    public BloomKind kind() {
        BodyGenome g = genome();
        return BloomKind.of(g == null ? 0 : g.seed());
    }

    public long bodySeed() {
        BodyGenome g = genome();
        return g == null ? 0 : g.seed();
    }

    /** In a city it grows what the spot grows; anywhere else (a spawn egg, a command) any kind at all. */
    @Override
    protected BodyGenome rollBody(BodyPool pool, long seed) {
        long stamped = level() instanceof ServerLevel sl && CityBiomes.city(sl, blockPosition())
                ? BloomSites.stamp(sl, blockPosition(), seed) : anyKind(seed).stamp(seed);
        return BloomBodies.genome(stamped);
    }

    /** Any kind at all, from a seed (outside a city: an egg, a command, the horde test yard). */
    public static BloomKind anyKind(long seed) {
        BloomStrain[] all = BloomStrain.values();
        return new BloomKind(all[(int) Math.floorMod(seed, (long) all.length)], 1 + (int) Math.floorMod(seed >>> 8, 3L),
                (int) ((seed >>> 16) & 1));
    }

    @Override
    protected void applyStats(BodyStats ignored) {
        BloomStats s = BloomStats.of(kind());
        base(Attributes.MAX_HEALTH, s.health());
        base(Attributes.MOVEMENT_SPEED, s.speed());
        base(Attributes.ATTACK_DAMAGE, s.attack());
        base(Attributes.ARMOR, s.armor());
        base(Attributes.KNOCKBACK_RESISTANCE, s.knockbackResistance());
        base(Attributes.FOLLOW_RANGE, s.follow());
    }

    /** No relics: what it can do grows on it. */
    @Override
    protected void arm(ServerLevel level, RandomSource random) {
        RelicBearer.get(this).ifPresent(b -> {
            b.clear();
            b.markRolled();
        });
    }

    // --- growths that break off (core.infected.BloomGrowths) --------------------------------------------------------

    /** Damage each growth has taken, by part id (not saved: a growth half shot through heals over by the next load). */
    private final java.util.Map<String, Float> growthWear = new java.util.HashMap<>();
    @javax.annotation.Nullable
    private java.util.List<com.jams.relicforge.core.infected.BloomGrowths.Box> growthBoxes;
    @javax.annotation.Nullable
    private BodyGenome boxesFor;

    @Override
    public boolean hurt(net.minecraft.world.damagesource.DamageSource source, float amount) {
        if (!level().isClientSide()) amount = moves().hurt(source, amount);
        boolean hit = super.hurt(source, amount);
        if (hit && amount > 0 && level() instanceof ServerLevel sl) wearGrowth(sl, source, amount);
        return hit;
    }

    /** Lays a blow on the growth it lands in, and breaks the growth off once it has taken its share. */
    private void wearGrowth(ServerLevel level, net.minecraft.world.damagesource.DamageSource source, float amount) {
        BodyGenome g = genome();
        if (g == null || g.growths().isEmpty()) return;
        net.minecraft.world.phys.Vec3 from, dir;
        net.minecraft.world.entity.Entity direct = source.getDirectEntity();
        if (direct instanceof net.minecraft.world.entity.projectile.Projectile pr) {
            dir = pr.getDeltaMovement().lengthSqr() > 1e-6 ? pr.getDeltaMovement().normalize() : position().add(0, getBbHeight() / 2, 0).subtract(pr.position()).normalize();
            from = pr.position().subtract(dir.scale(2));
        } else if (direct instanceof net.minecraft.world.entity.LivingEntity attacker) {
            from = attacker.getEyePosition();
            dir = attacker.getLookAngle();
        } else {
            return;
        }
        if (boxesFor != g) {
            var body = body();
            growthBoxes = body == null ? null : com.jams.relicforge.core.infected.BloomGrowths.boxes(g, body);
            boxesFor = g;
        }
        if (growthBoxes == null || growthBoxes.isEmpty()) return;
        com.jams.relicforge.core.facsimile.BodyFrame frame = new com.jams.relicforge.core.facsimile.BodyFrame(getX(), getY(), getZ(), yBodyRot, g.scale());
        double[] o = frame.toBody(from.x, from.y, from.z);
        double[] e = frame.toBody(from.x + dir.x, from.y + dir.y, from.z + dir.z);
        double[] d = {e[0] - o[0], e[1] - o[1], e[2] - o[2]};
        double len = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
        if (len < 1e-6) return;
        for (int k = 0; k < 3; k++) d[k] /= len;
        var box = com.jams.relicforge.core.infected.BloomGrowths.struck(growthBoxes, o, d, 8 * 16 / g.scale());
        if (box == null) return;
        String part = g.growths().get(box.growth()).part();
        float worn = growthWear.merge(part, amount, Float::sum);
        if (worn < com.jams.relicforge.core.infected.BloomGrowths.health(box, getMaxHealth())) return;
        growthWear.remove(part);
        setBody(com.jams.relicforge.core.infected.BloomGrowths.without(g, box.growth()));
        double[] mid = frame.toWorld((box.min()[0] + box.max()[0]) / 2, (box.min()[1] + box.max()[1]) / 2, (box.min()[2] + box.max()[2]) / 2);
        net.minecraft.world.level.block.state.BlockState crumb = (kind().biome() == 1
                ? net.minecraft.world.level.block.Blocks.MUSHROOM_STEM : net.minecraft.world.level.block.Blocks.BROWN_MUSHROOM_BLOCK).defaultBlockState();
        level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK, crumb),
                mid[0], mid[1], mid[2], 24, 0.2, 0.2, 0.2, 0.15);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.SPORE_BLOSSOM_AIR, mid[0], mid[1], mid[2], 12, 0.3, 0.3, 0.3, 0.02);
        level.playSound(null, mid[0], mid[1], mid[2], net.minecraft.sounds.SoundEvents.SHROOMLIGHT_BREAK, getSoundSource(), 1f, 0.7f + random.nextFloat() * 0.2f);
    }

    // --- its voice (outbreak thread G, bloom.dress.BloomVoices) ------------------------------------------------------

    @Override
    public void playAmbientSound() {
        com.jams.relicforge.bloom.dress.BloomVoices.say(this, "idle");
    }

    @Override
    protected void playHurtSound(net.minecraft.world.damagesource.DamageSource source) {
        com.jams.relicforge.bloom.dress.BloomVoices.say(this, "hurt");
    }

    @Override
    protected void playDeathVoice() {
        com.jams.relicforge.bloom.dress.BloomVoices.say(this, "death");
    }

    @Override
    public void die(net.minecraft.world.damagesource.DamageSource source) {
        if (!level().isClientSide()) {
            moves().died(source);
            if (!dead && !isRemoved()) com.jams.relicforge.bloom.relic.BloomDrops.died(this, source);
        }
        super.die(source);
    }

    @Override
    public void setTarget(@javax.annotation.Nullable net.minecraft.world.entity.LivingEntity target) {
        // A Blind goes by ear: it can't take a target it hasn't heard.
        if (target != null && !level().isClientSide() && !moves().mayTarget(target)) return;
        net.minecraft.world.entity.LivingEntity before = getTarget();
        super.setTarget(target);
        if (target != null && before == null && getTarget() == target && level() instanceof ServerLevel)
            com.jams.relicforge.bloom.dress.BloomVoices.spotted(this);
    }

    @Override
    public boolean doHurtTarget(net.minecraft.world.entity.Entity target) {
        boolean hit = super.doHurtTarget(target);
        if (hit) com.jams.relicforge.bloom.dress.BloomVoices.say(this, "attack");
        return hit;
    }

    /** "Rooted Ward", "Fruiting Blind". */
    @Override
    protected Component getTypeName() {
        BloomKind k = kind();
        return Component.translatable("entity.relicforge.bloomed.named",
                Component.translatable("entity.relicforge.bloomed.stage." + k.stage()),
                Component.translatable("entity.relicforge.bloomed." + k.strain().name().toLowerCase(Locale.ROOT)));
    }
}
