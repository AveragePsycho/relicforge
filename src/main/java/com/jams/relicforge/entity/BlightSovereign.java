package com.jams.relicforge.entity;

import com.jams.relicforge.blight.Blight;
import com.jams.relicforge.blight.BlightSetPieces;
import com.jams.relicforge.blight.Holds;
import com.jams.relicforge.core.blight.Aspect;
import com.jams.relicforge.core.blight.Sovereign;
import com.jams.relicforge.dimension.ModDimensions;
import com.jams.relicforge.network.BlightStrikePacket;
import com.jams.relicforge.network.ModNetwork;
import com.jams.relicforge.registry.ModBlocks;
import com.jams.relicforge.blight.block.BlightBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * A Sovereign (part 2, step 2 of project files blight/blight-dungeons-design.md): a creature that was a real mob,
 * crowned by its Hold and grown to 8 to 20 blocks. Its own boss entity wearing its host's model (drawn by the host
 * type's own renderer, client.blight.SovereignRenderer), with its host's sounds and drops, but our brain (Jams's 10A).
 *
 * <p>The Colossus: it walks you down, stomps where you stand (the ground is marked first), sweeps the ground in front
 * of it (jump), from its second phase rears and sends Earthshaker rings out (jump each), and in its third goes still
 * for the Hollow's Listening (crouch, or be struck). Its trunk is chitin (half damage); its legs take blows, and
 * enough of them bring it to its knees, its heart (the weak point, double, triple while it listens) down within reach.
 * Heart nodes grown in the Throne's walls at each phase shield it (a quarter gets through) until cut. Health scales
 * with the players in its arena (16A). When it falls, its Hold comes down (15A, {@link Holds#dethroned}).
 */
public class BlightSovereign extends Monster {
    private static final EntityDataAccessor<String> HOST = SynchedEntityData.defineId(BlightSovereign.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Float> SIZE = SynchedEntityData.defineId(BlightSovereign.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> ACT = SynchedEntityData.defineId(BlightSovereign.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<CompoundTag> NODES = SynchedEntityData.defineId(BlightSovereign.class, EntityDataSerializers.COMPOUND_TAG);

    public static final int WALK = 0, STOMP = 1, SWEEP = 2, QUAKE = 3, LISTEN = 4, KNEEL = 5, ROAR = 6;

    private final SovereignPart[] parts;

    private int strain;
    private Aspect aspect = Aspect.HOLLOW;
    private long hive;
    private BlockPos home;
    private int radius = 24;
    private int phase;
    private long actStart, actEnds;
    private long stompReady, sweepReady, quakeReady, listenReady;
    private float legDamage;
    private Vec3 aim;
    private final List<BlockPos> slots = new ArrayList<>();
    private final List<BlockPos> nodes = new ArrayList<>();
    private final List<String> adds = new ArrayList<>();
    private ServerBossEvent bar;
    /** Its real health over the vanilla health it's given (which can't pass the attribute's cap of 1024). */
    private double pool = 1;
    /** The creatures it called out of the walls (sent back when it resets), and since when its arena has stood empty. */
    private final List<java.util.UUID> called = new ArrayList<>();
    /** Mid-game D1: everyone who struck it (a creature's blow counts for its owner), each owed a piece of its Regalia. */
    private final java.util.Set<java.util.UUID> strikers = new java.util.LinkedHashSet<>();
    private long emptySince = -1;
    /** Its phase set piece under way (audit P12): none, the floor splitting, the walls closing; when it began, and its cracks. */
    private static final int NO_PIECE = 0, SPLIT = 1, CLOSE = 2;
    private int piece = NO_PIECE;
    private long pieceAt;
    private final List<Vec3[]> cracks = new ArrayList<>();
    /** rf724: its Lances (each {from, to}, when they fire, the next) and its scars ({x, y, z, radius, until}, stomps to come). */
    private final List<Vec3[]> lances = new ArrayList<>();
    private long lanceAt = -1, lanceReady;
    private final List<double[]> scars = new ArrayList<>();
    private final List<double[]> stomps = new ArrayList<>();
    /** Its own voice (Q37 A), with its host's sounds kept quiet under it. */
    private final MobVoice voice = new MobVoice(this, SoundSource.HOSTILE, () -> getVoicePitch() * 2);

    public BlightSovereign(EntityType<? extends BlightSovereign> type, Level level) {
        super(type, level);
        parts = new SovereignPart[]{
                new SovereignPart(this, Sovereign.Part.LEG), new SovereignPart(this, Sovereign.Part.LEG),
                new SovereignPart(this, Sovereign.Part.LEG), new SovereignPart(this, Sovereign.Part.LEG),
                new SovereignPart(this, Sovereign.Part.TRUNK), new SovereignPart(this, Sovereign.Part.HEART)};
        moveControl = new MoveControl(this) {
            @Override
            public void tick() {} // it walks by its own brain
        };
        xpReward = 0;
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 500)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ARMOR, 8)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1)
                .add(Attributes.FOLLOW_RANGE, 64)
                .add(Attributes.ATTACK_DAMAGE, 10);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(HOST, "minecraft:zombie");
        entityData.define(SIZE, 4f);
        entityData.define(ACT, WALK);
        entityData.define(NODES, new CompoundTag());
    }

    /**
     * Crowns it: {@code host} it wears, at {@code strain}, for {@code hive}, its arena centred on {@code home} with
     * {@code radius}; {@code slots} where its heart nodes grow, {@code adds} the kinds it calls.
     */
    public void setup(String host, int strain, Aspect aspect, long hive, BlockPos home, int radius, List<BlockPos> slots, List<String> adds) {
        this.strain = strain;
        this.aspect = aspect;
        this.hive = hive;
        this.home = home;
        this.radius = radius;
        this.slots.clear();
        this.slots.addAll(slots);
        this.adds.clear();
        this.adds.addAll(adds);
        entityData.set(HOST, host);
        EntityDimensions d = hostDimensions(host);
        entityData.set(SIZE, (float) Sovereign.scale(strain, d.width, d.height));
        refreshDimensions();
        getAttribute(Attributes.ARMOR).setBaseValue(Sovereign.armour(strain));
        rescale();
        setHealth(getMaxHealth());
        Blight.sovereign(this, strain, aspect, hive);
        setMaxUpStep(Math.max(1.1f, getBbHeight() * 0.12f));
    }

    public String host() {
        return entityData.get(HOST);
    }

    public float size() {
        return entityData.get(SIZE);
    }

    public int act() {
        return entityData.get(ACT);
    }

    /** The heart nodes still standing (for the threads drawn to its heart). */
    public List<BlockPos> liveNodes() {
        List<BlockPos> out = new ArrayList<>();
        for (long l : entityData.get(NODES).getLongArray("N")) out.add(BlockPos.of(l));
        return out;
    }

    public int strain() {
        return strain;
    }

    private static EntityDimensions hostDimensions(String host) {
        return EntityType.byString(host).map(EntityType::getDimensions).orElse(EntityDimensions.scalable(0.6f, 1.95f));
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        EntityDimensions d = hostDimensions(host());
        float s = size();
        return EntityDimensions.scalable(Math.min(14, d.width * s), d.height * s);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (HOST.equals(key) || SIZE.equals(key)) refreshDimensions();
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
        return false; // a Throne keeps its Sovereign whatever the difficulty
    }

    @Override
    public boolean canBeLeashed(Player player) {
        return false;
    }

    /** Puts its parts where its body is: four legs, the trunk over them, the heart on its front (lower as it kneels). */
    private void placeParts() {
        double w = getBbWidth(), h = getBbHeight();
        double yaw = Math.toRadians(yBodyRot);
        double fx = -Math.sin(yaw), fz = Math.cos(yaw), sx = Math.cos(yaw), sz = Math.sin(yaw);
        double drop = act() == KNEEL ? h * 0.3 : 0;
        int i = 0;
        for (int side = -1; side <= 1; side += 2) {
            for (int end = -1; end <= 1; end += 2) {
                double cx = getX() + sx * side * w * 0.3 + fx * end * w * 0.28, cz = getZ() + sz * side * w * 0.3 + fz * end * w * 0.28;
                double r = Math.max(0.4, w * 0.12);
                parts[i++].place(new AABB(cx - r, getY(), cz - r, cx + r, getY() + h * 0.42, cz + r));
            }
        }
        double tr = w * 0.38;
        parts[4].place(new AABB(getX() - tr, getY() + h * 0.42 - drop, getZ() - tr, getX() + tr, getY() + h * 0.95 - drop, getZ() + tr));
        double hr = Math.max(0.6, w * 0.09);
        double hx = getX() + fx * w * 0.42, hy = getY() + h * 0.55 - drop, hz = getZ() + fz * w * 0.42;
        parts[5].place(new AABB(hx - hr, hy - hr, hz - hr, hx + hr, hy + hr, hz + hr));
    }

    /** Where its heart is now (drawn there, and the threads from its nodes run to it). */
    public Vec3 heart(float pt) {
        double w = getBbWidth(), h = getBbHeight();
        double yaw = Math.toRadians(Mth.rotLerp(pt, yBodyRotO, yBodyRot));
        double drop = act() == KNEEL ? h * 0.3 : 0;
        return getPosition(pt).add(-Math.sin(yaw) * w * 0.42, h * 0.55 - drop, Math.cos(yaw) * w * 0.42);
    }

    // --- being hit -------------------------------------------------------------------------------------------

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return hurtPart(Sovereign.Part.TRUNK, source, amount);
    }

    boolean hurtPart(Sovereign.Part part, DamageSource source, float amount) {
        if (source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.CRAMMING) || source.is(DamageTypes.DROWN) || source.is(DamageTypes.FALL)) return false;
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || level().isClientSide) return super.hurt(source, amount);
        if (source.getEntity() != null && !inArena(source.getEntity())) {
            // From outside its hall (a bow over the wall, a power from the stair): it doesn't reach.
            playSound(SoundEvents.AMETHYST_BLOCK_HIT, 1.5f, 0.4f);
            return false;
        }
        boolean listening = BlightSetPieces.listening(this);
        double scale = Sovereign.hitScale(part, listening) * (shielded() ? Sovereign.SHIELDED : 1) / pool;
        if (part == Sovereign.Part.HEART && listening) {
            // You found its heart in the dark: it reels.
            BlightSetPieces.stopListening(this);
            start(KNEEL, Sovereign.KNEEL);
        }
        boolean hit = super.hurt(source, (float) (amount * scale));
        if (!hit) return false;
        java.util.UUID side = source.getEntity() == null ? null : com.jams.relicforge.party.Crews.side(source.getEntity());
        if (side != null) strikers.add(side);
        if (shielded()) playSound(SoundEvents.AMETHYST_BLOCK_HIT, 2f, 0.5f);
        if (part == Sovereign.Part.HEART) playSound(SoundEvents.SCULK_SHRIEKER_BREAK, 2f, 0.7f);
        if (part == Sovereign.Part.LEG) {
            legDamage += amount * scale;
            if (legDamage >= Sovereign.KNEEL_AT * getMaxHealth() && act() != KNEEL && act() != ROAR) {
                legDamage = 0;
                BlightSetPieces.stopListening(this);
                start(KNEEL, Sovereign.KNEEL);
                playSound(SoundEvents.WARDEN_ROAR, 2.5f, 1.3f);
            }
        }
        return true;
    }

    private boolean shielded() {
        return entityData.get(NODES).getLongArray("N").length > 0;
    }

    // --- living --------------------------------------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        placeParts();
        if (!level().isClientSide()) voice.tick(); // a corpse still finishes its cue
    }

    private void start(int act, int ticks) {
        long now = level().getGameTime();
        entityData.set(ACT, act);
        actStart = now;
        actEnds = now + ticks;
    }

    private void send(int kind, Entity target, Vec3 at, int ticks, float size) {
        ModNetwork.CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> this),
                new BlightStrikePacket(kind, getId(), target == null ? -1 : target.getId(), at.x, at.y, at.z, aspect.colour, ticks, size));
    }

    private BlockPos centre() {
        return home != null ? home : blockPosition();
    }

    private List<ServerPlayer> arena(ServerLevel level) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.isCreative() || !p.isAlive()) continue;
            if (inArena(p)) out.add(p);
        }
        return out;
    }

    /** Whether {@code e} stands in its hall (its radius and a little more, and not far above or below). */
    private boolean inArena(Entity e) {
        if (e.level() != level()) return false;
        Vec3 c = Vec3.atBottomCenterOf(centre());
        double r = radius + 6;
        double dx = e.getX() - c.x, dz = e.getZ() - c.z;
        return dx * dx + dz * dz <= r * r && Math.abs(e.getY() - c.y) < 64;
    }

    /** Its health for the players in its arena now, keeping its share. */
    private void rescale() {
        if (!(level() instanceof ServerLevel level)) return;
        float share = getMaxHealth() > 0 ? getHealth() / getMaxHealth() : 1;
        double real = Sovereign.health(strain, Math.max(1, arena(level).size())), given = Math.min(real, BlightHegemon.healthCap());
        pool = real / given;
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(given);
        setHealth(getMaxHealth() * share);
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        ServerLevel level = (ServerLevel) level();
        long now = level.getGameTime();
        if (now % 100 == 0 && hive != 0 && com.jams.relicforge.blight.Holds.ascended(level.getServer(), hive)) {
            com.jams.relicforge.blight.Holds.unmake(level, this); // its Hold ascended while it was away
            return;
        }
        setSpeed(0);
        bar(level);
        if (now % 10 == 0) nodes(level);
        if (now % 20 == 0 && watchEmpty(level, now)) return;
        if (now % 100 == 0) rescale();
        LivingEntity target = getTarget();
        if (now % 20 == 0 || target == null || !target.isAlive()) {
            target = null;
            double best = Double.MAX_VALUE;
            for (ServerPlayer p : arena(level)) {
                double d = p.distanceToSqr(this);
                if (d < best) {
                    best = d;
                    target = p;
                }
            }
            setTarget(target);
        }
        int phase = Sovereign.phase(getHealth() / Math.max(1e-3f, getMaxHealth()));
        if (phase > this.phase && act() != KNEEL) {
            this.phase = phase;
            roar(level);
        }
        int act = act();
        if (act != WALK && now >= actEnds && !(act == LISTEN && BlightSetPieces.listening(this))) {
            entityData.set(ACT, WALK);
            act = WALK;
        }
        switch (act) {
            case STOMP, KNEEL, ROAR -> {}
            case SWEEP -> sweep(level, now);
            case QUAKE -> quake(level, now);
            case LISTEN -> {}
            default -> walk(level, target, now);
        }
        if (piece != NO_PIECE) piece(level, now);
        lances(level, target, now);
        scars(level, now);
    }

    // --- rf724: its signature, the Lances, and its scars ------------------------------------------------------------

    /**
     * The Lances (rf724), from its second phase: every heart node still in the walls lights a line at one of you, then
     * fires down it. Cutting nodes is fewer lances as well as a weaker shield.
     */
    private void lances(ServerLevel level, LivingEntity target, long now) {
        if (lanceAt >= 0) {
            if (now < lanceAt) return;
            lanceAt = -1;
            float dmg = (float) Sovereign.lanceDamage(strain);
            java.util.Set<LivingEntity> hit = new java.util.HashSet<>();
            for (Vec3[] l : lances) {
                showAll(level, BlightStrikePacket.line(l[0], l[1], aspect.colour, 0.9f, 6));
                Vec3 ab = l[1].subtract(l[0]);
                double len2 = ab.lengthSqr();
                for (LivingEntity v : level.getEntitiesOfClass(LivingEntity.class, new AABB(l[0], l[1]).inflate(Sovereign.LANCE_WIDTH + 1),
                        v -> v != this && v.isAlive() && !com.jams.relicforge.blight.HiveMind.kin(v))) {
                    if (v instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
                    Vec3 mid = v.position().add(0, v.getBbHeight() * 0.5, 0);
                    double k = Math.max(0, Math.min(1, mid.subtract(l[0]).dot(ab) / len2));
                    if (mid.distanceTo(l[0].add(ab.scale(k))) > Sovereign.LANCE_WIDTH + v.getBbWidth() * 0.5 || !hit.add(v)) continue;
                    if (v.hurt(damageSources().indirectMagic(this, this), dmg)) {
                        Vec3 push = ab.normalize().scale(0.6);
                        v.setDeltaMovement(v.getDeltaMovement().add(push.x, 0.3, push.z));
                        v.hurtMarked = true;
                    }
                }
                send(BlightStrikePacket.SPIKE, null, l[1], 10, 1.2f);
            }
            lances.clear();
            BlightVoices.play(level, Vec3.atCenterOf(centre()), BlightVoices.SOVEREIGN_LANCE_FIRE, 4f);
            return;
        }
        if (phase < 1 || target == null || now < lanceReady || piece != NO_PIECE || act() == KNEEL || act() == ROAR) return;
        List<BlockPos> live = liveNodes();
        List<ServerPlayer> in = arena(level);
        if (live.isEmpty() || in.isEmpty()) return;
        lanceReady = now + Sovereign.LANCE_COOLDOWN;
        lanceAt = now + Sovereign.LANCE_CHARGE;
        lances.clear();
        for (int i = 0; i < Math.min(Sovereign.LANCE_MOST, live.size()); i++) {
            Vec3 from = Vec3.atCenterOf(live.get(i));
            Player at = in.get(i % in.size());
            Vec3 aim = at.position().add(0, at.getBbHeight() * 0.4, 0);
            Vec3 dir = aim.subtract(from);
            if (dir.lengthSqr() < 1) continue;
            // On past them, so stepping off the line is the answer, not stepping back.
            Vec3 to = from.add(dir.normalize().scale(dir.length() + 6));
            lances.add(new Vec3[] {from, to});
            showAll(level, BlightStrikePacket.line(from, to, aspect.colour, 0.3f, Sovereign.LANCE_CHARGE + 4));
        }
        BlightVoices.play(level, Vec3.atCenterOf(centre()), BlightVoices.SOVEREIGN_LANCE, 4f);
    }

    /**
     * Its scars (rf724): from its second phase each stomp tears the floor where it lands, a pool of ichor that slows
     * and stings while you stand in it, for a while; the hall fills with them as the fight goes on.
     */
    private void scars(ServerLevel level, long now) {
        for (int i = stomps.size() - 1; i >= 0; i--) {
            double[] st = stomps.get(i);
            if (now < st[3]) continue;
            stomps.remove(i);
            if (scars.size() >= Sovereign.SCAR_MOST) scars.remove(0);
            double r = Sovereign.scarRadius(phase);
            scars.add(new double[] {st[0], st[1], st[2], r, now + Sovereign.scarTicks(phase)});
            showAll(level, BlightStrikePacket.ring(st[0], st[1] + 0.08, st[2], aspect.colour, r, 0, 44, 0, 0.4));
            BlightVoices.play(level, new Vec3(st[0], st[1], st[2]), BlightVoices.SOVEREIGN_SCAR, 2f);
        }
        scars.removeIf(c -> now >= c[4]);
        if (scars.isEmpty()) return;
        if (now % 40 == 0) for (double[] c : scars) showAll(level, BlightStrikePacket.ring(c[0], c[1] + 0.08, c[2], aspect.colour, c[3], 0, 44, 0, 0.4));
        if (now % Sovereign.SCAR_EVERY != 0) return;
        float sting = (float) Sovereign.scarDamage(strain);
        for (double[] c : scars) {
            for (ServerPlayer p : arena(level)) {
                if (!p.onGround() || Math.hypot(p.getX() - c[0], p.getZ() - c[2]) > c[3] || Math.abs(p.getY() - c[1]) > 1.5) continue;
                p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, 30, 1, false, true, true), this);
                p.hurt(damageSources().indirectMagic(this, this), sting);
            }
            level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK,
                    ModBlocks.BLIGHT_CHITIN.get().defaultBlockState()), c[0], c[1] + 0.1, c[2], 3, c[3] * 0.4, 0.02, c[3] * 0.4, 0);
        }
    }

    // --- its phase set pieces (audit P12) ------------------------------------------------------------------------

    private void showAll(ServerLevel level, BlightStrikePacket p) {
        Vec3 c = Vec3.atBottomCenterOf(centre());
        ModNetwork.CHANNEL.send(PacketDistributor.NEAR.with(() -> new PacketDistributor.TargetPoint(c.x, c.y, c.z, radius * 2 + 32, level.dimension())), p);
    }

    /** Its second phase: the Throne floor splits, cracks of light across the hall through its middle, then they burst. */
    private void startSplit(ServerLevel level) {
        piece = SPLIT;
        pieceAt = level.getGameTime();
        cracks.clear();
        Vec3 c = Vec3.atBottomCenterOf(centre()).add(0, 0.1, 0);
        double turn = random.nextDouble() * Math.PI;
        for (int k = 0; k < Sovereign.SPLIT_LINES; k++) {
            double a = turn + k * Math.PI / Sovereign.SPLIT_LINES;
            Vec3 d = new Vec3(Math.cos(a), 0, Math.sin(a)).scale(radius - 1);
            Vec3[] crack = {c.subtract(d), c.add(d)};
            cracks.add(crack);
            showAll(level, BlightStrikePacket.line(crack[0], crack[1], aspect.colour, 0.5f, Sovereign.SPLIT_TELL + 8));
        }
        level.playSound(null, centre(), SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.HOSTILE, 4f, 0.4f);
        level.playSound(null, centre(), SoundEvents.DEEPSLATE_BREAK, SoundSource.HOSTILE, 4f, 0.4f);
    }

    /** Its third phase: the walls close in, a ring of light running in from them; whoever is left outside it is struck. */
    private void startClose(ServerLevel level) {
        piece = CLOSE;
        pieceAt = level.getGameTime();
        Vec3 c = Vec3.atBottomCenterOf(centre());
        double speed = -(radius * (1 - Sovereign.CLOSE_TO)) / Sovereign.CLOSE_TICKS;
        showAll(level, BlightStrikePacket.ring(c.x, c.y + 0.15, c.z, aspect.colour, radius, speed, Sovereign.CLOSE_TICKS, 0, 0.3));
        level.playSound(null, centre(), SoundEvents.PISTON_CONTRACT, SoundSource.HOSTILE, 4f, 0.3f);
        level.playSound(null, centre(), SoundEvents.SCULK_SHRIEKER_SHRIEK, SoundSource.HOSTILE, 3f, 0.4f);
    }

    private void piece(ServerLevel level, long now) {
        long t = now - pieceAt;
        if (piece == SPLIT) {
            if (t < Sovereign.SPLIT_TELL) return;
            piece = NO_PIECE;
            float dmg = (float) Sovereign.splitDamage(strain);
            java.util.Set<LivingEntity> hit = new java.util.HashSet<>();
            for (Vec3[] crack : cracks) {
                Vec3 a = crack[0], ab = crack[1].subtract(a);
                for (int k = 0; k <= 8; k++) {
                    Vec3 at = a.add(ab.scale(k / 8.0));
                    send(BlightStrikePacket.SPIKE, null, at, 14, 1.6f);
                }
                double len2 = ab.lengthSqr();
                for (LivingEntity v : level.getEntitiesOfClass(LivingEntity.class, new AABB(a, crack[1]).inflate(Sovereign.SPLIT_WIDTH + 1, 3, Sovereign.SPLIT_WIDTH + 1),
                        v -> v != this && v.isAlive() && !com.jams.relicforge.blight.HiveMind.kin(v))) {
                    if (v instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
                    Vec3 av = v.position().subtract(a);
                    double k = Math.max(0, Math.min(1, (av.x * ab.x + av.z * ab.z) / len2));
                    double dx = av.x - ab.x * k, dz = av.z - ab.z * k;
                    if (dx * dx + dz * dz > Sovereign.SPLIT_WIDTH * Sovereign.SPLIT_WIDTH || av.y > 2.5 || av.y < -1.5 || !hit.add(v)) continue;
                    if (v.hurt(damageSources().mobAttack(this), dmg)) {
                        v.setDeltaMovement(v.getDeltaMovement().add(0, 0.8, 0));
                        v.hurtMarked = true;
                    }
                }
            }
            cracks.clear();
            level.playSound(null, centre(), SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 3f, 0.5f);
            level.playSound(null, centre(), SoundEvents.SCULK_SHRIEKER_BREAK, SoundSource.HOSTILE, 4f, 0.4f);
            return;
        }
        if (piece == CLOSE) {
            if (t >= Sovereign.CLOSE_TICKS) {
                piece = NO_PIECE;
                return;
            }
            if (t % Sovereign.CLOSE_EVERY != 0) return;
            Vec3 c = Vec3.atBottomCenterOf(centre());
            double r = Sovereign.closing(radius, t);
            for (ServerPlayer p : arena(level)) {
                Vec3 out = p.position().subtract(c).multiply(1, 0, 1);
                if (out.length() <= r) continue;
                if (p.hurt(damageSources().mobAttack(this), (float) Sovereign.closeDamage(strain))) {
                    Vec3 in = out.normalize().scale(-0.7);
                    p.setDeltaMovement(p.getDeltaMovement().add(in.x, 0.25, in.z));
                    p.hurtMarked = true;
                }
            }
            if (t % 40 == 0) level.playSound(null, centre(), SoundEvents.PISTON_CONTRACT, SoundSource.HOSTILE, 3f, 0.3f);
        }
    }

    private void face(Vec3 at, float turn) {
        float want = (float) (Mth.atan2(at.z - getZ(), at.x - getX()) * Mth.RAD_TO_DEG) - 90;
        float yaw = Mth.approachDegrees(yBodyRot, want, turn);
        setYRot(yaw);
        yBodyRot = yaw;
        yHeadRot = Mth.approachDegrees(yHeadRot, want, 8);
    }

    private void walk(ServerLevel level, LivingEntity target, long now) {
        if (target == null) {
            Vec3 c = Vec3.atBottomCenterOf(centre());
            if (position().distanceTo(c) > 3) {
                face(c, Sovereign.turn(phase));
                setSpeed((float) (getAttributeValue(Attributes.MOVEMENT_SPEED) * Sovereign.walk(0)));
            }
            return;
        }
        face(target.position(), Sovereign.turn(phase));
        double d = Math.sqrt(Mth.square(target.getX() - getX()) + Mth.square(target.getZ() - getZ()));
        double reach = Sovereign.reach(getBbWidth());
        if (phase >= 2 && now >= listenReady) {
            listenReady = now + Sovereign.LISTEN_COOLDOWN;
            start(LISTEN, Sovereign.LISTEN);
            BlightSetPieces.listen(level, this, Vec3.atBottomCenterOf(centre()), radius + 6, Sovereign.LISTEN,
                    (float) Sovereign.strikeDamage(strain), aspect.colour);
            return;
        }
        if (phase >= 1 && now >= quakeReady) {
            quakeReady = now + Sovereign.QUAKE_COOLDOWN;
            start(QUAKE, Sovereign.QUAKE_REAR + Sovereign.QUAKE_GAP * (Sovereign.QUAKE_RINGS - 1) + 10);
            playSound(SoundEvents.RAVAGER_ROAR, 3f, 0.5f);
            return;
        }
        if (d <= reach) {
            Vec3 to = target.position().subtract(position()).normalize();
            double yaw = Math.toRadians(yBodyRot);
            double ahead = -Math.sin(yaw) * to.x + Math.cos(yaw) * to.z;
            if (now >= sweepReady && ahead > 0.6 && (now >= stompReady ? random.nextBoolean() : true)) {
                sweepReady = now + Sovereign.SWEEP_COOLDOWN;
                aim = target.position();
                start(SWEEP, Sovereign.SWEEP_CHARGE + 8);
                send(BlightStrikePacket.SWEEP, null, aim, Sovereign.SWEEP_CHARGE, (float) reach);
                playSound(SoundEvents.RAVAGER_ATTACK, 2f, 0.5f);
                return;
            }
            if (now >= stompReady) {
                stompReady = now + Sovereign.STOMP_COOLDOWN - phase * 8L;
                Vec3 at = target.position().add(target.getDeltaMovement().multiply(4, 0, 4));
                start(STOMP, Sovereign.STOMP_CHARGE + 6);
                BlightSetPieces.strike(level, this, at, Sovereign.STOMP_RADIUS, (float) Sovereign.stompDamage(strain), Sovereign.STOMP_CHARGE, aspect.colour);
                if (phase >= 1) stomps.add(new double[] {at.x, at.y, at.z, now + Sovereign.STOMP_CHARGE}); // rf724: it leaves a scar
                playSound(SoundEvents.RAVAGER_STEP, 3f, 0.4f);
                return;
            }
        }
        if (d > reach * 0.7) setSpeed((float) (getAttributeValue(Attributes.MOVEMENT_SPEED) * Sovereign.walk(phase)));
        if (horizontalCollision && level.dimension().equals(ModDimensions.POCKET)) smash(level);
    }

    /** Walking into its own hall's walls and pillars, it breaks through them (never the nodes or seals). */
    private void smash(ServerLevel level) {
        AABB box = getBoundingBox().move(getLookAngle().multiply(1, 0, 1).normalize().scale(0.6)).deflate(0.1, 0, 0.1).move(0, maxUpStep(), 0);
        int broke = 0;
        for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            BlockState s = level.getBlockState(p);
            if (!s.is(ModBlocks.BLIGHT_CHITIN.get()) && !s.is(ModBlocks.BLIGHT_COMB.get())) continue;
            // Only inside its hall (its pillars and ribs), never through the walls, floor or ceiling.
            BlockPos c = centre();
            if (p.getY() <= c.getY() - 1 || Math.hypot(p.getX() - c.getX(), p.getZ() - c.getZ()) > radius - 1.5) continue;
            level.destroyBlock(p, false, this);
            if (++broke >= 24) break;
        }
    }

    private void sweep(ServerLevel level, long now) {
        if (now != actStart + Sovereign.SWEEP_CHARGE || aim == null) return;
        double reach = Sovereign.reach(getBbWidth());
        Vec3 dir = aim.subtract(position()).multiply(1, 0, 1).normalize();
        double cos = Math.cos(Math.toRadians(Sovereign.SWEEP_ARC / 2));
        for (LivingEntity v : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(reach, 2, reach), v -> v != this && v.isAlive() && !com.jams.relicforge.blight.HiveMind.kin(v))) {
            if (v instanceof Player p && (p.isCreative() || p.isSpectator())) continue;
            Vec3 to = v.position().subtract(position());
            Vec3 flat = to.multiply(1, 0, 1);
            if (flat.length() > reach || flat.normalize().dot(dir) < cos || to.y > 2.5 || to.y < -1.5) continue;
            if (!v.onGround() && v.getY() > getY() + 0.5) continue; // jumped it
            if (v.hurt(damageSources().mobAttack(this), (float) Sovereign.sweepDamage(strain))) {
                Vec3 side = new Vec3(-dir.z, 0, dir.x);
                double s = side.dot(flat) >= 0 ? 1 : -1;
                v.setDeltaMovement(v.getDeltaMovement().add(side.x * s * 1.4 + dir.x * 0.4, 0.5, side.z * s * 1.4 + dir.z * 0.4));
                v.hurtMarked = true;
            }
        }
        playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 3f, 0.4f);
        playSound(SoundEvents.RAVAGER_ATTACK, 3f, 0.4f);
    }

    private void quake(ServerLevel level, long now) {
        long t = now - actStart - Sovereign.QUAKE_REAR;
        if (t < 0 || t % Sovereign.QUAKE_GAP != 0 || t / Sovereign.QUAKE_GAP >= Sovereign.QUAKE_RINGS) return;
        BlightSetPieces.wave(level, this, position(), Sovereign.QUAKE_SPEED, radius + 4, (float) Sovereign.quakeDamage(strain), aspect.colour);
        send(BlightStrikePacket.SPIKE, null, position(), 16, getBbWidth() * 0.7f);
    }

    /**
     * Whether its hall has stood empty long enough after a fight that it resets (as a Crucible does): it goes back to
     * the top of the phase it reached, its legs whole, this phase's heart nodes grown again, the creatures it called sent
     * back into the walls, and it walks home. Checked every second; true when it reset just now.
     */
    private boolean watchEmpty(ServerLevel level, long now) {
        if (!arena(level).isEmpty()) {
            emptySince = -1;
            return false;
        }
        called.removeIf(u -> {
            Entity e = level.getEntity(u);
            return e == null || !e.isAlive();
        });
        double top = Sovereign.phaseTop(phase);
        boolean fought = getHealth() < getMaxHealth() * top * 0.99 || legDamage > 0 || act() != WALK || !called.isEmpty();
        if (!fought) {
            emptySince = -1;
            return false;
        }
        if (emptySince < 0) emptySince = now;
        if (now - emptySince < Sovereign.RESET_AFTER) return false;
        emptySince = -1;
        reset(level, top);
        return true;
    }

    private void reset(ServerLevel level, double top) {
        BlightSetPieces.stopListening(this);
        piece = NO_PIECE;
        cracks.clear();
        lances.clear();
        lanceAt = -1;
        scars.clear();
        stomps.clear();
        strikers.clear(); // a fight given up owes no Regalia
        entityData.set(ACT, WALK);
        legDamage = 0;
        aim = null;
        setTarget(null);
        rescale();
        setHealth((float) (getMaxHealth() * top * 0.999)); // just under its phase's top, so it stays in that phase
        for (java.util.UUID u : called) {
            Entity e = level.getEntity(u);
            if (e != null && e.isAlive()) e.discard();
        }
        called.clear();
        growNodes(level, Sovereign.nodes(phase) - nodes.size());
        nodes(level);
        playSound(SoundEvents.SCULK_CATALYST_BLOOM, 3f, 0.4f);
    }

    /** It wakes as you come into its hall: it roars, and the first heart nodes grow in the walls. */
    public void awaken() {
        if (level() instanceof ServerLevel level) roar(level);
    }

    /** A phase turns: it roars, the walls grow new heart nodes, it calls the Hold, and it reckons its arena again. */
    private void roar(ServerLevel level) {
        BlightSetPieces.stopListening(this);
        start(ROAR, Sovereign.ROAR);
        rescale();
        voice.play(withHost(BlightVoices.SOVEREIGN_ROAR, "ambient"), 4f);
        send(BlightStrikePacket.SPIKE, null, position(), 20, getBbWidth());
        if (piece == SPLIT) piece(level, pieceAt + Sovereign.SPLIT_TELL); // a split already shown still bursts
        if (phase == 1) startSplit(level);
        else if (phase >= 2) startClose(level);
        // Heart nodes in the walls.
        growNodes(level, Sovereign.nodes(phase));
        nodes(level);
        // Its Hold's creatures, called out of the walls.
        if (adds.isEmpty()) return;
        Vec3 c = Vec3.atBottomCenterOf(centre());
        for (int i = 0; i < Sovereign.adds(phase, strain); i++) {
            double a = random.nextDouble() * Math.PI * 2, r = radius * (0.7 + random.nextDouble() * 0.2);
            BlockPos at = BlockPos.containing(c.x + Math.cos(a) * r, c.y, c.z + Math.sin(a) * r);
            if (!level.getBlockState(at).isAir() || !level.getBlockState(at.above()).isAir()) continue;
            Entity e = EntityType.byString(adds.get(random.nextInt(adds.size()))).map(t -> t.create(level)).orElse(null);
            if (!(e instanceof Mob mob) || !Blight.canTake(mob)) continue;
            mob.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, random.nextFloat() * 360, 0);
            mob.setPersistenceRequired();
            mob.getPersistentData().putBoolean(Holds.HELD, true);
            if (!level.addFreshEntity(mob)) continue;
            called.add(mob.getUUID());
            Blight.blight(mob, Math.max(0, strain - Sovereign.BONUS), aspect, hive);
            if (getTarget() != null) mob.setTarget(getTarget());
        }
    }

    /** Grows {@code count} more heart nodes in the walls (in the slots that have none). */
    private void growNodes(ServerLevel level, int count) {
        nodes.removeIf(p -> !level.getBlockState(p).is(ModBlocks.BLIGHT_KNOT.get()));
        List<BlockPos> free = new ArrayList<>();
        for (BlockPos s : slots) if (!nodes.contains(s)) free.add(s);
        java.util.Collections.shuffle(free, new java.util.Random(getUUID().getLeastSignificantBits() + phase));
        BlockState knot = ModBlocks.BLIGHT_KNOT.get().defaultBlockState().setValue(BlightBlocks.ASPECT, aspect.ordinal());
        for (int i = 0; i < count && i < free.size(); i++) {
            BlockPos p = free.get(i);
            level.setBlock(p, knot, 3);
            nodes.add(p);
            level.playSound(null, p, SoundEvents.SCULK_CATALYST_BLOOM, SoundSource.HOSTILE, 2f, 0.6f);
        }
    }

    /** Which of its nodes still stand; synced so its shield is drawn. */
    private void nodes(ServerLevel level) {
        nodes.removeIf(p -> !level.getBlockState(p).is(ModBlocks.BLIGHT_KNOT.get()));
        long[] live = nodes.stream().mapToLong(BlockPos::asLong).toArray();
        if (!java.util.Arrays.equals(live, entityData.get(NODES).getLongArray("N"))) {
            CompoundTag t = new CompoundTag();
            t.putLongArray("N", live);
            entityData.set(NODES, t);
            if (live.length == 0 && phase >= 0) playSound(SoundEvents.SCULK_SHRIEKER_BREAK, 3f, 0.4f);
        }
    }

    private void bar(ServerLevel level) {
        if (bar == null) {
            Component name = EntityType.byString(host()).map(EntityType::getDescription).orElse(Component.literal(host()));
            bar = new ServerBossEvent(Component.translatable("blight.relicforge.sovereign", name), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_6);
            bar.setDarkenScreen(true);
            bar.setCreateWorldFog(true);
        }
        bar.setProgress(Mth.clamp(getHealth() / getMaxHealth(), 0, 1));
        com.jams.relicforge.blight.BlightBossBars.tended(bar, this, radius * 2 + 16);
        if (tickCount % 10 != 0) return;
        List<ServerPlayer> in = arena(level);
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
        if (!(level() instanceof ServerLevel level)) return;
        if (bar != null) com.jams.relicforge.blight.BlightBossBars.done(bar);
        BlightSetPieces.stopListening(this);
        for (BlockPos p : nodes) if (level.getBlockState(p).is(ModBlocks.BLIGHT_KNOT.get())) level.removeBlock(p, false);
        voice.play(withHost(BlightVoices.SOVEREIGN_DEATH, "death"), 3f);
        regalia(level);
        Holds.dethroned(level, hive);
    }

    /**
     * Mid-game D1: its crown breaks, a piece of its Aspect's Regalia for each player who struck it, theirs alone to pick
     * up (CrewLoot.dropFor). Audit 2026-10-25 (P1): a striker who has fallen and respawned elsewhere, or logged out,
     * is handed theirs (party.Owed: now, or on their next login).
     */
    private void regalia(ServerLevel level) {
        net.minecraft.world.item.Item piece = com.jams.relicforge.registry.ModItems.REGALIA.get(aspect).get();
        for (java.util.UUID u : strikers) {
            net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(piece, com.jams.relicforge.core.blight.Regalia.PER_STRIKER);
            if (level.getPlayerByUUID(u) instanceof ServerPlayer p && !p.isSpectator()) com.jams.relicforge.party.CrewLoot.dropFor(p, this, stack);
            else com.jams.relicforge.party.Owed.give(level.getServer(), u, stack);
        }
        strikers.clear();
    }

    // --- its voice and drops ---------------------------------------------------------------------------------------

    /**
     * Its host's own sound for {@code what} (ambient, hurt, death), or null: kept as a quiet layer under its own voice
     * (Q37 A), so a Sovereign printed from a cow still has a low moo somewhere in it.
     */
    private SoundEvent hostSound(String what) {
        ResourceLocation id = ResourceLocation.tryParse(host());
        if (id == null) return null;
        return BuiltInRegistries.SOUND_EVENT.get(new ResourceLocation(id.getNamespace(), "entity." + id.getPath() + "." + what));
    }

    /** {@code cue} with its host's {@code what} under it, quietly and a beat late. */
    private MobVoice.Cue withHost(MobVoice.Cue cue, String what) {
        SoundEvent host = hostSound(what);
        if (host == null) return cue;
        MobVoice.Layer[] layers = java.util.Arrays.copyOf(cue.layers(), cue.layers().length + 1);
        layers[layers.length - 1] = MobVoice.l(host, 0.25f, 1.6f, 3);
        return MobVoice.cue(cue.say(), layers);
    }

    @Override
    public void playAmbientSound() {
        voice.play(withHost(BlightVoices.SOVEREIGN_AMBIENT, "ambient"), getSoundVolume());
    }

    @Override
    protected void playHurtSound(DamageSource source) {
        voice.play(withHost(BlightVoices.SOVEREIGN_HURT, "hurt"), getSoundVolume());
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
    protected void playStepSound(BlockPos pos, BlockState state) {
        voice.play(BlightVoices.SOVEREIGN_STEP, 1.5f);
    }

    @Override
    public float getVoicePitch() {
        return 0.45f + random.nextFloat() * 0.1f;
    }

    @Override
    protected float getSoundVolume() {
        return 3f;
    }

    @Override
    protected ResourceLocation getDefaultLootTable() {
        return EntityType.byString(host()).map(EntityType::getDefaultLootTable).orElse(super.getDefaultLootTable());
    }

    // --- saving --------------------------------------------------------------------------------------------------

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("Host", host());
        tag.putFloat("Size", size());
        tag.putInt("Strain", strain);
        tag.putString("Aspect", aspect.id());
        tag.putLong("Hive", hive);
        if (home != null) tag.putLong("Home", home.asLong());
        tag.putInt("Radius", radius);
        tag.putInt("Phase", phase);
        tag.putDouble("Pool", pool);
        tag.putLongArray("Strikers", strikers.stream().flatMapToLong(u -> java.util.stream.LongStream.of(u.getMostSignificantBits(), u.getLeastSignificantBits())).toArray());
        tag.putLongArray("Called", called.stream().flatMapToLong(u -> java.util.stream.LongStream.of(u.getMostSignificantBits(), u.getLeastSignificantBits())).toArray());
        tag.putLongArray("Slots", slots.stream().mapToLong(BlockPos::asLong).toArray());
        tag.putLongArray("Nodes", nodes.stream().mapToLong(BlockPos::asLong).toArray());
        ListTag l = new ListTag();
        for (String a : adds) l.add(StringTag.valueOf(a));
        tag.put("Adds", l);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(HOST, tag.getString("Host"));
        entityData.set(SIZE, tag.contains("Size") ? tag.getFloat("Size") : 4f);
        strain = tag.getInt("Strain");
        aspect = Aspect.byId(tag.getString("Aspect"));
        hive = tag.getLong("Hive");
        home = tag.contains("Home") ? BlockPos.of(tag.getLong("Home")) : null;
        radius = tag.contains("Radius") ? tag.getInt("Radius") : 24;
        phase = tag.getInt("Phase");
        if (tag.contains("Pool")) {
            pool = Math.max(1, tag.getDouble("Pool")); // as it was saved; rescaled for who is here within five seconds
        } else {
            double real = Sovereign.health(strain, 1);
            pool = real / Math.min(real, BlightHegemon.healthCap());
        }
        called.clear();
        long[] c = tag.getLongArray("Called");
        for (int i = 0; i + 1 < c.length; i += 2) called.add(new java.util.UUID(c[i], c[i + 1]));
        strikers.clear();
        long[] st = tag.getLongArray("Strikers");
        for (int i = 0; i + 1 < st.length; i += 2) strikers.add(new java.util.UUID(st[i], st[i + 1]));
        slots.clear();
        for (long p : tag.getLongArray("Slots")) slots.add(BlockPos.of(p));
        nodes.clear();
        for (long p : tag.getLongArray("Nodes")) nodes.add(BlockPos.of(p));
        adds.clear();
        for (Tag a : tag.getList("Adds", Tag.TAG_STRING)) adds.add(a.getAsString());
        refreshDimensions();
    }
}
