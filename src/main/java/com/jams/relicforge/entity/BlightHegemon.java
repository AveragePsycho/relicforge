package com.jams.relicforge.entity;

import com.jams.relicforge.blight.Blight;
import com.jams.relicforge.blight.BlightBossBars;
import com.jams.relicforge.blight.BlightSetPieces;
import com.jams.relicforge.blight.HiveMind;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.Sovereign;
import com.jams.relicforge.core.blight.hegemon.Hegemon;
import com.jams.relicforge.core.blight.hegemon.HegemonBoxes;
import com.jams.relicforge.core.blight.hegemon.HegemonGen;
import com.jams.relicforge.core.blight.hegemon.HegemonGait;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome;
import com.jams.relicforge.core.blight.hegemon.HegemonGenome.Locomotion;
import com.jams.relicforge.core.blight.hegemon.HegemonHealth;
import com.jams.relicforge.core.blight.hegemon.HegemonMoves;
import com.jams.relicforge.core.blight.hegemon.HegemonMoves.Move;
import com.jams.relicforge.core.blight.hegemon.HegemonPart;
import com.jams.relicforge.core.blight.hegemon.HegemonPose;
import com.jams.relicforge.core.blight.hegemon.V3;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.network.BlightStrikePacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.network.PacketDistributor;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A Hegemon (part 3 of project files blight/blight-hegemons-design.md): the Blight's own creature, grown from a
 * genome (core.blight.hegemon) rather than taken from a mob. Its parts are posed by {@link HegemonPose} from its
 * genome, its act and the world's time, so its hitboxes here and its drawing (client.blight.HegemonRenderer) come
 * from the same function. Up to 32 {@link HegemonPartEntity} boxes are laid over its parts each tick.
 *
 * <p>You fight it through its parts ({@link HegemonHealth}): its cores hold the bar, everything else can be broken off
 * with all that hangs from it, and what it can do ({@link HegemonMoves}) is what it still has. Its moves start on
 * the beat, each told first on its body (the part winding up flares, synced as {@link #focus}) and on the ground. At
 * two thirds and one third it Rewrites: it comes apart, regrows from what survived, shows its new form as a lit
 * blueprint and assembles from the outside in (standing where it fills in hurts). A Drifter hovers after you and dips
 * its core into reach after its Slam (and at least every 20 s); the other classes hold their ground until step 4.
 */
public class BlightHegemon extends Monster {
    private static final EntityDataAccessor<CompoundTag> GENOME = SynchedEntityData.defineId(BlightHegemon.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<CompoundTag> ALIVE = SynchedEntityData.defineId(BlightHegemon.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Integer> ACT = SynchedEntityData.defineId(BlightHegemon.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ACT_TICK = SynchedEntityData.defineId(BlightHegemon.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(BlightHegemon.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> FOCUS = SynchedEntityData.defineId(BlightHegemon.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> FOCUS_TICK = SynchedEntityData.defineId(BlightHegemon.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<CompoundTag> FEET = SynchedEntityData.defineId(BlightHegemon.class, EntityDataSerializers.COMPOUND_TAG);

    /** Hitboxes it keeps (the most any genome needs, {@link Hegemon#hitboxes}). */
    public static final int BOXES = 32;
    /** Its acts: at rest; a core brought into reach; and a Rewrite's three stages. */
    public static final int REST = 0, EXPOSE = 1, UNSPOOL = 2, BLUEPRINT = 3, ASSEMBLE = 4;
    /** Ticks it takes to dip into reach, and to rise again. */
    public static final int EXPOSE_IN = 30;
    /** Ticks it holds a core in reach once down. */
    public static final int EXPOSE_HOLD = 80;
    /** The longest it goes without bringing a core into reach (section 3: every 20 s). */
    public static final int EXPOSE_EVERY = 400;
    /** A Rewrite's stages (section 6): coming apart, the blueprint, the assembly. */
    public static final int UNSPOOL_TICKS = 80, BLUEPRINT_TICKS = 60, ASSEMBLE_TICKS = 24;
    /** Once {@link #actAmount} passes this while it dips, its cores take the exposed blow. */
    public static final double EXPOSED_AT = 0.6;

    private final HegemonPartEntity[] parts = new HegemonPartEntity[BOXES];

    private int strain = Hegemon.MIN_STRAIN;
    private Aspect aspect = Aspect.HOLLOW;
    private long hive;
    private BlockPos home;
    private int radius = 48;
    private ServerBossEvent bar;
    private String barName;

    // Server: its health part by part, the full health it's scaled to, its next body in a Rewrite.
    private HegemonHealth health;
    private double full;
    private HegemonGenome next;
    private final long[] readyAt = new long[Move.values().length];
    private final List<Active> active = new ArrayList<>();
    private final Map<UUID, Double> dealt = new HashMap<>();
    private SeededRandom brain;
    /** An Orrery relocating: where it reassembles, and when it next goes. A Roller: when its roll ends or starts. */
    private Vec3 relocateTo;
    private long nextRelocate, rollUntil, rollFrom;
    private Vec3 rollAim;
    /** How fast it's going (server): it eases into and out of its pace rather than starting and stopping dead. */
    private Vec3 vel = Vec3.ZERO;
    /** A Roller there (or rolled long enough): it's coasting to a stop before it opens. */
    private boolean braking;
    // Each side's own reckoning of how it moves, from where it has gone (so the client's follows its smoothed
    // position): its pace (0-1, eased), how far a Coil's spine wave has travelled and how far a Roller has rolled.
    private double pace, paceO, wave, waveO, rolled, rolledO;
    /** The Crucible it fights in (-1: none), and whether its plates are closed round its cores (a Lantern). */
    private int crucible = -1;
    private boolean warded;

    /** A move under way: told at {@code start}, landing at {@code fire}. */
    private static final class Active {
        final Move move;
        final int part, copies;
        final long start, fire;
        final LivingEntity target;
        Vec3 aim;

        Active(Move move, int part, int copies, long start, long fire, LivingEntity target, Vec3 aim) {
            this.move = move;
            this.part = part;
            this.copies = copies;
            this.start = start;
            this.fire = fire;
            this.target = target;
            this.aim = aim;
        }
    }

    // The parsed genome, cached against the tag it came from (both sides).
    private CompoundTag parsedFrom;
    private HegemonGenome genome;
    private CompoundTag aliveFrom;
    private boolean[] alive;
    /** Buds out on a Recursion (rf263): they and what hangs from them are drawn, hit and moved by their own bodies. */
    private long[] away;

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
        entityData.define(ACT, REST);
        entityData.define(ACT_TICK, 0);
        entityData.define(PHASE, 1);
        entityData.define(FOCUS, -1);
        entityData.define(FOCUS_TICK, 0);
        entityData.define(FEET, new CompoundTag());
    }

    /** Grows it from {@code g}, for {@code hive}, its arena centred on {@code home} with {@code radius}. */
    public void setup(HegemonGenome g, long hive, BlockPos home, int radius) {
        this.strain = g.strain();
        this.aspect = g.aspect();
        this.hive = hive;
        this.home = home;
        this.radius = radius;
        entityData.set(GENOME, write(g));
        getAttribute(Attributes.ARMOR).setBaseValue(Hegemon.armour(strain));
        full = Hegemon.health(strain, Math.max(1, level() instanceof ServerLevel l ? arena(l).size() : 1));
        health = new HegemonHealth(g, full, full);
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(Math.min(full, healthCap()));
        syncHealth();
        Blight.sovereign(this, strain, aspect, hive);
        placeParts();
    }

    // --- its Crucible -------------------------------------------------------------------------------------------

    public void setCrucible(int id) {
        crucible = id;
    }

    public int crucible() {
        return crucible;
    }

    public long hive() {
        return hive;
    }

    /** Its plates closed round its cores (a Lantern): no blow gets in. */
    public void ward(boolean on) {
        warded = on;
    }

    /** Its tell flares on part {@code part} (a set piece's). */
    public void focusOn(int part) {
        entityData.set(FOCUS, part);
        entityData.set(FOCUS_TICK, (int) level().getGameTime());
    }

    /** It brings its cores into reach now (a set piece's prize). */
    public void exposeNow() {
        if (act() == REST) expose();
    }

    /** Heals its standing cores by {@code share} of their health (buds come home). */
    public void healCores(double share) {
        if (health == null) return;
        health.healCores(share);
        syncHealth();
    }

    /** Its cores, standing or not. */
    public List<Integer> coreParts() {
        return health == null ? List.of() : health.coreParts();
    }

    /** A conduit's work: one broken plate or cage bar on core {@code core} regrows. The part, or -1. */
    public int regrowPart(int core) {
        if (health == null || rewriting()) return -1;
        int i = health.regrow(core);
        if (i >= 0) syncHealth();
        return i;
    }

    /** Buds {@code parts} go out on a Recursion (rf263), or all come home ({@code parts} empty). */
    public void away(List<Integer> parts) {
        HegemonGenome g = genome();
        if (g == null) return;
        if (parts.isEmpty()) {
            away = null;
        } else {
            away = new long[(g.parts().size() + 63) / 64];
            for (int i : parts) if (i >= 0 && i < g.parts().size()) away[i / 64] |= 1L << (i % 64);
        }
        syncHealth();
    }

    /** The core part {@code part} hangs from (itself, if it's one); -1 for none. */
    public int coreOf(int part) {
        HegemonGenome g = genome();
        if (g == null || part < 0 || part >= g.parts().size()) return -1;
        for (int a = part; a >= 0; a = g.parts().get(a).parent()) if (g.parts().get(a).kind() == HegemonPart.Kind.CORE) return a;
        return -1;
    }

    /**
     * A shot from one of its hall's lenses (rf263, Jams's answer 68B): the hall's own light, straight through its
     * armour and its closed plates, a share of its full health off core {@code core}, and it comes down.
     */
    public void lensStruck(int core, double share, Player by) {
        if (health == null || rewriting() || isDeadOrDying()) return;
        boolean was = warded;
        warded = false;
        invulnerableTime = 0;
        pierce = true;
        try {
            hurtPart(core, damageSources().playerAttack(by), (float) (full * share));
        } finally {
            pierce = false;
            warded = was;
        }
        exposeNow();
    }

    /** Whether the blow being taken now ignores its armour (a lens's). */
    private boolean pierce;

    /** Its hitboxes in the world now (what it breaks lattice with). */
    public List<AABB> partBoxes() {
        List<AABB> out = new ArrayList<>();
        for (HegemonPartEntity p : parts) if (p.index() >= 0) out.add(p.getBoundingBox());
        return out;
    }

    /** Who it fights: the players in its arena who can be hurt. */
    public List<ServerPlayer> fighters(ServerLevel level) {
        return arena(level);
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
            long[] bits = t.contains("A") ? t.getLongArray("A") : null;
            if (bits != null && t.contains("W")) {
                long[] w = t.getLongArray("W");
                bits = bits.clone();
                for (int i = 0; i < bits.length && i < w.length; i++) bits[i] &= ~w[i];
            }
            alive = HegemonBoxes.alive(g.parts(), bits);
            if (alive.length != g.parts().size()) alive = HegemonBoxes.alive(g.parts(), null);
        }
        return alive;
    }

    public Aspect aspect() {
        return genome() != null ? genome().aspect() : aspect;
    }

    public int strain() {
        return genome() != null ? genome().strain() : strain;
    }

    public int phase() {
        return entityData.get(PHASE);
    }

    /** Its act ({@link #REST}, {@link #EXPOSE}, or a Rewrite's {@link #UNSPOOL}, {@link #BLUEPRINT}, {@link #ASSEMBLE}). */
    public int act() {
        return entityData.get(ACT);
    }

    /** Ticks into its act at the world's {@code time}. */
    public double actTime(double time) {
        return time - entityData.get(ACT_TICK);
    }

    /** Whether it's in a Rewrite (it can't be hurt). */
    public boolean rewriting() {
        int a = act();
        return a == UNSPOOL || a == BLUEPRINT || a == ASSEMBLE;
    }

    /** How far into its act it is (0-1): its dip, eased in and back out; a Rewrite stage's progress. */
    public double actAmount(double time) {
        double t = actTime(time);
        double f = switch (act()) {
            case EXPOSE -> t < EXPOSE_IN ? t / EXPOSE_IN : t < EXPOSE_IN + EXPOSE_HOLD || kneeling() ? 1 : 1 - (t - EXPOSE_IN - EXPOSE_HOLD) / EXPOSE_IN;
            case UNSPOOL -> t / UNSPOOL_TICKS;
            case BLUEPRINT -> t / BLUEPRINT_TICKS;
            case ASSEMBLE -> t / ASSEMBLE_TICKS;
            default -> 0;
        };
        f = Mth.clamp(f, 0, 1);
        return f * f * (3 - 2 * f);
    }

    /** The part winding up a move now (-1: none), and when it started: its tell flares on the body. */
    public int focus() {
        return entityData.get(FOCUS);
    }

    public int focusTick() {
        return entityData.get(FOCUS_TICK);
    }

    /** Its parts as they are at the world's {@code time} (ticks, with partial), in its body's frame. */
    public List<HegemonPose.Posed> pose(double time) {
        HegemonGenome g = genome();
        if (g == null) return List.of();
        int act = act();
        double f = actAmount(time);
        List<HegemonPose.Posed> posed = HegemonPose.at(g, act == EXPOSE ? HegemonPose.Act.EXPOSE : HegemonPose.Act.REST, act == EXPOSE ? f : 0, time,
                stance(g, time));
        if (act == UNSPOOL) return HegemonPose.unspool(posed, f);
        if (act == ASSEMBLE) return HegemonPose.unspool(posed, 1 - f);
        return posed;
    }

    // The parsed feet, cached against their tag.
    private CompoundTag feetFrom;
    private List<HegemonGait.Foot> feetParsed = List.of();

    /** A Strider's planted feet (synced; the same on both sides). */
    public List<HegemonGait.Foot> feet() {
        CompoundTag t = entityData.get(FEET);
        if (t != feetFrom) {
            feetFrom = t;
            List<HegemonGait.Foot> out = new ArrayList<>();
            long[] l = t.getLongArray("F");
            for (int i = 0; i + 7 < l.length; i += 8) {
                out.add(new HegemonGait.Foot((int) l[i], new V3(Double.longBitsToDouble(l[i + 2]), Double.longBitsToDouble(l[i + 3]), Double.longBitsToDouble(l[i + 4])),
                        new V3(Double.longBitsToDouble(l[i + 5]), Double.longBitsToDouble(l[i + 6]), Double.longBitsToDouble(l[i + 7])), l[i + 1]));
            }
            feetParsed = out;
        }
        return feetParsed;
    }

    private void setFeet(List<HegemonGait.Foot> feet) {
        long[] l = new long[feet.size() * 8];
        int i = 0;
        for (HegemonGait.Foot f : feet) {
            l[i++] = f.part();
            l[i++] = f.start();
            for (V3 v : new V3[]{f.from(), f.to()}) {
                l[i++] = Double.doubleToRawLongBits(v.x());
                l[i++] = Double.doubleToRawLongBits(v.y());
                l[i++] = Double.doubleToRawLongBits(v.z());
            }
        }
        CompoundTag t = new CompoundTag();
        t.putLongArray("F", l);
        entityData.set(FEET, t);
    }

    /** Whether it's a Strider down on its knees (half its legs cut). */
    public boolean kneeling() {
        HegemonGenome g = genome();
        return g != null && HegemonGait.kneels(g, alive());
    }

    /** How it stands in the world at {@code time}: a Strider's feet and list, a Roller's roll, a Coil's pace. */
    private HegemonPose.Stance stance(HegemonGenome g, double time) {
        double pt = Mth.clamp(time - level().getGameTime(), 0, 1);
        Vec3 o = getPosition((float) pt);
        double yaw = Mth.rotLerp((float) pt, yRotO, getYRot());
        java.util.Map<Integer, V3> feet = java.util.Map.of();
        double[] list = {1, 0, 0};
        if (g.locomotion() == Locomotion.STRIDER) {
            feet = HegemonGait.inBody(feet(), new V3(o.x, o.y, o.z), yaw, time, 1 + Hegemon.span(strain()) * 0.04);
            list = HegemonGait.list(g, alive());
        }
        return new HegemonPose.Stance(feet, new V3(list[0], 0, list[1]), list[2],
                g.locomotion() == Locomotion.ROLLER ? Mth.lerp(pt, rolledO, rolled) : Double.NaN, Mth.lerp(pt, paceO, pace),
                g.locomotion() == Locomotion.COIL ? Mth.lerp(pt, waveO, wave) : Double.NaN);
    }

    /**
     * A point of its body's frame in the world, its body turned to {@code yaw} (degrees) about {@code origin}: the
     * same turn its renderer gives the pose (YP by -yaw).
     */
    public static Vec3 world(V3 v, Vec3 origin, float yaw) {
        double a = Math.toRadians(-yaw), c = Math.cos(a), s = Math.sin(a);
        return new Vec3(origin.x + v.x() * c + v.z() * s, origin.y + v.y(), origin.z - v.x() * s + v.z() * c);
    }

    /** Where a part is in the world now ({@code pt} partial): a long part's far end (where its moves come from), else its middle. */
    public Vec3 partPoint(int index, float pt) {
        List<HegemonPose.Posed> posed = pose(level().getGameTime() + pt);
        Vec3 o = getPosition(pt);
        float yaw = Mth.rotLerp(pt, yRotO, getYRot());
        if (index < 0 || index >= posed.size()) return posed.isEmpty() ? o : world(posed.get(0).at(), o, yaw);
        HegemonPose.Posed p = posed.get(index);
        return world(p.end(), o, yaw);
    }

    /** Where its strikes come from on the client: the part winding up, or its root core. */
    public Vec3 focusPoint(float pt) {
        return partPoint(Math.max(0, focus()), pt);
    }

    /** Its reach out from its middle, for culling and its arena. */
    public double span() {
        return Hegemon.span(strain()) * 0.5 + 6;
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

    /** Its hitboxes now, in the world (none while it Rewrites). */
    private List<AABB> boxes() {
        List<AABB> out = new ArrayList<>();
        HegemonGenome g = genome();
        if (g == null || rewriting()) return out;
        Vec3 o = position();
        float yaw = getYRot();
        for (HegemonBoxes.Box b : HegemonBoxes.of(pose(level().getGameTime()), alive(), Math.min(BOXES, Hegemon.hitboxes(strain())))) {
            Vec3 a = world(b.a(), o, yaw), e = world(b.b(), o, yaw);
            double[] ext;
            if (b.normal() != null) {
                Vec3 n = world(b.normal(), Vec3.ZERO, yaw);
                ext = HegemonBoxes.extent(new HegemonBoxes.Box(b.index(), b.a(), b.b(), b.radius(), new V3(n.x, n.y, n.z)));
            } else ext = HegemonBoxes.extent(b);
            out.add(new AABB(Math.min(a.x, e.x) - ext[0], Math.min(a.y, e.y) - ext[1], Math.min(a.z, e.z) - ext[2],
                    Math.max(a.x, e.x) + ext[0], Math.max(a.y, e.y) + ext[1], Math.max(a.z, e.z) + ext[2]));
            boxIndex.add(b.index());
        }
        return out;
    }

    private final List<Integer> boxIndex = new ArrayList<>();

    /** Lays its hitboxes over its parts as they are posed now; the boxes it doesn't need go to its middle, unhittable. */
    private void placeParts() {
        boxIndex.clear();
        List<AABB> boxes = boxes();
        Vec3 o = position();
        for (int i = 0; i < BOXES; i++) {
            if (i < boxes.size()) parts[i].place(boxIndex.get(i), boxes.get(i));
            else parts[i].place(-1, new AABB(o, o));
        }
    }

    // --- being hit -------------------------------------------------------------------------------------------

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return hurtPart(-1, source, amount);
    }

    /** The most health the vanilla attribute allows (1024 unless a mod raised it). */
    static double healthCap() {
        Attribute a = Attributes.MAX_HEALTH;
        return a instanceof RangedAttribute r ? r.getMaxValue() : 1024;
    }

    /** Whether its cores take the exposed blow now. */
    public boolean exposed() {
        return act() == EXPOSE && actAmount(level().getGameTime()) >= EXPOSED_AT;
    }

    /**
     * A blow to part {@code index} (-1: its body as a whole, which lands on its root core). Through its part health:
     * vanilla health only shows the bar.
     */
    boolean hurtPart(int index, DamageSource source, float amount) {
        if (source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.CRAMMING) || source.is(DamageTypes.DROWN) || source.is(DamageTypes.FALL)) return false;
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurt(source, amount);
        if (level().isClientSide || health == null || isDeadOrDying()) return false;
        if (rewriting() || invulnerableTime > 10 || isInvulnerableTo(source)) return false;
        Entity by = source.getEntity();
        if (by instanceof LivingEntity le && HiveMind.kin(le)) return false; // the Blight never fights itself
        if (warded) {
            playSound(SoundEvents.SHIELD_BLOCK, 2f, 0.5f);
            invulnerableTime = 20;
            return true; // its plates are closed round its cores
        }
        float a = pierce ? amount : CombatRules.getDamageAfterAbsorb(amount, getArmorValue(), (float) getAttributeValue(Attributes.ARMOR_TOUGHNESS));
        // A Mast in its Crucible shields the core it stands by (rf263).
        if (!pierce && level() instanceof ServerLevel sl) a *= (float) com.jams.relicforge.blight.CrucibleWorks.shield(sl, this, index < 0 ? 0 : index);
        HegemonHealth.Hit hit = health.hit(index < 0 ? 0 : index, a, exposed());
        if (hit.dealt() <= 0 && hit.severed().isEmpty()) {
            playSound(SoundEvents.AMETHYST_BLOCK_HIT, 2f, 0.4f);
            invulnerableTime = 20;
            return true; // a blow on something that holds: it rings, but it doesn't flinch
        }
        invulnerableTime = 20;
        hurtDuration = 10;
        hurtTime = 10;
        level().broadcastDamageEvent(this, source);
        if (by instanceof LivingEntity le) {
            setLastHurtByMob(le);
            dealt.merge(le.getUUID(), hit.dealt(), Double::sum);
        }
        if (by instanceof Player p) {
            lastHurtByPlayer = p;
            lastHurtByPlayerTime = 100;
        }
        HegemonPart part = genome().parts().get(index < 0 ? 0 : index);
        playSound(part.kind() == HegemonPart.Kind.CORE ? SoundEvents.SCULK_SHRIEKER_BREAK : SoundEvents.AMETHYST_BLOCK_HIT, 2f, 0.6f);
        if (!hit.severed().isEmpty()) severed(hit.severed());
        syncHealth();
        if (health.dead()) {
            setHealth(0);
            die(source);
            return true;
        }
        int phase = HegemonHealth.phase(health.bar());
        if (phase > phase()) rewrite(phase);
        return true;
    }

    /** Its vanilla health and synced parts, from its part health. */
    private void syncHealth() {
        if (health == null) return;
        setHealth((float) Math.max(health.dead() ? 0 : 0.5, getMaxHealth() * health.bar()));
        CompoundTag a = new CompoundTag();
        a.putLongArray("A", health.cutBits());
        if (away != null) a.putLongArray("W", away);
        entityData.set(ALIVE, a);
    }

    /** Parts broken off: what hangs from them falls away in flakes rising, and the moves they gave go with them. */
    private void severed(List<Integer> broke) {
        if (!(level() instanceof ServerLevel level)) return;
        HegemonGenome g = genome();
        List<HegemonPose.Posed> posed = pose(level.getGameTime());
        Vec3 o = position();
        float yaw = getYRot();
        int c = aspect().colour;
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f), 1.6f);
        for (int b : broke) {
            for (HegemonPose.Posed p : posed) {
                if (!hangsFrom(g, p.index(), b)) continue;
                Vec3 a = world(p.at(), o, yaw), e = world(p.end(), o, yaw);
                int n = 2 + (int) (a.distanceTo(e) / 1.5);
                for (int i = 0; i <= n; i++) {
                    Vec3 at = a.lerp(e, i / (double) n);
                    level.sendParticles(dust, at.x, at.y, at.z, 3, 0.3, 0.3, 0.3, 0);
                    level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 1, 0.2, 0.2, 0.2, 0.03);
                }
            }
            Vec3 at = partPoint(b, 0);
            com.jams.relicforge.blight.CrucibleWorks.shard(level, this, g.parts().get(b), at);
            playSound(SoundEvents.GLASS_BREAK, 3f, 0.5f);
            level.playSound(null, at.x, at.y, at.z, SoundEvents.SCULK_SHRIEKER_BREAK, net.minecraft.sounds.SoundSource.HOSTILE, 3f, 0.4f);
            ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> this),
                    new BlightStrikePacket(BlightStrikePacket.TEAR, getId(), -1, at.x, at.y, at.z, c, 1));
        }
        if (focus() >= 0 && !health.alive()[focus()]) entityData.set(FOCUS, -1);
    }

    private static boolean hangsFrom(HegemonGenome g, int i, int root) {
        for (int a = i; a >= 0; a = g.parts().get(a).parent()) if (a == root) return true;
        return false;
    }

    /** Health for the players in its arena now, keeping its share. */
    private void rescale(ServerLevel level) {
        if (health == null) return;
        double real = Hegemon.health(strain, Math.max(1, arena(level).size()));
        if (full > 0 && Math.abs(real - full) > 1e-6) health.scale(real / full);
        full = real;
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(Math.min(real, healthCap()));
        syncHealth();
    }

    // --- the Rewrite ---------------------------------------------------------------------------------------------

    /**
     * Phase {@code phase} begins (section 6): it comes apart, and regrows from its grammar with a new seed, keeping
     * its class (or, in phase 3 at strain 200+, sometimes changing it), from what survived: no more cores than stand,
     * no more than 30% more parts, a level deeper.
     */
    private void rewrite(int phase) {
        entityData.set(PHASE, phase);
        active.clear();
        warded = false;
        if (level() instanceof ServerLevel sl) com.jams.relicforge.blight.Crucibles.phaseChanged(sl, this);
        entityData.set(FOCUS, -1);
        HegemonGenome g = genome();
        SeededRandom rng = new SeededRandom(Seeds.combine(g.seed(), 0x5E3A11L + phase));
        Locomotion loco = g.locomotion();
        if (phase >= 3 && strain >= 200 && rng.chance(0.5)) loco = rng.pick(List.of(Locomotion.values()));
        var limits = new HegemonGen.Limits((int) Math.ceil(health.standing() * 1.3), health.coresStanding(), 1);
        next = HegemonGen.regrow(Seeds.combine(g.seed(), phase), strain, aspect, loco, limits);
        start(UNSPOOL);
        playSound(SoundEvents.WARDEN_ROAR, 5f, 0.4f);
        playSound(SoundEvents.BEACON_DEACTIVATE, 5f, 0.5f);
    }

    /** A Rewrite moves on a stage when its time is up. */
    private void rewriteTick(ServerLevel level, long now) {
        double t = actTime(now);
        switch (act()) {
            case UNSPOOL -> {
                if (t < UNSPOOL_TICKS) return;
                if (relocateTo != null) {
                    // An Orrery comes together again elsewhere (its blueprint shows where first).
                    double y = ground(level, relocateTo);
                    setPos(relocateTo.x, Double.isNaN(y) ? relocateTo.y : y, relocateTo.z);
                    relocateTo = null;
                    start(BLUEPRINT);
                    playSound(SoundEvents.BEACON_ACTIVATE, 5f, 0.6f);
                    return;
                }
                if (next == null) next = genome();
                double cores = health.cores();
                entityData.set(GENOME, write(next));
                health = new HegemonHealth(next, cores, full);
                next = null;
                syncHealth();
                start(BLUEPRINT);
                com.jams.relicforge.blight.HegemonSetPieces.rewriting(level, this); // a Blueprint on every Rewrite (rf263)
                playSound(SoundEvents.BEACON_ACTIVATE, 5f, 0.6f);
            }
            case BLUEPRINT -> {
                if (t < BLUEPRINT_TICKS) return;
                start(ASSEMBLE);
                playSound(SoundEvents.RESPAWN_ANCHOR_CHARGE, 5f, 0.5f);
            }
            case ASSEMBLE -> {
                if (t < ASSEMBLE_TICKS) return;
                start(REST);
                // It fills in: whoever stands in its new body is struck and thrown out of it.
                boxIndex.clear();
                List<AABB> boxes = boxes();
                float dmg = (float) (Sovereign.strikeDamage(strain) * 1.5);
                for (ServerPlayer p : arena(level)) {
                    boolean in = false;
                    for (AABB b : boxes) in |= b.intersects(p.getBoundingBox());
                    if (!in) continue;
                    p.hurt(damageSources().mobAttack(this), dmg);
                    Vec3 away = p.position().subtract(position()).multiply(1, 0, 1).normalize();
                    p.setDeltaMovement(away.x * 1.6, 0.7, away.z * 1.6);
                    p.hurtMarked = true;
                }
                playSound(SoundEvents.GENERIC_EXPLODE, 4f, 0.5f);
                ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> this),
                        new BlightStrikePacket(BlightStrikePacket.SPIKE, getId(), -1, getX(), getY(), getZ(), aspect().colour, 20, (float) span()));
            }
            default -> {}
        }
    }

    // --- living --------------------------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide()) {
            voice.tick();
            stayInHall();
        }
        reckon();
        placeParts();
    }

    /** rf312: its voice, layered in the Works' grain and its body's (BlightVoices). */
    private final MobVoice voice = new MobVoice(this, net.minecraft.sounds.SoundSource.HOSTILE, () -> 0.9 + random.nextFloat() * 0.1);

    private Locomotion body() {
        HegemonGenome g = genome();
        return g == null ? Locomotion.STRIDER : g.locomotion();
    }

    /** How it moved this tick, on either side: eases its pace, runs its spine's wave on, rolls its wheel. */
    private void reckon() {
        HegemonGenome g = genome();
        if (g == null) return;
        double speed = Math.max(1e-3, HegemonGait.speed(g, alive()));
        double moved = Math.min(Math.sqrt((getX() - xo) * (getX() - xo) + (getZ() - zo) * (getZ() - zo)), speed * 2);
        paceO = pace;
        waveO = wave;
        rolledO = rolled;
        pace = Mth.lerp(0.15, pace, Mth.clamp(moved / speed, 0, 1));
        wave += 0.06 + 0.12 * pace;
        // Its wheel turns with the ground it covers (a teleport doesn't spin it: a tick's way is capped).
        rolled += moved / (Hegemon.span(strain()) * 0.3 + 1);
        if (wave > 1e4) {
            wave -= 2000 * Math.PI;
            waveO -= 2000 * Math.PI;
        }
    }

    /** Its way this tick toward {@code want} (blocks/tick): at most {@code rate} more or less than last tick's. */
    private Vec3 ease(Vec3 want, double rate) {
        Vec3 d = want.subtract(vel);
        double l = d.length();
        vel = l <= rate ? want : vel.add(d.scale(rate / l));
        return vel;
    }

    private void start(int act) {
        entityData.set(ACT, act);
        entityData.set(ACT_TICK, (int) level().getGameTime());
    }

    private BlockPos centre() {
        return home != null ? home : blockPosition();
    }

    /** Who it fights: players in its arena who can be hurt. */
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

    /** Whom it turns to: the nearest player in reach, creative ones too (so it can be looked at). */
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
        if (health == null) health = new HegemonHealth(g, full = Hegemon.health(strain, 1), full);
        if (brain == null) brain = new SeededRandom(Seeds.combine(g.seed(), getUUID().getLeastSignificantBits()));
        if (now % 100 == 0) rescale(level);
        com.jams.relicforge.blight.Crucibles.tend(level, this, now);
        if (isRemoved()) return;
        boolean setPiece = com.jams.relicforge.blight.HegemonSetPieces.tick(level, this, now);
        if (rewriting()) {
            rewriteTick(level, now);
            return;
        }
        LivingEntity target = getTarget();
        if (now % 20 == 0 || target == null || !target.isAlive()) {
            target = nearest(level);
            setTarget(target);
        }
        long since = now - entityData.get(ACT_TICK);
        boolean kneel = kneeling();
        if (kneel && act() != EXPOSE) {
            expose(); // half its legs gone: down it goes, and stays
            playSound(SoundEvents.WARDEN_ROAR, 4f, 1.2f);
        } else if (act() == EXPOSE && since >= EXPOSE_IN * 2 + EXPOSE_HOLD && !kneel) {
            start(REST);
        } else if (act() == REST && since >= EXPOSE_EVERY && target != null && g.locomotion() != Locomotion.ROLLER) {
            expose();
        }
        Vec3 before = position();
        if (setPiece) {
            // It holds its ground while a set piece plays.
            if (target != null) face(target.position(), 0.6f);
            if (g.locomotion() == Locomotion.STRIDER) feet(level, g, now, Vec3.ZERO);
            moves(level, g, now);
            return;
        }
        switch (g.locomotion()) {
            case DRIFTER -> {
                if (target != null) face(target.position(), 1.2f);
                drift(level, g, target);
            }
            case STRIDER -> {
                if (target != null) face(target.position(), 0.8f);
                walk(level, g, target, 0.35, 0.1);
                feet(level, g, now, position().subtract(before));
            }
            case COIL -> {
                if (target != null) face(target.position(), 1.5f);
                walk(level, g, target, 0.3, 0.12);
            }
            case ROLLER -> roll(level, g, target, now);
            case ORRERY -> {
                if (target != null) face(target.position(), 0.4f);
                walk(level, g, target, 0.4, 0.04);
                if (target != null && now >= nextRelocate) relocate(level, target, now);
            }
            case ANCHOR -> {
                if (target != null) face(target.position(), 0.3f);
            }
        }
        moves(level, g, now);
    }

    /** It brings its cores into reach. */
    private void expose() {
        start(EXPOSE);
        playSound(SoundEvents.WARDEN_SONIC_CHARGE, 3f, 0.5f);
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
        if (target != null && act() == REST) {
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

    /**
     * Walking (a Strider over its legs, a Coil slithering, an Orrery's slow drift): after its target to a standoff of
     * {@code stand} of its span, at its class's speed (still while it's down), keeping {@code settle} of the way to
     * its height over the ground each tick, never out of its arena.
     */
    private void walk(ServerLevel level, HegemonGenome g, LivingEntity target, double stand, double settle) {
        Vec3 pos = position();
        Vec3 want = Vec3.ZERO;
        double speed = HegemonGait.speed(g, alive());
        if (target != null && act() == REST && speed > 0) {
            Vec3 to = target.position().subtract(pos).multiply(1, 0, 1);
            double d = to.length(), keep = Hegemon.span(strain) * stand;
            if (d > keep + 2) want = to.normalize().scale(Math.min(speed, (d - keep) * 0.03));
            else if (d < keep - 4) want = to.normalize().scale(-speed * 0.5);
        }
        Vec3 c = Vec3.atBottomCenterOf(centre());
        Vec3 next = pos.add(ease(want, Math.max(0.004, speed * 0.06)));
        if (next.multiply(1, 0, 1).distanceTo(c.multiply(1, 0, 1)) > radius) {
            next = pos;
            vel = Vec3.ZERO;
        }
        double ground = ground(level, next);
        double y = Double.isNaN(ground) ? next.y : Mth.lerp(settle, next.y, ground);
        setPos(next.x, y, next.z);
        setDeltaMovement(Vec3.ZERO);
    }

    /** A Strider's feet: planted where they stand, stepping on the counts toward where its body has gone. */
    private void feet(ServerLevel level, HegemonGenome g, long now, Vec3 moved) {
        V3 o = new V3(getX(), getY(), getZ());
        java.util.function.ToDoubleBiFunction<Double, Double> ground = (x, z) -> ground(level, new Vec3(x, getY() + 2, z));
        List<HegemonGait.Foot> was = feet();
        List<HegemonGait.Foot> now2 = was.isEmpty() ? HegemonGait.plant(g, o, getYRot(), ground)
                : HegemonGait.step(g, alive(), was, o, getYRot(), new V3(moved.x, 0, moved.z), now, ground);
        if (!now2.equals(was)) {
            setFeet(now2);
            for (HegemonGait.Foot f : now2) {
                if (f.start() == now) level.playSound(null, f.to().x(), f.to().y(), f.to().z(), SoundEvents.RAVAGER_STEP,
                        net.minecraft.sounds.SoundSource.HOSTILE, 1.6f, 0.5f);
            }
        }
    }

    /**
     * A Roller's way: it turns its axle across its way, rolls at a point by its target for a few seconds, then stops
     * and unfolds over its hub (its core in reach while it's open, and its moves come then), and goes again.
     */
    private void roll(ServerLevel level, HegemonGenome g, LivingEntity target, long now) {
        if (act() != REST) {
            vel = Vec3.ZERO; // open: it stays put
            braking = false;
            return;
        }
        double speed = HegemonGait.speed(g, alive());
        if (braking) {
            // Coasting to a stop, then it opens.
            walkBy(level, ease(Vec3.ZERO, Math.max(0.004, speed * 0.05)));
            if (vel.length() < 0.01) {
                braking = false;
                vel = Vec3.ZERO;
                rollFrom = now + EXPOSE_IN * 2 + EXPOSE_HOLD + 20;
                expose();
            }
            return;
        }
        if (rollAim == null) {
            if (target == null || now < rollFrom) return;
            Vec3 off = new Vec3(brain.nextDouble() - 0.5, 0, brain.nextDouble() - 0.5).normalize().scale(Hegemon.span(strain) * 0.3);
            rollAim = target.position().add(off);
            rollUntil = now + 100;
        }
        Vec3 to = rollAim.subtract(position()).multiply(1, 0, 1);
        if (to.length() < 1.5 || now >= rollUntil) {
            // There (or rolled long enough): it brakes, and opens once it's still.
            rollAim = null;
            braking = true;
            return;
        }
        // Its axle across its way: its body's x runs the way it rolls.
        float want = (float) Math.toDegrees(Math.atan2(to.z, to.x));
        float yaw = Mth.approachDegrees(getYRot(), want, 6);
        setYRot(yaw);
        yBodyRot = yaw;
        yHeadRot = yaw;
        // Turning first (it slows while it does), then it picks up speed along its new way, easing off as it nears.
        boolean turning = Math.abs(Mth.wrapDegrees(yaw - want)) > 20;
        double d = to.length();
        Vec3 aim = turning ? Vec3.ZERO : to.scale(Math.min(speed, d * 0.06) / d);
        walkBy(level, ease(aim, Math.max(0.004, speed * 0.05)));
    }

    /** Moves it {@code by} over the ground, keeping to its height over it, never out of its arena. */
    private void walkBy(ServerLevel level, Vec3 by) {
        Vec3 pos = position();
        Vec3 next = pos.add(by.x, 0, by.z);
        Vec3 c = Vec3.atBottomCenterOf(centre());
        if (next.multiply(1, 0, 1).distanceTo(c.multiply(1, 0, 1)) > radius) {
            next = pos;
            vel = Vec3.ZERO;
        }
        double ground = ground(level, next);
        setPos(next.x, Double.isNaN(ground) ? next.y : Mth.lerp(0.2, next.y, ground), next.z);
        setDeltaMovement(Vec3.ZERO);
    }

    /** An Orrery relocates: it comes apart, shows its blueprint where it's going, and comes together there. */
    private void relocate(ServerLevel level, LivingEntity target, long now) {
        nextRelocate = now + 520;
        double a = brain.nextDouble() * Math.PI * 2, d = Hegemon.span(strain) * 0.4;
        Vec3 at = target.position().add(Math.cos(a) * d, 0, Math.sin(a) * d);
        Vec3 c = Vec3.atBottomCenterOf(centre());
        if (at.multiply(1, 0, 1).distanceTo(c.multiply(1, 0, 1)) > radius) return;
        relocateTo = at;
        active.clear();
        start(UNSPOOL);
        playSound(SoundEvents.BEACON_DEACTIVATE, 4f, 0.7f);
    }

    /**
     * The top of the ground under {@code at}, looking from a little over it down 24, or NaN for none. In a Crucible
     * it is never under the hall's floor (rf553): a Tessellate hole it wanders over, or a ramp down, doesn't take it
     * into the undercroft.
     */
    private double ground(ServerLevel level, Vec3 at) {
        double floor = hallFloor();
        BlockPos.MutableBlockPos p = BlockPos.containing(at.x, Math.max(at.y, Double.isNaN(floor) ? at.y : floor) + 4, at.z).mutable();
        for (int i = 0; i < 28; i++, p.move(0, -1, 0)) {
            BlockState s = level.getBlockState(p);
            if (s.blocksMotion()) return Double.isNaN(floor) ? p.getY() + 1 : Math.max(floor, p.getY() + 1);
        }
        return floor;
    }

    /** Its Crucible hall's floor (where it rose), or NaN outside one. */
    private double hallFloor() {
        return crucible >= 0 && home != null ? home.getY() : Double.NaN;
    }

    /**
     * rf553: a Crucible's Hegemon is never under its hall's floor or out of its hall. One that got there (fell into
     * the undercroft through Tessellate's holes before rf553, or was pushed) is put back on the floor at once,
     * in the middle if it had left the hall.
     */
    private void stayInHall() {
        double floor = hallFloor();
        if (Double.isNaN(floor)) return;
        Vec3 c = Vec3.atBottomCenterOf(home);
        boolean out = Math.hypot(getX() - c.x, getZ() - c.z) > radius + 6;
        if (!out && getY() >= floor - 0.5) return;
        double x = out ? c.x : getX(), z = out ? c.z : getZ();
        setPos(x, Math.max(floor, getY()), z);
        setDeltaMovement(Vec3.ZERO);
        vel = Vec3.ZERO;
        rollAim = null;
        if (!feet().isEmpty()) setFeet(List.of()); // its feet plant again where it stands
    }

    // --- its moves -----------------------------------------------------------------------------------------------

    /**
     * On the beat, if its attention allows, it starts a move from what it still has, at one of the players in its
     * arena (its cores at whoever hurt it most); each move lands when its tell is done.
     */
    private void moves(ServerLevel level, HegemonGenome g, long now) {
        boolean[] alive = alive();
        for (var it = active.iterator(); it.hasNext(); ) {
            Active a = it.next();
            if (a.part >= alive.length || !alive[a.part]) {
                it.remove(); // its part was cut off mid-tell: the move is gone with it
                continue;
            }
            if (a.move == Move.BEAM && now == a.fire - 7 && a.target != null) {
                a.aim = a.target.getEyePosition(); // the line locks
                send(BlightStrikePacket.MARK, null, a.aim, 7, 1.2f);
            }
            if (now >= a.fire) {
                land(level, a);
                it.remove();
            }
        }
        if (!HegemonMoves.onBeat(now)) return;
        // While a set piece plays its moves carry on at half tempo, one at a time (rf263, Jams's answer 70B).
        boolean busy = com.jams.relicforge.blight.HegemonSetPieces.busy(this);
        if (busy && (now / HegemonMoves.BEAT) % 2 == 1) return;
        // A Drifter holds still while it dips (your window); a Roller attacks only once it has stopped and opened.
        boolean open = act() == EXPOSE;
        if (g.locomotion() == Locomotion.DRIFTER && open || g.locomotion() == Locomotion.ROLLER && !open) return;
        List<ServerPlayer> players = arena(level);
        if (players.isEmpty() || active.size() >= (busy ? 1 : Hegemon.threats(phase(), players.size()))) return;
        double span = Hegemon.span(strain);
        List<HegemonPose.Posed> posed = pose(now);
        Vec3 o = position();
        float yaw = getYRot();
        LivingEntity mark = brain.pick(players);
        Map<Integer, Vec3> where = new HashMap<>();
        java.util.function.IntFunction<Vec3> at = i -> where.computeIfAbsent(i, k -> world(posed.get(k).end(), o, yaw));
        java.util.function.ToIntFunction<HegemonMoves.Option> nearestPart = opt -> {
            int best = opt.parts().get(0);
            double bd = Double.MAX_VALUE;
            for (int i : opt.parts()) {
                double d = at.apply(i).distanceToSqr(mark.position());
                if (d < bd) {
                    bd = d;
                    best = i;
                }
            }
            return best;
        };
        HegemonMoves.Option pick = HegemonMoves.pick(HegemonMoves.options(g, alive), readyAt, now,
                opt -> at.apply(nearestPart.applyAsInt(opt)).distanceTo(mark.position()),
                opt -> HegemonMoves.reach(opt.move(), g.parts().get(nearestPart.applyAsInt(opt)), span), brain);
        if (pick == null) return;
        LivingEntity target = mark;
        if (pick.move() == Move.BEAM) target = topDamager(players, mark);
        int part = nearestPart.applyAsInt(pick);
        readyAt[pick.move().ordinal()] = now + pick.move().cooldown;
        int tell = Hegemon.tell(strain);
        Active a = new Active(pick.move(), part, pick.copies(), now, now + tell, target, target.position());
        com.jams.relicforge.rite.MimicryService.witnessHegemon(this, pick.move().name().toLowerCase(java.util.Locale.ROOT)); // rf443
        active.add(a);
        entityData.set(FOCUS, part);
        entityData.set(FOCUS_TICK, (int) now);
        tell(level, a, tell);
    }

    private LivingEntity topDamager(List<ServerPlayer> players, LivingEntity fallback) {
        LivingEntity best = fallback;
        double most = 0;
        for (ServerPlayer p : players) {
            double d = dealt.getOrDefault(p.getUUID(), 0.0);
            if (d > most) {
                most = d;
                best = p;
            }
        }
        return best;
    }

    private void send(int kind, Entity target, Vec3 at, int ticks, float size) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> this),
                new BlightStrikePacket(kind, getId(), target == null ? -1 : target.getId(), at.x, at.y, at.z, aspect().colour, ticks, size));
    }

    private float damage(Active a) {
        // Charged while a lit conduit feeds the core its part hangs from (rf263).
        double charge = level() instanceof ServerLevel sl ? com.jams.relicforge.blight.CrucibleWorks.charge(sl, this, a.part) : 1;
        return (float) (HegemonMoves.damage(a.move, strain, a.copies) * charge);
    }

    private Vec3 groundUnder(ServerLevel level, Vec3 at) {
        double y = ground(level, new Vec3(at.x, Math.max(at.y, getY()), at.z));
        return new Vec3(at.x, Double.isNaN(y) ? getY() : y, at.z);
    }

    /** A move's tell: its part flares (synced focus), and the ground or the air shows where it will land. */
    private void tell(ServerLevel level, Active a, int tell) {
        Vec3 from = partPoint(a.part, 0);
        switch (a.move) {
            case BEAM -> {
                send(BlightStrikePacket.CHARGE, a.target, from, tell, 1);
                playSound(SoundEvents.BEACON_POWER_SELECT, 3f, 1.6f);
            }
            case PULSE -> send(BlightStrikePacket.MARK, null, groundUnder(level, from), tell,
                    (float) HegemonMoves.reach(Move.PULSE, genome().parts().get(a.part), Hegemon.span(strain)));
            case LANCE, LASH, DIVE -> send(BlightStrikePacket.MARK, null, a.aim, tell, a.move == Move.DIVE ? 2.2f : 1.8f);
            case SLAM -> {
                double r = 2.5 + genome().parts().get(a.part).size() * 0.6;
                BlightSetPieces.strike(level, this, a.aim, r, damage(a), tell, aspect().colour);
            }
            case TETHER -> send(BlightStrikePacket.TETHER, a.target, from, tell, 0);
            case VOLLEY -> volley(level, a, from, tell);
        }
        playSound(SoundEvents.SCULK_CLICKING, 2.5f, 0.6f);
    }

    /** The crown's spokes, struck from where it hangs out along the ground: the ground between them is safe. */
    private void volley(ServerLevel level, Active a, Vec3 from, int tell) {
        Vec3 base = groundUnder(level, from);
        double reach = HegemonMoves.reach(Move.VOLLEY, genome().parts().get(a.part), Hegemon.span(strain));
        double turn = brain.nextDouble() * Math.PI / 8 + Math.atan2(a.aim.z - base.z, a.aim.x - base.x);
        float dmg = damage(a);
        for (int s = 0; s < 8; s++) {
            double ang = turn + s * Math.PI / 4;
            for (double d = 3; d <= reach; d += 3.5) {
                Vec3 at = groundUnder(level, base.add(Math.cos(ang) * d, 0, Math.sin(ang) * d));
                BlightSetPieces.strike(level, this, at, 1.4, dmg, tell + (int) (d / 3), aspect().colour);
            }
        }
    }

    /** A move lands. */
    private void land(ServerLevel level, Active a) {
        Vec3 from = partPoint(a.part, 0); // (its focus stays on the part, so what it sent is drawn from there)
        float dmg = damage(a);
        switch (a.move) {
            case BEAM -> {
                Vec3 dir = a.aim.subtract(from).normalize();
                Vec3 end = from.add(dir.scale(48));
                var clip = level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
                if (clip.getType() != HitResult.Type.MISS) {
                    // Blocked: a Pylon in its Crucible with a line to both banks it round the cover (rf263).
                    Vec3 bank = a.target == null ? null : com.jams.relicforge.blight.CrucibleWorks.relay(level, this, from, a.target);
                    if (bank != null) {
                        send(BlightStrikePacket.BEAM, null, bank, 10, 1);
                        hitAlong(level, from, bank, 1.3, dmg);
                        Vec3 to = a.target.getEyePosition();
                        com.jams.relicforge.blight.CrucibleWorks.beamLine(level, this, bank, to);
                        hitAlong(level, bank, to, 1.3, dmg);
                        return;
                    }
                    end = clip.getLocation();
                }
                send(BlightStrikePacket.BEAM, null, end, 10, 1);
                hitAlong(level, from, end, 1.3, dmg);
            }
            case PULSE -> {
                Vec3 base = groundUnder(level, from);
                BlightSetPieces.wave(level, this, base, Sovereign.QUAKE_SPEED, HegemonMoves.reach(Move.PULSE, genome().parts().get(a.part),
                        Hegemon.span(strain)), dmg, aspect().colour);
            }
            case LANCE -> {
                Vec3 dir = a.aim.add(0, 1, 0).subtract(from).normalize();
                Vec3 end = a.aim.add(0, 1, 0).add(dir.scale(2));
                send(BlightStrikePacket.SPEAR, a.target, end, 8, 0);
                hitAlong(level, from, end, 1.6, dmg);
                playSound(SoundEvents.TRIDENT_THROW, 3f, 0.5f);
            }
            case LASH, DIVE -> {
                send(BlightStrikePacket.SPEAR, a.target, a.aim, 8, 0);
                hitNear(level, a.aim.add(0, 1, 0), a.move == Move.DIVE ? 2.4 : 2, dmg);
                playSound(a.move == Move.DIVE ? SoundEvents.PHANTOM_SWOOP : SoundEvents.PLAYER_ATTACK_SWEEP, 3f, 0.5f);
            }
            case SLAM -> {
                if (genome().locomotion() == Locomotion.DRIFTER && act() == REST) expose(); // it dips after its Slam
            }
            case TETHER -> {
                LivingEntity t = a.target;
                double reach = HegemonMoves.reach(Move.TETHER, genome().parts().get(a.part), Hegemon.span(strain));
                if (t == null || !t.isAlive() || t.distanceTo(this) > reach + Hegemon.span(strain) * 0.5 || !hasLineOfSight(t)) {
                    send(BlightStrikePacket.SNAP, null, from, 1, 0);
                    return;
                }
                Vec3 pull = position().subtract(t.position()).multiply(1, 0, 1).normalize();
                t.hurt(damageSources().mobAttack(this), dmg * 0.5f);
                // Half its old throw: you land in front of it, not under it.
                t.setDeltaMovement(pull.x * 0.75, 0.35, pull.z * 0.75);
                t.hurtMarked = true;
                com.jams.relicforge.blight.BlightShoves.shoved(t, level.getGameTime());
                playSound(SoundEvents.FISHING_BOBBER_RETRIEVE, 3f, 0.4f);
            }
            case VOLLEY -> playSound(SoundEvents.TRIDENT_RIPTIDE_1, 3f, 0.6f);
        }
    }

    private boolean fair(LivingEntity v) {
        if (v == this || !v.isAlive() || HiveMind.kin(v)) return false;
        return !(v instanceof Player p) || !(p.isCreative() || p.isSpectator());
    }

    /** Hurts what stands within {@code width} of the line {@code a} to {@code b}. */
    private void hitAlong(ServerLevel level, Vec3 a, Vec3 b, double width, float dmg) {
        AABB box = new AABB(a, b).inflate(width + 1);
        Vec3 ab = b.subtract(a);
        double len2 = Math.max(1e-6, ab.lengthSqr());
        for (LivingEntity v : level.getEntitiesOfClass(LivingEntity.class, box, this::fair)) {
            Vec3 c = v.position().add(0, v.getBbHeight() * 0.5, 0);
            double t = Mth.clamp(c.subtract(a).dot(ab) / len2, 0, 1);
            if (c.distanceTo(a.add(ab.scale(t))) <= width + v.getBbWidth() * 0.5) v.hurt(damageSources().mobAttack(this), dmg);
        }
    }

    private void hitNear(ServerLevel level, Vec3 at, double r, float dmg) {
        for (LivingEntity v : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r + 1), this::fair)) {
            if (v.position().add(0, v.getBbHeight() * 0.5, 0).distanceTo(at) <= r + v.getBbWidth() * 0.5) v.hurt(damageSources().mobAttack(this), dmg);
        }
    }

    // --- its bar -------------------------------------------------------------------------------------------------

    private void bar(ServerLevel level, HegemonGenome g) {
        if (bar == null) {
            String name = g != null ? g.name() : "?";
            bar = new ServerBossEvent(Component.translatable("blight.relicforge.hegemon", name), BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.NOTCHED_10);
            bar.setDarkenScreen(true);
            bar.setCreateWorldFog(true);
        }
        if (g != null && !g.name().equals(barName)) {
            barName = g.name();
            bar.setName(Component.translatable("blight.relicforge.hegemon", barName)); // a Rewrite renames it
        }
        bar.setProgress((float) Mth.clamp(health != null ? health.bar() : getHealth() / getMaxHealth(), 0, 1));
        BlightBossBars.tended(bar, this, radius * 2 + 16);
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
        if (bar != null) BlightBossBars.done(bar);
        super.remove(reason);
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (bar != null) BlightBossBars.done(bar);
        if (!level().isClientSide()) voice.play(BlightVoices.hegemon(body(), BlightVoices.DEATH), 5f);
        if (level() instanceof ServerLevel sl) com.jams.relicforge.blight.Crucibles.won(sl, this);
        if (level() instanceof ServerLevel && health != null) {
            // It all comes apart.
            List<Integer> all = new ArrayList<>();
            all.add(0);
            severed(all);
        }
    }

    @Override
    public void playAmbientSound() {
        voice.play(BlightVoices.hegemon(body(), BlightVoices.IDLE), getSoundVolume());
    }

    @Override
    protected void playHurtSound(DamageSource source) {
        voice.play(BlightVoices.hegemon(body(), BlightVoices.HURT), getSoundVolume());
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return null;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return null;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return null;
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

    private static long[] bits(double[] d) {
        long[] out = new long[d.length];
        for (int i = 0; i < d.length; i++) out[i] = Double.doubleToRawLongBits(d[i]);
        return out;
    }

    private static double[] doubles(long[] l) {
        double[] out = new double[l.length];
        for (int i = 0; i < l.length; i++) out[i] = Double.longBitsToDouble(l[i]);
        return out;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.put("Genome", entityData.get(GENOME).copy());
        if (next != null) tag.put("Next", write(next));
        tag.putInt("Strain", strain);
        tag.putString("Aspect", aspect.id());
        tag.putLong("Hive", hive);
        if (home != null) tag.putLong("Home", home.asLong());
        tag.putInt("Radius", radius);
        tag.putInt("Phase", phase());
        tag.putInt("Act", act());
        tag.putDouble("Full", full);
        tag.putInt("Crucible", crucible);
        if (health != null) {
            tag.putLongArray("Hp", bits(health.health()));
            tag.putLongArray("Max", bits(health.maxima()));
            tag.putLongArray("Cut", health.cutBits());
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(GENOME, tag.getCompound("Genome"));
        next = tag.contains("Next") ? read(tag.getCompound("Next")) : null;
        strain = tag.contains("Strain") ? tag.getInt("Strain") : Hegemon.MIN_STRAIN;
        aspect = Aspect.byId(tag.getString("Aspect"));
        hive = tag.getLong("Hive");
        home = tag.contains("Home") ? BlockPos.of(tag.getLong("Home")) : null;
        radius = tag.contains("Radius") ? tag.getInt("Radius") : 48;
        entityData.set(PHASE, Math.max(1, tag.getInt("Phase")));
        full = tag.contains("Full") ? tag.getDouble("Full") : Hegemon.health(strain, 1);
        crucible = tag.contains("Crucible") ? tag.getInt("Crucible") : -1;
        HegemonGenome g = genome();
        if (g != null) {
            health = tag.contains("Hp") ? new HegemonHealth(g, doubles(tag.getLongArray("Hp")), doubles(tag.getLongArray("Max")), tag.getLongArray("Cut"))
                    : new HegemonHealth(g, full, full);
            syncHealth();
        }
        // A Rewrite cut short by unloading picks up where it was.
        int act = tag.getInt("Act");
        entityData.set(ACT, act == EXPOSE ? REST : act);
        entityData.set(ACT_TICK, (int) level().getGameTime());
    }
}
