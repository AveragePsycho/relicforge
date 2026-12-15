package com.jams.relicforge.entity;

import com.jams.relicforge.core.visual.SceneVerb;
import com.jams.relicforge.core.visual.SceneLook;
import com.jams.relicforge.cast.SceneFx;
import com.jams.relicforge.RelicContent;
import com.jams.relicforge.backrooms.AbyssEvents;
import com.jams.relicforge.backrooms.AirBladderBlock;
import com.jams.relicforge.backrooms.BackroomsLevels;
import com.jams.relicforge.backrooms.BossLairs;
import com.jams.relicforge.backrooms.LairBoss;
import com.jams.relicforge.core.backrooms.AbyssLevel;
import com.jams.relicforge.core.backrooms.Epochs;
import com.jams.relicforge.core.backrooms.Tile;
import com.jams.relicforge.core.backrooms.boss.BossSheet;
import com.jams.relicforge.core.backrooms.boss.BossSheet.LeviathanMoves;
import com.jams.relicforge.core.backrooms.boss.LeviathanBody;
import com.jams.relicforge.core.backrooms.boss.LeviathanChain;
import com.jams.relicforge.core.facsimile.BodyGenome;
import com.jams.relicforge.core.facsimile.BodyPool;
import com.jams.relicforge.core.random.SeededRandom;
import com.jams.relicforge.core.random.Seeds;
import com.jams.relicforge.core.relic.Rarity;
import com.jams.relicforge.core.relic.RelicGenome;
import com.jams.relicforge.effect.LentBlocks;
import com.jams.relicforge.item.BossKeepsakeItem;
import com.jams.relicforge.item.RelicItem;
import com.jams.relicforge.item.RelicNbt;
import com.jams.relicforge.item.RelicShardItem;
import com.jams.relicforge.registry.ModEffects;
import com.jams.relicforge.registry.ModEntities;
import com.jams.relicforge.registry.ModSounds;
import com.jams.relicforge.network.BossTellPacket;
import com.jams.relicforge.network.ModNetwork;
import net.minecraftforge.network.PacketDistributor;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.network.NetworkHooks;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Leviathan (Abyss step 5, backrooms/abyss/abyss-design.md section 5): the Premises keeps its water clean, and this
 * is what does it. A Sunken Facsimile that never stopped growing, an eel a hundred blocks of parts long
 * ({@link LeviathanBody}) with the building lodged in it and a lit EXIT sign for a lure.
 *
 * <p>It's built on the Department Heads' machinery (Q101 A): a lair ({@link BossLairs}: the Sump's region wakes it), its
 * level's relics with the Abyss's provenance, a name badge, the Ledger's Unmade page. But it isn't bound to its room. It
 * hunts in open water first ({@link #CIRCLE}: out past the fog, the lure seen and lost; then a lunge out of the fog, a
 * coil that tightens round you, a dive into the fog that comes back from the other end of the loop, a call that bursts
 * your air); at two thirds it breaks off and goes home to the Sump, sounding its call; there the impeller pulls you
 * down to it (the funnel's valves slow it), it bites out the lamps and tears the funnel open; at a third it starts
 * swallowing (Q102 A): caught in its jaws you're inside it, held, losing air and health, and every blow you land in
 * there counts double. Do enough and it spits you out stunned; don't, and it digests you. Allies hitting its head make
 * it spit you out too.
 *
 * <p>Its links trail its head along its path ({@link LeviathanChain}, on both sides: the client's is what's drawn and
 * aimed at), each with a hitbox ({@link LeviathanPart}). Its back links are armoured from above; its belly and head are
 * soft. In the loop it crosses the fold lines as a whole (Q103 A).
 */
public class Leviathan extends Monster implements LairBoss, IEntityAdditionalSpawnData {
    private static final EntityDataAccessor<String> BODY = SynchedEntityData.defineId(Leviathan.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Byte> ACT = SynchedEntityData.defineId(Leviathan.class, EntityDataSerializers.BYTE);
    /** The one it has swallowed (an entity id), or -1. Synced: the client puts them inside it and hides them (rf159's lesson). */
    private static final EntityDataAccessor<Integer> HELD = SynchedEntityData.defineId(Leviathan.class, EntityDataSerializers.INT);

    // --- what it's doing (synced as ACT; the client opens its mouth, flickers its lure by it) ---------------------
    public static final byte ROAM = 0, CIRCLE = 1, LUNGE_TELL = 2, LUNGE = 3, COIL = 4, DIVE = 5, CALL_TELL = 6, RETREAT = 7,
            SUMP = 8, SUCTION = 9, LIGHTS_OUT = 10, TEAR = 11, SWALLOWING = 12, STALL = 13;

    // --- numbers (design 5, "defaults to tune") ------------------------------------------------------------------
    /** How far from its Sump's middle it hunts (blocks, across). Past it it lets you go. */
    public static final double HUNT = 110;
    /** How far out it circles you (past the fog), and how far everyone must be for it to be out of sight. */
    public static final double CIRCLE_R = 42, OUT_OF_SIGHT = 50;
    /** Its speeds, blocks a tick. */
    static final double CRUISE = 0.32, CIRCLING = 0.45, LUNGING = 1.15, COILING = 0.8, DIVING = 0.85, HOMING = 0.7;
    /** Its turn, radians a tick, cruising and lunging. */
    static final double TURN = 0.07, TURN_LUNGE = 0.018, TURN_TELL = 0.14;
    /** Ticks between its moves, at least and at most (a quarter less each stage). */
    static final int GAP_MIN = 70, GAP_MAX = 130;
    static final int LUNGE_TELL_TICKS = 26, CALL_TELL_TICKS = 40, COIL_TICKS = 72, SUCTION_TICKS = 140, TEAR_TICKS = 30,
            LIGHTS_TICKS = 30;
    /**
     * rf515 (Jams: melee gets fair openings): a lunge whose head gets past you this close pulls up and thrashes where it
     * is for {@link #STALL_TICKS}, its body lying by you, barely moving and not ramming: the time to swing at it.
     */
    static final double STALL_NEAR = 12, STALL_SPEED = 0.06;
    static final int STALL_TICKS = 40;
    /** How much harder its swim wave swings while it thrashes (its tell). */
    static final double THRASH_SWAY = 1.7;
    static final int DIVE_COOLDOWN = 500, CALL_COOLDOWN = 700, COIL_COOLDOWN = 260;
    /** A lunge's tell starts this near you, well inside the Abyss's fog (36); it spends at most this long coming in. */
    static final double TELL_RANGE = 26;
    static final int CLOSE_IN_TICKS = 60;
    /** Back from the dive, the tell it gives you (it's already coming). */
    static final int RESURFACE_TELL = 14;
    /** A coil's radius as it starts and as it closes. */
    static final double COIL_FROM = 10, COIL_TO = 3.2;
    /** What its moves do (before difficulty): a lunge's bite and its body's ram, a closed coil's crush, a bite in the Sump. */
    static final float BITE = 12, RAM = 7, CRUSH = 16;
    /** The call bursts air bladders this far from each of you, and floods its own air pockets this near. */
    static final double BLADDER_REACH = 24, POCKET_REACH = 6;
    /** The impeller's pull (blocks a tick a tick), and how much each valve turned takes off it. */
    static final double SUCTION_PULL = 0.055, VALVE_EASE = 0.22;
    /** Swallowed: ticks before it digests you, damage and air each second inside, and the share of its health that frees you. */
    static final int DIGEST_TICKS = 220, HOLD_AIR = 40;
    static final float HOLD_DAMAGE = 2, DIGEST = 60;
    static final double SPIT_INSIDE = 0.06, SPIT_OUTSIDE = 0.05;
    /** Its swallow's hold, on the shared struggle (core.struggle). */
    static final String STRUGGLE = "leviathan";
    /** Its stages: at two thirds it goes home, at a third it swallows. */
    static final double HOME_AT = 2 / 3.0, SWALLOW_AT = 1 / 3.0;
    /** Reset after nobody's been in its hunting ground this long; let a target go after this long out of it. */
    static final int RESET_AFTER = 200, KITE_TICKS = 80;
    /** How long what it bites out of the Sump stays bitten out (ticks), and the air pockets it floods. */
    static final int LENT_TICKS = 12000, FLOOD_TICKS = 3600;
    static final double SHARE = 0.15;
    public static final int MATERIAL_DROP = 2;
    /** What the top share takes from a lair kill. */
    public static final Rarity TOP_RELIC = Rarity.FABLED;

    // --- its body, both sides ------------------------------------------------------------------------------------
    @Nullable
    private BodyGenome genome;
    private String parsedFrom = "";
    @Nullable
    private LeviathanChain chain;
    /** The client's chain as it was last tick (for drawing between ticks). */
    @Nullable
    private double[] chainO;
    /**
     * Its hitboxes: a slot for each link its longest body can have, then its head (the last). Made once, here: the
     * client files a multipart entity's parts as it starts tracking it, before its body has synced, so parts made
     * later were never the ones it aimed at (they sat where it first saw it, and nothing could be hit up close).
     * A shorter body leaves its last link slots parked (not pickable).
     */
    private final LeviathanPart[] parts = makeParts();
    /** The spawn packet's chain, until the client's body is ready for it. */
    @Nullable
    private double[] pendingChain;
    /** How far its head has swum, blocks (the client's swim wave runs on it). */
    private double swum, swumO;
    /** How far its jaw hangs open, 0 to 1 (the client's: wide on a lunge's tell and its suction, shut when it holds someone). */
    private float mouth, mouthO;
    /** How hard it's thrashing, 0 to 1 (eased; both sides, so its hitboxes swing as it's drawn). */
    private float thrash;
    /** The swim wave's own running phase, radians (quicker while it thrashes). */
    private double wave, waveO;

    // --- server ------------------------------------------------------------------------------------------------
    private long seed;
    private int number = 1;
    private int stage;
    private Vec3 heading = new Vec3(0, 0, 1);
    private byte act = ROAM;
    private int actTicks, gap = 60;
    private long nextDive, nextCall, nextCoil;
    @Nullable
    private Vec3 aim, coilCenter, home;
    private double coilAngle;
    private int diveSign = -1;
    /** Whether its lunge's tell has begun (it first comes in out of the fog). */
    private boolean telling;
    /** Its Sump: the middle of its grate (world), the funnel's box, its valves, those turned this stage. */
    @Nullable
    private int[] grate, funnel;
    private final List<BlockPos> valves = new ArrayList<>();
    private final Set<Long> turned = new HashSet<>();
    private boolean lightsOut, tornThisStage;
    /** Its lair's region and epoch, or null (called up some other way). */
    @Nullable
    private int[] lair;
    private final Map<UUID, Float> damage = new HashMap<>();
    private float inside, outside;
    private int heldTicks;
    private int emptyFor, kiteFor;
    private final ServerBossEvent bar = new ServerBossEvent(Component.empty(), BossEvent.BossBarColor.BLUE, BossEvent.BossBarOverlay.NOTCHED_6);
    /** When its bar was last brought up to date (game time); it's only kept while it swims (see {@link #LIVE}). */
    private long barAt;
    /** The server's Leviathans in loaded chunks, so their bars come down when they stop swimming (out of everyone's reach). */
    private static final Set<Leviathan> LIVE = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private final Map<Integer, Long> bitten = new HashMap<>();
    /** Every block it has lent (bitten out, torn away, flooded), as BlockPos longs, and when each goes back by itself. */
    private final Map<Long, Long> lentHere = new HashMap<>();

    public Leviathan(EntityType<? extends Leviathan> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        setPersistenceRequired();
        xpReward = 120;
        bar.setDarkenScreen(true);
        // Its parts' ids follow its own (as Facsimile's do): enough kept back for its longest body, so they never land
        // on the next entities made (polish: a hit on a clashing id struck the wrong thing, or kicked the player).
        setId(ENTITY_COUNTER.getAndAdd(MAX_PARTS + 1) + 1);
    }

    /** The most hitboxes a body can have: a box for each link and one for its head. */
    static final int MAX_PARTS = LeviathanBody.MAX_LINKS + 1;

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, BossSheet.ABYSS.health())
                .add(Attributes.ARMOR, 6)
                .add(Attributes.ATTACK_DAMAGE, BITE)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.FOLLOW_RANGE, 128);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(BODY, "");
        entityData.define(ACT, ROAM);
        entityData.define(HELD, -1);
    }

    @Override
    protected void registerGoals() {
        // It hunts by its own brain (aiStep).
    }

    // --- calling it up --------------------------------------------------------------------------------------------

    /**
     * Calls it up for a lair ({@code lair}: region and epoch, or null) out of sight of {@code target}: forty-odd blocks
     * off in the fog, already coming round. Rolled from {@code seed} (the lair's, so a lair always holds the same one).
     */
    @Nullable
    public static Leviathan summon(ServerLevel sl, BossSheet sheet, long seed, @Nullable int[] lair, @Nullable Player target) {
        Leviathan lv = ModEntities.LEVIATHAN.get().create(sl);
        if (lv == null) return null;
        BodyPool pool = RelicContent.bodies();
        if (!pool.complete()) return null;
        lv.seed = seed;
        lv.number = sheet.titleNumber(seed);
        lv.lair = lair;
        lv.setBody(LeviathanBody.roll(pool, seed));
        Vec3 near = target != null ? target.position() : Vec3.ZERO;
        lv.findSump(sl, lair, near);
        Vec3 at;
        Vec3 dir;
        if (target != null) {
            double a = sl.getRandom().nextDouble() * Math.PI * 2;
            at = target.position().add(Math.cos(a) * 44, 4, Math.sin(a) * 44);
            dir = new Vec3(-Math.sin(a), 0, Math.cos(a));   // already circling
        } else {
            at = lv.home != null ? lv.home : near;
            dir = new Vec3(1, 0, 0);
        }
        lv.moveTo(at.x, at.y, at.z, 0, 0);
        lv.heading = dir;
        lv.chain().lay(at.x, at.y, at.z, dir.x, dir.y, dir.z);
        lv.placeParts();
        lv.setCustomName(lv.title());
        lv.act(target != null ? CIRCLE : ROAM);
        sl.addFreshEntity(lv);
        if (target != null) lv.setTarget(target);
        return lv;
    }

    /** Its Sump: the lair's own, or the nearest one to {@code near}; its home is just over the grate. */
    private void findSump(ServerLevel sl, @Nullable int[] lair, Vec3 near) {
        if (!(BackroomsLevels.plan(sl) instanceof AbyssLevel plan)) return;
        Epochs epochs = BackroomsLevels.epochs(plan.id());
        AbyssLevel.Thing sump = null;
        if (lair != null) sump = plan.sump(lair[0], lair[1], lair[2]);
        if (sump == null) {
            int rx0 = plan.regionOf((int) Math.floor(near.x)), rz0 = plan.regionOf((int) Math.floor(near.z));
            double best = Double.MAX_VALUE;
            for (int rx = rx0 - 4; rx <= rx0 + 4; rx++)
                for (int rz = rz0 - 4; rz <= rz0 + 4; rz++) {
                    AbyssLevel.Thing s = plan.sump(rx, rz, epochs.epoch(rx, rz));
                    if (s == null) continue;
                    double d = Math.hypot(s.x() - near.x, s.z() - near.z);
                    if (d < best) {
                        best = d;
                        sump = s;
                    }
                }
        }
        if (sump == null) return;
        int[] g = AbyssLevel.grate(sump);
        int lift = between(g[1]) - g[1];
        grate = new int[] {g[0], g[1] + lift, g[2]};
        int[] b = AbyssLevel.funnelBox(sump);
        funnel = new int[] {b[0], b[1] + lift, b[2], b[3], b[4] + lift, b[5]};
        valves.clear();
        for (int[] v : AbyssLevel.valves(sump)) valves.add(new BlockPos(v[0], v[1] + lift, v[2]));
        home = new Vec3(grate[0] + 0.5, grate[1] + 6, grate[2] + 0.5);
    }

    /** The copy of loop height {@code y} between the fold lines. */
    static int between(int y) {
        int v = Math.floorMod(y, AbyssLevel.PERIOD);
        return v < AbyssLevel.LOW ? v + AbyssLevel.PERIOD : v;
    }

    // --- its body ---------------------------------------------------------------------------------------------

    void setBody(BodyGenome g) {
        entityData.set(BODY, g.toJson());
        genome = g;
        parsedFrom = entityData.get(BODY);
        chain = null;
    }

    @Nullable
    public BodyGenome genome() {
        String json = entityData.get(BODY);
        if (!json.equals(parsedFrom)) {
            parsedFrom = json;
            try {
                genome = json.isEmpty() ? null : BodyGenome.fromJson(json);
            } catch (RuntimeException e) {
                genome = null;
            }
            chain = null;
        }
        return genome;
    }

    public int links() {
        BodyGenome g = genome();
        return g == null ? LeviathanBody.MIN_LINKS : Math.max(2, Math.min(LeviathanBody.MAX_LINKS, g.segments()));   // (its ids: MAX_PARTS)
    }

    /** Its chain of link middles (made, laid behind it, when its body is first known). */
    public LeviathanChain chain() {
        genome();
        if (chain == null || chain.size() != links()) {
            chain = new LeviathanChain(LeviathanBody.gaps(links()));
            chain.lay(getX(), getY(), getZ(), heading.x, heading.y, heading.z);
            if (pendingChain != null && chain.load(pendingChain)) pendingChain = null;
            chainO = chain.save();
        }
        return chain;
    }

    /** The chain as it was last tick, for drawing between ticks (the client's). */
    public double[] chainBefore() {
        chain();
        return chainO;
    }

    public float swum(float partial) {
        return (float) (swumO + (swum - swumO) * partial);
    }

    public float mouth(float partial) {
        return mouthO + (mouth - mouthO) * partial;
    }

    private LeviathanPart[] makeParts() {
        LeviathanPart[] made = new LeviathanPart[MAX_PARTS];
        for (int i = 0; i < LeviathanBody.MAX_LINKS; i++) made[i] = new LeviathanPart(this, i);
        made[LeviathanBody.MAX_LINKS] = new LeviathanPart(this, LeviathanPart.HEAD);
        return made;
    }

    @Override
    public void setId(int id) {
        super.setId(id);
        if (parts == null) return;   // (the constructor's first id, before its parts are made)
        for (int i = 0; i < parts.length; i++) parts[i].setId(id + i + 1);
    }

    /** Its head's hitbox. */
    private LeviathanPart headPart() {
        return parts[parts.length - 1];
    }

    /** How far its swim wave swings its tail now, blocks (harder while it thrashes after a lunge). */
    public double sway() {
        return LeviathanBody.SWAY * (1 + (THRASH_SWAY - 1) * thrash);
    }

    /** The swim wave's phase, radians: how far it has swum and the time (its renderer's, so its hitboxes swing with it). */
    public double swimPhase(float partial) {
        return swum(partial) * 0.22 + waveO + (wave - waveO) * partial;
    }

    @Override
    public boolean isMultipartEntity() {
        return true;
    }

    @Override
    public PartEntity<?>[] getParts() {
        chain();
        return parts;
    }

    /** Where its head is (the middle of its skull, ahead of its first link). */
    public Vec3 headAt() {
        LeviathanChain c = chain();
        double[] f = c.facing(0);
        double k = LeviathanBody.blocksPerPx(0, links()) * 7 * LeviathanBody.HEAD_GROW;
        return new Vec3(c.x(0) + f[0] * k, c.y(0) + f[1] * k, c.z(0) + f[2] * k);
    }

    /** Lays its hitboxes over its links as they are now. */
    private void placeParts() {
        LeviathanChain c = chain();
        int n = links();
        double phase = swimPhase(0);
        for (int i = 0; i < n && i < parts.length - 1; i++) {
            // Where its link is drawn: swung aside by the swim wave as the renderer swings it.
            double[] f = c.facing(i), w = LeviathanBody.swayAt(f, i, n, phase, sway());
            double r = LeviathanBody.reach(i, n), x = c.x(i) + w[0], y = c.y(i) + w[1], z = c.z(i) + w[2];
            parts[i].place(new AABB(x - r, y - r, z - r, x + r, y + r, z + r));
        }
        Vec3 h = headAt();
        for (int i = n; i < parts.length - 1; i++) parts[i].park(h);
        double r = LeviathanBody.reach(0, n) * 1.25;
        headPart().place(new AABB(h.x - r, h.y - r, h.z - r, h.x + r, h.y + r, h.z + r));
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 192 * 192;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        LeviathanChain c = chain();
        double x0 = getX(), y0 = getY(), z0 = getZ(), x1 = x0, y1 = y0, z1 = z0;
        for (int i = 0; i < c.size(); i++) {
            x0 = Math.min(x0, c.x(i));
            y0 = Math.min(y0, c.y(i));
            z0 = Math.min(z0, c.z(i));
            x1 = Math.max(x1, c.x(i));
            y1 = Math.max(y1, c.y(i));
            z1 = Math.max(z1, c.z(i));
        }
        return new AABB(x0, y0, z0, x1, y1, z1).inflate(LeviathanBody.reach(0, links()) * 3 + 6);
    }

    // --- what kind of thing it is -----------------------------------------------------------------------------

    @Override
    public MobType getMobType() {
        return MobType.WATER;
    }

    @Override
    public boolean canBreatheUnderwater() {
        return true;
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void pushEntities() {
    }

    @Override
    public boolean isPickable() {
        return false;   // its parts are what you hit
    }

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
    public boolean canChangeDimensions() {
        return false;
    }

    @Override
    public boolean canBeLeashed(Player player) {
        return false;
    }

    @Override
    public void travel(Vec3 input) {
        // It swims by its own brain: aiStep moves it.
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }

    @Override
    public void writeSpawnData(FriendlyByteBuf buf) {
        double[] c = chain().save();
        buf.writeVarInt(c.length);
        for (double v : c) buf.writeFloat((float) v);
    }

    @Override
    public void readSpawnData(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        double[] c = new double[n];
        for (int i = 0; i < n; i++) c[i] = buf.readFloat();
        pendingChain = c;
        chain = null;
    }

    // --- the room machinery (LairBoss) ------------------------------------------------------------------------

    @Override
    public Component title() {
        return Component.translatable("entity.relicforge.leviathan.title", number);
    }

    public String titleText() {
        return String.format(java.util.Locale.ROOT, BossSheet.ABYSS.title(), number);
    }

    /** Its hunting ground: within {@link #HUNT} of its Sump's middle (any height: the loop has none), or of it with no Sump. */
    @Override
    public boolean inRoom(Entity e, double margin) {
        double cx = grate != null ? grate[0] + 0.5 : home != null ? home.x : getX();
        double cz = grate != null ? grate[2] + 0.5 : home != null ? home.z : getZ();
        return Math.hypot(e.getX() - cx, e.getZ() - cz) <= HUNT + margin;
    }

    /** Whether {@code e} is in its Sump's funnel (or just over its rim). */
    public boolean inFunnel(Entity e) {
        if (funnel == null) return false;
        return e.getX() >= funnel[0] - 2 && e.getX() <= funnel[3] + 3 && e.getZ() >= funnel[2] - 2 && e.getZ() <= funnel[5] + 3
                && e.getY() >= funnel[1] - 1 && e.getY() <= funnel[4] + 8;
    }

    public int stage() {
        return stage;
    }

    public byte act() {
        return level().isClientSide ? entityData.get(ACT) : act;
    }

    @Nullable
    public int[] lair() {
        return lair;
    }

    @Nullable
    public Entity held() {
        int id = entityData.get(HELD);
        return id < 0 ? null : level().getEntity(id);
    }

    /** Whether {@code e} is inside a Leviathan (it's drawn there, so it isn't drawn). */
    public static boolean swallowed(Entity e) {
        return e.getVehicle() instanceof Leviathan lv && lv.entityData.get(HELD) == e.getId();
    }

    private void act(byte a) {
        if (act == LUNGE_TELL && a != LUNGE_TELL || act == COIL && a != COIL) clearTell(SLOT_MOVE);
        act = a;
        actTicks = 0;
        telling = false;
        entityData.set(ACT, a);
    }

    // --- the tick ---------------------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        float want = act() == STALL ? 1 : 0;
        thrash += (want - thrash) * 0.15f;
        waveO = wave;
        wave += 0.04 + 0.2 * thrash;
        if (level().isClientSide) clientTick();
    }

    private void clientTick() {
        if (genome() == null) return;
        LeviathanChain c = chain();
        chainO = c.save();
        swumO = swum;
        // A jump (round the loop, or back out of the fog somewhere else): all of it goes, as on the server.
        double dx = getX() - c.x(0), dy = getY() - c.y(0), dz = getZ() - c.z(0);
        if (dx * dx + dy * dy + dz * dz > 36) {
            c.shift(dx, dy, dz);
            for (int i = 0; i < chainO.length; i += 3) {
                chainO[i] += dx;
                chainO[i + 1] += dy;
                chainO[i + 2] += dz;
            }
        } else {
            swum += Math.sqrt(dx * dx + dy * dy + dz * dz);
        }
        c.follow(getX(), getY(), getZ());
        placeParts();
        mouthO = mouth;
        byte a = entityData.get(ACT);
        float want = a == LUNGE_TELL || a == SUCTION ? 1f : a == LUNGE ? 0.8f : a == CALL_TELL ? 0.6f : a == SWALLOWING ? 0f
                : 0.12f + 0.08f * (float) Math.sin(tickCount * 0.05);
        mouth += (want - mouth) * (want > mouth ? 0.25f : 0.12f);
        // The lure's glow and the bubbles off it.
        if (tickCount % 6 == 0 && level() instanceof ServerLevel lure) {
            // bubbles rising off the lure (was a client-side vanilla BUBBLE every 3 ticks)
            SceneFx.play(lure, SceneVerb.RISE, SceneLook.BRINE, headAt(), 1.5f, 2);
        }
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (!(level() instanceof ServerLevel sl)) return;
        if (genome() == null) {
            BodyPool pool = RelicContent.bodies();
            if (pool.complete()) setBody(LeviathanBody.roll(pool, seed == 0 ? (seed = random.nextLong()) : seed));
            return;
        }
        setDeltaMovement(Vec3.ZERO);
        if (tickCount % 10 == 0) bar(sl);
        if (tickCount % 20 == 0 && lair != null && !BossLairs.seen(sl, lair, this)) {
            // A spare (its lair has another Leviathan, or closed when its twin died): it sinks back into the fog.
            giveBack(sl);
            discard();
            return;
        }
        if (tickCount % 20 == 0 && watchEmpty(sl)) return;
        if (tickCount % 20 == 0) acquire(sl);
        LivingEntity target = getTarget();
        if (target != null && (!target.isAlive() || target instanceof Player p && (p.isCreative() || p.isSpectator()))) setTarget(target = null);
        if (target != null && !inRoom(target, 6)) {
            if (++kiteFor >= KITE_TICKS) {
                setTarget(target = null);
                kiteFor = 0;
            }
        } else {
            kiteFor = 0;
        }
        stages(sl);
        actTicks++;
        tickAct(sl, target);
        // Round the loop as a whole.
        if (AbyssEvents.abyss(level())) {
            int w = AbyssLevel.wrap(getY());
            if (w != 0) {
                setPos(getX(), getY() + w, getZ());
                chain().shift(0, w, 0);
            }
        }
        LeviathanChain c = chain();
        c.follow(getX(), getY(), getZ());
        placeParts();
        contact(sl);
        tickHeld(sl);
    }

    /** Someone to hunt: whoever it's fighting, else the nearest of you in its hunting ground. */
    private void acquire(ServerLevel sl) {
        LivingEntity t = getTarget();
        if (t != null && t.isAlive() && inRoom(t, 6)) return;
        Player best = null;
        double bestD = Double.MAX_VALUE;
        for (ServerPlayer p : sl.players()) {
            if (!p.isAlive() || p.isCreative() || p.isSpectator() || !inRoom(p, 0)) continue;
            double d = p.distanceToSqr(this);
            if (d < bestD) {
                bestD = d;
                best = p;
            }
        }
        if (best != null && sl.getDifficulty() != Difficulty.PEACEFUL) setTarget(best);
    }

    /** Health past a line: home at two thirds, swallowing at a third. */
    private void stages(ServerLevel sl) {
        float share = getHealth() / Math.max(1f, getMaxHealth());
        if (stage == 0 && share <= HOME_AT) {
            stage = 1;
            turned.clear();
            lightsOut = false;
            tornThisStage = false;
            release(sl, false);
            act(RETREAT);
            roar(sl);
            tell(sl, "message.relicforge.leviathan.home");
        } else if (stage == 1 && share <= SWALLOW_AT) {
            stage = 2;
            turned.clear();
            tornThisStage = false;
            roar(sl);
            tell(sl, "message.relicforge.leviathan.swallow");
            if (act != RETREAT) act(TEAR);
        }
    }

    // --- the moves ---------------------------------------------------------------------------------------------

    private void tickAct(ServerLevel sl, @Nullable LivingEntity target) {
        switch (act) {
            case ROAM -> {
                if (target != null) {
                    act(stage == 0 ? CIRCLE : SUMP);
                    return;
                }
                if (stage > 0 && home != null) {
                    swimSump(sl, false);
                    return;
                }
                Vec3 c = home != null ? home : position();
                double a = tickCount * 0.006 + seed % 7;
                swimToward(c.add(Math.cos(a) * 30, 6 * Math.sin(tickCount * 0.01), Math.sin(a) * 30), TURN, CRUISE);
            }
            case CIRCLE -> {
                if (target == null) {
                    act(ROAM);
                    return;
                }
                if (stage > 0) {
                    act(SUMP);
                    return;
                }
                Vec3 t = target.position();
                double a = Math.atan2(getZ() - t.z, getX() - t.x) + 0.45;
                swimToward(t.add(Math.cos(a) * CIRCLE_R, 5 * Math.sin(tickCount * 0.025), Math.sin(a) * CIRCLE_R), TURN, CIRCLING);
                if (--gap <= 0) pick(sl, target);
            }
            case LUNGE_TELL -> {
                if (target == null) {
                    act(stage > 0 ? SUMP : ROAM);
                    return;
                }
                // Out of the fog first (it circles past it), so the tell is seen: its lure flares and a line runs to you.
                if (!telling) {
                    if (loopDelta(position(), target.position()).length() > TELL_RANGE && actTicks < CLOSE_IN_TICKS) {
                        swimToward(target.getEyePosition(), TURN * 1.5, CIRCLING * 1.3);
                        return;
                    }
                    tellLunge(target, LUNGE_TELL_TICKS);
                    actTicks = 0;
                }
                swimToward(target.getEyePosition(), TURN_TELL, 0.15);
                if (actTicks >= LUNGE_TELL_TICKS) {
                    aim = target.getEyePosition().add(target.getDeltaMovement().scale(8));
                    act(LUNGE);
                    cue("abyss.rush", 1.5f);
                }
            }
            case LUNGE -> {
                Vec3 to = target != null ? target.getEyePosition() : aim;
                if (to == null) to = position().add(heading.scale(10));
                Vec3 run = heading;
                swimToward(to, TURN_LUNGE, LUNGING);
                double far = aim == null ? 0 : loopDelta(position(), aim).length();
                if (target != null && actTicks > 5) {
                    Vec3 toTarget = loopDelta(headAt(), target.position());
                    if (toTarget.dot(heading) < 0 && toTarget.length() < STALL_NEAR) {
                        act(STALL);
                        cue("abyss.coil_miss", 1.2f);
                        return;
                    }
                }
                if (actTicks > 90 || run.dot(heading) < 0.2 || far > 70 && actTicks > 20 || blockedAhead(4)) {
                    nextGap();
                    act(stage > 0 ? SUMP : CIRCLE);
                }
            }
            case STALL -> {
                double a = actTicks * 0.45;
                Vec3 side = new Vec3(-heading.z, 0, heading.x);
                swimToward(position().add(heading.scale(4)).add(side.scale(Math.sin(a) * 3)), TURN * 0.6, STALL_SPEED);
                if (actTicks >= STALL_TICKS) {
                    nextGap();
                    act(stage > 0 ? SUMP : CIRCLE);
                }
            }
            case COIL -> tickCoil(sl, target);
            case DIVE -> tickDive(sl, target);
            case CALL_TELL -> {
                swimToward(position().add(heading.scale(10)).add(0, 1, 0), TURN, 0.12);
                if (actTicks == 1) {
                    cue("abyss.call_tell", 2f);
                    shape(BossTellPacket.AURA, -1, SLOT_MOVE, position(), position(), CALL_COLOUR, CALL_TELL_TICKS, 9, 0);
                }
                if (actTicks >= CALL_TELL_TICKS) {
                    call(sl);
                    nextGap();
                    act(stage > 0 ? SUMP : CIRCLE);
                }
            }
            case RETREAT -> {
                if (home == null) {
                    act(target != null ? CIRCLE : ROAM);
                    return;
                }
                swimToward(home, TURN * 1.5, HOMING);
                if (actTicks % 100 == 1) call(sl);
                if (loopDelta(position(), home).length() < 8) {
                    act(stage >= 2 ? TEAR : SUMP);
                    gap = 40;
                }
            }
            case SUMP -> {
                swimSump(sl, true);
                if (target != null && --gap <= 0) pick(sl, target);
            }
            case SUCTION -> tickSuction(sl, target);
            case LIGHTS_OUT -> {
                swimSump(sl, true);
                if (actTicks == 1) {
                    cue("abyss.lights_tell", 1.5f);
                    shape(BossTellPacket.AURA, -1, SLOT_MOVE, position(), position(), LURE, LIGHTS_TICKS, 7, 0);
                }
                if (actTicks == LIGHTS_TICKS) {
                    lightsOut(sl);
                    nextGap();
                    act(SUMP);
                }
            }
            case TEAR -> {
                swimSump(sl, true);
                if (actTicks == 1) {
                    cue("abyss.tear_tell", 1.5f);
                    shape(BossTellPacket.AURA, -1, SLOT_MOVE, position(), position(), DANGER, TEAR_TICKS, 7, 0);
                }
                if (actTicks == TEAR_TICKS) {
                    tear(sl);
                    nextGap();
                    act(SUMP);
                }
            }
            case SWALLOWING -> {
                swimSump(sl, home != null && stage > 0);
                if (held() == null) act(stage > 0 ? SUMP : CIRCLE);
            }
            default -> act(ROAM);
        }
    }

    /** Picks its next move against {@code target}, from what its stage has. */
    private void pick(ServerLevel sl, LivingEntity target) {
        long now = sl.getGameTime();
        List<String> moves = new ArrayList<>();
        double d = loopDelta(position(), target.position()).length();
        if (stage == 0) {
            moves.add(LeviathanMoves.LUNGE);
            if (now >= nextCoil && d < 70) moves.add(LeviathanMoves.COIL);
            if (now >= nextDive) moves.add(LeviathanMoves.DIVE);
            if (now >= nextCall) moves.add(LeviathanMoves.CALL);
        } else {
            moves.add(LeviathanMoves.LUNGE);
            if (inFunnel(target) || loopDelta(target.position(), home == null ? position() : home).length() < 30) moves.add(LeviathanMoves.SUCTION);
            if (!lightsOut) moves.add(LeviathanMoves.LIGHTS_OUT);
            if (!tornThisStage) moves.add(LeviathanMoves.TEAR);
            if (now >= nextCall) moves.add(LeviathanMoves.CALL);
        }
        start(sl, moves.get(random.nextInt(moves.size())), target);
    }

    /** Starts {@code move} now (its tell first); false if it can't. For /relicforge backrooms leviathan move too. */
    public boolean start(ServerLevel sl, String move, @Nullable LivingEntity target) {
        if (target != null) setTarget(target);
        long now = sl.getGameTime();
        switch (move) {
            case LeviathanMoves.LUNGE, LeviathanMoves.SWALLOW -> act(LUNGE_TELL);
            case LeviathanMoves.COIL -> {
                nextCoil = now + COIL_COOLDOWN;
                coilCenter = null;
                act(COIL);
            }
            case LeviathanMoves.DIVE -> {
                nextDive = now + DIVE_COOLDOWN;
                diveSign = random.nextBoolean() ? -1 : 1;
                act(DIVE);
            }
            case LeviathanMoves.CALL -> {
                nextCall = now + CALL_COOLDOWN;
                act(CALL_TELL);
            }
            case LeviathanMoves.SUCTION -> act(SUCTION);
            case LeviathanMoves.LIGHTS_OUT -> act(LIGHTS_OUT);
            case LeviathanMoves.TEAR -> act(TEAR);
            default -> {
                return false;
            }
        }
        com.jams.relicforge.rite.MimicryService.witnessLeviathan(this, move); // rf443: a Mimicry relic can copy it
        return true;
    }

    // --- its tells and cues (polish: to the Department Heads' bar, entity.boss.Tells) --------------------------------

    /** Its shapes' slots (BossTellPacket): the move being told. */
    static final int SLOT_MOVE = 1;
    /** Its lure's cyan, the call's deep blue, and a warning's red. */
    static final int LURE = 0x5FE8D8, CALL_COLOUR = 0x3A6CFF, DANGER = 0xE04A2A;

    /** A lunge is coming: its lure flares, and a line from its head runs to {@code target} till it goes. */
    private void tellLunge(LivingEntity target, int ticks) {
        telling = true;
        cue("abyss.lunge", 2f);
        shape(BossTellPacket.BEAM, target.getId(), SLOT_MOVE, position(), target.getEyePosition(), LURE, ticks + 6, 1.4, 0);
    }

    /** One of its shapes, to everyone tracking it. */
    private void shape(int kind, int target, int slot, Vec3 a, Vec3 b, int colour, int ticks, double size, double arg) {
        if (level().isClientSide) return;
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> this),
                new BossTellPacket(kind, getId(), target, slot, a, b, colour, ticks, (float) size, (float) arg));
    }

    private void clearTell(int slot) {
        if (level().isClientSide || !isAddedToWorld()) return;
        shape(BossTellPacket.RING, -1, slot, position(), position(), 0, 0, 0, 0);
    }

    /** A cue (core.backrooms.boss.BossCues "abyss.*") at its head, its layers {@code loud} times as loud. */
    private void cue(String id, float loud) {
        if (level() instanceof ServerLevel sl && !isSilent()) cue(sl, chain == null ? position() : headAt(), id, loud);
    }

    private void cue(ServerLevel sl, Vec3 at, String id, float loud) {
        com.jams.relicforge.entity.boss.Tells.cue(sl, at, id, loud, 1f);
    }

    private void nextGap() {
        int g = GAP_MIN + random.nextInt(GAP_MAX - GAP_MIN + 1);
        gap = (int) (g * (1 - 0.25 * stage));
    }

    /**
     * The coil: straight at you, then round you in a ring of its own body, tighter and tighter. Swim out through the gap
     * before it closes: once it has, whoever's still inside is crushed.
     */
    private void tickCoil(ServerLevel sl, @Nullable LivingEntity target) {
        if (target == null) {
            act(stage > 0 ? SUMP : ROAM);
            return;
        }
        if (coilCenter == null) {
            swimToward(target.position(), TURN * 2, COILING * 1.2);
            if (loopDelta(position(), target.position()).length() < COIL_FROM + 2 || actTicks > 120) {
                coilCenter = target.position();
                Vec3 off = loopDelta(coilCenter, position());
                coilAngle = Math.atan2(off.z, off.x);
                actTicks = 0;
                cue("abyss.coil", 1.5f);
                shape(BossTellPacket.CLOSE, target.getId(), SLOT_MOVE, coilCenter, coilCenter, DANGER, COIL_TICKS, COIL_FROM, COIL_TO + 2.4);
            }
            return;
        }
        // The ring drifts after you a little, so it can't be swum out of by just going.
        coilCenter = coilCenter.add(loopDelta(coilCenter, target.position()).scale(0.04));
        double t = Math.min(1, actTicks / (double) COIL_TICKS);
        double r = COIL_FROM + (COIL_TO - COIL_FROM) * t;
        coilAngle += COILING / r;
        Vec3 p = coilCenter.add(Math.cos(coilAngle) * r, Math.sin(actTicks * 0.2) * 0.4, Math.sin(coilAngle) * r);
        Vec3 step = p.subtract(position());
        if (step.lengthSqr() > 1e-6) heading = step.normalize();
        setPos(p.x, p.y, p.z);
        if (actTicks >= COIL_TICKS) {
            Vec3 off = loopDelta(coilCenter, target.position());
            if (Math.hypot(off.x, off.z) < r + 2.4 && Math.abs(off.y) < 4) {
                target.hurt(damageSources().mobAttack(this), CRUSH * scale());
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 2), this);
                cue(sl, target.position(), "abyss.crush", 1.5f);
                shape(BossTellPacket.IMPACT, -1, 0, target.position(), target.position(), DANGER, 1, 4, 0.7);
            } else {
                cue(sl, coilCenter, "abyss.coil_miss", 1.2f);
            }
            nextGap();
            act(stage > 0 ? SUMP : CIRCLE);
        }
    }

    /**
     * The dive through the seam (Q103 A): off into the fog, down (or up), gone; once nobody can see any of it, it's moved
     * as a whole to just past the far end of the loop from you, and comes at you from there.
     */
    private void tickDive(ServerLevel sl, @Nullable LivingEntity target) {
        if (target == null) {
            act(ROAM);
            return;
        }
        swimToward(position().add(heading.x * 2, diveSign * 10, heading.z * 2), TURN * 2, DIVING);
        if (actTicks == 1) cue("abyss.dive", 1.5f);
        if (actTicks < 40 || seen(sl)) {
            if (actTicks > 260) act(CIRCLE);
            return;
        }
        // Out of sight: to the other side of you, head first, its body trailing back the way it went.
        Vec3 t = target.position();
        for (int tries = 0; tries < 8; tries++) {
            double a = random.nextDouble() * Math.PI * 2, h = 4 + random.nextDouble() * 6;
            Vec3 at = t.add(Math.cos(a) * h, -diveSign * 40, Math.sin(a) * h);
            if (!open(sl, at)) continue;
            Vec3 d = at.subtract(position());
            setPos(at.x, at.y, at.z);
            chain().shift(d.x, d.y, d.z);
            aim = target.getEyePosition();
            act(LUNGE_TELL);
            cue("abyss.resurface", 2f);
            tellLunge(target, RESURFACE_TELL);
            actTicks = LUNGE_TELL_TICKS - RESURFACE_TELL;   // (it's already coming)
            return;
        }
        act(CIRCLE);
    }

    /** The impeller spins up: everything in the funnel is pulled down to the grate, where it waits with its mouth open. */
    private void tickSuction(ServerLevel sl, @Nullable LivingEntity target) {
        if (grate == null) {
            act(SUMP);
            return;
        }
        Vec3 mouth = new Vec3(grate[0] + 0.5, grate[1] + 4, grate[2] + 0.5);
        swimToward(mouth, TURN * 2, 0.5);
        if (loopDelta(position(), mouth).length() < 3) heading = heading.add(0, 0.2, 0).normalize();
        if (actTicks == 1) {
            cue(sl, Vec3.atCenterOf(new BlockPos(grate[0], grate[1] + 2, grate[2])), "abyss.suction", 2f);
            double reach = funnel == null ? 14 : Math.max(funnel[3] - funnel[0], funnel[5] - funnel[2]) / 2.0;
            Vec3 g = new Vec3(grate[0] + 0.5, grate[1] + 1.1, grate[2] + 0.5);
            shape(BossTellPacket.CLOSE, -1, SLOT_MOVE, g, g, DANGER, SUCTION_TICKS, reach, 1.5);
        }
        if (actTicks % 30 == 0) cue(sl, Vec3.atCenterOf(new BlockPos(grate[0], grate[1] + 2, grate[2])), "abyss.impeller", 1.5f);
        double pull = SUCTION_PULL * Math.max(0.1, 1 - VALVE_EASE * turned.size());
        AABB box = funnel == null ? getBoundingBox().inflate(20) : new AABB(funnel[0] - 2, funnel[1], funnel[2] - 2, funnel[3] + 3, funnel[4] + 10, funnel[5] + 3);
        for (Entity e : sl.getEntitiesOfClass(Entity.class, box, e -> e != this && !(e instanceof LeviathanPart) && !e.isPassenger()
                && !(e instanceof Player p && (p.isCreative() || p.isSpectator())))) {
            Vec3 to = new Vec3(grate[0] + 0.5, grate[1] + 1.5, grate[2] + 0.5).subtract(e.position());
            double d = to.length();
            if (d < 0.5) continue;
            Vec3 swirl = new Vec3(-to.z, 0, to.x).normalize().scale(0.3);
            e.setDeltaMovement(e.getDeltaMovement().add(to.scale(1 / d).add(swirl).normalize().scale(pull)));
            e.hurtMarked = true;
        }
        // the water drawn down round the grate (was 3 BUBBLE_COLUMN_UP every 2 ticks)
        if (actTicks % 6 == 0) SceneFx.play(sl, SceneVerb.SWIRL, SceneLook.BRINE, new Vec3(grate[0] + 0.5, grate[1] + 4, grate[2] + 0.5), 8f, 10);
        if (actTicks >= SUCTION_TICKS) {
            nextGap();
            act(SUMP);
        }
    }

    /** In its Sump: round and round the funnel, low down, its body trailing up and out of it. */
    private void swimSump(ServerLevel sl, boolean fighting) {
        if (grate == null) {
            swimToward(position().add(heading.scale(10)), TURN, CRUISE);
            return;
        }
        double h = 8 + 6 * Math.sin(tickCount * 0.01);
        double r = AbyssLevel.funnelRadius(h) * 0.6;
        double a = Math.atan2(getZ() - (grate[2] + 0.5), getX() - (grate[0] + 0.5)) + 0.35;
        Vec3 p = new Vec3(grate[0] + 0.5 + Math.cos(a) * r, grate[1] + h, grate[2] + 0.5 + Math.sin(a) * r);
        swimToward(p, TURN * 2.2, fighting ? CIRCLING : CRUISE);
    }

    // --- moving ------------------------------------------------------------------------------------------------

    /** Turns towards {@code to} (the short way round the loop) by at most {@code turn} and swims on at {@code speed}. */
    private void swimToward(Vec3 to, double turn, double speed) {
        Vec3 want = loopDelta(position(), to);
        if (want.lengthSqr() < 1e-4) want = heading;
        want = want.normalize();
        // Something solid ahead (a pump hall, the Riser, a screen): round it, over it or under it.
        if (act != LUNGE && blockedAhead(9)) {
            Vec3 best = null;
            for (Vec3 alt : alternatives(heading)) {
                if (!blocked(alt, 9)) {
                    best = alt;
                    break;
                }
            }
            if (best != null) {
                want = best;
                turn *= 2.5;
            }
        }
        heading = turn(heading, want, turn);
        Vec3 next = position().add(heading.scale(speed));
        setPos(next.x, next.y, next.z);
        setYRot((float) Math.toDegrees(Math.atan2(-heading.x, heading.z)));
        setYHeadRot(getYRot());
        yBodyRot = getYRot();
        setXRot((float) -Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, heading.y)))));
    }

    /** {@code from} turned towards {@code to} (both unit vectors) by at most {@code max} radians. */
    static Vec3 turn(Vec3 from, Vec3 to, double max) {
        double dot = Math.max(-1, Math.min(1, from.dot(to)));
        double angle = Math.acos(dot);
        if (angle <= max) return to;
        Vec3 perp = to.subtract(from.scale(dot));
        if (perp.lengthSqr() < 1e-8) perp = from.cross(new Vec3(0, 1, 0)).lengthSqr() > 1e-6 ? from.cross(new Vec3(0, 1, 0)) : new Vec3(1, 0, 0);
        perp = perp.normalize();
        return from.scale(Math.cos(max)).add(perp.scale(Math.sin(max))).normalize();
    }

    private static List<Vec3> alternatives(Vec3 h) {
        Vec3 side = h.cross(new Vec3(0, 1, 0));
        side = side.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : side.normalize();
        Vec3 up = side.cross(h).normalize();
        List<Vec3> out = new ArrayList<>();
        for (double k : new double[] {0.6, 1.2, 2.5}) {
            out.add(h.add(up.scale(k)).normalize());
            out.add(h.add(side.scale(k)).normalize());
            out.add(h.subtract(side.scale(k)).normalize());
            out.add(h.subtract(up.scale(k)).normalize());
        }
        return out;
    }

    private boolean blockedAhead(int reach) {
        return blocked(heading, reach);
    }

    /** Whether anything solid (a full block: chains and cables it swims through) is along {@code dir} within {@code reach}. */
    private boolean blocked(Vec3 dir, int reach) {
        Vec3 h = headAt();
        double r = LeviathanBody.reach(0, links()) * 0.7;
        for (int k = 2; k <= reach; k += 2) {
            Vec3 p = h.add(dir.scale(k));
            for (Vec3 o : new Vec3[] {Vec3.ZERO, new Vec3(r, 0, 0), new Vec3(-r, 0, 0), new Vec3(0, r, 0), new Vec3(0, -r, 0)}) {
                BlockPos b = BlockPos.containing(p.add(o));
                if (!level().isLoaded(b)) return false;
                BlockState s = level().getBlockState(b);
                if (s.isCollisionShapeFullBlock(level(), b)) return true;
            }
        }
        return false;
    }

    private boolean open(ServerLevel sl, Vec3 at) {
        BlockPos b = BlockPos.containing(at);
        if (!sl.isLoaded(b)) return false;
        for (int dx = -2; dx <= 2; dx += 2)
            for (int dy = -2; dy <= 2; dy += 2)
                for (int dz = -2; dz <= 2; dz += 2) {
                    BlockPos p = b.offset(dx, dy, dz);
                    if (!sl.getFluidState(p).is(FluidTags.WATER) || sl.getBlockState(p).isCollisionShapeFullBlock(sl, p)) return false;
                }
        return true;
    }

    /** {@code to - from}, the short way round the loop in the Abyss. */
    Vec3 loopDelta(Vec3 from, Vec3 to) {
        double dy = AbyssEvents.abyss(level()) ? AbyssLevel.dy(from.y, to.y) : to.y - from.y;
        return new Vec3(to.x - from.x, dy, to.z - from.z);
    }

    /** Whether any player in its hunting ground can see any of it (within the fog's reach of a link). */
    private boolean seen(ServerLevel sl) {
        LeviathanChain c = chain();
        for (ServerPlayer p : sl.players()) {
            if (p.isSpectator() || !inRoom(p, 40)) continue;
            for (int i = 0; i < c.size(); i += 2) {
                if (loopDelta(p.position(), new Vec3(c.x(i), c.y(i), c.z(i))).length() < OUT_OF_SIGHT) return true;
            }
        }
        return false;
    }

    // --- hitting things ------------------------------------------------------------------------------------------

    private float scale() {
        return switch (level().getDifficulty()) {
            case EASY -> 0.6f;
            case HARD -> 1.25f;
            default -> 1f;
        } * (float) BossSheet.ABYSS.attackScale() / 1.4f;
    }

    /** Its head bites what it meets lunging (or swallows it, in its last stage); its body rams what it swims through. */
    private void contact(ServerLevel sl) {
        boolean biting = act == LUNGE || act == SUCTION || act == SWALLOWING && false;
        boolean ramming = act == LUNGE || act == COIL || act == DIVE;
        if (!biting && !ramming) return;
        long now = sl.getGameTime();
        LeviathanPart head = headPart();
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, getBoundingBoxForCulling(),
                e -> e != this && e.isAlive() && !(e instanceof Leviathan) && !swallowed(e) && !(e instanceof Player p && (p.isCreative() || p.isSpectator())))) {
            if (bitten.getOrDefault(e.getId(), 0L) > now) continue;
            if (biting && head.getBoundingBox().inflate(0.6).intersects(e.getBoundingBox())) {
                bitten.put(e.getId(), now + 20);
                if (stage >= 2 && e instanceof Player && held() == null) {
                    swallow(sl, e);
                } else {
                    e.hurt(damageSources().mobAttack(this), BITE * scale());
                    cue("abyss.bite", 1.2f);
                    shape(BossTellPacket.IMPACT, -1, 0, e.position(), e.position(), DANGER, 1, 2.5, 0.5);
                }
                continue;
            }
            if (!ramming) continue;
            for (int i = 0; i < parts.length - 1; i++) {
                if (!parts[i].live() || !parts[i].getBoundingBox().intersects(e.getBoundingBox())) continue;
                bitten.put(e.getId(), now + 15);
                e.hurt(damageSources().mobAttack(this), RAM * scale());
                Vec3 push = e.position().subtract(parts[i].getBoundingBox().getCenter());
                if (push.lengthSqr() > 1e-4) e.setDeltaMovement(e.getDeltaMovement().add(push.normalize().scale(0.8)));
                e.hurtMarked = true;
                break;
            }
        }
        if (now % 200 == 0) bitten.values().removeIf(t -> t < now);
    }

    // --- the swallow (Q102 A) -----------------------------------------------------------------------------------

    private void swallow(ServerLevel sl, LivingEntity e) {
        if (!e.startRiding(this, true)) {
            e.hurt(damageSources().mobAttack(this), BITE * scale());
            return;
        }
        entityData.set(HELD, e.getId());
        heldTicks = 0;
        inside = 0;
        outside = 0;
        act(SWALLOWING);
        cue("abyss.swallow", 1.5f);
        // mash the struggle key to be let out (core.struggle); blows from inside fill the same ring
        if (e instanceof ServerPlayer p)
            com.jams.relicforge.struggle.Struggles.start(p, STRUGGLE, com.jams.relicforge.core.struggle.StruggleRules.LEVIATHAN, () -> {
                if (entityData.get(HELD) == p.getId() && level() instanceof ServerLevel s) release(s, false);
            });
    }

    private void tickHeld(ServerLevel sl) {
        int id = entityData.get(HELD);
        // Only the one it holds rides it: anyone else still on it (the hold lost track of them) is let off.
        for (Entity p : List.copyOf(getPassengers())) if (p.getId() != id) p.stopRiding();
        if (id < 0) return;
        Entity e = sl.getEntity(id);
        if (!(e instanceof LivingEntity v) || !v.isAlive() || v.getVehicle() != this) {
            entityData.set(HELD, -1);
            if (e instanceof ServerPlayer p) com.jams.relicforge.struggle.Struggles.end(p, STRUGGLE);
            return;
        }
        heldTicks++;
        if (heldTicks % 20 == 0) {
            v.hurt(damageSources().mobAttack(this), HOLD_DAMAGE * scale());
            v.setAirSupply(Math.max(-19, v.getAirSupply() - HOLD_AIR));
            cue("abyss.heartbeat", 1f);
        }
        if (inside >= getMaxHealth() * SPIT_INSIDE || outside >= getMaxHealth() * SPIT_OUTSIDE) {
            release(sl, true);
        } else if (heldTicks >= DIGEST_TICKS) {
            v.hurt(damageSources().mobAttack(this), DIGEST * scale());
            release(sl, true);
        }
    }

    /**
     * Lets {@code e} go if it holds them (LeviathanEvents: they're logging out, or the server is stopping). Otherwise the
     * game saves the boss into the player's file as their vehicle and it leaves the world with them.
     */
    public static void letGo(Entity e) {
        if (e.getVehicle() instanceof Leviathan lv && lv.level() instanceof ServerLevel sl) {
            if (lv.entityData.get(HELD) == e.getId()) lv.release(sl, false);
            else e.stopRiding();
        }
    }

    /** Lets whoever it has swallowed go: spat out ahead of it, stunned ({@code spit}), or just let out. */
    private void release(ServerLevel sl, boolean spit) {
        Entity e = held();
        entityData.set(HELD, -1);
        if (e == null) return;
        if (e instanceof ServerPlayer p) com.jams.relicforge.struggle.Struggles.end(p, STRUGGLE);
        e.stopRiding();
        Vec3 h = headAt().add(heading.scale(LeviathanBody.reach(0, links()) + 2.5));
        e.teleportTo(h.x, h.y, h.z);
        e.setDeltaMovement(heading.scale(1.1));
        e.hurtMarked = true;
        if (spit && e instanceof LivingEntity v) {
            v.addEffect(new MobEffectInstance(ModEffects.STUNNED.get(), 40, 0), this);
            v.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 80, 0), this);
            cue("abyss.spit", 1.5f);
        }
        if (act == SWALLOWING) act(stage > 0 ? SUMP : CIRCLE);
    }

    @Override
    protected boolean canAddPassenger(Entity e) {
        return getPassengers().isEmpty();
    }

    @Override
    public boolean shouldRiderSit() {
        return false;
    }

    /** Whoever it has swallowed is held in its head, their eyes in its skull. */
    @Override
    protected void positionRider(Entity passenger, MoveFunction move) {
        Vec3 h = headAt();
        move.accept(passenger, h.x, h.y - passenger.getEyeHeight() + 0.2, h.z);
    }

    @Override
    public double getPassengersRidingOffset() {
        return 0;
    }

    /** Whether it's letting {@code e} get out (it isn't, while it holds them). */
    public boolean lets(Entity e) {
        return entityData.get(HELD) != e.getId();
    }

    // --- the call, the lamps, the funnel ------------------------------------------------------------------------

    /** The call: a sound to the end of its hunting ground that bursts the air bladders round you and floods its own air pockets. */
    private void call(ServerLevel sl) {
        for (ServerPlayer p : sl.players()) {
            if (p.isSpectator() || !inRoom(p, 60)) continue;
            Vec3 toward = loopDelta(p.position(), position());
            Vec3 at = p.position().add(toward.lengthSqr() < 1e-4 ? Vec3.ZERO : toward.normalize().scale(Math.min(toward.length(), 14)));
            // Its own call (tools/gen_leviathan_sounds.py), played to each of you from a little way toward it, so it
            // carries to the end of its hunting ground and still says which way it is.
            p.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(ModSounds.LEVIATHAN_CALL.getHolder().orElseThrow(),
                    SoundSource.HOSTILE, at.x, at.y, at.z, 4f, 0.95f + sl.getRandom().nextFloat() * 0.1f, sl.getRandom().nextLong()));
            if (p.isCreative() || !inRoom(p, 0)) continue;
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), new BossTellPacket(BossTellPacket.IMPACT, -1, -1, 0, p.position(), p.position(),
                    CALL_COLOUR, 1, (float) (BLADDER_REACH * 0.5), 0.35f));
            burst(sl, p.blockPosition());
        }
    }

    /**
     * Bursts the air bladders within {@link #BLADDER_REACH} of {@code at} and floods its own air pockets nearer than
     * {@link #POCKET_REACH}. The bladders are found from the level's plan (only its hung bladder chains carry them), not
     * by reading every block in reach: that was ~118,000 block reads per player, every call.
     */
    private void burst(ServerLevel sl, BlockPos at) {
        if (!(BackroomsLevels.plan(sl) instanceof AbyssLevel plan)) return;
        Epochs epochs = BackroomsLevels.epochs(plan.id());
        int r = (int) BLADDER_REACH;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int burst = 0;
        for (AbyssLevel.Thing t : plan.near(at.getX(), at.getZ(), r, epochs)) {
            if (t.kind() != AbyssLevel.Kind.BLADDERS) continue;
            if (Math.abs(t.x() + 1 - at.getX()) > r + 1 || Math.abs(t.z() + 1 - at.getZ()) > r + 1) continue;
            for (int dy = 0; dy < t.length(); dy++) {
                for (int y = Math.floorMod(t.y() + dy, AbyssLevel.PERIOD); y < AbyssLevel.HEIGHT; y += AbyssLevel.PERIOD) {
                    if (Math.abs(y - at.getY()) > r) continue;
                    for (int dx = 0; dx < 3; dx++)
                        for (int dz = 0; dz < 3; dz++) {
                            m.set(t.x() + dx, y, t.z() + dz);
                            if (!sl.isLoaded(m)) continue;
                            BlockState s = sl.getBlockState(m);
                            if (!(s.getBlock() instanceof AirBladderBlock) || !s.getValue(AirBladderBlock.FULL)) continue;
                            sl.setBlock(m, s.setValue(AirBladderBlock.FULL, false), 3);
                            SceneFx.play(sl, SceneVerb.BURST, SceneLook.BRINE, Vec3.atCenterOf(m), 0.6f, 3); // was BUBBLE_POP
                            burst++;
                        }
                }
            }
        }
        if (burst > 0) com.jams.relicforge.entity.boss.Tells.cue(sl, Vec3.atCenterOf(at), "abyss.burst", 0.7f, 1f);
        // Its own air pockets near you (the bells' and lifeboats' air the building gave): flooded for a while.
        int p = (int) POCKET_REACH;
        LentBlocks lent = LentBlocks.get(sl);
        long due = sl.getGameTime() + FLOOD_TICKS;
        for (int dx = -p; dx <= p; dx++)
            for (int dy = -p; dy <= p; dy++)
                for (int dz = -p; dz <= p; dz++) {
                    if (dx * dx + dy * dy + dz * dz > POCKET_REACH * POCKET_REACH) continue;
                    m.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz);
                    if (!sl.isLoaded(m) || !sl.getBlockState(m).isAir() || lent.lent(m)) continue;
                    if (plan.tile(m.getX(), m.getY(), m.getZ(), epochs) != Tile.AIR) continue;
                    lend(sl, lent, m.immutable(), due);
                }
        // the pockets filling: bubbles rising out of them (was a vanilla BUBBLE at one block in four)
        SceneFx.play(sl, SceneVerb.RISE, SceneLook.BRINE, Vec3.atCenterOf(at), (float) POCKET_REACH, 8);
    }

    /** Floods {@code pos} till {@code due}, remembering it so a reset or its death gives it back at once. */
    private void lend(ServerLevel sl, LentBlocks lent, BlockPos pos, long due) {
        lent.lendQuietly(sl, pos, Blocks.WATER.defaultBlockState(), due);
        if (lentHere.size() < 4096) lentHere.put(pos.asLong(), due);
    }

    /** Gives back what it bit out, tore away and flooded (a reset, or its death). */
    private void giveBack(ServerLevel sl) {
        if (lentHere.isEmpty()) return;
        LentBlocks lent = LentBlocks.get(sl);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        long now = sl.getGameTime();
        java.util.Iterator<Map.Entry<Long, Long>> it = lentHere.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, Long> e = it.next();
            m.set(e.getKey());
            if (e.getValue() <= now) {   // (already gone back by itself: whatever's lent there now isn't its)
                it.remove();
                continue;
            }
            if (!sl.isLoaded(m)) continue;   // (it goes back by itself when it's due)
            lent.giveBackNow(sl, m);
            it.remove();
        }
    }

    /** Lights out: it bites the Sump's lamps out, one after another; only its lure is left lit. */
    private void lightsOut(ServerLevel sl) {
        lightsOut = true;
        if (funnel == null) return;
        LentBlocks lent = LentBlocks.get(sl);
        long due = sl.getGameTime() + LENT_TICKS;
        int n = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = funnel[0]; x <= funnel[3]; x++)
            for (int y = funnel[1]; y <= funnel[4] + 1; y++)
                for (int z = funnel[2]; z <= funnel[5]; z++) {
                    m.set(x, y, z);
                    if (!sl.isLoaded(m)) continue;
                    BlockState s = sl.getBlockState(m);
                    if (s.getLightEmission(sl, m) <= 0 || s.isAir() || !s.getFluidState().isEmpty() && s.getLightEmission(sl, m) <= 0) continue;
                    BlockParticleOption bits = new BlockParticleOption(ParticleTypes.BLOCK, s);
                    sl.sendParticles(bits, x + 0.5, y + 0.5, z + 0.5, 12, 0.3, 0.3, 0.3, 0.1);
                    lend(sl, lent, m.immutable(), due);
                    n++;
                }
        if (n > 0) {
            cue("abyss.lights_out", 1.5f);
        }
    }

    /** A stage pull: it tears a piece of the funnel's wall away, opening it on the open water. */
    private void tear(ServerLevel sl) {
        tornThisStage = true;
        if (funnel == null) return;
        Vec3 h = headAt();
        List<BlockPos> found = new ArrayList<>();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int x = funnel[0]; x <= funnel[3]; x++)
            for (int y = funnel[1]; y <= funnel[4]; y++)
                for (int z = funnel[2]; z <= funnel[5]; z++) {
                    m.set(x, y, z);
                    if (!sl.isLoaded(m)) continue;
                    BlockState s = sl.getBlockState(m);
                    if (!s.isCollisionShapeFullBlock(sl, m) || !s.getFluidState().isEmpty()) continue;
                    if (grate != null && y <= grate[1]) continue;   // (not its housing: the impeller stays)
                    found.add(m.immutable());
                }
        found.sort((u, v) -> Double.compare(u.distToCenterSqr(h), v.distToCenterSqr(h)));
        LentBlocks lent = LentBlocks.get(sl);
        long due = sl.getGameTime() + LENT_TICKS;
        for (int i = 0; i < Math.min(40, found.size()); i++) {
            BlockPos at = found.get(i);
            BlockState s = sl.getBlockState(at);
            lend(sl, lent, at, due);
            Vec3 from = Vec3.atCenterOf(at);
            BlockParticleOption bits = new BlockParticleOption(ParticleTypes.BLOCK, s);
            for (int k = 0; k <= 6; k++) {
                Vec3 q = from.lerp(h, k / 6.0);
                sl.sendParticles(bits, q.x, q.y, q.z, 2, 0.2, 0.2, 0.2, 0);
            }
        }
        if (!found.isEmpty()) {
            cue("abyss.tear", 1.5f);
            shape(BossTellPacket.IMPACT, -1, 0, Vec3.atCenterOf(found.get(0)), Vec3.atCenterOf(found.get(0)), DANGER, 1, 6, 0.6);
        }
    }

    /**
     * A valve on its Sump's funnel turned by hand (backrooms.BackroomsFixtureBlock): each one, once a stage, eases its
     * impeller's pull. Whether a Leviathan heard it.
     */
    public static boolean valve(ServerLevel sl, BlockPos pos, Player by) {
        boolean heard = false;
        for (Leviathan lv : sl.getEntitiesOfClass(Leviathan.class, new AABB(pos).inflate(HUNT), Leviathan::isAlive)) {
            if (!lv.valves.contains(pos)) continue;
            heard = true;
            if (lv.turned.add(pos.asLong())) {
                com.jams.relicforge.entity.boss.Tells.cue(sl, Vec3.atCenterOf(pos), "abyss.valve", 0.8f, 1f);
                SceneFx.play(sl, SceneVerb.JET, SceneLook.BRINE, Vec3.atCenterOf(pos), Vec3.atCenterOf(pos).add(0, 4, 0), 0.6f, 6); // was BUBBLE_COLUMN_UP
                if (by instanceof ServerPlayer p) {
                    p.displayClientMessage(Component.translatable("message.relicforge.leviathan.valve", lv.turned.size(), lv.valves.size()), true);
                }
            }
        }
        return heard;
    }

    // --- being hit ----------------------------------------------------------------------------------------------

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return hurtPart(0, source, amount);
    }

    /**
     * A blow on one of its links (or its head, {@link LeviathanPart#HEAD}): its back links' plates take half of what
     * comes from above; from inside it (swallowed) every blow counts double; a blow on its head while it holds someone
     * counts towards spitting them out.
     */
    boolean hurtPart(int link, DamageSource source, float amount) {
        if (level().isClientSide || isInvulnerableTo(source)) return false;
        Entity by = source.getEntity();
        if (by instanceof Player p && !p.isCreative() && !inRoom(p, 24) && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        Entity held = held();
        boolean fromInside = held != null && by == held;
        if (fromInside) {
            amount *= 2;
        } else if (link >= 2 && by != null && by.getY() > chain().y(Math.min(link, chain().size() - 1)) + 0.5) {
            amount *= 0.5f;   // its plates
        }
        float before = getHealth();
        boolean hit = super.hurt(source, amount);
        float dealt = Math.max(0, before - getHealth());
        if (fromInside) {
            float add = Math.max(dealt, amount * 0.5f);
            inside += add;
            if (held instanceof ServerPlayer p)
                com.jams.relicforge.struggle.Struggles.add(p, STRUGGLE,
                        com.jams.relicforge.core.struggle.StruggleRules.LEVIATHAN * add / (getMaxHealth() * SPIT_INSIDE));
        }
        else if (held != null && link == LeviathanPart.HEAD) outside += Math.max(dealt, amount * 0.5f);
        return hit;
    }

    @Override
    protected void actuallyHurt(DamageSource source, float amount) {
        float before = getHealth();
        super.actuallyHurt(source, amount);
        if (source.getEntity() instanceof ServerPlayer p && before > getHealth()) damage.merge(p.getUUID(), before - getHealth(), Float::sum);
    }

    /**
     * Polish audit P8 (F30): a Formal Complaint carried to the Sump files itself as its fight starts, as on any Department
     * Head (DepartmentHead.fileComplaint): from whoever struck first, else anyone in its hunting ground; one form used up.
     * It fights harder for it (the shared fight reader's writ) and pays more (dropCustomDeathLoot).
     */
    public void fileComplaint(ServerLevel sl, DamageSource first) {
        var fight = com.jams.relicforge.fight.BossFights.of(this);
        if (fight == null) return;
        List<ServerPlayer> who = new ArrayList<>();
        if (first.getEntity() instanceof ServerPlayer p) who.add(p);
        for (ServerPlayer p : sl.players()) if (!who.contains(p) && p.isAlive() && !p.isSpectator() && inRoom(p, 2)) who.add(p);
        for (ServerPlayer p : who) {
            if (p.isCreative()) continue;
            var inv = p.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack stack = inv.getItem(i);
                if (!stack.is(com.jams.relicforge.registry.ModItems.FORMAL_COMPLAINT.get()) || !fight.file()) continue;
                stack.shrink(1);
                Vec3 head = headAt();
                com.jams.relicforge.cast.Visuals.tinted(sl, 0xDB1F1A, com.jams.relicforge.core.visual.PowerCue.FIGHT_LINE, head, head, 6f, 0);
                sl.playSound(null, head.x, head.y, head.z, SoundEvents.BOOK_PAGE_TURN, SoundSource.HOSTILE, 2.0f, 0.5f);
                voice("hurt", 3.0f);
                return;
            }
        }
    }

    /** Its voice (Abyss step 6, ModSounds.headVoice "leviathan"): each cue, and its layer a moment after. */
    private void voice(String kind, float volume) {
        if (level().isClientSide() || isSilent()) return;
        SoundEvent v = com.jams.relicforge.registry.ModSounds.headVoice(BossSheet.ABYSS.role(), kind);
        SoundEvent layer = com.jams.relicforge.registry.ModSounds.headVoice(BossSheet.ABYSS.role(), kind + "_layer");
        if (v != null) sound(v, volume, 0.95f + random.nextFloat() * 0.1f);
        if (layer != null) sound(layer, volume * 0.8f, 0.95f + random.nextFloat() * 0.1f);
    }

    @Override
    protected void playHurtSound(DamageSource source) {
        voice("hurt", 2.5f);
    }

    @Override
    public void playAmbientSound() {
        voice("ambient", 3f);
    }

    @Override
    protected SoundEvent getDeathSound() {
        SoundEvent v = com.jams.relicforge.registry.ModSounds.headVoice(BossSheet.ABYSS.role(), "death");
        return v != null ? v : SoundEvents.ELDER_GUARDIAN_DEATH;
    }

    @Override
    protected float getSoundVolume() {
        return 3f;
    }

    @Override
    public float getVoicePitch() {
        return 1f;   // (its voice is pitched down in sounds.json)
    }

    @Override
    public int getAmbientSoundInterval() {
        return 240;
    }

    private void sound(SoundEvent s, float volume, float pitch) {
        Vec3 h = chain == null ? position() : headAt();
        level().playSound(null, h.x, h.y, h.z, s, SoundSource.HOSTILE, volume, pitch);
    }

    private void roar(ServerLevel sl) {
        cue("abyss.roar", 2f);
        for (ServerPlayer p : sl.players()) {
            if (!p.isCreative() && !p.isSpectator() && inRoom(p, 0)) p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 80, 0, false, false), this);
        }
    }

    private void tell(ServerLevel sl, String key) {
        Component line = Component.translatable(key, title()).withStyle(ChatFormatting.DARK_AQUA);
        for (ServerPlayer p : sl.players()) if (!p.isSpectator() && inRoom(p, 40)) p.displayClientMessage(line, true);
    }

    // --- its bar, resets ------------------------------------------------------------------------------------------

    private void bar(ServerLevel sl) {
        barAt = sl.getGameTime();
        bar.setName(getDisplayName());
        bar.setProgress(getHealth() / Math.max(1f, getMaxHealth()));
        LivingEntity target = getTarget();
        List<ServerPlayer> in = new ArrayList<>();
        for (ServerPlayer p : sl.players()) {
            if (!p.isAlive() || p.isSpectator()) continue;
            if (inRoom(p, 8) && loopDelta(p.position(), position()).length() < 128 || p == target || swallowed(p)) in.add(p);
        }
        for (ServerPlayer p : in) if (!bar.getPlayers().contains(p)) bar.addPlayer(p);
        for (ServerPlayer p : List.copyOf(bar.getPlayers())) if (!in.contains(p)) bar.removePlayer(p);
    }

    private boolean anyoneIn(ServerLevel sl) {
        for (ServerPlayer p : sl.players()) if (p.isAlive() && !p.isSpectator() && inRoom(p, 8)) return true;
        return false;
    }

    /** Every second: whether its hunting ground has stood empty long enough after a fight to reset it. */
    private boolean watchEmpty(ServerLevel sl) {
        if (anyoneIn(sl)) {
            emptyFor = 0;
            return false;
        }
        emptyFor += 20;
        if (emptyFor < RESET_AFTER || damage.isEmpty() && getHealth() >= stageTop() - 0.5f && !lightsOut
                && !tornThisStage && turned.isEmpty()) return false;
        reset(sl);
        return true;
    }

    /**
     * Everyone who fought it fell or left: as a Department Head does, it settles back to the top of the stage it's on and
     * forgets who hurt it, what's on it wears off, and its Sump is put back (lamps, torn walls and flooded air returned
     * now, not in ten minutes; its valves free to turn again), so the next attempt meets the fight from the start of that stage.
     */
    private void reset(ServerLevel sl) {
        setTarget(null);
        damage.clear();
        kiteFor = 0;
        release(sl, false);
        removeAllEffects();
        clearFire();
        giveBack(sl);
        lightsOut = false;
        tornThisStage = false;
        turned.clear();
        bitten.clear();
        setHealth(Math.max(getHealth(), stageTop()));
        bar.setProgress(getHealth() / Math.max(1f, getMaxHealth()));
        clearTell(SLOT_MOVE);
        act(stage > 0 ? SUMP : ROAM);
    }

    private float stageTop() {
        return (float) (getMaxHealth() * (stage == 0 ? 1 : stage == 1 ? HOME_AT : SWALLOW_AT));
    }

    // --- dying -------------------------------------------------------------------------------------------------

    @Override
    public void remove(RemovalReason reason) {
        if (reason.shouldDestroy() && !isDeadOrDying() && lair != null && level() instanceof ServerLevel sl) BossLairs.gone(sl, lair, getUUID());
        if (!level().isClientSide && level() instanceof ServerLevel sl) release(sl, false);
        bar.removeAllPlayers();
        super.remove(reason);
    }

    @Override
    public void die(DamageSource source) {
        boolean was = dead;
        if (level() instanceof ServerLevel sl) release(sl, true);
        super.die(source);
        if (level() instanceof ServerLevel sl && lair != null) BossLairs.closed(sl, lair);
        if (level() instanceof ServerLevel sl) giveBack(sl);
        if (level() instanceof ServerLevel sl && !was) {
            BossLairs.defeated(sl, this);
            SoundEvent layer = com.jams.relicforge.registry.ModSounds.headVoice(BossSheet.ABYSS.role(), "death_layer");
            if (layer != null) sound(layer, 4f, 1f);
        }
        bar.removeAllPlayers();
    }

    /** rf293-style: killed as if {@code by} dealt it all its remaining health (the real loot). */
    public void killFor(ServerPlayer by) {
        if (isDeadOrDying()) return;
        damage.merge(by.getUUID(), Math.max(1f, getHealth()), Float::sum);
        setLastHurtByPlayer(by);
        setHealth(0);
        die(damageSources().playerAttack(by));
    }

    /** Starts its next stage now (as its health crossing the line would). */
    public boolean forceStage() {
        if (stage >= 2) return false;
        setHealth((float) Math.min(getHealth(), getMaxHealth() * (stage == 0 ? HOME_AT : SWALLOW_AT) - 1));
        return true;
    }

    public String state() {
        return "stage " + stage + ", act " + act + " (" + actTicks + " ticks), held " + entityData.get(HELD) + ", valves turned "
                + turned.size() + "/" + valves.size() + (grate == null ? ", no Sump" : ", grate " + grate[0] + " " + grate[1] + " " + grate[2]);
    }

    /**
     * Its name badge, two of its baleen, shards, and its relics: whoever hurt it most gets one with the Abyss's
     * provenance and its jaw (its trophy, Abyss step 6), everyone else who did a fair share their own Rare relic.
     * The deepest Department Head pays above the rest (polish): met in its own Sump, the top share's relic is Fabled
     * ({@link #TOP_RELIC}); a Requisition's rematch stays Rare, so baleen can't be farmed into Fabled relics.
     */
    /** The chance it leaves a Staff Key tagged with the Abyss (a Department Head's, utility_department_heads.json). */
    static final double KEY_CHANCE = 0.35;

    @Override
    protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHit) {
        super.dropCustomDeathLoot(source, looting, recentlyHit);
        if (!recentlyHit || !(level() instanceof ServerLevel sl)) return;
        Vec3 at = headAt();
        drop(BossKeepsakeItem.badge(title(), "abyss", sl.getServer()), at);
        // Grand writs: a Writ Leaf, now and then.
        if (getRandom().nextDouble() < com.jams.relicforge.rune.WritLeaves.BOSS_CHANCE) drop(com.jams.relicforge.rune.WritLeaves.blank(), at);
        com.jams.relicforge.blight.Ledger.badge(sl.getServer(), titleText(), com.jams.relicforge.core.backrooms.FloorStock.ABYSS_COLOUR, sl.getServer().overworld().getDayTime() / 24000L + 1);
        net.minecraft.world.item.Item material = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(
                new net.minecraft.resources.ResourceLocation(BossSheet.ABYSS.material()));
        Set<String> affinity = Set.of("element:water", "pull", "chain");
        drop(RelicShardItem.create(Rarity.RARE, affinity, 3 + random.nextInt(3)), at);
        float total = 0;
        for (float d : damage.values()) total += d;
        UUID top = null;
        for (Map.Entry<UUID, Float> e : damage.entrySet()) {
            if (sl.getPlayerByUUID(e.getKey()) == null) continue;
            if (top == null || e.getValue() > damage.get(top)) top = e.getKey();
        }
        // rf473 (O10A, O11A): as a Head's, the first time each player lets it go pays in full; a rematch pays less.
        Set<UUID> firsts = new java.util.HashSet<>();
        for (Map.Entry<UUID, Float> e : damage.entrySet()) {
            if (total <= 0 || !e.getKey().equals(top) && e.getValue() < total * SHARE) continue;
            if (sl.getPlayerByUUID(e.getKey()) instanceof ServerPlayer p && DepartmentHead.firstLetGo(p, "abyss")) firsts.add(e.getKey());
        }
        // Transcendent (4A): a fresh deed of the Deep for everyone who struck it, and their Crew there.
        com.jams.relicforge.transcend.Deeds.struck(sl, com.jams.relicforge.core.rank.EmpyreanArray.House.DEEP, damage.keySet(), at);
        int materials = firsts.isEmpty() ? com.jams.relicforge.core.backrooms.Overtime.HEAD_MATERIALS_REMATCH : MATERIAL_DROP;
        var fight = com.jams.relicforge.fight.BossFights.of(this);
        boolean writ = fight != null && fight.writ();
        if (writ) materials += DepartmentHead.WRIT_MATERIALS;   // P8 (F30): a complaint filed pays for the trouble, as a Head's
        if (material != null && material != net.minecraft.world.item.Items.AIR) drop(new ItemStack(material, materials), at);
        // As a Head now and then leaves a key of its own floor, it leaves one tagged with the Abyss (StaffKey.attune).
        if (random.nextDouble() < KEY_CHANCE) {
            net.minecraft.resources.ResourceLocation m = net.minecraft.resources.ResourceLocation.tryParse(BossSheet.ABYSS.material());
            com.jams.relicforge.loot.UtilityLootModifier.floorKey(sl, Rarity.RARE, m == null ? null : m.getPath(), random.nextLong())
                    .ifPresent(k -> drop(k, at));
        }
        if (total <= 0) return;
        SeededRandom rng = new SeededRandom(random.nextLong());
        for (Map.Entry<UUID, Float> e : damage.entrySet()) {
            if (!e.getKey().equals(top) && e.getValue() < total * SHARE) continue;
            if (!(sl.getPlayerByUUID(e.getKey()) instanceof ServerPlayer p)) continue;
            boolean full = firsts.contains(e.getKey());
            if (!full && !e.getKey().equals(top)) continue;
            Rarity rank = !full ? com.jams.relicforge.core.backrooms.Overtime.rematchRarity(BossSheet.ABYSS.relic(), rng.nextDouble())
                    : e.getKey().equals(top) && lair != null ? TOP_RELIC : BossSheet.ABYSS.relic();
            RelicGenome g = RelicContent.generator().generate(rank, rng.nextLong(), affinity, BossSheet.ABYSS.origin());
            if (g == null) continue;
            ItemStack stack = RelicNbt.toStack(g.withLevel(1));
            RelicItem.setProvenance(stack, titleText());
            if (!p.getInventory().add(stack)) p.drop(stack, false);
            if (e.getKey().equals(top)) {
                ItemStack jaw = new ItemStack(com.jams.relicforge.registry.ModItems.LEVIATHAN_JAW.get());
                if (!p.getInventory().add(jaw)) p.drop(jaw, false);
            }
            // P8 (F30): with a complaint filed, whoever hurt it most takes another of its rank, rematch or not (as a Head's).
            if (writ && e.getKey().equals(top)) {
                RelicGenome extra = RelicContent.generator().generate(BossSheet.ABYSS.relic(), rng.nextLong(), affinity, BossSheet.ABYSS.origin());
                if (extra != null) {
                    ItemStack more = RelicNbt.toStack(extra.withLevel(1));
                    RelicItem.setProvenance(more, titleText());
                    if (!p.getInventory().add(more)) p.drop(more, false);
                }
            }
        }
    }

    private void drop(ItemStack stack, Vec3 at) {
        if (stack.isEmpty()) return;
        net.minecraft.world.entity.item.ItemEntity item = new net.minecraft.world.entity.item.ItemEntity(level(), at.x, at.y, at.z, stack);
        item.setDefaultPickUpDelay();
        level().addFreshEntity(item);
    }

    // --- saving ------------------------------------------------------------------------------------------------

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("Body", entityData.get(BODY));
        tag.putLong("LevSeed", seed);
        tag.putInt("LevNumber", number);
        tag.putInt("LevStage", stage);
        tag.putByte("LevAct", act);
        ListTag ch = new ListTag();
        for (double v : chain().save()) ch.add(net.minecraft.nbt.DoubleTag.valueOf(v));
        tag.put("Chain", ch);
        tag.putDouble("HX", heading.x);
        tag.putDouble("HY", heading.y);
        tag.putDouble("HZ", heading.z);
        if (grate != null) tag.putIntArray("Grate", grate);
        if (funnel != null) tag.putIntArray("Funnel", funnel);
        tag.putLongArray("Valves", valves.stream().mapToLong(BlockPos::asLong).toArray());
        tag.putLongArray("Turned", turned.stream().mapToLong(Long::longValue).toArray());
        if (home != null) {
            tag.putDouble("HomeX", home.x);
            tag.putDouble("HomeY", home.y);
            tag.putDouble("HomeZ", home.z);
        }
        if (lair != null) tag.putIntArray("Lair", lair);
        tag.putBoolean("LightsOut", lightsOut);
        tag.putBoolean("Torn", tornThisStage);
        tag.putLongArray("Lent", lentHere.keySet().stream().mapToLong(Long::longValue).toArray());
        tag.putLongArray("LentDue", lentHere.values().stream().mapToLong(Long::longValue).toArray());
        CompoundTag dmg = new CompoundTag();
        for (Map.Entry<UUID, Float> e : damage.entrySet()) dmg.putFloat(e.getKey().toString(), e.getValue());
        tag.put("Damage", dmg);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        String body = tag.getString("Body");
        if (!body.isEmpty()) entityData.set(BODY, body);
        seed = tag.getLong("LevSeed");
        number = Math.max(1, tag.getInt("LevNumber"));
        stage = tag.getInt("LevStage");
        heading = new Vec3(tag.getDouble("HX"), tag.getDouble("HY"), tag.getDouble("HZ"));
        if (heading.lengthSqr() < 1e-6) heading = new Vec3(0, 0, 1);
        heading = heading.normalize();
        ListTag ch = tag.getList("Chain", Tag.TAG_DOUBLE);
        double[] c = new double[ch.size()];
        for (int i = 0; i < c.length; i++) c[i] = ch.getDouble(i);
        pendingChain = c.length > 0 ? c : null;
        chain = null;
        grate = tag.contains("Grate") ? tag.getIntArray("Grate") : null;
        funnel = tag.contains("Funnel") ? tag.getIntArray("Funnel") : null;
        valves.clear();
        for (long v : tag.getLongArray("Valves")) valves.add(BlockPos.of(v));
        turned.clear();
        for (long v : tag.getLongArray("Turned")) turned.add(v);
        home = tag.contains("HomeX") ? new Vec3(tag.getDouble("HomeX"), tag.getDouble("HomeY"), tag.getDouble("HomeZ")) : null;
        lair = tag.contains("Lair") ? tag.getIntArray("Lair") : null;
        if (lair != null && lair.length != 3) lair = null;
        lightsOut = tag.getBoolean("LightsOut");
        tornThisStage = tag.getBoolean("Torn");
        lentHere.clear();
        long[] lentAt = tag.getLongArray("Lent"), lentDue = tag.getLongArray("LentDue");
        for (int i = 0; i < Math.min(lentAt.length, lentDue.length); i++) lentHere.put(lentAt[i], lentDue[i]);
        damage.clear();
        CompoundTag dmg = tag.getCompound("Damage");
        for (String k : dmg.getAllKeys()) {
            try {
                damage.put(UUID.fromString(k), dmg.getFloat(k));
            } catch (IllegalArgumentException ignored) {
                // not a player id
            }
        }
        act(tag.getByte("LevAct") == SWALLOWING ? SUMP : tag.getByte("LevAct"));
        if (stage == 0 && act >= RETREAT) act(ROAM);
        if (hasCustomName()) bar.setName(getDisplayName());
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
    }

    /** Out of their sight (gone from the Abyss, respawned, too far): its bar goes with it. */
    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        bar.removePlayer(player);
    }

    @Override
    public void onAddedToWorld() {
        super.onAddedToWorld();
        if (!level().isClientSide) LIVE.add(this);
    }

    /** Put away with its chunk (or gone for good): its bar comes down, and its lair learns exactly where it was left. */
    @Override
    public void onRemovedFromWorld() {
        super.onRemovedFromWorld();
        if (level().isClientSide) return;
        LIVE.remove(this);
        bar.removeAllPlayers();
        if (getRemovalReason() == RemovalReason.UNLOADED_TO_CHUNK && lair != null && level() instanceof ServerLevel sl) BossLairs.left(sl, lair, this);
    }

    /**
     * Every second (LeviathanEvents): a Leviathan that has stopped swimming (nobody near enough to keep it moving, though
     * its chunk is still loaded) takes its bar down, so nobody keeps it on their screen while it's out of the fight.
     */
    static void dropIdleBars(net.minecraft.server.MinecraftServer server) {
        for (Leviathan lv : List.copyOf(LIVE)) {
            if (lv.bar.getPlayers().isEmpty() || !(lv.level() instanceof ServerLevel sl)) continue;
            if (lv.isRemoved() || sl.getGameTime() - lv.barAt > 40) lv.bar.removeAllPlayers();
        }
    }
}
