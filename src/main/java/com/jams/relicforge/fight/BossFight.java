package com.jams.relicforge.fight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.cast.Visuals;
import com.jams.relicforge.core.element.ElementBook;
import com.jams.relicforge.core.fight.ControlShrug;
import com.jams.relicforge.core.fight.FightRead;
import com.jams.relicforge.core.visual.PowerCue;
import com.jams.relicforge.effect.Summons;
import com.jams.relicforge.flight.FlightService;
import com.jams.relicforge.grove.GrovePlant;
import com.jams.relicforge.spatial.SpatialCore;
import com.jams.relicforge.stats.StatEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * rf489: one boss reading the fight it's in (core.fight.FightRead; difficulty/build-aware-difficulty.md, D1-D8 all A),
 * whichever boss it is: a Department Head, a Mutant, the Leviathan, a Hegemon or Sovereign, a Hive Lord, an Annex
 * Construct, the Archivist's guardians, its Heart and its near parts ({@link BossFights#profile}). rf485's HeadFight,
 * made general. Its stage lines hold a burst; while its bar falls faster than its pace it plates up, hardens against
 * what's hurting it most and answers how it's fought (fliers pulled down, kiters reeled in, summons swept away,
 * control chains shaken off). Every moment is a FIGHT_* cue (client.vfx.FightVfx, Lodestone); nothing is said. Kept in
 * the boss's persistent data, so it survives a reload; a line goes to the server log when the fight ends.
 */
public final class BossFight {
    /** Ticks from an answer's tell to its landing. */
    static final int TELL = 24;
    /** Air: this high off the ground (or flying, or gliding) counts as up. */
    static final int AIR_HEIGHT = 3;
    /** A sweep's reach past its body, and the share of a summon's max health it takes. */
    static final double SWEEP = 8, SWEEP_SHARE = 0.35;
    /** A pull down and a reel in: how hard. */
    static final double PULL_DOWN = 1.6, REEL = 2.2;
    /**
     * rf502 (Jams 2026-10-23: Grove far too strong in boss fights): a Grove plant in its way is trampled for this share
     * of its health a second; a plant is weeded out this often (ticks) while it's behind pace, from this far.
     */
    static final double TRAMPLE_SHARE = 0.25, WEED_REACH = 16;
    static final int WEED_EVERY = 160;
    /** Its steel and its line's white, for the colour cues. */
    static final int STEEL = 0xB9C2CC, LINE = 0xF2EEE4;
    /** rf511: its phase ward's pale blue. */
    static final int WARD = 0x9FD8FF;
    /** rf511: ticks between two ward-turned-a-blow cues. */
    static final int WARD_HIT_EVERY = 6;

    /** In its persistent data. */
    static final String TAG = "relicforge_fight";

    final LivingEntity boss;
    final BossFights.Profile profile;
    private FightRead read;
    @Nullable
    private FightRead.Tactic pending;
    private int pendingTicks;
    /** Ticks with nobody fighting it since the fight began. */
    private int alone;
    /** Ticks until it may weed out another Grove plant. */
    private int weedRest = WEED_EVERY / 2;
    /** Game time of its last ward-turned-a-blow cue. */
    private long wardHit;
    /** Where its knots were left (a boss whose knots stay put), or null: they circle it. */
    @Nullable
    private Vec3 knotsAt;

    BossFight(LivingEntity boss, BossFights.Profile profile) {
        this.boss = boss;
        this.profile = profile;
        CompoundTag t = boss.getPersistentData().getCompound(TAG);
        if (t.isEmpty()) {
            read = new FightRead(pace(), false);
        } else {
            Map<String, Double> m = new LinkedHashMap<>();
            for (String k : t.getAllKeys()) if (!"adapted".equals(k)) m.put(k, t.getDouble(k));
            read = FightRead.load(pace(), m, t.getString("adapted"));
        }
    }

    private double pace() {
        double host = boss instanceof FightHost h ? h.paceSeconds() : Double.NaN;
        return !Double.isNaN(host) ? host : profile.paceSeconds() > 0 ? profile.paceSeconds() : FightRead.paceSeconds(boss.getMaxHealth());
    }

    public FightRead read() {
        return read;
    }

