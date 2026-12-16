package com.jams.relicforge.entity;

import com.jams.relicforge.RelicContent;
import com.jams.relicforge.bearer.BearerData;
import com.jams.relicforge.bearer.BearerEvents;
import com.jams.relicforge.bearer.RelicBearer;
import com.jams.relicforge.core.facsimile.BodyAnimator;
import com.jams.relicforge.core.facsimile.BodyAssembly;
import com.jams.relicforge.core.facsimile.BodyFrame;
import com.jams.relicforge.core.facsimile.BodyClearance;
import com.jams.relicforge.core.facsimile.BodyPose;
import com.jams.relicforge.core.facsimile.HitParts;
import com.jams.relicforge.core.facsimile.FacsimileKit;
import com.jams.relicforge.core.facsimile.HandRig;
import com.jams.relicforge.core.facsimile.SurfaceFrame;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.core.facsimile.Hold;
import com.jams.relicforge.core.facsimile.Trail;
import com.jams.relicforge.core.facsimile.Reach;
import com.jams.relicforge.core.facsimile.LimbRig;
import com.jams.relicforge.core.facsimile.MeleeReach;
import com.jams.relicforge.core.facsimile.BodyGenerator;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.SeaForm;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.facsimile.BodyStats;
import com.jams.relicforge.core.facsimile.BodyTraits;
import com.jams.relicforge.core.facsimile.Squeeze;
import net.minecraft.util.Mth;
import com.jams.relicforge.core.random.SeededRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.Direction;
import java.util.UUID;

/**
 * The Facsimile: something trying to be a person and getting it wrong. Its body is rolled from
 * datapack parts (core.facsimile) like a relic is rolled from axes, so no two match; its numbers
 * come from those parts, and it always carries relics leaning the way its body does (eyes towards
 * beams, mouths towards drains).
 *
 * Quirks (one or two per body) shape how it hunts:
 *   unseen   only moves while nobody is looking at it, and quickly when nobody is
 *   stare    stops dead and stares when it first sees you, then rushes
 *   owl      its head turns all the way round to keep you in view
 *   mimic    plays your sounds back from out of sight: footsteps, eating, doors, chests
 *   stalker  keeps its distance and follows, freezing when caught, until it decides to commit
 *   mirror   moves when you move and stops when you stop
 *
 * Some parts change how it gets about (core.facsimile.BodyTraits): wings carry it up after you and let
 * it glide down, gills and fins make it a swimmer that breathes water, blisters burst when it's hit.
 * The sunken and winged kinds (their own entity types, for where they spawn) are always grown them.
 */
public class Facsimile extends Monster {
    private static final EntityDataAccessor<String> BODY = SynchedEntityData.defineId(Facsimile.class, EntityDataSerializers.STRING);
    /** Secrets carriers (rf654): a name badge's House Script glyphs, comma-separated (-1 scratched off); "" for none. */
    private static final EntityDataAccessor<String> BADGE = SynchedEntityData.defineId(Facsimile.class, EntityDataSerializers.STRING);
    /**
     * Bit 0: holding still (a quirk froze it). Bit 1: winding up a relic. Bit 2: rushing. Bit 3: mutating.
     * Bit 4: emerging. Bit 5: climbing a wall ({@link #CLIMBING}). Bit 6: clinging to a ceiling ({@link #CLINGING}).
     */
    private static final EntityDataAccessor<Byte> STATE = SynchedEntityData.defineId(Facsimile.class, EntityDataSerializers.BYTE);
    /** The entity id of what it's after (-1: nothing), so clients can have it reach for it. */
    private static final EntityDataAccessor<Integer> TARGET = SynchedEntityData.defineId(Facsimile.class, EntityDataSerializers.INT);
    /** The move under way (FacsimileKit.Move ordinal + 1, 0 for none) and its phase (ordinal) * 16; and when that phase began (game time). */
    private static final EntityDataAccessor<Byte> MOVE = SynchedEntityData.defineId(Facsimile.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> MOVE_AT = SynchedEntityData.defineId(Facsimile.class, EntityDataSerializers.INT);
    /** Whose face a borrowed head wears (a player's id), if any. */
    private static final EntityDataAccessor<java.util.Optional<UUID>> FACE = SynchedEntityData.defineId(Facsimile.class, EntityDataSerializers.OPTIONAL_UUID);
    /** 2026-11-03 (threat package): how it hunts, for the animation: its chase (bits 0-1), scarred, listening, straining. */
    private static final EntityDataAccessor<Byte> HUNT = SynchedEntityData.defineId(Facsimile.class, EntityDataSerializers.BYTE);
    /** Whose shape it takes from far off in the dark (a player of the group it hunts, not its prey), if anyone's. */
    private static final EntityDataAccessor<java.util.Optional<UUID>> IMPOSTER = SynchedEntityData.defineId(Facsimile.class, EntityDataSerializers.OPTIONAL_UUID);
    /** rf557 (audit P11 C): whose thrall it is, so every client can tell a friend's thralls from a wild pack (an ash tint). */
    private static final EntityDataAccessor<java.util.Optional<UUID>> THRALL = SynchedEntityData.defineId(Facsimile.class, EntityDataSerializers.OPTIONAL_UUID);
    /** Its flying speed, times its walking speed (a winged one is quicker in the air than on its feet). */
    static final double FLIGHT = 2.6;
    private static final UUID RUSH_ID = UUID.fromString("5f0c3c2e-6c1d-4b0e-9a49-2b1f6c0de4a1");

    private BodyGenome genome;
    private BodyAssembly.Assembled assembled;
    private BodyStats stats;
    private BodyTraits traits = BodyTraits.NONE;
    private BodyPool builtFrom;
    private String lastJson = "";

    // Server-side quirk state.
    /** Its quirks' freezing and rushing (core.facsimile.Hold); built from the body's quirks on first use. */
    @Nullable
    private Hold hold;
    private boolean savedCommitted;
    /** Where its prey has been, the last few ticks: whether it's moving, judged over a stretch, not one tick. */
    private final Trail trail = new Trail();
    @Nullable
    private LivingEntity trailOf;
    /** Client side: when (by its own clock) the current phase of a move was heard of. */
    private long moveHeard;
    private boolean hurtSinceTick, slinking, staring;
    private int mimicCooldown = 200;
    /** Its fighting moves and what they leave behind (no initializer: goals are registered before field initializers run). */
    private FacsimileCombat combat;
    /** Its voice (layered cues); made on first use, like {@link #combat}. */
    private FacsimileSounds sounds;
    /** Unseen's act dropped for good (wounded past three quarters), kept for {@link Hold} until it's built. */
    private boolean savedUnseenBroken;
    /** How far its plain blow reaches, from its arms (core.facsimile.MeleeReach); rebuilt with the body. */
    @Nullable
    private MeleeReach meleeReach;
    @Nullable
    private BodyAssembly.Assembled meleeBody;
    /** A brood sac's spawn: whose, and how long it's been about. */
    private boolean minion;
    /** A mutant's shed: full size, but still its parent's (dies with it, drops nothing). */
    private boolean shed;
    @Nullable
    private UUID parentId;
    private int lifetime;
    /** Ticks until a borrowed head looks for a face again. */
    private int faceCheck;
    /** Set on a rare deep spawn: next tick a Mutant Facsimile takes its place. */
    private boolean becomeMutant;
    private final ArrayDeque<int[]> mimicQueue = new ArrayDeque<>(); // {delay, sound index, pitch*100}
    /** A necromancer's thrall (rf58, summon.ThrallService): whose, from which relic, and how long it has left. */
    @Nullable
    private UUID thrallOwner;
    private long thrallRelic, thrallRaisedAt;
    private int thrallLeft;
    private String thrallPerk = "";
    private double thrallPerkPower;
    @Nullable
    private com.jams.relicforge.core.relic.RelicGenome thrallGenome;
    private boolean thrallJoined;

    public Facsimile(EntityType<? extends Facsimile> type, Level level) {
        super(type, level);
        xpReward = 12;
        parts = new FacsimilePart[HitParts.SLOTS];
        for (int i = 0; i < parts.length; i++) parts[i] = new FacsimilePart(this, i);
        // The parts' ids follow its own (as the dragon's do), so the client finds them by the same numbers.
        setId(ENTITY_COUNTER.getAndAdd(parts.length + 1) + 1);
    }

    // --- where it can be hit -----------------------------------------------------------------------

    /**
     * Its hitboxes: its own box only goes round its trunk (it's what it moves in), so each piece of its
     * body (head, arms, legs, trunk segments: core.facsimile.HitParts) has a box of its own, where that
     * piece is. A body with fewer pieces leaves the rest of the slots empty.
     */
    private final FacsimilePart[] parts;
    /** Gore: the piece a blow is landing on right now (set by FacsimilePart while it passes the blow on), -1 for none. */
    public int goreSlot = -1;
    @Nullable
    private BodyAssembly.Assembled partsBody;
    private List<HitParts.Part> pieces = List.of();
    /** Hitboxes are at least this big each way, blocks (a thin limb is still something to hit). */
    private static final double PART_MIN = 0.3;

    @Override
    public void setId(int id) {
        super.setId(id);
        if (parts != null) for (int i = 0; i < parts.length; i++) parts[i].setId(id + i + 1);
    }

    @Override
    public boolean isMultipartEntity() {
        return true;
    }

    @Override
    public net.minecraftforge.entity.PartEntity<?>[] getParts() {
        return parts;
    }

    /** Each piece's eight corners at rest (body pixels), worked out once a body. */
    private double[][][] pieceCorners = new double[0][][];
    /** Whether anyone is close enough (or it's fighting) for its pieces to be worth placing; checked every so often. */
    private boolean partsWanted;
    /** Pieces are placed within this many blocks of a player (or in a fight); further off only its own box is there. */
    private static final double PARTS_NEAR = 40;

    /**
     * Puts each piece's box where that piece is: the body at rest, turned and placed as it's drawn
     * (on a wall or ceiling too, on the client), lower while it stoops. Squeezed through a gap, dying,
     * riding or keeping still (a mimic's disguise), only its own box is there to hit. The server
     * can't see it turned onto a wall, so there its pieces wait until it's upright again. With
     * nobody near and nothing to fight, its pieces aren't placed at all (every entity query in the
     * level looks at every piece, so a far-off crowd of them costs the server).
     */
    private void tickParts() {
        BodyAssembly.Assembled body = body();
        if (body != partsBody) {
            partsBody = body;
            pieces = body == null ? List.of() : HitParts.of(body);
            pieceCorners = new double[pieces.size()][][];
            for (int i = 0; i < pieces.size(); i++) pieceCorners[i] = pieces.get(i).corners();
        }
        if ((tickCount + getId()) % 10 == 0 || tickCount < 2) {
            LivingEntity t = getTarget();
            partsWanted = (t != null && t.isAlive()) || hurtTime > 0
                    || level().hasNearbyAlivePlayer(getX(), getY(), getZ(), PARTS_NEAR + getBbWidth());
        }
        // Down on its front with its legs gone, its pieces lie where it lies (Jams 2026-12-16).
        boolean lying = body != null && lyingDown();
        boolean whole = body == null || pieces.isEmpty() || !partsWanted || (squeezing() && !lying) || stilled() || deathTime > 0 || isPassenger()
                || (!level().isClientSide() && (climbing() || clinging()));
        BodyFrame frame = whole ? null : level().isClientSide() ? bodyFrame(1f) : new BodyFrame(getX(), getY(), getZ(), yBodyRot, body.scale());
        BodyStats s = whole ? null : stats();
        double squash = !whole && stooping() && s != null && s.height() > 0 ? Math.min(1, getBbHeight() / s.height()) : 1;
        double[] lo = new double[3], hi = new double[3];
        // Gore: a piece that's come off has no box.
        com.jams.relicforge.gore.Limbs limbs = whole ? null : com.jams.relicforge.gore.Limbs.get(this);
        long limbState = limbs == null ? 0 : limbs.state();
        for (int i = 0; i < parts.length; i++) {
            if (whole || i >= pieces.size() || com.jams.relicforge.core.gore.LimbState.stage(limbState, i) == com.jams.relicforge.core.gore.LimbState.GONE) {
                parts[i].place(null, null);
                continue;
            }
            HitParts.Part p = pieces.get(i);
            java.util.Arrays.fill(lo, Double.MAX_VALUE);
            java.util.Arrays.fill(hi, -Double.MAX_VALUE);
            for (double[] c : pieceCorners[i]) {
                double[] at = lying ? lying(c[0], c[1], c[2], level().isClientSide() ? squish(1f) : 1) : null;
                double[] w = lying ? frame.toWorld(at[0], at[1], at[2]) : frame.toWorld(c[0], c[1] * squash, c[2]);
                for (int k = 0; k < 3; k++) {
                    lo[k] = Math.min(lo[k], w[k]);
                    hi[k] = Math.max(hi[k], w[k]);
                }
            }
            for (int k = 0; k < 3; k++) {
                double grow = Math.max(0, PART_MIN - (hi[k] - lo[k])) / 2;
                lo[k] -= grow;
                hi[k] += grow;
            }
            parts[i].place(p.piece(), new AABB(lo[0], lo[1], lo[2], hi[0], hi[1], hi[2]));
        }
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, BodyStats.BASE_HEALTH)
                .add(Attributes.MOVEMENT_SPEED, BodyStats.BASE_SPEED)
                .add(Attributes.ATTACK_DAMAGE, BodyStats.BASE_ATTACK)
                .add(Attributes.FOLLOW_RANGE, BodyStats.BASE_FOLLOW)
                .add(Attributes.FLYING_SPEED, BodyStats.BASE_SPEED * FLIGHT)
                .add(Attributes.ARMOR, 0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0);
    }

    /** Secrets carriers: the name badge it wears (glyphs), empty for none. */
    public int[] badge() {
        String b = entityData.get(BADGE);
        if (b.isEmpty()) return new int[0];
        String[] parts = b.split(",");
        int[] out = new int[parts.length];
        try {
            for (int i = 0; i < parts.length; i++) out[i] = Integer.parseInt(parts[i]);
        } catch (NumberFormatException e) {
            return new int[0];
        }
        return out;
    }

    public void setBadge(int[] glyphs) {
        StringBuilder b = new StringBuilder();
        for (int g : glyphs) b.append(b.length() == 0 ? "" : ",").append(g);
        entityData.set(BADGE, b.toString());
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(BODY, "");
        entityData.define(BADGE, "");
        entityData.define(STATE, (byte) 0);
        entityData.define(TARGET, -1);
        entityData.define(MOVE, (byte) 0);
        entityData.define(MOVE_AT, 0);
        entityData.define(FACE, java.util.Optional.empty());
        entityData.define(THRALL, java.util.Optional.empty());
        entityData.define(HUNT, (byte) 0);
        entityData.define(IMPOSTER, java.util.Optional.empty());
    }

    // --- the hunt (2026-11-03, threat package: FacsimileHunt) ---------------------------------------

    /** (No initializer: goals are registered from the constructor, before this class's fields are set.) */
    private FacsimileHunt hunt;

    FacsimileHunt hunt() {
        if (hunt == null) hunt = new FacsimileHunt(this);
        return hunt;
    }

    /** Whether it's free to run about after prey (a mimic sitting in its disguise isn't). */
    boolean huntsFreely() {
        return true;
    }

    Hold holdForHunt() {
        return holdState();
    }

    private void huntBit(int bit, boolean on) {
        byte b = entityData.get(HUNT);
        byte n = (byte) (on ? b | (1 << bit) : b & ~(1 << bit));
        if (n != b) entityData.set(HUNT, n);
    }

    void setChaseState(com.jams.relicforge.core.facsimile.Chase.State state) {
        byte b = entityData.get(HUNT);
        byte n = (byte) ((b & ~3) | state.ordinal());
        if (n != b) entityData.set(HUNT, n);
    }

    /** Client too: bounding, crouched to pounce, winded or just hunting. */
    public com.jams.relicforge.core.facsimile.Chase.State chaseState() {
        return com.jams.relicforge.core.facsimile.Chase.State.values()[entityData.get(HUNT) & 3];
    }

    void setScarred(boolean on) {
        huntBit(2, on);
    }

    /** It ran, healed and came back (an arm grown back as something else). */
    public boolean scarred() {
        return (entityData.get(HUNT) & 4) != 0;
    }

    void setListening(boolean on) {
        huntBit(3, on);
    }

    public boolean listening() {
        return (entityData.get(HUNT) & 8) != 0;
    }

    void setStraining(boolean on) {
        huntBit(4, on);
    }

    /** Held still by someone's eyes, it strains towards someone who isn't looking: its hands creep out at them. */
    public boolean straining() {
        return (entityData.get(HUNT) & 16) != 0;
    }

    public java.util.Optional<UUID> imposter() {
        return entityData.get(IMPOSTER);
    }

    void setImposter(@Nullable UUID id) {
        java.util.Optional<UUID> v = java.util.Optional.ofNullable(id);
        if (!v.equals(entityData.get(IMPOSTER))) entityData.set(IMPOSTER, v);
    }

