package com.jams.relicforge.entity.boss;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.facsimile.Mutant;
import com.jams.relicforge.core.fight.ControlShrug;
import com.jams.relicforge.core.fight.FightRead;
import com.jams.relicforge.effect.Summons;
import com.jams.relicforge.entity.DepartmentHead;
import com.jams.relicforge.flight.FlightService;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.stats.StatEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * rf485: a Department Head reading the fight (core.fight.FightRead; difficulty/build-aware-difficulty.md, D1-D8 all A).
 * Its stage lines hold a burst, and while its bar falls faster than its pace it plates up, hardens against what's
 * hurting it most and answers how it's being fought: it pulls fliers down, reels in whoever keeps out of reach, sweeps
 * summons away and shakes off control chains. Nothing is said: the plating shows as grey grit and clanks, the hardening
 * in the element's colour with a shield's thud, each answer has a tell on the floor first. When the fight ends (a kill,
 * or a reset) a line goes to the server log, so a playtest says which Heads and builds still run away with it.
 */
public final class HeadFight {
    /** Tell slots (the rooms number theirs from 10 up), and the rings under fliers (this plus their id). */
    static final int SLOT_COUNTER = 5, UNDER = Tells.ON * 2;
    /** Ticks from an answer's tell to its landing. */
    static final int TELL = 24;
    /** In reach: anyone further than this from it while it fights counts as keeping out of reach. */
    static final double REACH = 10;
    /** Air: this high off the ground (or flying, or gliding) counts as up. */
    static final int AIR_HEIGHT = 3;
    /** A sweep's reach and the share of a summon's max health it takes. */
    static final double SWEEP = 10, SWEEP_SHARE = 0.35;
    /** A pull down and a reel in: how hard. */
    static final double PULL_DOWN = 1.6, REEL = 2.2;

    private static final DustParticleOptions GRIT = new DustParticleOptions(new Vector3f(0.55f, 0.56f, 0.58f), 1.3f);

    private final DepartmentHead h;
    private FightRead read;
    @Nullable
    private FightRead.Tactic pending;
    private int pendingTicks;

    public HeadFight(DepartmentHead h) {
        this.h = h;
        this.read = new FightRead(FightRead.paceSeconds(h.sheet().health()), false);
    }

    public FightRead read() {
        return read;
    }

    /** Its share of max health gone. */
    private double lost() {
        return 1 - h.getHealth() / Math.max(1f, h.getMaxHealth());
    }

    public double pressure() {
        return read.pressure(h.level().getGameTime(), lost());
    }

    // --- blows ---------------------------------------------------------------------------------------------------

    /** The element a blow counts as for adaptation ("physical" for plain harm). */
    public static String element(DamageSource source) {
        String e = StatEffects.elementOf(source);
        return e.isEmpty() ? "physical" : e;
    }

    /** A blow on its way in (before armour): adaptation and plating take their share, with their tells. */
    public float take(ServerLevel sl, DamageSource source, float amount) {
        if (amount <= 0 || source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return amount;
        String element = element(source);
        FightRead.Blow b = read.take(sl.getGameTime(), element, amount, h.getMaxHealth());
        Vec3 at = h.position().add(0, h.getBbHeight() * 0.6, 0);
        if (b.resisted() > 0.5) {
            sl.sendParticles(dust(element, 1.4f), at.x, at.y, at.z, 8, h.getBbWidth() * 0.4, h.getBbHeight() * 0.25, h.getBbWidth() * 0.4, 0);
            sl.playSound(null, at.x, at.y, at.z, SoundEvents.SHIELD_BLOCK, SoundSource.HOSTILE, 0.8f, 0.7f + (float) read.adaptation() * 0.2f);
        }
        if (b.plated() > 0.5) {
            sl.sendParticles(GRIT, at.x, at.y, at.z, 6, h.getBbWidth() * 0.4, h.getBbHeight() * 0.3, h.getBbWidth() * 0.4, 0);
            sl.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 0.35f, 1.6f);
        }
        if (b.broke()) {
            sl.sendParticles(GRIT, at.x, at.y, at.z, 40, h.getBbWidth() * 0.6, h.getBbHeight() * 0.4, h.getBbWidth() * 0.6, 0.1);
            sl.playSound(null, at.x, at.y, at.z, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.HOSTILE, 1.2f, 1.3f);
            sl.playSound(null, at.x, at.y, at.z, SoundEvents.ITEM_BREAK, SoundSource.HOSTILE, 1.2f, 0.6f);
        }
        return (float) b.amount();
    }