    private double lost() {
        return 1 - boss.getHealth() / Math.max(1f, boss.getMaxHealth());
    }

    public double pressure() {
        return read.pressure(boss.level().getGameTime(), lost());
    }

    private Vec3 middle() {
        return boss.position().add(0, boss.getBbHeight() * 0.5, 0);
    }

    private float width() {
        return Math.min(6f, boss.getBbWidth());
    }

    // --- blows ---------------------------------------------------------------------------------------------------

    /** The element a blow counts as ("physical" for plain harm). */
    public static String element(DamageSource source) {
        String e = StatEffects.elementOf(source);
        return e.isEmpty() ? "physical" : e;
    }

    /** Its colour for the cues ("physical": a dull steel). */
    public static int colour(String element) {
        return "physical".equals(element) ? 0xA8A49C : ElementBook.color(element) & 0xFFFFFF;
    }

    /** A blow on its way in (LivingHurtEvent): its hardening and plating take their share, each with its cue. */
    float take(ServerLevel sl, DamageSource source, float amount) {
        if (amount <= 0) return amount;
        if (!read.started()) {
            // Polish audit P8 (F29): a party meets more of it.
            party(sl);
            // rf491: a Department Head's fight starting files any Formal Complaint its fighters carry (P8: the Leviathan's too).
            if (boss instanceof com.jams.relicforge.entity.DepartmentHead h) h.fileComplaint(sl, source);
            else if (boss instanceof com.jams.relicforge.entity.Leviathan l) l.fileComplaint(sl, source);
        }
        String element = element(source);
        FightRead.Blow b = read.take(sl.getGameTime(), element, amount, boss.getMaxHealth());
        Vec3 from = source.getSourcePosition() != null ? source.getSourcePosition()
                : source.getEntity() != null ? source.getEntity().getEyePosition() : middle().add(0, 1, 0);
        if (b.resisted() > 0.5) Visuals.tinted(sl, colour(element), PowerCue.FIGHT_RESIST, middle(), from, width(), 0);
        if (b.broke()) Visuals.tinted(sl, STEEL, PowerCue.FIGHT_PLATE_BREAK, middle(), boss.position(), width(), 0);
        else if (b.plated() > 0.5) Visuals.tinted(sl, STEEL, PowerCue.FIGHT_PLATE_HIT, middle(), from, width(), 0);
        return (float) b.amount();
    }

    // --- phase wards (rf511) -------------------------------------------------------------------------------------

    /** Whether {@code boss}'s phase ward is up (read from its saved fight, so a knot can ask after a reload). */
    public static boolean warded(LivingEntity boss) {
        return boss.getPersistentData().getCompound(TAG).getDouble("warded") > 0;
    }

    /** A blow on its ward (LivingAttackEvent): turned, its cue now and then. */
    void turn(ServerLevel sl, DamageSource source) {
        long now = sl.getGameTime();
        if (now - wardHit < WARD_HIT_EVERY) return;
        wardHit = now;
        Vec3 from = source.getSourcePosition() != null ? source.getSourcePosition()
                : source.getEntity() != null ? source.getEntity().getEyePosition() : middle().add(0, 1, 0);
        Visuals.tinted(sl, WARD, PowerCue.FIGHT_WARD_HIT, middle(), from, width(), 0);
    }

    /** Stopped on a stage line: it wards itself and calls its knots up round it, more for more fighters. */
    private void raise(ServerLevel sl) {
        int n = read.knots(Math.max(1, fighters(sl).size()));
        double health = FightRead.knotHealth(boss.getMaxHealth());
        BlockState look = knotLook();
        knotsAt = knotsStay() ? boss.position() : null;
        // Nether/End step 8: the Keeper of the Knot hauls on a Strand instead, and its three knots hold the tear.
        if (boss instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon d && com.jams.relicforge.interstice.KnotPulls.keeper(d)) {
            Vec3 tear = com.jams.relicforge.interstice.KnotPulls.open(sl, d, fighters(sl));
            if (tear != null) {
                n = com.jams.relicforge.core.interstice.KnotPull.KNOTS + (read.writ() ? 1 : 0);
                knotsAt = tear;
                look = com.jams.relicforge.interstice.KnotPulls.look(d);
            }
        }
        for (int i = 0; i < n; i++) {
            WardKnot k = com.jams.relicforge.registry.ModEntities.WARD_KNOT.get().create(sl);
            if (k == null) continue;
            k.bind(boss, i, n, health, look, knotsAt);
            sl.addFreshEntity(k);
        }
        Visuals.tinted(sl, WARD, PowerCue.FIGHT_WARD, middle(), boss.position(), width(), 1);
        com.jams.relicforge.gore.BossParts.wardRaised(boss);
        save();
    }