    /** Back from hiding, changed: its new body, at the health it healed to. */
    void regrowAs(BodyGenome g) {
        float share = getHealth() / Math.max(1, getMaxHealth());
        setBody(g);
        BodyStats s = stats();
        if (s != null) {
            applyStats(s);
            setHealth(getMaxHealth() * share);
        }
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this) {
            @Override
            public boolean canUse() {
                return !traits().aquatic() && super.canUse();   // a swimmer goes down after you, not up for air
            }
        });
        goalSelector.addGoal(0, new HoldStillGoal());
        goalSelector.addGoal(1, new SunkenForms.LurkGoal(this));   // (an angler, in the Abyss)
        goalSelector.addGoal(1, new FollowOwnerGoal());
        goalSelector.addGoal(2, new StalkGoal());
        goalSelector.addGoal(2, combat().goal());
        goalSelector.addGoal(1, hunt().new FleeGoal());
        goalSelector.addGoal(3, hunt().new ChaseGoal());
        goalSelector.addGoal(3, new HandsMeleeGoal());
        goalSelector.addGoal(4, hunt().new SearchGoal());
        goalSelector.addGoal(4, hunt().new AmbushGoal());
        goalSelector.addGoal(3, new SkyGoal());
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.7) {
            @Override
            public boolean canUse() {
                return !traits().winged() && !traits().fish() && !(traits().aquatic() && isInWater()) && !isPuppet() && super.canUse();
            }
        });
        goalSelector.addGoal(4, new SunkenForms.SchoolGoal(this));
        goalSelector.addGoal(4, new SunkenForms.PerchGoal(this));
        goalSelector.addGoal(5, new net.minecraft.world.entity.ai.goal.RandomSwimmingGoal(this, 1.0, 40) {
            @Override
            public boolean canUse() {
                return traits().aquatic() && isInWater() && perched <= 0 && !isPuppet() && super.canUse();   // a puppet goes where its strings lead
            }
        });
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 16f));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
        targetSelector.addGoal(0, new DefendOwnerGoal());
        targetSelector.addGoal(1, new HurtByTargetGoal(this) {
            @Override
            public boolean canUse() {
                return !isPuppet() && super.canUse();   // a puppet strikes only what its strings send it at
            }
        });
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true) {
            @Override
            public boolean canUse() {
                // a thrall hunts what its owner fights, not players; a Stoker minds the plant until someone touches it
                return !isThrall() && !calmStoker() && super.canUse();
            }
        });
        goalSelector.addGoal(5, new com.jams.relicforge.plenum.Stokers.WorkGoal(this));
        goalSelector.addGoal(5, new com.jams.relicforge.interstice.Splicers.SpliceGoal(this));
        goalSelector.addGoal(1, new com.jams.relicforge.secret.Security.PostGoal(this));   // (a defender: its dock, a sentry's post)
        goalSelector.addGoal(1, new com.jams.relicforge.secret.Security.SentryGoal(this));
    }

    // --- the Plenum's staff (Nether step 2, plenum.Stokers) ----------------------------------------

    private boolean stoker;
    private long provokedUntil;

    /** Whether it's one of the plant's Stokers. */
    public boolean isStoker() {
        return stoker;
    }

    /** Makes it a Stoker, dressed for the plant, before it's in the world. */
    public void makeStoker(long seed) {
        stoker = true;
        dressFor(com.jams.relicforge.core.plenum.StokerBodies.TAG, seed);
    }

    // --- the Interstice's staff (End step 5, interstice.Splicers): the same calm until touched -------

    private boolean splicer;

    /** Whether it's one of the glue's Splicers. */
    public boolean isSplicer() {
        return splicer;
    }

    /** Makes it a Splicer, dressed for the Strands, before it's in the world. */
    public void makeSplicer(long seed) {
        splicer = true;
        dressFor(com.jams.relicforge.interstice.Splicers.TAG, seed);
    }

    // --- the Research Floor's defenders (plan 3, secret.Security): docked and dark until the alarm ------------

    @Nullable
    private com.jams.relicforge.core.secret.DefenderBodies.Role defender;
    private int dock = -1;

    /** Its kind if it's one of the Research Floor's defenders, else null. */
    @Nullable
    public com.jams.relicforge.core.secret.DefenderBodies.Role defender() {
        return defender;
    }

    /** The dock it belongs to (an index into ResearchPlan.docks), or -1. */
    public int dock() {
        return dock;
    }

    /** Makes it a defender of {@code role} belonging to {@code dock}, before it's in the world: its whole body is built. */
    public void makeDefender(com.jams.relicforge.core.secret.DefenderBodies.Role role, long seed, int dock) {
        this.defender = role;
        this.dock = dock;
        setPersistenceRequired();
        BodyPool pool = RelicContent.bodies();
        if (!pool.complete()) return;
        setBody(com.jams.relicforge.core.secret.DefenderBodies.body(pool, role, seed));
        BodyStats s = stats();
        if (s != null) {
            applyStats(s);
            setHealth(getMaxHealth());
        }
    }

    private void dressFor(String tag, long seed) {
        BodyGenome g = genome();
        if (g == null || !variant().isEmpty()) return;
        BodyGenome dressed = com.jams.relicforge.core.plenum.StokerBodies.dress(RelicContent.bodies(), g, seed, tag);
        if (dressed.equals(g)) return;
        setBody(dressed);
        BodyStats s = stats();
        if (s != null) {
            applyStats(s);
            setHealth(getMaxHealth());
        }
    }

    /** Staff (a Stoker or a Splicer) left alone, or a defender with no alarm on: it doesn't go looking for players. */
    public boolean calmStoker() {
        if (defender != null) return level().getGameTime() >= provokedUntil && !com.jams.relicforge.secret.Security.roused(level());
        return (stoker || splicer) && level().getGameTime() >= provokedUntil;
    }

    /** Someone touched the plant: it comes to put it right, for {@code ticks}. */
    public void provoke(int ticks) {
        provokedUntil = Math.max(provokedUntil, level().getGameTime() + ticks);
    }

    @Override
    public boolean fireImmune() {
        return stoker || super.fireImmune();
    }

    // --- the body ---------------------------------------------------------------------------------

    @Nullable
    public BodyGenome genome() {
        body();
        return genome;
    }

    /** The assembled rest pose, rebuilt if the body or the part pool changed; null if it can't be built. */
    @Nullable
    public BodyAssembly.Assembled body() {
        BodyPool pool = RelicContent.bodies();
        String json = entityData.get(BODY);
        if (json.isEmpty()) {
            genome = null;
            assembled = null;
            stats = null;
            return null;
        }
        if (assembled == null || builtFrom != pool || genome == null || !json.equals(lastJson)) {
            lastJson = json;
            builtFrom = pool;
            try {
                genome = BodyGenome.fromJson(json);
                assembled = BodyAssembly.assemble(pool, genome);
                stats = computeStats(pool, genome, assembled);
                traits = BodyTraits.of(pool, genome);
            } catch (RuntimeException e) {
                // A part this body needs is missing (a datapack removed it, or the client hasn't the parts yet).
                assembled = null;
                stats = null;
                traits = BodyTraits.NONE;
            }
        }
        return assembled;
    }

    @Nullable
    public BodyStats stats() {
        body();
        return stats;
    }

    /** What its parts let it do besides fight: fly, swim, burst. */
    public BodyTraits traits() {
        body();
        return traits;
    }

    public boolean has(String quirk) {
        BodyGenome g = genome();
        if (g == null || !g.has(quirk)) return false;
        // Only ground ones freeze under your eyes: never one on the wing or in the water (an older
        // body that rolled one of those quirks before they were kept off these just doesn't use it).
        return !(GAZE_QUIRKS.contains(quirk) && (traits().winged() || traits().fish()));
    }

    /** The quirks that hold it still while it's watched. */
    private static final java.util.Set<String> GAZE_QUIRKS = java.util.Set.of("unseen", "stalker");

    /** Its numbers from its body (a mutant's are a boss's). */
    protected BodyStats computeStats(BodyPool pool, BodyGenome g, BodyAssembly.Assembled a) {
        return BodyStats.of(pool, g, a);
    }

    /** Gives a body rolled from {@code seed} the way its kind rolls one, for a creature shown off the world (the Smith's Guide). */
    public void rollForShow(long seed) {
        setBody(rollBody(RelicContent.bodies(), seed));
    }

    /** Rolls a new body from a seed (a mutant rolls a boss's; the sunken and winged kinds grow their gills or wings). */
    protected BodyGenome rollBody(BodyPool pool, long seed) {
        String variant = variant();
        if (variant.equals("aquatic")) {
            // rf557 (audit P11 G; Jams Q30 A): megalodons come from the Abyss; anywhere else a sea body grows no bigger than great
            double room = abyssBorn ? seaRoom : Math.min(seaRoom, BodyGenerator.Size.MEGALODON.room - 0.5);
            return BodyGenerator.sea(pool, seed, room, seaForm, abyssBorn);
        }
        return variant.isEmpty() ? BodyGenerator.generate(pool, seed) : BodyGenerator.generate(pool, seed, BodyGenerator.variantGrowths(variant, seed));
    }

    /** How much water (blocks, top to bottom) a Sunken Facsimile has where it's being rolled: the big ones need deep water. */
    private double seaRoom = 99;

    // --- the Abyss's own (Abyss step 3: core.facsimile.SeaForm, SunkenForms) ---------------------------------

    /** What it is grown as (a fish, a bell, a fry, a crab, an angler) and whether it was born in the Abyss (they grow bigger). */
    private SeaForm seaForm = SeaForm.FISH;
    private boolean abyssBorn;
    /** A fry's school: its leader's id (the leader's own, for the leader). */
    @Nullable
    private UUID school;
    /** A crawler hanging on a wall: ticks left. */
    private int perched;
    /** Who a bell last stung, and when (by entity id). */
    private final it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap stung = new it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap();
    /** Client: how lit a bell is, 0 to 1 (it lights up once it has seen you). */
    private float bellLight, bellLightO;

    /** Sets what a Sunken Facsimile grows into, before it's spawned (the Abyss's spawner). */
    public void growAs(SeaForm form, boolean abyss) {
        seaForm = form;
        abyssBorn = abyss;
    }

    /** What kind of Sunken Facsimile it is. A bell and a crab show it in their bodies, so the client knows them too. */
    public SeaForm seaForm() {
        SeaForm shown = SeaForm.ofBody(genome());
        return shown != SeaForm.FISH ? shown : seaForm;
    }

    @Nullable
    UUID school() {
        return school;
    }

    public void joinSchool(UUID leader) {
        school = leader;
    }

    int perched() {
        return perched;
    }

    void perch(int ticks) {
        perched = ticks;
    }

    int stungAt(Entity e) {
        return stung.getOrDefault(e.getId(), Integer.MIN_VALUE / 2);
    }

    void markStung(Entity e) {
        if (stung.size() > 32) stung.clear();
        stung.put(e.getId(), tickCount);
    }

    long genomeSeed() {
        BodyGenome g = genome();
        return g == null ? 0 : g.seed();
    }

    /** Client: how lit a bell is this frame, 0 to 1. */
    public float bellLight(float partial) {
        return Mth.lerp(partial, bellLightO, bellLight);
    }

    /** Client, every tick: a bell brightens once it has seen you and dims again after; an angler's lure gives off a glow. */
    private void tickSeaClient() {
        SeaForm form = seaForm();
        bellLightO = bellLight;
        if (form == SeaForm.BELL) {
            boolean seen = entityData.get(TARGET) >= 0 && deathTime <= 0;
            bellLight = Mth.clamp(bellLight + (seen ? 0.08f : -0.02f), 0, 1);
            if (bellLight > 0.3f && getRandom().nextInt(6) == 0) {
                double w = getBbWidth() * 0.6;
                level().addParticle(net.minecraft.core.particles.ParticleTypes.GLOW, getX() + (getRandom().nextDouble() - 0.5) * w,
                        getY() + getBbHeight() * getRandom().nextDouble(), getZ() + (getRandom().nextDouble() - 0.5) * w, 0, 0.01, 0);
            }
        } else if (tickCount % 5 == 0 && hasLure() && deathTime <= 0) {
            // (Near enough where the lure hangs: ahead of its head and above it.)
            BodyAssembly.Assembled b = body();
            double s = b == null ? 1 : b.scale();
            Vec3 ahead = Vec3.directionFromRotation(getXRot(), yBodyRot).scale(0.55 * s);
            level().addParticle(net.minecraft.core.particles.ParticleTypes.GLOW, getX() + ahead.x, getEyeY() + 0.45 * s + ahead.y, getZ() + ahead.z, 0, 0, 0);
        }
    }

    @Nullable
    private BodyGenome lureFor;
    private boolean lure;

    /** Whether its body carries a lure (an angler's, and any other fish that grew one). */
    private boolean hasLure() {
        BodyGenome g = genome();
        if (g != lureFor) {
            lureFor = g;
            lure = g != null && g.growths().stream().anyMatch(gr -> gr.part().equals("lure"));
        }
        return lure;
    }

    /** The water column through {@code pos}, counted up to 40 blocks. */
    private static double waterRoom(ServerLevelAccessor level, BlockPos pos) {
        int n = 0;
        for (int dy = 0; dy < 40 && level.getFluidState(pos.above(dy)).is(net.minecraft.tags.FluidTags.WATER); dy++) n++;
        for (int dy = 1; dy < 40 - n && level.getFluidState(pos.below(dy)).is(net.minecraft.tags.FluidTags.WATER); dy++) n++;
        return n;
    }

    /** A Sunken Facsimile's size, by the scale it grew to (others: null). */
    @Nullable
    public BodyGenerator.Size seaSize() {
        BodyGenome g = genome();
        return g == null || !traits().fish() ? null : BodyGenerator.Size.of(g.scale());
    }

    /** A great one, or a megalodon, is named for it. */
    @Override
    protected net.minecraft.network.chat.Component getTypeName() {
        BodyGenerator.Size size = seaSize();
        if (size == BodyGenerator.Size.GREAT || size == BodyGenerator.Size.MEGALODON) {
            return net.minecraft.network.chat.Component.translatable(getType().getDescriptionId() + "." + size.name().toLowerCase(java.util.Locale.ROOT));
        }
        return super.getTypeName();
    }

    /** "aquatic" for a Sunken Facsimile, "aerial" for a Winged one, else "". */
    public String variant() {
        if (getType() == ModEntities.SUNKEN_FACSIMILE.get()) return "aquatic";
        if (getType() == ModEntities.WINGED_FACSIMILE.get()) return "aerial";
        return "";
    }

    /** How much further its moves reach than an ordinary body's (core.facsimile.Mutant#rangeScale). */
    public double rangeScale() {
        BodyGenome g = genome();
        return g != null && traits().fish() ? Math.max(1, g.scale() * 0.85) : 1;
    }

    /** Relic casting: how hard (times a bearer's usual power) and how often (times its usual cooldown). */
    public double castPower() {
        return 1;
    }

    public double castCooldownScale() {
        // rf473: a little quicker on a late Backrooms shift.
        return com.jams.relicforge.core.backrooms.Overtime.cooldownScale(com.jams.relicforge.backrooms.OvertimeClock.shiftOf(this));
    }

    /** Whether it's a mutant's own body, with its boss moves. */
    public boolean isMutant() {
        return false;
    }

    void setBody(BodyGenome g) {
        entityData.set(BODY, g.toJson());
        body();
        refreshDimensions();
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (BODY.equals(key)) {
            body();
            refreshDimensions();
        }
        if (MOVE.equals(key) || MOVE_AT.equals(key)) moveHeard = level().getGameTime();
        if (MOVE.equals(key) && level().isClientSide()) onMoveSeen(move(), movePhase());
    }

    /** Client side: a move's phase has just begun (a mutant shakes the ground with some). */
    protected void onMoveSeen(@Nullable FacsimileKit.Move move, FacsimileKit.Phase phase) {
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        BodyStats s = assembledReady() ? stats() : null;
        if (s == null) return super.getDimensions(pose);
        Squeeze q = squeeze();
        if (q == null) return EntityDimensions.scalable((float) s.width(), (float) s.height());
        // It moves about in a box round its trunk (its limbs and head are hit where they are: its parts);
        // stooping, that box is lower; crawling, it's the torso's own cross-section.
        float core = (float) Math.min(q.core(), s.width());
        return switch (pose) {
            case SWIMMING -> EntityDimensions.scalable((float) q.width(), (float) q.height());
            case CROUCHING -> EntityDimensions.scalable(core, (float) Math.min(q.stoop(), s.height()));
            default -> EntityDimensions.scalable(core, (float) s.height());
        };
    }

    private boolean assembledReady() {
        try {
            return !entityData.get(BODY).isEmpty();
        } catch (RuntimeException e) {
            return false; // still constructing
        }
    }

    @Override
    protected float getStandingEyeHeight(Pose pose, EntityDimensions dims) {
        BodyStats s = stats;
        return s == null ? dims.height * 0.85f : (float) Math.min(dims.height - 0.05, s.eyeHeight());
    }

    /** Rolls a body (if it has none) and sets its numbers from its parts. */
    private boolean ensureBody(RandomSource random) {
        if (!entityData.get(BODY).isEmpty() && body() != null) return true;
        BodyPool pool = RelicContent.bodies();
        if (!pool.complete()) return false;
        BodyGenome g = rollBody(pool, random.nextLong() ^ getUUID().getLeastSignificantBits());
        setBody(g);
        BodyStats s = stats();
        if (s == null) return false;
        applyStats(s);
        setHealth(getMaxHealth());
        return true;
    }

    /** Sets its attributes from its numbers. */
    protected void applyStats(BodyStats s) {
        base(Attributes.MAX_HEALTH, s.health());
        base(Attributes.MOVEMENT_SPEED, s.speed());
        base(Attributes.ATTACK_DAMAGE, s.attack());
        base(Attributes.ARMOR, s.armor());
        base(Attributes.KNOCKBACK_RESISTANCE, s.knockbackResistance());
        base(Attributes.FOLLOW_RANGE, s.followRange());
    }

    void base(net.minecraft.world.entity.ai.attributes.Attribute attribute, double value) {
        AttributeInstance a = getAttribute(attribute);
        if (a != null) a.setBaseValue(value);
    }

    /** A Facsimile always carries relics, leaning the way its body does. */
    protected void arm(ServerLevel level, RandomSource random) {
        RelicBearer b = RelicBearer.get(this).orElse(null);
        BodyStats s = stats();
        if (b == null || s == null) return;
        com.jams.relicforge.bearer.MobRoles.clear(this);
        b.clear();
        b.markRolled();
        BlockPos spawn = level.getSharedSpawnPos();
        // rf473: in the Backrooms, where it stands says nothing about how far out in the world it is.
        double distance = com.jams.relicforge.backrooms.Backrooms.inside(level) ? 0 : Math.sqrt(spawn.distSqr(blockPosition()));
        // Its body also leans it towards boons that suit it (crawlers run, giants stand firm).
        java.util.Set<String> affinity = new java.util.TreeSet<>(s.affinity());
        affinity.addAll(com.jams.relicforge.core.bearer.BearerRules.facsimileBoonLean(s.speed() / BodyStats.BASE_SPEED, s.height(),
                s.knockbackResistance(), s.attack() / BodyStats.BASE_ATTACK));
        // rf281: on a Backrooms floor, its relics may be built around the floor's own stock.
        com.jams.relicforge.backrooms.BackroomsLevels.Def floor = com.jams.relicforge.backrooms.BackroomsLevels.of(level);
        // rf473: made on a player's Overtime shift, the later the shift the likelier an elite.
        com.jams.relicforge.core.bearer.BearerRules.Settings settings = BearerData.config().settings();
        int shift = com.jams.relicforge.backrooms.OvertimeClock.shiftOf(this);
        if (shift > 0) settings = settings.withEliteChance(com.jams.relicforge.core.backrooms.Overtime.eliteChance(shift, settings.eliteChance()));
        com.jams.relicforge.core.backrooms.FloorStock.Floor stock = floor == null ? null : com.jams.relicforge.core.backrooms.FloorStock.of(floor.id());
        // Strange side step 3: from the Misfiled floors down, the Off-Plan's own odd stock.
        if (stock == null && com.jams.relicforge.secret.OffPlan.misfiledAt(level, blockPosition())) stock = com.jams.relicforge.core.backrooms.FloorStock.OFF_PLAN;
        BearerEvents.arm(this, b, new SeededRandom(random.nextLong()), settings, distance, affinity, null, stock);
    }

    @Nullable
    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType reason,
                                        @Nullable SpawnGroupData data, @Nullable CompoundTag tag) {
        SpawnGroupData out = super.finalizeSpawn(level, difficulty, reason, data, tag);
        // rf282: one a relic summons (the Boiler Rooms' Quota) is brood-sized: a small body, frail, no relics of its own.
        if (reason == MobSpawnType.MOB_SUMMONED && getType() == ModEntities.FACSIMILE.get() && entityData.get(BODY).isEmpty()
                && RelicContent.bodies().complete()) {
            becomeSummoned(BodyGenerator.minion(RelicContent.bodies(), level.getRandom().nextLong()));
            RelicBearer.get(this).ifPresent(RelicBearer::markRolled);
            return out;
        }
        if (variant().equals("aquatic") && reason != MobSpawnType.SPAWN_EGG && reason != MobSpawnType.COMMAND) {
            seaRoom = waterRoom(level, blockPosition());
        }
        if (ensureBody(level.getRandom())) {
            // The spawn check measured an average body; if this one doesn't fit the space, roll another
            // (a sunken one, a smaller one each time).
            for (int i = 0; i < 6 && !level.noCollision(this); i++) {
                entityData.set(BODY, "");
                assembled = null;
                seaRoom = seaRoom / 2;
                ensureBody(level.getRandom());
            }
            if (seaForm == SeaForm.FRY) setHealth(getMaxHealth());
            arm(level.getLevel(), level.getRandom());
        }
        // Deep down, very rarely, what spawns is something much worse (it takes this one's place next tick).
        if (getType() == ModEntities.FACSIMILE.get() && reason == MobSpawnType.NATURAL && getY() < com.jams.relicforge.core.facsimile.Mutant.SPAWN_BELOW_Y
                && level.getRandom().nextDouble() < com.jams.relicforge.core.facsimile.Mutant.SPAWN_CHANCE) {
            becomeMutant = true;
        }
        // 2026-11-03 (threat package, idea 6): with three or more players about, half the time it comes as a pair.
        if (getType() == ModEntities.FACSIMILE.get() && reason == MobSpawnType.NATURAL && !PAIRING.get() && !becomeMutant
                && level.getEntitiesOfClass(Player.class, getBoundingBox().inflate(48), p -> !p.isSpectator()).size() >= 3
                && level.getRandom().nextBoolean()) {
            Facsimile other = ModEntities.FACSIMILE.get().create(level.getLevel());
            if (other != null) {
                other.moveTo(getX() + level.getRandom().nextInt(5) - 2, getY(), getZ() + level.getRandom().nextInt(5) - 2, getYRot(), 0);
                PAIRING.set(true);
                try {
                    other.finalizeSpawn(level, difficulty, MobSpawnType.NATURAL, null, null);
                } finally {
                    PAIRING.set(false);
                }
                if (level.noCollision(other) && level.getBlockState(other.blockPosition().below()).isSolid()) level.addFreshEntityWithPassengers(other);
                else other.discard();
            }
        }
        return out;
    }

    /** Set while a pair's second is being made, so it doesn't bring a third. */
    private static final ThreadLocal<Boolean> PAIRING = ThreadLocal.withInitial(() -> false);

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("Body", entityData.get(BODY));
        if (stoker || splicer) {
            if (stoker) tag.putBoolean("Stoker", true);
            if (splicer) tag.putBoolean("Splicer", true);
            tag.putLong("Provoked", provokedUntil);
        }
        if (defender != null) {
            tag.putString("Defender", defender.id());
            tag.putInt("Dock", dock);
            tag.putLong("Provoked", provokedUntil);
        }
        if (clinging()) tag.putBoolean("Clinging", true);
        if (seaForm != SeaForm.FISH) tag.putString("SeaForm", seaForm.id());
        if (abyssBorn) tag.putBoolean("AbyssBorn", true);
        if (school != null) tag.putUUID("School", school);
        tag.putBoolean("Committed", hold != null ? hold.committed() : savedCommitted);
        tag.putBoolean("UnseenBroken", hold != null ? hold.unseenBroken() : savedUnseenBroken);
        entityData.get(FACE).ifPresent(id -> tag.putUUID("Face", id));
        combat().save(tag);
        hunt().save(tag);
        if (thrallOwner != null) {
            CompoundTag t = new CompoundTag();
            t.putUUID("Owner", thrallOwner);
            t.putLong("Relic", thrallRelic);
            t.putLong("RaisedAt", thrallRaisedAt);
            t.putInt("Left", thrallLeft);
            t.putString("Perk", thrallPerk);
            t.putDouble("PerkPower", thrallPerkPower);
            if (thrallGenome != null) t.put("Genome", com.jams.relicforge.item.RelicNbt.write(thrallGenome));
            tag.put("Thrall", t);
        }
        if (minion) {
            tag.putBoolean("Minion", true);
            tag.putInt("Lifetime", lifetime);
            tag.putBoolean("Shed", shed);
            if (parentId != null) tag.putUUID("Parent", parentId);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.getBoolean("Clinging")) setNoGravity(false);   // saved hanging from a ceiling: it doesn't come back hanging there
        if (tag.contains("Body")) {
            entityData.set(BODY, tag.getString("Body"));
            body();
            refreshDimensions();
        }
        stoker = tag.getBoolean("Stoker");
        splicer = tag.getBoolean("Splicer");
        provokedUntil = tag.getLong("Provoked");
        defender = com.jams.relicforge.core.secret.DefenderBodies.Role.of(tag.getString("Defender"));
        dock = tag.contains("Dock") ? tag.getInt("Dock") : -1;
        seaForm = SeaForm.of(tag.getString("SeaForm"));
        abyssBorn = tag.getBoolean("AbyssBorn");
        school = tag.hasUUID("School") ? tag.getUUID("School") : null;
        savedCommitted = tag.getBoolean("Committed");
        savedUnseenBroken = tag.getBoolean("UnseenBroken");
        entityData.set(FACE, tag.hasUUID("Face") ? java.util.Optional.of(tag.getUUID("Face")) : java.util.Optional.empty());
        combat().load(tag);
        hunt().load(tag);
        minion = tag.getBoolean("Minion");
        lifetime = tag.getInt("Lifetime");
        shed = tag.getBoolean("Shed");
        parentId = tag.hasUUID("Parent") ? tag.getUUID("Parent") : null;
        CompoundTag thrall = tag.getCompound("Thrall");
        if (thrall.hasUUID("Owner")) {
            thrallOwner = thrall.getUUID("Owner");
            entityData.set(THRALL, java.util.Optional.of(thrallOwner));
            thrallRelic = thrall.getLong("Relic");
            thrallRaisedAt = thrall.getLong("RaisedAt");
            thrallLeft = thrall.getInt("Left");
            thrallPerk = thrall.getString("Perk");
            thrallPerkPower = thrall.getDouble("PerkPower");
            thrallGenome = thrall.contains("Genome") ? com.jams.relicforge.item.RelicNbt.read(thrall.getCompound("Genome")).orElse(null) : null;
        }
        if (hold != null) {
            hold.setCommitted(savedCommitted);
            hold.setUnseenBroken(savedUnseenBroken);
        }
    }

    // --- state flags (synced for the animation) ---------------------------------------------------

    void flag(int bit, boolean on) {
        byte s = entityData.get(STATE);
        byte n = (byte) (on ? s | (1 << bit) : s & ~(1 << bit));
        if (n != s) entityData.set(STATE, n);
    }

    boolean flag(int bit) {
        return (entityData.get(STATE) & (1 << bit)) != 0;
    }

    public boolean holding() {
        return flag(0);
    }

    public boolean windingUp() {
        return flag(1);
    }

    public boolean rushing() {
        return flag(2);
    }

    /** Convulsing as it mutates (a mutant): still, and taking half damage. */
    public boolean mutating() {
        return flag(3);
    }

    /** Rising out of the ground (a mutant): still and untouchable. */
    public boolean emerging() {
        return flag(4);
    }

    /** The {@link #STATE} bits for climbing a wall and clinging upside down to a ceiling (see FacsimileClimbing). */
    static final int CLIMBING = 5, CLINGING = 6;

    /** On a wall, going up it (or holding on there). */
    public boolean climbing() {
        return flag(CLIMBING);
    }

    /** Hanging upside down from a ceiling (a centipede). */
    public boolean clinging() {
        return flag(CLINGING);
    }

    /**
     * Server: one that can climb, standing right under a ceiling, takes hold of it and waits there (a Night-shift ambush,
     * audit B). False if it can't.
     */
    public boolean hangFromCeiling() {
        if (level().isClientSide() || !canClimb() || isInWater() || isPassenger()) return false;
        net.minecraft.world.phys.AABB box = getBoundingBox();
        if (level().noCollision(this, new net.minecraft.world.phys.AABB(box.minX, box.maxY, box.minZ, box.maxX, box.maxY + 0.3, box.maxZ).deflate(0.05, 0, 0.05))) return false;
        climber().ambush();
        return true;
    }

    private int ruleStillAt = -100;
    private boolean ruleStill;

    /**
     * Strange side OP3, DONT_LOOK_BACK: on such a floor what hunts moves only while it's watched (the freeze turned
     * inside out). Server only; looked again every few ticks.
     */
    private boolean ruleStill() {
        if (level().isClientSide()) return false;
        if (tickCount - ruleStillAt >= 5 || tickCount < ruleStillAt) {
            ruleStillAt = tickCount;
            ruleStill = com.jams.relicforge.strange.FloorRules.stillUnwatched(this, false) && !watchedByAnyone(48);
        }
        return ruleStill;
    }

    /** Held still by something other than a quirk: mutating or emerging. */
    public boolean stilled() {
        return mutating() || emerging();
    }

    /** Client: how far it is still sunk in the ground, 0 (out) to 1 (under), this frame. */
    public float sunk(float partial) {
        return 0;
    }

    // --- footing (client side) --------------------------------------------------------------------

    /** Where its feet are planted and its hands braced, and which limbs do what. Client only: built and ticked there, never synced. */
    @Nullable
    private BodyPose.Rigging rigging;
    @Nullable
    private BodyAssembly.Assembled rigBody;
    /** What keeps its body out of the terrain (core.facsimile.BodyClearance). Client only, with the rigging. */
    @Nullable
    private BodyClearance clearance;

    /**
     * The rigging, only while it was built for the body as it is now. A new body synced between ticks
     * (a mutation, a reshape) has other bones, and the old rigging's limbs index bones it hasn't got
     * (rf549: a render crash): until the next tick rebuilds it, there's none and the body draws on its
     * animation alone.
     */
    @Nullable
    public BodyPose.Rigging rigging() {
        return rigBody != null && rigBody == body() ? rigging : null;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            tickSurface();
            tickStep();
            // Audit 2026-10-25 (P3, 07 finding 9): far off, its feet, hands and clearance are worked out less often.
            int every = footingEvery();
            if (every == 1 || Math.floorMod(tickCount + getId(), every) == 0) {
                footingEvery = every;
                tickFooting();
                tickClearance();
            }
            tickLean();
            if (traits().aquatic()) tickSeaClient();
        } else {
            sounds().tick();
            climber().tickWall();
            climber().tickCeiling();
        }
        tickParts();
    }

    /**
     * For a client-only stand-in that is never ticked (a Metamorph's full body, drawn in its player's place, rf137): what
     * {@link #tick} does on the client for the renderer, so its feet plant and step, its hands brace and it leans, while
     * whoever owns it moves it. Nothing else of a tick: no physics, no AI.
     */
    public void tickPresentation() {
        if (!level().isClientSide()) return;
        tickSurface();
        tickStep();
        tickFooting();
        tickClearance();
        tickLean();
    }

    // --- stepping up (client side, for the renderer) --------------------------------------------------

    /** How far its body is drawn below where it is, blocks, as it eases up a step it just took. */
    private float stepLag, stepLagO;

    /**
     * A step up a block lifts the entity in a few ticks; the body follows it up more slowly, so it
     * reads as a stride up onto the ledge (its feet already planted there, see LimbRig) rather than a hop.
     */
    private void tickStep() {
        stepLagO = stepLag;
        double dy = getY() - yOld;
        boolean level = surface == null || surface.mode() == SurfaceFrame.Mode.GROUND;
        if (onGround() && level && !climbing() && dy > 0.12 && dy < stepHeight() + 0.1) stepLag -= (float) (dy * 0.7);
        stepLag *= 0.72f;
        if (Math.abs(stepLag) < 0.002f) stepLag = 0;
        stepLag = Math.max(stepLag, -stepHeight());
    }

    /** How far its body is drawn below where it is this frame (negative), blocks. */
    public float stepLag(float partial) {
        return Mth.lerp(partial, stepLagO, stepLag);
    }

    // --- climbing walls and clinging to ceilings ------------------------------------------------------

    /** Getting up walls and along ceilings (server); made on first use, like {@link #combat}. */
    private FacsimileClimbing climber;
    @Nullable
    private BodyAssembly.Assembled armsChecked;
    private boolean hasArms;

    FacsimileClimbing climber() {
        if (climber == null) climber = new FacsimileClimbing(this);
        return climber;
    }

    /** Whether it can climb walls: anything with arms to pull itself up on, and every centipede; not wings, fins or a Mutant. */
    boolean canClimb() {
        BodyAssembly.Assembled b = body();
        if (b == null || isMutant() || traits().fish() || traits().winged()) return false;
        if (b != armsChecked) {
            armsChecked = b;
            hasArms = b.bones().stream().anyMatch(p -> p.kind() == BodyAssembly.Kind.ARM);
        }
        return hasArms || b.family().equals("many");
    }

    /** Whether it goes up walls right now if it can climb at all (the Bloomed climb only while hunting). */
    boolean climbsNow() {
        return canClimb();
    }

    /** A centipede: it climbs on all its legs, and clings to ceilings. */
    boolean isCentipede() {
        BodyAssembly.Assembled b = body();
        return b != null && b.family().equals("many") && canClimb();
    }

    /** On a wall it climbs as a spider does: Minecraft's own climbing, pressed against it. */
    @Override
    public boolean onClimbable() {
        return climbing() || super.onClimbable();
    }

    // --- which way it's turned: on the floor, a wall or a ceiling (client side) -------------------------

    @Nullable
    private SurfaceFrame surface;
    @Nullable
    private BodyAssembly.Assembled surfaceFor;
    /** The wall it was last on (its outward face, level) and how far its feet position stood off it; a few ticks' grace when the flag flickers. */
    @Nullable
    private double[] lastWall;
    private double lastWallDistance;
    private int wallGrace;

    /**
     * Turns the body onto what it's climbing: nose up a wall (or, standing, leaning in to it), upside
     * down under a ceiling, upright on the floor (core.facsimile.SurfaceFrame).
     */
    private void tickSurface() {
        BodyAssembly.Assembled body = body();
        if (body == null) {
            surface = null;
            return;
        }
        if (body != surfaceFor || surface == null) {
            surfaceFor = body;
            surface = new SurfaceFrame(body);
        }
        SurfaceFrame.Mode mode = SurfaceFrame.Mode.GROUND;
        double reach = 0;
        boolean able = deathTime == 0 && !isPassenger() && !isInWater();
        if (able && clinging()) {
            mode = SurfaceFrame.Mode.CEILING;
            BlockHitResult up = level().clip(new ClipContext(new Vec3(getX(), getY() + getBbHeight() * 0.5, getZ()),
                    new Vec3(getX(), getY() + getBbHeight() + 1.5, getZ()), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            reach = up.getType() == HitResult.Type.MISS || up.isInside() ? getBbHeight() : up.getLocation().y - getY();
        } else if (able && (climbing() || wallGrace > 0)) {
            double[] wall = findWall();
            if (wall != null) {
                lastWall = new double[]{wall[0], 0, wall[1]};
                lastWallDistance = wall[2];
            }
            wallGrace = climbing() ? 4 : wallGrace - 1;
            double below = groundAt(getX(), getZ(), getY());
            boolean up = Double.isNaN(below) || getY() - below > 0.25;
            if (lastWall != null && (up || surface.mode() == SurfaceFrame.Mode.WALL)) {
                mode = SurfaceFrame.Mode.WALL;
                reach = lastWallDistance;
            }
        }
        if (mode != SurfaceFrame.Mode.WALL && wallGrace <= 0) lastWall = null;
        double headroom = Double.POSITIVE_INFINITY;
        if (mode == SurfaceFrame.Mode.WALL) {
            BlockHitResult up = level().clip(new ClipContext(new Vec3(getX(), getY() + 0.1, getZ()),
                    new Vec3(getX(), getY() + 0.1 + SurfaceFrame.wallLength(body) + 1, getZ()), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (up.getType() != HitResult.Type.MISS && !up.isInside()) headroom = up.getLocation().y - getY();
        }
        surface.tick(mode, lastWall, yBodyRot, reach, headroom);
    }

    /**
     * The wall beside it: {nx, nz, distance} (its outward face, and how far the feet position is from
     * it), looking the way it faces first, then all round; null if there's none within reach of its side.
     */
    @Nullable
    private double[] findWall() {
        double y = getY() + Math.min(getBbHeight(), 1.2) * 0.5;
        double reach = getBbWidth() * 0.5 + 0.6;
        double facing = Math.toRadians(yBodyRot);
        double[][] ways = {{-Math.sin(facing), Math.cos(facing)}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        double[] best = null;
        for (double[] w : ways) {
            BlockHitResult hit = level().clip(new ClipContext(new Vec3(getX(), y, getZ()),
                    new Vec3(getX() + w[0] * reach, y, getZ() + w[1] * reach), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            if (hit.getType() == HitResult.Type.MISS || hit.isInside() || hit.getDirection().getAxis().isVertical()) continue;
            double d = Math.hypot(hit.getLocation().x - getX(), hit.getLocation().z - getZ());
            if (best == null || d < best[2] - 0.05) best = new double[]{hit.getDirection().getStepX(), hit.getDirection().getStepZ(), d};
        }
        return best;
    }

    /** Where the body is drawn this frame, turned onto whatever it's on: what its feet and hands are placed against. */
    public BodyFrame bodyFrame(float partial) {
        BodyAssembly.Assembled body = body();
        double scale = body == null ? 1 : body.scale();
        double x = Mth.lerp(partial, xOld, getX()), y = Mth.lerp(partial, yOld, getY()) + stepLag(partial), z = Mth.lerp(partial, zOld, getZ());
        double yaw = Mth.rotLerp(partial, yBodyRotO, yBodyRot);
        return surface == null ? new BodyFrame(x, y, z, yaw, scale) : surface.frame(x, y, z, yaw, partial);
    }

    /** The body's turn (body to world, 3x3) and the offset of its origin (world blocks) this frame, for the renderer; null when upright. */
    @Nullable
    public double[][] surfaceTurn(float partial) {
        if (surface == null || !surface.turned()) return null;
        double[] rot = surface.rot(partial);
        return rot == null ? null : new double[][]{rot, surface.offset(partial)};
    }

    /** Upside down under a ceiling (so it looks about mirrored). */
    public boolean upsideDown() {
        // (Once the easing body is past halfway over, so the head turns over with it.)
        double[] r = surface == null ? null : surface.rot(1f);
        return r != null && r[4] < 0;
    }

    // --- a flier's lean (client side, for the renderer) ---------------------------------------------

    private float leanPitch, leanPitchO, bank, bankO;

    /**
     * In the air a winged one flies like something that flies: tipped forward into its speed, nose
     * down into a dive and up as it climbs, and rolled into its turns.
     */
    private void tickLean() {
        leanPitchO = leanPitch;
        bankO = bank;
        squishO = squish;
        squish += ((squeezing() ? 1 : 0) - squish) * 0.25f;
        stoopO = stoop;
        stoop += ((stooping() ? 1 : 0) - stoop) * 0.25f;
        float pitch = 0, roll = 0;
        BodyAssembly.Assembled body = body();
        if (traits().winged() && !onGround() && !isInWater() && isAlive() && !holding() && body != null) {
            double dx = getX() - xo, dy = getY() - yo, dz = getZ() - zo;
            double flat = Math.sqrt(dx * dx + dz * dz);
            // Like an elytra flier: laid out flat along its way however upright it stands (a body
            // that already lies along the ground needs less), easing back up as it slows to a hover;
            // and like the dragon, nose down into a dive and up into a climb along its path.
            double flatOut = Math.max(0, 85 - body.pitch()) * Math.min(1, flat / 0.12);
            double path = Math.toDegrees(Math.atan2(-dy, Math.max(flat, 0.05)));
            pitch = (float) Mth.clamp(flatOut + Mth.clamp(path, -50, 60), -40, 150);
            roll = (float) Mth.clamp(Mth.wrapDegrees(yBodyRot - yBodyRotO) * 5, -60, 60);
            if (move() == FacsimileKit.Move.SWOOP && movePhase() == FacsimileKit.Phase.ACTIVE) pitch = (float) Math.max(pitch, flatOut + 55);
        }
        // Its running stride (the Bloom's sprint): a clock that runs with the ground covered, so feet don't slide.
        runStrideO = runStride;
        runPaceO = runPace;
        double ran = Math.sqrt((getX() - xo) * (getX() - xo) + (getZ() - zo) * (getZ() - zo));
        runStride += ran * runClock(ran);
        runPace += (Math.max(0.55, Math.min(1, ran / 0.25)) - runPace) * 0.25;
        if ((!traits().winged() || onGround()) && leansIntoChase()) {
            // The chase shows: bounding low and forward, crouched lower still to pounce, winded with its head hung.
            switch (chaseState()) {
                case BURST -> pitch = 22;
                case CROUCH -> pitch = 34;
                case WINDED -> pitch = 14;
                default -> {}
            }
            if (listening()) pitch = -6;   // up off its toes, listening
        }
        leanPitch += (pitch - leanPitch) * 0.1f;
        bank += (roll - bank) * 0.08f;
        tickWingbeat(body);
    }

    /** Its wingbeat (client side): a clock that runs faster the harder it works, and how hard that is. */
    private double wingPhase, wingPhaseO, flapPower, cruise = 0.2, turnRate, flightSpeed, flightClimb;

    /**
     * How it works its wings for how it's flying (core.facsimile.BodyAnimator#effort): hard to hover and
     * climb, easy to cruise, held out to glide down; the clock only ever runs on, so the beat never jumps.
     */
    private void tickWingbeat(@Nullable BodyAssembly.Assembled body) {
        wingPhaseO = wingPhase;
        if (body == null || !traits().winged()) return;
        double dx = getX() - xo, dy = getY() - yo, dz = getZ() - zo;
        double speed = Math.sqrt(dx * dx + dy * dy + dz * dz);
        boolean flying = !onGround() && !isInWater() && isAlive();
        flightSpeed += (speed - flightSpeed) * 0.3;
        flightClimb += (dy - flightClimb) * 0.25;
        turnRate += (Mth.wrapDegrees(yBodyRot - yBodyRotO) - turnRate) * 0.3;
        if (flying) cruise += (Math.max(0.08, flightSpeed) - cruise) * 0.02;
        double drift = Math.sin(tickCount * 0.017 + (getId() & 63));
        double want = flying ? BodyAnimator.effort(flightSpeed, flightClimb, cruise, drift) : 0.3;
        if (move() == FacsimileKit.Move.SWOOP && movePhase() == FacsimileKit.Phase.WINDUP) want = 1;
        flapPower += (want - flapPower) * 0.12;
        wingPhase += BodyAnimator.flapRate(flapPower) * BodyAnimator.tempo(body.scale());
    }

    /** How it is flying this frame (for its wings, limbs and head), or null if it isn't. */
    @Nullable
    public BodyAnimator.Flight flight(float partial) {
        if (!traits().winged() || onGround() || isInWater()) return null;
        return new BodyAnimator.Flight(Mth.lerp(partial, wingPhaseO, wingPhase), flapPower, leanPitch(partial), bank(partial),
                turnRate, flightSpeed, flightClimb);
    }

    /** Client: how far into a crawl it is, 0 (on its feet) to 1 (crawling), this frame. */
    public float squish(float partial) {
        return Mth.lerp(partial, squishO, squish);
    }

    private float squish, squishO;
    /** How far into a stoop it is (0 to 1), eased like {@link #squish}. */
    private float stoop, stoopO;

    /** Degrees nose-down (into its flight) and rolled right-wing-down, this frame. */
    /**
     * Stride clock per block run at a pace (blocks a tick). A runner's strides lengthen with its pace more than their
     * beat quickens: a full stride (two steps) covers 1.2 + 5 x pace blocks, so ~2.6 blocks, ~9.5 ticks, at a player's
     * sprint. (A fixed 5.9 a block, 1.6-block strides, beat the legs ~1.6x too fast once the eased speeds came in: Jams
     * 2026-12-16.) 9.43 = 2 pi / BodyAnimator's 0.6662 swing rate.
     */
    static double runClock(double pace) {
        return 9.43 / (1.2 + 5 * Math.min(0.6, pace));
    }

    private double runStride, runStrideO, runPace = 1, runPaceO = 1;

    /** How wide a sprinter's legs swing (client): short and quick off the mark, full out at speed. */
    public float runPace(float partial) {
        return (float) Mth.lerp(partial, runPaceO, runPace);
    }

    /** The running stride clock (client), to swing a sprinter's legs by the ground it covers, not vanilla's capped walk. */
    public float runStride(float partial) {
        return (float) Mth.lerp(partial, runStrideO, runStride);
    }

    /** Whether the chase tips its whole body (a burst, a crouch to pounce). A body with its own run lean says no. */
    protected boolean leansIntoChase() {
        return true;
    }

    public float leanPitch(float partial) {
        return Mth.lerp(partial, leanPitchO, leanPitch);
    }

    public float bank(float partial) {
        return Mth.lerp(partial, bankO, bank);
    }

    /** A winged one, out of the water: it lives on the wing. */
    boolean flier() {
        return traits().winged() && !traits().aquatic() && !isInWater();
    }

    /**
     * Moves the footholds on: planted feet stay put while the body passes over them, and step
     * when it has moved on far enough (core.facsimile.LimbRig). Off the ground, in water or dying,
     * the feet let go and the animation takes the limbs back. Free hands feel for walls and
     * ceilings to brace on (core.facsimile.HandRig).
     */
    /** Where it stood when its feet were last worked out (client): far off they're worked out only every few ticks. */
    private double footX = Double.NaN, footY, footZ;

    /** How many ticks apart its feet are worked out: each tick near a player, every 2nd past 32 blocks, every 4th past 64. */
    private int footingEvery() {
        Player near = level().getNearestPlayer(this, 64);
        if (near == null) return 4;
        double d2 = distanceToSqr(near);
        return d2 < 32 * 32 ? 1 : 2;
    }

    /** The gait its body moves in right now (client): its genome's, unless {@link #footGait} picks another. */
    private String movingGait;

    /** How many ticks its feet were last worked out over (client). */
    private int footingEvery = 1;

    /**
     * The gait to step in this tick (client), given its genome's and how fast it is going (blocks a tick). A kind that
     * changes its stride with its pace (the Bloomed) answers its own.
     */
    protected String footGait(String genomeGait, double speed) {
        return genomeGait;
    }

    /** The gait its body moves in right now: its genome's, or the one {@link #footGait} last picked. */
    public String gait() {
        BodyGenome g = genome();
        return movingGait != null ? movingGait : g == null ? "" : g.gait();
    }

    private void tickFooting() {
        // Its movement since its feet were last worked out (one tick up close, a few far off).
        double mx = Double.isNaN(footX) ? getX() - xo : getX() - footX, my = Double.isNaN(footX) ? getY() - yo : getY() - footY,
                mz = Double.isNaN(footX) ? getZ() - zo : getZ() - footZ;
        footX = getX();
        footY = getY();
        footZ = getZ();
        BodyAssembly.Assembled body = body();
        BodyGenome g = genome();
        if (body == null || g == null) {
            rigging = null;
            return;
        }
        if (body != rigBody) {
            rigBody = body;
            rigging = BodyPose.Rigging.build(body);
            clearance = new BodyClearance(body);
            if (rigging.reach() != null) rigging.reach().armMoves(armMoves(g.armL()), armMoves(g.armR()));
        }
        BodyFrame frame = bodyFrame(1f);
        SurfaceFrame.Mode on = surface == null ? SurfaceFrame.Mode.GROUND : surface.mode();
        double lift = 0;
        // Frozen only once it has stopped here: the server has it standing still at once, but this side
        // takes a few ticks to catch up on where it stopped, and feet held planted meanwhile would be left
        // behind the body (stretched legs). Until it's there it keeps stepping.
        boolean frozen = holding() && mx * mx + my * my + mz * mz < 1.0E-4;
        LimbRig rig = rigging.rig();
        if (rig != null) {
            // The client's on-ground flag for mobs comes from the server's movement packets; the feet
            // trust the blocks as well, so a missed packet doesn't make them let go. On a wall or a
            // ceiling the feet are on that.
            double below = groundAt(getX(), getZ(), getY());
            boolean standing = onGround() || (!Double.isNaN(below) && Math.abs(below - getY()) < 0.3) || on != SurfaceFrame.Mode.GROUND;
            boolean grounded = standing && !isInWater() && !isInLava() && deathTime == 0 && !isPassenger();
            rig.hold(surface == null ? 0 : surface.homeRaise(), surface == null ? 0 : surface.hug());
            // Blighted, it steps to its Hive's counts, like everything of that Hive (core.blight.Rot.count).
            long hive = com.jams.relicforge.blight.Blight.clientHive.applyAsLong(this);
            int every = Math.max(1, footingEvery);
            String gait = footGait(g.gait(), Math.sqrt(mx * mx + mz * mz) / every);
            // Down on its front with its legs gone, it hauls itself along by its arms (BodyAnimator's gore_crawl).
            if (lyingDown()) gait = "gore_crawl";
            movingGait = gait;
            // Running or crawling, the feet let go of their footholds and the legs swing (or trail) free.
            if (gait.equals("sprint") || gait.equals("gore_crawl")) grounded = false;
            if (hive != Long.MIN_VALUE) {
                gait = "hive";
                rig.beat(com.jams.relicforge.core.blight.Rot.count(level().getGameTime(), hive,
                        com.jams.relicforge.core.blight.Rot.BEAT, com.jams.relicforge.core.blight.Rot.COUNTS));
            }
            goreLegs(rig, body);
            rig.tick(frame, new double[]{mx, my, mz}, surface == null ? null : surface.surfaceUp(),
                    grounded, frozen, gait, terrain);
            lift = rig.fit(1f, frame).dy() * body.scale() / 16.0;
        }
        HandRig hands = rigging.hands();
        if (hands != null) {
            boolean busy = swinging || windingUp() || rushing() || deathTime > 0 || isInWater() || isPassenger();
            // Climbing, the hands go hand over hand up the wall (or onto its lip).
            double[] wall = on == SurfaceFrame.Mode.WALL && lastWall != null ? lastWall : null;
            hands.tick(frame, lift, mx, mz, busy && wall == null, frozen, terrain, wall);
        }
        Reach reach = rigging.reach();
        if (reach != null) {
            // Going for its prey: hands out, a crawler rearing up, leaning into a blow (core.facsimile.Reach).
            int id = entityData.get(TARGET);
            // (Not while it's on a wall: its limbs are busy holding on.)
            Entity prey = id < 0 || deathTime > 0 || on == SurfaceFrame.Mode.WALL ? null : level().getEntity(id);
            double[] at = prey == null || !prey.isAlive() || distanceToSqr(prey) > 24 * 24 ? null
                    : new double[]{prey.getX(), prey.getY(0.6), prey.getZ()};
            reach.strain(straining());
            reach.tick(frame, lift, new Reach.Aim(at, windingUp(), rushing(), swinging, holding(), move(), movePhase(), moveProgress(0)), rig);
        }
    }

    /** What keeps the drawn body out of the terrain, or null while it isn't its own to move (dying, stilled, riding). */
    @Nullable
    public BodyClearance clearance() {
        // Built for the body at the last tick, as the rigging is.
        return deathTime > 0 || stilled() || isPassenger() || rigBody == null || rigBody != body() ? null : clearance;
    }

    /** Degrees it tips forward onto its front, squeezed through a gap too low to stoop through (nose up is +). */
    public double crawlPitch(float partial) {
        // (Stooping, it hunches forward a little as well as bending its knees: stoopDrop.)
        Squeeze q = squeeze();
        // (A neck takes a stoop for it: only a body with none hunches much.)
        BodyAssembly.Assembled b = body();
        int neck = b == null ? 0 : BodyPose.neckLength(b);
        double hunch = -STOOP_HUNCH * (neck == 0 ? 1 : neck == 1 ? 0.4 : 0) * Mth.lerp(partial, stoopO, stoop);
        return q == null || !q.prone() ? hunch : hunch - 70 * squish(partial);
    }

    /** Degrees a stooping body hunches forward. */
    private static final double STOOP_HUNCH = 15;

    /**
     * How far down its body is drawn stooping or crawling, blocks (core.facsimile.Squeeze#drop): knees
     * bent to bring its trunk under its stooped height, or a long body pressed flat to crawl (its feet
     * stay put). Whatever of its neck and head is still above that ducks under the roof instead
     * (BodyClearance), so a long neck bends rather than the body folding.
     */
    public double stoopDrop(float partial) {
        Squeeze q = squeeze();
        BodyStats s = q == null ? null : stats();
        BodyAssembly.Assembled b = body();
        if (s == null || b == null) return 0;
        double trunk = 0;
        for (HitParts.Part p : b == partsBody ? pieces : HitParts.of(b)) if (p.piece() == HitParts.Piece.TORSO) trunk = Math.max(trunk, p.max()[1] * b.scale() / 16.0);
        if (trunk <= 0) trunk = s.height();
        return q.drop(trunk, s.height(), Mth.lerp(partial, stoopO, stoop), squish(partial));
    }

    /** Pushes the body back out of whatever it was last drawn in (the middle of its hitbox, low down, is always clear). */
    private void tickClearance() {
        BodyClearance c = clearance();
        BodyAssembly.Assembled body = body();
        if (c == null || body == null || body != rigBody) return;
        c.tick(body, terrain, new double[]{getX(), getY() + Math.min(0.4, getBbHeight() * 0.4), getZ()});
    }

    private static java.util.Set<FacsimileKit.Move> armMoves(@Nullable String arm) {
        if (arm == null) return java.util.Set.of();
        return RelicContent.bodies().get(com.jams.relicforge.core.facsimile.BodyPart.Slot.ARM, arm)
                .map(p -> FacsimileKit.kit(p.attacks())).orElse(java.util.Set.of());
    }

    /** The world as the rigs feel it: the ground under a spot, and the first solid face along a line (shared: LevelGround). */
    private final LevelGround terrain = new LevelGround(this);

    /** The top of whatever solid is under (x, z), looking from a block above {@code nearY} to three below. */
    private double groundAt(double x, double z, double nearY) {
        return terrain.surface(x, z, nearY);
    }

    // --- behaviour --------------------------------------------------------------------------------

    @Override
    public void aiStep() {
        // Its quirks decide before it moves this tick, so a look stops it this tick, not the next.
        if (!level().isClientSide() && !entityData.get(BODY).isEmpty() && body() != null) tickHold();
        super.aiStep();
        if (level().isClientSide()) return;
        if (shoved > 0 && --shoved > 0 && onGround() && getDeltaMovement().horizontalDistanceSqr() < 1.0E-4) shoved = 0;
        if (entityData.get(BODY).isEmpty() || body() == null) {
            // Summoned with data, made by a spawner with data, or its parts went missing: roll it now. Whatever
            // it was doing, it isn't now (no stuck freeze while it has no body).
            flag(0, false);
            flag(2, false);
            setRush(false);
            if (tickCount % 20 == 0 && ensureBody(getRandom()) && level() instanceof ServerLevel sl) arm(sl, getRandom());
            return;
        }
        if (becomeMutant) {
            becomeMutant = false;
            if (level() instanceof ServerLevel sl && MutantFacsimile.replace(this, sl)) return;
        }
        flag(1, RelicBearer.get(this).map(RelicBearer::windingUp).orElse(false));
        if (--faceCheck <= 0) {
            faceCheck = 20;
            borrowFace();
        }
        combat().tick();
        hunt().tick();
        tickMobility();
        if (traits().aquatic()) {
            SunkenForms.tick(this);
            if (perched > 0 && (--perched <= 0 || getTarget() != null || !isInWater())) perched = 0;
        }
        tickSqueeze();
        faceWhileFighting();
        if (minion) tickMinion();
        if (thrallOwner != null) tickThrall();
        tickMimic();
    }

    /** Weighs its quirks (core.facsimile.Hold): whether it holds still this tick, rushes, stares or slinks. */
    private void tickHold() {
        LivingEntity target = getTarget();
        entityData.set(TARGET, target == null || !target.isAlive() ? -1 : target.getId());
        Hold h = holdState();
        if (target == null || !target.isAlive()) {
            trailOf = null;
            trail.clear();
        }
        if (h != null) {
            // Wounded past three quarters, unseen drops its act for good and just fights.
            if (h.unseenActive() && Hold.woundedPastUnseen(getHealth(), getMaxHealth()) && h.breakUnseen()) {
                sounds().play(FacsimileSounds.Cue.UNMASK);
                FacsimileHunt.call(this);
            }
            boolean alive = target != null && target.isAlive();
            double distance = alive ? distanceTo(target) : Double.MAX_VALUE;
            boolean watched = h.unseenActive() && watchedByAnyone(48);
            // 2026-11-03 (threat package, idea 1): the party round its prey counts, not its prey alone. A stalker freezes
            // for anyone of them looking; a mirror moves when any of them moves.
            boolean targetWatching = alive && target instanceof Player p && hunt().partyWatching(p);
            boolean targetMoving = alive && (moving(target) | (has("mirror") && hunt().partyMoving(target)));
            Hold.Result r = h.tick(new Hold.Sense(alive, distance, alive && getSensing().hasLineOfSight(target), watched,
                    targetWatching, targetMoving, hurtSinceTick));
            // Held by one pair of eyes, unseen turns to whoever isn't looking, and strains towards them (its hands creep out).
            if (watched && r.hold() && target instanceof Player prey && watchedBy(prey) && tickCount % 20 == 0) {
                Player other = hunt().unwatching(prey);
                if (other != null) setTarget(other);
            }
            LivingEntity now = getTarget();
            setStraining(watched && r.hold() && now != null && now.isAlive() && !(now instanceof Player np && watchedBy(np)));
            // Let go: whoever struck it while it was held is the first it goes for.
            if (!r.hold() && hunt().strikeGrudge != null && level() instanceof ServerLevel gl) {
                if ((net.minecraft.world.entity.Entity) gl.getPlayerByUUID(hunt().strikeGrudge) instanceof Player g && g.isAlive() && !g.isCreative() && !g.isSpectator()
                        && g.distanceToSqr(this) < 32 * 32) setTarget(g);
                hunt().strikeGrudge = null;
            }
            hurtSinceTick = false;
            flag(0, r.hold());
            setRush(r.rush());
            flag(2, r.rush());
            slinking = r.slinking();
            // Frozen by anything but being watched, it watches you back.
            staring = r.hold() && !watched;
            switch (r.event()) {
                case FREEZE -> sounds().play(FacsimileSounds.Cue.FREEZE);   // a creak: it chose to stop
                case STARE -> {
                    sounds().play(FacsimileSounds.Cue.STARE);
                    FacsimileHunt.call(this);   // the others come to see what it's staring at
                }
                case LURCH -> sounds().play(FacsimileSounds.Cue.LURCH);
                case SCREAM -> {
                    sounds().play(FacsimileSounds.Cue.SCREAM);
                    FacsimileHunt.call(this);
                }
                // rf557 (audit P11 D): the end of the hold is the dangerous moment, so it has a tell too
                case RELEASE -> sounds().play(FacsimileSounds.Cue.RELEASE, 0.6f);
                default -> {}
            }
            // A gaze freeze (unseen watched, or a stalker its prey looks at) while it was walking: the watchers stopped it.
            if (r.event() == Hold.Event.FREEZE && getDeltaMovement().horizontalDistanceSqr() > 1.0E-3) {
                if (watched) {
                    for (Player p : level().players()) {
                        if (p instanceof net.minecraft.server.level.ServerPlayer sp && p.distanceToSqr(this) <= 48 * 48 && watchedBy(p))
                            com.jams.relicforge.advancement.CodeAdvancements.award(sp, "field/frozen");
                    }
                } else if (targetWatching && has("stalker") && target instanceof net.minecraft.server.level.ServerPlayer sp) {
                    com.jams.relicforge.advancement.CodeAdvancements.award(sp, "field/frozen");
                }
            }
        }
        // Backrooms audit C: its floor holds it still (FloorHunts.pin).
        if (pinned > 0) {
            pinned--;
            flag(0, true);
            pinHeld = true;
        } else if (pinHeld) {
            pinHeld = false;
            if (h == null) flag(0, false);
        }
    }

    // --- squeezing through gaps -------------------------------------------------------------------------

    private static final UUID SQUEEZE_ID = UUID.fromString("0d6e2f5a-8b41-4c7e-9f3a-6a1c2b7d9e45");
    /** Stooping and crawling, it moves at these shares of its speed. */
    private static final double STOOP_SPEED = 0.9, CRAWL_SPEED = 0.8;
    @Nullable
    private Squeeze squeeze;
    @Nullable
    private BodyAssembly.Assembled squeezeFor;
    /** Ticks running it has had room to stand again. */
    private int roomy;

    /** How small it can make itself (core.facsimile.Squeeze), or null for one that can't (a fish). */
    @Nullable
    public Squeeze squeeze() {
        BodyAssembly.Assembled body = body();
        if (body == null || traits().fish()) return null;
        if (body != squeezeFor) {
            squeezeFor = body;
            squeeze = Squeeze.of(body);
        }
        return squeeze;
    }

    /** Crawling: squeezed down to its torso to get through a tight gap (synced as its pose). */
    public boolean squeezing() {
        return getPose() == Pose.SWIMMING;
    }

    /** Stooping: bent down under something low, still on its feet (synced as its pose). */
    public boolean stooping() {
        return getPose() == Pose.CROUCHING;
    }

    /** Whether it would fit at {@code at} in {@code pose} (standing, stooping or crawling). */
    boolean fitsAs(Pose pose, Vec3 at) {
        return level().noCollision(this, getDimensions(pose).makeBoundingBox(at).deflate(1.0E-4));
    }

    /**
     * Whether its path goes on through a gap too low to stand in (a window in a wall, a crawlspace)
     * in the next couple of nodes: it gets down for it rather than climbing the wall.
     */
    boolean gapAhead() {
        net.minecraft.world.level.pathfinder.Path path = getNavigation().getPath();
        if (path == null || path.isDone() || squeeze() == null) return false;
        for (int i = path.getNextNodeIndex(); i < Math.min(path.getNodeCount(), path.getNextNodeIndex() + 2); i++) {
            Vec3 at = Vec3.atBottomCenterOf(path.getNodePos(i));
            if (at.distanceToSqr(position()) > 2.5 * 2.5) break;
            if (!fitsAs(Pose.STANDING, at) && (fitsAs(Pose.CROUCHING, at) || fitsAs(Pose.SWIMMING, at))) return true;
        }
        return false;
    }

    /** Standing, stooping, crawling: tallest first. */
    private static final Pose[] HEIGHTS = {Pose.STANDING, Pose.CROUCHING, Pose.SWIMMING};

    /**
     * Its paths are found at its crawling size, so it goes for gaps its torso fits through; but it
     * only gets as low as it must. Where it is (and the way ahead) is too low to stand in, it stoops,
     * still walking on its feet; only where even that won't go does it crawl. It goes back up a step
     * once it has had room for a few ticks.
     */
    private void tickSqueeze() {
        Pose now = getPose();
        int level = now == Pose.SWIMMING ? 2 : now == Pose.CROUCHING ? 1 : 0;
        Squeeze q = squeeze();
        Vec3 here = position();
        if (q == null || isInWater() || stilled() || isPassenger() || deathTime > 0 || climbing() || clinging()) {
            if (level > 0 && (q == null || fitsAs(Pose.STANDING, here))) setStoop(0);
            return;
        }
        if (goreDown()) {
            // Nothing to stand on: down on its front, whatever room there is.
            if (level < 2) setStoop(2);
            return;
        }
        // Each look is up to a dozen collision checks: stooped or crawling it looks every other tick, walking
        // somewhere every third, standing about every tenth.
        net.minecraft.world.level.pathfinder.Path going = getNavigation().getPath();
        int every = level > 0 ? 2 : going != null && !going.isDone() ? 3 : 10;
        if ((tickCount + getId()) % every != 0) return;
        // A step on toward its next node, and the node itself when it's close: at the node's own height,
        // so a gap up a step (a window in a wall) is seen before it's in it, and it gets down to go in.
        List<Vec3> ahead = new java.util.ArrayList<>(2);
        net.minecraft.world.level.pathfinder.Path path = going;
        if (path != null && !path.isDone()) {
            Vec3 next = Vec3.atBottomCenterOf(path.getNextNodePos());
            Vec3 d = new Vec3(next.x - getX(), 0, next.z - getZ());
            double y = Math.max(getY(), next.y);
            if (d.lengthSqr() > 1.0E-4) {
                Vec3 step = here.add(d.normalize().scale(0.5));
                ahead.add(new Vec3(step.x, y, step.z));
            }
            if (d.lengthSqr() < 1.6 * 1.6) ahead.add(next);
            // And the one after, when it's a step up into a gap: it's down before it gets to the wall.
            int after = path.getNextNodeIndex() + 1;
            if (after < path.getNodeCount() && path.getNodePos(after).getY() > getY() + 0.5
                    && d.lengthSqr() < 1.6 * 1.6) ahead.add(Vec3.atBottomCenterOf(path.getNodePos(after)));
        }
        // The tallest it can be here and a step on.
        int want = -1;
        for (int i = 0; i < HEIGHTS.length && want < 0; i++) {
            boolean fits = fitsAs(HEIGHTS[i], here);
            for (Vec3 a : ahead) fits &= fitsAs(HEIGHTS[i], a);
            if (fits) want = i;
        }
        if (want < 0) {
            // Nothing fits both: whatever fits here.
            for (int i = 0; i < HEIGHTS.length && want < 0; i++) if (fitsAs(HEIGHTS[i], here)) want = i;
            if (want < 0) return;
        }
        if (want > level) {
            setStoop(want);
        } else if (want < level) {
            roomy += every;
            if (roomy >= 5) setStoop(level - 1);
        } else {
            roomy = 0;
        }
    }

    /**
     * Whether it goes down and crawls with one leg gone, not only with no leg left to stand on (the Bloomed: Jams
     * 2026-12-16, legless ones stayed upright; a hop reads wrong on them).
     */
    protected boolean crawlsOnOneLeg() {
        return false;
    }

    /**
     * Down on its front for good (gore): no leg left to stand on (Jams 2026-12-16: every Facsimile, once both legs are
     * gone), or for a kind that {@link #crawlsOnOneLeg}, one gone. It crawls, at the gore's own slowed pace.
     */
    public boolean goreDown() {
        com.jams.relicforge.gore.Limbs l = com.jams.relicforge.gore.Limbs.get(this);
        if (l == null || l.state() == 0 || l.plan() == null) return false;
        com.jams.relicforge.core.gore.GaitPick g = com.jams.relicforge.core.gore.GaitPick.of(l.plan(), l.state());
        return g == com.jams.relicforge.core.gore.GaitPick.CRAWL || g == com.jams.relicforge.core.gore.GaitPick.FALLEN
                || (g == com.jams.relicforge.core.gore.GaitPick.HOP && crawlsOnOneLeg());
    }

    /** Down on its front with its legs gone and lying full length (an upright body tipped onto its front): see {@link #lying}. */
    private boolean lyingDown() {
        Squeeze q = squeeze();
        return q != null && q.prone() && squeezing() && goreDown();
    }

    /**
     * Where a point of its body at rest (body pixels) is while it lies down crawling on its legs' stumps: tipped onto
     * its front about its feet, and moved back so its trunk lies over its box (Jams 2026-12-16: it lay ahead of its
     * hitbox, its own box out where its feet had been). {@code amount} 0 to 1, how far down it is.
     */
    public double[] lying(double x, double y, double z, double amount) {
        double a = Math.toRadians(-70 * amount), c = Math.cos(a), sn = Math.sin(a);
        double ly = y * c - z * sn, lz = y * sn + z * c;
        return new double[]{x, ly, lz + lieBack() * amount};
    }

    /** How far back a body lying on its front is moved, body pixels: half its height past its hips, tipped. */
    private double lieBack() {
        BodyAssembly.Assembled b = body();
        BodyStats st = b == null ? null : stats();
        if (st == null) return 0;
        double full = st.height() * 16 / b.scale(), hips = 0;
        for (HitParts.Part p : b == partsBody ? pieces : HitParts.of(b)) if (p.piece() == HitParts.Piece.TORSO) hips = Math.max(0, p.min()[1]);
        return Math.sin(Math.toRadians(70)) * (hips + full) / 2;
    }

    /** Client: how far back its drawn body is moved lying down crawling (body pixels), this frame. */
    public double lieShift(float partial) {
        return lyingDown() ? lieBack() * squish(partial) : 0;
    }

    /** Back to standing (0), stooping (1) or crawling (2), and its pace with it. */
    void setStoop(int level) {
        roomy = 0;
        setPose(HEIGHTS[level]);
        AttributeInstance speed = getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        if (speed.getModifier(SQUEEZE_ID) != null) speed.removeModifier(SQUEEZE_ID);
        // (Crawling because its legs are gone, the gore's own slowing is its pace: gore.GoreEvents.)
        double pace = level == 2 ? (goreDown() ? 1 : CRAWL_SPEED) : level == 1 ? STOOP_SPEED : 1;
        if (pace < 1) speed.addTransientModifier(new AttributeModifier(SQUEEZE_ID, "Facsimile stoop", pace - 1, AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    void setSqueezed(boolean on) {
        setStoop(on ? 2 : 0);
    }

    @Override
    protected net.minecraft.world.entity.ai.navigation.PathNavigation createNavigation(Level level) {
        return new SqueezeNavigation(this, level);
    }

    // --- getting about: wings, gills, fins ------------------------------------------------------------

    /** The body its navigation and swimming were last set up for. */
    @Nullable
    private BodyAssembly.Assembled mobilityFor;
    private int wingCooldown, blisterCooldown;

    /**
     * A swimmer paths through water as if it were open ground and swims in three dimensions after its
     * prey. Wings: it flies for good, on a flying path and a hovering move control, and never needs to
     * land; anything else walks (and floats).
     */
    private void tickMobility() {
        BodyAssembly.Assembled body = body();
        BodyTraits t = traits();
        if (body != mobilityFor) {
            mobilityFor = body;
            boolean swims = t.aquatic(), flies = t.winged() && !swims;
            if (t.fish()) {
                // Water-bound: it can't plan a way over land at all (out of the water it flops, see tickFish).
                navigation = new net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation(this, level());
                moveControl = new SwimControl();
                setNoGravity(false);
            } else if (flies) {
                net.minecraft.world.entity.ai.navigation.FlyingPathNavigation nav = new net.minecraft.world.entity.ai.navigation.FlyingPathNavigation(this, level());
                nav.setCanOpenDoors(false);
                nav.setCanFloat(true);
                nav.setCanPassDoors(true);
                navigation = nav;
                moveControl = new GlideControl();
            } else {
                // A climber plans as if it could go straight up a wall, and does.
                navigation = swims ? new net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation(this, level())
                        : canClimb() ? new SqueezeNavigation.Climbing(this, level()) : createNavigation(level());
                moveControl = swims ? new SwimControl() : new WalkControl();
                jumpControl = new StepJumpControl();
                // It walks up a block (more, a big one) the way you would, a stride at a time, instead of hopping.
                setMaxUpStep(stepHeight());
                setNoGravity(false);
            }
            setPathfindingMalus(net.minecraft.world.level.pathfinder.BlockPathTypes.WATER, swims ? 0 : flies ? -1 : 8);
            setPathfindingMalus(net.minecraft.world.level.pathfinder.BlockPathTypes.WATER_BORDER, swims || flies ? 0 : 8);
            setPathfindingMalus(net.minecraft.world.level.pathfinder.BlockPathTypes.DANGER_FIRE, flies ? -1 : 8);
            base(net.minecraftforge.common.ForgeMod.SWIM_SPEED.get(), t.swimSpeed());
            BodyStats s = stats();
            if (s != null) base(Attributes.FLYING_SPEED, s.speed() * FLIGHT);
        }
        if (blisterCooldown > 0) blisterCooldown--;
        if (t.winged()) tickWings();
        if (t.fish()) tickFish();
    }

    // --- a fish: fast in the water, floundering out of it ------------------------------------------------

    private int dryTicks, flopCooldown, waterSearch;
    @Nullable
    private BlockPos waterAt;

    /**
     * In the water it points its body (and its nose, up or down) where it's going. Out of it, it dries
     * (hurting after {@link BodyTraits#DRY_GRACE} ticks) and flops: short, heavy hops, each towards the
     * nearest water it can find within 12 blocks, or anywhere if there's none.
     */
    private void tickFish() {
        Vec3 v = getDeltaMovement();
        if (isInWater()) {
            dryTicks = 0;
            waterAt = null;
            double flat = v.horizontalDistance();
            LivingEntity target = getTarget();
            if (flat > 0.04) {
                float yaw = (float) (Mth.atan2(v.z, v.x) * Mth.RAD_TO_DEG) - 90f;
                setYRot(Mth.approachDegrees(getYRot(), yaw, 12f));
                yBodyRot = getYRot();
            } else if (move() != null && target != null) {
                float yaw = (float) (Mth.atan2(target.getZ() - getZ(), target.getX() - getX()) * Mth.RAD_TO_DEG) - 90f;
                setYRot(Mth.approachDegrees(getYRot(), yaw, 15f));
                yBodyRot = getYRot();
            }
            float pitch = flat + Math.abs(v.y) < 0.02 ? 0 : (float) Math.max(-60, Math.min(60, -Mth.atan2(v.y, Math.max(flat, 0.05)) * Mth.RAD_TO_DEG));
            setXRot(Mth.approachDegrees(getXRot(), pitch, 6f));
            return;
        }
        if (isPassenger()) return;
        setXRot(0);
        dryTicks++;
        if (dryTicks > BodyTraits.DRY_GRACE && dryTicks % BodyTraits.DRY_EVERY == 0 && !isInWaterRainOrBubble()) {
            hurt(damageSources().dryOut(), 1);
        }
        getNavigation().stop();
        if (--waterSearch <= 0) {
            waterSearch = 20;
            waterAt = nearestWater(12);
        }
        if (!onGround() || --flopCooldown > 0) return;
        flopCooldown = 10 + getRandom().nextInt(10);
        double[] hop = BodyTraits.flop(body() == null ? 1 : body().scale());
        Vec3 dir;
        if (waterAt != null) {
            dir = new Vec3(waterAt.getX() + 0.5 - getX(), 0, waterAt.getZ() + 0.5 - getZ());
            dir = dir.lengthSqr() < 1e-4 ? Vec3.ZERO : dir.normalize();
            dir = dir.add((getRandom().nextDouble() - 0.5) * 0.5, 0, (getRandom().nextDouble() - 0.5) * 0.5);
        } else {
            double a = getRandom().nextDouble() * Math.PI * 2;
            dir = new Vec3(Math.cos(a), 0, Math.sin(a)).scale(0.5);
        }
        setDeltaMovement(dir.x * hop[0], hop[1], dir.z * hop[0]);
        if (dir.lengthSqr() > 1e-4) {
            float yaw = (float) (Mth.atan2(dir.z, dir.x) * Mth.RAD_TO_DEG) - 90f;
            setYRot(yaw);
            yBodyRot = yaw;
        }
        hasImpulse = true;
        sounds().play(FacsimileSounds.Cue.FLOP, 0.8f);
    }

    /** The nearest water block within {@code r} (a little up and down), its surface open to a fish; null if none. */
    @Nullable
    private BlockPos nearestWater(int r) {
        BlockPos at = blockPosition();
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double d = dx * dx + dz * dz;
                if (d > r * r || d >= bestD) continue;
                for (int dy = -3; dy <= 2; dy++) {
                    p.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz);
                    if (level().getFluidState(p).is(net.minecraft.tags.FluidTags.WATER)) {
                        best = p.immutable();
                        bestD = d;
                        break;
                    }
                }
            }
        }
        return best;
    }

    /** In the air: no fall to hurt it, and the beat of its wings. It never stays down: on the ground it takes off again. */
    private void tickWings() {
        fallDistance = 0;
        if (flier() && isAlive()) {
            setNoGravity(true);
            // (rf135: one carrying a rider, a Behemoth, takes off when its rider says so.)
            if (onGround() && !holding() && !stilled() && move() == null && !isVehicle()) {
                setDeltaMovement(getDeltaMovement().x, 0.5, getDeltaMovement().z);
                hasImpulse = true;
            }
        }
        if (onGround() || isInWater() || holding() || stilled()) return;
        if (--wingCooldown <= 0) {
            wingCooldown = 14 + getRandom().nextInt(6);
            sounds().play(FacsimileSounds.Cue.WINGBEAT, 0.55f);
        }
    }

    /** How hard it pushes itself through the air (vanilla's 0.02 is a bee's dawdle). */
    @Override
    protected float getFlyingSpeed() {
        return traits().winged() && !isInWater() ? (float) (getAttributeValue(Attributes.FLYING_SPEED) * 0.085) : super.getFlyingSpeed();
    }

    /**
     * A winged one keeps its face on what it's fighting: through every move and every blow, and while
     * it closes in, it turns square to you rather than flying side-on.
     */
    private void faceWhileFighting() {
        if (!traits().winged() || holding() || stilled()) return;
        LivingEntity target = getTarget();
        if (target == null || !target.isAlive()) return;
        if (move() == null) return;   // (gliding, it faces where it flies)
        double dx = target.getX() - getX(), dz = target.getZ() - getZ();
        if (dx * dx + dz * dz < 1e-4) return;
        float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
        setYRot(yaw);
        yBodyRot = yaw;
        yHeadRot = yaw;
        getLookControl().setLookAt(target, 60f, 60f);
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return !traits().winged() && super.causeFallDamage(distance, multiplier, source);
    }

    @Override
    public boolean canBreatheUnderwater() {
        return traits().aquatic() || super.canBreatheUnderwater();
    }

    @Override
    public boolean isPushedByFluid() {
        return !traits().aquatic() && super.isPushedByFluid();
    }

    @Override
    public void travel(Vec3 input) {
        if (isEffectiveAi() && climber().travel()) {
            calculateEntityAnimation(false);   // crawling along a ceiling
            return;
        }
        if (isEffectiveAi() && (holding() || stilled()) && getControllingPassenger() == null) {
            // Frozen, it stops dead where it stands: no walking on into the rest of its stride, no
            // coasting on what it was carrying (it only falls, if there's nothing under it).
            getNavigation().stop();
            setSpeed(0);
            setXxa(0);
            setZza(0);
            setJumping(false);
            stopOwnWalking();
            input = Vec3.ZERO;
        }
        if (isEffectiveAi() && isInWater() && seaForm() == SeaForm.BELL) {
            SunkenForms.bellTravel(this, input);   // on the beat of its bell
        } else if (isEffectiveAi() && isInWater() && perched > 0 && SunkenForms.touching(this)) {
            setDeltaMovement(Vec3.ZERO);   // a crab hanging on, still
        } else if (isEffectiveAi() && isInWater() && seaForm() == SeaForm.CRAWLER && (climbing() || getTarget() == null)) {
            super.travel(input);   // crawling: Minecraft's own climbing works in the water too
        } else if (isEffectiveAi() && isInWater() && traits().fish()) {
            // A fish always swims, hard: under its own power (the swim control steers).
            moveRelative((float) traits().fishThrust(), input);
            move(net.minecraft.world.entity.MoverType.SELF, getDeltaMovement());
            setDeltaMovement(getDeltaMovement().scale(0.9));
        } else if (isEffectiveAi() && isInWater() && traits().aquatic() && getTarget() != null) {
            // Swimming after its prey: under its own power, at its own pace (the swim control steers).
            moveRelative(0.02f * (float) traits().swimSpeed(), input);
            move(net.minecraft.world.entity.MoverType.SELF, getDeltaMovement());
            setDeltaMovement(getDeltaMovement().scale(0.9));
        } else {
            super.travel(input);
            if (isEffectiveAi() && climbing()) {
                Vec3 v = getDeltaMovement();
                // Frozen on a wall it holds on where it is; climbing, it comes up in heaves (or scurries).
                if ((holding() || stilled()) && shoved <= 0) setDeltaMovement(0, 0, 0);
                else if (v.y > 0) setDeltaMovement(v.x, v.y * climber().haul(), v.z);
            }
        }
    }

    /** Ticks a blow from outside (knockback, a blast) still carries it while it holds still. */
    private int shoved;

    /**
     * Holding still, it stops dead: none of its own stride or coasting. But not a push from outside: a
     * blow's knockback or a blast still moves it (it only stopped walking), until that's spent.
     */
    private void stopOwnWalking() {
        if (shoved > 0) return;
        Vec3 v = getDeltaMovement();
        setDeltaMovement(0, Math.min(0, v.y), 0);
    }

    @Override
    public void knockback(double strength, double x, double z) {
        super.knockback(strength, x, z);
        if (strength > 0) shoved = SHOVE_TICKS;
    }

    private static final int SHOVE_TICKS = 8;

    /** How high a step it walks straight up, blocks: a full block, or half its height if it's taller than two. */
    float stepHeight() {
        return (float) Math.max(1.05, Math.min(1.6, getBbHeight() * 0.5));
    }

    /**
     * Walking where it's going. Where a plain mob would hop up a ledge too high to step, a climber
     * keeps walking into it instead and goes up it hand over hand (see {@link FacsimileClimbing}).
     */
    private final class WalkControl extends net.minecraft.world.entity.ai.control.MoveControl {
        WalkControl() {
            super(Facsimile.this);
        }

        @Override
        public void tick() {
            super.tick();
            if (operation == Operation.JUMPING && climbs()) operation = Operation.MOVE_TO;
        }
    }

    /** Hops only when it can't climb: a climber goes up what it would have jumped. Swimming up still works as ever. */
    private final class StepJumpControl extends net.minecraft.world.entity.ai.control.JumpControl {
        StepJumpControl() {
            super(Facsimile.this);
        }

        @Override
        public void jump() {
            if (!climbs()) super.jump();
        }
    }

    /** Whether it goes up walls instead of jumping at them right now (on land, able to climb). */
    private boolean climbs() {
        return climbsNow() && !isInWater() && !isInLava() && !isPassenger();
    }

    /** In water, a swimmer steers straight for where it's going, up and down too; on land it walks. */
    private final class SwimControl extends net.minecraft.world.entity.ai.control.MoveControl {
        SwimControl() {
            super(Facsimile.this);
        }

        @Override
        public void tick() {
            if (!isInWater()) {
                super.tick();
                return;
            }
            LivingEntity target = getTarget();
            if (target != null && target.getY() > getY() + 0.5 && !target.isInWater()) {
                // Its prey is out of the water above: up to the surface after it.
                setDeltaMovement(getDeltaMovement().add(0, 0.006, 0));
            }
            if (operation != Operation.MOVE_TO || getNavigation().isDone()) {
                setSpeed(0);
                return;
            }
            double dx = wantedX - getX(), dy = wantedY - getY(), dz = wantedZ - getZ();
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d < 1e-4) {
                setSpeed(0);
                return;
            }
            float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
            setYRot(rotlerp(getYRot(), yaw, 90f));
            yBodyRot = getYRot();
            float speed = (float) (speedModifier * getAttributeValue(Attributes.MOVEMENT_SPEED));
            float s = Mth.lerp(0.125f, getSpeed(), speed);
            setSpeed(s);
            setDeltaMovement(getDeltaMovement().add(s * dx / d * 0.02, s * dy / d * 0.12, s * dz / d * 0.02));
        }
    }

    // --- blisters -------------------------------------------------------------------------------------

    /** A blister bursts (or, as it dies, all of them): a cloud of sickness where it stands. */
    private void burst(boolean all) {
        if (!(level() instanceof ServerLevel sl)) return;
        net.minecraft.world.entity.AreaEffectCloud cloud = new net.minecraft.world.entity.AreaEffectCloud(sl, getX(), getY() + 0.2, getZ());
        cloud.setOwner(this);
        float radius = all ? 2.8f : 1.6f;
        int duration = all ? 120 : 70;
        cloud.setRadius(radius);
        cloud.setDuration(duration);
        cloud.setRadiusPerTick(-radius / duration);
        cloud.setWaitTime(0);
        cloud.setFixedColor(0xA9B04A);
        cloud.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.POISON, all ? 120 : 70));
        cloud.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.CONFUSION, all ? 160 : 100));
        sl.addFreshEntity(cloud);
        sl.sendParticles(net.minecraft.core.particles.ParticleTypes.ITEM_SLIME, getX(), getY(0.5), getZ(), all ? 30 : 12,
                getBbWidth() * 0.4, getBbHeight() * 0.3, getBbWidth() * 0.4, 0.08);
        sounds().play(FacsimileSounds.Cue.BLISTER);
    }

    // --- a borrowed face ----------------------------------------------------------------------------

    /**
     * rf473: made late on a player's Backrooms shift, it comes wearing their face: a borrowed head if it hadn't one (not
     * for the sunken kind, whose heads are their own). Before it's in the world.
     */
    public void wearFace(Player p) {
        BodyGenome g = genome();
        if (g == null || !variant().isEmpty()) return;
        if (!borrowsFaces()) {
            if (RelicContent.bodies().get(com.jams.relicforge.core.facsimile.BodyPart.Slot.HEAD, "borrowed").isEmpty()) return;
            setBody(g.withHead("borrowed"));
            BodyStats s = stats();
            if (s != null) {
                applyStats(s);
                setHealth(getMaxHealth());
            }
        }
        entityData.set(FACE, java.util.Optional.of(p.getUUID()));
    }

    /**
     * Backrooms audit C: a quirk added to its body (the Mall's all move only unseen). Before it's in the world; unchanged
     * if it has it already.
     */
    public void addQuirk(String quirk) {
        BodyGenome g = genome();
        if (g == null || g.quirks().contains(quirk)) return;
        List<String> quirks = new java.util.ArrayList<>(g.quirks());
        quirks.add(quirk);
        setBody(new BodyGenome(g.seed(), g.plan(), g.torso(), g.segments(), g.head(), g.armL(), g.armR(), g.legL(), g.legR(),
                g.growths(), g.skin(), g.gait(), List.copyOf(quirks), g.scale(), g.tint(), g.fixtures()));
        hold = null;
    }

    /** Backrooms audit C: held still for {@code ticks} more by its floor's way of hunting (the School's wait for the bell). */
    public void pin(int ticks) {
        pinned = Math.max(pinned, ticks);
    }

    private int pinned;
    private boolean pinHeld;

    /**
     * Backrooms audit C (BR5 A): one made on a Backrooms floor wears a piece of that floor's furniture, the slot the
     * Department Heads use (a lampshade, goggles, a cone, a satchel, price tags...). Before it's in the world; unchanged
     * if none of the floor's fixtures fits its body.
     */
    public void wearFloorFixture(String level, long seed) {
        BodyGenome g = genome();
        BodyPool pool = RelicContent.bodies();
        if (g == null || !variant().isEmpty() || !pool.complete()) return;
        List<com.jams.relicforge.core.facsimile.BodyPart> fixtures = com.jams.relicforge.core.facsimile.BodyGenerator.fixtures(pool, "level:" + level);
        if (fixtures.isEmpty()) return;
        com.jams.relicforge.core.random.SeededRandom r = new com.jams.relicforge.core.random.SeededRandom(seed);
        for (int tries = 0; tries < 4; tries++) {
            String id = fixtures.get(r.nextInt(fixtures.size())).id();
            BodyGenome out = com.jams.relicforge.core.backrooms.boss.BossBodies.wear(pool, g, id, r.nextLong());
            if (out == null) continue;
            setBody(out);
            BodyStats s = stats();
            if (s != null) {
                applyStats(s);
                setHealth(getMaxHealth());
            }
            return;
        }
    }

    /** rf473: something much worse takes its place next tick (if there's room and no other Mutant near), as a deep spawn's can. */
    public void turnMutant() {
        if (getType() == ModEntities.FACSIMILE.get()) becomeMutant = true;
    }

    /** Whose face its head wears (a borrowed head only), by player id. */
    public java.util.Optional<UUID> borrowedFace() {
        return entityData.get(FACE);
    }

    /** Whether its head takes faces (a head part that provides "borrowed"). */
    public boolean borrowsFaces() {
        BodyGenome g = genome();
        return g != null && RelicContent.bodies().get(com.jams.relicforge.core.facsimile.BodyPart.Slot.HEAD, g.head())
                .map(p -> p.provides().contains("borrowed")).orElse(false);
    }

    /**
     * A borrowed head takes the face of what it hunts (a player), or failing that the nearest player
     * within 24 blocks; it keeps a face until it hunts someone else. Taking one is not quiet.
     */
    private void borrowFace() {
        if (!borrowsFaces() || !(level() instanceof ServerLevel sl)) return;
        Player from = getTarget() instanceof Player p && !p.isSpectator() ? p : null;
        java.util.Optional<UUID> wearing = entityData.get(FACE);
        if (from == null && wearing.isEmpty()) {
            Player near = level().getNearestPlayer(this, 24);
            if (near != null && !near.isSpectator()) from = near;
        }
        if (from == null) return;
        UUID id = from.getUUID();
        if (wearing.isPresent() && wearing.get().equals(id)) return;
        entityData.set(FACE, java.util.Optional.of(id));
        sounds().play(FacsimileSounds.Cue.BORROW);
        sl.sendParticles(new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(0.55f, 0.04f, 0.06f), 1.2f),
                getX(), getEyeY(), getZ(), 24, getBbWidth() * 0.3, 0.25, getBbWidth() * 0.3, 0);
    }

    FacsimileCombat combat() {
        if (combat == null) combat = new FacsimileCombat(this);
        return combat;
    }

    FacsimileSounds sounds() {
        if (sounds == null) sounds = new FacsimileSounds(this);
        return sounds;
    }

    // --- its plain blow -----------------------------------------------------------------------------

    @Nullable
    private MeleeReach meleeReach() {
        BodyAssembly.Assembled body = body();
        if (body == null) return null;
        if (body != meleeBody) {
            meleeBody = body;
            meleeReach = MeleeReach.of(body);
        }
        return meleeReach;
    }

    /**
     * Whether its hands (or, armless, its jaws) get to {@code e} from where it stands: measured
     * from its shoulders, as long as its arms, never further than vanilla's hitbox-based reach.
     * Whatever is pressed right up against it can always be hit.
     */
    boolean canStrike(LivingEntity e) {
        MeleeReach m = meleeReach();
        if (m == null) return true; // no body yet: leave it to vanilla's rule
        net.minecraft.world.phys.AABB box = e.getBoundingBox(), own = getBoundingBox();
        double[] min = {box.minX, box.minY, box.minZ}, max = {box.maxX, box.maxY, box.maxZ};
        if (MeleeReach.touching(new double[]{own.minX, own.minY, own.minZ}, new double[]{own.maxX, own.maxY, own.maxZ},
                min, max, MeleeReach.TOUCH)) return true;
        BodyAssembly.Assembled body = body();
        BodyFrame frame = new BodyFrame(getX(), getY(), getZ(), yBodyRot, body == null ? 1 : body.scale());
        return m.reaches(frame, min, max, MeleeReach.SLACK);
    }

    // --- moves (synced so the client can show the tells) ---------------------------------------------

    void setMove(@Nullable FacsimileKit.Move move, FacsimileKit.Phase phase) {
        entityData.set(MOVE, (byte) (move == null ? 0 : (move.ordinal() + 1) | phase.ordinal() << 4));
        entityData.set(MOVE_AT, (int) level().getGameTime());
    }

    /** The move it's making, or null. */
    @Nullable
    public FacsimileKit.Move move() {
        int m = (entityData.get(MOVE) & 15) - 1;
        return m < 0 || m >= FacsimileKit.Move.values().length ? null : FacsimileKit.Move.values()[m];
    }

    public FacsimileKit.Phase movePhase() {
        if (move() == null) return FacsimileKit.Phase.NONE;
        int p = (entityData.get(MOVE) >> 4) & 15;
        return p < FacsimileKit.Phase.values().length ? FacsimileKit.Phase.values()[p] : FacsimileKit.Phase.NONE;
    }

    /**
     * How far through the current phase of its move it is, 0 to 1. On a client, timed from when the
     * phase was heard of, by the client's own clock (the server's clock and the packet's lag would
     * otherwise eat into a short tell).
     */
    public float moveProgress(float partial) {
        FacsimileKit.Move m = move();
        if (m == null) return 0;
        int length = Math.max(1, m.length(movePhase()));
        long start = level().isClientSide() ? moveHeard : entityData.get(MOVE_AT);
        float t = (level().getGameTime() - start + partial) / length;
        return Math.max(0, Math.min(1, t));
    }

    // --- thralls (rf58) ----------------------------------------------------------------------------

    /** A body to show off (client side, a screen's preview of a thrall-to-be): no stats, no AI. */
    public void previewBody(BodyGenome g) {
        setBody(g);
        refreshDimensions();
    }

    public boolean isThrall() {
        return thrallOwner != null;
    }

    /** Whose thrall it is, on either side (synced): what the client's ash tint reads. */
    public java.util.Optional<UUID> thrallOf() {
        return entityData.get(THRALL);
    }

    /** A puppeteer's marionette on its strings (puppet.PuppetService): a thrall that does nothing of its own accord. Server side. */
    public boolean isPuppet() {
        return thrallOwner != null && getPersistentData().contains(com.jams.relicforge.puppet.PuppetService.TAG);
    }

    @Nullable
    public UUID thrallOwner() {
        return thrallOwner;
    }

    /** rf282: the mutant (or brood sac's maker) it was shed or spawned by, or null for one of its own. */
    @Nullable
    public UUID parentId() {
        return parentId;
    }

    public long thrallRelic() {
        return thrallRelic;
    }

    public long thrallRaisedAt() {
        return thrallRaisedAt;
    }

    public String thrallPerk() {
        return thrallPerk;
    }

    public double thrallPerkPower() {
        return thrallPerkPower;
    }

    @Nullable
    public com.jams.relicforge.core.relic.RelicGenome thrallGenome() {
        return thrallGenome;
    }

    /**
     * Rises as {@code owner}'s thrall, wearing {@code body} (core.summon.ThrallBodies, Grafting):
     * its parts set its speed and moves, the rite sets its health and attack. It carries no relics,
     * drops nothing, never despawns and crumbles when its time is up.
     */
    public void becomeThrall(LivingEntity owner, com.jams.relicforge.core.relic.RelicGenome relic,
                             com.jams.relicforge.core.summon.ThrallSpec spec, com.jams.relicforge.core.summon.Remains remains,
                             BodyGenome body, double health, double attack) {
        thrallOwner = owner.getUUID();
        entityData.set(THRALL, java.util.Optional.of(thrallOwner));
        thrallRelic = relic.seed();
        thrallRaisedAt = level().getGameTime();
        thrallLeft = spec.lifetimeTicks();
        thrallPerk = spec.perk();
        thrallPerkPower = spec.perkPower();
        thrallGenome = relic;
        thrallJoined = true;
        setBody(body);
        BodyStats s = stats();
        if (s != null) applyStats(s);
        base(Attributes.MAX_HEALTH, health);
        base(Attributes.ATTACK_DAMAGE, attack);
        setHealth(getMaxHealth());
        RelicBearer.get(this).ifPresent(b -> {
            b.clear();
            b.markRolled();
        });
        setPersistenceRequired();
        // rf557: named for its owner ("Jams's risen zombie"), shown as any name is, when you look at it
        net.minecraft.network.chat.Component what = net.minecraft.network.chat.Component.translatable(remains.name());
        setCustomName(owner instanceof net.minecraft.world.entity.player.Player
                ? net.minecraft.network.chat.Component.translatable("entity.relicforge.thrall_of", owner.getName(), what)
                : net.minecraft.network.chat.Component.translatable("entity.relicforge.thrall", what));
        refreshDimensions();
    }

    /**
     * The Bloom's Host Rising (zombie outbreak thread E): fights for {@code owner} for {@code ticks} as a thrall does,
     * keeping its own body, then crumbles. It carries nothing and drops nothing.
     */
    public void becomeHost(LivingEntity owner, int ticks) {
        thrallOwner = owner.getUUID();
        entityData.set(THRALL, java.util.Optional.of(thrallOwner));
        thrallRaisedAt = level().getGameTime();
        thrallLeft = ticks;
        thrallJoined = true;
        RelicBearer.get(this).ifPresent(b -> {
            b.clear();
            b.markRolled();
        });
        setPersistenceRequired();
    }

    @Nullable
    private LivingEntity owner() {
        if (thrallOwner == null || !(level() instanceof ServerLevel sl)) return null;
        return sl.getEntity(thrallOwner) instanceof LivingEntity l ? l : null;
    }

    /** Its owner and the owner's other thralls are its allies. */
    @Override
    public boolean isAlliedTo(Entity other) {
        if (thrallOwner != null) {
            if (other.getUUID().equals(thrallOwner)) return true;
            if (other instanceof Facsimile f && thrallOwner.equals(f.thrallOwner)) return true;
        } else if (other instanceof Facsimile f && f.thrallOwner != null) {
            return false;   // wild ones and thralls are not one pack
        }
        return super.isAlliedTo(other);
    }

    @Override
    public boolean canAttack(LivingEntity target) {
        return !(thrallOwner != null && isAlliedTo(target)) && super.canAttack(target);
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return thrallOwner == null && super.removeWhenFarAway(distance);
    }

    /** A thrall stays on in peaceful (it's its owner's, not a monster of the world's). */
    @Override
    public boolean shouldDespawnInPeaceful() {
        return thrallOwner == null && super.shouldDespawnInPeaceful();
    }

    /**
     * No boats or minecarts: its own box is only its trunk, so one would carry it off with the rest of its
     * body through the walls, and trap it there. Its owner can still sit a thrall in one.
     */
    @Override
    protected boolean canRide(Entity vehicle) {
        if (thrallOwner == null && (vehicle instanceof net.minecraft.world.entity.vehicle.Boat
                || vehicle instanceof net.minecraft.world.entity.vehicle.AbstractMinecart)) return false;
        return super.canRide(vehicle);
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        boolean hit = super.doHurtTarget(target);
        if (hit && !level().isClientSide() && target instanceof LivingEntity t) hunt().onStrike(t);   // a heel caught
        if (hit && thrallOwner != null && target instanceof LivingEntity t) {
            LivingEntity o = owner();
            if (o != null) com.jams.relicforge.summon.ThrallService.onThrallHit(this, o, t);
        }
        return hit;
    }

    private static final UUID FRENZY_ID = UUID.fromString("5b0f3e2c-7a51-4f0b-9a57-2f6c1d1e5a01");

    /** Its time runs down; it keeps its hands off its own side; frenzy follows its owner's health. */
    private void tickThrall() {
        if (!thrallJoined) {
            thrallJoined = true;
            com.jams.relicforge.summon.ThrallService.rejoin(this);
        }
        if (--thrallLeft <= 0) {
            com.jams.relicforge.summon.ThrallService.crumble(this);
            return;
        }
        if (isPuppet()) {
            // Cornerstone puppetry: its strings steer it (target, place, rig), not a thrall's own wits.
            com.jams.relicforge.puppet.PuppetService.tick(this);
            return;
        }
        if (tickCount % 10 != 0) return;
        LivingEntity t = getTarget();
        if (t != null && isAlliedTo(t)) setTarget(null);
        LivingEntity o = owner();
        AttributeInstance attack = getAttribute(Attributes.ATTACK_DAMAGE);
        if (attack != null && thrallPerk.equals("frenzy")) {
            boolean on = o != null && o.getHealth() < o.getMaxHealth() * 0.5f;
            boolean has = attack.getModifier(FRENZY_ID) != null;
            if (on && !has) attack.addTransientModifier(new AttributeModifier(FRENZY_ID, "Thrall frenzy", thrallPerkPower,
                    AttributeModifier.Operation.MULTIPLY_BASE));
            else if (!on && has) attack.removeModifier(FRENZY_ID);
        }
        if (level() instanceof ServerLevel sl && tickCount % 20 == 0) {
            sl.sendParticles(net.minecraft.core.particles.ParticleTypes.SOUL, getX(), getY() + getBbHeight() * 0.9, getZ(), 1,
                    getBbWidth() * 0.3, 0.1, getBbWidth() * 0.3, 0.005);
        }
    }

    /** Stays near its owner when it has nothing to fight; catches up by stepping out of the dark beside them. */
    private final class FollowOwnerGoal extends Goal {
        FollowOwnerGoal() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (thrallOwner == null || isPuppet() || (getTarget() != null && getTarget().isAlive())) return false;
            LivingEntity o = owner();
            return o != null && distanceToSqr(o) > 36;
        }

        @Override
        public boolean canContinueToUse() {
            LivingEntity o = owner();
            return thrallOwner != null && o != null && (getTarget() == null || !getTarget().isAlive()) && distanceToSqr(o) > 9;
        }

        @Override
        public void tick() {
            LivingEntity o = owner();
            if (o == null) return;
            if (distanceToSqr(o) > 24 * 24 && tickCount % 10 == 0) {
                // Somewhere safe beside them, as a tamed wolf would: room for its body, on solid ground,
                // not in lava or fire. Behind them first; else a spot round them; else it walks.
                Vec3 behind = o.position().subtract(o.getLookAngle().multiply(2, 0, 2));
                BlockPos at = BlockPos.containing(behind.x, o.getY(), behind.z);
                for (int i = 0; i < 12 && !safeLanding(at); i++) {
                    at = o.blockPosition().offset(getRandom().nextInt(7) - 3, getRandom().nextInt(3) - 1, getRandom().nextInt(7) - 3);
                }
                if (safeLanding(at)) {
                    moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, getYRot(), getXRot());
                    getNavigation().stop();
                    return;
                }
            }
            getLookControl().setLookAt(o, 30f, 30f);
            if (tickCount % 10 == 0) getNavigation().moveTo(o, 1.15);
        }

        @Override
        public void stop() {
            getNavigation().stop();
        }
    }

    /** Whether it can step out of the dark at {@code at}: ground to stand on (or wings), nothing that burns, room for its body. */
    private boolean safeLanding(BlockPos at) {
        net.minecraft.world.level.pathfinder.BlockPathTypes type = net.minecraft.world.level.pathfinder.WalkNodeEvaluator
                .getBlockPathTypeStatic(level(), at.mutable());
        if (type != net.minecraft.world.level.pathfinder.BlockPathTypes.WALKABLE
                && !(flier() && type == net.minecraft.world.level.pathfinder.BlockPathTypes.OPEN)) return false;
        AABB box = getBoundingBox().move(at.getX() + 0.5 - getX(), at.getY() - getY(), at.getZ() + 0.5 - getZ());
        return level().noCollision(this, box) && !level().containsAnyLiquid(box);
    }

    /** Fights what its owner fights: whatever hurt them, or whatever they last hit. */
    private final class DefendOwnerGoal extends net.minecraft.world.entity.ai.goal.target.TargetGoal {
        @Nullable
        private LivingEntity picked;

        DefendOwnerGoal() {
            super(Facsimile.this, false);
            setFlags(EnumSet.of(Flag.TARGET));
        }

        @Override
        public boolean canUse() {
            LivingEntity o = owner();
            if (o == null || isPuppet()) return false;
            LivingEntity attacker = o.getLastHurtByMob();
            LivingEntity victim = o.getLastHurtMob();
            picked = attacker != null && attacker.isAlive() && !isAlliedTo(attacker) ? attacker
                    : victim != null && victim.isAlive() && !isAlliedTo(victim) ? victim : null;
            return picked != null && picked != getTarget()
                    && canAttack(picked, net.minecraft.world.entity.ai.targeting.TargetingConditions.DEFAULT);
        }

        @Override
        public void start() {
            mob.setTarget(picked);
            super.start();
        }
    }

    // --- brood ------------------------------------------------------------------------------------

    public boolean isMinion() {
        return minion;
    }

    /** Births a small Facsimile from its brood sac (server side), or null if it can't. */
    @Nullable
    Facsimile birth() {
        if (minion || !(level() instanceof ServerLevel sl)) return null; // a spawn never births more
        BodyPool pool = RelicContent.bodies();
        BodyGenome g = genome();
        if (!pool.complete() || g == null) return null;
        Facsimile child = ModEntities.FACSIMILE.get().create(sl);
        if (child == null) return null;
        // Out of the sac: behind it, in front of it, or at a side, at about mid-height.
        String socket = g.growths().stream().filter(gr -> gr.part().equals("brood_sac")).map(BodyGenome.Growth::socket)
                .findFirst().orElse("back");
        Vec3 ahead = Vec3.directionFromRotation(0, yBodyRot);
        Vec3 out = switch (socket) {
            case "belly", "chest", "cavity" -> ahead;
            case "side_l" -> new Vec3(ahead.z, 0, -ahead.x);
            case "side_r" -> new Vec3(-ahead.z, 0, ahead.x);
            default -> ahead.scale(-1);
        };
        Vec3 at = position().add(out.scale(getBbWidth() * 0.5 + 0.3)).add(0, getBbHeight() * 0.45, 0);
        child.becomeMinion(this, BodyGenerator.minion(pool, getRandom().nextLong()));
        child.moveTo(at.x, at.y, at.z, yBodyRot, 0);
        if (!sl.noCollision(child)) child.moveTo(getX(), getY(), getZ(), yBodyRot, 0);
        child.setDeltaMovement(out.x * 0.3, 0.25, out.z * 0.3);
        sl.addFreshEntity(child);
        return child;
    }

    private void becomeMinion(Facsimile parent, BodyGenome g) {
        minion = true;
        parentId = parent.getUUID();
        setBody(g);
        BodyStats s = stats();
        if (s == null) return;
        base(Attributes.MAX_HEALTH, Math.min(14, s.health()));   // frail
        base(Attributes.MOVEMENT_SPEED, s.speed() + 0.05);   // small and quick
        base(Attributes.ATTACK_DAMAGE, s.attack() * 0.5);
        base(Attributes.ARMOR, 0);
        base(Attributes.FOLLOW_RANGE, s.followRange());
        setHealth(getMaxHealth());
    }

    /** rf282: a relic's summoned Facsimile, as small and frail as a brood's (its summoner's clock, not a parent's, ends it). */
    private void becomeSummoned(BodyGenome g) {
        setBody(g);
        BodyStats s = stats();
        if (s == null) return;
        base(Attributes.MAX_HEALTH, Math.min(14, s.health()));
        base(Attributes.MOVEMENT_SPEED, s.speed() + 0.05);
        base(Attributes.ATTACK_DAMAGE, s.attack() * 0.5);
        base(Attributes.ARMOR, 0);
        base(Attributes.FOLLOW_RANGE, s.followRange());
        setHealth(getMaxHealth());
    }

    /**
     * Shed by a mutant as it mutates: a full-size Facsimile (no freezing quirks, no relics, no loot)
     * with half an ordinary one's health, that hunts with it and dies with it.
     */
    void becomeShed(Facsimile parent, BodyGenome g) {
        minion = true;
        shed = true;
        parentId = parent.getUUID();
        setBody(g);
        BodyStats s = stats();
        if (s == null) return;
        applyStats(s);
        base(Attributes.MAX_HEALTH, Math.max(8, s.health() * com.jams.relicforge.core.facsimile.Mutant.SHED_HEALTH));
        setHealth(getMaxHealth());
    }

    /** A spawn hunts what its parent hunts, and doesn't outlive it for long. */
    private void tickMinion() {
        lifetime++;
        if (tickCount % 20 != 0 || !(level() instanceof ServerLevel sl)) return;
        Entity parent = parentId == null ? null : sl.getEntity(parentId);
        if ((parent == null || !parent.isAlive()) && lifetime > 200 || (!shed && lifetime > 2400)) {
            kill();
            return;
        }
        if (parent instanceof Facsimile p && getTarget() == null && p.getTarget() != null) setTarget(p.getTarget());
    }

    @Nullable
    private Hold holdState() {
        BodyGenome g = genome();
        if (g == null) return null;
        if (hold == null) {
            hold = new Hold(g.quirks().stream().filter(this::has).toList(), getUUID().getLeastSignificantBits());
            hold.setCommitted(savedCommitted);
            hold.setUnseenBroken(savedUnseenBroken);
        }
        return hold;
    }

    /** Whether its prey has moved more than a little over the last few ticks (core.facsimile.Trail). */
    private boolean moving(LivingEntity target) {
        if (target != trailOf) {
            trailOf = target;
            trail.clear();
        }
        return trail.push(target.getX(), target.getY(), target.getZ());
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        // Caught in a wall it could get out of lower down (a gap closed on it, it came out of hiding in a
        // nook): it stoops, or crawls.
        if (!level().isClientSide() && source.is(net.minecraft.world.damagesource.DamageTypes.IN_WALL) && squeeze() != null) {
            for (int i = squeezing() ? 3 : stooping() ? 2 : 1; i < HEIGHTS.length; i++) {
                if (fitsAs(HEIGHTS[i], position())) {
                    setStoop(i);
                    return false;
                }
            }
        }
        // rf122: a bone shield arm takes the edge off blows from in front.
        if (!level().isClientSide() && traits().shielded() && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_SHIELD)
                && source.getSourcePosition() != null) {
            Vec3 to = source.getSourcePosition().subtract(position()).multiply(1, 0, 1);
            Vec3 facing = Vec3.directionFromRotation(0, yBodyRot);
            if (to.lengthSqr() > 1e-4 && to.normalize().dot(facing) >= BodyTraits.SHIELD_COS) {
                amount *= (float) BodyTraits.SHIELD_SHARE;
                level().playSound(null, getX(), getY(), getZ(), net.minecraft.sounds.SoundEvents.SHIELD_BLOCK, getSoundSource(), 0.8f, 0.7f);
            }
        }
        // (A blast pushes it after it hurts it: let that through a freeze too.)
        if (!level().isClientSide() && source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)) shoved = SHOVE_TICKS;
        boolean hit = super.hurt(source, amount);
        if (hit && !level().isClientSide()) {
            // Struck while someone's eyes hold it frozen: it remembers who, and goes for them first when it's let go.
            if (holding() && hold != null && hold.unseenActive() && source.getEntity() instanceof Player p) hunt().strikeGrudge = p.getUUID();
            hunt().onHurt(source);
            hurtSinceTick = true;
            climber().onHurt();
            combat().onHurt(amount);
            combat().onHurtBy(source.getEntity());
            // A blow can burst a blister (not too often: there are only so many).
            if (traits().blistered() && amount >= 2 && blisterCooldown <= 0 && isAlive() && getRandom().nextFloat() < 0.4f) {
                blisterCooldown = 30;
                burst(false);
            }
        }
        return hit;
    }

    /** Gore: which hit piece each bone is in, for the body last asked about (client). */
    private int[] goreSlots;
    private BodyAssembly.Assembled goreSlotsBody;

    /** Gore: legs that are gone no longer step and leave its body sagging toward them; broken ones drag (client). */
    private void goreLegs(LimbRig rig, BodyAssembly.Assembled body) {
        com.jams.relicforge.gore.Limbs limbs = com.jams.relicforge.gore.Limbs.get(this);
        long state = limbs == null ? 0 : limbs.state();
        if (state == 0 && goreSlots == null) return;
        if (goreSlotsBody != body) {
            goreSlotsBody = body;
            goreSlots = HitParts.boneSlots(body);
        }
        for (int i = 0; i < rig.size(); i++) {
            int[] chain = rig.limb(i).chain();
            int slot = chain.length == 0 || chain[0] >= goreSlots.length ? -1 : goreSlots[chain[0]];
            int stage = slot < 0 ? 0 : com.jams.relicforge.core.gore.LimbState.stage(state, slot);
            rig.wound(i, stage == com.jams.relicforge.core.gore.LimbState.GONE, stage == com.jams.relicforge.core.gore.LimbState.BROKEN);
        }
    }

    @Override
    public void die(DamageSource source) {
        boolean wasDead = dead;
        super.die(source);
        if (isRemoved()) return;   // a puppet that broke instead (puppet.PuppetService) is already back in its relic
        if (!level().isClientSide() && !wasDead) playDeathVoice();
        if (!level().isClientSide()) combat().onDeath();
        if (!level().isClientSide() && !wasDead && traits().blistered() && !minion) burst(true);
        // rf447: only a death that happened (a cancelled LivingDeathEvent leaves it standing, and a covenant spirit alive).
        if (!level().isClientSide() && !wasDead && dead && thrallOwner != null) com.jams.relicforge.summon.ThrallService.onThrallDeath(this, owner());
        if (!level().isClientSide() && !wasDead && dead && source.getEntity() instanceof net.minecraft.server.level.ServerPlayer sp && body() != null) {
            // Legs counted at the hip: a leg bone hung off something that isn't more of the same leg.
            List<BodyAssembly.Placed> bones = body().bones();
            int legs = 0;
            for (BodyAssembly.Placed p : bones)
                if (p.kind() == BodyAssembly.Kind.LEG && p.parent() >= 0 && bones.get(p.parent()).kind() != BodyAssembly.Kind.LEG) legs++;
            if (legs >= 9) com.jams.relicforge.advancement.CodeAdvancements.award(sp, "field/nine_legs");
        }
        setNoGravity(false);   // a dead flier falls
    }

    /**
     * Besides its own table, each of its growths has one of its own (data/relicforge/loot_tables/facsimile_parts/
     * &lt;part&gt;.json): a winged one can drop a wing membrane, a gilled one a gill. Rolled with the kill's context, so
     * killed-by-player and Looting work as in any entity table. (Not under entities/: the artifact drop rolls once.)
     */
    @Override
    protected void dropFromLootTable(DamageSource source, boolean byPlayer) {
        super.dropFromLootTable(source, byPlayer);
        BodyGenome g = genome();
        if (minion || thrallOwner != null || g == null || !(level() instanceof ServerLevel sl)) return;
        net.minecraft.world.level.storage.loot.LootParams.Builder b = new net.minecraft.world.level.storage.loot.LootParams.Builder(sl)
                .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.THIS_ENTITY, this)
                .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.ORIGIN, position())
                .withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.DAMAGE_SOURCE, source)
                .withOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.KILLER_ENTITY, source.getEntity())
                .withOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.DIRECT_KILLER_ENTITY, source.getDirectEntity());
        if (byPlayer && lastHurtByPlayer != null) {
            b = b.withParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.LAST_DAMAGE_PLAYER, lastHurtByPlayer)
                    .withLuck(lastHurtByPlayer.getLuck());
        }
        net.minecraft.world.level.storage.loot.LootParams params = b.create(net.minecraft.world.level.storage.loot.parameters.LootContextParamSets.ENTITY);
        java.util.Set<String> parts = new java.util.LinkedHashSet<>();
        for (BodyGenome.Growth gr : g.growths()) parts.add(gr.part());
        // (A sea body's head and plan drop too: fangs, scales. Tables that don't exist roll nothing.)
        if (traits().fish()) {
            parts.add(g.head());
            parts.add(g.plan());
        }
        BodyGenerator.Size size = seaSize();
        int rolls = size == BodyGenerator.Size.MEGALODON ? 3 : size == BodyGenerator.Size.GREAT ? 2 : 1;
        for (String part : parts) {
            net.minecraft.world.level.storage.loot.LootTable table = sl.getServer().getLootData()
                    .getLootTable(com.jams.relicforge.RelicForge.id("facsimile_parts/" + part));
            for (int i = 0; i < rolls; i++) table.getRandomItems(params, getRandom().nextLong(), this::spawnAtLocation);
        }
        if (size == BodyGenerator.Size.GREAT || size == BodyGenerator.Size.MEGALODON) {
            sl.getServer().getLootData().getLootTable(com.jams.relicforge.RelicForge.id("facsimile_parts/size_" + size.name().toLowerCase(java.util.Locale.ROOT)))
                    .getRandomItems(params, getRandom().nextLong(), this::spawnAtLocation);
        }
    }

    @Override
    public net.minecraft.resources.ResourceLocation getDefaultLootTable() {
        if (minion || thrallOwner != null) return net.minecraft.world.level.storage.loot.BuiltInLootTables.EMPTY;
        // The sunken and winged kinds drop what any Facsimile does (their own parts add the rest).
        if (!variant().isEmpty()) return ModEntities.FACSIMILE.get().getDefaultLootTable();
        return super.getDefaultLootTable();
    }

    @Override
    public int getExperienceReward() {
        if (thrallOwner != null) return 0;
        if (minion) return 1;
        BodyGenome g = genome();
        // A great fish is worth more, a megalodon a lot more.
        return g != null && traits().fish() ? (int) Math.round(super.getExperienceReward() * Math.max(1, g.scale() * g.scale()))
                : super.getExperienceReward();
    }

    private void setRush(boolean on) {
        AttributeInstance speed = getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        on &= !goreDown();   // no rushing on its stumps
        boolean has = speed.getModifier(RUSH_ID) != null;
        if (on && !has) speed.addTransientModifier(new AttributeModifier(RUSH_ID, "Facsimile rush", 0.45, AttributeModifier.Operation.MULTIPLY_BASE));
        else if (!on && has) speed.removeModifier(RUSH_ID);
    }

    /** A player has it in view: looking roughly at it, with nothing in between. */
    public boolean watchedBy(Player p) {
        if (p.isSpectator()) return false;
        Vec3 look = p.getViewVector(1f).normalize();
        Vec3 to = new Vec3(getX() - p.getX(), getY(0.5) - p.getEyeY(), getZ() - p.getZ());
        double d = to.length();
        if (d < 1e-3) return true;
        double needed = 0.85 - 0.25 / Math.max(1, d / 2); // a bigger cone when it's close
        return look.dot(to.scale(1 / d)) > needed && p.hasLineOfSight(this);
    }

    /** The last look round for watchers, and when (audit 2026-10-25, P3: a raycast per player every 2nd tick, not each). */
    private boolean watchedLast;
    private int watchedAt = -100;

    private boolean watchedByAnyone(double range) {
        if (tickCount - watchedAt < 2 && tickCount >= watchedAt) return watchedLast;
        watchedAt = tickCount;
        return watchedLast = lookedAtByAnyone(range);
    }

    private boolean lookedAtByAnyone(double range) {
        for (Player p : level().players()) {
            if (p.isSpectator() || p.distanceToSqr(this) > range * range) continue;
            if (watchedBy(p)) return true;
        }
        return false;
    }

    // --- mimicry ------------------------------------------------------------------------------------

    private static final SoundEvent[] MIMIC = {
            SoundEvents.GENERIC_EAT, SoundEvents.PLAYER_BURP, SoundEvents.WOODEN_DOOR_OPEN, SoundEvents.WOODEN_DOOR_CLOSE,
            SoundEvents.CHEST_OPEN, SoundEvents.CHEST_CLOSE, SoundEvents.STONE_HIT, SoundEvents.STONE_BREAK,
            SoundEvents.PLAYER_HURT, SoundEvents.ARROW_SHOOT, SoundEvents.PLAYER_ATTACK_SWEEP};
    private static final int STEP = -1;

    /** Plays a player's sounds back from where it lurks, when nobody can see it doing it. */
    private void tickMimic() {
        if (!mimicQueue.isEmpty()) {
            int[] next = mimicQueue.peek();
            if (--next[0] <= 0) {
                mimicQueue.poll();
                SoundEvent sound;
                if (next[1] == STEP) {
                    BlockState below = level().getBlockState(blockPosition().below());
                    sound = below.getSoundType(level(), blockPosition().below(), this).getStepSound();
                } else {
                    sound = MIMIC[next[1]];
                }
                // rf557 (audit P11 D): on the hostile slider, without the copied sound's own subtitle ("Player hurts"
                // read as a friend in trouble), under a line of its own
                level().playSound(null, getX(), getY(), getZ(), MobVoice.quiet(sound), SoundSource.HOSTILE, 0.9f, next[2] / 100f);
            }
            return;
        }
        if (!has("mimic") || --mimicCooldown > 0) return;
        mimicCooldown = 200 + getRandom().nextInt(400);
        Player near = level().getNearestPlayer(this, 24);
        if (near == null || near.isCreative() || near.isSpectator() || (near.hasLineOfSight(this) && watchedBy(near))) return;
        RandomSource r = getRandom();
        int pitch = 95 + r.nextInt(10);
        switch (r.nextInt(6)) {
            case 0 -> { for (int i = 0; i < 4 + r.nextInt(4); i++) mimicQueue.add(new int[]{i == 0 ? 1 : 6, STEP, pitch}); }
            case 1 -> {
                for (int i = 0; i < 3; i++) mimicQueue.add(new int[]{i == 0 ? 1 : 4, 0, 80 + r.nextInt(40)});
                mimicQueue.add(new int[]{8, 1, pitch});
            }
            case 2 -> {
                mimicQueue.add(new int[]{1, 2, pitch});
                mimicQueue.add(new int[]{30 + r.nextInt(30), 3, pitch});
            }
            case 3 -> {
                mimicQueue.add(new int[]{1, 4, pitch});
                mimicQueue.add(new int[]{40 + r.nextInt(40), 5, pitch});
            }
            case 4 -> {
                for (int i = 0; i < 4; i++) mimicQueue.add(new int[]{i == 0 ? 1 : 5, 6, pitch});
                mimicQueue.add(new int[]{5, 7, pitch});
            }
            default -> mimicQueue.add(new int[]{1, 8 + r.nextInt(3), pitch});
        }
        sounds().play(FacsimileSounds.Cue.ECHO); // "Something copies you"
    }

    // --- goals --------------------------------------------------------------------------------------

    /** Holds perfectly still while a quirk says so. A statue doesn't breathe, turn or strike. */
    private final class HoldStillGoal extends Goal {
        HoldStillGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
        }

        @Override
        public boolean canUse() {
            return holding() || stilled() || ruleStill();
        }

        @Override
        public void start() {
            getNavigation().stop();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            getNavigation().stop();
            // Stopped by a quirk of its own (not by your eyes on it), it stares straight back at you.
            LivingEntity t = getTarget();
            if (staring && t != null) getLookControl().setLookAt(t, 360f, 360f);
            // Straining towards someone who isn't looking: its head creaks round to them, a little at a time.
            else if (straining() && t != null) getLookControl().setLookAt(t, 1.5f, 1.5f);
            stopOwnWalking();
        }
    }

    /**
     * Its plain blow: vanilla's chase-and-hit, but a blow only lands when its hands get to you
     * ({@link #canStrike}), not wherever twice its hitbox width says.
     */
    private final class HandsMeleeGoal extends MeleeAttackGoal {
        HandsMeleeGoal() {
            super(Facsimile.this, 1.0, false);
        }

        @Override
        public boolean canUse() {
            return !flier() && !hunt().chaseWanted() && super.canUse();
        }

        @Override
        public boolean canContinueToUse() {
            return !flier() && !hunt().chaseWanted() && super.canContinueToUse();
        }

        @Override
        protected void checkAndPerformAttack(LivingEntity enemy, double distToEnemySqr) {
            if (distToEnemySqr <= getAttackReachSqr(enemy) && isTimeToAttack() && canStrike(enemy)) {
                resetAttackCooldown();
                mob.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                mob.doHurtTarget(enemy);
            }
        }
    }

    /**
     * Flying like something that glides rather than hovers: it always carries on forward (it never stops
     * dead in the air), turns only a few degrees a tick so it sweeps round in arcs (slower still the
     * bigger it is), and climbs or dives along the way to where it's going.
     */
    private final class GlideControl extends net.minecraft.world.entity.ai.control.MoveControl {
        GlideControl() {
            super(Facsimile.this);
        }

        @Override
        public void tick() {
            setNoGravity(true);
            double fly = getAttributeValue(Attributes.FLYING_SPEED);
            if (operation == Operation.MOVE_TO) {
                operation = Operation.WAIT;
                double dx = wantedX - getX(), dy = wantedY - getY(), dz = wantedZ - getZ();
                double flat = Math.sqrt(dx * dx + dz * dz);
                double scale = body() == null ? 1 : body().scale();
                float turn = (float) (7 / Math.max(1, Math.sqrt(scale)));
                if (flat > 0.3) {
                    float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
                    setYRot(Mth.approachDegrees(getYRot(), yaw, turn));
                    yBodyRot = getYRot();
                }
                float speed = (float) (speedModifier * fly);
                setSpeed(speed);
                setYya((float) (speed * Mth.clamp(dy / Math.max(2.0, flat), -1, 1)));
            } else {
                // Nowhere to be: it glides on, slowly, level.
                setSpeed((float) (fly * 0.45));
                setYya(0);
            }
        }
    }

    /**
     * A flier keeps to the sky. Hunting, it circles high over its prey (about 9 blocks up, 6 or 7 out),
     * dropping lower only when there's a roof between them, and dives on it from there (its swoop,
     * see FacsimileCombat), climbing straight back up after. With nothing to hunt it roams high over
     * the land, 12 to 22 blocks above the ground.
     */
    private final class SkyGoal extends Goal {
        private int retarget, lineCheck, repath;
        /** Hunting: whether there's rock between it and where it wants to be (checked every few ticks). */
        private boolean blocked;
        private double orbit;
        @Nullable
        private Vec3 roam;

        SkyGoal() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            return flier() && !holding() && !stilled();
        }

        @Override
        public boolean canContinueToUse() {
            return canUse();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void start() {
            orbit = getRandom().nextDouble() * Math.PI * 2;
            roam = null;
            retarget = lineCheck = repath = 0;
            blocked = false;
        }

        @Override
        public void tick() {
            LivingEntity t = getTarget();
            double scale = body() == null ? 1 : body().scale();
            if (t != null && t.isAlive()) {
                roam = null;
                double up = 8 + scale, out = 6 + scale * 0.5;
                // A roof over its prey: it comes down under it to hunt.
                BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
                for (int dy = 1; dy <= up; dy++) {
                    p.set(t.getBlockX(), t.getBlockY() + dy, t.getBlockZ());
                    if (!level().getBlockState(p).getCollisionShape(level(), p).isEmpty()) {
                        up = Math.max(1.5, dy - 1 - getBbHeight());
                        out = 3;
                        break;
                    }
                }
                orbit += 0.035 * (getId() % 2 == 0 ? 1 : -1);
                Vec3 at = new Vec3(t.getX() + Math.cos(orbit) * out, t.getY() + up, t.getZ() + Math.sin(orbit) * out);
                at = new Vec3(at.x, clear(at), at.z);
                // Straight there through open air; with rock in the way (its prey gone underground, round a
                // corner), it finds a way through on its flying path instead of bumping along the terrain.
                if (--lineCheck <= 0) {
                    lineCheck = 5;
                    Vec3 from = position().add(0, getBbHeight() * 0.5, 0);
                    blocked = level().clip(new net.minecraft.world.level.ClipContext(from, at.add(0, getBbHeight() * 0.5, 0),
                            net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE,
                            Facsimile.this)).getType() != net.minecraft.world.phys.HitResult.Type.MISS;
                }
                if (blocked) {
                    if (--repath <= 0 || getNavigation().isDone()) {
                        repath = 10;
                        // Its orbit spot first; if that's out of reach (inside rock), the prey itself.
                        if (!getNavigation().moveTo(at.x, at.y, at.z, 1.0)) getNavigation().moveTo(t, 1.0);
                    }
                    return;
                }
                getNavigation().stop();
                getMoveControl().setWantedPosition(at.x, at.y, at.z, 1.0);
                return;
            }
            if (roam == null || --retarget <= 0 || position().distanceToSqr(roam) < 4) {
                retarget = 80 + getRandom().nextInt(80);
                double a = getRandom().nextDouble() * Math.PI * 2, r = 6 + getRandom().nextDouble() * 14;
                int x = Mth.floor(getX() + Math.cos(a) * r), z = Mth.floor(getZ() + Math.sin(a) * r);
                int ground = level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z);
                roam = new Vec3(x + 0.5, ground + 12 + getRandom().nextInt(11), z + 0.5);
            }
            getMoveControl().setWantedPosition(roam.x, Math.min(roam.y, level().getMaxBuildHeight() - 4), roam.z, 0.7);
        }

        /** The height to fly at over a spot: raised out of anything solid there. */
        private double clear(Vec3 at) {
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(at.x, at.y, at.z);
            for (int i = 0; i < 8 && !level().getBlockState(p).getCollisionShape(level(), p).isEmpty(); i++) p.move(0, 1, 0);
            return Math.max(at.y, p.getY());
        }
    }

    /** Stalker: follow at a distance (12 to 16 blocks), never quite closing, until it commits. */
    private final class StalkGoal extends Goal {
        StalkGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            Hold h = holdState();
            return has("stalker") && !flier() && h != null && !h.committed() && getTarget() != null && getTarget().isAlive();
        }

        /** When it last laid a path, and where its prey stood then (audit 2026-10-25, P3: it doesn't repath every tick). */
        private int pathedAt = -100;
        private Vec3 pathedFrom = Vec3.ZERO;
        /** What it was doing at its last path: 0 slinking, 1 closing in, 2 backing off, 3 holding. */
        private int pathedFor = -1;

        @Override
        public void tick() {
            LivingEntity t = getTarget();
            if (t == null) return;
            getLookControl().setLookAt(t, 30f, 30f);
            double d = distanceTo(t);
            int doing = slinking ? 0 : d > 16 ? 1 : d < 11 ? 2 : 3;
            // A new path every 10 ticks at most, unless what it's doing changed, its last path ran out, or its prey moved off.
            if (doing == pathedFor && tickCount - pathedAt < 10 && !getNavigation().isDone() && t.position().distanceToSqr(pathedFrom) < 4) return;
            pathedFor = doing;
            pathedAt = tickCount;
            pathedFrom = t.position();
            if (slinking) {
                // Held its pose too long under your eyes: it slips away sideways, out of sight, and comes back.
                Vec3 to = t.position().subtract(position()).normalize();
                Vec3 side = new Vec3(-to.z, 0, to.x).scale((getId() & 1) == 0 ? 5 : -5).add(to.scale(-3)).add(position());
                getNavigation().moveTo(side.x, side.y, side.z, 1.0);
            } else if (d > 16) getNavigation().moveTo(t, 0.9);
            else if (d < 11) {
                Vec3 away = position().subtract(t.position()).normalize().scale(4).add(position());
                getNavigation().moveTo(away.x, away.y, away.z, 0.8);
            } else getNavigation().stop();
        }
    }

    // --- looks, sounds ------------------------------------------------------------------------------

    @Override
    public int getMaxHeadYRot() {
        return has("owl") ? 180 : 75;
    }

    @Override
    public int getAmbientSoundInterval() {
        return 240;
    }

    /** Its sounds are layered cues (FacsimileSounds), so vanilla's single-sound hooks stay quiet. */
    @Override
    protected SoundEvent getAmbientSound() {
        return null;
    }

    @Override
    public void playAmbientSound() {
        if (!holding() && !stilled()) sounds().play(ambientCue(), getSoundVolume());
    }

    protected FacsimileSounds.Cue ambientCue() {
        return FacsimileSounds.Voice.of(this).ambient;
    }

    protected FacsimileSounds.Cue hurtCue() {
        return FacsimileSounds.Voice.of(this).hurt;
    }

    /** Its death cry, server side (outbreak thread G: the Bloomed have their own voices). */
    protected void playDeathVoice() {
        sounds().play(deathCue(), getSoundVolume());
    }

    protected FacsimileSounds.Cue deathCue() {
        return FacsimileSounds.Voice.of(this).death;
    }

    /** How far its voice carries (a mutant's carries much further). */
    float loudness() {
        return 1;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return null;
    }

    @Override
    protected void playHurtSound(DamageSource source) {
        sounds().play(hurtCue(), getSoundVolume());
    }

    @Override
    protected SoundEvent getDeathSound() {
        return null;
    }

    @Override
    public float getVoicePitch() {
        return 0.5f + getRandom().nextFloat() * 0.12f;
    }

    @Override
    protected float getSoundVolume() {
        return 0.7f;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        BodyGenome g = genome();
        if (g != null && g.gait().equals("glide")) return; // nothing touches the ground
        // rf557 (audit P11 D): rushing (unseen let go), its steps are loud enough to turn round to, with bone under them
        boolean rushing = flag(2);
        playSound(state.getSoundType(level(), pos, this).getStepSound(), rushing ? 0.42f : 0.12f, 0.8f + getRandom().nextFloat() * 0.3f);
        if (level().isClientSide()) return;
        if (rushing) sounds().play(FacsimileSounds.Cue.STEP_RUSH);
        else if (g != null && g.gait().equals("scuttle")) sounds().play(FacsimileSounds.Cue.STEP_SCUTTLE);
        else if (g != null && g.gait().equals("drag")) sounds().play(FacsimileSounds.Cue.STEP_DRAG);
    }

    /** Sunken: in the dark, deep in the ocean (Abyss step 3: no longer rivers or the shallows). */
    /** How far under the sea's surface a Sunken Facsimile spawns in the overworld, at least. */
    public static final int SUNKEN_DEPTH = 10;

    public static boolean checkSunkenSpawnRules(EntityType<Facsimile> type, ServerLevelAccessor level, MobSpawnType reason,
                                                BlockPos pos, RandomSource random) {
        if (level.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL) return false;
        if (reason == MobSpawnType.SPAWNER || reason == MobSpawnType.SPAWN_EGG) return true;
        if (!level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER) || !level.getFluidState(pos.above()).is(net.minecraft.tags.FluidTags.WATER)) return false;
        // (Abyss step 3, Q100A: only deep down in the ocean now, and rarer; the Abyss is where they come from.)
        return pos.getY() < level.getSeaLevel() - SUNKEN_DEPTH && Monster.isDarkEnoughToSpawn(level, pos, random);
    }

    /** Winged: high up, under the open sky (the peaks and the badlands), in the dark. */
    public static boolean checkWingedSpawnRules(EntityType<Facsimile> type, ServerLevelAccessor level, MobSpawnType reason,
                                                BlockPos pos, RandomSource random) {
        if (!Monster.checkMonsterSpawnRules(type, level, reason, pos, random)) return false;
        if (reason != MobSpawnType.NATURAL && reason != MobSpawnType.CHUNK_GENERATION) return true;
        return pos.getY() >= 80 && level.canSeeSky(pos);
    }

    /** Surface spawns are a third as common as deep ones; otherwise the usual monster rules. */
    public static boolean checkSpawnRules(EntityType<Facsimile> type, ServerLevelAccessor level, MobSpawnType reason,
                                          BlockPos pos, RandomSource random) {
        if (!Monster.checkMonsterSpawnRules(type, level, reason, pos, random)) return false;
        if (reason != MobSpawnType.NATURAL && reason != MobSpawnType.CHUNK_GENERATION) return true;
        return pos.getY() < 40 || random.nextInt(3) == 0;
    }


}
