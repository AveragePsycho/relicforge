package com.jams.relicforge.entity;

import com.jams.relicforge.blight.Blight;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.hegemon.Hegemon;
import com.jams.relicforge.core.blight.hegemon.HegemonBoxes;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome.Locomotion;
import com.jams.relicforge.core.blight.hegemon.HegemonPart;
import com.jams.relicforge.core.blight.hegemon.HegemonPose;
import com.jams.relicforge.core.blight.hegemon.V3;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;

import java.util.ArrayList;
import java.util.List;

/**
 * A Hegemon (part 3, step 2 of project files blight/blight-hegemons-design.md): the Blight's own creature, grown
 * from a genome (core.blight.hegemon) rather than taken from a mob. Its parts are posed by {@link HegemonPose} from
 * its genome, its act and the world's time, so its hitboxes here and its drawing (client.blight.HegemonRenderer)
 * come from the same function. Up to 32 {@link HegemonPartEntity} boxes are laid over its parts each tick.
 *
 * <p>Step 2: it moves (a Drifter hovers after the nearest player in its arena, turning to face them, and dips to
 * bring its core into reach now and then; the other classes keep their ground), it can be hit (its cores take the
 * full blow, the rest half) and killed. Fighting through its parts, its moves and the Rewrite are step 3.
 */