    /** Once a second while warded: each knot mends it; none left, the ward breaks. */
    private void hold(ServerLevel sl) {
        List<WardKnot> knots = knots(sl);
        // Knots left behind in chunks that have gone to sleep still hold it (it isn't mended by them meanwhile).
        if (knots.isEmpty() && knotsAt != null && !sl.isLoaded(net.minecraft.core.BlockPos.containing(knotsAt))) return;
        if (knots.isEmpty()) {
            read.unward();
            if (boss instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon d) com.jams.relicforge.interstice.KnotPulls.closed(sl, d);
            Visuals.tinted(sl, WARD, PowerCue.FIGHT_WARD_BREAK, middle(), boss.position(), width(), 0);
            // Gore: an arena boss opens up, and the part it was hurt most in breaks (gore.BossParts).
            com.jams.relicforge.gore.BossParts.wardBroke(boss);
            save();
            return;
        }
        boss.heal((float) (knots.size() * FightRead.KNOT_MEND * boss.getMaxHealth()));
        for (WardKnot k : knots) Visuals.tinted(sl, WARD, PowerCue.FIGHT_KNOT, k.position().add(0, k.getBbHeight() * 0.5, 0), middle(), 1, 0);
        Visuals.tinted(sl, WARD, PowerCue.FIGHT_WARD, middle(), boss.position(), width(), 0);
    }

    private List<WardKnot> knots(ServerLevel sl) {
        List<WardKnot> out = new ArrayList<>();
        // (Anywhere loaded: a boss that swims off leaves its knots where they were called up.)
        for (WardKnot k : sl.getEntities(com.jams.relicforge.registry.ModEntities.WARD_KNOT.get(), k -> k.isAlive() && k.holds(boss))) out.add(k);
        return out;
    }

    /** Its knots go (the fight's over). */
    private void clearKnots(ServerLevel sl) {
        for (WardKnot k : knots(sl)) k.discard();
        read.unward();
    }

    /**
     * Whether its knots stay where its ward went up instead of circling it (rf515, Jams: the Leviathan bolts for its
     * Sump at a stage line, far quicker than anyone swims, so knots riding along were out of a melee build's reach).
     */
    private boolean knotsStay() {
        return "leviathan".equals(profile.kind());
    }

    /** What its knots are made of: its own stuff. */
    private BlockState knotLook() {
        return switch (profile.kind()) {
            case "leviathan" -> Blocks.SEA_LANTERN.defaultBlockState();
            case "hegemon", "sovereign" -> Blocks.SCULK_CATALYST.defaultBlockState();
            case "archivist guardian" -> Blocks.CHISELED_QUARTZ_BLOCK.defaultBlockState();
            default -> Blocks.CRYING_OBSIDIAN.defaultBlockState();
        };
    }

    /** The damage about to come off its health (LivingDamageEvent): held on its next stage line. */
    float gate(ServerLevel sl, float amount) {
        if (amount <= 0 || !profile.lines()) return amount;
        if (read.warded()) return 0;
        double health = boss.getHealth(), max = boss.getMaxHealth();
        double host = boss instanceof FightHost h ? h.fightFloor() : Double.NaN;
        boolean shared = Double.isNaN(host);
        double floor = shared ? read.lineFloor(max, sl.getGameTime()) : host;
        if (floor < 0 || health - amount >= floor) return amount;
        float allowed = (float) Math.max(0, health - floor);
        read.gated(amount - allowed);
        boolean fresh = shared ? read.lineHeld(sl.getGameTime()) : allowed > 0;
        if (fresh) Visuals.tinted(sl, LINE, PowerCue.FIGHT_LINE, middle(), boss.position(), width(), 0);
        if (read.ward(floor, max)) raise(sl);
        return allowed;
    }