    /**
     * After a blow took its health from {@code before}: held on its next stage line (D3A), the overflow noted. True if a
     * line held.
     */
    public boolean gate(float before) {
        double floor = FightRead.gateFloor(h.getMaxHealth(), h.stage(), h.mutating(), Mutant.THRESHOLDS);
        double after = h.getHealth();
        double held = FightRead.gate(before, after, floor);
        if (held <= after) return false;
        read.gated(held - after);
        h.setHealth((float) held);
        return true;
    }

    // --- every tick ----------------------------------------------------------------------------------------------

    /** From its aiStep while it's up (not rising): a second's reading, and an answer told or landing. */
    public void tick(ServerLevel sl, boolean free) {
        long now = sl.getGameTime();
        if (pending != null) {
            if (--pendingTicks <= 0) {
                land(sl, pending);
                pending = null;
            } else {
                h.getNavigation().stop();
                if (pendingTicks % 4 == 0) tellTick(sl, pending);
            }
        }
        if (h.tickCount % 20 != 0 || !read.started()) return;
        List<ServerPlayer> in = fighters(sl);
        boolean air = false, range = false;
        for (ServerPlayer p : in) {
            air |= up(sl, p);
            range |= p.distanceTo(h) > REACH;
        }
        read.sample(air, range, !summons(sl).isEmpty());
        read.second(now, lost());
        double pressure = pressure();
        // The plating and hardening show while it holds them.
        Vec3 at = h.position().add(0, h.getBbHeight() * 0.5, 0);
        if (read.plating() > 0.02) {
            sl.sendParticles(GRIT, at.x, at.y, at.z, 3 + (int) (read.plating() * 40), h.getBbWidth() * 0.45, h.getBbHeight() * 0.35,
                    h.getBbWidth() * 0.45, 0);
        }
        if (!read.adapted().isEmpty() && read.adaptation() > 0.2) {
            double r = Math.max(0.6, h.getBbWidth() * 0.55);
            for (int i = 0; i < 6; i++) {
                double a = h.tickCount * 0.07 + i * Math.PI / 3;
                sl.sendParticles(dust(read.adapted(), 1.1f), h.getX() + Math.cos(a) * r, h.getY() + h.getBbHeight() * (0.2 + 0.1 * i),
                        h.getZ() + Math.sin(a) * r, 1, 0, 0, 0, 0);
            }
        }
        if (pending == null && free && !in.isEmpty()) {
            FightRead.Tactic t = read.counter(now, pressure);
            if (t != null) tell(sl, t);
        }
    }

