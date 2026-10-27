package com.jams.relicforge.fight;

import com.jams.relicforge.RelicForge;
import com.jams.relicforge.core.fight.FightRead;
import com.jams.relicforge.effect.ControlResistance;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * rf489: every boss in the mod reads the fight it's in (Jams 2026-10-22: "continue with the implementation across the
 * mod"), through Forge's own events so no boss's fight code has to change: a blow's hardening and plating as it's hurt,
 * the stage lines as the damage comes off, a control chain shaken off as it would land, the answers and the once-a-second
 * reading as it ticks, the report as it dies. Which bosses, and how each is read, is {@link #profile}. A boss with
 * stages of its own (a Mutant, so every Department Head) says where its lines are through {@link FightHost}.
 */
@Mod.EventBusSubscriber(modid = RelicForge.MODID)
public final class BossFights {
    private BossFights() {}

    /** A fight with nobody near it this long, ticks, is over and forgotten. */
    static final int LEFT_AFTER = 600;

    /**
     * How one kind of boss is read: its name in the report, the shortest fight it means to give (seconds; 0 for one
     * worked out from its health), whether it's held on stage lines, which habits it answers, and how far round it its
     * fighters stand.
     */
    public record Profile(String kind, double paceSeconds, boolean lines, Set<FightRead.Tactic> answers, double range) {}

    private static final Set<FightRead.Tactic> NONE = EnumSet.noneOf(FightRead.Tactic.class);
    private static final Set<FightRead.Tactic> NOT_RANGE = EnumSet.of(FightRead.Tactic.AIR, FightRead.Tactic.SUMMONS);

    static final Profile HEAD = new Profile("department head", 0, true, BossFight.ALL, 32);
    static final Profile MUTANT = new Profile("mutant", 0, true, BossFight.ALL, 32);
    /** Fought in open water round a body a hundred blocks long: reeling a swimmer into it would only drown them. */
    static final Profile LEVIATHAN = new Profile("leviathan", 240, true, NOT_RANGE, 96);
    static final Profile HEGEMON = new Profile("hegemon", 240, true, BossFight.ALL, 64);
    static final Profile SOVEREIGN = new Profile("sovereign", 150, true, BossFight.ALL, 48);
    static final Profile HIVE_LORD = new Profile("hive lord", 75, false, BossFight.ALL, 32);
    /** The Annex's elites: no stages, a short fight, and no reeling across a raid. */
    static final Profile CONSTRUCT = new Profile("annex construct", 60, false, NOT_RANGE, 32);
    static final Profile GUARDIAN = new Profile("archivist guardian", 120, true, BossFight.ALL, 40);
    /** The Heart's forms are its stages, and its chamber is a set piece: it only sweeps summons. */
    static final Profile HEART = new Profile("the heart", 180, false, EnumSet.of(FightRead.Tactic.SUMMONS), 64);
    /** The Transcendence Trial's Reflection (rune.Reflections): a double on a small platform at the top of the world. */
    static final Profile REFLECTION = new Profile("reflection", 180, false, BossFight.ALL, 24);
    /**
     * Nether/End step 8 (design 4b.1): the Ender Dragon, the Keeper of the Knot. Fought from range by everyone, over
     * the void: it pulls fliers down and sweeps summons, but never reels anyone toward a body in the sky.
     */
    static final Profile DRAGON = new Profile("ender dragon", 150, true, NOT_RANGE, 160);
    /** The Wither, the Incinerator. */
    static final Profile WITHER = new Profile("wither", 120, true, BossFight.ALL, 48);
    /** The Archivist's near parts (seams, wrists, eyes) live inside set pieces of their own: plating and hardening only. */
    static final Profile PART = new Profile("archivist part", 45, false, NONE, 64);

    /** How {@code e} is read, or null if it isn't one of the mod's bosses. */
    @Nullable
    public static Profile profile(LivingEntity e) {
        if (e instanceof com.jams.relicforge.entity.DepartmentHead) return HEAD;
        if (e instanceof com.jams.relicforge.entity.MutantFacsimile) return MUTANT;
        if (e instanceof com.jams.relicforge.entity.Leviathan) return LEVIATHAN;
        if (e instanceof com.jams.relicforge.entity.BlightHegemon) return HEGEMON;
        if (e instanceof com.jams.relicforge.entity.BlightSovereign) return SOVEREIGN;
        if (e instanceof com.jams.relicforge.entity.AnnexConstruct) return CONSTRUCT;
        if (e instanceof com.jams.relicforge.archivist.inside.guardian.Guardian) return GUARDIAN;
        if (e instanceof com.jams.relicforge.archivist.inside.heart.TheHeart) return HEART;
        if (e instanceof com.jams.relicforge.archivist.setpieces.ArchivistPart) return PART;
        if (e instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon) return DRAGON;
        if (e instanceof net.minecraft.world.entity.boss.wither.WitherBoss) return WITHER;
        if (com.jams.relicforge.blight.BlightForms.lord(e)) return HIVE_LORD;
        if (e instanceof com.jams.relicforge.entity.Doppelganger d && d.foe() && com.jams.relicforge.rune.Reflections.known(d.getUUID())) return REFLECTION;
        return null;
    }

    public static boolean reads(LivingEntity e) {
        return profile(e) != null;
    }

    private static final Map<LivingEntity, BossFight> FIGHTS = new WeakHashMap<>();

    /** How much of its health its plating holds now, 0 when it has none or isn't in a fight (a breach, effect.Wounds). */
    public static double plating(LivingEntity e) {
        BossFight f = e.level().isClientSide() ? null : FIGHTS.get(e);
        return f == null || f.read() == null ? 0 : f.read().plating();
    }

    /** The fight {@code e} is reading, made on first ask; null for anything that isn't a boss, or on the client. */
    @Nullable
    public static BossFight of(LivingEntity e) {
        if (e.level().isClientSide()) return null;
        BossFight f = FIGHTS.get(e);
        if (f != null) return f;
        Profile p = profile(e);
        if (p == null) return null;
        f = new BossFight(e, p);
        FIGHTS.put(e, f);
        return f;
    }

    /**
     * Whether {@code e} stands in a boss's fight right now (one that has started, within its fighters' reach). rf502:
     * a Grove keeper fighting a boss is mended by one mendtree at a time.
     */
    public static boolean fighting(LivingEntity e) {
        if (e.level().isClientSide()) return false;
        for (BossFight f : FIGHTS.values()) {
            LivingEntity b = f.boss;
            if (b == e || b.isRemoved() || !b.isAlive() || b.level() != e.level() || !f.read().started()) continue;
            double r = f.profile.range() + b.getBbWidth();
            if (b.distanceToSqr(e) <= r * r) return true;
        }
        return false;
    }

    /** Whether {@code e} is telling an answer (its own moves wait). */
    public static boolean busy(LivingEntity e) {
        BossFight f = e.level().isClientSide() ? null : FIGHTS.get(e);
        return f != null && f.busy();
    }

    // --- the events ----------------------------------------------------------------------------------------------

    /** Its hardening and plating take their share of the blow (after everything else that changes the blow). */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel sl) || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        BossFight f = of(event.getEntity());
        if (f != null) event.setAmount(f.take(sl, event.getSource(), event.getAmount()));
        // rf502: a boss's blow also lands on the Grove plants beside whatever it hit.
        BossFight by = f == null && event.getSource().getEntity() instanceof LivingEntity b ? FIGHTS.get(b) : null;
        if (by != null) by.splash(sl, event.getEntity(), event.getAmount());
    }

    /** rf511: a blow on a warded boss is turned before it lands at all (no flinch, no knockback). */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttack(LivingAttackEvent event) {
        LivingEntity e = event.getEntity();
        if (!(e.level() instanceof ServerLevel sl) || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        BossFight f = FIGHTS.get(e);
        if (f == null || !f.read().warded()) return;
        event.setCanceled(true);
        f.turn(sl, event.getSource());
    }

    /** Its next stage line holds whatever would carry it past (the last thing before the health comes off). */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDamage(LivingDamageEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel sl) || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        BossFight f = of(event.getEntity());
        if (f != null) event.setAmount(f.gate(sl, event.getAmount()));
    }

    /** Control chains shaken off while it's being outpaced (before ControlResistance rolls its stat check). */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onApplicable(MobEffectEvent.Applicable event) {
        LivingEntity e = event.getEntity();
        if (!(e.level() instanceof ServerLevel sl) || event.getResult() == Event.Result.DENY) return;
        MobEffectInstance inst = event.getEffectInstance();
        if (ControlResistance.controlOf(inst.getEffect()) == null || e.hasEffect(inst.getEffect())) return;
        BossFight f = of(e);
        if (f != null && !f.letHold(sl, inst.getEffect())) event.setResult(Event.Result.DENY);
    }

    @SubscribeEvent
    public static void onTick(LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (!(e.level() instanceof ServerLevel sl) || !e.isAlive()) return;
        BossFight f = FIGHTS.get(e);
        if (f == null) {
            // Only made once it's been hurt (or something asked), so idle bosses cost a map lookup.
            if (e.tickCount % 20 != 0 || !e.getPersistentData().contains(BossFight.TAG) || !reads(e)) return;
            f = of(e);
            if (f == null) return;
        }
        f.tick(sl);
    }

    /** The report, when it's let go. A Department Head sends its own (with who did what). */
    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity e = event.getEntity();
        if (!(e.level() instanceof ServerLevel sl) || e instanceof com.jams.relicforge.entity.DepartmentHead) return;
        BossFight f = FIGHTS.get(e);
        if (f != null) f.end(sl, "let go", Map.of());
    }
}