    // --- every tick ----------------------------------------------------------------------------------------------

    void tick(ServerLevel sl) {
        long now = sl.getGameTime();
        if (pending != null) {
            if (--pendingTicks <= 0) {
                land(sl, pending);
                pending = null;
            } else if (boss instanceof Mob m) {
                m.getNavigation().stop();
            }
        }
        if (weedRest > 0) weedRest--;
        if (boss.tickCount % 20 != 0 || !read.started()) return;
        if (read.warded()) hold(sl);
        List<ServerPlayer> in = fighters(sl);
        if (in.isEmpty()) {
            alone += 20;
            if (alone >= BossFights.LEFT_AFTER) end(sl, "left", Map.of());
            return;
        }
        alone = 0;
        boolean air = false, range = false;
        double reach = reach();
        for (ServerPlayer p : in) {
            air |= up(sl, p);
            range |= p.distanceTo(boss) > reach;
        }
        List<GrovePlant> plants = plants(sl, SWEEP);
        read.sample(air, range, !summons(sl).isEmpty() || !plants.isEmpty());
        read.second(now, lost());
        double pressure = pressure();
        trample(sl);
        if (pressure > 0 && weedRest <= 0 && weed(sl)) weedRest = WEED_EVERY;
        if (read.plating() > 0.005) {
            Visuals.tinted(sl, STEEL, PowerCue.FIGHT_PLATE, middle(), boss.position(), width(), (int) Math.round(read.plating() * 20));
        }
        if (!read.adapted().isEmpty() && read.adaptation() > 0.15) {
            Visuals.tinted(sl, colour(read.adapted()), PowerCue.FIGHT_ADAPT, middle(), boss.position(), width(),
                    (int) Math.round(read.adaptation() * 10));
        }
        if (pending == null && (!(boss instanceof FightHost h) || h.freeToAnswer())) {
            FightRead.Tactic t = read.counter(now, pressure);
            if (t != null && profile.answers().contains(t)) tell(sl, t);
        }
        save();
    }

    /** Past this, a fighter counts as keeping out of its reach. */
    private double reach() {
        return Math.max(10, boss.getBbWidth() + 8);
    }