public class BlightHegemon extends Monster {
    private static final EntityDataAccessor<CompoundTag> GENOME = SynchedEntityData.defineId(BlightHegemon.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<CompoundTag> ALIVE = SynchedEntityData.defineId(BlightHegemon.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Integer> ACT = SynchedEntityData.defineId(BlightHegemon.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ACT_TICK = SynchedEntityData.defineId(BlightHegemon.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(BlightHegemon.class, EntityDataSerializers.INT);

    /** Hitboxes it keeps (the most any genome needs, {@link Hegemon#hitboxes}). */
    public static final int BOXES = 32;
    /** Ticks it takes to dip into reach, and to rise again. */
    public static final int EXPOSE_IN = 30;
    /** Ticks it holds a core in reach once down. */
    public static final int EXPOSE_HOLD = 80;
    /** Ticks between its dips (step 2: on a clock; step 3 ties them to its moves). */
    public static final int EXPOSE_EVERY = 600;

    private final HegemonPartEntity[] parts = new HegemonPartEntity[BOXES];

    private int strain = Hegemon.MIN_STRAIN;
    private Aspect aspect = Aspect.HOLLOW;
    private long hive;
    private BlockPos home;
    private int radius = 48;
    private ServerBossEvent bar;
    /** Its real health over the vanilla health it's given (which can't pass the attribute's cap). */
    private double pool = 1;

    // The parsed genome, cached against the tag it came from (both sides).
    private CompoundTag parsedFrom;
    private HegemonGenome genome;
    private CompoundTag aliveFrom;
    private boolean[] alive;

    public BlightHegemon(EntityType<? extends BlightHegemon> type, Level level) {
        super(type, level);
        for (int i = 0; i < BOXES; i++) parts[i] = new HegemonPartEntity(this);
        moveControl = new MoveControl(this) {
            @Override
            public void tick() {} // it moves by its own brain
        };
        noPhysics = true;
        setNoGravity(true);
        xpReward = 0;
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 1000)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ARMOR, 12)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1)
                .add(Attributes.FOLLOW_RANGE, 96)
                .add(Attributes.ATTACK_DAMAGE, 12);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(GENOME, new CompoundTag());
        entityData.define(ALIVE, new CompoundTag());
        entityData.define(ACT, HegemonPose.Act.REST.ordinal());
        entityData.define(ACT_TICK, 0);
        entityData.define(PHASE, 0);
    }

    /** Grows it from {@code g}, for {@code hive}, its arena centred on {@code home} with {@code radius}. */
    public void setup(HegemonGenome g, long hive, BlockPos home, int radius) {
        this.strain = g.strain();
        this.aspect = g.aspect();
        this.hive = hive;
        this.home = home;
        this.radius = radius;
        entityData.set(GENOME, write(g));
        CompoundTag a = new CompoundTag();
        a.putLongArray("A", HegemonBoxes.all(g.parts().size()));
        entityData.set(ALIVE, a);
        getAttribute(Attributes.ARMOR).setBaseValue(Hegemon.armour(strain));
        rescale();
        setHealth(getMaxHealth());
        Blight.sovereign(this, strain, aspect, hive);
        placeParts();
    }

    // --- its genome ------------------------------------------------------------------------------------------

    /** Its genome as a tag (the parts packed as float bits, 12 to a part). */
    public static CompoundTag write(HegemonGenome g) {
        CompoundTag t = new CompoundTag();
        t.putInt("V", g.version());
        t.putLong("Seed", g.seed());
        t.putInt("Strain", g.strain());
        t.putString("Aspect", g.aspect().id());
        t.putString("Class", g.locomotion().name());
        t.putInt("Sym", g.symmetry());
        t.putString("Name", g.name());
        t.putBoolean("Fallback", g.fallback());
        float[] f = g.packParts();
        int[] bits = new int[f.length];
        for (int i = 0; i < f.length; i++) bits[i] = Float.floatToRawIntBits(f[i]);
        t.putIntArray("P", bits);
        return t;
    }

    /** A genome from its tag, or null if it isn't one (empty, or a layout this build doesn't know). */
    public static HegemonGenome read(CompoundTag t) {
        if (t == null || !t.contains("P") || t.getInt("V") != HegemonGenome.VERSION) return null;
        int[] bits = t.getIntArray("P");
        float[] f = new float[bits.length];
        for (int i = 0; i < bits.length; i++) f[i] = Float.intBitsToFloat(bits[i]);
        List<HegemonPart> parts;
        Locomotion loco;
        try {
            parts = HegemonGenome.unpackParts(f);
            loco = Locomotion.valueOf(t.getString("Class"));
        } catch (RuntimeException e) {
            return null;
        }
        if (parts.isEmpty()) return null;
        return new HegemonGenome(t.getInt("V"), t.getLong("Seed"), t.getInt("Strain"), Aspect.byId(t.getString("Aspect")), loco,
                t.getInt("Sym"), t.getString("Name"), parts, t.getBoolean("Fallback"));
    }

    /** Its genome (null until it's grown). */
    public HegemonGenome genome() {
        CompoundTag t = entityData.get(GENOME);
        if (t != parsedFrom) {
            parsedFrom = t;
            genome = read(t);
            alive = null;
        }
        return genome;
    }

    /** Which of its parts still stand. */
    public boolean[] alive() {
        HegemonGenome g = genome();
        if (g == null) return new boolean[0];
        CompoundTag t = entityData.get(ALIVE);
        if (t != aliveFrom || alive == null) {
            aliveFrom = t;
            alive = HegemonBoxes.alive(g.parts(), t.contains("A") ? t.getLongArray("A") : null);
        }
        return alive;
    }

    public Aspect aspect() {
        return genome() != null ? genome().aspect() : aspect;
    }

    public int strain() {
        return strain;
    }

    public int phase() {
        return entityData.get(PHASE);
    }

    public HegemonPose.Act act() {
        int a = entityData.get(ACT);
        return a == HegemonPose.Act.EXPOSE.ordinal() ? HegemonPose.Act.EXPOSE : HegemonPose.Act.REST;
    }

    /** How far into its act it is (0-1), easing in and back out of an exposure, at the world's {@code time}. */
    public double actAmount(double time) {
        if (act() != HegemonPose.Act.EXPOSE) return 0;
        double t = time - entityData.get(ACT_TICK);
        double f;
        if (t < EXPOSE_IN) f = t / EXPOSE_IN;
        else if (t < EXPOSE_IN + EXPOSE_HOLD) f = 1;
        else f = 1 - (t - EXPOSE_IN - EXPOSE_HOLD) / EXPOSE_IN;
        f = Mth.clamp(f, 0, 1);
        return f * f * (3 - 2 * f);
    }

    /** Its parts as they are at the world's {@code time} (ticks, with partial), in its body's frame. */
    public List<HegemonPose.Posed> pose(double time) {
        HegemonGenome g = genome();
        if (g == null) return List.of();
        return HegemonPose.at(g, act(), actAmount(time), time);
    }

    /**
     * A point of its body's frame in the world, its body turned to {@code yaw} (degrees) about {@code origin}: the
     * same turn its renderer gives the pose (YP by -yaw).
     */
    public static Vec3 world(V3 v, Vec3 origin, float yaw) {
        double a = Math.toRadians(-yaw), c = Math.cos(a), s = Math.sin(a);
        return new Vec3(origin.x + v.x() * c + v.z() * s, origin.y + v.y(), origin.z - v.x() * s + v.z() * c);
    }

    /** Its reach out from its middle, for culling and its arena. */
    public double span() {
        return Hegemon.span(strain) * 0.5 + 6;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        double s = span();
        return getBoundingBox().inflate(s, 0, s).expandTowards(0, s * 1.6, 0);
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        double r = 160;
        return d < r * r;
    }

    // --- parts -----------------------------------------------------------------------------------------------

    @Override
    public void setId(int id) {
        super.setId(id);
        for (int i = 0; i < parts.length; i++) parts[i].setId(id + i + 1);
    }

    @Override
    public boolean isMultipartEntity() {
        return true;
    }

    @Override
    public PartEntity<?>[] getParts() {
        return parts;
    }

    @Override
    public boolean isPickable() {
        return false; // its parts are what you hit
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void pushEntities() {}

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean shouldDespawnInPeaceful() {
        return false;
    }

    @Override
    public boolean canBeLeashed(Player player) {
        return false;
    }

    /** Lays its hitboxes over its parts as they are posed now; the boxes it doesn't need go to its middle, unhittable. */
    private void placeParts() {
        HegemonGenome g = genome();
        List<HegemonBoxes.Box> boxes = g == null ? List.of()
                : HegemonBoxes.of(pose(level().getGameTime()), alive(), Math.min(BOXES, Hegemon.hitboxes(strain)));
        Vec3 o = position();
        float yaw = getYRot();
        for (int i = 0; i < BOXES; i++) {
            if (i >= boxes.size()) {
                parts[i].place(-1, new AABB(o, o));
                continue;
            }
            HegemonBoxes.Box b = boxes.get(i);
            Vec3 a = world(b.a(), o, yaw), e = world(b.b(), o, yaw);
            double[] ext;
            if (b.normal() != null) {
                Vec3 n = world(b.normal(), Vec3.ZERO, yaw);
                ext = HegemonBoxes.extent(new HegemonBoxes.Box(b.index(), b.a(), b.b(), b.radius(), new V3(n.x, n.y, n.z)));
            } else ext = HegemonBoxes.extent(b);
            parts[i].place(b.index(), new AABB(Math.min(a.x, e.x) - ext[0], Math.min(a.y, e.y) - ext[1], Math.min(a.z, e.z) - ext[2],
                    Math.max(a.x, e.x) + ext[0], Math.max(a.y, e.y) + ext[1], Math.max(a.z, e.z) + ext[2]));
        }
    }

    // --- being hit -------------------------------------------------------------------------------------------

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return hurtPart(-1, source, amount);
    }

    /** A blow to part {@code index} (-1: its body as a whole). Its cores take it all, the rest of it half. */
    boolean hurtPart(int index, DamageSource source, float amount) {
        if (source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.CRAMMING) || source.is(DamageTypes.DROWN) || source.is(DamageTypes.FALL)) return false;
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || level().isClientSide) return super.hurt(source, amount);
        HegemonGenome g = genome();
        boolean core = g != null && index >= 0 && index < g.parts().size() && g.parts().get(index).kind() == HegemonPart.Kind.CORE;
        double scale = (core ? 1 : 0.5) / pool;
        boolean hit = super.hurt(source, (float) (amount * scale));
        if (hit && core) playSound(SoundEvents.SCULK_SHRIEKER_BREAK, 2f, 0.6f);
        else if (hit) playSound(SoundEvents.AMETHYST_BLOCK_HIT, 2f, 0.4f);
        return hit;
    }

    /** The most health the vanilla attribute allows (1024 unless a mod raised it). */
    static double healthCap() {
        Attribute a = Attributes.MAX_HEALTH;
        return a instanceof RangedAttribute r ? r.getMaxValue() : 1024;
    }

    /** Health for the players in its arena now, keeping its share, past the attribute's cap by scaling blows down. */
    private void rescale() {
        if (!(level() instanceof ServerLevel level)) return;
        float share = getMaxHealth() > 0 ? getHealth() / getMaxHealth() : 1;
        double real = Hegemon.health(strain, Math.max(1, arena(level).size()));
        double given = Math.min(real, healthCap());
        pool = real / given;
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(given);
        setHealth(getMaxHealth() * share);
    }

    // --- living --------------------------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        placeParts();
    }

    private BlockPos centre() {
        return home != null ? home : blockPosition();
    }

    private List<ServerPlayer> arena(ServerLevel level) {
        List<ServerPlayer> out = new ArrayList<>();
        Vec3 c = Vec3.atBottomCenterOf(centre());
        double r = radius + 8;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.isCreative() || !p.isAlive()) continue;
            if (p.position().distanceToSqr(c) <= r * r && Math.abs(p.getY() - c.y) < 64) out.add(p);
        }
        return out;
    }

    /** Players it notices, creative ones too (so it can be looked at), but it never counts them for its health. */
    private LivingEntity nearest(ServerLevel level) {
        Vec3 c = Vec3.atBottomCenterOf(centre());
        double r = radius + 8;
        LivingEntity best = null;
        double bd = Double.MAX_VALUE;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || !p.isAlive() || p.position().distanceToSqr(c) > r * r) continue;
            double d = p.distanceToSqr(this);
            if (d < bd) {
                bd = d;
                best = p;
            }
        }
        return best;
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        ServerLevel level = (ServerLevel) level();
        long now = level.getGameTime();
        HegemonGenome g = genome();
        bar(level, g);
        if (g == null) return;
        if (now % 100 == 0) rescale();
        LivingEntity target = getTarget();
        if (now % 20 == 0 || target == null || !target.isAlive()) {
            target = nearest(level);
            setTarget(target);
        }
        // Its dips on a clock for now.
        long since = now - entityData.get(ACT_TICK);
        if (act() == HegemonPose.Act.EXPOSE && since >= EXPOSE_IN * 2 + EXPOSE_HOLD) {
            start(HegemonPose.Act.REST, now);
        } else if (act() == HegemonPose.Act.REST && since >= EXPOSE_EVERY && target != null) {
            start(HegemonPose.Act.EXPOSE, now);
            playSound(SoundEvents.WARDEN_SONIC_CHARGE, 3f, 0.5f);
        }
        if (target != null) face(target.position(), g.locomotion() == Locomotion.DRIFTER ? 1.2f : 0.6f);
        if (g.locomotion() == Locomotion.DRIFTER) drift(level, g, target);
    }

    private void start(HegemonPose.Act act, long now) {
        entityData.set(ACT, act.ordinal());
        entityData.set(ACT_TICK, (int) now);
    }

    private void face(Vec3 at, float turn) {
        float want = (float) (Mth.atan2(at.z - getZ(), at.x - getX()) * Mth.RAD_TO_DEG) - 90;
        float yaw = Mth.approachDegrees(getYRot(), want, turn);
        setYRot(yaw);
        yBodyRot = yaw;
        yHeadRot = yaw;
    }

    /**
     * A Drifter's way: it keeps its height over the ground under it (its body's frame starts at the ground), and drifts
     * after its target to a standoff (still while it dips), never out of its arena.
     */
    private void drift(ServerLevel level, HegemonGenome g, LivingEntity target) {
        Vec3 pos = position();
        Vec3 want = Vec3.ZERO;
        if (target != null && act() == HegemonPose.Act.REST) {
            Vec3 to = target.position().subtract(pos).multiply(1, 0, 1);
            double d = to.length(), stand = Hegemon.span(strain) * 0.45;
            if (d > stand + 2) want = to.normalize().scale(Math.min(0.12, (d - stand) * 0.02));
            else if (d < stand - 4) want = to.normalize().scale(-0.06);
        }
        Vec3 c = Vec3.atBottomCenterOf(centre());
        Vec3 next = pos.add(want);
        if (next.multiply(1, 0, 1).distanceTo(c.multiply(1, 0, 1)) > radius) next = new Vec3(pos.x, pos.y, pos.z);
        double ground = ground(level, next);
        double y = Double.isNaN(ground) ? next.y : Mth.lerp(0.08, next.y, ground);
        setPos(next.x, y, next.z);
        setDeltaMovement(Vec3.ZERO);
    }

    /** The top of the ground under {@code at}, looking from a little over it down 24, or NaN for none. */
    private double ground(ServerLevel level, Vec3 at) {
        BlockPos.MutableBlockPos p = BlockPos.containing(at.x, at.y + 4, at.z).mutable();
        for (int i = 0; i < 28; i++, p.move(0, -1, 0)) {
            BlockState s = level.getBlockState(p);
            if (s.blocksMotion()) return p.getY() + 1;
        }
        return Double.NaN;
    }

    private void bar(ServerLevel level, HegemonGenome g) {
        if (bar == null) {
            String name = g != null ? g.name() : "?";
            bar = new ServerBossEvent(Component.translatable("blight.relicforge.hegemon", name), BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.NOTCHED_10);
            bar.setDarkenScreen(true);
            bar.setCreateWorldFog(true);
        }
        bar.setProgress(Mth.clamp(getHealth() / getMaxHealth(), 0, 1));
        com.jams.relicforge.blight.BlightBossBars.tended(bar, this, radius * 2 + 16);
        if (tickCount % 10 != 0) return;
        Vec3 c = Vec3.atBottomCenterOf(centre());
        double r = radius + 8;
        List<ServerPlayer> in = new ArrayList<>();
        for (ServerPlayer p : level.players()) if (!p.isSpectator() && p.isAlive() && p.position().distanceToSqr(c) <= r * r) in.add(p);
        for (ServerPlayer p : in) if (!bar.getPlayers().contains(p)) bar.addPlayer(p);
        for (ServerPlayer p : List.copyOf(bar.getPlayers())) if (!in.contains(p)) bar.removePlayer(p);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (bar != null) com.jams.relicforge.blight.BlightBossBars.done(bar);
        super.remove(reason);
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (bar != null) com.jams.relicforge.blight.BlightBossBars.done(bar);
        playSound(SoundEvents.WARDEN_DEATH, 5f, 0.4f);
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.WARDEN_HEARTBEAT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.WARDEN_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.WARDEN_DEATH;
    }

    @Override
    public float getVoicePitch() {
        return 0.4f + random.nextFloat() * 0.1f;
    }

    @Override
    protected float getSoundVolume() {
        return 4f;
    }

    // --- saving --------------------------------------------------------------------------------------------------

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.put("Genome", entityData.get(GENOME).copy());
        tag.put("Alive", entityData.get(ALIVE).copy());
        tag.putInt("Strain", strain);
        tag.putString("Aspect", aspect.id());
        tag.putLong("Hive", hive);
        if (home != null) tag.putLong("Home", home.asLong());
        tag.putInt("Radius", radius);
        tag.putInt("Phase", phase());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(GENOME, tag.getCompound("Genome"));
        entityData.set(ALIVE, tag.getCompound("Alive"));
        strain = tag.contains("Strain") ? tag.getInt("Strain") : Hegemon.MIN_STRAIN;
        aspect = Aspect.byId(tag.getString("Aspect"));
        hive = tag.getLong("Hive");
        home = tag.contains("Home") ? BlockPos.of(tag.getLong("Home")) : null;
        radius = tag.contains("Radius") ? tag.getInt("Radius") : 48;
        entityData.set(PHASE, tag.getInt("Phase"));
        double real = Hegemon.health(strain, 1);
        pool = Math.max(1, real / Math.min(real, healthCap()));
    }
}