    /** Players fighting it: alive, in survival, in its room. */
    private List<ServerPlayer> fighters(ServerLevel sl) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : sl.players()) {
            if (p.isAlive() && !p.isSpectator() && !p.isCreative() && h.inRoom(p, 2)) out.add(p);
        }
        return out;
    }

    /** Up off the ground: flying, gliding, or {@link #AIR_HEIGHT} blocks over the floor. */
    private static boolean up(ServerLevel sl, Player p) {
        if (p.onGround() || p.isInWater() || p.onClimbable() || p.isPassenger()) return false;
        if (p.isFallFlying() || p.getAbilities().flying || SpatialCore.get(p).map(SpatialCore::flying).orElse(false)) return true;
        BlockPos at = p.blockPosition();
        for (int d = 1; d <= AIR_HEIGHT; d++) if (!sl.getBlockState(at.below(d)).getCollisionShape(sl, at.below(d)).isEmpty()) return false;
        return true;
    }

    /** The creatures players have called up in its room: summons, tamed beasts, thralls. */
    private List<LivingEntity> summons(ServerLevel sl) {
        AABB box = h.getBoundingBox().inflate(SWEEP);
        List<LivingEntity> out = new ArrayList<>();
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box)) {
            if (e instanceof Player || e == h || !e.isAlive() || h.spares(e)) continue;
            UUID owner = Summons.ownerOf(e);
            if (owner == null && e instanceof OwnableEntity o) owner = o.getOwnerUUID();
            if (owner != null && sl.getPlayerByUUID(owner) != null) out.add(e);
        }
        return out;
    }

    // --- answers -------------------------------------------------------------------------------------------------

    private void tell(ServerLevel sl, FightRead.Tactic t) {
        pending = t;
        pendingTicks = TELL;
        h.getNavigation().stop();
        switch (t) {
            case AIR -> {
                for (ServerPlayer p : fighters(sl)) if (up(sl, p)) Tells.ringOn(h, UNDER + p.getId(), p, Double.NaN, 1.6, 0x9AA3AD, TELL);
                sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.HOSTILE, 1.2f, 0.8f);
            }
            case RANGE -> {
                LivingEntity far = farthest(sl);
                if (far != null) Tells.tether(h, far, Tells.ROPE, 0xC9B27A, TELL);
                sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.HOSTILE, 1.4f, 0.5f);
            }
            case SUMMONS -> {
                Tells.ring(h, SLOT_COUNTER, h.position(), SWEEP, 0xD9D2C3, TELL);
                sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 1.4f, 0.5f);
            }
        }
    }

    private void tellTick(ServerLevel sl, FightRead.Tactic t) {
        if (t == FightRead.Tactic.AIR) {
            for (ServerPlayer p : fighters(sl)) {
                if (!up(sl, p)) continue;
                sl.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY() - 1.5, p.getZ(), 4, 0.4, 0.6, 0.4, 0.02);
            }
        } else if (t == FightRead.Tactic.SUMMONS) {
            sl.sendParticles(ParticleTypes.SWEEP_ATTACK, h.getX(), h.getY() + 1, h.getZ(), 2, 1.5, 0.2, 1.5, 0);
        }
    }

    @Nullable
    private ServerPlayer farthest(ServerLevel sl) {
        ServerPlayer best = null;
        for (ServerPlayer p : fighters(sl)) if (p.distanceTo(h) > REACH && (best == null || p.distanceTo(h) > best.distanceTo(h))) best = p;
        return best;
    }

    private void land(ServerLevel sl, FightRead.Tactic t) {
        switch (t) {
            case AIR -> {
                for (ServerPlayer p : fighters(sl)) {
                    if (!up(sl, p)) continue;
                    SpatialCore.get(p).ifPresent(c -> FlightService.stop(p, c));
                    if (p.isFallFlying()) p.stopFallFlying();
                    if (p.getAbilities().flying && !p.isCreative()) {
                        p.getAbilities().flying = false;
                        p.onUpdateAbilities();
                    }
                    Vec3 v = p.getDeltaMovement();
                    p.setDeltaMovement(v.x * 0.3, -PULL_DOWN, v.z * 0.3);
                    p.hurtMarked = true;
                    Tells.ringOn(h, UNDER + p.getId(), p, Double.NaN, 0, 0, 0);
                }
                sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 1.0f, 0.7f);
            }
            case RANGE -> {
                ServerPlayer p = farthest(sl);
                if (p != null) {
                    Vec3 to = h.position().subtract(p.position());
                    double d = to.length();
                    Vec3 pull = to.normalize().scale(Math.min(REEL, d * 0.12)).add(0, 0.4, 0);
                    p.setDeltaMovement(pull);
                    p.hurtMarked = true;
                    sl.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.HOSTILE, 1.4f, 0.5f);
                }
            }
            case SUMMONS -> {
                for (LivingEntity e : summons(sl)) {
                    e.hurt(h.damageSources().mobAttack(h), Math.max(4f, e.getMaxHealth() * (float) SWEEP_SHARE));
                    Vec3 away = e.position().subtract(h.position()).normalize().scale(0.8);
                    e.push(away.x, 0.3, away.z);
                }
                sl.sendParticles(ParticleTypes.SWEEP_ATTACK, h.getX(), h.getY() + 1, h.getZ(), 16, SWEEP * 0.5, 0.2, SWEEP * 0.5, 0);
                sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 1.8f, 0.6f);
            }
        }
    }

    /** Whether an answer is being told (its room moves wait). */
    public boolean busy() {
        return pending != null;
    }

    // --- control -------------------------------------------------------------------------------------------------

    /** A fresh control effect about to land on it: false to keep it off (and the shrug's tell when it shakes free). */
    public boolean letHold(ServerLevel sl, MobEffect effect) {
        ControlShrug.Answer a = read.hold(sl.getGameTime(), pressure());
        if (a == ControlShrug.Answer.LAND) return true;
        if (a == ControlShrug.Answer.SHRUG) {
            List<MobEffect> off = new ArrayList<>();
            for (MobEffectInstance i : h.getActiveEffects()) if (i.getEffect().getCategory() == MobEffectCategory.HARMFUL) off.add(i.getEffect());
            for (MobEffect e : off) h.removeEffect(e);
            sl.sendParticles(ParticleTypes.POOF, h.getX(), h.getY() + h.getBbHeight() * 0.5, h.getZ(), 20, h.getBbWidth() * 0.5,
                    h.getBbHeight() * 0.4, h.getBbWidth() * 0.5, 0.05);
            sl.playSound(null, h.getX(), h.getY(), h.getZ(), SoundEvents.IRON_GOLEM_REPAIR, SoundSource.HOSTILE, 1.4f, 0.6f);
        }
        return false;
    }

    // --- the writ (D7A) ------------------------------------------------------------------------------------------

    /** Files a Formal Complaint on it: only before the fight starts. */
    public boolean file() {
        return read.file();
    }

    public boolean writ() {
        return read.writ();
    }

    // --- the end of a fight --------------------------------------------------------------------------------------

    /** A fight ended ("let go", "reset"): its line in the server log, then (on a reset) it forgets it. */
    public void end(ServerLevel sl, String outcome, Map<UUID, Float> damage) {
        if (!read.started()) return;
        StringBuilder who = new StringBuilder();
        for (Map.Entry<UUID, Float> e : damage.entrySet()) {
            ServerPlayer p = (ServerPlayer) sl.getPlayerByUUID(e.getKey());
            if (who.length() > 0) who.append(", ");
            who.append(p != null ? p.getGameProfile().getName() : e.getKey().toString().substring(0, 8)).append(' ').append(Math.round(e.getValue()));
        }
        RelicForge.LOGGER.info("[fight] {} ({}, {} hp): {}; by player [{}]", h.titleText(), h.sheet().level(), Math.round(h.getMaxHealth()),
                read.report(sl.getGameTime(), outcome), who);
        if (!"let go".equals(outcome)) {
            boolean writ = read.writ();
            read.reset();
            if (writ) read.file();
            pending = null;
        }
    }

    // --- saving --------------------------------------------------------------------------------------------------

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        for (Map.Entry<String, Double> e : read.numbers().entrySet()) t.putDouble(e.getKey(), e.getValue());
        t.putString("adapted", read.adapted());
        return t;
    }

    public void load(CompoundTag t) {
        if (t.isEmpty()) return;
        Map<String, Double> m = new LinkedHashMap<>();
        for (String k : t.getAllKeys()) if (!"adapted".equals(k)) m.put(k, t.getDouble(k));
        read = FightRead.load(FightRead.paceSeconds(h.sheet().health()), m, t.getString("adapted"));
    }

    // --- looks ---------------------------------------------------------------------------------------------------

    /** Its colour as dust ("physical": a dull steel). */
    public static DustParticleOptions dust(String element, float size) {
        int c = "physical".equals(element) ? 0xA8A49C : ElementBook.color(element);
        return new DustParticleOptions(new Vector3f(((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f), size);
    }
}