    /** Players fighting it: alive, in survival, near it (and in its room, for one that has one). */
    List<ServerPlayer> fighters(ServerLevel sl) {
        double r = profile.range() + boss.getBbWidth();
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : sl.players()) {
            if (!p.isAlive() || p.isSpectator() || p.isCreative() || p.distanceToSqr(boss) > r * r) continue;
            if (boss instanceof FightHost h && !h.fighting(p)) continue;
            out.add(p);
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

    /** What players have called up near it: summons, tamed beasts, thralls. */
    private List<LivingEntity> summons(ServerLevel sl) {
        AABB box = boss.getBoundingBox().inflate(SWEEP);
        List<LivingEntity> out = new ArrayList<>();
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box)) {
            if (e instanceof Player || e == boss || !e.isAlive() || BossFights.reads(e) || e.isAlliedTo(boss)) continue;
            UUID owner = Summons.ownerOf(e);
            if (owner == null && e instanceof OwnableEntity o) owner = o.getOwnerUUID();
            if (owner != null && sl.getPlayerByUUID(owner) != null) out.add(e);
        }
        return out;
    }

    /** Working Grove plants of players' near it (rf502: a garden is fought like summons, not ignored). */
    private List<GrovePlant> plants(ServerLevel sl, double reach) {
        List<GrovePlant> out = new ArrayList<>();
        for (GrovePlant p : sl.getEntitiesOfClass(GrovePlant.class, boss.getBoundingBox().inflate(reach))) {
            if (!p.isRemoved() && p.working() && p.owner() != null && sl.getPlayerByUUID(p.owner()) != null) out.add(p);
        }
        return out;
    }

    /** Plants it walks into are trampled. */
    private void trample(ServerLevel sl) {
        for (GrovePlant p : sl.getEntitiesOfClass(GrovePlant.class, boss.getBoundingBox().inflate(1.0))) {
            if (!p.isRemoved() && p.owner() != null) p.hurt(boss.damageSources().mobAttack(boss), (float) Math.max(2, p.maxHealth() * TRAMPLE_SHARE));
        }
    }

    /** Behind pace, it tears the nearest of a garden's plants out by the roots (never a World Tree). */
    private boolean weed(ServerLevel sl) {
        GrovePlant best = null;
        for (GrovePlant p : plants(sl, WEED_REACH)) {
            if (p.tree()) continue;
            if (best == null || p.distanceToSqr(boss) < best.distanceToSqr(boss)) best = p;
        }
        if (best == null) return false;
        Visuals.tinted(sl, 0, PowerCue.FIGHT_SWEEP, best.position(), best.position(), 1.5f, 1);
        best.weeded();
        return true;
    }

    /** One of its blows landed on {@code at}: Grove plants right beside it take the blow too. */
    void splash(ServerLevel sl, LivingEntity at, float amount) {
        for (GrovePlant p : sl.getEntitiesOfClass(GrovePlant.class, at.getBoundingBox().inflate(SPLASH))) {
            if (!p.isRemoved() && p.owner() != null) p.hurt(boss.damageSources().mobAttack(boss), amount);
        }
    }

    /** How close to what it hits a plant must stand to take the blow too. */
    static final double SPLASH = 2.5;

    // --- answers -------------------------------------------------------------------------------------------------

    private void tell(ServerLevel sl, FightRead.Tactic t) {
        pending = t;
        pendingTicks = TELL;
        if (boss instanceof Mob m) m.getNavigation().stop();
        switch (t) {
            case AIR -> {
                for (ServerPlayer p : fighters(sl)) if (up(sl, p)) Visuals.tinted(sl, 0, PowerCue.FIGHT_GROUND, p.position(), p.position(), 0, 0);
            }
            case RANGE -> {
                ServerPlayer far = farthest(sl);
                if (far != null) Visuals.tinted(sl, 0, PowerCue.FIGHT_REEL, middle(), far.position().add(0, 1, 0), 0, 0);
            }
            case SUMMONS -> Visuals.tinted(sl, 0, PowerCue.FIGHT_SWEEP, boss.position(), boss.position(), (float) (SWEEP + boss.getBbWidth() * 0.5), 0);
        }
    }

    @Nullable
    private ServerPlayer farthest(ServerLevel sl) {
        double reach = reach();
        ServerPlayer best = null;
        for (ServerPlayer p : fighters(sl)) if (p.distanceTo(boss) > reach && (best == null || p.distanceTo(boss) > best.distanceTo(boss))) best = p;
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
                    Visuals.tinted(sl, 0, PowerCue.FIGHT_GROUND, p.position(), p.position(), 0, 1);
                }
            }
            case RANGE -> {
                ServerPlayer p = farthest(sl);
                if (p != null) {
                    Vec3 to = boss.position().subtract(p.position());
                    p.setDeltaMovement(to.normalize().scale(Math.min(REEL, to.length() * 0.12)).add(0, 0.4, 0));
                    p.hurtMarked = true;
                    Visuals.tinted(sl, 0, PowerCue.FIGHT_REEL, middle(), p.position().add(0, 1, 0), 0, 1);
                }
            }
            case SUMMONS -> {
                for (LivingEntity e : summons(sl)) {
                    e.hurt(boss.damageSources().mobAttack(boss), Math.max(4f, e.getMaxHealth() * (float) SWEEP_SHARE));
                    Vec3 away = e.position().subtract(boss.position()).normalize().scale(0.8);
                    e.push(away.x, 0.3, away.z);
                }
                for (GrovePlant p : plants(sl, SWEEP)) p.hurt(boss.damageSources().mobAttack(boss), (float) Math.max(4, p.maxHealth() * SWEEP_SHARE));
                Visuals.tinted(sl, 0, PowerCue.FIGHT_SWEEP, boss.position(), boss.position(), (float) (SWEEP + boss.getBbWidth() * 0.5), 1);
            }
        }
    }

    /** Whether an answer is being told (a Department Head's room moves wait for it). */
    public boolean busy() {
        return pending != null;
    }

    // --- control -------------------------------------------------------------------------------------------------

    /** A fresh control effect about to land on it: false to keep it off. */
    boolean letHold(ServerLevel sl, MobEffect effect) {
        ControlShrug.Answer a = read.hold(sl.getGameTime(), pressure());
        if (a == ControlShrug.Answer.LAND) return true;
        if (a == ControlShrug.Answer.SHRUG) {
            List<MobEffect> off = new ArrayList<>();
            for (MobEffectInstance i : boss.getActiveEffects()) if (i.getEffect().getCategory() == MobEffectCategory.HARMFUL) off.add(i.getEffect());
            for (MobEffect e : off) boss.removeEffect(e);
            Visuals.tinted(sl, 0, PowerCue.FIGHT_SHRUG, middle(), boss.position(), width(), 0);
        }
        return false;
    }

    // --- the writ (D7A) ------------------------------------------------------------------------------------------

    public boolean file() {
        boolean ok = read.file();
        if (ok) save();
        return ok;
    }

    public boolean writ() {
        return read.writ();
    }

    // --- a party (P8) ---------------------------------------------------------------------------------------------

    /** Its party-health modifier's id. */
    static final UUID PARTY = UUID.fromString("5f0d6c1e-8a3b-4e7c-9b51-2d7e4a0c9f18");

    /** A lair boss's fight starting: its health scaled for the players in its room (core.fight.PartyHealth), its bar kept where it was. */
    private void party(ServerLevel sl) {
        if (!(boss instanceof com.jams.relicforge.backrooms.LairBoss lair)) return;
        int n = 0;
        for (ServerPlayer p : sl.players()) if (p.isAlive() && !p.isSpectator() && !p.isCreative() && lair.inRoom(p, 2)) n++;
        scale(com.jams.relicforge.core.fight.PartyHealth.multiplier(n));
    }

    /** Its max health times {@code mult} (1: as its sheet says), keeping the share of its bar it has. */
    private void scale(double mult) {
        var max = boss.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
        if (max == null) return;
        float share = boss.getHealth() / Math.max(1f, boss.getMaxHealth());
        boolean had = max.getModifier(PARTY) != null;
        if (!had && mult <= 1) return;
        max.removeModifier(PARTY);
        if (mult > 1) max.addPermanentModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(PARTY, "relicforge party",
                mult - 1, net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.MULTIPLY_TOTAL));
        boss.setHealth(Math.max(1f, share * boss.getMaxHealth()));
    }

    // --- the end of a fight --------------------------------------------------------------------------------------

    /** A fight ended ("let go", "reset", "left"): its line in the server log; anything but a kill forgets the fight. */
    public void end(ServerLevel sl, String outcome, Map<UUID, Float> damage) {
        if (!read.started()) return;
        StringBuilder who = new StringBuilder();
        for (Map.Entry<UUID, Float> e : damage.entrySet()) {
            Player p = sl.getPlayerByUUID(e.getKey());
            if (who.length() > 0) who.append(", ");
            who.append(p != null ? p.getGameProfile().getName() : e.getKey().toString().substring(0, 8)).append(' ').append(Math.round(e.getValue()));
        }
        RelicForge.LOGGER.info("[fight] {} ({}, {} hp): {}{}", name(), profile.kind(), Math.round(boss.getMaxHealth()),
                read.report(sl.getGameTime(), outcome), who.length() > 0 ? "; by player [" + who + "]" : "");
        clearKnots(sl);
        if (!"let go".equals(outcome)) {
            scale(1);   // P8: the next party is counted afresh
            boolean writ = read.writ();
            read.reset();
            if (writ) read.file();
            pending = null;
            alone = 0;
            save();
        }
    }

    private String name() {
        if (boss instanceof com.jams.relicforge.entity.DepartmentHead h) return h.titleText();
        return boss.getName().getString();
    }

    void save() {
        CompoundTag t = new CompoundTag();
        for (Map.Entry<String, Double> e : read.numbers().entrySet()) t.putDouble(e.getKey(), e.getValue());
        t.putString("adapted", read.adapted());
        boss.getPersistentData().put(TAG, t);
    }

    /** Every answer, for a kind that answers everything. */
    static final Set<FightRead.Tactic> ALL = EnumSet.allOf(FightRead.Tactic.class);
}
